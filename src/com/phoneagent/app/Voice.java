package com.phoneagent.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The app's ears and voice. It keeps listening while it speaks, and goes quiet as soon as the user talks. */
final class Voice implements RecognitionListener {
    interface Listener {
        /** Words as they are being said. */
        void onPartial(String text);
        void onHeard(String text);
        /** How loud the microphone input is, from 0 to 1. */
        void onLevel(float level);
        /** Someone else is talking and is being ignored. */
        void onOther();
        /** Sound was recorded several times, but no words were recognised. */
        void onUnclear();
        void onProblem(String text, boolean fatal);
    }

    private static final int LANGUAGE_NOT_SUPPORTED = 12, LANGUAGE_UNAVAILABLE = 13;
    private static final String GOOGLE = "com.google.android.";

    private final Context context;
    private final String language;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable restart = this::listen;
    private SpeechRecognizer ear;
    /** Follows only the enrolled user. When it is used, "ear" stays null. */
    private Ear own;
    private volatile boolean ownTalking;
    private volatile long ownSince;
    private TextToSpeech mouth;
    private boolean mouthReady, closed, paused, echoHeard, onDevice;
    private int errors, count, unclear;
    private boolean sound;
    private final List<String> waiting = new ArrayList<>();
    private final Set<String> speaking = new HashSet<>(), missing = new HashSet<>();
    /** What was said recently, to recognise the app's own voice. */
    private String recent = "";
    private volatile long quietSince, lastHeard;
    /** Speaking, or about to. */
    private volatile boolean busy;
    private volatile long talkingAt;

    Voice(Context c, String language, Listener l) {
        context = c;
        this.language = language;
        listener = l;
        main.post(this::open);
    }

    private void open() {
        if (closed) return;
        mouth = new TextToSpeech(context, status -> main.post(() -> {
            if (closed) return;
            mouthReady = status == TextToSpeech.SUCCESS;
            if (!mouthReady) { listener.onProblem("This phone has no working text-to-speech voice. Replies are shown as text.", false); waiting.clear(); busy = false; return; }
            List<String> w = new ArrayList<>(waiting);
            waiting.clear();
            for (String s : w) speak(s);
        }), engine());
        mouth.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { main.post(() -> spoken(id)); }
            @Override public void onError(String id) { main.post(() -> spoken(id)); }
            @Override public void onStop(String id, boolean interrupted) { main.post(() -> spoken(id)); }
        });
        ComponentName found = recogniser();
        if (Ear.ready(context, language) && (Ear.pack(language) != VoicePack.VOICES || found != null)) {
            own = new Ear(context, language, only(found));
            return;
        }
        if (found != null) ear = SpeechRecognizer.createSpeechRecognizer(context, found);
        else if (!useOnDevice()) { listener.onProblem("This phone has no speech recognition. Install \"Speech Recognition & Synthesis\" by Google from the Play Store, then try again.", true); return; }
        Log.w("PhoneAgent", "voice: recogniser " + (found == null ? "on-device" : found.getPackageName()) + ", " + language);
        ear.setRecognitionListener(this);
        listen();
    }

    private boolean useOnDevice() {
        if (onDevice || android.os.Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return false;
        if (ear != null) ear.destroy();
        ear = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
        ear.setRecognitionListener(this);
        return onDevice = true;
    }

    /** Prefers Google's engines, which cover more languages than most phone makers' own. */
    private String engine() {
        for (ResolveInfo r : context.getPackageManager().queryIntentServices(new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0))
            if (r.serviceInfo.packageName.startsWith(GOOGLE)) return r.serviceInfo.packageName;
        return null;
    }

    private ComponentName recogniser() {
        ComponentName found = null;
        for (ResolveInfo r : context.getPackageManager().queryIntentServices(new Intent("android.speech.RecognitionService"), 0)) {
            String p = r.serviceInfo.packageName;
            if (p.equals("com.google.android.googlequicksearchbox")) return new ComponentName(p, r.serviceInfo.name);
            // Assistant apps often register a recogniser that only works for themselves, so others must be part of the system.
            boolean system = (r.serviceInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            if (p.equals("com.google.android.tts") || found == null && system) found = new ComponentName(p, r.serviceInfo.name);
        }
        return found;
    }

    // ---- Listening to one person ----

    private Ear.Listener only(ComponentName google) {
        return new Ear.Listener() {
            @Override public void level(float level) { if (!paused) listener.onLevel(level); }
            @Override public void started() {
                if (paused) return;
                ownTalking = true;
                ownSince = lastHeard = SystemClock.uptimeMillis();
                hush();
                listener.onPartial("");
            }
            @Override public void dropped() { ownTalking = false; }
            @Override public void other() { if (!paused && !echoPossible()) listener.onOther(); }
            @Override public void problem(String text) { ownTalking = false; if (!paused) listener.onProblem(text, true); }
            @Override public void said(String text, float[] sound) {
                if (paused) return;
                if (text == null) new Clip(context, google, language, sound, this::words); else words(text);
            }
            private void words(String text) {
                ownTalking = false;
                if (closed || paused) return;
                lastHeard = SystemClock.uptimeMillis();
                String s = echoPossible() ? Speech.withoutEcho(written(text), recent) : text;
                Log.w("PhoneAgent", "voice: heard " + (s.isEmpty() ? "nothing new" : s.split("\\s+").length + " words"));
                if (s.isEmpty()) listener.onUnclear(); else listener.onHeard(written(s));
            }
        };
    }

    // ---- Listening ----

    private void listen() {
        main.removeCallbacks(restart);
        if (closed || paused || ear == null) return;
        echoHeard = sound = false;
        // The user's own names and words are recognised better when the speech service knows them.
        java.util.ArrayList<String> own = new java.util.ArrayList<>();
        for (String w : Prefs.words(context).split("[,\n،]")) if (!w.trim().isEmpty()) own.add(w.trim());
        ear.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putStringArrayListExtra("android.speech.extra.BIASING_STRINGS", own)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.equals(Roman.MIXED) ? "hi-IN" : language)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L));
    }

    private void again(long ms) {
        main.removeCallbacks(restart);
        main.postDelayed(restart, ms);
    }

    /** Turns the microphone off, for example while the user types a password. */
    void pause(boolean on) {
        main.post(() -> {
            paused = on;
            talkingAt = 0;
            ownTalking = false;
            if (own != null) own.pause(on || closed);
            if (ear == null || closed) return;
            if (on) { main.removeCallbacks(restart); ear.cancel(); } else again(200);
        });
    }

    /** True while the user seems to be in the middle of a sentence. */
    boolean userTalking() { return ownTalking && SystemClock.uptimeMillis() - ownSince < 40000 || SystemClock.uptimeMillis() - talkingAt < 900; }

    /** The last moment either side was talking, to notice when a conversation is over. */
    long lastTalk() { return busy ? SystemClock.uptimeMillis() : Math.max(quietSince, lastHeard); }

    private boolean echoPossible() { return !speaking.isEmpty() || SystemClock.uptimeMillis() - quietSince < 1500 || echoHeard; }

    private String best(Bundle b) {
        ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        String s = r == null || r.isEmpty() || r.get(0) == null ? "" : r.get(0).trim();
        if (s.isEmpty() || !echoPossible()) return s;
        String left = Speech.withoutEcho(s, recent);
        if (left.isEmpty()) echoHeard = true;
        return left;
    }

    @Override public void onPartialResults(Bundle b) {
        if (closed || paused) return;
        String s = best(b);
        if (s.isEmpty()) return;
        errors = 0;
        lastHeard = talkingAt = SystemClock.uptimeMillis();
        hush();
        listener.onPartial(s);
    }

    @Override public void onResults(Bundle b) {
        if (closed || paused) return;
        errors = 0;
        String s = best(b);
        Log.w("PhoneAgent", "voice: heard " + (s.isEmpty() ? "only itself" : s.split("\\s+").length + " words"));
        if (!s.isEmpty()) { unclear = 0; hush(); listener.onHeard(written(s)); }
        talkingAt = 0;
        again(50);
    }

    @Override public void onError(int code) {
        if (closed || paused) return;
        talkingAt = 0;
        switch (code) {
            case SpeechRecognizer.ERROR_NO_MATCH: case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                Log.w("PhoneAgent", "voice: no words" + (sound ? ", but sound" : ""));
                if (sound && ++unclear >= 2) { unclear = 0; listener.onUnclear(); }
                again(100);
                return;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                listener.onProblem("The microphone is not allowed for speech recognition. Check the microphone permission.", true); return;
            case LANGUAGE_NOT_SUPPORTED: case LANGUAGE_UNAVAILABLE:
                if (useOnDevice()) { again(200); return; }
                listener.onProblem("Speech recognition does not support " + Locale.forLanguageTag(language).getDisplayLanguage() + " on this phone.", true); return;
            default:
                Log.w("PhoneAgent", "voice: recogniser error " + code);
                if (++errors >= 8) { listener.onProblem("Speech recognition keeps failing (error " + code + "). Check the internet connection.", true); return; }
                ear.cancel();
                again(Math.min(5000, 400L * errors));
        }
    }

    @Override public void onReadyForSpeech(Bundle b) {}
    @Override public void onBeginningOfSpeech() {
        // Our own voice also counts as sound, so only what starts in silence is the user.
        if (closed || paused || busy || SystemClock.uptimeMillis() - quietSince < 700) return;
        sound = true;
        lastHeard = SystemClock.uptimeMillis();
    }
    @Override public void onRmsChanged(float v) { if (!closed && !paused) listener.onLevel(Math.max(0, Math.min(1, (v + 2) / 12))); }
    @Override public void onBufferReceived(byte[] b) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onEvent(int t, Bundle b) {}

    // ---- Speaking ----

    void say(String text) {
        busy = true;
        main.post(() -> {
            speak(text);
            busy = !speaking.isEmpty() || !waiting.isEmpty();
        });
    }

    /** In the mixed setting everything is shown in English letters. */
    private String written(String s) { return language.equals(Roman.MIXED) ? Roman.write(s) : s; }

    private void speak(String text) {
        String s = Speech.clean(text);
        if (closed || s.isEmpty()) return;
        if (!mouthReady) { if (waiting.size() < 5) waiting.add(s); return; }
        String tag = Speech.language(s, language);
        int ok = mouth.setLanguage(Locale.forLanguageTag(tag));
        if (ok < TextToSpeech.LANG_AVAILABLE) {
            if (missing.add(tag)) listener.onProblem("No " + Locale.forLanguageTag(tag).getDisplayLanguage() + " voice is installed, so those replies are text only.", false);
            return;
        }
        if (s.length() > 1000) s = s.substring(0, 1000);
        if (speaking.isEmpty() && SystemClock.uptimeMillis() - quietSince > 1500) recent = "";
        recent = (recent + " " + s);
        if (recent.length() > 1500) recent = recent.substring(recent.length() - 1500);
        String id = "s" + ++count;
        speaking.add(id);
        if (mouth.speak(s, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) spoken(id);
    }

    private void spoken(String id) {
        if (!speaking.remove(id) || !speaking.isEmpty()) return;
        quietSince = SystemClock.uptimeMillis();
        busy = false;
        // Start a fresh recording if this one holds only the app's own voice, so the user's answer is heard cleanly.
        if (ear != null && echoHeard && !userTalking() && !closed && !paused) { ear.cancel(); again(150); }
    }

    /** Stops speaking at once. */
    void quiet() { main.post(this::hush); }

    private void hush() {
        waiting.clear();
        busy = false;
        if (speaking.isEmpty()) return;
        speaking.clear();
        quietSince = SystemClock.uptimeMillis();
        mouth.stop();
    }

    /** Turns the microphone off at once, but lets the last sentence finish. */
    void close() {
        main.post(() -> {
            closed = true;
            main.removeCallbacks(restart);
            if (ear != null) ear.destroy();
            ear = null;
            if (own != null) own.close();
            TextToSpeech m = mouth;
            if (m == null) return;
            if (speaking.isEmpty()) m.shutdown(); else main.postDelayed(m::shutdown, 6000);
        });
    }
}

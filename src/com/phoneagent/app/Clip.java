package com.phoneagent.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.function.Consumer;

/** Has the phone's speech service read one recording instead of the microphone. For languages the built-in recogniser does not know. */
final class Clip implements RecognitionListener {
    private final Consumer<String> done;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable late = this::finish;
    private SpeechRecognizer reader;
    private ParcelFileDescriptor source;
    private String best = "";
    private final StringBuilder parts = new StringBuilder();

    /** Called on the main thread; "done" always gets an answer, which is empty when nothing was understood. */
    Clip(Context c, ComponentName service, String language, float[] sound, Consumer<String> done) {
        this.done = done;
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            source = pipe[0];
            reader = SpeechRecognizer.createSpeechRecognizer(c, service);
            reader.setRecognitionListener(this);
            reader.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra("android.speech.extra.AUDIO_SOURCE", source)
                .putExtra("android.speech.extra.AUDIO_SOURCE_CHANNEL_COUNT", 1)
                .putExtra("android.speech.extra.AUDIO_SOURCE_ENCODING", AudioFormat.ENCODING_PCM_16BIT)
                .putExtra("android.speech.extra.AUDIO_SOURCE_SAMPLING_RATE", VoiceGate.RATE)
                .putExtra("android.speech.extra.SEGMENTED_SESSION", "android.speech.extra.AUDIO_SOURCE"));
            new Thread(() -> feed(pipe[1], sound), "clip").start();
            main.postDelayed(late, 6000 + sound.length / 16);
        } catch (IOException | RuntimeException e) {
            Log.w("PhoneAgent", "clip: " + e);
            finish();
        }
    }

    private static void feed(ParcelFileDescriptor to, float[] sound) {
        try (OutputStream o = new ParcelFileDescriptor.AutoCloseOutputStream(to)) {
            // Silence around the words helps the service notice where they begin and end.
            o.write(new byte[VoiceGate.RATE / 2]);
            byte[] b = new byte[3200];
            for (int i = 0; i < sound.length; i += b.length / 2) {
                int n = Math.min(b.length / 2, sound.length - i);
                for (int k = 0; k < n; k++) {
                    int v = Math.max(-32768, Math.min(32767, Math.round(sound[i + k] * 32768)));
                    b[2 * k] = (byte) v;
                    b[2 * k + 1] = (byte) (v >> 8);
                }
                o.write(b, 0, n * 2);
                Thread.sleep(25);
            }
            o.write(new byte[VoiceGate.RATE * 2]);
        } catch (IOException | InterruptedException e) { Log.w("PhoneAgent", "clip: the service stopped reading"); }
    }

    private static String text(Bundle b) {
        ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r == null || r.isEmpty() || r.get(0) == null ? "" : r.get(0).trim();
    }

    private void finish() {
        main.removeCallbacks(late);
        if (reader == null && source == null) return;
        if (reader != null) reader.destroy();
        reader = null;
        try { if (source != null) source.close(); } catch (IOException e) { /* Already closed. */ }
        source = null;
        done.accept((parts + " " + best).trim());
    }

    // Some versions send the words only as partial results, so the last one is kept.
    @Override public void onPartialResults(Bundle b) { String t = text(b); if (!t.isEmpty()) best = t; }
    @Override public void onSegmentResults(Bundle b) { String t = text(b); if (!t.isEmpty()) { parts.append(' ').append(t); best = ""; } }
    @Override public void onEndOfSegmentedSession() { finish(); }
    @Override public void onResults(Bundle b) { String t = text(b); if (!t.isEmpty()) best = t; finish(); }
    @Override public void onError(int code) { Log.w("PhoneAgent", "clip: service error " + code); finish(); }
    @Override public void onReadyForSpeech(Bundle b) {}
    @Override public void onBeginningOfSpeech() {}
    @Override public void onRmsChanged(float v) {}
    @Override public void onBufferReceived(byte[] b) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onEvent(int t, Bundle b) {}
}

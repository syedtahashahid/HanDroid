package com.phoneagent.app;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioRecord;
import android.os.PowerManager;
import android.util.Log;
import com.k2fsa.sherpa.onnx.KeywordSpotter;
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor;
import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * Waits for "Hey Handroid" and then starts a conversation. Off unless the user switches it on. It listens only while the
 * screen is on and unlocked and no conversation is running. Sound is checked on the phone and never stored or sent.
 */
final class WakeWord {
    static boolean on(Context c) { return Prefs.of(c).getBoolean("wake", false); }

    /** The name as the small model spells it by sound, in several accents. */
    private static final String NAMES = String.join("\n", "▁HE Y ▁HAND RO Y D", "▁HE Y ▁AND RO Y D", "▁HE Y ▁AND RO Y", "▁HE Y ▁HAND RO Y", "▁HI ▁HAND RO Y D",
        "▁HI ▁HAND RO Y", "▁HI ▁AND RO Y D", "▁HE Y ▁HAND RO ID", "▁HE Y ▁HA M RO Y D", "▁HE Y ▁HU MAN RO Y D", "▁HAND RO Y", "▁AND RO Y", "▁HA M RO Y", "▁HA R M RO Y",
        "▁HO ND RO Y", "▁HU MAN RO Y", "▁HI ND RO Y", "▁HI ND RO ID", "▁HAND RO ID", "▁AND LO Y") + "\n";
    private static final int STEP = 1600, KEEP = 28800;

    private final Context context;
    private volatile boolean closed;

    WakeWord(Context c) {
        context = c;
        new Thread(this::run, "wake word").start();
    }

    void close() { closed = true; changed(); }

    private static final Object SCREEN = new Object();

    /** The screen went on or off, or was unlocked. */
    static void changed() { synchronized (SCREEN) { SCREEN.notifyAll(); } }

    /** With the screen off or locked there is nothing to check until that changes. */
    private void rest() throws InterruptedException {
        boolean open = context.getSystemService(PowerManager.class).isInteractive() && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();
        synchronized (SCREEN) { if (!closed) SCREEN.wait(open ? 1500 : 600000); }
    }

    private boolean wanted() {
        AgentService s = AgentService.instance;
        return s != null && (!s.running() || s.resting()) && context.getSystemService(PowerManager.class).isInteractive()
            && !context.getSystemService(KeyguardManager.class).isKeyguardLocked() && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void run() {
        try {
            // Without a connection it tries again every five minutes.
            for (long next = 0; !closed && !VoicePack.has(context, VoicePack.WAKE); Thread.sleep(VoicePack.busy() ? 2000 : 30000))
                if (!VoicePack.busy() && System.currentTimeMillis() >= next) { next = System.currentTimeMillis() + 300000; VoicePack.download(context, VoicePack.WAKE); }
            while (!closed) {
                if (!wanted()) { rest(); continue; }
                if (listen()) { wake(); Thread.sleep(4000); } else Thread.sleep(700);
            }
        } catch (InterruptedException e) { /* Never interrupted by us. */ }
        catch (Throwable e) { Log.w("PhoneAgent", "wake word", e); }
    }

    /** True when the name was called, false when listening is not wanted any more or the microphone is taken. */
    private boolean listen() throws Exception {
        File names = VoicePack.file(context, "wake/keywords.txt");
        java.nio.file.Files.write(names.toPath(), NAMES.getBytes(StandardCharsets.UTF_8));
        KeywordSpotter spotter = null;
        SpeakerEmbeddingExtractor who = null;
        OnlineStream sound = null;
        AudioRecord mic = null;
        try {
            spotter = new KeywordSpotter(KeywordSpotterConfig.builder().setOnlineModelConfig(OnlineModelConfig.builder()
                .setTransducer(OnlineTransducerModelConfig.builder().setEncoder(path("encoder.onnx")).setDecoder(path("decoder.onnx")).setJoiner(path("joiner.onnx")).build())
                .setTokens(path("tokens.txt")).setNumThreads(1).setDebug(false).build())
                .setKeywordsFile(names.getPath()).setKeywordsScore(1.5f).setKeywordsThreshold(0.03f).build());
            boolean check = Ear.on(context) && Ear.enrolled(context) && VoicePack.has(context, VoicePack.VOICES);
            if (check) who = Ear.extractor(context);
            float[] me = check ? VoiceGate.average(Ear.prints(context)) : null, last = new float[KEEP], block = new float[STEP];
            // Two words say little about a speaker, so the limit is lower than for whole sentences.
            double limit = Ear.LIMITS[Ear.strict(context)] - 0.10;
            sound = spotter.createStream();
            try { mic = Ear.microphone(); } catch (RuntimeException e) { return false; }
            short[] in = new short[STEP];
            Log.w("PhoneAgent", "wake word: listening");
            for (int n = 0; !closed; n++) {
                if (n % 5 == 0 && !wanted()) return false;
                if (!Ear.read(mic, in, block)) return false;
                System.arraycopy(last, STEP, last, 0, KEEP - STEP);
                System.arraycopy(block, 0, last, KEEP - STEP, STEP);
                sound.acceptWaveform(block, VoiceGate.RATE);
                while (spotter.isReady(sound)) {
                    spotter.decode(sound);
                    if (spotter.getResult(sound).getKeyword().isEmpty()) continue;
                    spotter.reset(sound);
                    double m = check ? VoiceGate.alike(Ear.print(who, last), me) : 1;
                    Log.w("PhoneAgent", "wake word: heard the name" + (check ? ", voice match " + Math.round(m * 100) : ""));
                    if (m >= limit) return true;
                }
            }
            return false;
        } finally {
            if (mic != null) { mic.stop(); mic.release(); }
            if (sound != null) sound.release();
            if (spotter != null) spotter.release();
            if (who != null) who.release();
        }
    }

    private String path(String name) { return VoicePack.file(context, "wake/" + name).getPath(); }

    private void wake() {
        AgentService s = AgentService.instance;
        if (s == null || s.wakeBubble()) return;
        // Android lets an app with a running accessibility service open a screen from the background.
        s.startActivity(new Intent(s, RunActivity.class).setAction("talk").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}

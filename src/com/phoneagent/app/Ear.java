package com.phoneagent.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Listens with models on the phone and passes on only what the enrolled user says. */
final class Ear {
    /** Everything is called on the main thread. */
    interface Listener {
        void level(float level);
        void started();
        /** The user finished. "text" is null when the sound still has to be recognised elsewhere. */
        void said(String text, float[] sound);
        void dropped();
        void other();
        void problem(String text);
    }

    // ---- The saved voice ----

    static final int SAMPLES = 5;
    /** How strict the comparison is, and the names shown for it. */
    static final double[] LIMITS = {0.33, 0.40, 0.48};
    static final String[] STRICT = {"Relaxed: hears me more easily", "Normal", "Strict: fewer mistakes with other voices"};

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("voice", Context.MODE_PRIVATE); }

    static List<float[]> prints(Context c) {
        List<float[]> out = new ArrayList<>();
        String all = prefs(c).getString("prints", "");
        for (String s : all.isEmpty() ? new String[0] : all.split(" ")) {
            ByteBuffer b = ByteBuffer.wrap(Base64.decode(s, Base64.NO_WRAP));
            float[] f = new float[b.remaining() / 4];
            b.asFloatBuffer().get(f);
            out.add(f);
        }
        return out;
    }

    static void savePrints(Context c, List<float[]> prints) {
        StringBuilder all = new StringBuilder();
        for (float[] f : prints) {
            ByteBuffer b = ByteBuffer.allocate(f.length * 4);
            b.asFloatBuffer().put(f);
            all.append(all.length() == 0 ? "" : " ").append(Base64.encodeToString(b.array(), Base64.NO_WRAP));
        }
        prefs(c).edit().putString("prints", all.toString()).putBoolean("on", true).apply();
    }

    static void forget(Context c) { prefs(c).edit().clear().apply(); }
    static boolean enrolled(Context c) { return prints(c).size() >= SAMPLES; }
    static boolean on(Context c) { return prefs(c).getBoolean("on", true); }
    static void setOn(Context c, boolean v) { prefs(c).edit().putBoolean("on", v).apply(); }
    static int strict(Context c) { return prefs(c).getInt("strict", 1); }
    static void setStrict(Context c, int i) { prefs(c).edit().putInt("strict", i).apply(); }

    /** The download that turns this language into text. VOICES means that the phone's speech service does it: only it writes Urdu letters. */
    static int pack(String language) {
        return language.startsWith("en") ? VoicePack.WORDS_ENGLISH : language.equals("ur-PK") ? VoicePack.VOICES : VoicePack.WORDS_MIXED;
    }

    /** True when the user's own voice can be followed in this language. */
    static boolean ready(Context c, String language) {
        return on(c) && enrolled(c) && VoicePack.has(c, VoicePack.VOICES)
            && VoicePack.has(c, pack(language)) && (pack(language) != VoicePack.VOICES || android.os.Build.VERSION.SDK_INT >= 33);
    }

    // ---- Models ----

    private static Vad vad(Context c) {
        return new Vad(VadModelConfig.builder().setSileroVadModelConfig(SileroVadModelConfig.builder()
            .setModel(VoicePack.file(c, "vad.onnx").getPath()).setWindowSize(VoiceGate.BLOCK).build())
            .setSampleRate(VoiceGate.RATE).setNumThreads(1).setDebug(false).build());
    }

    static SpeakerEmbeddingExtractor extractor(Context c) {
        return new SpeakerEmbeddingExtractor(SpeakerEmbeddingExtractorConfig.builder()
            .setModel(VoicePack.file(c, "speaker.onnx").getPath()).setNumThreads(2).setDebug(false).build());
    }

    static float[] print(SpeakerEmbeddingExtractor e, float[] sound) {
        OnlineStream s = e.createStream();
        try {
            s.acceptWaveform(sound, VoiceGate.RATE);
            s.inputFinished();
            return e.compute(s);
        } finally { s.release(); }
    }

    /** The recogniser needs seconds to load and much memory, so it is kept for two minutes after use. */
    private static final long KEEP_MS = 120000;
    private static OfflineRecognizer words;
    private static int wordsPack;
    private static final ExecutorService DECODE = Executors.newSingleThreadExecutor(r -> new Thread(r, "words"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable UNLOAD = () -> DECODE.execute(() -> {
        if (words == null) return;
        words.release();
        words = null;
        try { System.loadLibrary("tidy"); purge(); } catch (UnsatisfiedLinkError e) { /* Only keeps more memory. */ }
        Log.w("PhoneAgent", "ear: recogniser unloaded");
    });

    private static native void purge();

    /** Runs only on the decode thread. */
    private static String recognise(Context c, int pack, float[] sound) {
        if (words != null && wordsPack != pack) { words.release(); words = null; }
        if (words == null) {
            long began = System.currentTimeMillis();
            wordsPack = pack;
            words = new OfflineRecognizer(OfflineRecognizerConfig.builder().setOfflineModelConfig(pack == VoicePack.WORDS_MIXED
                ? OfflineModelConfig.builder().setQwen3Asr(OfflineQwen3AsrModelConfig.builder().setConvFrontend(VoicePack.file(c, "mixed/conv_frontend.onnx").getPath())
                    .setEncoder(VoicePack.file(c, "mixed/encoder.onnx").getPath()).setDecoder(VoicePack.file(c, "mixed/decoder.onnx").getPath())
                    .setTokenizer(VoicePack.file(c, "mixed/tokenizer").getPath()).setMaxNewTokens(256).build())
                    .setTokens("").setNumThreads(4).setDebug(false).build()
                : OfflineModelConfig.builder()
                .setTransducer(OfflineTransducerModelConfig.builder().setEncoder(VoicePack.file(c, "encoder.onnx").getPath())
                    .setDecoder(VoicePack.file(c, "decoder.onnx").getPath()).setJoiner(VoicePack.file(c, "joiner.onnx").getPath()).build())
                .setTokens(VoicePack.file(c, "tokens.txt").getPath()).setModelType("nemo_transducer").setNumThreads(4).setDebug(false).build()).build());
            Log.w("PhoneAgent", "ear: recogniser loaded in " + (System.currentTimeMillis() - began) + " ms");
        }
        if (sound == null) return "";
        long began = System.currentTimeMillis();
        OfflineStream s = words.createStream();
        try {
            s.acceptWaveform(sound, VoiceGate.RATE);
            words.decode(s);
            String t = words.getResult(s).getText().trim();
            Log.w("PhoneAgent", "ear: " + sound.length / 1600 / 10.0 + " s of speech read in " + (System.currentTimeMillis() - began) + " ms");
            return t;
        } finally { s.release(); }
    }

    /** Recognises one recording, for the voice test. The answer comes on the main thread. */
    static void recognise(Context c, int pack, float[] sound, Consumer<String> done) {
        MAIN.removeCallbacks(UNLOAD);
        DECODE.execute(() -> {
            String t;
            try { t = recognise(c, pack, sound); } catch (Throwable e) { t = ""; }
            String text = t;
            MAIN.post(() -> done.accept(text));
        });
        MAIN.postDelayed(UNLOAD, KEEP_MS);
    }

    // ---- Microphone ----

    /** The same settings for the sample and for listening, so the voice sounds the same to the model. */
    @SuppressLint("MissingPermission")
    static AudioRecord microphone() {
        AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, VoiceGate.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            Math.max(VoiceGate.RATE * 4, AudioRecord.getMinBufferSize(VoiceGate.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)));
        if (r.getState() != AudioRecord.STATE_INITIALIZED) { r.release(); throw new IllegalStateException("the microphone is not available"); }
        r.startRecording();
        return r;
    }

    static boolean read(AudioRecord r, short[] in, float[] out) {
        for (int n = 0; n < in.length; ) {
            int k = r.read(in, n, in.length - n);
            if (k <= 0) return false;
            n += k;
        }
        for (int i = 0; i < in.length; i++) out[i] = in[i] / 32768f;
        return true;
    }

    private static float loudness(float[] b) {
        double s = 0;
        for (float v : b) s += v * v;
        return (float) Math.max(0, Math.min(1, (Math.log10(Math.sqrt(s / b.length) + 1e-6) + 3.2) / 2.2));
    }

    /** One recording for the voice sample. */
    static final class Take {
        float[] sound, print;
        /** What went wrong, or null. */
        String problem;
    }

    /** Records one sentence and stops by itself after a second of silence. Blocks, so never call it on the main thread. */
    static Take take(Context c, Consumer<Float> level, BooleanSupplier stop) {
        Take t = new Take();
        AudioRecord mic = null;
        Vad vad = null;
        SpeakerEmbeddingExtractor e = null;
        try {
            vad = vad(c);
            e = extractor(c);
            mic = microphone();
            short[] in = new short[VoiceGate.BLOCK];
            float[] block = new float[VoiceGate.BLOCK], all = new float[VoiceGate.RATE * 15];
            int len = 0, first = -1, last = 0, spoken = 0, seen = 0;
            while (!stop.getAsBoolean() && len + block.length <= all.length) {
                if (!read(mic, in, block)) { t.problem = "The microphone stopped. Is another app using it?"; return t; }
                if (seen++ % 3 == 0) { float l = loudness(block); MAIN.post(() -> level.accept(l)); }
                System.arraycopy(block, 0, all, len, block.length);
                len += block.length;
                if (vad.compute(block) > 0.5f) { if (first < 0) first = len; last = len; spoken += block.length; }
                if (first >= 0 && len - last > VoiceGate.RATE) break;
                if (first < 0 && len > VoiceGate.RATE * 8) { t.problem = "I heard nothing. Speak closer to the phone."; return t; }
            }
            if (stop.getAsBoolean()) { t.problem = "Stopped"; return t; }
            if (spoken < VoiceGate.RATE) { t.problem = "That was too short. Please say the whole sentence."; return t; }
            t.sound = java.util.Arrays.copyOfRange(all, Math.max(0, first - 4800), Math.min(len, last + 3200));
            t.print = print(e, t.sound);
        } catch (Throwable x) {
            Log.w("PhoneAgent", "voice sample", x);
            t.problem = "Recording failed: " + x.getMessage();
        } finally {
            if (mic != null) { mic.stop(); mic.release(); }
            if (vad != null) vad.release();
            if (e != null) e.release();
        }
        return t;
    }

    // ---- Listening ----

    private final Context context;
    private final int pack;
    private final Listener listener;
    private volatile boolean closed, paused;

    Ear(Context c, String language, Listener l) {
        context = c;
        pack = pack(language);
        listener = l;
        MAIN.removeCallbacks(UNLOAD);
        if (pack != VoicePack.VOICES) DECODE.execute(() -> { try { recognise(context, pack, (float[]) null); } catch (Throwable e) { fail(e); } });
        new Thread(this::run, "ear").start();
    }

    private void tell(Runnable r) { MAIN.post(() -> { if (!closed) r.run(); }); }

    private void fail(Throwable e) {
        Log.w("PhoneAgent", "ear", e);
        tell(() -> listener.problem("Listening stopped: " + e.getMessage()));
    }

    synchronized void pause(boolean on) {
        paused = on;
        notifyAll();
        if (pack == VoicePack.VOICES) return;
        MAIN.removeCallbacks(UNLOAD);
        // A long pause gives the memory back. It is loaded again when listening goes on.
        if (on) MAIN.postDelayed(UNLOAD, KEEP_MS);
        else if (!closed) DECODE.execute(() -> { try { recognise(context, pack, (float[]) null); } catch (Throwable e) { fail(e); } });
    }

    /** Sleeps without using any power until listening goes on or ends. */
    private synchronized void waitPaused() throws InterruptedException { while (paused && !closed) wait(); }

    synchronized void close() {
        closed = true;
        notifyAll();
        MAIN.removeCallbacks(UNLOAD);
        if (pack != VoicePack.VOICES) MAIN.postDelayed(UNLOAD, KEEP_MS);
    }

    private void run() {
        Vad vad = null;
        SpeakerEmbeddingExtractor e = null;
        AudioRecord mic = null;
        AcousticEchoCanceler echo = null;
        try {
            vad = vad(context);
            e = extractor(context);
            SpeakerEmbeddingExtractor ex = e;
            float[] me = VoiceGate.average(prints(context));
            double limit = LIMITS[strict(context)];
            VoiceGate gate = null;
            short[] in = new short[VoiceGate.BLOCK];
            float[] block = new float[VoiceGate.BLOCK];
            int seen = 0;
            while (!closed) {
                if (paused) {
                    // Really off, so the phone's microphone light goes out too.
                    if (echo != null) echo.release();
                    echo = null;
                    if (mic != null) { mic.stop(); mic.release(); mic = null; }
                    waitPaused();
                    continue;
                }
                if (mic == null) {
                    mic = microphone();
                    // Removes the app's own voice from the sound. The switch lets a test play its sound on the same phone.
                    if (AcousticEchoCanceler.isAvailable() && !Log.isLoggable("PhoneAgentNoEcho", Log.DEBUG)) {
                        echo = AcousticEchoCanceler.create(mic.getAudioSessionId());
                        if (echo != null) echo.setEnabled(true);
                    }
                    vad.reset();
                    gate = new VoiceGate(vad::compute, s -> print(ex, s), me, limit, out());
                    Log.w("PhoneAgent", "ear: listening for the enrolled voice");
                }
                if (!read(mic, in, block)) throw new IllegalStateException("the microphone was taken by another app");
                if (seen++ % 3 == 0) { float l = loudness(block); tell(() -> listener.level(l)); }
                gate.push(block);
            }
        } catch (InterruptedException x) { /* Never interrupted by us. */ } catch (Throwable x) { fail(x); } finally {
            if (echo != null) echo.release();
            if (mic != null) { mic.stop(); mic.release(); }
            if (vad != null) vad.release();
            if (e != null) e.release();
        }
    }

    private VoiceGate.Out out() {
        return new VoiceGate.Out() {
            @Override public void started() { tell(listener::started); }
            @Override public void dropped() { tell(listener::dropped); }
            @Override public void other(double match) {
                Log.w("PhoneAgent", "ear: ignored another voice, match " + Math.round(match * 100));
                tell(listener::other);
            }
            @Override public void said(float[] sound, double match) {
                Log.w("PhoneAgent", "ear: the user spoke, match " + Math.round(match * 100));
                tell(listener::started);
                if (pack == VoicePack.VOICES) { tell(() -> listener.said(null, sound)); return; }
                DECODE.execute(() -> {
                    if (closed) return;
                    try { String t = recognise(context, pack, sound); tell(() -> listener.said(t, null)); } catch (Throwable x) { fail(x); }
                });
            }
        };
    }
}

package com.phoneagent.app;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.DigestInputStream;
import java.security.MessageDigest;

/** Speech models that run on the phone. Downloaded once, continued after a break, and checked before use. */
final class VoicePack {
    private static final String SHERPA = "https://github.com/k2-fsa/sherpa-onnx/releases/download/",
        ARCHIVE = SHERPA + "asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8.tar.bz2";
    private static final long ARCHIVE_SIZE = 482423982;
    private static final String MIXED_ARCHIVE = SHERPA + "asr-models/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25.tar.bz2";
    private static final long MIXED_SIZE = 878702423;
    /** What can be downloaded: finding speech and telling voices apart, reading English, and reading many languages. */
    static final int VOICES = 0, WORDS_ENGLISH = 1, WORDS_MIXED = 2, WAKE = 3;
    private static final String WAKE_ARCHIVE = SHERPA + "kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2";
    private static final long WAKE_SIZE = 17626723;
    /** Name, address (or name inside the archive), size and SHA-256. */
    private static final String[][] VOICE = {
        {"vad.onnx", SHERPA + "asr-models/silero_vad.onnx", "643854", "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"},
        {"speaker.onnx", SHERPA + "speaker-recongition-models/wespeaker_en_voxceleb_resnet34_LM.onnx", "26530589", "ce2c5db3fb2c438f1d58de35577c951bc27ea0d41ef74968de4a480a1a59e39b"}};
    private static final String[][] ENGLISH = {
        {"tokens.txt", "tokens.txt", "9384", "ec182b70dd42113aff6c5372c75cac58c952443eb22322f57bbd7f53977d497d"},
        {"joiner.onnx", "joiner.int8.onnx", "1739080", "77a29f3e5ac7d37074e0af465391b80f314015d5b97f0f90c6c7767f1d56f428"},
        {"decoder.onnx", "decoder.int8.onnx", "7257753", "4d097bae3bac5c96018d5293ba39f1b657296102b142affda40378f38b020f41"},
        {"encoder.onnx", "encoder.int8.onnx", "42502569", "742e2e690c0e3c4196a7563c78152828e6c11a8c91f8c9152844ea8541355837"},
        // The encoder looks for its weights under exactly this name.
        {"encoder.int8.weights", "encoder.int8.weights", "609820416", "b6678f0e972a038eb45f0f891c3a6be4a810131570e1d4b4702112a7b5aacfbb"}};

    private static final String[][] MIXED = {
        {"mixed/conv_frontend.onnx", "conv_frontend.onnx", "44148281", "d22dc4423e0940e49884e903d2ea2f7e5567c14fc1aed97e4e26d6b8f208ef9e"},
        {"mixed/encoder.onnx", "encoder.int8.onnx", "182491662", "60748d3e6744a57c9c91e1b17424a6c2990567e8adceb0783940c03ed98fa9d9"},
        {"mixed/decoder.onnx", "decoder.int8.onnx", "755914231", "4f6885be5959ae26af3089d38ee7972c5fafbeeb1cf8d5e76eab6d8b61ca5771"},
        {"mixed/tokenizer/merges.txt", "merges.txt", "1671853", "8831e4f1a044471340f7c0a83d7bd71306a5b867e95fd870f74d0c5308a904d5"},
        {"mixed/tokenizer/tokenizer_config.json", "tokenizer_config.json", "12487", "4942d005604266809309cabc9f4e9cb89ce855d59b14681fdc0e1cc62ea26c4c"},
        {"mixed/tokenizer/vocab.json", "vocab.json", "2776833", "ca10d7e9fb3ed18575dd1e277a2579c16d108e32f27439684afa0e10b1440910"}};

    private static final String[][] WAKE_FILES = {
        {"wake/encoder.onnx", "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx", "4807159", "1e721676515bcd42a186979733981213c66c80db680e1cc582dfedf3be76e678"},
        {"wake/decoder.onnx", "decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx", "277985", "e40ff43297abe815e8898494c17e71bba2152d9d40fa3eb803f75d0f7533329a"},
        {"wake/joiner.onnx", "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx", "163380", "eae9da0c7e1e6c6a3f4cc42d167899c388f6c6701b94cb96320e4f55df79624c"},
        {"wake/tokens.txt", "tokens.txt", "5006", "fd2ded4050a55d2b1578870ba8697d02371980217806b7558bd0a5cc60f3ba53"}};

    private VoicePack() {}

    private static volatile boolean running;
    /** Why the last download stopped, or null. */
    static volatile String problem;
    static volatile boolean checking;

    static File file(Context c, String name) { return new File(new File(c.getFilesDir(), "voice"), name); }

    private static String[][] set(int pack) { return pack == WORDS_ENGLISH ? ENGLISH : pack == WORDS_MIXED ? MIXED : pack == WAKE ? WAKE_FILES : VOICE; }
    private static long size(int pack) { return pack == WORDS_ENGLISH ? ARCHIVE_SIZE : pack == WAKE ? WAKE_SIZE : MIXED_SIZE; }

    /** Files get their final name only after the check, so an existing file is complete. */
    static boolean has(Context c, int pack) {
        for (String[] f : set(pack)) if (!file(c, f[0]).exists()) return false;
        return true;
    }

    private static File archive(Context c, int pack) { return file(c, pack == WORDS_ENGLISH ? "english.tar.bz2.part" : pack == WAKE ? "wake.tar.bz2.part" : "mixed.tar.bz2.part"); }

    static boolean busy() { return running; }

    /** Megabytes in total and so far. */
    static int[] progress(Context c, int pack) {
        long all = 0, got = 0;
        if (pack != VOICES) {
            all = size(pack);
            got = has(c, pack) ? all : archive(c, pack).length();
        } else for (String[] f : VOICE) {
            all += Long.parseLong(f[2]);
            File done = file(c, f[0]);
            got += done.exists() ? done.length() : file(c, f[0] + ".part").length();
        }
        return new int[] {(int) Math.ceil(all / 1e6), (int) (got / 1e6)};
    }

    static synchronized void download(Context context, int pack) {
        if (running) return;
        Context c = context.getApplicationContext();
        running = true;
        problem = null;
        new Thread(() -> {
            try {
                file(c, "").mkdirs();
                if (!has(c, VOICES)) for (String[] f : VOICE) fetch(c, f);
                if (!has(c, pack)) unpack(c, pack);
            } catch (Exception e) {
                problem = e instanceof java.net.UnknownHostException ? "No internet connection"
                    : e instanceof javax.net.ssl.SSLException ? "This network blocks or changes the download. Try another network." : String.valueOf(e.getMessage());
                Log.w("PhoneAgent", "voice pack: " + problem);
            } finally { running = checking = false; }
        }, "voice pack").start();
    }

    private static void fetch(Context c, String[] f) throws Exception {
        File done = file(c, f[0]), part = file(c, f[0] + ".part");
        long size = Long.parseLong(f[2]);
        if (done.exists()) return;
        pullAll(f[1], part, size, size);
        checking = true;
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new DigestInputStream(new FileInputStream(part), d)) { byte[] b = new byte[1 << 16]; while (in.read(b) > 0) { } }
        checking = false;
        if (!hex(d).equals(f[3])) { part.delete(); throw new IOException("A downloaded file was damaged. Please try again."); }
        if (!part.renameTo(done)) throw new IOException("The file could not be saved");
    }

    private static String hex(MessageDigest d) {
        StringBuilder hex = new StringBuilder();
        for (byte b : d.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    /** Continues after a lost connection. Gives up after five attempts that brought nothing new. */
    private static void pullAll(String url, File part, long size, long space) throws Exception {
        if (part.getParentFile().getUsableSpace() < space - part.length() + 200_000_000L) throw new IOException("Not enough free space on the phone");
        for (int tries = 0; part.length() < size; ) {
            long before = part.length();
            try { pull(url, part); } catch (IOException e) {
                tries = part.length() > before ? 0 : tries + 1;
                if (tries >= 5) throw e;
                Thread.sleep(2000);
            }
        }
    }

    /** Gets a recogniser: one archive with several files that are checked while they are written. */
    private static void unpack(Context c, int pack) throws Exception {
        String[][] files = set(pack);
        long size = size(pack), full = 0;
        for (String[] f : files) { full += Long.parseLong(f[2]); file(c, f[0]).getParentFile().mkdirs(); }
        File archive = archive(c, pack);
        pullAll(pack == WORDS_ENGLISH ? ARCHIVE : pack == WAKE ? WAKE_ARCHIVE : MIXED_ARCHIVE, archive, size, size + full);
        checking = true;
        try (InputStream in = new Bunzip(new FileInputStream(archive))) {
            MessageDigest[] sums = new MessageDigest[files.length];
            Untar.read(in, (name, bytes) -> {
                for (int i = 0; i < files.length; i++) if (name.equals(files[i][1]) && bytes == Long.parseLong(files[i][2])) {
                    try { sums[i] = MessageDigest.getInstance("SHA-256"); } catch (java.security.GeneralSecurityException e) { throw new IOException(e); }
                    return new java.security.DigestOutputStream(new FileOutputStream(file(c, files[i][0] + ".part")), sums[i]);
                }
                return null;
            });
            for (int i = 0; i < files.length; i++)
                if (sums[i] == null || !hex(sums[i]).equals(files[i][3])) throw new IOException("A downloaded file was damaged. Please try again.");
            for (String[] f : files) if (!file(c, f[0] + ".part").renameTo(file(c, f[0]))) throw new IOException("The file could not be saved");
        } catch (IOException e) {
            for (String[] f : files) file(c, f[0] + ".part").delete();
            throw e;
        } finally { archive.delete(); }
    }

    private static void pull(String url, File part) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(20000);
            h.setReadTimeout(30000);
            if (part.length() > 0) h.setRequestProperty("Range", "bytes=" + part.length() + "-");
            int code = h.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("The download server answered " + code);
            try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part, code == 206)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
        } finally { h.disconnect(); }
    }

}

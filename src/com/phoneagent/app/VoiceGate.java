package com.phoneagent.app;

import java.util.Arrays;

/**
 * Cuts the user's own speech out of everything the microphone hears. It compares the last moments of sound with the saved
 * voice sample several times a second, so it also works while other people keep talking. No Android imports, so it runs in JVM tests.
 */
final class VoiceGate {
    static final int RATE = 16000, BLOCK = 512;
    private static final int HOP = 6400, WINDOW = 24000, MIN = 12800, BEFORE = 6400, PAUSE = 11200, GONE = 20800, LONGEST = 25 * RATE, EDGE = 12800;
    static double EDGE_SLACK = 0.15;

    /** Chance from 0 to 1 that a block of sound is speech. */
    interface Speech { float chance(float[] block); }
    /** A list of numbers that describes who is talking. */
    interface Print { float[] of(float[] sound); }

    interface Out {
        /** The user started talking. */
        void started();
        /** What the user said, without what others said before or after. */
        void said(float[] sound, double match);
        /** The user seemed to start, but it was someone else. */
        void dropped();
        /** Someone else said something. */
        void other(double match);
    }

    private final Speech speech;
    private final Print print;
    private final float[] me;
    private final double limit;
    private final Out out;
    private float[] buf = new float[RATE * 30];
    private int len, lastSpeech, lastScored, from, mineEnd, passes, loud;
    private boolean active, mine, told;
    private double best, bestAny;

    /** "limit" is how alike the voices must be: 0.40 suits most people, higher is stricter. */
    VoiceGate(Speech s, Print p, float[] me, double limit, Out o) {
        speech = s;
        print = p;
        this.me = me;
        this.limit = limit;
        out = o;
    }

    /** Takes the next 512 samples. */
    void push(float[] block) {
        boolean talk = speech.chance(block) > 0.5f;
        if (len + block.length > buf.length) buf = Arrays.copyOf(buf, buf.length * 2);
        System.arraycopy(block, 0, buf, len, block.length);
        len += block.length;
        if (!active) {
            loud = talk ? loud + 1 : 0;
            if (loud < 2) { keep(BEFORE); return; }
            active = true;
            lastSpeech = len;
            lastScored = 0;
            begin();
            return;
        }
        if (talk) lastSpeech = len;
        int silence = len - lastSpeech;
        if (talk && len - lastScored >= HOP && len >= BEFORE + MIN) {
            lastScored = len;
            int start = Math.max(0, len - WINDOW);
            double m = match(start, len);
            bestAny = Math.max(bestAny, m);
            if (m >= limit) {
                if (!mine) { mine = true; from = Math.max(0, start - 3200); }
                passes++;
                best = Math.max(best, m);
                mineEnd = len;
                // One weak match can be chance, so wait for a second before interrupting anything.
                if (!told && (passes > 1 || m >= limit + 0.08)) { told = true; out.started(); }
            }
        }
        if (mine && (silence >= PAUSE || len - mineEnd >= GONE || len - from >= LONGEST)) {
            finish(silence);
            return;
        }
        if (!mine && silence >= PAUSE) {
            int end = Math.min(len, lastSpeech + 3200);
            // Words like "stop" are too short for the running check. They say less about the speaker, so the limit is a little lower.
            if (lastScored == 0 && end > 4800) {
                double m = match(0, end);
                if (m >= limit - 0.06) out.said(Arrays.copyOf(buf, end), m); else out.other(m);
            } else out.other(bestAny);
            idle();
        } else if (!mine && len > 10 * RATE) {
            keep(WINDOW);
            lastSpeech = lastScored = len;
        }
    }

    private void finish(int silence) {
        int end = Math.min(len, Math.min(lastSpeech, mineEnd + 8000) + 3200);
        // When others talk right before or after the user, cut their part off the edges.
        for (int i = 0; i < 3 && from > 0 && end - from > 2 * EDGE && match(from, from + EDGE) < limit - EDGE_SLACK; i++) from += EDGE / 2;
        for (int i = 0; i < 3 && silence < PAUSE && end - from > 2 * EDGE && match(end - EDGE, end) < limit - EDGE_SLACK; i++) end -= EDGE / 2;
        double m = Math.max(match(from, end), passes > 2 ? limit : 0);
        if (m >= limit && (passes > 1 || best >= limit + 0.08 || end - from < 2 * RATE)) out.said(Arrays.copyOfRange(buf, from, end), Math.max(m, best));
        else { if (told) out.dropped(); out.other(best); }
        if (silence >= PAUSE) { idle(); return; }
        // Someone else goes on talking: keep listening for the user from here.
        keep(HOP);
        lastSpeech = len;
        lastScored = 0;
        begin();
    }

    private void begin() { mine = told = false; passes = 0; best = bestAny = 0; }

    private void idle() {
        active = false;
        loud = 0;
        begin();
        keep(BEFORE);
    }

    private void keep(int samples) {
        if (len <= samples) return;
        System.arraycopy(buf, len - samples, buf, 0, samples);
        len = samples;
    }

    private double match(int a, int b) { return alike(print.of(Arrays.copyOfRange(buf, a, b)), me); }

    /** Cosine similarity: 1 means the same voice. */
    static double alike(float[] a, float[] b) {
        double s = 0, x = 0, y = 0;
        for (int i = 0; i < a.length; i++) { s += a[i] * b[i]; x += a[i] * a[i]; y += b[i] * b[i]; }
        return x == 0 || y == 0 ? 0 : s / Math.sqrt(x * y);
    }

    /** One print from several samples of the same person. */
    static float[] average(java.util.List<float[]> prints) {
        float[] sum = new float[prints.get(0).length];
        for (float[] p : prints) {
            double n = Math.sqrt(dot(p));
            for (int i = 0; i < sum.length; i++) sum[i] += p[i] / n;
        }
        return sum;
    }

    private static double dot(float[] a) { double s = 0; for (float v : a) s += v * v; return s; }
}

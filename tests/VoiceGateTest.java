package com.phoneagent.app;

import java.util.ArrayList;
import java.util.List;

/** Uses made-up "voices": the first sample of a block says who talks. 0 is silence, 1 is the user, 2 is someone else. */
public class VoiceGateTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    static final class Run implements VoiceGate.Out {
        final List<float[]> said = new ArrayList<>();
        int started, others;
        final VoiceGate g = new VoiceGate(b -> b[0] > 0 ? 1 : 0, s -> {
            float me = 0, other = 0;
            for (float v : s) if (v == 1) me++; else if (v == 2) other++;
            return new float[] {me, other};
        }, new float[] {1, 0}, 0.8, this);
        public void started() { started++; }
        public void said(float[] s, double m) { said.add(s); }
        public void dropped() {}
        public void other(double m) { others++; }
        Run talk(int who, double seconds) {
            float[] b = new float[VoiceGate.BLOCK];
            java.util.Arrays.fill(b, who);
            for (int i = 0; i < seconds * VoiceGate.RATE / VoiceGate.BLOCK; i++) g.push(b);
            return this;
        }
        double part(int who) {
            int n = 0, all = 0;
            for (float[] s : said) for (float v : s) if (v != 0) { all++; if (v == who) n++; }
            return all == 0 ? 0 : n / (double) all;
        }
    }

    public static void main(String[] a) {
        Run r = new Run().talk(0, 1).talk(1, 3).talk(0, 2);
        ok(r.said.size() == 1 && r.started == 1 && r.said.get(0).length > 2.8 * VoiceGate.RATE, "the user's sentence is passed on once and whole");
        r = new Run().talk(0, 1).talk(2, 4).talk(0, 2);
        ok(r.said.isEmpty() && r.started == 0 && r.others == 1, "another voice is ignored");
        r = new Run().talk(2, 6).talk(1, 3).talk(2, 6);
        ok(r.said.size() == 1 && r.part(1) > 0.75, "the user is found between people who never stop talking");
        r = new Run().talk(2, 60);
        ok(r.said.isEmpty(), "a minute of other people passes nothing on");
        r = new Run().talk(0, 1).talk(1, 0.5).talk(0, 2);
        ok(r.said.size() == 1, "a short word is heard");
        r = new Run().talk(0, 1).talk(2, 0.5).talk(0, 2);
        ok(r.said.isEmpty(), "a short word from someone else is ignored");
        r = new Run().talk(1, 2).talk(0, 0.4).talk(1, 2).talk(0, 2);
        ok(r.said.size() == 1, "a short breath does not split a sentence");
        r = new Run().talk(1, 2).talk(0, 2).talk(1, 2).talk(0, 2);
        ok(r.said.size() == 2, "two sentences stay two");
        r = new Run().talk(1, 60).talk(0, 2);
        ok(r.said.size() >= 2, "endless talking is passed on in parts");
        System.exit(failed == 0 ? 0 : 1);
    }
}

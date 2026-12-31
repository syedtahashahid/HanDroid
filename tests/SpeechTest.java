package com.phoneagent.app;

import java.util.ArrayList;
import java.util.List;

public class SpeechTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    public static void main(String[] a) {
        String own = "I opened the clock and your alarms are on the screen.";
        ok(Speech.withoutEcho("I opened the clock and your alarms", own).isEmpty(), "own voice ignored");
        ok(Speech.withoutEcho("I open the clock and your alarm are on", own).isEmpty(), "slightly misheard own voice ignored");
        ok(Speech.withoutEcho("no go back", own).equals("no go back"), "interruption kept");
        ok(Speech.withoutEcho("I opened the clock no wait go back please now thanks", own).equals("no wait go back please now thanks"), "echo removed before interruption");
        ok(Speech.withoutEcho("stop", own).equals("stop"), "stop heard while speaking");
        ok(Speech.withoutEcho("Open Clock.", "").equals("Open Clock."), "nothing spoken, nothing removed");
        ok(Speech.isStop("Stop.") && Speech.isStop("رک جاؤ") && !Speech.isStop("stop the alarm"), "stop phrases");
        ok(Speech.isBye("Thank you. You can close now. I do not need anything. Thank you so much."), "several closing phrases end the conversation");
        ok(!Speech.isBye("Okay, you can close that. Thank you.") && !Speech.isBye("thank you") && !Speech.isBye("you can close now the door app"), "closing one thing does not end it");
        ok(Speech.isBye("Goodbye!") && !Speech.isBye("say goodbye to Ali"), "goodbye phrases");
        ok(Speech.isYes("Yes") && Speech.isYes("جی ہاں") && !Speech.isYes("yes but the other one"), "yes phrases");
        ok(Speech.language("گھڑی کھول دی", "ur-PK").equals("ur-PK") && Speech.language("Opening Clock", "ur-PK").equals("en-US"), "voice follows script");
        ok(Speech.language("تم الفتح", "ar-SA").equals("ar-SA"), "Arabic stays Arabic");
        List<String> out = new ArrayList<>();
        Speech.Sentences s = new Speech.Sentences(out::add);
        for (String p : new String[] {"<thi", "nk>secret. plan. ", "</think>Open", "ing Clock. Then", " version 1.5 of it"}) s.add(p);
        ok(out.equals(List.of("Opening Clock.")), "first sentence spoken early, thinking hidden: " + out);
        s.end();
        ok(out.equals(List.of("Opening Clock.", "Then version 1.5 of it")), "rest spoken at the end: " + out);
        System.exit(failed == 0 ? 0 : 1);
    }
}

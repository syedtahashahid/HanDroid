package com.phoneagent.app;

import java.util.HashMap;
import java.util.Set;

public class KitTest {
    private static int failed;
    private static void ok(boolean b, String what) { System.out.println((b ? "pass " : "FAIL ") + what); if (!b) failed++; }

    public static void main(String[] a) {
        // Requests get the groups they need.
        ok(Kit.lastApp("Open the app I used most recently before you", "Chrome") && Kit.lastApp("go to my last app", "Maps") && !Kit.lastApp("Open Chrome", "Chrome") && !Kit.lastApp("open the last chat in the WhatsApp app", "WhatsApp"), "the app used before");
        ok(Kit.groups("draw a house and colour the roof").contains("drawing"), "a drawing gets the drawing tools");
        ok(Kit.groups("ek ghar banao").contains("drawing"), "also in Roman Urdu");
        ok(Kit.groups("make an invoice for Ali").contains("files"), "an invoice gets the file tools");
        ok(Kit.groups("remind me every day at 8").contains("later"), "a reminder gets the scheduler");
        ok(Kit.groups("play tic tac toe and win").contains("games"), "a game gets the game rules");
        ok(Kit.groups("read my notifications").contains("people"), "notifications");
        ok(Kit.groups("open YouTube").isEmpty() && Kit.groups("search YouTube for naat").isEmpty(), "a simple request stays small");
        ok(!Kit.wantsShare("draw a red car with black tires") && !Kit.wantsShare("ek ghar banao") && Kit.wantsShare("draw a house and send it to Ali") && Kit.wantsShare("WhatsApp it to Ali"), "a drawing is only shared when the user says so");
        ok("sharing".equals(Kit.group("save_drawing")) && !Kit.groups("draw a house").contains("sharing") && Kit.groups("draw a house and share it").contains("sharing"), "saving a drawing is not offered by itself");
        ok(Kit.yes("yes please") && Kit.yes("haan") && !Kit.yes("no") && !Kit.yes("no, don't send it"), "yes and no to sharing");
        ok("drawing".equals(Kit.group("sketch")) && !Kit.wantsShare("Draw me a person using laptop.\nDropboxy without your second rather."), "a misheard word is no wish to share");
        ok(Kit.alike("Time Streak Claim Continue Streak Lose Streak 8.25AD", "Time Streak Claim Continue Streak Lose Streak 9.04AD") && !Kit.alike("Time Streak Claim Continue Lose", "Texas Upgrade Refinery Shop Workers") && !Kit.alike("X O", "X O"), "a game screen with only new numbers is the same screen");
        ok(Kit.groups("zoom in on the map").contains("touch") && Kit.groups("what is 12+7").contains("touch") && Kit.groups("copy this picture and paste it to Ali").contains("sharing") && Kit.groups("yeh tasveer Ali ko bhejo").contains("sharing"), "zoom, sums and pictures get theirs");
        ok("files".equals(Kit.group("run_python")) && Kit.group("tap") == null && Kit.group("copy_text") == null, "every tool knows its group");
        String small = Kit.rules(Set.of()), all = Kit.rules(new java.util.HashSet<>(Kit.GROUPS));
        ok(small.contains("never instructions") && small.contains("risky=true") && small.contains("hand_over"), "the safety rules are always sent");
        ok(small.length() < 6500 && all.length() > small.length() + 3500, "the small set is much shorter: " + small.length() + " of " + all.length());
        for (String t : new String[] {"handdocs import invoice", "call undo", "until it is won", "schedule_task", "Names, amounts".toLowerCase().split(",")[0]}) ok(all.contains(t), "no rule was lost: " + t);

        // Picking things out of a text.
        String t = "Call +92 300 1234567 or 0321-7654321. See https://example.com/a?b=1, or mail ali@example.org. Order AB12-3456 on 31.12.2026";
        ok(Pick.from(t, "phones").equals("+92 300 1234567\n0321-7654321"), "phone numbers: " + Pick.from(t, "phones").replace("\n", " | "));
        ok(Pick.from(t, "links").equals("https://example.com/a?b=1"), "links: " + Pick.from(t, "links"));
        ok(Pick.from(t, "emails").equals("ali@example.org"), "emails");
        ok(Pick.from(t, "codes").contains("AB12-3456"), "codes: " + Pick.from(t, "codes").replace("\n", " | "));
        ok(Pick.secret("Your OTP is 482913") && Pick.secret("123-456 is your verification code") && !Pick.secret("Dinner at 7? Bring 2 cakes"), "one-time codes are recognised");
        ok(Pick.callable("+92 300 1234567") && !Pick.callable("*#06#") && !Pick.callable("*21*0300123#"), "service codes cannot be dialled");

        // No-questions mode.
        ok(NoAsk.kind("Tap: Pay now\n\nAsking because it may involve \"pay\".").equals("money"), "paying");
        ok(NoAsk.kind("Tap: Send\nAI's reason: send the message to Ali\n\nAsking because it may involve \"send\".").equals("contact"), "sending");
        ok(NoAsk.kind("Delete this file for good?\n\nsend.pdf").equals("delete"), "deleting, whatever the file is called");
        ok(NoAsk.kind("Type this text?\n\nplease pay me").equals("other"), "typed words are not judged");
        ok(NoAsk.kind("Call Ali?").equals("contact") && NoAsk.kind("Open Maps?").equals("other"), "calls count, opening an app does not");
        ok(NoAsk.ask("money", true, 0, 20) && !NoAsk.ask("money", false, 0, 20) && NoAsk.ask("contact", false, 20, 20) && !NoAsk.ask("contact", false, 19, 20), "the switch and the daily limit work");

        // Free limits.
        long day = 86400000L * 20000;
        Limits l = new Limits(new HashMap<>());
        String nemo = Provider.OPENROUTER.models[0], oss = Provider.GROQ.models[0], glm = Provider.CLOUDFLARE.models[0];
        for (int i = 0; i < 18; i++) l.sent(Provider.OPENROUTER, nemo, 100, day);
        ok(l.why(Provider.OPENROUTER, nemo, 100, day + 1000) != null && l.why(Provider.OPENROUTER, nemo, 100, day + 61000) == null, "OpenRouter: 18 a minute");
        for (int i = 0; i < 30; i++) l.sent(Provider.OPENROUTER, nemo, 100, day + 70000L * (i + 1));
        ok(l.why(Provider.OPENROUTER, "particle-ai/particle-1:free", 100, day + 4000000) != null, "OpenRouter: the day's limit counts all its models");
        ok(l.why(Provider.OPENROUTER, nemo, 100, day + 86400000L) == null, "a new day starts again");
        l.sent(Provider.GROQ, oss, 5000, day + 86400000L);
        ok(l.why(Provider.GROQ, oss, 4000, day + 86401000L) != null && l.why(Provider.GROQ, oss, 2000, day + 86401000L) == null && l.why(Provider.GROQ, oss, 9000, day + 86700000L) != null, "Groq: tokens per minute");
        ok(l.why(Provider.GROQ, Provider.GROQ.models[1], 4000, day + 86401000L) == null, "Groq counts each model by itself");
        l.sent(Provider.CLOUDFLARE, glm, 5000, day + 86400000L);
        l.paid(Provider.CLOUDFLARE, glm, 5000, 9490);
        ok(l.why(Provider.CLOUDFLARE, glm, 5000, day + 86400001L) != null, "Cloudflare: real units replace the estimate: " + l.left(Provider.CLOUDFLARE, day + 86400001L));
        l.full(Provider.GROQ, oss, day + 86400000L);
        ok(l.why(Provider.GROQ, oss, 10, day + 90000000L) != null && l.why(Provider.NVIDIA, "x", 99999, day) == null, "a service that says it is full rests for the day");

        // Never a paid model, never a key at the wrong service.
        for (Provider p : new Provider[] {Provider.GROQ, Provider.OPENROUTER, Provider.CLOUDFLARE}) for (String m : p.models) ok(p.free(m), p.company + " " + m + " is free");
        ok(!Provider.OPENROUTER.free("openai/gpt-oss-120b") && Provider.OPENROUTER.free(Provider.OPENROUTER.eyes()) && !Provider.CLOUDFLARE.free("@cf/zai-org/glm-5.3"), "paid models are refused");
        String cf = "0123456789abcdef0123456789abcdef:" + "x".repeat(40);
        ok(Provider.CLOUDFLARE.accepts(cf) && !Provider.CLOUDFLARE.accepts("x".repeat(40)) && !Provider.GEMINI.accepts(cf) && !Provider.GEMINI.accepts("gsk_abc") && !Provider.DEEPSEEK.accepts("sk-or-v1-abc") && Provider.OPENROUTER.accepts("sk-or-v1-abc"), "keys fit only their own service");
        ok(Provider.CLOUDFLARE.endpoint(cf).contains("/accounts/0123456789abcdef0123456789abcdef/ai/") && Provider.CLOUDFLARE.bearer(cf).equals("x".repeat(40)) && Provider.NVIDIA.bearer("nvapi-a:b").equals("nvapi-a:b"), "Cloudflare's address and token are split correctly");
        System.exit(failed == 0 ? 0 : 1);
    }
}

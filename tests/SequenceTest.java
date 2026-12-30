package com.phoneagent.app;

import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public class SequenceTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    static JSONObject s(String tool) throws Exception { return new JSONObject().put("tool", tool); }

    public static void main(String[] a) throws Exception {
        String ask = "Send report.csv to Creative Commons in whatsapp";
        JSONArray t = new JSONArray().put(s("open_app").put("name", "WhatsApp")).put(s("tap").put("label", "Attach #attach"))
            .put(s("open_file").put("value", "/sdcard/Download/report.csv").put("share", "WhatsApp"))
            .put(s("tap").put("label", "Creative Commons You: hi 3:28 #row")).put(s("tap").put("label", "Send #send").put("risky", true));
        JSONObject q = Sequence.make(ask, t);
        ok(q.getString("template").equals("Send {file} to {choice} in whatsapp"), "file and receiver become blanks: " + q.getString("template"));
        ok(q.getJSONArray("steps").length() == 3, "searching around before the last start is dropped");
        ok(!q.toString().contains("report.csv") && !q.toString().contains("You: hi"), "values and chat text are not saved");
        ok(q.getJSONArray("steps").getJSONObject(2).getBoolean("risky") && !q.getJSONArray("steps").getJSONObject(2).has("slot"), "Send stays a risky button");
        Map<String, String> v = Sequence.match(q, "send notes.pdf to Ali Khan in WhatsApp.");
        ok(v != null && v.get("file").equals("notes.pdf") && v.get("choice").equals("Ali Khan"), "other values are recognised");
        ok(Sequence.match(q, "Send a.pdf to Ali in whatsapp and call him") == null && Sequence.match(q, "Send a.pdf and b.pdf to Ali in whatsapp") == null, "longer requests go to the AI");
        ok(Sequence.match(q, "Send this file to Ali in whatsapp") == null && Sequence.match(q, "Open Clock") == null, "vague and other requests go to the AI");
        JSONObject pick = Sequence.bind(q, v).getJSONObject(1);
        ok(Sequence.find(pick, List.of("Search #s", "Ali Khan hello #row", "Ali Khan #other")) == 1, "the receiver is found by name and place");
        ok(Sequence.find(pick, List.of("Ali Khan hello #row", "Ali Khan 2 #row")) == -1, "two that fit are never guessed");
        ok(Sequence.find(pick, List.of("Ali Khan #row", "Ali Khan Office #row")) == 0, "the exact name wins");
        ok(Sequence.find(pick, List.of("Ali Khanum #row", "To: Ali Khan #row")) == -1, "part of a name does not count");
        ok(Sequence.find(Sequence.bind(q, v).getJSONObject(2), List.of("Send #send", "Send later #x")) == 0, "fixed buttons must be the same");
        boolean threw = false;
        try { Sequence.bind(q, Map.of("file", "x")); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "a missing value is refused");
        JSONObject f = Sequence.make("Send this file to Ali", t);
        ok(Sequence.match(f, "Send this file to Ali") == null && f.getJSONArray("slots").getJSONObject(0).getString("name").equals("file"), "a value the user did not name is left for the AI to fill in");
        JSONArray w = new JSONArray().put(s("open_app").put("name", "YouTube")).put(s("tap").put("label", "Search #q")).put(s("type_text").put("value", "cats").put("label", "old text #edit")).put(s("press").put("name", "enter"));
        JSONObject y = Sequence.make("Search cats on YouTube", w);
        ok(y.getString("template").equals("Search {text} on YouTube") && !y.toString().contains("old text"), "typed text becomes a blank");
        ok(Sequence.make("x", new JSONArray().put(s("open_app").put("name", "A")).put(s("swipe"))) == null, "unknown steps are not saved");
        ok(Sequence.make("x", new JSONArray().put(s("open_app").put("name", "A")).put(s("tap").put("label", "Wi-Fi #w").put("switch", true))) == null, "switches are never repeated");
        System.exit(failed == 0 ? 0 : 1);
    }
}

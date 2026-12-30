package com.phoneagent.app;

import java.io.File;
import java.nio.file.Files;
import org.json.JSONObject;

/** Needs a real org.json on the class path; see build.sh. */
public class ChatsTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    static JSONObject item(String t, String text) { return new JSONObject().put("t", t).put("text", text); }
    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("chats").toFile();
        Chats s = new Chats(dir);
        JSONObject c = Chats.create(5);
        c.getJSONArray("items").put(item("user", "Open  Clock")).put(item("agent", "Opening Clock.")).put(item("task", "").put("status", "running").put("steps", "x"));
        s.save("c5", c.toString());
        JSONObject d = Chats.create(9);
        d.getJSONArray("items").put(item("user", "گانا چلاؤ"));
        s.save("c9", d.toString());
        s.save("c7", Chats.create(7).toString());
        ok(s.list("").size() == 2 && s.list("").get(0).id.equals("c9"), "newest first, empty chats hidden");
        ok(s.list("clock").size() == 1 && s.list("clock").get(0).title.equals("Open Clock"), "search and title");
        ok(Chats.recap(c, 12).equals("User: Open  Clock\nYou: Opening Clock."), "recap has both sides");
        ok(Chats.repair(c) && c.getJSONArray("items").getJSONObject(2).getString("status").equals("interrupted") && !Chats.repair(c), "cut-off task marked once");
        Files.write(new File(dir, "c5.json").toPath(), "{broken".getBytes());
        ok(s.load("c5") == null && s.list("").size() == 1, "damaged chat does not break the list");
        s.delete("c9");
        ok(s.list("").isEmpty(), "delete");
        boolean threw = false;
        try { s.save("../x", "{}"); } catch (Exception e) { threw = true; }
        ok(threw, "file names are checked");
        System.exit(failed == 0 ? 0 : 1);
    }
}

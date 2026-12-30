package com.phoneagent.app;

import org.json.JSONObject;

/** Needs a real org.json on the class path; see build.sh. */
public class StreamTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    static String chunk(String delta) { return "{\"choices\":[{\"delta\":" + delta + ",\"finish_reason\":null}]}"; }
    public static void main(String[] a) throws Exception {
        StreamReply r = new StreamReply();
        String seen = "";
        for (String c : new String[] {"{\"choices\":[]}", chunk("{\"role\":\"assistant\",\"content\":null,\"reasoning_content\":\"hm\"}"),
            chunk("{\"content\":\"Opening \"}"), chunk("{\"content\":\"Clock.\"}"),
            chunk("{\"tool_calls\":[{\"index\":0,\"id\":\"x1\",\"function\":{\"name\":\"open_app\",\"arguments\":\"\"}}]}"),
            chunk("{\"tool_calls\":[{\"index\":0,\"id\":null,\"function\":{\"name\":null,\"arguments\":\"{\\\"name\\\":\"}}]}"),
            chunk("{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"Clock\\\"}\"}}]}"),
            "{\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}"}) seen += r.add(new JSONObject(c));
        JSONObject m = r.message(), call = m.getJSONArray("tool_calls").getJSONObject(0), f = call.getJSONObject("function");
        ok(seen.equals("Opening Clock.") && m.getString("content").equals(seen), "text joined");
        ok(call.getString("id").equals("x1") && f.getString("name").equals("open_app"), "tool call named");
        ok(new JSONObject(f.getString("arguments")).getString("name").equals("Clock"), "arguments joined");
        ok(m.getString("reasoning_content").equals("hm") && r.finish.equals("tool_calls"), "reasoning and finish kept");
        boolean threw = false;
        try { new StreamReply().add(new JSONObject("{\"error\":{\"message\":\"busy\"}}")); } catch (Exception e) { threw = true; }
        ok(threw, "error inside a stream is reported");
        System.exit(failed == 0 ? 0 : 1);
    }
}

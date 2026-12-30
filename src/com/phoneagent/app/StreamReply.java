package com.phoneagent.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Joins the pieces of a streamed reply back into one assistant message. */
final class StreamReply {
    private final StringBuilder content = new StringBuilder(), reasoning = new StringBuilder();
    private final JSONArray calls = new JSONArray();
    String finish = "";
    /** Token counts, when the service sends them. */
    JSONObject usage;

    /** Adds one chunk and returns its new visible text, which may be empty. */
    String add(JSONObject chunk) throws JSONException {
        if (chunk.has("error")) throw new JSONException("The AI service reported an error: " + chunk.opt("error"));
        if (chunk.optJSONObject("usage") != null) usage = chunk.optJSONObject("usage");
        JSONArray choices = chunk.optJSONArray("choices");
        if (choices == null || choices.length() == 0) return "";
        JSONObject choice = choices.getJSONObject(0);
        if (!choice.isNull("finish_reason")) finish = choice.optString("finish_reason");
        JSONObject d = choice.optJSONObject("delta");
        if (d == null) return "";
        reasoning.append(text(d, "reasoning_content"));
        String t = text(d, "content");
        content.append(t);
        JSONArray parts = d.optJSONArray("tool_calls");
        for (int i = 0; parts != null && i < parts.length(); i++) addCall(parts.getJSONObject(i), i);
        return t;
    }

    /** True once there is something to say or do, not just an opening packet or hidden thinking. */
    boolean started() { return calls.length() > 0 || !content.toString().trim().isEmpty(); }

    private void addCall(JSONObject p, int position) throws JSONException {
        int n = p.optInt("index", position);
        if (n < 0 || n > 20) throw new JSONException("bad tool call index");
        while (calls.length() <= n) calls.put(new JSONObject().put("id", "").put("type", "function")
            .put("function", new JSONObject().put("name", "").put("arguments", "")));
        JSONObject call = calls.getJSONObject(n), f = call.getJSONObject("function");
        if (!text(p, "id").isEmpty()) call.put("id", text(p, "id"));
        JSONObject g = p.optJSONObject("function");
        if (g == null) return;
        if (f.getString("name").isEmpty()) f.put("name", text(g, "name"));
        f.put("arguments", f.getString("arguments") + text(g, "arguments"));
    }

    private static String text(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k); }

    JSONObject message() throws JSONException {
        JSONObject m = new JSONObject().put("role", "assistant").put("content", content.toString());
        if (reasoning.length() > 0) m.put("reasoning_content", reasoning.toString());
        for (int i = 0; i < calls.length(); i++)
            if (calls.getJSONObject(i).getString("id").isEmpty()) calls.getJSONObject(i).put("id", "call_" + i);
        if (calls.length() > 0) m.put("tool_calls", calls);
        return m;
    }
}

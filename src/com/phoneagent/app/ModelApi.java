package com.phoneagent.app;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Minimal client for POST /chat/completions with images and tools. Asks a second model when the first is slow. */
final class ModelApi {
    private final Provider provider;
    private final String key;
    private final Consumer<String> status;
    private final String[] models;
    private final int rounds;
    private volatile boolean cancelled, redirected;
    /** Leave the race at the first refusal, because a backup service is ready. */
    private boolean early;
    private int current;
    /** Model to use for requests with a picture, or null for the usual order. */
    String pictureModel;
    /** Told when another model than the first one answered, so it can be tried first next time. */
    Consumer<String> onWinner = m -> { };

    interface Meter { void add(String model, long ms, int in, int out, boolean exact); }

    /** Told how long each used reply took and how big it was. */
    Meter meter = (m, ms, in, out, x) -> { };
    /** How long a model may stay silent before the next one is asked as well. */
    long patience = 2500;
    private final Object raceLock = new Object();

    /** The user spoke while the AI was thinking, so its answer is no longer wanted. */
    static final class Redirected extends Exception {}

    ModelApi(Provider provider, String key, Consumer<String> status, String[] models) { this(provider, key, status, models, 3); }

    ModelApi(Provider provider, String key, Consumer<String> status, String[] models, int rounds) {
        this.provider = provider;
        this.key = key;
        this.status = status;
        this.models = models;
        this.rounds = rounds;
    }

    void cancel() { cancelled = true; }

    /** Gives up the request in progress. */
    void redirect() { redirected = true; Runnable r = onRedirect; if (r != null) r.run(); }

    /** Told at the same moment. */
    volatile Runnable onRedirect;

    void ready() { redirected = false; }

    /** Other services, asked one after the other when this one is busy. */
    final List<ModelApi> helpers = new ArrayList<>();
    private ModelApi parent;

    void helper(ModelApi h) { h.parent = this; helpers.add(h); }

    /** Another service only gets the plain conversation: extra fields of one service are errors at the next. */
    static JSONArray plain(JSONArray messages) throws JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.getJSONObject(i), n = new JSONObject();
            for (String k : new String[] {"role", "content", "tool_call_id"}) if (m.has(k)) n.put(k, m.get(k));
            JSONArray calls = m.optJSONArray("tool_calls");
            if (calls != null && calls.length() > 0) {
                JSONArray c = new JSONArray();
                for (int k = 0; k < calls.length(); k++) {
                    JSONObject f = calls.getJSONObject(k).getJSONObject("function");
                    c.put(new JSONObject().put("id", calls.getJSONObject(k).optString("id", "call_" + k)).put("type", "function")
                        .put("function", new JSONObject().put("name", f.getString("name")).put("arguments", f.optString("arguments", "{}"))));
                }
                n.put("tool_calls", c);
            }
            if (!n.has("content")) n.put("content", calls == null ? "" : JSONObject.NULL);
            out.put(n);
        }
        return out;
    }

    /** The first useful answer from another service, or null. */
    private JSONObject help(JSONArray messages, JSONArray tools, Provider.Job job) throws Exception {
        JSONArray plain = helpers.isEmpty() ? null : plain(messages);
        for (ModelApi h : helpers) {
            stopped();
            List<String> order = new ArrayList<>(List.of(h.models));
            order.removeIf(ModelApi::resting);
            if (order.isEmpty()) continue;
            Try t = h.race(order, plain, tools, job, null);
            if (t.message == null) { Log.w("PhoneAgent", h.provider + " could not help: " + t.code); continue; }
            count(t);
            Log.w("PhoneAgent", h.provider + " helped out");
            return plain(new JSONArray().put(t.message)).getJSONObject(0);
        }
        return null;
    }

    private void count(Try t) {
        // Without exact counts, four bytes per token is a fair estimate.
        boolean exact = t.usage != null && t.usage.optInt("prompt_tokens") > 0;
        meter.add(t.model, t.ms, exact ? t.usage.optInt("prompt_tokens") : t.sent / 4,
            exact ? t.usage.optInt("completion_tokens") : t.message.toString().length() / 4, exact);
    }

    private void stopped() throws InterruptedException, Redirected {
        if (cancelled) throw new InterruptedException();
        if (redirected) throw new Redirected();
        if (parent != null) parent.stopped();
    }

    private void pause(long ms) throws InterruptedException, Redirected {
        for (long end = System.currentTimeMillis() + ms; System.currentTimeMillis() < end; Thread.sleep(100)) stopped();
    }

    JSONObject chat(JSONArray messages, JSONArray tools) throws Exception { return chat(messages, tools, false, null, null); }

    JSONObject chat(JSONArray messages, JSONArray tools, boolean picture, Consumer<String> onText) throws Exception {
        return chat(messages, tools, picture, null, onText);
    }

    /** Orders models for a turn, placing the job-preferred model first when applicable. */
    static List<String> orderFor(Provider provider, String[] models, int current, boolean picture, String pictureModel, Provider.Job job) {
        List<String> order = new ArrayList<>();
        if (picture && pictureModel != null) {
            order.add(pictureModel);
            return order;
        }
        // On control turns whichever of the two best models answered last stays first, so a slow one is not waited for at every step.
        String preferred = (provider != null && !picture && job != Provider.Job.CONTROL) ? provider.modelFor(job) : null;
        if (preferred != null) order.add(preferred);
        for (int i = 0; i < models.length; i++) {
            String m = models[(current + i) % models.length];
            if (picture && provider == Provider.NVIDIA && "nvidia/nemotron-3-ultra-550b-a55b".equals(m)) continue;
            if (!order.contains(m)) order.add(m);
        }
        if (order.isEmpty() && models.length > 0) order.add(models[0]);
        return order;
    }

    /** Returns the assistant message exactly as sent, so reasoning_content and thought signatures are passed back. */
    JSONObject chat(JSONArray messages, JSONArray tools, boolean picture, Provider.Job job, Consumer<String> onText) throws Exception {
        for (int round = 1; ; round++) {
            stopped();
            List<String> order = orderFor(provider, models, current, picture, pictureModel, job);
            // A model that has just failed goes last, instead of costing every step a failed request.
            order.sort(java.util.Comparator.comparing(ModelApi::resting));
            // The best model is resting: a quick backup service is better than this service's slower models.
            boolean helped = false;
            if (!picture && !helpers.isEmpty() && resting(models[0])) {
                JSONObject m = help(messages, tools, job);
                if (m != null) return m;
                helped = true;
            }
            early = !picture && !helped && !helpers.isEmpty();
            Try t = race(order, provider.limited() ? plain(messages) : messages, tools, job, onText);
            if (t.message == null && t.early) {
                JSONObject m = help(messages, tools, job);
                if (m != null) return m;
                // No backup could answer, so this service's other models get their turn.
                early = false;
                order.sort(java.util.Comparator.comparing(ModelApi::resting));
                t = race(order, provider.limited() ? plain(messages) : messages, tools, job, onText);
                helped = true;
            }
            if (t.message != null) {
                count(t);
                for (int i = 0; i < models.length; i++) if (models[i].equals(t.model) && i != current && !picture && i < 2) {
                    // Only the two best stay in charge after helping out; the others are for emergencies.
                    current = i;
                    onWinner.accept(t.model);
                }
                return t.message;
            }
            boolean retry = t.code == 0 || t.code == 429 || t.code >= 500;
            if ((retry || t.code == 402 || t.code == 413) && !picture && !helped) {
                JSONObject m = help(messages, tools, job);
                if (m != null) return m;
            }
            if (retry && round < rounds && !picture) {
                // Free tiers allow few requests per minute, so wait longer when rate limited.
                long wait = (t.code == 429 ? 15000L : 2000L) * round;
                status.accept(provider.company + (t.code == 429 ? " rate limit" : " is not answering") + ": retrying in " + wait / 1000 + " s");
                pause(wait);
                continue;
            }
            if (t.code == 0) throw new IOException("Network problem: " + t.text);
            if (t.code == 200) throw new IOException(t.text);
            if (t.code == 401) throw new IOException(provider.company + " rejected the API key");
            if (t.code == 402) throw new IOException("Your " + provider.company + " account has no balance");
            if (t.code == 429) throw new IOException(provider.company + " usage limit reached. Try again later. " + brief(t.text));
            throw new IOException(provider.company + " error " + t.code + ": " + brief(t.text));
        }
    }

    /** Models that failed on the server's side, and until when they are avoided. */
    private static final java.util.Map<String, Long> RESTING = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long REST_MS = 90000;

    static boolean resting(String model) { Long until = RESTING.get(model); return until != null && System.currentTimeMillis() < until; }

    /** One request to one model. */
    private static final class Try {
        String model, text = "";
        int code;
        JSONObject message;
        HttpURLConnection connection;
        final AtomicBoolean wanted = new AtomicBoolean(true);
        volatile boolean finished, early;
        JSONObject usage;
        long ms;
        int sent, tokens;
    }

    /** Asks the models in order, adding the next one when all so far are slow or failed. The first to answer wins. */
    private Try race(List<String> order, JSONArray messages, JSONArray tools, Provider.Job job, Consumer<String> onText) throws Exception {
        List<Try> tries = new ArrayList<>();
        AtomicReference<Try> winner = new AtomicReference<>();
        long nextAt = 0, began = System.currentTimeMillis();
        try {
            while (true) {
                stopped();
                Try w = winner.get();
                if (w != null && w.finished) {
                    if (w.message != null) return w;
                    winner.compareAndSet(w, null);
                }
                int running = 0;
                Try best = null;
                for (Try t : tries) {
                    if (!t.finished) running++;
                    else if (t.message != null && winner.get() == t) return t;
                    else if (best == null || rank(t.code) > rank(best.code)) best = t;
                }
                // A wrong key or an empty account fails the same way on every model.
                if (best != null && (best.code == 401 || best.code == 402)) return best;
                if (early && best != null && running == 0 && winner.get() == null && (best.code == 429 || best.code >= 500)) {
                    best.early = true;
                    return best;
                }
                boolean more = tries.size() < order.size();
                if (running == 0 && !more) return best;
                long now = System.currentTimeMillis();
                if (!helpers.isEmpty() && winner.get() == null && running > 0 && now - began > 12000) {
                    // Nobody has said a word yet, so another service is asked instead of waiting on.
                    for (Try t : tries) if (!t.finished) RESTING.put(t.model, now + REST_MS);
                    Try late = new Try();
                    late.text = provider.company + " did not answer";
                    return late;
                }
                if (more && winner.get() == null && (running == 0 || now >= nextAt)) {
                    if (!tries.isEmpty()) Log.w("PhoneAgent", "also asking " + order.get(tries.size()));
                    Try t = new Try();
                    t.model = order.get(tries.size());
                    byte[] body = request(t.model, messages, tools, onText != null);
                    t.tokens = tokens(messages, body.length);
                    tries.add(t);
                    String no = !provider.free(t.model) ? "This model is not free" : Quota.book.why(provider, t.model, t.tokens + (provider == Provider.GROQ ? 1500 : 0), now);
                    if (no != null) {
                        t.code = 429;
                        t.text = no;
                        t.finished = true;
                        continue;
                    }
                    Quota.book.sent(provider, t.model, t.tokens, now);
                    new Thread(() -> send(t, body, winner, onText), "request").start();
                    nextAt = provider.limited() ? Long.MAX_VALUE : now + patience;
                    continue;
                }
                long waitMs = (more && winner.get() == null) ? Math.max(10L, Math.min(200L, nextAt - now)) : 100L;
                synchronized (raceLock) { raceLock.wait(waitMs); }
            }
        } finally {
            // Closing can wait for the network, so it never happens on this thread.
            new Thread(() -> {
                for (Try t : tries) {
                    HttpURLConnection c = t.connection;
                    if (!t.finished && c != null) c.disconnect();
                }
            }).start();
            for (Try t : tries) t.wanted.set(false);
        }
    }

    private static int rank(int code) { return code == 401 || code == 402 ? 4 : code == 429 ? 3 : code >= 500 || code == 0 ? 2 : 1; }

    /** A rough size. Pictures are counted by the service per picture, not per letter. */
    private static int tokens(JSONArray messages, int bytes) {
        String last = messages.length() == 0 ? "" : messages.opt(messages.length() - 1).toString();
        return last.contains("data:image") ? 1500 : Math.round(bytes / 3.8f);
    }

    private byte[] request(String model, JSONArray messages, JSONArray tools, boolean stream) throws JSONException {
        JSONObject r = new JSONObject().put("model", model).put("messages", messages).put("stream", stream).put("max_tokens", provider == Provider.GROQ ? 1500 : provider.limited() ? 3000 : 8192);
        if (tools.length() > 0) r.put("tools", tools);
        if (provider == Provider.OPENROUTER) r.put("reasoning", new JSONObject().put("effort", "low"));
        else if (provider == Provider.CLOUDFLARE && model.contains("qwen")) r.put("chat_template_kwargs", new JSONObject().put("enable_thinking", false));
        else if (provider.limited()) r.put("reasoning_effort", "low");
        // Some NVIDIA models have an on/off switch, or fixed thinking, instead of effort levels.
        if (model.startsWith("stepfun-ai/")) r.put("chat_template_kwargs", new JSONObject().put("enable_thinking", true));
        else if (model.startsWith("qwen/")) r.put("chat_template_kwargs", new JSONObject().put("enable_thinking", false));
        else r.put("reasoning_effort", "low");
        return r.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void send(Try t, byte[] body, AtomicReference<Try> winner, Consumer<String> onText) {
        long began = System.currentTimeMillis();
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(provider.endpoint(key)).openConnection();
            t.connection = c;
            c.setConnectTimeout(15000);
            c.setReadTimeout(models.length > 1 ? 30000 : rounds == 1 ? 45000 : 90000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + provider.bearer(key));
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
            int code = c.getResponseCode();
            if (code == 200 && String.valueOf(c.getContentType()).contains("event-stream")) {
                StreamReply reply = new StreamReply();
                readStream(c.getInputStream(), reply, t.wanted, () -> {
                    // The first model to say anything wins; the others are ignored from here on.
                    if (!winner.compareAndSet(null, t) && winner.get() != t) t.wanted.set(false);
                }, onText);
                if (!t.wanted.get() || !winner.compareAndSet(null, t) && winner.get() != t) return;
                if ("length".equals(reply.finish)) { t.text = "The AI reply was cut off"; t.code = 200; return; }
                t.usage = reply.usage;
                t.message = reply.message();
            } else {
                String text = read(code < 400 ? c.getInputStream() : c.getErrorStream());
                t.text = text;
                if (code == 200) {
                    t.usage = new JSONObject(text).optJSONObject("usage");
                    JSONObject choice = new JSONObject(text).getJSONArray("choices").getJSONObject(0);
                    if ("length".equals(choice.optString("finish_reason"))) { t.text = "The AI reply was cut off"; t.code = 200; return; }
                    if (winner.compareAndSet(null, t)) t.message = choice.getJSONObject("message");
                }
            }
            if (t.usage != null) Quota.book.paid(provider, t.model, t.tokens, t.usage.optDouble("neurons", 0));
            if (provider.limited() && code == 429 && t.text.matches("(?is).*(per[- ]day|daily).*")) Quota.book.full(provider, t.model, System.currentTimeMillis());
            // 202 means "still queued", which is as good as unavailable here.
            t.code = code == 202 ? 503 : code;
            if (t.code == 429 || t.code >= 500) RESTING.put(t.model, System.currentTimeMillis() + REST_MS); else if (t.code == 200) RESTING.remove(t.model);
            if (t.code >= 500) Log.w("PhoneAgent", "server said: " + brief(t.text).replaceAll("\\s+", " "));
            // Codes and timings only: never keys, tasks or screen content.
            Log.w("PhoneAgent", t.model + " HTTP " + code + " in " + (System.currentTimeMillis() - began) + " ms, sent " + body.length / 1024 + " KB");
        } catch (Exception e) {
            t.code = 0;
            t.text = String.valueOf(e.getMessage());
            if (t.wanted.get()) Log.w("PhoneAgent", t.model + " network error " + e.getClass().getSimpleName() + " after " + (System.currentTimeMillis() - began) + " ms");
        } finally {
            HttpURLConnection c = t.connection;
            // Keep pooled keep-alive sockets open on clean 200 OK completions; only force-disconnect on aborted/error paths.
            if (c != null && (t.code != 200 || !t.wanted.get())) c.disconnect();
            t.ms = System.currentTimeMillis() - began;
            t.sent = body.length;
            t.finished = true;
            synchronized (raceLock) { raceLock.notifyAll(); }
        }
    }

    private static void readStream(InputStream in, StreamReply reply, AtomicBoolean wanted, Runnable first, Consumer<String> onText) throws IOException, JSONException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            boolean ended = false;
            for (String line; !ended && (line = r.readLine()) != null; ) {
                if (!wanted.get()) return;
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if (data.equals("[DONE]")) { ended = true; continue; }
                String t = reply.add(new JSONObject(data));
                if (reply.started()) first.run();
                if (!t.isEmpty() && wanted.get()) onText.accept(t);
            }
            if (!ended && reply.finish.isEmpty()) throw new IOException("the reply ended early");
        }
    }

    private static String brief(String s) { return s.substring(0, Math.min(300, s.length())); }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = s.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }
}

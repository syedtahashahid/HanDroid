package com.phoneagent.app;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Counts what each free service has been asked today, and stops a little before its limit. No Android imports, so it runs in JVM tests. */
final class Limits {
    static final int GROQ_DAY = 95, GROQ_TOKENS = 7900, ROUTER_DAY = 48, ROUTER_MINUTE = 18, CLOUD_UNITS = 9500;
    private final Map<String, Long> used;
    private final Map<String, ArrayDeque<long[]>> minute = new HashMap<>();
    /** Called after every change, to store the numbers. */
    Runnable changed = () -> { };

    Limits(Map<String, Long> used) { this.used = used; }

    /** The services start a new day at midnight UTC. */
    private void today(long now) {
        long d = now / 86400000L;
        if (used.getOrDefault("day", -1L) == d) return;
        used.clear();
        used.put("day", d);
    }

    private long get(String k) { return used.getOrDefault(k, 0L); }

    private static String slot(Provider p, String model) { return p == Provider.GROQ ? p.name() + "|" + model : p.name(); }

    /** Cloudflare counts "neurons"; these are its measured prices per token. */
    static double units(String model, int in, int out) {
        return model.contains("glm-4.7-flash") ? in * .0055 + out * .0365 : model.contains("qwen3.8") ? in * .041 + out * .291 : in * .032 + out * .07;
    }

    /** Null when the request fits, else why not. */
    synchronized String why(Provider p, String model, int tokens, long now) {
        today(now);
        String s = slot(p, model);
        if (get("full|" + s) > 0) return p.company + "'s free limit for today is used up";
        ArrayDeque<long[]> q = minute.computeIfAbsent(s, k -> new ArrayDeque<>());
        while (!q.isEmpty() && now - q.peek()[0] > 60000) q.poll();
        long sum = 0;
        for (long[] x : q) sum += x[1];
        switch (p) {
            case GROQ:
                return get(s) >= GROQ_DAY ? "Groq's free limit for today is used up" : sum + tokens > GROQ_TOKENS ? "This is too much for Groq's free limit per minute" : null;
            case OPENROUTER:
                return get(s) >= ROUTER_DAY ? "OpenRouter's free limit for today is used up" : q.size() >= ROUTER_MINUTE ? "OpenRouter's free limit per minute is reached" : null;
            case CLOUDFLARE:
                return get(s) + units(model, tokens, 300) > CLOUD_UNITS ? "Cloudflare's free limit for today is used up" : null;
            default: return null;
        }
    }

    /** Counts a request when it is sent, because failed ones count too. */
    synchronized void sent(Provider p, String model, int tokens, long now) {
        today(now);
        String s = slot(p, model);
        minute.computeIfAbsent(s, k -> new ArrayDeque<>()).add(new long[] {now, tokens});
        used.merge(s, p == Provider.CLOUDFLARE ? Math.round(units(model, tokens, 300)) : 1L, Long::sum);
        changed.run();
    }

    /** Puts the real price in the place of the estimate. */
    synchronized void paid(Provider p, String model, int tokens, double units) {
        if (p != Provider.CLOUDFLARE || units <= 0) return;
        used.merge(slot(p, model), Math.round(units) - Math.round(units(model, tokens, 300)), Long::sum);
        changed.run();
    }

    /** The service itself says that today's limit is reached. */
    synchronized void full(Provider p, String model, long now) {
        today(now);
        used.put("full|" + slot(p, model), 1L);
        changed.run();
    }

    /** One line for the settings, or an empty string for services without a daily limit. */
    synchronized String left(Provider p, long now) {
        today(now);
        boolean full = get("full|" + slot(p, p.models[0])) > 0;
        switch (p) {
            case GROQ: return Math.max(0, full ? 0 : 100 - get(slot(p, p.models[0]))) + " of 100 requests left today";
            case OPENROUTER: return Math.max(0, full ? 0 : 50 - get(p.name())) + " of 50 requests left today";
            case CLOUDFLARE: return Math.max(0, full ? 0 : 10000 - get(p.name())) + " of 10000 units left today";
            default: return "";
        }
    }
}

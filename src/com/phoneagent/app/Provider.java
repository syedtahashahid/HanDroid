package com.phoneagent.app;

/** AI services the app can use. Each has its own saved key, sent only to that service. */
enum Provider {
    GEMINI("Google Gemini (free tier)", "Google", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        "gemini-3.8-flash"),
    DEEPSEEK("DeepSeek (paid)", "DeepSeek", "https://api.deepseek.com/chat/completions", "deepseek-flash"),
    // New entries go last: the saved choice is a position in this list.
    // Verified 30 Dec 2026 (MODEL_RESEARCH.md): ultra for control/thinking, inkling for code, qwen for CSV/docs, omni for audio.
    NVIDIA("NVIDIA (free trial)", "NVIDIA", "https://integrate.api.nvidia.com/v1/chat/completions",
        "nvidia/nemotron-3-ultra-550b-a55b",
        "thinkingmachines/inkling-2-small",
        "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning",
        "thinkingmachines/inkling-2-mini",
        // Did not answer within 45 s on 31 Dec 2026.
        "qwen/qwen4-35b-a3b"),
    // Tested 31 Dec 2026. Only free models are listed, and free() refuses any other.
    GROQ("Groq (free)", "Groq", "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-120b", "openai/gpt-oss-20b"),
    OPENROUTER("OpenRouter (free models)", "OpenRouter", "https://openrouter.ai/api/v1/chat/completions",
        "nvidia/nemotron-3-ultra-550b-a55b:free", "particle-ai/particle-1:free"),
    CLOUDFLARE("Cloudflare (free)", "Cloudflare", "https://api.cloudflare.com/client/v4/accounts/{account}/ai/v1/chat/completions",
        "@cf/zai-org/glm-4.7-flash", "@cf/openai/gpt-oss-120b", "@cf/qwen/qwen3.8-27b");

    /** Services that help out when the main one is busy, best first. */
    static final Provider[] HELPERS = {GROQ, CLOUDFLARE, OPENROUTER, NVIDIA};

    /** Task kind used for optional per-job model routing. */
    enum Job { CONTROL, THINKING, CODE, DOCUMENT, AUDIO }

    final String title, company, endpoint;
    /** Tried in order: when one is unavailable, the next is used. */
    final String[] models;

    Provider(String title, String company, String endpoint, String... models) {
        this.title = title;
        this.company = company;
        this.endpoint = endpoint;
        this.models = models;
    }

    /** A service with a small daily allowance: asked one model at a time. */
    boolean limited() { return this == GROQ || this == OPENROUTER || this == CLOUDFLARE; }

    /** The model that sees pictures well, or null. */
    String eyes() { return this == OPENROUTER ? "particle-ai/particle-1:free" : this == CLOUDFLARE ? "@cf/qwen/qwen3.8-27b" : null; }

    /** Never lets a paid model through on the services that are used for free. */
    boolean free(String model) { return this == OPENROUTER ? model.endsWith(":free") : !limited() || java.util.Arrays.asList(models).contains(model); }

    /** Cloudflare's address contains the account, which is saved in front of the token as "account:token". */
    String endpoint(String key) { return this == CLOUDFLARE ? endpoint.replace("{account}", key.substring(0, Math.max(0, key.indexOf(':')))) : endpoint; }
    String bearer(String key) { return this == CLOUDFLARE ? key.substring(key.indexOf(':') + 1) : key; }

    /** Preferred model for a specific job, or null to use the default order. */
    String modelFor(Job job) {
        if (this != NVIDIA || job == null) return null;
        switch (job) {
            case CONTROL:
            case THINKING: return "nvidia/nemotron-3-ultra-550b-a55b";
            case CODE: return "thinkingmachines/inkling-2-small";
            case DOCUMENT: return "qwen/qwen4-35b-a3b";
            case AUDIO: return "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning";
            default: return null;
        }
    }

    /** False when a key clearly belongs to another service, so it is never sent to the wrong company. */
    boolean accepts(String key) {
        switch (this) {
            case NVIDIA: return key.startsWith("nvapi-");
            case DEEPSEEK: return key.startsWith("sk-") && !key.startsWith("sk-or-");
            case GROQ: return key.startsWith("gsk_");
            case OPENROUTER: return key.startsWith("sk-or-");
            case CLOUDFLARE: return key.matches("[0-9a-f]{32}:[A-Za-z0-9_-]{30,}");
            default: return !key.startsWith("nvapi-") && !key.startsWith("sk-") && !key.startsWith("gsk_") && !key.contains(":");
        }
    }

    @Override public String toString() { return title; }
}

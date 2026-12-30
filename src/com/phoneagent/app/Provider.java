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
        "qwen/qwen4-35b-a3b",
        "thinkingmachines/inkling-2-mini",
        "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning");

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
            case DEEPSEEK: return key.startsWith("sk-");
            default: return !key.startsWith("nvapi-") && !key.startsWith("sk-");
        }
    }

    @Override public String toString() { return title; }
}

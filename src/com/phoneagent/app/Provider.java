package com.phoneagent.app;

/** AI services the app can use. Each has its own saved key, sent only to that service. */
enum Provider {
    GEMINI("Google Gemini (free tier)", "Google", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        "gemini-3.8-flash"),
    DEEPSEEK("DeepSeek (paid)", "DeepSeek", "https://api.deepseek.com/chat/completions", "deepseek-flash"),
    // New entries go last: the saved choice is a position in this list.
    NVIDIA("NVIDIA (free trial)", "NVIDIA", "https://integrate.api.nvidia.com/v1/chat/completions",
        "nvidia/nemotron-3.5-super-vl-120b-a12b", "thinkingmachines/inkling-2-small", "qwen/qwen4-35b-a3b",
        "stepfun-ai/step-5-preview");

    final String title, company, endpoint;
    /** Tried in order: when one is unavailable, the next is used. All accept images and tools. */
    final String[] models;

    Provider(String title, String company, String endpoint, String... models) {
        this.title = title;
        this.company = company;
        this.endpoint = endpoint;
        this.models = models;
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

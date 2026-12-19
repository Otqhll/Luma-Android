package org.telegram.lumaassistant;

/** Fixed catalog only. Length and SHA-256 come from pinned publisher LFS pointers. */
public enum ModelSpec {
    LITE("qwen25-05b-q8-1280", 546_660_344L, 1280, 960, 2048, 5, 1800, 90,
            "litert-community/Qwen2.5-0.5B-Instruct", "6c237a59eedeb06a821b21f0a59b03d346ac8bc3",
            "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            "e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2"),
    FLAGSHIP("qwen25-15b-q8-1280", 1_597_913_616L, 1280, 960, 2048, 7, 2800, 120,
            "litert-community/Qwen2.5-1.5B-Instruct", "45f59957341f7e042a1f13a56de0272bec6fd4e9",
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            "8d867a7c93a6acf2892f08e0174e2f6f351ad256b7e3cfb6d6cd9c89794b42e0"),
    ULTRA("qwen25-15b-q8-4096", 1_598_556_720L, 4096, 2816, 6144, 8, 3200, 180,
            "litert-community/Qwen2.5-1.5B-Instruct", "4526a9ff32b96063c7b07f0d681af7dc6c8ec342",
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.task",
            "82968d0a6c3872cf016fdbcfc591571605f4c7fd2b0f64d2533df502cc6596b3");

    public static final long MAX_BYTES = 2_000_000_000L;
    static final int MAX_PROMPT_CHARS = 6144;
    private static final long MIB = 1024L * 1024L;
    public final String cacheKey;
    public final long bytes;
    public final int contextTokens;
    public final int promptTokens;
    public final int promptChars;
    public final long minTotalRam;
    public final long minFreeRam;
    public final int watchdogSeconds;
    public final String url;
    public final String sha256;

    ModelSpec(String cacheKey, long bytes, int contextTokens, int promptTokens, int promptChars,
              int totalGib, int freeMib, int watchdogSeconds, String source, String revision, String file, String sha256) {
        this.cacheKey = cacheKey;
        this.bytes = bytes;
        this.contextTokens = contextTokens;
        this.promptTokens = promptTokens;
        this.promptChars = promptChars;
        this.minTotalRam = totalGib * 1024L * MIB;
        this.minFreeRam = freeMib * MIB;
        this.watchdogSeconds = watchdogSeconds;
        this.url = "https://huggingface.co/" + source + "/resolve/" + revision + "/" + file;
        this.sha256 = sha256;
    }

    /** Size identifies a candidate only. Always verify its digest before inference. */
    public static ModelSpec candidateForBytes(long bytes) {
        for (ModelSpec spec : values()) if (spec.bytes == bytes) return spec;
        return null;
    }
}

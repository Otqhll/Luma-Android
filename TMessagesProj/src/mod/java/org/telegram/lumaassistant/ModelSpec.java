package org.telegram.lumaassistant;

/** SHA-256 and exact length are from the publisher's LFS pointer at the pinned revision. */
public final class ModelSpec {
    public static final long MAX_BYTES = 2_000_000_000L;
    public static final long BYTES = 546_660_344L;
    public static final String REVISION = "6c237a59eedeb06a821b21f0a59b03d346ac8bc3";
    public static final String SHA256 = "e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2";
    public static final String DOWNLOAD_URL =
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/" + REVISION
            + "/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task";

    private ModelSpec() {}
}

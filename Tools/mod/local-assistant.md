# Luma offline assistant

Open Personal Settings → Tools → Offline assistant. This is a separate prompt screen, not a Telegram bot, reply composer or chat-summary tool. Enter original text, not Telegram content. It does not import chat or account data, has no clipboard import or external tool calls, does not send anything to chats, and does not save prompts or responses. Exiting the screen clears prompt and answer and cancels work; there is no background job or automatic retry.

## Model source and scope

The only model is [Qwen2.5 0.5B Instruct int8 for Android/MediaPipe](https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct), published by LiteRT Community under Apache 2.0. Only the Download button starts an HTTPS request. The code invokes local CPU inference and does not send prompts to a remote endpoint. It uses a pinned MediaPipe dependency in the normal app process, not an isolated Android UID; Telegram’s normal network activities continue independently.

- [Pinned revision and file](https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/blob/6c237a59eedeb06a821b21f0a59b03d346ac8bc3/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task)
- Exact bytes: 546,660,344.
- SHA-256: `e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2`.
- Model storage: app-private no-backup directory; a failed/oversized/canceled install cannot replace an existing verified file.
Suggested baseline: Android 9+ and an ARM64 app process, at least 5 GiB physical RAM; inference also checks currently available memory (~1.8 GiB). Recommended: Android 13+, 8 GB RAM and a recent flagship processor such as Snapdragon 8 Gen 3, Tensor G4 or Dimensity 9300 and newer. The [publisher's CPU benchmark](https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/blob/6c237a59eedeb06a821b21f0a59b03d346ac8bc3/README.md#performance) was on Galaxy S24 Ultra, not in this Telegram fork; it is not an application performance claim.

## Checks

1. Open a freshly installed build on a supported ARM64 device. Verify no file request until pressing Download. Try exiting mid-download; on return, verify no retry, then try manually again.
2. Download over Wi-Fi. Verify it finishes, then disable networking and submit a synthetic prompt (not a Telegram message). Verify a local result, Stop, Clear, and no prompt/answer after leaving and reopening.
3. While starting inference, press Stop; after cleanup, verify another prompt can run. Test no-model, no-space, low RAM and unsupported-device display.
4. Delete the model from the same screen and confirm Generate is disabled. Neither archive/read state nor notifications should change.
5. Existing JVM test runner exercises the pinned-source allowlist and synthetic length, SHA-256, cancellation and scoped deletion cases. This does not substitute for an Android install and an actual on-device model smoke test.

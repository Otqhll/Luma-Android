# Luma offline assistant

Open Personal Settings → Tools → Offline assistant. This is a separate prompt screen, not a Telegram bot, reply composer or chat-summary tool. Enter original text, not Telegram content. It does not import chat or account data, has no clipboard import or external tool calls, does not send anything to chats, and does not save prompts or responses. Exiting the screen clears prompt and answer and cancels work; there is no background job or automatic retry.

## Model source and scope

Choose a profile without downloading anything. Only the Download button starts HTTPS; if a model is already installed, its replacement requires a second, explicit confirmation. Answers still use the installed profile until a new file passes exact-length and SHA-256 verification and atomically replaces it. A failure, cancellation before final commit, stale confirmation or insufficient free space leaves the previous file intact. Once the verified atomic install has started, Stop can no longer cancel that final operation; the screen reports its actual outcome. The app keeps one installed model in the same private no-backup slot as the original Lite release, so existing Lite installations need no migration or redownload. MediaPipe's caches for Flagship and Ultra use separate app-private subdirectories, not the shared old Lite cache.

All profiles are Apache 2.0 LiteRT Community .task CPU variants; prompts remain on-device. They run in the normal app process while Telegram networking continues independently.

| Profile | Published CPU bundle | Exact bytes | Total input + output context | Physical / available RAM guards |
| --- | --- | ---: | ---: | --- |
| Lite | [Qwen2.5 0.5B int8](https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/blob/6c237a59eedeb06a821b21f0a59b03d346ac8bc3/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task) | 546,660,344 | 1,280 | 5 GiB / 1,800 MiB |
| Flagship | [Qwen2.5 1.5B int8](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/blob/45f59957341f7e042a1f13a56de0272bec6fd4e9/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task) | 1,597,913,616 | 1,280 | 7 GiB / 2,800 MiB |
| Ultra | [Qwen2.5 1.5B int8 long context](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/blob/4526a9ff32b96063c7b07f0d681af7dc6c8ec342/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.task) | 1,598,556,720 | 4,096 | 8 GiB / 3,200 MiB |

Android 9+ and an ARM64 app process are required for all three. Ultra has the same weights and quality as Flagship, not a better model; its larger context raises memory requirements. The actual tokenizer caps prompt tokens at 960 for Lite/Flagship and 2,816 for Ultra, within each profile's combined budget. Foreground watchdogs remain bounded at 90, 120 and 180 seconds respectively; Stop still requests cancellation. The above requirements are conservative app guards, not guarantees of speed or compatibility with a particular chipset. Current model filenames, source revisions, sizes and digests are centralized in `ModelSpec`.

## Report an immediate failure

On this screen, enter a short non-chat prompt such as `2 + 2 = ?` and report only the displayed `LUMA-xx` code. Do not send logs, prompts, device identifiers, model paths, or screenshots of private conversations. Codes 01–05 indicate device/memory checks; 06–07 model verification or access; 08–10 the request or task state; 11 native runtime linking; 12 model initialization; 13 session initialization; 14 tokenization; 15 generation; 16 empty output; 17 runtime cleanup. Codes describe the failed step, not a confirmed underlying device or packaging defect.

## Release regression

With project AGP 9.5.2 / R8 9.5.29, MediaPipe GenAI 0.10.32 and protobuf-javalite 4.26.1, the isolated minified settings probe reproduced a reflected `modelPath_` field failure before JNI when the model-proto keep rule was omitted. The scoped rule preserves only the assistant's generated models, not unrelated protobuf dependency fields. The release rules also preserve the native runner exports and the callback that JNI resolves by name.

Run `JAVA_HOME=/path/to/jdk21 bash Tools/mod/check_assistant_release.sh /path/to/builder-9.5.2.jar /path/to/tasks-genai-0.10.32.aar /path/to/protobuf-javalite-4.26.1.jar` with the three cached artifacts. The probe checks the actual mod consumer rules and a synthetic settings round trip in a JVM; it does not build an APK, load a model, verify Android JNI, or exercise device inference.

## Checks

1. Open a freshly installed build on a supported ARM64 device. Verify no file request until pressing Download. Try exiting mid-download; on return, verify no retry, then try manually again.
2. Download over Wi-Fi. Verify it finishes, then disable networking and submit a synthetic prompt (not a Telegram message). Verify a local result, Stop, Clear, and no prompt/answer after leaving and reopening.
3. While starting inference, press Stop; after cleanup, verify another prompt can run. Test no-model, no-space, low RAM and unsupported-device display.
4. Delete the model from the same screen and confirm Generate is disabled. Neither archive/read state nor notifications should change.
5. Existing JVM test runner exercises the pinned-source allowlist and synthetic length, SHA-256, cancellation and scoped deletion cases. This does not substitute for an Android install and an actual on-device model smoke test.

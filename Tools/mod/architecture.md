# Luma code layout

Keep Luma implementations in `TMessagesProj/src/mod/` and tests in `TMessagesProj/src/test/`.
Do not copy entire upstream Telegram activities into the mod source set. Touch
`TMessagesProj/src/main/` only where an upstream lifecycle, menu, or callback must hand control
to a mod component.

- **Wallpaper:** `src/mod/java/org/telegram/ui/SettingsBackdrop.java`, `DialogsBackdrop.java`,
  and `ui/Components/LiveWallpaperRenderer.java` own wallpaper rendering and lifecycle.
  `ui/Components/WallpaperSpring.java` is the Android-free time-based spring that is covered by
  JVM tests. Wallpaper preferences and rendered caches are in `messenger/forkgram`.
- **Menus and messages:** `ui/LumaHomeMenuShortcuts.java`, `ui/MessageTools.java`,
  `ui/TrackingLinkTools.java`, and `ui/LumaProfilePhotoActions.java` own Luma menu actions and local text transforms.
  The main activities only supply current UI state and the upstream navigation entry points.
- **Gift tracking:** `messenger/forkgram/GiftReleaseAlerts.java`,
  `GiftReleaseLedger.java`, and `GiftReleasePollSchedule.java` own opt-in policy and timing.
  `StarsController` retains Telegram’s one in-flight request and transport. `GiftCatalogFreshness.java` coalesces unchanged tracker responses into infrequent storage-only updates, with the current catalog timestamp still fresh in memory.
- **Offline assistant:** `src/mod/java/org/telegram/lumaassistant/` contains its standalone
  screen, fixed-source model downloader, and CPU inference bridge. It has no chat or account imports.
  The pinned runtime dependency lives in `Tools/mod/local-assistant.gradle`.
  See [local assistant](local-assistant.md) for model and runtime limitations.
- **Resources and validation:** Luma strings are under `src/mod/res/`; prefer matching English and
  Russian entries. Run `bash Tools/mod/check_ui.sh` and the local Python tests before building.
  See [settings smoke test](settings-and-chat-smoke.md) and [gift tracker](gift-release-alerts.md).

Do not put personal IDs, service tokens, keystores, signing passwords, private API credentials,
or realistic personal data in source, resources, fixtures, logs, or commit messages.
The protected CI build consumes credentials only through its configured secrets and existing
packaging. Fully decrypted APKs can expose embedded app credentials; keep those artifacts private.

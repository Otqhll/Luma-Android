# Luma Graphite design smoke test

Run this on the signed ARM64 APK with a test account. Use the same light and dark wallpapers, font sizes, account and chat fixtures for before/after screenshots. Do not include real chats or account details in shared screenshots.

| Screen | What to check on Android |
| --- | --- |
| Chats and folders | Slowly open and close search: the title must not overlap. On bright and dark wallpapers, read names and previews. Swipe and tap adjacent folder cards, including first and last cards. Repeat in RTL. |
| Conversation | Try light and dark wallpapers, outgoing and incoming bubbles, opening the keyboard, voice recording and attachment panel. Make sure borders follow the message shape and the composer does not move sideways or clip. |
| Settings and profile | Check transparency at both ends of the slider. Try RU and EN, narrow width, 200% font, and RTL. Open each shortcut and verify the active account and hidden-number behavior. |
| Gift try-on | On a narrow display with larger text, pick a gift, paste an invalid and a valid link, and confirm the visible selection. Cancel publication and verify that the bio stays unchanged. Test actual publication only on a test account. |
| Bottom navigation | Swipe, tap and use TalkBack. Test large unread counts and larger fonts. Check that the selected tab stays apparent with animations disabled and that icons do not overlap. |
| Wallpaper source and blur | In the main list select Normal, then check a direct chat, group, forum, broadcast channel and its discussion thread with sync enabled. Repeat with Liquid. A chat's explicit native wallpaper should still take precedence where supported. Turn sync off separately for chats and channels and verify that the stored standalone styles are restored. |
| Profile and music | With a Luma photo chosen, check Settings, the account profile, a regular profile, Qwen and Music. Preserve explicit profile colors, readability, local-only wallpaper behavior and protected-screen restrictions. Leave and reopen both Qwen and Music with a video wallpaper: passive screens should use a still rather than keep a wallpaper animation running. Check queue controls, long titles, album art and playback through the transition. |
| Qwen assistant | Test empty chat and settings modes, send/draft retention, theme change, and navigation back. Verify the setup instructions and consent. Make a reversible sample change, leave the assistant, reopen settings mode and undo it. Repeat after manually changing the relevant setting: the assistant must not overwrite the manual edit. A different account must not get the first account’s undo. |

The JVM and source checks do not replace these Android rendering and interaction checks.

# Return here: local chat marks

In a normal top-level private chat, group or joined channel, long-press an ordinary message and choose **Mark this spot**. The chat’s top menu has **Return here** to jump or remove. Marking a different message replaces the existing mark in that chat. No account IDs, timestamps, text, media or links are stored; each account's private logout-cleared prefs keep up to 256 dialog/message ID pairs.

Secret/scheduled/topic/thread/merged-history messages, albums and protected/restricted messages cannot be marked. The mod hides the action in protected chats. An explicit jump in the same eligible account uses normal Telegram scrolling/history and revalidates the exact returned message before allowing a historical jump. An unconfirmed/network miss keeps the mark. An authoritative matching normal deletion or a newly observed ineligible target removes it. No background work, export, syncing, or sending.

Source checks: run the existing JVM suite for storage lookup/replacement, cap, duplicate/malformed data and stale remove. Android verification if later requested: mark and replace, reopen a long chat and jump to a not-yet-loaded marker; check Remove; change account or go back while jump is loading (no stale scroll); verify protected/secret/forum/album actions are absent, delete a marked message, and verify offline failure does not erase the marker.

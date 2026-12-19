# Luma settings and chat smoke test

Test a signed dev build on a device with a test account.

1. In Luma’s wallpaper settings, apply a distinct photo. Open Settings, Luma Features, Interface Studio,
   Menu Visibility, Chat Settings, Privacy, Notifications, Data and Storage, and Language.
   Check that the selected backdrop appears between readable, opaque settings cards.
2. Repeat with a short local video and a procedural wallpaper. The main Settings and Luma Features
   screens animate only in the foreground; related screens use stills. Leave the app, switch tabs,
   and rotate the phone. There should be no playback behind the visible screen or black flash.
3. Disable Luma’s wallpaper and choose a non-default Telegram chat background. Settings should
   use that global selection, not an individual chat’s background. Android system live wallpaper
   keeps the standard settings surface; settings do not claim the Android wallpaper window flag.
4. In Luma Features → Appearance, enable each new option separately:
   - **Move New Message to menu**: the home compose button disappears; the top menu still opens
     contacts to start a new message. The story button and the forwarding picker still work normally.
   - **Switch folders by tap**: swipes over chat rows no longer change folders; folder tabs still respond
     to taps. The optional folder carousel retains its own gestures.
   - **Compact unread badges**: an unread count above 99 shows 99+; TalkBack still reads the actual
     number. Toggle the option off and use the reset controls to restore defaults.
5. Enable Message Details, then long-press an eligible message in a normal group.
   - A forwarded message shows its original sent time separately.
   - A message with a known user sender offers a search filtered to that sender in the same chat.
   - Text with visible URL entities offers a copy action. Hidden URL targets and spoiler text are not exported.
     Verify the existing restrictions also hold for secret, protected, paid and ephemeral messages.

6. Enable the Archived Chats shortcut in Luma Features → Appearance. Hide the archive row, then
   open the chat-list menu → Archived Chats. Go back, switch accounts, then disable the shortcut.
   It does not change archive membership, read state, or the other account’s setting.
7. In a normal chat, long-press a visible link like https://example.test/a?utm_source=x&id=7
   and choose **Copy without tracking**. The clipboard should keep `id=7`; plain Copy and Open
   should retain the original. Signed links, hidden link targets, and protected content must not offer this action.
8. Open an ordinary profile photo and use the overflow menu to copy its upload date. Swipe to
   another photo and repeat. Protected profiles and media without an actual upload date do not offer the action.

The new UI actions are independent implementations inspired by ideas in Forkgram and Nagram.
They do not change read/typing status, hide Telegram’s sponsored messages, export protected
content, or send extra data. See the [Telegram API Terms](https://core.telegram.org/api/terms)
and keep the existing unofficial-client disclosure and own application ID for distribution.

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

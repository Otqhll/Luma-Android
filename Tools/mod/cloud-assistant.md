# Qwen in Luma

Open **Mod settings → Tools → Qwen**. The first send asks for permission. Cancelling leaves the draft in place and sends nothing. Permission is shared by the two modes for that account and can be reset from the overflow menu with **Ask before the next request**. Logging out clears the account preferences.

**Chat** keeps up to 12 separate conversations in memory. Tap **+** for a new conversation and use the title or the menu to switch chats. Each request includes the last two completed turns in the current conversation and the new message. A normal reply is displayed as text, even when it contains valid settings JSON. Leaving the assistant or changing accounts clears the conversations.

**Set up Luma** is a separate conversation for direct changes. Each request contains a system message with the goal, the allowed keys and their types and ranges, followed by the current user request. No chat history, saved profile, or current setting values are included. Ask for several changes together, for example “Set the transparency of settings cards to 100% and enable Luma animations”. Changes take effect immediately. **Undo** restores the previous values if they have not been edited since. The dock visibility switch is account-specific. Other appearance settings apply across accounts on the device.

The HTTPS Worker receives the current Telegram ID as a string for the daily request limit, or an empty string in guest mode. Both modes use a 512-token reply limit. Telegram chats, contacts, files and clipboard data are never attached. Do not enter sensitive information. Clearing local history does not remove data already sent.

## Settings protocol

- `AssistantSettingsProposal` builds the system message and validates replies from the same catalog. A reply is one flat JSON object, for example `{"settingsTransparency":100,"lumaMotion":true}`. Empty, truncated, duplicate, unknown, mistyped and out-of-range entries invalidate the entire reply.
- `AssistantSettingsBridge` checks the local snapshot before applying changes. A preset is applied before individual overrides. Visual overrides can enable custom mode. Existing settings APIs handle the profile, personal switches, glass, wallpaper and navigation preferences. Imported media, account administration, masks, credentials, saved slots and resets are outside the protocol. Only manual controls can turn off call, GIF and sticker confirmations, re-enable link previews or return phone sharing to its checked default.
- `AssistantSettingsSummary` produces the local receipt. Neither a server error nor a model claim is used as evidence that settings changed.
- Stop, pause, lock and account changes invalidate pending work. There is no automatic retry or offline inference.

## Device checks

1. Cancel first use and check for zero requests. Accept a send, reopen Qwen, and verify that the next send goes straight through. Reset permission and verify the prompt reappears.
2. Start two chats, change modes, and return to the first chat. Confirm that settings requests and answers never leak into its history.
3. With a Luma wallpaper active, try 0%, 25%, 50% and 100% card transparency. Text and controls should stay visible as the card background disappears. Check the original value after Undo.
4. Toggle **Luma animations** in Appearance. Compare opening chats, popup menus, sheets, lists and dialogs. Verify that turning off animations in the system or Telegram, or enabling power saving, disables the enhanced curves.
5. Interrupt a setup request, change accounts, and try a malformed response using a test fixture. No interrupted or invalid request should change preferences.

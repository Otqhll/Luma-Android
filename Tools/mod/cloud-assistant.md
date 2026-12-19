# Luma online assistant

Open **Settings → Mod settings → tools → Online assistant**. Type an original test prompt such as “2 + 2 = ?”, tap **Send to server**, and read and confirm the disclosure. The answer appears in the same screen. No model download is needed. The separate **Offline assistant** button keeps the local model option and never falls back to the network for inference.

The client sends JSON over HTTPS to the configured Cloudflare Worker only after confirmation, with no provider credentials. It sends the active account's ID as a string for the server's daily quota (empty if unavailable), up to two previous successful prompt/answer pairs and the new prompt, and `max_tokens: 512`. It never attaches Telegram chats, contacts, media or clipboard contents. Clear the conversation or leave the screen to clear the app's in-memory history. This does not erase data already sent. Do not type private or Telegram-derived content.

The Worker reserves up to ten requests per UTC day per submitted Telegram ID, with a shared guest bucket when no ID is available. The ID is not authentication. The Worker stores only a daily keyed digest and a counter, and does not forward the ID to the model.

To smoke test manually, confirm that a short prompt returns text and the loading indicator stops. Back out before confirming and check nothing is sent. Turn off network and check that a pending send ends with a connection or timeout message. Test quota and malformed responses using synthetic fixtures rather than spending production quota. This feature does not send anything to a Telegram conversation.

### Chats and the settings wizard

- In the online assistant, **New chat** opens another conversation, and the current chat label opens the chat switcher. Messages are shown as separate user and Qwen turns. Use **Delete current chat** to remove a thread. Only the latest two completed turns from that thread are sent with the new prompt. Chat history stays in RAM while the screen remains open; closing the assistant or switching accounts clears it.
- **Set up with AI** is separate from chats. It sends a one-off request and setup instructions with no chat history. Supported edits are compact unread counters, hiding home-screen stories, and compact chat stickers. The wizard validates the suggestion against those three choices and shows the old and new values before it can apply anything. These appearance settings apply to the device, not one Telegram account. Ordinary model replies cannot apply settings.
- Smoke test: open two chats, send unrelated prompts, confirm that switching restores each transcript, and check that the settings wizard applies nothing on Cancel. Confirming a suggested appearance change should match the existing mod settings switch.

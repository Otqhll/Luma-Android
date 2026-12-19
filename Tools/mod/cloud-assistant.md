# Luma online assistant

Open **Settings → Mod settings → tools → Online assistant**. Type an original test prompt such as “2 + 2 = ?”, tap **Send to server**, and read and confirm the disclosure. The answer appears in the same screen. No model download is needed. The separate **Offline assistant** button keeps the local model option and never falls back to the network for inference.

The client sends JSON over HTTPS to the configured Cloudflare Worker only after confirmation, with no provider credentials. It sends the active account's ID as a string for the server's daily quota (empty if unavailable), up to two previous successful prompt/answer pairs and the new prompt, and `max_tokens: 512`. It never attaches Telegram chats, contacts, media or clipboard contents. Clear the conversation or leave the screen to clear the app's in-memory history. This does not erase data already sent. Do not type private or Telegram-derived content.

A numeric Telegram ID in the payload is a quota key, not authentication. Worker-side identity enforcement, quota, upstream credentials, handling of submitted prompts, and ensuring the Telegram ID is not forwarded to the model provider are server responsibilities. They are not verified or changed by this client.

To smoke test manually, confirm that a short prompt returns text and the loading indicator stops. Back out before confirming and check nothing is sent. Turn off network and check that a pending send ends with a connection or timeout message. Test quota and malformed responses using synthetic fixtures rather than spending production quota. This feature does not send anything to a Telegram conversation.

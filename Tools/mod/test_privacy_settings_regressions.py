"""Static Android settings flow checks; no device, credentials, or network."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "TMessagesProj/src/main/java/org/telegram/ui"


class PrivacySettingsRegressions(unittest.TestCase):
    def setUp(self):
        self.privacy = (UI / "PrivacySettingsActivity.java").read_text()
        self.passkeys = (UI / "PasskeysActivity.java").read_text()

    def test_suggest_contacts_does_not_touch_saved_payments(self):
        toggle = self.privacy.split("} else if (position == contactsSuggestRow)", 1)[1]
        toggle = toggle.split("} else if (position == newChatsRow)", 1)[0]
        self.assertIn("newSuggest = false;", toggle)
        self.assertNotIn("TL_payments_", toggle)
        self.assertNotIn("tmpPassword", toggle)
        self.assertNotIn("sendRequest", toggle)
        self.assertIn("new TLRPC.TL_contacts_toggleTopPeers()", self.privacy)

    def test_payment_clear_requires_both_confirmation_and_success(self):
        payment = self.privacy.split("} else if (position == paymentsClearRow)", 1)[1]
        payment = payment.split("} else if (position == passportRow)", 1)[0]
        guards, request = payment.split("new TLRPC.TL_payments_clearSavedInfo();", 1)
        self.assertIn("if (!clearShipping && !clearPayment) return;", guards)
        self.assertIn("builder1.setPositiveButton", guards)
        pre_reply, reply = request.split("(response, error) ->", 1)
        self.assertNotIn("tmpPassword", pre_reply)
        self.assertNotIn("createSimpleBulletin", pre_reply)
        self.assertIn("error != null || !(response instanceof TLRPC.TL_boolTrue)", reply)
        self.assertLess(reply.index("return;"), reply.index("tmpPassword"))
        self.assertLess(reply.index("return;"), reply.index("createSimpleBulletin"))

    def test_pending_or_failed_passkeys_lookup_is_not_empty_success(self):
        click = self.privacy.split("} else if (position == passkeysRow)", 1)[1]
        click = click.split("} else if (position == passcodeRow)", 1)[0]
        self.assertIn("if (currentPasskeys == null) {\n                    loadPasskeys();\n                    return;", click)
        self.assertIn("if (!currentPasskeys.isEmpty())", click)
        self.assertIn("if (loadingPasskeys || Build.VERSION.SDK_INT < 28", self.privacy)
        self.assertIn("if (privacy.currentPasskeys == null) privacy.currentPasskeys = new ArrayList<>();", self.passkeys)
        self.assertIn("new PasskeysActivity(privacy.currentPasskeys)", self.passkeys)

    def test_two_step_lookup_stops_loading_and_allows_retry(self):
        self.assertIn("if (currentPassword == null) {\n                    loadPasswordSettings();\n                    return;", self.privacy)
        self.assertIn("if (loadingPassword) return;", self.privacy)
        self.assertIn("loadingPassword = false;\n            if (error == null && response instanceof TL_account.Password)", self.privacy)
        self.assertIn("if (!loadingPassword) value = getString(R.string.Retry);", self.privacy)

    def test_account_inactivity_save_does_not_silently_fail(self):
        ttl = self.privacy.split("new TL_account.setAccountTTL();", 1)[1]
        ttl = ttl.split("} else if (position == lastSeenRow)", 1)[0]
        self.assertIn("error == null && response instanceof TLRPC.TL_boolTrue", ttl)
        self.assertIn("getContactsController().setDeleteAccountTTL(req.ttl.days);", ttl)
        self.assertIn("showForError(error == null ? null : error.text)", ttl)


if __name__ == "__main__":
    unittest.main()

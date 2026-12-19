"""Try-on preview checks without a Telegram session, wallet, or Android device."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

UI = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod/java/org/telegram/ui"


class GiftPreviewTest(unittest.TestCase):
    def test_preview_card_does_not_read_wallet_data(self):
        card = (UI / "TryOnCard.java").read_text()
        self.assertNotRegex(card, r"GramWallet|wallet_card|profile_balance|formatGramsBalance")
        self.assertIn("getString(look == null ? R.string.ModLookTitle : R.string.ModLookSharedTitle)", card)
        self.assertIn("ModPrivacy.getProfileName", card)
        self.assertIn("ModPrivacy.bindAvatar", card)

    def test_gift_selection_survives_reload_but_not_a_different_collectible(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        method = re.search(r"    private static boolean isSameGift\(.+?^    }", dialog, re.M | re.S)
        self.assertIsNotNone(method)
        self.assertIn("item.setSelected(isSameGift(gift, current))", dialog)
        self.assertIn("select(isSameGift(gift, current) ? null : gift)", dialog)
        matches = re.search(r"    private static boolean lookupMatchesGift\(.+?^    }", dialog, re.M | re.S)
        self.assertIsNotNone(matches)
        harness = """
class GiftSelectionCheck {
    static class TL_stars {
        static class StarGift { long id; String slug; }
        static class TL_starGiftUnique extends StarGift {}
    }
    static void expect(boolean ok) {
        if (!ok) throw new AssertionError("incorrect gift selection");
    }
    public static void main(String[] args) {
        var regular = new TL_stars.StarGift();
        var refreshed = new TL_stars.StarGift();
        regular.id = refreshed.id = 7L;
        expect(isSameGift(regular, refreshed));
        expect(!isSameGift(regular, null));
        var one = new TL_stars.TL_starGiftUnique();
        var two = new TL_stars.TL_starGiftUnique();
        one.id = two.id = regular.id;
        one.slug = "Gift-101";
        two.slug = "Gift-102";
        expect(!isSameGift(regular, one));
        expect(!isSameGift(one, two));
        two.slug = "gift-101";
        expect(isSameGift(one, two));
        expect(lookupMatchesGift("Gift-101", two));
        expect(!lookupMatchesGift("Gift-102", two));
        expect(!lookupMatchesGift("Gift-101", regular));
        expect(!lookupMatchesGift(null, two));
    }
""" + method.group() + "\n" + matches.group() + "\n}\n"
        with tempfile.TemporaryDirectory() as td:
            java = Path(td) / "GiftSelectionCheck.java"
            java.write_text(harness)
            subprocess.run(["java", str(java)], check=True, capture_output=True, text=True)

    def test_lookup_retires_pending_request_even_if_account_is_temporarily_hidden(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        callback = dialog.split("requestId = ConnectionsManager.getInstance(account).sendRequest(req", 1)[1]
        steps = ["if (token != generation || requestId == 0) return;", "requestId = 0;",
                 "lookup.setEnabled(true);", "if (!active()) return;", "select(unique)"]
        positions = [callback.index(step) for step in steps]
        self.assertEqual(positions, sorted(positions))

    def test_authoritative_bio_is_read_before_removing_preview(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        self.assertIn("unpublish.setOnClickListener(v -> review(true))", dialog)
        self.assertNotIn("unpublish.setVisibility(", dialog)
        self.assertIn("readBio(before -> {", dialog)
        self.assertIn("String after = remove ? TryOnLook.without(before)", dialog)
        self.assertIn("if (after == null || before.equals(after))", dialog)
        self.assertIn("readBio(latest -> {", dialog)

    def test_missing_regular_gift_times_out_without_changing_gift(self):
        card = (UI / "TryOnCard.java").read_text()
        self.assertIn("if (!resolved) AndroidUtilities.runOnUIThread(catalogTimeout, 30_000L);", card)
        self.assertIn("AndroidUtilities.cancelRunOnUIThread(catalogTimeout);", card)
        self.assertIn("cancelCatalog.run();", card)
        self.assertIn("giftName.setText(getString(R.string.ModGiftUnavailable));", card)
        self.assertNotIn("giftName.setText(look.gift);", card)

    def test_editing_the_pending_lookup_preserves_the_new_draft(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        lookup = dialog.split("    private void lookup() {", 1)[1]
        lookup = lookup.split("    private static boolean lookupMatchesGift", 1)[0]
        self.assertIn("String draft = link.getText().toString()", lookup)
        self.assertLess(lookup.index("if (!draft.equals(link.getText().toString()))"),
                        lookup.index('link.setText("")'))
        self.assertLess(lookup.index("lookupMatchesGift(slug, unique)"),
                        lookup.index("select(unique)"))


if __name__ == "__main__":
    unittest.main()

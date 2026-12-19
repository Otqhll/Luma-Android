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
    }
""" + method.group() + "\n}\n"
        with tempfile.TemporaryDirectory() as td:
            java = Path(td) / "GiftSelectionCheck.java"
            java.write_text(harness)
            subprocess.run(["java", str(java)], check=True, capture_output=True, text=True)


if __name__ == "__main__":
    unittest.main()

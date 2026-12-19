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
                 "refreshActions();", "if (!active()) return;", "select(unique)"]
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

    def test_pairs_reflow_at_measured_width_and_after_font_change(self):
        # Exercise the actual onMeasure implementation against modeled font widths. This is
        # deliberately not a replacement for rendering in Android's TextView / LinearLayout.
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        pair = re.search(r"    private static final class AdaptivePair.+?^    }", dialog, re.M | re.S)
        self.assertIsNotNone(pair)
        source = """
class GiftLayoutCheck {
    static final int MATCH = -1, WRAP = -2; static int dp(int value) { return value; }
    static class Context {}
    static class Gravity { static final int CENTER_VERTICAL = 16; }
    static class LocaleController { static boolean isRTL; }
    static class View {
        static final int LAYOUT_DIRECTION_RTL = 1;
        LinearLayout.LayoutParams lp;
        int measuredWidth, measuredHeight, left, right;
        LinearLayout.LayoutParams getLayoutParams() { return lp; }
        void setLayoutParams(LinearLayout.LayoutParams value) { lp = value; }
        int getMeasuredWidth() { return measuredWidth; } int getMeasuredHeight() { return measuredHeight; }
        void layout(int l, int t, int r, int b) { left = l; right = r; }
    }
    static class MeasureSpec {
        static final int UNSPECIFIED = 0;
        static int getMode(int spec) { return spec < 0 ? UNSPECIFIED : 1; }
        static int getSize(int spec) { return Math.abs(spec); }
    }
    static class Paint {
        int charWidth = 10;
        float measureText(String value) { return charWidth * value.length(); }
    }
    static class TextView extends View {
        final Paint paint = new Paint(); final String text;
        TextView(String text) { this.text = text; }
        String getText() { return text; } String getHint() { return null; }
        Paint getPaint() { return paint; }
        int getCompoundPaddingLeft() { return 12; } int getCompoundPaddingRight() { return 12; }
    }
    static class EditText extends TextView {
        final String hint; EditText(String hint) { super("unrelated long in-progress text".repeat(4)); this.hint = hint; }
        @Override String getHint() { return hint; }
    }
    static class LinearLayout {
        static class LayoutParams {
            int width, height, leftMargin, rightMargin, topMargin; float weight;
            LayoutParams(int w, int h, float wt) { width = w; height = h; weight = wt; }
        }
        static final int HORIZONTAL = 0, VERTICAL = 1;
        int orientation; TextView first, second;
        LinearLayout(Context c) {}
        void setBaselineAligned(boolean b) {} void setGravity(int v) {}
        void setOrientation(int v) { orientation = v; }
        int getPaddingLeft() { return 0; } int getPaddingRight() { return 0; }
        int getChildCount() { return 2; } TextView getChildAt(int i) { return i == 0 ? first : second; }
        int getLayoutDirection() { return 0; } // Manifest opted out.
        protected void onMeasure(int w, int h) {}
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {}
    }
    static void expect(boolean v) { if (!v) throw new AssertionError(); }
    public static void main(String[] args) {
        AdaptivePair identity = new AdaptivePair(new Context(), true);
        identity.first = new EditText("Имя для примерки"); identity.second = new EditText("Тег или @имя");
        identity.onMeasure(310, 0);
        expect(identity.orientation == 1 && identity.first.lp.width == MATCH && identity.second.lp.topMargin == 8);
        identity.onMeasure(420, 0);
        expect(identity.orientation == 0 && identity.first.lp.weight == 1 && identity.second.lp.weight == 1);
        expect(identity.second.lp.leftMargin == 8 && identity.second.lp.topMargin == 0);
        identity.first.paint.charWidth = 20;
        identity.onMeasure(420, 0); expect(identity.orientation == 1);
        identity.onMeasure(-420, 0); expect(identity.orientation == 0);
        AdaptivePair lookup = new AdaptivePair(new Context(), false);
        lookup.first = new EditText("t.me/nft/Name-123"); lookup.second = new TextView("Примерить");
        lookup.onMeasure(340, 0);
        expect(lookup.orientation == 0 && lookup.first.lp.weight == 1 && lookup.second.lp.width == WRAP);
        lookup.onMeasure(260, 0);
        expect(lookup.orientation == 1 && lookup.second.lp.width == MATCH);
        LocaleController.isRTL = true;
        lookup.onMeasure(340, 0);
        lookup.first.measuredWidth = 210;
        lookup.second.measuredWidth = 122;
        lookup.onLayout(true, 0, 0, 340, 48);
        expect(lookup.second.lp.rightMargin == 8 && lookup.second.lp.leftMargin == 0);
        expect(lookup.first.left == 130 && lookup.first.right == 340);
        expect(lookup.second.left == 0 && lookup.second.right == 122);
    }
""" + pair.group() + "\n}\n"
        with tempfile.TemporaryDirectory() as td:
            f = Path(td) / "GiftLayoutCheck.java"
            f.write_text(source)
            subprocess.run(["java", str(f)], check=True, capture_output=True, text=True)

    def test_statuses_and_selection_remain_accessible(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        self.assertIn("caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)", dialog)
        self.assertIn("publishStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)", dialog)
        self.assertIn("caption.setText(getString(R.string.ModGiftUnavailable))", dialog)
        self.assertIn("bioStatus(R.string.ModLookPrivate)", dialog)
        self.assertIn("button.setMinHeight(dp(48))", dialog)
        self.assertIn("field.setMinHeight(dp(48))", dialog)
        self.assertIn("canvas.drawPath(tick, mark)", dialog)
        self.assertIn("item.setSelected(isSameGift(gift, current))", dialog)
        self.assertNotIn("field.setContentDescription(", dialog)

    def test_preview_contrast_covers_a_white_gift_backdrop_and_pattern(self):
        card = (UI / "TryOnCard.java").read_text()
        # The mathematically brightest allowed input and pattern, not a rendered screenshot.
        line = re.search(r"blendARGB\(start \| 0xff000000, (0x[0-9a-f]+), (\.[0-9]+)f\)", card)
        self.assertIsNotNone(line)
        overlay = re.search(r"pattern.setAlpha\((\.[0-9]+)f\)", card)
        self.assertIsNotNone(overlay)
        fill = int(line.group(1), 16)
        darkness, pattern = float(line.group(2)), float(overlay.group(1))

        def lum(pixel):
            c = [v / 255 for v in pixel]
            s = [v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4 for v in c]
            return sum(weight * v for weight, v in zip((.2126, .7152, .0722), s))

        def rgb(pixel):
            return [(pixel >> shift) & 255 for shift in (16, 8, 0)]

        worst_surface = [(255 * (1 - darkness) + v * darkness) * (1 - pattern) + 255 * pattern for v in rgb(fill)]
        for label in ("tag", "giftLabel"):
            ink = int(re.search(rf"{label}.setTextColor\((0x[0-9a-f]+)\)", card).group(1), 16)
            self.assertGreaterEqual((lum(rgb(ink)) + .05) / (lum(worst_surface) + .05), 4.5, label)

    def test_gift_can_be_cleared_even_if_the_catalog_did_not_contain_it(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        listener = dialog.split("clearGift.setOnClickListener", 1)[1].split("});", 1)[0]
        self.assertIn("cancelLookup();", listener)
        self.assertIn("select(null);", listener)
        self.assertNotIn("review(", listener)
        self.assertNotIn("saveBio(", listener)
        self.assertIn("clearGift.setVisibility(gift == null ? View.GONE : View.VISIBLE)", dialog)

    def test_modal_busy_states_and_repeated_open_cancel_paths(self):
        dialog = (UI / "GiftTryOnDialog.java").read_text()
        refresh = re.search(r"    private void refreshActions\(\).+?^    }", dialog, re.M | re.S)
        self.assertIsNotNone(refresh)
        src = """
class GiftActionsCheck {
    static class Action {
        boolean enabled; void setEnabled(boolean v) {enabled = v;}
    }
    boolean accessible = true, saving; Object confirmation;
    int requestId, bioRequest;
    final Action lookup = new Action(), publish = new Action(), unpublish = new Action();
    boolean active() { return accessible; }
    void expectAll(boolean v) {
        refreshActions();
        if (lookup.enabled != v || publish.enabled != v || unpublish.enabled != v) throw new AssertionError();
    }
    public static void main(String[] args) {
        var d = new GiftActionsCheck();
        d.expectAll(true); d.requestId = 4; d.expectAll(false);
        d.requestId = 0; d.expectAll(true); d.bioRequest = 5; d.expectAll(false);
        d.bioRequest = 0; d.confirmation = new Object(); d.expectAll(false);
        d.confirmation = null; d.expectAll(true); d.saving = true; d.expectAll(false);
        d.saving = false; d.accessible = false; d.expectAll(false);
        new GiftActionsCheck().expectAll(true);  // New dialog doesn't inherit stale state.
    }
}
"""
        src = src.rsplit("}", 1)[0] + refresh.group() + "\n}\n"
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "GiftActionsCheck.java"
            f.write_text(src)
            subprocess.run(["java", str(f)], check=True, capture_output=True, text=True)
        self.assertNotIn("bioStatus(R.string.ModLookReview)", dialog)
        self.assertIn("confirmation = null;\n                refreshActions();", dialog)


if __name__ == "__main__":
    unittest.main()

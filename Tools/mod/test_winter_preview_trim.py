"""Keep optional winter trim isolated from real profile and gift state."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
MOD = SRC / "mod/java/org/telegram/ui"


class WinterPreviewTrimTest(unittest.TestCase):
    def test_profile_requires_opt_in_privacy_and_settled_avatar(self):
        profile = (SRC / "main/java/org/telegram/ui/ProfileActivity.java").read_text()
        avatar = profile.split("avatarImage = new AvatarImageView(context)", 1)[1]
        avatar = avatar.split("avatarImage.createBlurEffect", 1)[0]
        for gate in (
            "LumaWinterLights.isEnabled()", "isOwnMainProfile()", "userInfo.id == userId",
            "!ModPrivacy.hideSensitiveData()", "canUseLocalProfileWallpaper()", "!hasStories",
            "!ProfileActivity.this.isPulledDown", "currentExpandAnimatorValue == 0f",
            "headerTitlesAlpha == 1f", "getImageReceiver().getVisible()",
        ):
            self.assertIn(gate, avatar)
        self.assertIn("isOwnMainProfile() && stopWinterObserver == null", avatar)
        self.assertIn("stopWinterObserver.run()", avatar)
        self.assertLess(avatar.index("LumaWinterLights.isEnabled()"), avatar.index("winterTrim.avatar("))

    def test_only_the_local_editor_creates_an_editable_card(self):
        card = (MOD / "TryOnCard.java").read_text()
        dialog = (MOD / "GiftTryOnDialog.java").read_text()
        profile = (SRC / "main/java/org/telegram/ui/ProfileActivity.java").read_text()
        self.assertIn("this(context, false);", card)
        self.assertIn("new TryOnCard(context, true);", dialog)
        self.assertIn("new TryOnCard(mContext);", profile)
        self.assertIn("localEditable && published == null && LumaWinterLights.isEnabled()", card)
        self.assertIn("localEditable && stopWinterObserver == null", card)
        self.assertIn("stopWinterObserver.run()", card)

    def test_artwork_is_static_canvas_only_and_border_is_clipped(self):
        trim = (MOD / "WinterPreviewTrim.java").read_text()
        for forbidden in (
            "Animator", "postDelayed", "Connection", "setOnTouchListener",
            "new RectF(" + "width", "getImageReceiver", "invalidate",
        ):
            self.assertNotIn(forbidden, trim)
        self.assertIn("canvas.clipRect(0, 0, width, 11 * unit);", trim)
        self.assertLess(trim.index("canvas.save()"), trim.index("canvas.restoreToCount(save)"))


if __name__ == "__main__":
    unittest.main()

"""Track the production profile wallpaper's privacy, ownership and draw order."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[2] / "TMessagesProj/src"


class ProfileWallpaperIntegration(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.profile = (SRC / "main/java/org/telegram/ui/ProfileActivity.java").read_text()
        cls.settings = (SRC / "main/java/org/telegram/ui/SettingsActivity.java").read_text()
        cls.backdrop = (SRC / "mod/java/org/telegram/ui/SettingsBackdrop.java").read_text()

    def test_share_one_renderer_and_paint_it_only_at_original_background_slot(self):
        self.assertIn("SettingsBackdrop.add(this, contentView, true)", self.settings)
        self.assertIn("SettingsBackdrop.add(this, frameLayout, false)", self.profile)
        draw = self.profile.split("private void drawScreenBackground(Canvas canvas)", 1)[1]
        draw = draw.split("public boolean hasOverlappingRendering()", 1)[0]
        self.assertIn("local.hasSelectedWallpaper() && canUseLocalProfileWallpaper()", draw)
        self.assertIn("if (colored == 0f && local != null", draw)
        self.assertIn("super.drawChild(canvas, local, getDrawingTime())", draw)
        self.assertLess(draw.index("super.drawChild(canvas, local,"), draw.index("canvas.drawRect(0, 0"))
        self.assertIn("if (child == localProfileWallpaper) return false", self.profile)

    def test_regular_profiles_only_with_unambiguous_privacy(self):
        guard = self.profile.split("private boolean canUseLocalProfileWallpaper()", 1)[1]
        guard = guard.split("private void updateLocalWallpaperCardOpacity", 1)[0]
        for term in ("userId == 0", "isTopic", "isBot", "currentEncryptedChat != null",
                     "inheritsChatTheme", "isInPreviewMode()", "isPeerNoForwards()",
                     "userInfo == null || userInfo.id != userId", "UserObject.isDeleted(user)",
                     "UserObject.getProfileColorId(user) < 0", "UserObject.getProfileEmojiId(user) == 0",
                     "TL_emojiStatusCollectible", "peerColor == null"):
            self.assertIn(term, guard)
        self.assertNotIn("user.phone", guard)
        self.assertNotIn("user.username", guard)

    def test_use_window_safe_source_and_keep_passive_rendering(self):
        self.assertIn("boolean hasSelectedWallpaper()", self.backdrop)
        self.assertIn("nativeWallpaper != null || hasLumaWallpaper()", self.backdrop)
        self.assertIn("!MainScreenBackground.isSystemLiveWallpaper(source)", self.backdrop)
        self.assertIn("playing = allowLive && foreground && attached", self.backdrop)
        self.assertIn("MainScreenBackground.drawSettingsBackground(canvas", self.backdrop)
        self.assertNotIn("localProfileWallpaper.setForegroundActive", self.profile)
        self.assertNotIn("localProfileWallpaper.onContentScroll", self.profile)

    def test_native_selection_reaches_profile_cards_and_settings_identity(self):
        self.assertIn("void setSelectedWallpaperListener(", self.backdrop)
        self.assertIn("listener.run(hasSelectedWallpaper())", self.backdrop)
        self.assertIn("!Theme.DEFAULT_BACKGROUND_SLUG.equals(Theme.getSelectedBackgroundSlug())", self.backdrop)
        self.assertIn("local.setSelectedWallpaperListener(active ->", self.profile)
        self.assertIn("settingsBackdrop.setSelectedWallpaperListener(active ->", self.settings)
        self.assertIn("style.setWallpaper(active, transparency)", self.settings)
        self.assertIn("identityHeader.updateColors(withWallpaper", self.settings)

    def test_header_only_reveals_empty_space_after_the_profile_layer_draws(self):
        guard = self.profile.split("private boolean drawLocalHeader(", 1)[1].split("private final Paint gapPaint", 1)[0]
        for gate in ("!drawingLocalProfileWallpaper", "capturing", "playProfileAnimation != 0",
                     "currentExpandAnimatorValue != 0f", "mediaHeaderAnimationProgress != 0f", "searchMode",
                     "isInOverlayMode()", "listView.isAnimating()", "getChildAdapterPosition(row) != 0",
                     "getDecoratedTop(row)", "transformedTop(nameTextView)", "transformedTop(onlineTextView)",
                     "!canUseLocalProfileWallpaper()"):
            self.assertIn(gate, guard)
        self.assertIn("progressToGradient != 0f || !drawLocalHeader(canvas, height, y1)", self.profile)
        self.assertIn("previouslyDrewLocal != drawingLocalProfileWallpaper && topView != null", self.profile)
        self.assertNotIn("localProfileWallpaper.draw", guard)

    def test_keep_card_constraints_with_the_stock_section_drawer(self):
        self.assertIn("drawingLocalProfileWallpaper ? localWallpaperCardOpacity : 1f", self.profile)
        self.assertIn("SettingsActionInk.cardOpacity(surface, ink, localWallpaperTransparency)", self.profile)
        self.assertIn("localWallpaperTransparency = active ? SettingsBackdrop.getCardTransparency() : 0", self.profile)
        self.assertNotIn("localProfileWallpaper.bindSections", self.profile)


if __name__ == "__main__":
    unittest.main()

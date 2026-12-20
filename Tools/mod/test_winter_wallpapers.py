"""Regression checks for the winter stills and the existing draft/apply route."""
from pathlib import Path
import re
import unittest
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod"
JAVA = ROOT / "java/org/telegram"
BACKGROUND = (JAVA / "messenger/forkgram/MainScreenBackground.java").read_text()
GALLERY = (JAVA / "ui/WallpaperGallery.java").read_text()
PRESETS = (JAVA / "ui/WallpaperPreset.java").read_text()
EDITOR = (JAVA / "ui/MainScreenStyleActivity.java").read_text()
STUDIO = (JAVA / "ui/CustomInterfaceStudioActivity.java").read_text()


class WinterWallpapersTest(unittest.TestCase):
    def test_persisted_identifiers_are_unique_and_static(self):
        declared = re.findall(r"public static final int (SOURCE_\w+) = (\d+);", BACKGROUND)
        names, ids = map(list, zip(*declared))
        self.assertEqual(len(ids), len(set(ids)))
        self.assertIn("SOURCE_PRESET_WINTER_AURORA", names)
        self.assertIn("SOURCE_PRESET_WINTER_CABIN", names)
        resolver = BACKGROUND.split("public static int getSource()", 1)[1]
        for name in names[-2:]:
            self.assertIn("case " + name, resolver.split("default:", 1)[0])
        self.assertIn("|| isWinterPreset(source)", BACKGROUND)
        self.assertIn("source == SOURCE_CUSTOM_PHOTO || isStaticPreset(source)", BACKGROUND)
        self.assertIn("} else if (isStaticPreset(source)) {", BACKGROUND)
        self.assertIn("WinterWallpaperArt.createBitmap", BACKGROUND)

    def test_winter_tiles_use_normal_selection_and_local_names(self):
        self.assertIn("for (WallpaperPreset preset : WallpaperPreset.WINTER)", GALLERY)
        self.assertIn("new Tile(context, preset, false)", GALLERY)
        self.assertIn("onSelect.run(preset.source)", GALLERY)
        self.assertIn("for (WallpaperPreset preset : WINTER)", PRESETS)
        self.assertIn("new WallpaperGallery(context, draft.source, accent, source ->", EDITOR)
        self.assertIn("if (!acceptsSelection()) return;", EDITOR)
        self.assertIn("selectSource(source);", EDITOR)
        for folder in ("values", "values-ru"):
            strings = ElementTree.parse(ROOT / "res" / folder / "mod_winter_wallpapers.xml")
            self.assertEqual(
                {"LumaWallpaperWinterSection", "LumaWallpaperWinterAurora", "LumaWallpaperWinterCabin"},
                {entry.get("name") for entry in strings.findall("string")},
            )

    def test_studio_keeps_cache_isolated_by_preset(self):
        self.assertIn("!MainScreenBackground.isStaticPreset(source)", STUDIO)
        self.assertIn("landscape == null || landscape.source != source", STUDIO)
        self.assertIn("new LandscapePreview(source)", STUDIO)
        self.assertIn("createPresetBitmap(source, width, height)", STUDIO)

    def test_scenes_are_local_static_and_bounded(self):
        art = (JAVA / "messenger/forkgram/WinterWallpaperArt.java").read_text()
        self.assertIn("MAX_EDGE = 1600f", art)
        self.assertIn("if (aurora) drawAurora(canvas, paint);", art)
        self.assertIn("else drawCabin(canvas, paint, (height / LOGICAL_HEIGHT) / (width / LOGICAL_WIDTH));", art)
        self.assertIn("float aspectScale", art)
        for dependency in ("http", "BitmapFactory", "Scheduler", "postRunnable", "System.currentTimeMillis"):
            self.assertNotIn(dependency, art)

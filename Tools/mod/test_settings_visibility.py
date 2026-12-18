"""Release guard: the local Luma visibility catalog must not depend on Android string names.

Run with: python3 -m unittest discover -s Tools/mod -p test_settings_visibility.py
"""
from pathlib import Path
import re
import unittest


UI = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod/java/org/telegram/ui"
NATIVE = {"NotificationsAndSounds"}


class VisibilityCatalogTest(unittest.TestCase):
    def setUp(self):
        self.binder = (UI / "LumaVisibilityRows.java").read_text()
        screen = (UI / "CustomFeaturesActivity.java").read_text()
        self.menu = screen.split("LinearLayout important = section(", 1)[1].split(
            "fragmentView = root;", 1
        )[0]

    def declared(self, name):
        body = self.binder.split(f"String {name}(int label) {{", 1)[1].split("\n    }", 1)[0]
        return dict(re.findall(r'if \(label == R\.string\.(\w+)\) return "(\w+)";', body))

    def test_release_uses_explicit_unique_stable_keys(self):
        for getter in ("sectionName", "itemName"):
            keys = self.declared(getter)
            self.assertTrue(keys)
            self.assertEqual(len(keys), len(set(keys.values())))
            self.assertTrue(all(re.fullmatch(r"[A-Za-z0-9_]+", v) for v in keys.values()))
        self.assertNotIn(".getResourceEntryName(", self.binder)
        self.assertNotIn(".getResourceName(", self.binder)
        self.assertNotIn("getDeclaredFields(", self.binder)

    def test_known_luma_sections_are_selectable(self):
        screen = "section(" + self.menu
        headers = set(re.findall(r"section\(pages\[\d+\], R\.string\.(\w+)\)", screen))
        self.assertEqual(headers, set(self.declared("sectionName")))

    def test_visible_controls_match_the_explicit_catalog(self):
        ui_entries = set(re.findall(r"(?<!\.)\b(?:row|option)\([^\n]*?\bR.string.(\w+)", self.menu))
        ui_entries.update(re.findall(r"visibility\.item\([^;]+?R\.string\.(\w+)\);", self.menu))
        keys = set(self.declared("itemName"))
        # Optional module rows need not be present in every distribution. The editor
        # can only display an entry registered by an actual row in this build.
        self.assertLessEqual(ui_entries - NATIVE, keys)
        self.assertFalse(NATIVE & keys)
        self.assertNotIn("LumaMenuVisibility", keys)

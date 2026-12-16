"""Check the two mod dictionaries before Telegram compiles them to binary assets."""
from collections import Counter
from pathlib import Path
import re
import unittest
from xml.etree import ElementTree


SOURCES = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
ARGUMENT = re.compile(r"%(?:\d+\$)?(?:\.[0-9]+)?[dsf]")


class LocalizationTest(unittest.TestCase):
    def dictionary(self, folder):
        entries = {}
        for file in sorted((SOURCES / "mod/res" / folder).glob("mod_*.xml")):
            for node in ElementTree.parse(file).findall("string"):
                key = node.attrib["name"]
                self.assertNotIn(key, entries, str(file))
                value = "".join(node.itertext()).strip()
                self.assertTrue(value, key)
                entries[key] = Counter(ARGUMENT.findall(value))
        self.assertTrue(entries)
        return entries

    def test_matching_labels_and_format_arguments(self):
        english = self.dictionary("values")
        russian = self.dictionary("values-ru")
        self.assertEqual(set(english), set(russian))
        for key in english:
            self.assertEqual(english[key], russian[key], key)

    def test_names_do_not_replace_upstream_labels(self):
        names = set(self.dictionary("values"))
        for folder in ("values", "values-ru"):
            upstream = ElementTree.parse(SOURCES / "main/res" / folder / "strings.xml")
            self.assertFalse(names.intersection(node.attrib["name"] for node in upstream.findall("string")))

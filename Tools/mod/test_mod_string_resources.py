"""Reject raw Android string lookups for asset-backed Luma UI labels.

Release resource shrinking drops the generated Android values. Use Telegram's
LocaleController/getString for these names, including when passing text to views.
"""

from pathlib import Path
import re
import unittest
from xml.etree import ElementTree


ROOT = Path(__file__).resolve().parents[2]
MOD = ROOT / "TMessagesProj/src/mod"
MODULE_RES = ROOT / "TMessagesProj/src/main/res"
APP_RES = ROOT / "TMessagesProj_App/src/main/res"
STRINGS_TASK = ROOT / "buildSrc/src/main/kotlin/org/telegram/tasks/TelegramStringsTask.kt"
ANDROID = "{http://schemas.android.com/apk/res/android}"
XML_TEXT_ATTRS = ("text", "hint", "title", "subtitle", "summary", "contentDescription")
# These view types' one-argument setText/setHint resolve Android resource IDs.
TEXT_VIEW_DECL = re.compile(r"\b(?:TextView|EditText|Button|CheckedTextView|"
                            r"RadioButton|CheckBox|Switch|AutoCompleteTextView)\s+(\w+)\b")
CONTEXT_DECL = re.compile(r"\b(?:Context|Activity|Application|Resources)\s+(\w+)\b")
NON_CODE = re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'')
STRING_ID = re.compile(r"(?:org\.telegram\.messenger\.)?R\.string\.(\w+)")
CALL = re.compile(
    r"(?P<receiver>\b\w+|\bget(?:ParentActivity|Context|ApplicationContext|Resources)\(\))"
    r"\s*\.\s*(?P<method>setText|setHint|getString|getText|makeText)\s*\("
)


def masked_java(source):
    return NON_CODE.sub(lambda m: re.sub(r"[^\n]", " ", m.group()), source)


def top_level_parts(text, delimiters):
    parts = []
    start = depth = 0
    for i, char in enumerate(text):
        if char in delimiters and depth == 0:
            parts.append(text[start:i])
            start = i + 1
        elif char in "([{":
            depth += 1
        elif char in ")]}":
            depth -= 1
        if depth < 0:
            return parts, text[start:i]
    return parts, text[start:]


def raw_resource_ids(expr):
    expr = expr.strip()
    while expr.startswith("(") and expr.endswith(")"):
        _, remainder = top_level_parts(expr[1:], "")
        if len(remainder) != len(expr) - 2:
            break
        expr = expr[1:-1].strip()
    if match := STRING_ID.fullmatch(expr):
        return {match.group(1)}
    # Match raw branches, but not nested getString/formatString arguments.
    branches, tail = top_level_parts(expr, "?:")
    if len(branches) > 1:
        return set().union(*(raw_resource_ids(part) for part in branches[1:] + [tail]))
    return set()


def java_raw_label_uses(source, generated):
    code = masked_java(source)
    text_views = set(TEXT_VIEW_DECL.findall(code))
    contexts = set(CONTEXT_DECL.findall(code)) | {
        "getContext()", "getApplicationContext()", "getParentActivity()", "getResources()",
    }
    findings = []
    for call in CALL.finditer(code):
        receiver, method = call.group("receiver", "method")
        offset = call.end()
        if method in ("setText", "setHint") and receiver in text_views:
            arg = 0
        elif method in ("getText", "getString") and receiver in contexts:
            arg = 0
        elif method == "makeText" and receiver == "Toast":
            arg = 1
        else:
            continue
        parts, tail = top_level_parts(code[offset:], ",")
        args = parts + [tail]
        if arg < len(args):
            findings.extend((code.count("\n", 0, offset) + 1, method, name)
                            for name in sorted(raw_resource_ids(args[arg]) & generated))
    return findings


def generated_names():
    path_sets = (
        sorted((MOD / "res").glob("values*/mod_*.xml")),
        sorted(MODULE_RES.glob("values*/strings.xml")),
        sorted(APP_RES.glob("values*/strings.xml")),
    )
    exclusions_source = STRINGS_TASK.read_text(encoding="utf-8").split("GENERATED_EXCLUSIONS = setOf(", 1)[1]
    exclusions = set(re.findall(r'"(\w+)"', exclusions_source.split(")", 1)[0]))
    names = {node.attrib["name"]
             for paths in path_sets for path in paths
             for node in ElementTree.parse(path).getroot().findall("string")}
    return names - exclusions


class ModRawStringsTest(unittest.TestCase):
    def test_detector_covers_multiline_and_leaves_resolved_strings_alone(self):
        source = """
          TextView label;
          Context context;
          label.setText(
              R.string.LumaExample);
          label.setHint(enabled ? (R.string.LumaExample) : R.string.AppName);
          label.setText(LocaleController.getString(R.string.LumaExample));
          label.setText(R.string.AppName);
          context.getString(R.string.LumaExample);
          Toast.makeText(context, R.string.LumaExample, 0);
          // label.setText(R.string.LumaExample);
          custom.setText(R.string.LumaExample);
        """
        self.assertEqual(
            [x[1] for x in java_raw_label_uses(source, {"LumaExample"})],
            ["setText", "setHint", "getString", "makeText"],
        )

    def test_mod_uses_asset_resolver_for_generated_ui_strings(self):
        names = generated_names()
        self.assertIn("LumaCloudAssistantEmptyChat", names)
        self.assertNotIn("AppName", names)
        findings = []
        for path in sorted((MOD / "java").rglob("*.java")):
            for line, method, name in java_raw_label_uses(path.read_text(encoding="utf-8"), names):
                findings.append(f"{path.relative_to(ROOT)}:{line}: {method}(R.string.{name})")
        for path in sorted((MOD / "res").rglob("*.xml")):
            for node in ElementTree.parse(path).getroot().iter():
                for attr in XML_TEXT_ATTRS:
                    value = node.get(ANDROID + attr, "")
                    if value.startswith("@string/") and value[8:] in names:
                        findings.append(f"{path.relative_to(ROOT)}: android:{attr}={value}")
        self.assertEqual([], findings, "\n".join(findings))

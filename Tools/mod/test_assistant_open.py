"""Run the chat renderer with stripped resources and check the settings catalog wiring."""

from pathlib import Path
import re
import subprocess
import tempfile
import unittest


MOD = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod/java/org/telegram"
AI = MOD / "lumaassistant"

HARNESS = """import java.util.ArrayList;
import java.util.List;

public class AssistantOpenSmoke {
    static final class R {
        static final class string {
            static final int LumaCloudAssistantEmptyChat = 1, LumaCloudAssistantSettingsTitle = 2,
                LumaCloudAssistantSettingsNote = 3, LumaCloudAssistantSampleChat = 4,
                LumaCloudAssistantSampleIdeas = 5, LumaCloudAssistantSampleSettings = 6,
                LumaCloudAssistantSampleStyle = 7, LumaCloudAssistantChatNote = 8,
                LumaCloudAssistantExamples = 9, LumaCloudAssistantYou = 10, LumaCloudAssistantTitle = 11;
        }
        static final class drawable {
            static final int msg_theme = 1, msg_msgbubble = 2;
        }
    }

    static String getString(int resource) { return "localized-" + resource; }
    static final int WRAP_CONTENT = -2, MATCH_PARENT = -1;
    static final class LayoutParams { int gravity; }
    static final class Gravity { static final int CENTER = 1, START = 2, END = 3, CENTER_VERTICAL = 16; }
    static final class Typeface { static final Object DEFAULT = null; static final int BOLD = 1; }
    static final class Build {
        static final class VERSION { static final int SDK_INT = 30; }
        static final class VERSION_CODES { static final int P = 28; }
    }
    static Object icon(int resource, int size, int tint) { return resource; }
    static class TextView {
        String text = "";
        int color;
        void setText(int rawResourceId) { throw new AssertionError("Stripped Android resource"); }
        void setText(CharSequence value) { text = value.toString(); }
        void setTextColor(int value) { color = value; }
        boolean heading;
        void setAccessibilityHeading(boolean value) { heading = value; }
        void setCompoundDrawablePadding(int padding) {}
        void setCompoundDrawablesRelative(Object start, Object top, Object end, Object bottom) {}
        void setGravity(int value) {}
        void setTypeface(Object family, int style) {}
        void setBackground(Object fill) {}
        void setPadding(int left, int top, int right, int bottom) {}
        void setTextIsSelectable(boolean value) {}
        void setLineSpacing(float extra, float multiplier) {}
    }
    static final class ColorUtils {
        static int blendARGB(int from, int to, float weight) { return to; }
    }
    static final class CustomUiDrawHelper {
        static int readableText(int text, int background) { return text; }
    }
    static final class ThreadFixture {
        final List<TextView> children = new ArrayList<>();
        final List<Integer> alignments = new ArrayList<>();
        void addView(TextView view, LayoutParams params) {
            children.add(view);
            alignments.add(params.gravity);
        }
    }

    int page, accent, ink = 12, muted, floatingInk, floatingMuted, floatingAccent;
    boolean settings;
    ThreadFixture thread = new ThreadFixture();
    ArrayList<Runnable> colors = new ArrayList<>();
    static int startEdge() { return Gravity.START; }
    static int endEdge() { return Gravity.END; }
    static void inlineIcons(TextView view, Object leading, Object trailing) { view.setCompoundDrawablesRelative(leading, null, trailing, null); }
    static int dp(int value) { return value; }
    static LayoutParams margins(int w, int s, int t, int e, int b) { return new LayoutParams(); }
    static TextView text(int size) { return new TextView(); }
    static Object pill(int fill, int radius) { return new Object(); }
    static Object outlined(int fill, int radius, int stroke) { return new Object(); }
    void sample(int label) { thread.children.add(text(14)); }

    /* PRODUCTION_HANDLERS */

    public static void main(String[] args) {
        AssistantOpenSmoke s = new AssistantOpenSmoke();
        s.welcome();
        if (!s.thread.children.get(0).text.equals("localized-1") || !s.thread.children.get(0).heading
                || !s.thread.children.get(1).text.equals("localized-8")
                || !s.thread.children.get(2).text.equals("localized-9")) throw new AssertionError("Missing chat introduction");
        s.settings = true;
        s.thread = new ThreadFixture();
        s.welcome();
        if (!s.thread.children.get(0).text.equals("localized-2")
                || !s.thread.children.get(1).text.equals("localized-3")) throw new AssertionError("Missing setup labels");
        s.thread = new ThreadFixture();
        s.bubble(true, "question");
        s.bubble(false, "answer");
        TextView first = s.thread.children.get(1);
        if (!s.thread.children.get(0).text.equals("localized-10") || !first.text.equals("question")
                || !s.thread.children.get(2).text.equals("localized-11") || !s.thread.children.get(3).text.equals("answer")
                || !s.thread.alignments.equals(List.of(Gravity.END, Gravity.END, Gravity.START, Gravity.START))) {
            throw new AssertionError("Speaker and message must align");
        }
        s.ink = 17;
        s.colors.forEach(Runnable::run);
        if (first.color != 17 || s.thread.children.get(1) != first) throw new AssertionError("Theme repaint");
    }
}
"""


class AssistantOpenTest(unittest.TestCase):
    def test_empty_and_populated_transcript_use_the_release_language_resolver(self):
        view = (AI / "AssistantChatView.java").read_text()
        handlers = []
        for method in ("welcome", "bubble"):
            match = re.search(rf"^    private void {method}\([^)]*\) \{{\n[\s\S]*?^    \}}", view, re.MULTILINE)
            self.assertIsNotNone(match, method)
            handlers.append(match.group(0))
        with tempfile.TemporaryDirectory() as work:
            entry = Path(work) / "AssistantOpenSmoke.java"
            entry.write_text(HARNESS.replace("    /* PRODUCTION_HANDLERS */", "\n\n".join(handlers)))
            result = subprocess.run(["java", str(entry)], capture_output=True, text=True, timeout=30)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_catalog_matches_profile_and_personal_switches(self):
        config = (MOD / "messenger/forkgram/CustomUiConfig.java").read_text()
        profile = config.split("private static ProfileJsonEnvelope snapshotProfile()", 1)[1].split("return j;", 1)[0]
        # The profile version and legacy alias are managed locally.
        keys = set(re.findall(r'j.put\("(\w+)"', profile)) - {"v", "fabHideStories"}
        options = (MOD / "messenger/forkgram/PersonalOption.java").read_text()
        personal = {key.lower() for key in re.findall(r"^    ([A-Z_]+)\(P_", options, re.MULTILINE)}
        local = (AI / "AssistantSettingsBridge.java").read_text()
        keys.update(re.findall(r'local.addProperty\("(\w+)"', local))
        labels = (AI / "AssistantSettingsSummary.java").read_text().split("private static int label", 1)[1]
        self.assertSetEqual(keys, set(re.findall(r'case "(\w+)"', labels)))
        schema = (AI / "AssistantSettingsProposal.java").read_text().split("static {", 1)[1].split("static final String SYSTEM_PROMPT", 1)[0]
        for key in keys | personal:
            self.assertRegex(schema, rf"\b{key}\b")

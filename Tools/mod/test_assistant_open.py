"""Exercise the Android assistant transcript renderer with stripped release resources."""

from pathlib import Path
import re
import subprocess
import tempfile
import unittest


ACTIVITY = (
    Path(__file__).resolve().parents[2]
    / "TMessagesProj/src/mod/java/org/telegram/lumaassistant/AssistantActivity.java"
)

HARNESS = """import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class AssistantOpenSmoke {
    static final class R {
        static final class string {
            static final int LumaCloudAssistantEmptyChat = 1;
            static final int LumaCloudAssistantYou = 2;
            static final int LumaCloudAssistantReplyLabel = 3;
        }
    }

    // Generated R.string IDs are stable but their Android resources are dropped
    // in the minified APK. LocaleController resolves values from language assets.
    static final class Resources {
        static final class NotFoundException extends RuntimeException {
            NotFoundException(int id) { super("No Android resource for Luma string ID " + id); }
        }
    }

    static String getString(int resource) {
        return switch (resource) {
            case R.string.LumaCloudAssistantEmptyChat -> "Empty chat";
            case R.string.LumaCloudAssistantYou -> "You";
            case R.string.LumaCloudAssistantReplyLabel -> "Qwen";
            default -> throw new AssertionError("Unexpected localization ID: " + resource);
        };
    }

    static class View {}

    static final class LinearLayout extends View {
        static final int VERTICAL = 1;
        final List<View> children = new ArrayList<>();
        LinearLayout(Object context) {}
        Object getContext() { return this; }
        void removeAllViews() { children.clear(); }
        void setOrientation(int orientation) {}
        void setPadding(int left, int top, int right, int bottom) {}
        void setBackground(GradientDrawable fill) {}
    }

    static final class TextView extends View {
        String text = "";
        int color;
        TextView(Object context) {}
        void setText(int rawResourceId) { throw new Resources.NotFoundException(rawResourceId); }
        void setText(CharSequence value) { text = value.toString(); }
        void setTextColor(int color) { this.color = color; }
        void setTypeface(Object family, int style) {}
        void setTextSize(int size) {}
        void setSaveEnabled(boolean enabled) {}
    }

    static final class GradientDrawable {
        void setColor(int color) {}
        void setCornerRadius(float radius) {}
    }

    static final class Typeface {
        static final Object DEFAULT = new Object();
        static final int BOLD = 1;
    }

    static final class ColorUtils {
        static int blendARGB(int from, int to, float weight) { return to; }
    }

    static final class CustomUiDrawHelper {
        static int readableText(int text, int background) { return text; }
    }

    static final class WorkerAssistantClient {
        record Message(String role, String content) {}
    }

    static final class ConversationFixture {
        final List<WorkerAssistantClient.Message> messages = new ArrayList<>();
        List<WorkerAssistantClient.Message> transcript() { return messages; }
    }

    LinearLayout transcript = new LinearLayout(null);
    final ConversationFixture conversations = new ConversationFixture();
    final ArrayList<Runnable> transcriptPalettePainters = new ArrayList<>();
    int themeColor = 1;
    int surfaceSecondary() { return themeColor; }
    int surfaceText() { return themeColor; }
    int pageColor() { return 2; }
    int surfaceColor() { return 2; }
    int accentOnSurface() { return 2; }
    static int dp(int value) { return value; }

    static void add(LinearLayout parent, View child, int margin) {
        parent.children.add(child);
    }

    /* PRODUCTION_RENDERER */
    /* PRODUCTION_PAINTER */

    static List<String> visibleStrings(LinearLayout parent) {
        List<String> out = new ArrayList<>();
        for (View child : parent.children) {
            if (child instanceof TextView text) out.add(text.text);
            if (child instanceof LinearLayout group) out.addAll(visibleStrings(group));
        }
        return out;
    }

    static void check(AssistantOpenSmoke screen, String... expected) {
        List<String> actual = visibleStrings(screen.transcript);
        if (!actual.equals(Arrays.asList(expected))) throw new AssertionError(actual);
    }

    public static void main(String[] args) {
        AssistantOpenSmoke screen = new AssistantOpenSmoke();
        // createView calls this on an empty conversation before the first POST.
        screen.renderCloudTranscript();
        check(screen, "Empty chat");

        screen.conversations.messages.add(new WorkerAssistantClient.Message("user", "question"));
        screen.conversations.messages.add(new WorkerAssistantClient.Message("assistant", "answer"));
        screen.renderCloudTranscript();
        check(screen, "You", "question", "Qwen", "answer");
        LinearLayout firstBubble = (LinearLayout) screen.transcript.children.get(0);
        TextView original = (TextView) firstBubble.children.get(0);
        screen.themeColor = 17;
        screen.transcriptPalettePainters.forEach(Runnable::run);
        if (screen.transcript.children.get(0) != firstBubble || original.color != 17) {
            throw new AssertionError("Theme colors must repaint existing message views");
        }

        screen.conversations.messages.clear();
        screen.renderCloudTranscript();
        check(screen, "Empty chat");
    }
}
"""


def run_renderer(activity_source: str) -> subprocess.CompletedProcess:
    # Top-level Java methods in the screen use an outer four-space closing brace.
    match = re.search(
        r"^    private void renderCloudTranscript\(\) \{\n[\s\S]*?^    \}",
        activity_source,
        re.MULTILINE,
    )
    if not match:
        raise AssertionError("Could not locate production transcript renderer")
    painter = re.search(
        r"^    private void paintTranscript\(Runnable painter\) \{\n[\s\S]*?^    \}",
        activity_source,
        re.MULTILINE,
    )
    if not painter:
        raise AssertionError("Could not locate production transcript palette binder")
    source = HARNESS.replace("    /* PRODUCTION_RENDERER */", match.group(0)).replace(
        "    /* PRODUCTION_PAINTER */", painter.group(0)
    )
    with tempfile.TemporaryDirectory() as work:
        entry = Path(work) / "AssistantOpenSmoke.java"
        entry.write_text(source)
        return subprocess.run(
            ["java", str(entry)], capture_output=True, text=True, timeout=30
        )


class AssistantOpenTest(unittest.TestCase):
    def test_empty_and_populated_transcript_use_the_release_language_resolver(self):
        result = run_renderer(ACTIVITY.read_text())
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

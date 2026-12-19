"""Run the assistant's real clear/edit handlers against a minimal dialog and UI state fixture."""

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
import java.util.List;

class AssistantEntryState {
    static final class R {
        static final class string {
            static final int LumaCloudAssistantClear = 1;
            static final int LumaCloudAssistantClearConfirm = 2;
            static final int Cancel = 3;
        }
    }

    interface Click { void accept(AlertDialog dialog, int which); }
    static final class AlertDialog {
        final Click positive;
        final Click negative;
        AlertDialog(Click positive, Click negative) {
            this.positive = positive;
            this.negative = negative;
        }
        static class Builder {
            Click positive;
            Click negative;
            Builder(Object activity, Object resources) {}
            Builder setTitle(String value) { return this; }
            Builder setMessage(String value) { return this; }
            Builder setPositiveButton(String label, Click action) { positive = action; return this; }
            Builder setNegativeButton(String label, Click action) { negative = action; return this; }
            AlertDialog create() { return new AlertDialog(positive, negative); }
        }
        void confirm() { positive.accept(this, 0); }
        void cancel() { if (negative != null) negative.accept(this, 0); }
    }

    static final class ApplicationLoader { static boolean mainInterfacePaused; }
    static final class SharedConfig { static boolean appLocked, isWaitingForPasscodeEnter; }
    enum Work { IDLE, BUSY }
    static final class ConversationFixture {
        final List<String> messages = new ArrayList<>();
        long id = 4;
        int clears;
        long activeId() { return id; }
        List<String> transcript() { return messages; }
        void clearActive() { clears++; messages.clear(); }
    }
    static final class ResultFixture {
        String text = "";
        void setText(String value) { text = value; }
    }

    boolean cloud = true;
    boolean settingsMode;
    boolean hasAnswer;
    boolean destroyed;
    boolean isPaused;
    boolean top = true;
    final Object parent = new Object();
    Work work = Work.IDLE;
    Object pendingSetting;
    final ResultFixture result = new ResultFixture();
    final ConversationFixture conversations = new ConversationFixture();
    AlertDialog dialog;
    long historyUserId = 32;
    long actualUserId = 32;
    long epoch = 5;
    int status;
    int renders;
    int refreshes;
    int clearedDrafts;

    Object getParentActivity() { return parent; }
    Object getResourceProvider() { return null; }
    static String getString(int resource) { return Integer.toString(resource); }
    boolean isLastFragment() { return top; }
    void synchronizeCloudIdentity() { historyUserId = actualUserId; }
    void setGenerationStatus(int value) { status = value; }
    void render() { renders++; }
    void refreshEntryControls() { refreshes++; }
    void clearComposer() { clearedDrafts++; }
    void resetCloudEntry() { clearComposer(); setGenerationStatus(0); render(); }
    void showDialog(AlertDialog value) { dialog = value; }

    /* PRODUCTION_HANDLERS */

    static void expect(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    public static void main(String[] args) {
        AssistantEntryState screen = new AssistantEntryState();
        screen.conversations.messages.add("kept");
        screen.clearCurrentEntry();
        expect(screen.dialog != null && screen.conversations.clears == 0, "Opening the prompt erased chat");
        screen.dialog.cancel();
        expect(screen.conversations.clears == 0, "Cancelling erased chat");

        screen.clearCurrentEntry();
        screen.conversations.id++;
        screen.dialog.confirm();
        expect(screen.conversations.clears == 0, "Stale confirmation erased another chat");

        screen.clearCurrentEntry();
        screen.actualUserId++;
        screen.dialog.confirm();
        expect(screen.conversations.clears == 0, "Stale confirmation crossed account identity");

        screen.clearCurrentEntry();
        screen.epoch++;
        screen.dialog.confirm();
        expect(screen.conversations.clears == 0, "Confirmation survived an invalidated screen");
        screen.clearCurrentEntry();
        SharedConfig.appLocked = true;  // A passcode overlay; fragment itself is not paused.
        screen.dialog.confirm();
        expect(!screen.canUseScreen() && screen.conversations.clears == 0, "Passcode overlay left cloud screen actionable");
        SharedConfig.appLocked = false;
        SharedConfig.isWaitingForPasscodeEnter = true;
        expect(!screen.canUseScreen(), "Screen usable during passcode transition");
        SharedConfig.isWaitingForPasscodeEnter = false;
        ApplicationLoader.mainInterfacePaused = true;
        expect(!screen.canUseScreen(), "Cloud screen usable in a paused app");
        ApplicationLoader.mainInterfacePaused = false;
        screen.clearCurrentEntry();
        screen.dialog.confirm();
        expect(screen.conversations.clears == 1 && screen.clearedDrafts == 1, "Valid confirmation did not clear chat");

        screen.dialog = null;
        screen.clearCurrentEntry();
        expect(screen.dialog == null && screen.clearedDrafts == 2, "Empty chat draft clear should be immediate");

        screen.settingsMode = true;
        Object suggestion = new Object();
        screen.pendingSetting = suggestion;
        screen.hasAnswer = true;
        screen.result.text = "Old proposal";
        screen.status = 42;
        screen.onComposerChanged("");
        expect(screen.pendingSetting == suggestion, "Programmatic clear when presenting a suggestion discarded it");
        int before = screen.renders;
        screen.onComposerChanged("new question");
        expect(screen.pendingSetting == null && !screen.hasAnswer && screen.result.text.isEmpty()
                && screen.status == 0 && screen.renders == before + 1, "A new draft kept the old proposal");
    }
}
"""


class AssistantEntryStateTest(unittest.TestCase):
    def test_chat_clear_is_scoped_and_edit_invalidates_a_wizard_proposal(self):
        activity = ACTIVITY.read_text()
        handlers = []
        for method in ("onComposerChanged", "clearCurrentEntry", "canUseScreen"):
            pattern = rf"^    private (?:void|boolean) {method}\([^)]*\) \{{\n[\s\S]*?^    \}}"
            match = re.search(pattern, activity, re.MULTILINE)
            self.assertIsNotNone(match, method)
            handlers.append(match.group(0))
        with tempfile.TemporaryDirectory() as work:
            entry = Path(work) / "AssistantEntryState.java"
            entry.write_text(HARNESS.replace("    /* PRODUCTION_HANDLERS */", "\n\n".join(handlers)))
            result = subprocess.run(
                ["java", str(entry)], capture_output=True, text=True, timeout=30
            )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

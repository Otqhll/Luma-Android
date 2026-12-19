"""Run the real first-send and removal handlers without contacting the Worker."""

from pathlib import Path
import re
import subprocess
import tempfile
import unittest

ACTIVITY = (Path(__file__).resolve().parents[2] /
            "TMessagesProj/src/mod/java/org/telegram/lumaassistant/AssistantActivity.java")

HARNESS = """
class AssistantEntryState {
    static final class R {
        static final class string {
            static final int LumaCloudAssistantClear = 1, LumaCloudAssistantClearConfirm = 2,
                LumaCloudAssistantDeleteChat = 3, LumaCloudAssistantDeleteChatConfirm = 4,
                LumaCloudAssistantAccept = 5, LumaCloudAssistantConsent = 6,
                LumaCloudAssistantConfirmTitle = 7, Cancel = 8;
        }
    }
    interface Click { void accept(AlertDialog dialog, int which); }
    static final class AlertDialog {
        Click positive;
        static class Builder {
            AlertDialog dialog = new AlertDialog();
            Builder(Object activity, Object resources) {}
            Builder setTitle(String value) { return this; }
            Builder setMessage(String value) { return this; }
            Builder setPositiveButton(String label, Click action) { dialog.positive = action; return this; }
            Builder setNegativeButton(String label, Click action) { return this; }
            AlertDialog create() { return dialog; }
        }
        void confirm() { positive.accept(this, 0); }
    }

    static final class ApplicationLoader { static boolean mainInterfacePaused; }
    static final class SharedConfig { static boolean appLocked, isWaitingForPasscodeEnter; }
    static final class WorkerAssistantClient { static String ENDPOINT = "test"; }
    static final class LocaleController { static String formatString(int id, String s) { return s; } }
    static final class AssistantConversations {
        java.util.List<String> messages = new java.util.ArrayList<>();
        long id = 4;
        String draft = "Hello";
        long activeId() { return id; }
        String draft() { return draft; }
        java.util.List<String> transcript() { return messages; }
        void clearActive() { draft = ""; messages.clear(); }
        void delete(long target) { if (target != id) throw new AssertionError(); clearActive(); }
        static boolean hasPromptContent(String text) { return !text.isBlank(); }
    }
    static final class Prefs {
        Long saved;
        Prefs getPreferences() { return this; }
        Prefs edit() { return this; }
        long getLong(String key, long fallback) { return saved == null ? fallback : saved; }
        Prefs putLong(String key, long value) { saved = value; return this; }
        void apply() {}
    }
    static final String CONSENT = "test";
    Prefs prefs = new Prefs();
    Prefs getUserConfig() { return prefs; }
    boolean settingsMode, destroyed, isPaused;
    long userId = 32, actualUserId = 32, epoch = 5;
    int sends;
    Object receipt, call, screen = new Object();
    final AssistantConversations chats = new AssistantConversations(), setup = new AssistantConversations();
    AlertDialog dialog;
    Object getParentActivity() { return screen; }
    Object getResourceProvider() { return null; }
    static String getString(int resource) { return Integer.toString(resource); }
    boolean isLastFragment() { return true; }
    boolean synchronizeIdentity() { return userId == actualUserId; }
    void showDialog(AlertDialog value) { dialog = value; }
    void send(String text) { sends++; }
    String title(Object ignored) { return "test"; }
    void refresh() {}
    void clearSettingsUndo() { receipt = null; }
    void invalidateRequest() { call = null; epoch++; }

    /* PRODUCTION_HANDLERS */

    static void expect(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
    public static void main(String[] args) {
        AssistantEntryState s = new AssistantEntryState();
        s.sendOrStop();
        expect(s.dialog != null && s.sends == 0 && !s.consented(), "First send bypassed consent");
        s.dialog = null; // dismiss
        s.sendOrStop();
        expect(s.dialog != null && s.sends == 0, "Dismissal persisted consent");
        s.actualUserId++;
        s.dialog.confirm();
        expect(s.sends == 0 && !s.consented(), "Consent crossed accounts");
        s.actualUserId--;
        s.sendOrStop();
        s.epoch++;
        s.dialog.confirm();
        expect(s.sends == 0 && !s.consented(), "Expired confirmation sent data");
        s.sendOrStop();
        s.chats.draft = "edited";
        s.dialog.confirm();
        expect(s.sends == 0 && !s.consented(), "Confirmed a different draft");
        s.sendOrStop();
        SharedConfig.appLocked = true;
        s.dialog.confirm();
        expect(s.sends == 0 && !s.consented(), "Passcode overlay left dialog active");
        SharedConfig.appLocked = false;
        SharedConfig.isWaitingForPasscodeEnter = true;
        expect(!s.canUseScreen(), "Passcode transition");
        SharedConfig.isWaitingForPasscodeEnter = false;
        ApplicationLoader.mainInterfacePaused = true;
        expect(!s.canUseScreen(), "Background send");
        ApplicationLoader.mainInterfacePaused = false;
        s.sendOrStop();
        s.dialog.confirm();
        expect(s.sends == 1 && s.consented(), "First confirmation did not send");
        s.dialog = null;
        s.sendOrStop();
        expect(s.sends == 2 && s.dialog == null, "Repeated confirmation");
        AssistantEntryState reopened = new AssistantEntryState();
        reopened.prefs = s.prefs;
        reopened.settingsMode = true;
        reopened.sendOrStop();
        expect(reopened.sends == 1 && reopened.dialog == null, "Consent lost across modes or reopen");
        reopened.userId = reopened.actualUserId = 45;
        reopened.sendOrStop();
        expect(reopened.sends == 1 && reopened.dialog != null, "Consent reused after account replacement");

        s.chats.messages.add("kept");
        s.confirmRemoval(false);
        s.chats.id++;
        s.dialog.confirm();
        expect(!s.chats.messages.isEmpty(), "Stale removal erased another chat");
        s.confirmRemoval(false);
        s.epoch++;
        s.dialog.confirm();
        expect(!s.chats.messages.isEmpty(), "Removal survived invalidation");
        s.confirmRemoval(false);
        s.dialog.confirm();
        expect(s.chats.messages.isEmpty() && s.chats.draft.isEmpty(), "Clear did not reset chat");
    }
}
"""


class AssistantEntryStateTest(unittest.TestCase):
    def test_scoped_consent_and_chat_removal(self):
        activity = ACTIVITY.read_text()
        handlers = []
        for method in ("active", "canUseScreen", "ready", "consented", "sendOrStop", "confirmRemoval"):
            pattern = rf"^    (?:private )?\w+ {method}\([^)]*\) \{{\n[\s\S]*?^    \}}"
            match = re.search(pattern, activity, re.MULTILINE)
            self.assertIsNotNone(match, method)
            handlers.append(match.group(0))
        with tempfile.TemporaryDirectory() as work:
            entry = Path(work) / "AssistantEntryState.java"
            entry.write_text(HARNESS.replace("    /* PRODUCTION_HANDLERS */", "\n\n".join(handlers)))
            result = subprocess.run(["java", str(entry)], capture_output=True, text=True, timeout=30)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

"""JVM-only regression for the actual Contacts backdrop guard; no Android runtime or contacts."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
CONTACTS = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/ContactsActivity.java"
TABS = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java"


class ContactsWallpaperScopeTest(unittest.TestCase):
    def test_only_regular_contacts_shows_passive_layer(self):
        src = CONTACTS.read_text(encoding="utf-8")
        methods = []
        for name in ("isMainContactsWallpaperScope", "canShowContactsWallpaper", "updateContactsWallpaper"):
            match = re.search(rf"    private (?:void|boolean) {name}\(\) \{{.*?\n    \}}", src, re.S)
            self.assertIsNotNone(match, name)
            methods.append(match.group())
        fixtures = """
class ContactsWallpaperScopeCheck {
    static class Build {
        static class VERSION { static int SDK_INT = 36; }
        static class VERSION_CODES { static final int M = 23; }
    }
    static class View {
        static final int VISIBLE = 0, INVISIBLE = 4;
        int visibility = INVISIBLE;
        void setVisibility(int visibility) { this.visibility = visibility; }
    }
    static class Manifest {
        static class permission { static final String READ_CONTACTS = "android.permission.READ_CONTACTS"; }
    }
    static class PackageManager { static final int PERMISSION_GRANTED = 0; }
    static class UserConfig {
        static final UserConfig CONFIG = new UserConfig();
        boolean syncContacts = true;
        static UserConfig getInstance(int account) { return CONFIG; }
    }
    static class Activity {
        int granted = PackageManager.PERMISSION_GRANTED;
        int checkSelfPermission(String perm) {
            if (!Manifest.permission.READ_CONTACTS.equals(perm)) throw new AssertionError(perm);
            return granted;
        }
    }
    static class Bar {
        boolean action;
        boolean isActionModeShowed() { return action; }
    }
    Activity parentActivity = new Activity();
    Activity getParentActivity() { return parentActivity; }
    final Bar simpleActionBar = new Bar();
    final java.util.Set<Object> selectedContacts = new java.util.HashSet<>();
    final View contactsWallpaper = new View();
    boolean contactsWallpaperAvailable = true, hasMainTabs = true, needPhonebook = true;
    boolean needFinishFragment, onlyUsers, destroyAfterSelect, returnAsResult, createSecretChat, searching;
    long chatId, channelId;
    Object delegate, selectAlertString, ignoreUsers;
    int currentAccount;
"""
        scenarios = """
    void visible(boolean visible) {
        updateContactsWallpaper();
        if (contactsWallpaper.visibility != (visible ? View.VISIBLE : View.INVISIBLE)) {
            throw new AssertionError("incorrect backdrop visibility");
        }
    }
    void verify() {
        visible(true);
        contactsWallpaperAvailable = false; visible(false); contactsWallpaperAvailable = true;
        hasMainTabs = false; visible(false); hasMainTabs = true;
        needPhonebook = false; visible(false); needPhonebook = true;
        needFinishFragment = true; visible(false); needFinishFragment = false;
        onlyUsers = true; visible(false); onlyUsers = false;
        destroyAfterSelect = true; visible(false); destroyAfterSelect = false;
        returnAsResult = true; visible(false); returnAsResult = false;
        createSecretChat = true; visible(false); createSecretChat = false;
        searching = true; visible(false); searching = false;
        chatId = 123; visible(false); chatId = 0;
        channelId = 123; visible(false); channelId = 0;
        delegate = new Object(); visible(false); delegate = null;
        selectAlertString = new Object(); visible(false); selectAlertString = null;
        ignoreUsers = new Object(); visible(false); ignoreUsers = null;
        selectedContacts.add(new Object()); visible(false); selectedContacts.clear();
        simpleActionBar.action = true; visible(false); simpleActionBar.action = false;
        parentActivity.granted = -1; visible(false);
        parentActivity = null; visible(false);
        UserConfig.CONFIG.syncContacts = false; visible(true);
        UserConfig.CONFIG.syncContacts = true;
        Build.VERSION.SDK_INT = 22; visible(true);
        Build.VERSION.SDK_INT = 36; parentActivity = new Activity(); visible(true);
    }
    public static void main(String[] args) { new ContactsWallpaperScopeCheck().verify(); }
}
"""
        with tempfile.TemporaryDirectory() as work:
            runner = Path(work) / "ContactsWallpaperScopeCheck.java"
            runner.write_text(fixtures + "\n".join(methods) + scenarios, encoding="utf-8")
            result = subprocess.run(["java", str(runner)], text=True, capture_output=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)

    def test_scope_and_native_list_structure_unchanged(self):
        src = CONTACTS.read_text(encoding="utf-8")
        tabs = TABS.read_text(encoding="utf-8")
        self.assertRegex(tabs, r'(?s)args.putBoolean\("needPhonebook", true\);\s*args.putBoolean\("needFinishFragment", false\);\s*args.putBoolean\("hasMainTabs", true\);\s*return new ContactsActivity\(args\);')
        self.assertIn("contactsWallpaper = LumaSettingsSurface.attach(this, root, active ->", src)
        self.assertIn("ThemeBind.backgroundColor(contentView, Theme.key_windowBackgroundGray", src)
        self.assertIn("listView.setSections();", src)
        self.assertNotIn("setSectionsBackgroundDrawer", src)
        self.assertNotIn("setSectionsDrawBackground", src)
        self.assertNotIn("setForegroundActive", src)

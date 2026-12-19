"""Protect the main own-profile tab from bypassing Luma's local privacy controls."""
from pathlib import Path
import unittest


UI = Path(__file__).resolve().parents[2] / "TMessagesProj/src/main/java/org/telegram/ui"


class MainProfilePrivacyTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.profile = (UI / "ProfileActivity.java").read_text()
        cls.tabs = (UI / "MainTabsActivity.java").read_text()
        cls.editor = (UI / "UserInfoActivity.java").read_text()

    def test_mask_is_scoped_to_the_actual_main_self_profile_entry(self):
        assignment = self.tabs.split("} else if (position == POSITION_PROFILE) {", 1)[1]
        entry = assignment.split("return new ProfileActivity(args);", 1)[0]
        self.assertIn('args.putBoolean("my_profile", true)', entry)
        self.assertIn('args.putBoolean("hasMainTabs", true)', entry)
        self.assertIn(
            "return hasMainTabs && myProfile && userId != 0 && userId == getUserConfig().getClientUserId();",
            self.profile,
        )
        self.assertIn("return isOwnMainProfile() && ModPrivacy.hideSensitivePhone();", self.profile)
        self.assertIn("return isOwnMainProfile() && ModPrivacy.hideSensitiveUsername();", self.profile)

    def test_row_binding_masks_before_raw_value_formatting(self):
        phone = self.profile.split(
            "else if ((position == phoneRow || position == numberRow) && hideOwnMainProfilePhone()) {", 1
        )[1].split("} else if (position == phoneRow)", 1)[0]
        self.assertIn("getString(R.string.AccountGalleryPhoneHidden)", phone)
        self.assertNotIn("user.phone", phone)
        self.assertNotIn("vcardPhone", phone)
        username = self.profile.split(
            "else if ((position == usernameRow || position == setUsernameRow) && hideOwnMainProfileUsername()) {", 1
        )[1].split("} else if (position == usernameRow)", 1)[0]
        self.assertIn("getString(R.string.Username)", username)
        self.assertNotIn("user.username", username)
        self.assertIn(
            "isOwnMainProfile() ? ModPrivacy.getAccountName(currentAccount, user)", self.profile
        )

    def test_number_change_intro_does_not_repeat_a_hidden_number(self):
        intro = (UI / "ActionIntroActivity.java").read_text()
        masked = intro.split("if (ModPrivacy.hideSensitivePhone()) {", 1)[1]
        masked = masked.split("} else if (user != null)", 1)[0]
        self.assertIn("LocaleController.getString(R.string.Cancel)", masked)
        self.assertNotIn("user.phone", masked)
        self.assertIn("R.string.PhoneNumberChange2", intro)

    def test_hidden_values_cannot_be_copied_but_explicit_editors_still_open(self):
        self.assertIn("if (isMaskedOwnMainProfileRow(position)) return editRow(view, position);", self.profile)
        self.assertIn("if (isMaskedOwnMainProfileRow(position)) return;", self.profile)
        self.assertIn("position == phoneRow && !hideOwnMainProfilePhone()", self.profile)
        self.assertIn("position == usernameRow && !hideOwnMainProfileUsername()", self.profile)
        self.assertIn("if (hideOwnMainProfileUsername()) return;", self.profile)
        self.assertIn("INFO_PHONE", self.editor)
        settings = (UI / "SettingsActivity.java").read_text()
        self.assertIn("presentSettingFragment(new UserInfoActivity());", settings)
        self.assertIn("ModPrivacy.getAccountPhone(user)", self.editor)
        self.assertIn(
            "presentFragment(new ActionIntroActivity(ActionIntroActivity.ACTION_TYPE_CHANGE_PHONE_NUMBER));",
            self.editor,
        )


if __name__ == "__main__":
    unittest.main()

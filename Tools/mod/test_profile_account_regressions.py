"""Static entry-point regressions for Android account screens (no session required)."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
MAIN = SRC / "main/java/org/telegram/ui"
MOD = SRC / "mod/java/org/telegram/ui"


class AccountRegressions(unittest.TestCase):
    def setUp(self):
        self.editor = (MAIN / "UserInfoActivity.java").read_text()
        self.picker = (MAIN / "ChooseChannelFragment.java").read_text()

    def test_account_save_only_mutates_cache_after_non_error_response(self):
        save = self.editor.split("private void processDone", 1)[1]
        submit, result = save.split("getConnectionsManager().sendRequest(req,", 1)
        self.assertNotIn("userFull.about =", submit)
        self.assertNotIn("userFull.birthday =", submit)
        self.assertNotIn("userFull.personal_channel_id =", submit)
        self.assertNotIn("user.first_name =", submit)
        self.assertNotIn("getMessagesStorage().updateUserInfo", submit)
        self.assertIn("if (!valueSet || user == null || userFull == null)", submit)
        self.assertLess(submit.index("if (!valueSet"), submit.index("doneButton.setLoading(true"))
        fail, success = result.split("wasSaved = true;", 1)
        self.assertIn("res == null || res instanceof TLRPC.TL_boolFalse", fail)
        self.assertNotIn("getMessagesStorage().updateUserInfo", fail)
        self.assertIn("userFull.flags2 & ~32 : userFull.flags2 | 32", success)
        self.assertIn("userFull.flags2 & ~64 : userFull.flags2 | 64", success)
        self.assertIn("if (++requestsReceived[0] == requests.size())", success)
        self.assertIn("if (!anyFailed[0]) finishFragment();", success)

    def test_account_privacy_refreshes_bio_birthday_and_switcher(self):
        self.assertIn("else if (currentType == PrivacyControlActivity.TYPE_NOBODY)", self.editor)
        privacy = self.editor.split("id == NotificationCenter.privacyRulesUpdated", 1)[1].split("updatedChatbot", 1)[0]
        self.assertIn("birthdayInfo = null;", privacy)
        self.assertIn("updateBioInfo()", privacy)
        switcher = self.editor.split("id == NotificationCenter.updateInterfaces", 1)[1].split("privacyRulesUpdated", 1)[0]
        self.assertIn("listView.adapter.update(false)", switcher)
        self.assertIn('formatPluralStringComma("AddAccountInfo2", UserConfig.MAX_ACCOUNT_COUNT)', self.editor)

    def test_picker_does_not_equate_network_failure_and_empty_success(self):
        self.assertIn("loaded = err == null && res instanceof TLRPC.messages_Chats;", self.editor)
        self.assertIn("failed = !loaded;", self.editor)
        self.assertIn("if (channels.failed)", self.picker)
        self.assertIn("else if (channels.loaded && TextUtils.isEmpty(query) && count == 0)", self.picker)
        self.assertIn("item.id == BUTTON_RETRY", self.picker)
        self.assertIn("channels.fetch();", self.picker)

    def test_gallery_up_swipe_not_dispatched_as_tap(self):
        gallery = (MOD / "AccountGalleryActivity.java").read_text()
        self.assertIn("} else if (y > downY) {\n                        dragMode = 2;\n                    } else {\n                        dragMode = 3;", gallery)
        self.assertIn("&& Math.abs(x - downX) <= touchSlop && Math.abs(y - downY) <= touchSlop)", gallery)
        self.assertIn("if (dragMode == 0) dragMode = 3;", gallery)

    def test_native_self_avatar_masks_photo_gallery_and_viewer(self):
        profile = (MAIN / "ProfileActivity.java").read_text()
        self.assertIn("return isOwnMainProfile() && ModPrivacy.hideSensitiveName();", profile)
        self.assertIn("if (hidePhoto) {\n                avatarImage.setImageDrawable(avatarDrawable);", profile)
        self.assertIn("if (hideOwnMainProfilePhoto() && (child == avatarsViewPager", profile)
        self.assertIn("avatarImage.setOnClickListener(v -> {\n            if (hideOwnMainProfilePhoto()) return;", profile)
        self.assertIn("!hideOwnMainProfilePhoto() && hasFallbackPhoto", profile)


if __name__ == "__main__":
    unittest.main()

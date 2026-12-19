package org.telegram.mod.profile;

import static org.telegram.messenger.LocaleController.getString;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

public final class ProfileId {
    public static final int MENU_ID = 10001;

    private ProfileId() {}

    public static void addToMenu(ActionBarMenuItem menu, long userId, long chatId, boolean isTopic) {
        if (!isTopic && (userId > 0 || chatId > 0)) {
            menu.addSubItem(MENU_ID, R.drawable.msg_copy, getString(R.string.ProfileCopyId));
        }
    }

    public static void copy(BaseFragment fragment, long userId, long chatId) {
        // The raw Telegram API ID, without the Bot API's channel prefix.
        long id = userId != 0 ? userId : chatId;
        if (id > 0 && AndroidUtilities.addToClipboard(Long.toString(id))) {
            BulletinFactory.of(fragment).createCopyBulletin(getString(R.string.ProfileIdCopied), fragment.getResourceProvider()).show();
        }
    }
}

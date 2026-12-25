package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.widget.FrameLayout;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CustomUiDrawHelper;
import java.util.List;

/** Only copies a date already present on a permitted, visible profile photo. */
final class LumaProfilePhotoActions {
    private LumaProfilePhotoActions() {}

    static int visibleDate(int account, long dialogId, boolean event, List<ImageLocation> photos, int index) {
        if (dialogId == 0 || event || photos == null || index < 0 || index >= photos.size()
                || MessagesController.getInstance(account).isPeerNoForwards(dialogId)) return 0;
        ImageLocation location = photos.get(index);
        return location != null && location.photo != null && location.photo.date > 0 ? location.photo.date : 0;
    }

    static void copyDate(FrameLayout container, Theme.ResourcesProvider resources, int date) {
        if (container == null || date <= 0) return;
        LocaleController locale = LocaleController.getInstance();
        long when = date * 1000L;
        String value = locale.getChatFullDate().format(when) + " · "
                + locale.getFormatterDayWithSeconds().format(when);
        if (AndroidUtilities.addToClipboard(value)) {
            CustomUiDrawHelper.performHaptic(container, false);
            if (AndroidUtilities.shouldShowClipboardToast()) {
                BulletinFactory.of(container, resources)
                        .createSimpleBulletin(R.raw.copy, getString(R.string.ModProfilePhotoDateCopied), value)
                        .show();
            }
        }
    }
}

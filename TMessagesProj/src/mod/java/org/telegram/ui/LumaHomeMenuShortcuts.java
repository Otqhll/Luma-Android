package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.os.Bundle;
import android.view.View;

import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.Components.ItemOptions;
import java.util.function.BooleanSupplier;

/** Luma entries use the upstream menus without retaining a global Activity or account. */
final class LumaHomeMenuShortcuts {
    private LumaHomeMenuShortcuts() {}

    static void addCompose(DialogsActivity host, ItemOptions menu, BooleanSupplier eligible, Runnable openCompose) {
        add(host, menu, eligible, PersonalOption.HIDE_HOME_COMPOSE, R.drawable.msg_edit, R.string.NewMessageTitle, openCompose);
    }

    static void addArchive(DialogsActivity host, ItemOptions menu, BooleanSupplier eligible) {
        add(host, menu, eligible, PersonalOption.HOME_ARCHIVE_SHORTCUT, R.drawable.msg_archive, R.string.ArchivedChats, () -> {
            Bundle args = new Bundle();
            args.putInt("folderId", 1);
            // Show Telegram’s own Archive UI without changing read state or archive membership.
            host.presentFragment(new DialogsActivity(args));
        });
    }

    private static void add(DialogsActivity host, ItemOptions menu, BooleanSupplier eligible, PersonalOption option,
                            int icon, int label, Runnable action) {
        if (!option.enabled() || !eligible.getAsBoolean()) return;
        final View view = host.getFragmentView();
        final int account = host.getCurrentAccount();
        final long owner = UserConfig.getInstance(account).getClientUserId();
        if (view == null || owner == 0) return;
        menu.add(icon, getString(label), () -> {
            if (view == host.getFragmentView() && account == host.getCurrentAccount()
                    && owner == UserConfig.getInstance(account).getClientUserId()
                    && option.enabled() && eligible.getAsBoolean()) action.run();
        });
    }
}

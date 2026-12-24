package org.telegram.messenger.forkgram;

import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Local display preferences. Never change the account or its server-side privacy settings. */
public final class ModPrivacy {
    private static final String ENABLED = "hideSensitiveData";
    private static final String ORDER = "fg_accountsOrder";
    private static final String HIDDEN_HASH = "fg_hiddenAccountHash_";
    private static final String HIDDEN_SALT = "fg_hiddenAccountSalt_";
    private static final String LOCK_HASH = "fg_forkSettingsLockHash";
    private static final String LOCK_SALT = "fg_forkSettingsLockSalt";

    public enum Field {
        NAME("hideSensitiveName"), PHONE("hideSensitivePhone"), USERNAME("hideSensitiveUsername");

        private final String key;

        Field(String key) {
            this.key = key;
        }

        public boolean selected() {
            return prefs().getBoolean(key, true);
        }
    }

    private ModPrivacy() {}

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }

    public static boolean affectsPrivacy(String key) {
        if (key == null || ENABLED.equals(key) || ORDER.equals(key) || LOCK_HASH.equals(key) || LOCK_SALT.equals(key)
                || key.startsWith(HIDDEN_HASH) || key.startsWith(HIDDEN_SALT)) return true;
        for (Field field : Field.values()) {
            if (field.key.equals(key)) return true;
        }
        return false;
    }

    // Do not let quick controls bypass a settings lock inherited from an earlier installation.
    public static boolean isLocked() {
        return prefs().contains(LOCK_HASH) || prefs().contains(LOCK_SALT);
    }

    public static boolean hasMaskingPreferences() {
        if (isLocked()) return false;
        SharedPreferences p = prefs();
        if (p.contains(ENABLED)) return true;
        for (Field field : Field.values()) {
            if (p.contains(field.key)) return true;
        }
        return false;
    }

    static void removeMaskingPreferences(SharedPreferences.Editor editor) {
        if (editor == null || isLocked()) return;
        editor.remove(ENABLED);
        for (Field field : Field.values()) editor.remove(field.key);
    }

    public static boolean hideSensitiveData() {
        return isLocked() || prefs().getBoolean(ENABLED, false);
    }

    public static boolean hideSensitiveName() {
        return hideSensitiveData() && Field.NAME.selected();
    }

    public static boolean hideSensitivePhone() {
        return hideSensitiveData() && Field.PHONE.selected();
    }

    public static boolean hideSensitiveUsername() {
        return hideSensitiveData() && Field.USERNAME.selected();
    }

    public static void setEnabled(boolean enabled) {
        if (isLocked()) return;
        SharedPreferences.Editor edit = prefs().edit().putBoolean(ENABLED, enabled);
        if (enabled && !Field.NAME.selected() && !Field.PHONE.selected() && !Field.USERNAME.selected()) {
            for (Field field : Field.values()) edit.putBoolean(field.key, true);
        }
        apply(edit);
    }

    public static void toggle(Field field) {
        if (field == null || isLocked() || !hideSensitiveData()) return;
        boolean next = !field.selected();
        boolean any = next;
        for (Field other : Field.values()) {
            if (other != field && other.selected()) any = true;
        }
        apply(prefs().edit().putBoolean(field.key, next).putBoolean(ENABLED, any));
    }

    private static void apply(SharedPreferences.Editor editor) {
        editor.apply();
        NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(
                NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME);
    }

    public static String getAccountPhone(TLRPC.User user) {
        if (user == null || TextUtils.isEmpty(user.phone)) return "";
        return hideSensitivePhone() ? LocaleController.getString(R.string.AccountGalleryPhoneHidden)
                : PhoneFormat.getInstance().format("+" + user.phone);
    }

    public static void bindAvatar(BackupImageView view, AvatarDrawable drawable, int account, TLRPC.User user) {
        if (view == null || drawable == null) return;
        bindAvatar(view.getImageReceiver(), drawable, account, user);
        view.onNewImageSet();
    }

    public static void bindAvatar(ImageReceiver receiver, AvatarDrawable drawable, int account, TLRPC.User user) {
        if (receiver == null || drawable == null) return;
        receiver.setCurrentAccount(account);
        if (hideSensitiveName()) {
            drawable.setInfo(account + 1L, Integer.toString(account + 1), null);
            receiver.setImageBitmap(drawable);
        } else {
            drawable.setInfo(account, user);
            receiver.setForUserOrChat(user, drawable);
        }
    }

    public static String getAccountName(int account, TLRPC.User user) {
        if (hideSensitiveName() || hideSensitivePhone()) return getProfileName(account, user);
        return UserObject.getUserName(user);
    }

    /** UserObject.getUserName can fall back to a phone number. Never do so in a preview or overview. */
    public static String getProfileName(int account, TLRPC.User user) {
        if (hideSensitiveName()) return LocaleController.formatString(R.string.ModPrivacyAccountNumber, account + 1);
        if (user == null || UserObject.isDeleted(user)) return LocaleController.getString(R.string.HiddenName);
        String name = ContactsController.formatName(user.first_name, user.last_name);
        return TextUtils.isEmpty(name) ? LocaleController.getString(R.string.ModPrivacyHiddenName) : name;
    }

    public static boolean isVisibleActivatedAccount(int account) {
        return UserConfig.isValidAccount(account)
                && !prefs().contains(HIDDEN_HASH + account) && !prefs().contains(HIDDEN_SALT + account);
    }

    public static void collectVisibleAccountNumbers(ArrayList<Integer> accounts) {
        collectVisibleAccountNumbers(accounts, -1);
    }

    public static void collectVisibleAccountNumbers(ArrayList<Integer> accounts, int exclude) {
        if (accounts == null) return;
        accounts.clear();
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (account != exclude && isVisibleActivatedAccount(account)) accounts.add(account);
        }
        String order = prefs().getString(ORDER, "");
        List<String> ids = TextUtils.isEmpty(order) ? Collections.emptyList() : Arrays.asList(order.split(","));
        Collections.sort(accounts, (a, b) -> {
            UserConfig left = UserConfig.getInstance(a), right = UserConfig.getInstance(b);
            int i = ids.indexOf(Long.toString(left.getClientUserId()));
            int j = ids.indexOf(Long.toString(right.getClientUserId()));
            if (i == j) return Integer.compare(left.loginTime, right.loginTime);
            return i < 0 ? 1 : j < 0 ? -1 : Integer.compare(i, j);
        });
    }
}

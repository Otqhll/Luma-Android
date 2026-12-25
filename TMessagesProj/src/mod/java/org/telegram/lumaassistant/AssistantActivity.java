package org.telegram.lumaassistant;

import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.core.graphics.ColorUtils;

import com.google.gson.JsonObject;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.lumamotion.MotionCurves;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.LumaScreenPalette;
import org.telegram.ui.LumaSettingsSurface;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Qwen conversations and a separate, explicitly selected settings controller. */
public final class AssistantActivity extends BaseFragment {
    private static final String CONSENT = "luma_qwen_consent_v1";
    private static final String SETTINGS_UNDO = "luma_qwen_settings_undo_v1";
    private static final int NEW = 1, CHATS = 2, CLEAR = 3, DELETE = 4, FORGET = 5, OWNER_ACCESS = 6;

    private static final long SUBTITLE_TRANSITION_MS = 220L;
    private static final float SUBTITLE_SWAP_POINT = 0.42f;
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    private final AssistantConversations chats = new AssistantConversations();
    private final AssistantConversations setup = new AssistantConversations();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AssistantChatView screen;
    private ActionBarMenuItem newChat, more;
    private ValueAnimator subtitleAnimator;
    private CharSequence lastSubtitle, pendingSubtitle;
    private boolean subtitleSwapped;
    private boolean ownerEnrollmentPending;
    private boolean settingsMode, destroyed, wallpaperVisible, actionBarStyled;
    private int lastBarBg, lastBarTitle, lastBarSub, lastBarRipple, pendingBarSub;
    private long userId = Long.MIN_VALUE, epoch;
    private WorkerAssistantClient.Call call;
    private Runnable timeout;
    private AssistantSettingsBridge.Receipt receipt;

    public AssistantActivity(int account) {
        setCurrentAccount(account);
    }

    @Override public View createView(Context context) {
        setHasOwnBackground(true);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.LumaCloudAssistantTitle));
        actionBar.setBackButtonDrawable(new BackDrawable(false));
        actionBar.setTitleActionRunnable(this::showChats);
        ActionBarMenu menu = actionBar.createMenu();
        newChat = menu.addItem(NEW, R.drawable.msg_add);
        newChat.setContentDescription(getString(R.string.LumaCloudAssistantNewChat));
        more = menu.addItem(0, R.drawable.ic_ab_other);
        more.setContentDescription(getString(R.string.AccDescrMoreOptions));
        more.addSubItem(CHATS, R.drawable.msg_list, getString(R.string.LumaCloudAssistantChatsTitle));
        more.addSubItem(CLEAR, R.drawable.msg_clear, getString(R.string.LumaCloudAssistantClear));
        more.addSubItem(DELETE, R.drawable.msg_delete, getString(R.string.LumaCloudAssistantDeleteChat));
        more.addSubItem(FORGET, R.drawable.msg_settings, getString(R.string.LumaCloudAssistantForget));
        more.addSubItem(OWNER_ACCESS, R.drawable.msg_settings, getString(R.string.LumaCloudAssistantOwnerAccess));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                    return;
                }
                if (!ready()) return;
                switch (id) {
                    case NEW -> {
                        if (settingsMode) return;
                        if (chats.create() == 0) screen.status(getString(R.string.LumaCloudAssistantTooManyChats));
                        else refresh();
                    }
                    case CHATS -> showChats();
                    case CLEAR -> confirmRemoval(false);
                    case DELETE -> confirmRemoval(true);
                    case OWNER_ACCESS -> confirmOwnerEnrollment();
                    case FORGET -> {
                        getUserConfig().getPreferences().edit().remove(CONSENT).apply();
                        clearSettingsUndo();
                        refresh();
                        screen.status(getString(R.string.LumaCloudAssistantForgot));
                    }
                }
            }
        });
        screen = new AssistantChatView(context, this);
        fragmentView = LumaSettingsSurface.wrap(this, screen, visible -> {
            wallpaperVisible = visible;
            screen.setWallpaperVisible(visible);
            styleActionBar(visible, false);
        });
        cancelSubtitleTransition(false);
        actionBarStyled = false;
        lastSubtitle = null;
        pendingSubtitle = null;
        styleActionBar(wallpaperVisible, false);
        if (synchronizeIdentity()) refresh();
        return fragmentView;
    }

    private int styleActionBar(boolean wallpaper, boolean deferSubtitleColor) {
        if (actionBar == null) return 0;
        LumaScreenPalette palette = LumaScreenPalette.from(getResourceProvider());
        boolean dark = ColorUtils.calculateLuminance(palette.page()) < 0.25;
        int bg = ColorUtils.blendARGB(palette.page(), palette.surface(),
                wallpaper ? (dark ? 0.86f : 0.94f) : (dark ? 0.68f : 0.88f));
        int titleInk = CustomUiDrawHelper.readableText(palette.text(), bg);
        int rawSub = settingsMode ? palette.rawAccent()
                : (call != null ? ColorUtils.blendARGB(palette.secondary(), palette.rawAccent(), dark ? 0.58f : 0.48f)
                : palette.secondary());
        int subInk = CustomUiDrawHelper.readableText(rawSub, bg);
        int ripple = ColorUtils.setAlphaComponent(palette.rawAccent(), dark ? 44 : 28);
        boolean fading = deferSubtitleColor
                || (subtitleAnimator != null && subtitleAnimator.isRunning() && !subtitleSwapped);
        if (fading) pendingBarSub = subInk;
        if (actionBarStyled && bg == lastBarBg && titleInk == lastBarTitle
                && subInk == lastBarSub && ripple == lastBarRipple) {
            return subInk;
        }
        actionBarStyled = true;
        lastBarBg = bg;
        lastBarTitle = titleInk;
        lastBarSub = subInk;
        lastBarRipple = ripple;
        actionBar.setCastShadows(false);
        actionBar.setBackgroundColor(bg);
        actionBar.setTitleColor(titleInk);
        if (!fading) actionBar.setSubtitleColor(subInk);
        actionBar.setItemsColor(titleInk, false);
        actionBar.setItemsBackgroundColor(ripple, false);
        return subInk;
    }

    private boolean canAnimateSubtitle(CharSequence next) {
        return lastSubtitle != null && !TextUtils.equals(lastSubtitle, next)
                && actionBar != null && actionBar.getSubtitleTextView() != null
                && !destroyed && !isPaused && !TextUtils.isEmpty(next)
                && LumaMotion.canAnimateInteraction();
    }

    private void applySubtitle(CharSequence next, int targetColor) {
        if (actionBar == null) return;
        if (TextUtils.equals(lastSubtitle, next)) {
            if (subtitleAnimator == null || !subtitleAnimator.isRunning()) {
                var tv = actionBar.getSubtitleTextView();
                if (tv == null || tv.getTextColor() != targetColor) actionBar.setSubtitleColor(targetColor);
            } else {
                pendingBarSub = targetColor;
            }
            return;
        }
        boolean animate = canAnimateSubtitle(next);
        lastSubtitle = next;
        View subView = actionBar.getSubtitleTextView();
        if (!animate) {
            cancelSubtitleTransition(false);
            actionBar.setSubtitle(next);
            actionBar.setSubtitleColor(targetColor);
            if (subView != null) {
                subView.setAlpha(1f);
                subView.setTranslationY(0f);
            }
            return;
        }
        if (subtitleAnimator != null && subtitleAnimator.isRunning()) {
            pendingSubtitle = next;
            pendingBarSub = targetColor;
            if (subtitleSwapped) {
                subtitleSwapped = false;
                float currentAlpha = subView != null ? subView.getAlpha() : 1f;
                float clampedAlpha = Math.max(0f, Math.min(1f, currentAlpha));
                subtitleAnimator.setCurrentFraction((1f - clampedAlpha) * SUBTITLE_SWAP_POINT);
            }
            return;
        }
        pendingSubtitle = next;
        pendingBarSub = targetColor;
        subtitleSwapped = false;
        if (subtitleAnimator == null) {
            subtitleAnimator = ValueAnimator.ofFloat(0f, 1f);
            subtitleAnimator.setDuration(SUBTITLE_TRANSITION_MS);
            subtitleAnimator.setInterpolator(LINEAR);
            subtitleAnimator.addUpdateListener(anim -> {
                if (destroyed || actionBar == null) return;
                View view = actionBar.getSubtitleTextView();
                if (view == null) return;
                float p = (float) anim.getAnimatedValue();
                if (p < SUBTITLE_SWAP_POINT) {
                    float out = MotionCurves.exit(p / SUBTITLE_SWAP_POINT);
                    view.setAlpha(1f - out);
                    view.setTranslationY(-AndroidUtilities.dpf2(2.5f) * out);
                } else {
                    if (!subtitleSwapped && pendingSubtitle != null) {
                        subtitleSwapped = true;
                        actionBar.setSubtitle(pendingSubtitle);
                        actionBar.setSubtitleColor(pendingBarSub);
                        view = actionBar.getSubtitleTextView();
                        if (view == null) return;
                    }
                    float in = MotionCurves.enter((p - SUBTITLE_SWAP_POINT) / (1f - SUBTITLE_SWAP_POINT));
                    view.setAlpha(in);
                    view.setTranslationY(AndroidUtilities.dpf2(3f) * (1f - in));
                }
            });
            subtitleAnimator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    finishSubtitleTransition();
                }

                @Override public void onAnimationCancel(Animator animation) {
                    finishSubtitleTransition();
                }
            });
        }
        subtitleAnimator.start();
    }

    private void finishSubtitleTransition() {
        CharSequence pending = pendingSubtitle;
        int targetColor = pendingBarSub;
        boolean needSwap = !subtitleSwapped && pending != null;
        pendingSubtitle = null;
        subtitleSwapped = false;
        if (destroyed || actionBar == null) return;
        if (needSwap) {
            actionBar.setSubtitle(pending);
            actionBar.setSubtitleColor(targetColor);
        } else if (actionBarStyled) {
            var tv = actionBar.getSubtitleTextView();
            if (tv == null || tv.getTextColor() != lastBarSub) actionBar.setSubtitleColor(lastBarSub);
        }
        View view = actionBar.getSubtitleTextView();
        if (view != null) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
        }
    }

    private void cancelSubtitleTransition(boolean commitPending) {
        if (subtitleAnimator != null && subtitleAnimator.isRunning()) {
            if (!commitPending) {
                pendingSubtitle = null;
                subtitleSwapped = true;
            }
            subtitleAnimator.cancel();
        } else if (commitPending) {
            finishSubtitleTransition();
        } else {
            pendingSubtitle = null;
            subtitleSwapped = false;
        }
    }

    private AssistantConversations active() {
        return settingsMode ? setup : chats;
    }

    private boolean canUseScreen() {
        return screen != null && !destroyed && !isPaused && getParentActivity() != null && isLastFragment()
                && !ApplicationLoader.mainInterfacePaused && !SharedConfig.appLocked
                && !SharedConfig.isWaitingForPasscodeEnter;
    }

    private boolean synchronizeIdentity() {
        long current = getUserConfig().getClientUserId();
        if (userId == current) return true;
        if (userId == Long.MIN_VALUE) {
            userId = current;
            restoreSettingsUndo();
            return true;
        }
        invalidateRequest();
        userId = current;
        chats.reset();
        setup.reset();
        settingsMode = false;
        restoreSettingsUndo();
        refresh();
        return false;
    }

    private boolean ready() {
        return canUseScreen() && synchronizeIdentity() && call == null;
    }

    private boolean consented() {
        return getUserConfig().getPreferences().getLong(CONSENT, Long.MIN_VALUE) == userId;
    }

    private void refresh() {
        if (screen == null) return;
        CharSequence nextSubtitle = settingsMode ? getString(R.string.LumaCloudAssistantSettingsMode) : title(null);
        int subInk = styleActionBar(wallpaperVisible, canAnimateSubtitle(nextSubtitle));
        applySubtitle(nextSubtitle, subInk);
        newChat.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
        boolean idle = call == null;
        float itemAlpha = idle ? 1f : 0.40f;
        newChat.setEnabled(idle);
        newChat.setAlpha(itemAlpha);
        more.setEnabled(idle);
        more.setAlpha(itemAlpha);
        more.setSubItemShown(CHATS, !settingsMode);
        more.setSubItemShown(DELETE, !settingsMode);
        more.setSubItemShown(FORGET, consented());
        more.setSubItemShown(OWNER_ACCESS, isSelectedIdentity(currentAccount, userId));
        screen.status(call == null ? null : getString(settingsMode
                ? R.string.LumaCloudAssistantWorkingSetup : R.string.LumaCloudAssistantWorking));
        screen.render(settingsMode, active().activeId(), userId, active().transcript(), active().draft(),
                call == null ? null : active().draft(), receipt != null);
        screen.showDiffSummary(settingsMode && receipt != null && call == null
                ? AssistantSettingsSummary.compactDiff(receipt) : null);
    }

    private String title(AssistantConversations.Summary selected) {
        if (selected == null) {
            for (AssistantConversations.Summary item : chats.summaries()) {
                if (item.id() == chats.activeId()) return title(item);
            }
            return getString(R.string.LumaCloudAssistantChatsTitle);
        }
        return selected.title().isEmpty()
                ? LocaleController.formatString(R.string.LumaCloudAssistantUntitledChat, Long.toString(selected.id()))
                : selected.title();
    }

    void selectMode(boolean setting) {
        if (!ready() || settingsMode == setting) return;
        epoch++;
        settingsMode = setting;
        refresh();
    }

    void draftChanged(String draft) {
        if (call == null) active().setDraft(draft);
    }

    private void showChats() {
        if (!ready() || settingsMode) return;
        List<AssistantConversations.Summary> options = chats.summaries();
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            AssistantConversations.Summary item = options.get(i);
            labels[i] = item.id() == chats.activeId()
                    ? LocaleController.formatString(R.string.LumaCloudAssistantCurrentChatOption, title(item))
                    : title(item);
        }
        long ticket = epoch;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantChatsTitle))
                .setItems(labels, (dialog, index) -> {
                    if (!ready() || ticket != epoch || settingsMode || index < 0 || index >= options.size()) return;
                    if (chats.select(options.get(index).id())) refresh();
                }).setNegativeButton(getString(R.string.Cancel), null).create());
    }

    private void confirmRemoval(boolean delete) {
        if (!ready() || delete && settingsMode) return;
        AssistantConversations target = active();
        long ticket = epoch, id = target.activeId();
        if (!delete && target.transcript().isEmpty()) {
            target.clearActive();
            refresh();
            return;
        }
        String action = getString(delete ? R.string.LumaCloudAssistantDeleteChat : R.string.LumaCloudAssistantClear);
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(action)
                .setMessage(delete ? LocaleController.formatString(R.string.LumaCloudAssistantDeleteChatConfirm, title(null))
                        : getString(R.string.LumaCloudAssistantClearConfirm))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(action, (dialog, which) -> {
                    if (!ready() || epoch != ticket || target != active() || id != target.activeId()) return;
                    if (delete) target.delete(id);
                    else target.clearActive();
                    if (settingsMode) clearSettingsUndo();
                    refresh();
                }).create());
    }

    void sendOrStop() {
        if (call != null) {
            invalidateRequest();
            refresh();
            return;
        }
        if (!ready()) return;
        String text = active().draft();
        if (!AssistantConversations.hasPromptContent(text)) return;
        long ticket = epoch, id = active().activeId();
        if (consented()) {
            send(text);
            return;
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantConfirmTitle))
                .setMessage(LocaleController.formatString(R.string.LumaCloudAssistantConsent, WorkerAssistantClient.ENDPOINT))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaCloudAssistantAccept), (dialog, which) -> {
                    if (!ready() || ticket != epoch || id != active().activeId() || !text.equals(active().draft())) return;
                    getUserConfig().getPreferences().edit().putLong(CONSENT, userId).apply();
                    send(text);
                }).create());
    }

    private static boolean isSelectedIdentity(int account, long id) {
        return id > 0 && account == UserConfig.selectedAccount
                && UserConfig.getInstance(account).getClientUserId() == id;
    }

    private void confirmOwnerEnrollment() {
        final int account = currentAccount;
        final long id = userId;
        if (!ready() || ownerEnrollmentPending || !isSelectedIdentity(account, id)) return;
        final Context app = getParentActivity().getApplicationContext();
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantOwnerAccess))
                .setMessage(getString(R.string.LumaCloudAssistantOwnerAccessAbout))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaCloudAssistantCopyFingerprint), (dialog, which) -> {
                    if (!ready() || ownerEnrollmentPending || worker.isShutdown()
                            || currentAccount != account || userId != id || !isSelectedIdentity(account, id)) return;
                    ownerEnrollmentPending = true;
                    worker.execute(() -> {
                        String fingerprint = isSelectedIdentity(account, id)
                                ? OwnerCredentialStore.createOrGetFingerprint(app, id) : null;
                        ui.post(() -> {
                            ownerEnrollmentPending = false;
                            if (!canUseScreen() || currentAccount != account || userId != id
                                    || !isSelectedIdentity(account, id)) return;
                            boolean copied = fingerprint != null && AndroidUtilities.addToClipboard(fingerprint);
                            screen.status(getString(copied ? R.string.LumaCloudAssistantFingerprintCopied
                                    : R.string.LumaCloudAssistantFingerprintFailed));
                        });
                    });
                }).create());
    }

    private void send(String text) {
        if (destroyed || worker.isShutdown() || getParentActivity() == null) return;
        final long ticket = ++epoch, id = active().activeId();
        final int account = currentAccount;
        final AssistantSettingsBridge.Snapshot before = settingsMode ? AssistantSettingsBridge.capture(account) : null;
        final long requestUserId = userId;
        final Context app = getParentActivity().getApplicationContext();
        final WorkerAssistantClient.Call request = WorkerAssistantClient.newCall(requestUserId,
                settingsMode ? WorkerAssistantClient.settingsRequest(text) : chats.request(text),
                () -> isSelectedIdentity(account, requestUserId)
                        ? OwnerCredentialStore.existingToken(app, requestUserId) : null);
        call = request;
        refresh();
        timeout = () -> {
            if (ticket != epoch || request != call) return;
            invalidateRequest();
            refresh();
            screen.status(getString(R.string.LumaCloudAssistantTimeout));
        };
        ui.postDelayed(timeout, WorkerAssistantClient.TIMEOUT_MILLIS);
        worker.execute(() -> {
            WorkerAssistantClient.Result response = request.execute();
            ui.post(() -> {
                if (ticket != epoch || request != call) return;
                ui.removeCallbacks(timeout);
                timeout = null;
                call = null;
                if (!canUseScreen() || !synchronizeIdentity() || account != currentAccount
                        || id != active().activeId() || settingsMode != (before != null)) {
                    active().clearDrafts();
                    refresh();
                    return;
                }
                if (response.status() != 200) {
                    refresh();
                    screen.status(getString(switch (response.status()) {
                        case 429 -> R.string.LumaCloudAssistantLimit;
                        case WorkerAssistantClient.TIMEOUT -> R.string.LumaCloudAssistantTimeout;
                        case WorkerAssistantClient.NETWORK_ERROR -> R.string.LumaCloudAssistantNetwork;
                        case WorkerAssistantClient.INVALID_RESPONSE -> R.string.LumaCloudAssistantEmpty;
                        default -> R.string.LumaCloudAssistantFailed;
                    }));
                    return;
                }
                String reply = before == null ? response.reply() : applySettings(before, response.reply());
                if (active().addTurn(id, text, reply)) active().setDraft("");
                refresh();
            });
        });
    }

    private String applySettings(AssistantSettingsBridge.Snapshot before, String reply) {
        JsonObject changes = AssistantSettingsProposal.parse(reply);
        if (changes == null) return getString(R.string.LumaCloudAssistantNoSetting);
        AssistantSettingsBridge.Receipt result = AssistantSettingsBridge.apply(before, changes);
        if (result == null) return getString(R.string.LumaCloudAssistantSettingStale);
        if (!result.changed()) return getString(R.string.LumaCloudAssistantSettingUnchanged);
        receipt = result;
        persistSettingsUndo(result);
        return AssistantSettingsSummary.describe(result);
    }

    void undo() {
        if (!ready() || !settingsMode || receipt == null) return;
        boolean restored = receipt.undo();
        clearSettingsUndo();
        refresh();
        screen.status(getString(restored ? R.string.LumaCloudAssistantSettingUndone : R.string.LumaCloudAssistantSettingStale));
    }

    private void persistSettingsUndo(AssistantSettingsBridge.Receipt applied) {
        var before = applied.before();
        var after = applied.after();
        String value = AssistantUndoJournal.encode(userId,
                new AssistantUndoJournal.State(before.profile(), before.local()),
                new AssistantUndoJournal.State(after.profile(), after.local()));
        var edit = getUserConfig().getPreferences().edit();
        if (value == null) edit.remove(SETTINGS_UNDO);
        else edit.putString(SETTINGS_UNDO, value);
        edit.apply();
    }

    private void restoreSettingsUndo() {
        receipt = null;
        if (userId <= 0) return;
        try {
            var prefs = getUserConfig().getPreferences();
            String saved = prefs.getString(SETTINGS_UNDO, null);
            if (saved == null) return;
            var after = AssistantSettingsBridge.capture(currentAccount);
            var entry = AssistantUndoJournal.restoreIfCurrent(userId, saved,
                    new AssistantUndoJournal.State(after.profile(), after.local()));
            if (entry != null) {
                var before = new AssistantSettingsBridge.Snapshot(currentAccount,
                        entry.before().profile(), entry.before().local());
                receipt = new AssistantSettingsBridge.Receipt(before, after, new JsonObject());
                return;
            }
            // Never rewind manual edits or restore a receipt left in an account slot by another identity.
            prefs.edit().remove(SETTINGS_UNDO).apply();
        } catch (ClassCastException ignored) {
            getUserConfig().getPreferences().edit().remove(SETTINGS_UNDO).apply();
        }
    }

    private void clearSettingsUndo() {
        receipt = null;
        getUserConfig().getPreferences().edit().remove(SETTINGS_UNDO).apply();
    }

    private void invalidateRequest() {
        epoch++;
        if (timeout != null) ui.removeCallbacks(timeout);
        timeout = null;
        if (call != null) call.cancel();
        call = null;
    }

    @Override public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        cancelSubtitleTransition(true);
        actionBarStyled = false;
        styleActionBar(wallpaperVisible, false);
        if (screen != null) screen.repaint();
    }

    @Override public void onResume() {
        super.onResume();
        AndroidUtilities.requestAdjustResize(getParentActivity(), classGuid);
        if (synchronizeIdentity()) refresh();
    }

    @Override public void onPause() {
        cancelSubtitleTransition(true);
        invalidateRequest();
        AndroidUtilities.removeAdjustResize(getParentActivity(), classGuid);
        chats.clearDrafts();
        setup.clearDrafts();
        refresh();
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        destroyed = true;
        cancelSubtitleTransition(false);
        invalidateRequest();
        ui.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        receipt = null;
        chats.reset();
        setup.reset();
        screen = null;
        super.onFragmentDestroy();
    }
}

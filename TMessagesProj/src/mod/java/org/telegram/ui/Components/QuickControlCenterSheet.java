package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.Components.CustomUiDrawHelper.contrastText;
import static org.telegram.ui.Components.CustomUiDrawHelper.readableText;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.TemporaryCache;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.CacheControlActivity;
import org.telegram.ui.CustomInterfaceStudioActivity;
import org.telegram.ui.MainScreenStyleActivity;
import org.telegram.ui.ProxyListActivity;

import java.util.ArrayList;
import java.util.EnumMap;

/**
 * Native Telegram Quick Control Center BottomSheet with theme-consistent toggles,
 * live main-screen transparency preview slider, and real async temporary cache cleanup.
 */
public class QuickControlCenterSheet extends BottomSheet {

    private final BaseFragment parentFragment;
    private final Switch proxySwitch;
    private final Switch privacySwitch;
    private final LinearLayout privacyFields;
    private final EnumMap<ModPrivacy.Field, Switch> privacyBindings = new EnumMap<>(ModPrivacy.Field.class);
    private final Switch nightSwitch;
    private final Switch soundSwitch;
    private final TextView clearCacheBtn;
    private final ArrayList<Utilities.Callback<Integer>> accentBindings = new ArrayList<>();
    private final int surface = ColorUtils.blendARGB(Theme.getColor(Theme.key_dialogBackground),
            Theme.getColor(Theme.key_windowBackgroundGray), 0.72f);
    private final int primary = Theme.getColor(Theme.key_dialogTextBlack);
    private final int secondary = readableText(Theme.getColor(Theme.key_dialogTextGray3), surface);
    private long cachedTempBytes;
    private boolean clearingCache;
    private AlertDialog cacheConfirmation;

    public QuickControlCenterSheet(BaseFragment fragment) {
        super(fragment.getParentActivity(), false);
        parentFragment = fragment;
        Context context = fragment.getParentActivity();
        fixNavigationBar();
        DialogCapturePolicy.inherit(this, context);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(16), dp(4), dp(16), dp(16));

        LinearLayout header = horizontal(context);
        TextView title = label(context, R.string.ControlCenterTitle, 20, primary);
        title.setTypeface(AndroidUtilities.bold());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        header.addView(title, weighted());
        ImageView close = new ImageView(context);
        close.setImageResource(R.drawable.ic_close_white);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setColorFilter(secondary, PorterDuff.Mode.SRC_IN);
        close.setContentDescription(LocaleController.getString(R.string.Close));
        close.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector)));
        close.setFocusable(true);
        close.setForeground(focusOutline(secondary));
        close.setOnClickListener(v -> dismiss());
        header.addView(close, LayoutHelper.createLinear(48, 48));
        root.addView(header, fullWidth(0, 8));

        LinearLayout switches = section(context);
        privacySwitch = new Switch(context);
        boolean locked = ModPrivacy.isLocked();
        View privacyRow = actionRow(context, R.drawable.msg_secret, R.string.ControlCenterStealth,
                locked ? R.string.ModPrivacyLocked : R.string.ModPrivacyHint, privacySwitch, () -> {
                    if (!canChangePrivacy()) return;
                    ModPrivacy.setEnabled(!privacySwitch.isChecked());
                    refreshPrivacy(true);
                });
        privacyRow.setEnabled(!locked);
        switches.addView(privacyRow, fullWidth(0, 0));
        privacyFields = new LinearLayout(context);
        privacyFields.setOrientation(LinearLayout.VERTICAL);
        privacyFields.setPaddingRelative(dp(14), 0, 0, 0);
        if (!locked) {
            addPrivacyField(ModPrivacy.Field.NAME, R.drawable.msg_contacts, R.string.ModPrivacyName);
            addPrivacyField(ModPrivacy.Field.PHONE, R.drawable.msg_calls, R.string.ModPrivacyPhone);
            addPrivacyField(ModPrivacy.Field.USERNAME, R.drawable.msg_mention, R.string.ModPrivacyUsername);
        }
        switches.addView(privacyFields, fullWidth(0, 0));
        addDivider(switches);

        proxySwitch = new Switch(context);
        View proxyRow = actionRow(context, R.drawable.wallet_globe, R.string.ControlCenterProxy,
                R.string.ControlCenterProxyHint, proxySwitch, this::toggleOrOpenProxy);
        proxyRow.setOnLongClickListener(v -> {
            if (!canUseControls()) return true;
            dismiss();
            parentFragment.presentFragment(new ProxyListActivity());
            return true;
        });
        switches.addView(proxyRow, fullWidth(0, 0));
        addDivider(switches);

        nightSwitch = new Switch(context);
        switches.addView(actionRow(context, R.drawable.menu_night_mode_24, R.string.ControlCenterNightTheme,
                0, nightSwitch, this::toggleDayNightTheme), fullWidth(0, 0));
        addDivider(switches);

        soundSwitch = new Switch(context);
        switches.addView(actionRow(context, R.drawable.msg_notifications, R.string.ControlCenterSound,
                0, soundSwitch, () -> {
                    SharedPreferences prefs = MessagesController.getGlobalNotificationsSettings();
                    prefs.edit().putBoolean("EnableInAppSounds", !prefs.getBoolean("EnableInAppSounds", true)).apply();
                    refreshStates(true);
                }), fullWidth(0, 0));
        root.addView(switches, fullWidth(0, 14));

        LinearLayout appearance = section(context);
        InterfaceModeSelector modes = new InterfaceModeSelector(context, mode -> {
            if (!canUseControls()) return;
            CustomUiConfig.setInterfaceMode(mode);
            updateAppearance();
        });
        accentBindings.add(accent -> modes.refresh(accent, surface));
        appearance.addView(modes, fullWidth(0, 0));
        addProfiles(appearance);
        appearance.addView(shortcut(context, R.drawable.msg_palette, R.string.CustomStudioTitle, 0, () ->
                parentFragment.presentFragment(new CustomInterfaceStudioActivity())), fullWidth(0, 0));
        addDivider(appearance);
        appearance.addView(shortcut(context, R.drawable.msg_background, R.string.ControlCenterMainStyle,
                MainScreenBackground.isActive() ? R.string.MainBgConfigured : R.string.MainBgDefault, () ->
                        parentFragment.presentFragment(new MainScreenStyleActivity())), fullWidth(0, 0));
        addDivider(appearance);
        addTransparencyControl(appearance);
        root.addView(appearance, fullWidth(0, 14));

        LinearLayout actions = horizontal(context, 8, 1.3f);
        clearCacheBtn = button(context, R.string.ControlCenterClearCache, 14);
        clearCacheBtn.setMinHeight(dp(54));
        clearCacheBtn.setOnClickListener(v -> confirmAndClearTempCache());
        actions.addView(clearCacheBtn, weighted());
        TextView storage = button(context, R.string.ControlCenterStorage, 14);
        storage.setMinHeight(dp(54));
        storage.setOnClickListener(v -> {
            if (!canUseControls()) return;
            dismiss();
            parentFragment.presentFragment(new CacheControlActivity());
        });
        actions.addView(storage, weighted());
        accentBindings.add(accent -> {
            styleButton(clearCacheBtn, surface, primary);
            int fill = CustomUiDrawHelper.actionColor(accent, surface);
            styleButton(storage, fill, contrastText(fill));
        });
        root.addView(actions, fullWidth(0, 0));

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        setCanDismissWithSwipe(false);
        setCustomView(scroll);
        updateAppearance();
        refreshStates(false);
        refreshTempCacheSizeAsync();
    }

    private static LinearLayout.LayoutParams fullWidth(int top, int bottom) {
        return LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, top, 0, bottom);
    }

    private static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
    }

    private static LinearLayout horizontal(Context context) {
        return horizontal(context, 0, 1f);
    }

    /** Headers stay horizontal. Groups of buttons stack if their labels would no longer fit. */
    private static LinearLayout horizontal(Context context, int gapDp, float firstWeight) {
        LinearLayout row = new LinearLayout(context) {
            private float unitWidth;

            @Override
            public void onViewAdded(View child) {
                super.onViewAdded(child);
                if (gapDp == 0 || !(child instanceof TextView text)) return;
                // Measure the stable label, not later cache sizes or temporary loading text.
                float width = Layout.getDesiredWidth(text.getText(), text.getPaint())
                        + text.getPaddingLeft() + text.getPaddingRight();
                int index = getChildCount() - 1;
                unitWidth = Math.max(unitWidth, Math.max(dp(48), width) / (index == 0 ? firstWeight : 1f));
                if (index > 0) {
                    View previous = getChildAt(index - 1);
                    previous.setNextFocusForwardId(child.getId());
                    child.setAccessibilityTraversalAfter(previous.getId());
                }
            }

            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                if (gapDp == 0 && getChildCount() == 2 && getChildAt(1) instanceof TextView value) {
                    // The percentage can move below its label. Reserve 100% to avoid jumps while dragging.
                    TextView title = (TextView) getChildAt(0);
                    int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                    boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                            && width < Math.ceil(Layout.getDesiredWidth(title.getText(), title.getPaint())) + value.getMinWidth();
                    setOrientation(stack ? VERTICAL : HORIZONTAL);
                    LayoutParams caption = (LayoutParams) title.getLayoutParams();
                    caption.width = stack ? LayoutHelper.MATCH_PARENT : 0;
                    caption.weight = stack ? 0f : 1f;
                    value.getLayoutParams().width = stack ? LayoutHelper.MATCH_PARENT : LayoutHelper.WRAP_CONTENT;
                    value.setGravity((stack ? LayoutHelper.getAbsoluteGravityStart() : LayoutHelper.getAbsoluteGravityEnd())
                            | Gravity.CENTER_VERTICAL);
                } else if (gapDp > 0 && getChildCount() > 1) {
                    int gap = dp(gapDp);
                    int others = getChildCount() - 1;
                    int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                    boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                            && width < Math.ceil(unitWidth * (firstWeight + others)) + gap * others;
                    setOrientation(stack ? VERTICAL : HORIZONTAL);
                    boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                    for (int i = 0; i < getChildCount(); i++) {
                        LayoutParams params = (LayoutParams) getChildAt(i).getLayoutParams();
                        params.width = stack ? LayoutHelper.MATCH_PARENT : 0;
                        params.weight = stack ? 0 : i == 0 ? firstWeight : 1f;
                        int inset = i == 0 ? 0 : gap;
                        params.setMargins(!stack && !rtl ? inset : 0, stack ? inset : 0, !stack && rtl ? inset : 0, 0);
                    }
                }
                super.onMeasure(widthSpec, heightSpec);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (getOrientation() == HORIZONTAL && LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                    for (int i = 0; i < getChildCount(); i++) {
                        View child = getChildAt(i);
                        child.offsetLeftAndRight(getWidth() - child.getLeft() - child.getRight());
                    }
                }
            }
        };
        row.setBaselineAligned(false);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout section(Context context) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(Theme.createRoundRectDrawable(dp(18), surface));
        group.setClipToOutline(true);
        return group;
    }

    private static TextView label(Context context, int textId, float size, int color) {
        TextView text = new TextView(context);
        text.setText(LocaleController.getString(textId));
        text.setTextColor(color);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        text.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        return text;
    }

    private TextView button(Context context, int textId, float size) {
        TextView text = new TextView(context) {
            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        text.setId(View.generateViewId());
        text.setFocusable(true);
        text.setText(LocaleController.getString(textId));
        text.setTextColor(primary);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        text.setTypeface(AndroidUtilities.bold());
        text.setGravity(Gravity.CENTER);
        text.setMinHeight(dp(48));
        text.setPadding(dp(6), dp(6), dp(6), dp(6));
        return text;
    }

    private static StateListDrawable focusOutline(int color) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(10));
        ring.setStroke(dp(2), color);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                new InsetDrawable(ring, dp(2)));
        return states;
    }

    private static void styleButton(TextView button, int fill, int text) {
        button.setTextColor(text);
        button.setForeground(focusOutline(text));
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), fill,
                ColorUtils.setAlphaComponent(text, 32), Color.WHITE));
    }

    private static void addDivider(LinearLayout parent) {
        View divider = new View(parent.getContext());
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1);
        params.setMarginStart(dp(54));
        parent.addView(divider, params);
    }

    private View actionRow(Context context, int iconRes, int title, int hint, Switch toggle, Runnable action) {
        AppearanceRow row = new AppearanceRow(context, iconRes, title, toggle, () -> {
            if (canUseControls()) action.run();
        });
        if (hint != 0) row.setDetail(LocaleController.getString(hint));
        accentBindings.add(accent -> row.refresh(accent, surface, primary, secondary));
        return row;
    }

    private View shortcut(Context context, int iconRes, int title, int hint, Runnable open) {
        return actionRow(context, iconRes, title, hint, null, () -> {
            dismiss();
            open.run();
        });
    }

    private void updateAppearance() {
        int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
        for (Utilities.Callback<Integer> binding : accentBindings) binding.run(accent);
    }

    private void addProfiles(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout slots = horizontal(context, 6, 1f);
        slots.setPadding(dp(5), 0, dp(5), 0);
        for (int i = 0; i < CustomUiConfig.USER_SLOT_COUNT; i++) {
            CustomUiConfig.SavedStyle saved = CustomUiConfig.getSavedStyle(i);
            if (saved == null) continue;
            final int slot = i;
            TextView choice = button(context, R.string.CustomStudioSlotLabel, 13);
            choice.setText(saved.name.isEmpty() ? LocaleController.formatString(R.string.CustomStudioSlotLabel, slot + 1) : saved.name);
            choice.setMaxLines(2);
            choice.setEllipsize(TextUtils.TruncateAt.END);
            accentBindings.add(accent -> {
                int tint = saved.accent == 0 ? Theme.getColor(Theme.key_featuredStickers_addButton) : saved.accent;
                int fill = ColorUtils.blendARGB(surface, tint, 0.12f);
                styleButton(choice, fill, readableText(tint, fill));
            });
            choice.setOnClickListener(v -> {
                if (!canUseControls()) return;
                if (!CustomUiConfig.isCurrentSavedStyle(slot, saved)) {
                    dismiss();
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotChanged), Toast.LENGTH_SHORT).show();
                    return;
                }
                CustomUiDrawHelper.performHaptic(v, false);
                if (CustomUiConfig.loadUserSlot(slot)) {
                    updateAppearance();
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotLoadedToast), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotError), Toast.LENGTH_SHORT).show();
                }
            });
            slots.addView(choice, weighted());
        }
        if (slots.getChildCount() > 0) parent.addView(slots, fullWidth(0, 4));
    }

    private static String percent(int step) {
        return Math.round(100f * step / MainScreenBackground.MAX_STEP) + "%";
    }

    private void addTransparencyControl(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout header = horizontal(context);
        header.setPadding(dp(14), dp(12), dp(14), dp(6));
        TextView title = label(context, R.string.ControlCenterGlassLevel, 14, primary);
        header.addView(title, weighted());
        int step = MainScreenBackground.getTransparencyStep();
        TextView value = new TextView(context);
        value.setText(percent(step));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTypeface(AndroidUtilities.bold());
        value.setMinWidth((int) Math.ceil(Layout.getDesiredWidth(percent(MainScreenBackground.MAX_STEP), value.getPaint())) + dp(8));
        header.addView(value, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        parent.addView(header, fullWidth(0, 0));

        GlassBlurHelper.GlassSteppedSlider slider = new GlassBlurHelper.GlassSteppedSlider(
                context, MainScreenBackground.MAX_STEP, step, next -> {
                    if (!canUseControls()) return;
                    value.setText(percent(next));
                    MainScreenBackground.setTransparencyStep(next);
                });
        slider.setContentDescription(title.getText());
        slider.setLightMode(!Theme.isCurrentThemeDark());
        accentBindings.add(accent -> {
            value.setTextColor(readableText(accent, surface));
            slider.setAccentColor(accent);
        });
        slider.setOnTouchStateListener(dragging -> {
            if (getWindow() != null) {
                getWindow().setDimAmount(dragging ? 0.05f : 0.45f);
            }
            if (containerView != null) {
                containerView.animate().alpha(dragging ? 0.82f : 1f).setDuration(120).start();
            }
        });
        parent.addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 12, 0, 12, 8));
    }

    private static TemporaryCache temporaryCache() {
        Context context = ApplicationLoader.applicationContext;
        return new TemporaryCache(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE),
                context.getCacheDir(), context.getExternalCacheDir());
    }

    private void showCacheSize(long bytes) {
        cachedTempBytes = bytes;
        clearCacheBtn.setEnabled(bytes > 0);
        clearCacheBtn.setAlpha(bytes > 0 ? 1f : 0.6f);
        String title = LocaleController.getString(R.string.ControlCenterClearCache);
        SpannableString label = new SpannableString(title + "\n" + AndroidUtilities.formatFileSize(bytes));
        label.setSpan(new RelativeSizeSpan(0.86f), title.length() + 1, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        clearCacheBtn.setText(label);
    }

    private void refreshTempCacheSizeAsync() {
        clearCacheBtn.setEnabled(false);
        Utilities.cacheClearQueue.postRunnable(() -> {
            long bytes = temporaryCache().size();
            AndroidUtilities.runOnUIThread(() -> showCacheSize(bytes));
        });
    }

    @Override
    public void onDismissAnimationStart() {
        super.onDismissAnimationStart();
        if (cacheConfirmation != null) cacheConfirmation.dismiss();
    }

    private boolean isControlCenterActive(Activity owner) {
        return !isDismissed() && isShowing() && !parentFragment.isFinished && !parentFragment.isPaused()
                && owner != null && owner == parentFragment.getParentActivity() && owner == AndroidUtilities.findActivity(getContext())
                && !owner.isFinishing() && !owner.isDestroyed();
    }

    private boolean canUseControls() {
        return isControlCenterActive(parentFragment.getParentActivity())
                && (cacheConfirmation == null || !cacheConfirmation.isShowing());
    }

    private boolean isCachePromptActive(Activity owner) {
        return !clearingCache && cachedTempBytes > 0 && isControlCenterActive(owner);
    }

    private void confirmAndClearTempCache() {
        Activity act = parentFragment.getParentActivity();
        if (!isCachePromptActive(act) || (cacheConfirmation != null && cacheConfirmation.isShowing())) return;
        AlertDialog.Builder b = new AlertDialog.Builder(act);
        b.setTitle(LocaleController.getString(R.string.ControlCenterClearCache));
        String sizeStr = AndroidUtilities.formatFileSize(Math.max(0L, cachedTempBytes));
        b.setMessage(LocaleController.formatString(R.string.ControlCenterClearCacheConfirm, sizeStr));
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.ClearButton), (dialog, which) -> {
            if (dialog == cacheConfirmation && !dialog.isDismissed() && dialog.isShowing() && isCachePromptActive(act)) {
                performClearTempCache();
            }
        });
        b.setOnPreDismissListener(dialog -> {
            if (dialog == cacheConfirmation) cacheConfirmation = null;
        });
        cacheConfirmation = b.create();
        DialogCapturePolicy.inherit(cacheConfirmation, act, DialogCapturePolicy.protectedSource(clearCacheBtn));
        cacheConfirmation.show();
    }

    private void performClearTempCache() {
        if (clearingCache) return;
        clearingCache = true;
        clearCacheBtn.setText(LocaleController.getString(R.string.Loading));
        clearCacheBtn.setEnabled(false);
        Utilities.cacheClearQueue.postRunnable(() -> {
            TemporaryCache cache = temporaryCache();
            long freed = cache.clear();
            long after = cache.size();
            AndroidUtilities.runOnUIThread(() -> {
                ImageLoader.getInstance().clearMemory();
                clearingCache = false;
                showCacheSize(after);
                if (parentFragment.getParentActivity() != null) {
                    Toast.makeText(parentFragment.getParentActivity(),
                            LocaleController.formatString(R.string.ControlCenterCacheClearedToast, AndroidUtilities.formatFileSize(freed)),
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void addPrivacyField(ModPrivacy.Field field, int icon, int title) {
        Context context = privacyFields.getContext();
        Switch toggle = new Switch(context);
        View row = actionRow(context, icon, title, 0, toggle, () -> {
            if (!canChangePrivacy()) return;
            ModPrivacy.toggle(field);
            refreshPrivacy(true);
        });
        privacyFields.addView(row, fullWidth(0, 0));
        privacyBindings.put(field, toggle);
    }

    private boolean canChangePrivacy() {
        boolean enabled = ModPrivacy.hideSensitiveData();
        boolean current = !ModPrivacy.isLocked() && privacySwitch.isChecked() == enabled;
        if (current && enabled) {
            // Clearing the last masked field also clears the master switch.
            for (ModPrivacy.Field field : privacyBindings.keySet()) {
                if (privacyBindings.get(field).isChecked() != field.selected()) {
                    current = false;
                    break;
                }
            }
        }
        if (!current) {
            // Refresh after already queued taps, not between two stale clicks.
            privacySwitch.post(() -> {
                if (canUseControls()) refreshPrivacy(false);
            });
        }
        return current;
    }

    private void refreshPrivacy(boolean animated) {
        boolean enabled = ModPrivacy.hideSensitiveData();
        privacySwitch.setChecked(enabled, animated);
        privacyFields.setVisibility(enabled && !ModPrivacy.isLocked() ? View.VISIBLE : View.GONE);
        for (ModPrivacy.Field field : privacyBindings.keySet()) {
            privacyBindings.get(field).setChecked(field.selected(), animated);
        }
    }

    private boolean isProxyActive() {
        SharedConfig.loadProxyList();
        return MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false)
                && SharedConfig.currentProxy != null;
    }

    private void toggleOrOpenProxy() {
        SharedConfig.loadProxyList();
        if (SharedConfig.currentProxy == null && SharedConfig.proxyList.isEmpty()) {
            dismiss();
            parentFragment.presentFragment(new ProxyListActivity());
            return;
        }
        SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        boolean currentlyEnabled = prefs.getBoolean("proxy_enabled", false);
        boolean next = !currentlyEnabled;
        SharedPreferences.Editor editor = prefs.edit();
        if (SharedConfig.currentProxy == null && !SharedConfig.proxyList.isEmpty()) {
            SharedConfig.currentProxy = SharedConfig.proxyList.get(0);
            SharedConfig.currentProxy.settings.toSharedPreferences(editor);
        }
        editor.putBoolean("proxy_enabled", next);
        editor.commit();
        if (SharedConfig.currentProxy != null) {
            ConnectionsManager.setProxySettings(next, SharedConfig.currentProxy.settings);
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        refreshStates(true);
    }

    private void toggleDayNightTheme() {
        boolean isDark = Theme.isCurrentThemeDark();
        Theme.ThemeInfo targetTheme;
        if (isDark) {
            targetTheme = Theme.getTheme(MessagesController.getGlobalMainSettings().getString("dayTheme", "Blue"));
            if (targetTheme == null) {
                targetTheme = Theme.getTheme("Blue");
            }
        } else {
            targetTheme = Theme.getTheme(MessagesController.getGlobalMainSettings().getString("nightTheme", "Dark Blue"));
            if (targetTheme == null) {
                targetTheme = Theme.getTheme("Dark Blue");
            }
        }
        if (targetTheme != null) {
            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
            Theme.saveAutoNightThemeConfig();
            Theme.applyTheme(targetTheme, !isDark);
            dismiss();
        }
    }

    private void refreshStates(boolean animated) {
        boolean proxyOn = isProxyActive();
        proxySwitch.setChecked(proxyOn, animated);
        refreshPrivacy(animated);
        nightSwitch.setChecked(Theme.isCurrentThemeDark(), animated);
        soundSwitch.setChecked(MessagesController.getGlobalNotificationsSettings().getBoolean("EnableInAppSounds", true), animated);
    }
}

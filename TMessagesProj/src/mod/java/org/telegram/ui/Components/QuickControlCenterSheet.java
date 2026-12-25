package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.Components.CustomUiDrawHelper.contrastText;
import static org.telegram.ui.Components.CustomUiDrawHelper.readableText;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.text.TextUtils;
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
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.LumaQuickMode;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.CacheControlActivity;
import org.telegram.ui.CustomInterfaceStudioActivity;
import org.telegram.ui.LumaCacheAnalyzerActivity;
import org.telegram.ui.MainScreenStyleActivity;
import org.telegram.ui.ProxyListActivity;

import java.util.ArrayList;
import java.util.EnumMap;

/**
 * Native Telegram Quick Control Center BottomSheet with theme-consistent toggles,
 * live main-screen transparency preview slider, and a shortcut to Telegram storage management.
 */
public class QuickControlCenterSheet extends BottomSheet {

    private final BaseFragment parentFragment;
    private final Switch proxySwitch;
    private final Switch privacySwitch;
    private final LinearLayout privacyFields;
    private final EnumMap<ModPrivacy.Field, Switch> privacyBindings = new EnumMap<>(ModPrivacy.Field.class);
    private final Switch nightSwitch;
    private final Switch soundSwitch;
    private final int ownerAccount;
    private final ArrayList<Utilities.Callback<Integer>> accentBindings = new ArrayList<>();
    private final boolean darkTheme = Theme.isCurrentThemeDark();
    private final int dialogBg = Theme.getColor(Theme.key_dialogBackground);
    private final int surface = darkTheme
            ? ColorUtils.blendARGB(dialogBg, Color.WHITE, 0.048f)
            : ColorUtils.blendARGB(dialogBg, Theme.getColor(Theme.key_windowBackgroundGray), 0.68f);
    private final int primary = Theme.getColor(Theme.key_dialogTextBlack);
    private final int secondary = readableText(Theme.getColor(Theme.key_dialogTextGray3), surface);
    private final View grabber;
    private final LinearLayout root;

    public QuickControlCenterSheet(BaseFragment fragment) {
        super(fragment.getParentActivity(), false);
        parentFragment = fragment;
        ownerAccount = fragment.getCurrentAccount();
        Context context = fragment.getParentActivity();
        fixNavigationBar();
        DialogCapturePolicy.inherit(this, context);

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(16), dp(2), dp(16), dp(18));

        grabber = createGrabber(context, darkTheme);
        LinearLayout.LayoutParams grabberLp = LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 6);
        root.addView(grabber, grabberLp);

        LinearLayout header = horizontal(context);
        TextView title = label(context, R.string.ControlCenterTitle, 20, primary);
        title.setTypeface(AndroidUtilities.bold());
        ModSheetAccessibility.bindTitle(title, this);
        header.addView(title, weighted());
        ImageView close = new ImageView(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                CustomUiDrawHelper.applyPressBounce(this, pressed);
            }
        };
        close.setImageResource(R.drawable.ic_close_white);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setColorFilter(secondary, PorterDuff.Mode.SRC_IN);
        close.setContentDescription(LocaleController.getString(R.string.Close));
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 20 : 12));
        closeBg.setStroke(Math.max(1, dp(0.6f)),
                ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 28 : 16));
        LayerDrawable closeLayered = new LayerDrawable(new Drawable[]{
                new InsetDrawable(closeBg, dp(7)),
                new InsetDrawable(Theme.getRoundRectSelectorDrawable(dp(18),
                        ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, 44)), dp(7))
        });
        close.setBackground(closeLayered);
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
                    SharedPreferences prefs = MessagesController.getNotificationsSettings(ownerAccount);
                    prefs.edit().putBoolean("EnableInAppSounds", !prefs.getBoolean("EnableInAppSounds", true)).apply();
                    refreshStates(true);
                }), fullWidth(0, 0));
        root.addView(switches, fullWidth(0, 14));

        LinearLayout appearance = section(context);
        addQuickModes(appearance);
        addDivider(appearance, true);
        InterfaceModeSelector modes = new InterfaceModeSelector(context, mode -> {
            if (!canUseControls()) return;
            CustomUiConfig.setInterfaceMode(mode);
            updateAppearance();
        });
        accentBindings.add(accent -> modes.refresh(accent, surface));
        appearance.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 10, 12, 10));
        addProfiles(appearance);
        addDivider(appearance, true);
        appearance.addView(shortcut(context, R.drawable.msg_palette, R.string.CustomStudioTitle, 0, () ->
                parentFragment.presentFragment(new CustomInterfaceStudioActivity())), fullWidth(0, 0));
        addDivider(appearance, false);
        appearance.addView(shortcut(context, R.drawable.msg_background, R.string.ControlCenterMainStyle,
                MainScreenBackground.isActive() ? R.string.MainBgConfigured : R.string.MainBgDefault, () ->
                        parentFragment.presentFragment(new MainScreenStyleActivity())), fullWidth(0, 0));
        addDivider(appearance, true);
        addTransparencyControl(appearance);
        root.addView(appearance, fullWidth(0, 14));

        LinearLayout actions = horizontal(context, 8, 1.3f);
        TextView storage = button(context, R.string.ControlCenterStorage, 14);
        storage.setMinHeight(dp(52));
        storage.setOnClickListener(v -> {
            if (!canUseControls()) return;
            dismiss();
            parentFragment.presentFragment(new CacheControlActivity());
        });
        actions.addView(storage, weighted());
        TextView analyzer = button(context, R.string.LumaCacheAnalyzerTitle, 14);
        analyzer.setMinHeight(dp(52));
        analyzer.setOnClickListener(v -> {
            if (!canUseControls()) return;
            dismiss();
            parentFragment.presentFragment(new LumaCacheAnalyzerActivity());
        });
        actions.addView(analyzer, weighted());
        accentBindings.add(accent -> {
            int fill = CustomUiDrawHelper.actionColor(accent, surface);
            int primaryRim = ColorUtils.setAlphaComponent(Color.WHITE, darkTheme ? 64 : 78);
            styleButton(storage, fill, contrastText(fill), primaryRim);
            int subtleFill = ColorUtils.blendARGB(surface, accent, darkTheme ? 0.16f : 0.12f);
            int subtleRim = ColorUtils.setAlphaComponent(accent, darkTheme ? 68 : 48);
            styleButton(analyzer, subtleFill, readableText(accent, subtleFill), subtleRim);
        });
        root.addView(actions, fullWidth(0, 0));

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        setCanDismissWithSwipe(false);
        setCustomView(scroll);
        updateAppearance();
        refreshStates(false);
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

    private static View createGrabber(Context context, boolean dark) {
        View bar = new View(context);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(2));
        pill.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 72 : 42));
        bar.setBackground(pill);
        return bar;
    }

    private void updateGrabber() {
        boolean sheetDrawsHandle = CustomUiConfig.isCustomMode() && CustomUiConfig.isSheetDragHandle();
        grabber.setVisibility(sheetDrawsHandle ? View.GONE : View.VISIBLE);
        root.setPadding(dp(16), dp(sheetDrawsHandle ? 6 : 2), dp(16), dp(18));
    }

    private LinearLayout section(Context context) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(20));
        bg.setColor(surface);
        bg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 34 : 20));
        group.setBackground(bg);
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
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                if (isEnabled()) CustomUiDrawHelper.applyPressBounce(this, pressed);
            }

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
        text.setPadding(dp(8), dp(6), dp(8), dp(6));
        return text;
    }

    private static StateListDrawable focusOutline(int color) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(11));
        ring.setStroke(dp(2), color);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                new InsetDrawable(ring, dp(2)));
        return states;
    }

    private static void styleButton(TextView button, int fill, int text, int borderColor) {
        button.setTextColor(text);
        button.setForeground(focusOutline(text));
        int radius = dp(14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(fill);
        bg.setStroke(Math.max(1, dp(0.75f)), borderColor);
        Drawable ripple = Theme.getRoundRectSelectorDrawable(radius, ColorUtils.setAlphaComponent(text, 44));
        button.setBackground(new LayerDrawable(new Drawable[]{bg, ripple}));
    }

    private void addDivider(LinearLayout parent) {
        addDivider(parent, false);
    }

    private void addDivider(LinearLayout parent, boolean sectionInset) {
        View divider = new View(parent.getContext());
        divider.setBackgroundColor(ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 20 : 16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1);
        params.setMarginStart(dp(sectionInset ? 14 : 54));
        params.setMarginEnd(dp(14));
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
        updateGrabber();
        int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
        for (Utilities.Callback<Integer> binding : accentBindings) binding.run(accent);
    }

    private void addQuickModes(LinearLayout parent) {
        Context context = parent.getContext();
        TextView caption = label(context, R.string.LumaQuickModeHint, 12.5f, secondary);
        caption.setPadding(dp(14), dp(12), dp(14), dp(6));
        parent.addView(caption, fullWidth(0, 0));

        LinearLayout row = horizontal(context, 6, 1f);
        row.setPadding(dp(12), dp(2), dp(12), dp(12));
        LumaQuickMode.Mode[] options = {
                LumaQuickMode.Mode.WORK,
                LumaQuickMode.Mode.NIGHT,
                LumaQuickMode.Mode.RECORDING
        };
        int[] labels = {
                R.string.LumaQuickModeWork,
                R.string.LumaQuickModeNight,
                R.string.LumaQuickModeRecording
        };
        TextView[] pills = new TextView[options.length];
        Runnable paint = () -> {
            int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                    Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
            LumaQuickMode.Mode active = QuickModeController.activeMode();
            int idleBorder = ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 30 : 22);
            int activeBorder = ColorUtils.setAlphaComponent(Color.WHITE, darkTheme ? 64 : 78);
            for (int i = 0; i < options.length; i++) {
                boolean selected = options[i] == active;
                int fill = selected ? CustomUiDrawHelper.actionColor(accent, surface)
                        : ColorUtils.blendARGB(surface, darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 0.065f : 0.045f);
                styleButton(pills[i], fill, selected ? contrastText(fill) : primary, selected ? activeBorder : idleBorder);
            }
        };
        for (int i = 0; i < options.length; i++) {
            final LumaQuickMode.Mode mode = options[i];
            final int labelRes = labels[i];
            TextView pill = button(context, labelRes, 13);
            pill.setMaxLines(1);
            pill.setEllipsize(TextUtils.TruncateAt.END);
            pill.setOnClickListener(v -> {
                if (!canUseControls()) return;
                CustomUiDrawHelper.performHaptic(v, false);
                LumaQuickMode.Mode next = QuickModeController.toggle(mode);
                paint.run();
                updateAppearance();
                refreshStates(true);
                String msg = next == LumaQuickMode.Mode.NONE
                        ? LocaleController.getString(R.string.LumaQuickModeOff)
                        : LocaleController.formatString(R.string.LumaQuickModeOn, LocaleController.getString(labelRes));
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
            });
            pills[i] = pill;
            row.addView(pill, weighted());
        }
        accentBindings.add(accent -> paint.run());
        parent.addView(row, fullWidth(0, 0));
    }

    private void addProfiles(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout slots = horizontal(context, 6, 1f);
        slots.setPadding(dp(12), 0, dp(12), 0);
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
                int fill = ColorUtils.blendARGB(surface, tint, darkTheme ? 0.16f : 0.12f);
                int border = ColorUtils.setAlphaComponent(tint, darkTheme ? 68 : 48);
                styleButton(choice, fill, readableText(tint, fill), border);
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
        if (slots.getChildCount() > 0) parent.addView(slots, fullWidth(0, 10));
    }

    private static String percent(int step) {
        return Math.round(100f * step / MainScreenBackground.MAX_STEP) + "%";
    }

    private void addTransparencyControl(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout header = horizontal(context);
        header.setPadding(dp(14), dp(12), dp(14), dp(4));
        TextView title = label(context, R.string.ControlCenterGlassLevel, 14, primary);
        header.addView(title, weighted());
        int step = MainScreenBackground.getTransparencyStep();
        TextView value = new TextView(context);
        value.setText(percent(step));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        value.setTypeface(AndroidUtilities.bold());
        value.setGravity(Gravity.CENTER);
        value.setPadding(dp(8), dp(2), dp(8), dp(2));
        value.setMinWidth((int) Math.ceil(Layout.getDesiredWidth(percent(MainScreenBackground.MAX_STEP), value.getPaint())) + dp(18));
        GradientDrawable valueBg = new GradientDrawable();
        valueBg.setCornerRadius(dp(8));
        value.setBackground(valueBg);
        header.addView(value, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        parent.addView(header, fullWidth(0, 0));

        GlassBlurHelper.GlassSteppedSlider slider = new GlassBlurHelper.GlassSteppedSlider(
                context, MainScreenBackground.MAX_STEP, step, next -> {
                    if (!canUseControls()) return;
                    value.setText(percent(next));
                    MainScreenBackground.setTransparencyStep(next);
                });
        slider.setContentDescription(title.getText());
        accentBindings.add(accent -> {
            int badgeFill = ColorUtils.blendARGB(surface, accent, darkTheme ? 0.16f : 0.11f);
            valueBg.setColor(badgeFill);
            valueBg.setStroke(Math.max(1, dp(0.6f)), ColorUtils.setAlphaComponent(accent, darkTheme ? 60 : 40));
            value.setTextColor(readableText(accent, badgeFill));
            slider.setSurfaceColors(accent, surface, secondary, !darkTheme);
        });
        slider.setOnTouchStateListener(dragging -> {
            if (isDismissed()) return;
            if (getWindow() != null) {
                getWindow().setDimAmount(dragging ? 0.05f : 0.45f);
            }
            if (containerView != null) {
                containerView.animate().cancel();
                containerView.animate().alpha(dragging ? 0.82f : 1f).setDuration(120).start();
            }
        });
        parent.addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 10, 0, 10, 10));
    }

    private boolean canUseControls() {
        Activity owner = parentFragment.getParentActivity();
        return !isDismissed() && isShowing() && !parentFragment.isFinished && !parentFragment.isPaused()
                && ownerAccount == parentFragment.getCurrentAccount() && ownerAccount == UserConfig.selectedAccount
                && owner != null && owner == AndroidUtilities.findActivity(getContext())
                && !owner.isFinishing() && !owner.isDestroyed();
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
        boolean toDark = !Theme.getActiveTheme().isDark();
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("themeconfig", Activity.MODE_PRIVATE);
        String fallback = toDark ? "Dark Blue" : "Blue";
        Theme.ThemeInfo target = Theme.getTheme(preferences.getString(toDark ? "lastDarkTheme" : "lastDayTheme", fallback));
        if (target == null || target.isDark() != toDark) {
            target = Theme.getTheme(fallback);
        }
        if (target != null) {
            dismiss();
            // The false flag means a persisted manual theme change, not automatic night mode.
            NotificationCenter.getGlobalInstance().postNotificationName(
                    NotificationCenter.needSetDayNightTheme, target, false, null, -1);
            Theme.turnOffAutoNight(parentFragment);
        }
    }

    private void refreshStates(boolean animated) {
        boolean proxyOn = isProxyActive();
        proxySwitch.setChecked(proxyOn, animated);
        refreshPrivacy(animated);
        nightSwitch.setChecked(Theme.getActiveTheme().isDark(), animated);
        soundSwitch.setChecked(MessagesController.getNotificationsSettings(ownerAccount).getBoolean("EnableInAppSounds", true), animated);
    }
}

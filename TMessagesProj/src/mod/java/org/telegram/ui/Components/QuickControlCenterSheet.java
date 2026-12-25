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
import android.os.Build;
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
import java.util.Objects;

/**
 * Native Telegram Quick Control Center BottomSheet with theme-consistent toggles,
 * live main-screen transparency preview slider, and a shortcut to Telegram storage management.
 */
public class QuickControlCenterSheet extends BottomSheet {

    private static int lastLoadedSlot = -1;
    private static CustomUiConfig.SavedStyle lastLoadedSaved;
    private static String lastLoadedProfileJson;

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
    private View readoutSwatchDot;
    private GlassBlurHelper.GlassSteppedSlider transparencySlider;
    private TextView transparencyValue;
    private boolean preferSlotReadout;
    private int activeSlotIndex = -1;
    private CharSequence appliedSlotName;
    private int appliedSlotColor;
    private int lastSwatchColor;
    private boolean hasSwatchColor;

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
        LinearLayout.LayoutParams grabberLp = LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 8);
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
        root.addView(header, fullWidth(0, 10));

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
        root.addView(switches, fullWidth(0, 12));

        LinearLayout appearance = section(context);
        addQuickModes(appearance);
        addDivider(appearance, true);
        InterfaceModeSelector modes = new InterfaceModeSelector(context, mode -> {
            if (!canUseControls()) return;
            CustomUiConfig.setInterfaceMode(mode);
            clearLoadedSlot();
            preferSlotReadout = false;
            updateAppearance();
            popSwatchDot();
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
        root.addView(appearance, fullWidth(0, 12));

        root.addView(createAnalyzerActionRow(context), fullWidth(0, 10));

        TextView storage = button(context, R.string.ControlCenterStorage, 14.5f);
        storage.setMinHeight(dp(50));
        storage.setOnClickListener(v -> {
            if (!canUseControls()) return;
            dismiss();
            parentFragment.presentFragment(new CacheControlActivity());
        });
        ButtonChrome storageChrome = new ButtonChrome(storage);
        accentBindings.add(accent -> {
            int fill = CustomUiDrawHelper.actionColor(accent, surface);
            int primaryRim = ColorUtils.setAlphaComponent(Color.WHITE, darkTheme ? 64 : 78);
            storageChrome.apply(fill, contrastText(fill), primaryRim);
        });
        root.addView(storage, fullWidth(0, 0));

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
                if (gapDp == 0) return;
                float width;
                if (child instanceof TextView text) {
                    // Measure the stable label, not later cache sizes or temporary loading text.
                    width = Layout.getDesiredWidth(text.getText(), text.getPaint())
                            + text.getPaddingLeft() + text.getPaddingRight();
                } else if (child instanceof SlotChipView chip) {
                    width = chip.desiredWidth();
                } else {
                    return;
                }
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
        return focusOutline(color, 11);
    }

    private static StateListDrawable focusOutline(int color, int radiusDp) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(radiusDp));
        ring.setStroke(dp(2), color);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                new InsetDrawable(ring, dp(2)));
        return states;
    }

    private View createAnalyzerActionRow(Context context) {
        boolean rtl = LocaleController.isRTL;
        ImageView badge = new ImageView(context);
        LinearLayout card = new LinearLayout(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                if (isEnabled()) CustomUiDrawHelper.applyPressBounce(badge, pressed);
            }

            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                    for (int i = 0; i < getChildCount(); i++) {
                        View child = getChildAt(i);
                        child.offsetLeftAndRight(getWidth() - child.getLeft() - child.getRight());
                    }
                }
            }
        };
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(dp(60));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) card.setDefaultFocusHighlightEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) card.setScreenReaderFocusable(true);
        card.setForeground(focusOutline(secondary, 18));
        card.setClipToOutline(true);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(20));
        cardBg.setColor(surface);
        cardBg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 34 : 20));
        card.setBackground(new LayerDrawable(new Drawable[]{
                cardBg,
                Theme.getRoundRectSelectorDrawable(dp(20), Theme.getColor(Theme.key_listSelector))
        }));

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(11));
        badge.setImageResource(R.drawable.msg_filled_storageusage);
        badge.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        badge.setPadding(dp(7), dp(7), dp(7), dp(7));
        badge.setBackground(badgeBg);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(badge, LayoutHelper.createLinear(36, 36, Gravity.CENTER_VERTICAL));

        LinearLayout copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView title = label(context, R.string.LumaCacheAnalyzerTitle, 15.5f, primary);
        title.setTypeface(AndroidUtilities.bold());
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(title, fullWidth(0, 0));

        TextView hint = label(context, R.string.LumaCacheAnalyzerHint, 12.5f, secondary);
        hint.setMaxLines(2);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(hint, fullWidth(1, 0));

        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
        copyLp.setMarginStart(dp(12));
        copyLp.setMarginEnd(dp(10));
        card.addView(copy, copyLp);

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.msg_arrowright);
        chevron.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        if (rtl) chevron.setScaleX(-1f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(chevron, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL));

        card.setOnClickListener(v -> {
            if (!canUseControls()) return;
            dismiss();
            parentFragment.presentFragment(new LumaCacheAnalyzerActivity());
        });

        accentBindings.add(accent -> {
            int badgeFill = ColorUtils.blendARGB(surface, accent, darkTheme ? 0.18f : 0.12f);
            badgeBg.setColor(badgeFill);
            badgeBg.setStroke(Math.max(1, dp(0.75f)),
                    ColorUtils.setAlphaComponent(accent, darkTheme ? 72 : 48));
            badge.setColorFilter(readableText(accent, badgeFill), PorterDuff.Mode.SRC_IN);
            int chevronColor = ColorUtils.setAlphaComponent(readableText(accent, surface), darkTheme ? 208 : 188);
            chevron.setColorFilter(chevronColor, PorterDuff.Mode.SRC_IN);
        });
        return card;
    }

    private static final class ButtonChrome {
        final TextView button;
        final GradientDrawable bg = new GradientDrawable();
        final int radius = dp(14);
        Drawable ripple;
        LayerDrawable layered;
        int lastText;
        boolean hasText;

        ButtonChrome(TextView button) {
            this.button = button;
            bg.setCornerRadius(radius);
        }

        void apply(int fill, int text, int borderColor) {
            button.setTextColor(text);
            bg.setColor(fill);
            bg.setStroke(Math.max(1, dp(0.75f)), borderColor);
            if (!hasText || lastText != text) {
                hasText = true;
                lastText = text;
                button.setForeground(focusOutline(text));
                ripple = Theme.getRoundRectSelectorDrawable(radius, ColorUtils.setAlphaComponent(text, 44));
                layered = new LayerDrawable(new Drawable[]{bg, ripple});
                button.setBackground(layered);
            } else if (button.getBackground() != layered) {
                button.setBackground(layered);
            }
        }
    }

    private static final class QuickModePillChrome {
        final TextView button;
        final GradientDrawable glow = new GradientDrawable();
        final GradientDrawable body = new GradientDrawable();
        final int bodyRadius = dp(12.5f);
        final int glowInset = dp(2);
        Drawable ripple;
        LayerDrawable layered;
        int lastText;
        boolean hasText;

        QuickModePillChrome(TextView button) {
            this.button = button;
            glow.setCornerRadius(dp(14.5f));
            body.setCornerRadius(bodyRadius);
        }

        void apply(int fill, int text, int bodyBorder, int glowColor, boolean selected, boolean dark) {
            button.setTextColor(text);
            body.setColor(fill);
            body.setStroke(Math.max(1, dp(selected ? 0.9f : 0.75f)), bodyBorder);
            if (selected) {
                glow.setColor(ColorUtils.setAlphaComponent(glowColor, dark ? 44 : 30));
                glow.setStroke(Math.max(1, dp(1.8f)), ColorUtils.setAlphaComponent(glowColor, dark ? 112 : 84));
            } else {
                glow.setColor(Color.TRANSPARENT);
                glow.setStroke(0, Color.TRANSPARENT);
            }
            if (!hasText || lastText != text) {
                hasText = true;
                lastText = text;
                button.setForeground(focusOutline(text));
                ripple = Theme.getRoundRectSelectorDrawable(bodyRadius, ColorUtils.setAlphaComponent(text, 44));
                layered = new LayerDrawable(new Drawable[]{glow, body, ripple});
                layered.setLayerInset(1, glowInset, glowInset, glowInset, glowInset);
                layered.setLayerInset(2, glowInset, glowInset, glowInset, glowInset);
                button.setBackground(layered);
            } else if (button.getBackground() != layered) {
                button.setBackground(layered);
            }
        }
    }

    private static final class SlotChipView extends LinearLayout {
        private final View dot;
        private final GradientDrawable dotBg = new GradientDrawable();
        private final TextView label;
        private final GradientDrawable glow = new GradientDrawable();
        private final GradientDrawable body = new GradientDrawable();
        private final int bodyRadius = dp(12.5f);
        private final int glowInset = dp(2);
        private Drawable ripple;
        private LayerDrawable layered;
        private int lastTextColor;
        private boolean hasTextColor;

        SlotChipView(Context context, CharSequence text) {
            super(context);
            setId(View.generateViewId());
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER);
            setFocusable(true);
            setMinimumHeight(dp(48));
            setPadding(dp(10), dp(6), dp(10), dp(6));
            glow.setCornerRadius(dp(14.5f));
            body.setCornerRadius(bodyRadius);
            dotBg.setShape(GradientDrawable.OVAL);

            dot = new View(context);
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotLp = LayoutHelper.createLinear(11, 11, Gravity.CENTER_VERTICAL);
            dotLp.setMarginEnd(dp(6));
            addView(dot, dotLp);

            label = new TextView(context);
            label.setText(text);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            label.setTypeface(AndroidUtilities.bold());
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            addView(label, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        }

        CharSequence getLabel() {
            return label.getText();
        }

        float desiredWidth() {
            return Layout.getDesiredWidth(label.getText(), label.getPaint())
                    + dp(11 + 6) + getPaddingLeft() + getPaddingRight();
        }

        void apply(int tint, int surface, boolean selected, boolean dark) {
            setSelected(selected);
            int fill = ColorUtils.blendARGB(surface, tint,
                    selected ? (dark ? 0.28f : 0.19f) : (dark ? 0.12f : 0.08f));
            int textColor = readableText(tint, fill);
            int bodyBorder = selected
                    ? ColorUtils.setAlphaComponent(textColor, dark ? 232 : 210)
                    : ColorUtils.setAlphaComponent(tint, dark ? 58 : 42);
            body.setColor(fill);
            body.setStroke(Math.max(1, dp(selected ? 1.5f : 0.75f)), bodyBorder);
            if (selected) {
                glow.setColor(ColorUtils.setAlphaComponent(tint, dark ? 44 : 30));
                glow.setStroke(Math.max(1, dp(1.5f)), ColorUtils.setAlphaComponent(tint, dark ? 118 : 88));
            } else {
                glow.setColor(Color.TRANSPARENT);
                glow.setStroke(0, Color.TRANSPARENT);
            }
            int dotCore = CustomUiDrawHelper.ensureContrast(tint, fill, 2.6);
            dotBg.setColor(dotCore);
            if (selected) {
                dotBg.setStroke(Math.max(2, dp(2f)), ColorUtils.setAlphaComponent(dotCore, dark ? 132 : 96));
                dot.setScaleX(1f);
                dot.setScaleY(1f);
            } else {
                dotBg.setStroke(Math.max(1, dp(0.75f)),
                        ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 64 : 44));
                dot.setScaleX(0.78f);
                dot.setScaleY(0.78f);
            }
            label.setTextColor(textColor);
            if (!hasTextColor || lastTextColor != textColor) {
                hasTextColor = true;
                lastTextColor = textColor;
                setForeground(focusOutline(textColor));
                ripple = Theme.getRoundRectSelectorDrawable(bodyRadius, ColorUtils.setAlphaComponent(textColor, 44));
                layered = new LayerDrawable(new Drawable[]{glow, body, ripple});
                layered.setLayerInset(1, glowInset, glowInset, glowInset, glowInset);
                layered.setLayerInset(2, glowInset, glowInset, glowInset, glowInset);
                setBackground(layered);
            } else if (getBackground() != layered) {
                setBackground(layered);
            }
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (isEnabled()) CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return Button.class.getName();
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                for (int i = 0; i < getChildCount(); i++) {
                    View child = getChildAt(i);
                    child.offsetLeftAndRight(getWidth() - child.getLeft() - child.getRight());
                }
            }
        }
    }

    private static void clearLoadedSlot() {
        lastLoadedSlot = -1;
        lastLoadedSaved = null;
        lastLoadedProfileJson = null;
    }

    private static int resolveActiveSlot() {
        if (lastLoadedSlot < 0 || lastLoadedSlot >= CustomUiConfig.USER_SLOT_COUNT || lastLoadedSaved == null) {
            return -1;
        }
        if (!CustomUiConfig.isCurrentSavedStyle(lastLoadedSlot, lastLoadedSaved)
                || !Objects.equals(lastLoadedProfileJson, CustomUiConfig.exportProfileJson())) {
            clearLoadedSlot();
            return -1;
        }
        return lastLoadedSlot;
    }

    private static int quickModeSwatchColor(LumaQuickMode.Mode mode, int accent) {
        if (mode == LumaQuickMode.Mode.WORK) return 0xFF3E8EF7;
        if (mode == LumaQuickMode.Mode.NIGHT) return 0xFF7B6EF6;
        if (mode == LumaQuickMode.Mode.RECORDING) return 0xFFE85654;
        return accent;
    }

    private void popSwatchDot() {
        if (readoutSwatchDot == null || !SharedConfig.animationsEnabled()) return;
        readoutSwatchDot.animate().cancel();
        readoutSwatchDot.setScaleX(0.76f);
        readoutSwatchDot.setScaleY(0.76f);
        readoutSwatchDot.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK)
                .start();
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
        activeSlotIndex = resolveActiveSlot();
        int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
        for (Utilities.Callback<Integer> binding : accentBindings) binding.run(accent);
        if (transparencySlider != null && transparencyValue != null) {
            int step = MainScreenBackground.getTransparencyStep();
            transparencySlider.setStep(step, SharedConfig.animationsEnabled());
            transparencyValue.setText(percent(step));
        }
    }

    private void addQuickModes(LinearLayout parent) {
        Context context = parent.getContext();
        TextView caption = label(context, R.string.LumaQuickModeHint, 12.5f, secondary);

        LinearLayout readoutPill = new LinearLayout(context);
        readoutPill.setOrientation(LinearLayout.HORIZONTAL);
        readoutPill.setGravity(Gravity.CENTER_VERTICAL);
        readoutPill.setPadding(dp(7), dp(3), dp(8), dp(3));
        GradientDrawable readoutBg = new GradientDrawable();
        readoutBg.setCornerRadius(dp(10));
        readoutPill.setBackground(readoutBg);

        View swatchDot = new View(context);
        swatchDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable swatchBg = new GradientDrawable();
        swatchBg.setShape(GradientDrawable.OVAL);
        swatchDot.setBackground(swatchBg);
        readoutSwatchDot = swatchDot;
        readoutPill.addView(swatchDot, LayoutHelper.createLinear(9, 9, Gravity.CENTER_VERTICAL, 0, 0, 5, 0));

        TextView readoutText = new TextView(context);
        readoutText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        readoutText.setTypeface(AndroidUtilities.bold());
        readoutText.setMaxLines(1);
        readoutText.setEllipsize(TextUtils.TruncateAt.END);
        readoutPill.addView(readoutText, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        LinearLayout headerRow = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                int pillSpec = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.AT_MOST);
                readoutPill.measure(pillSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int capW = (int) Math.ceil(Layout.getDesiredWidth(caption.getText(), caption.getPaint()));
                boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && width < capW + readoutPill.getMeasuredWidth() + dp(10);
                setOrientation(stack ? VERTICAL : HORIZONTAL);
                LayoutParams capLp = (LayoutParams) caption.getLayoutParams();
                capLp.width = stack ? LayoutHelper.MATCH_PARENT : 0;
                capLp.weight = stack ? 0f : 1f;
                LayoutParams pillLp = (LayoutParams) readoutPill.getLayoutParams();
                pillLp.gravity = stack ? LayoutHelper.getAbsoluteGravityStart() : Gravity.CENTER_VERTICAL;
                pillLp.topMargin = stack ? dp(5) : 0;
                pillLp.setMarginStart(stack ? 0 : dp(8));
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
        headerRow.setBaselineAligned(false);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(14), dp(12), dp(14), dp(6));
        headerRow.addView(caption, weighted());
        headerRow.addView(readoutPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        parent.addView(headerRow, fullWidth(0, 0));

        LinearLayout row = horizontal(context, 6, 1f);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPadding(dp(10), dp(2), dp(10), dp(10));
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
        QuickModePillChrome[] chromes = new QuickModePillChrome[options.length];
        Runnable paint = () -> {
            int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                    Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
            LumaQuickMode.Mode active = QuickModeController.activeMode();
            int idleBorder = ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 30 : 22);
            int activeBorder = ColorUtils.setAlphaComponent(Color.WHITE, darkTheme ? 92 : 112);
            int idleFill = ColorUtils.blendARGB(surface, darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 0.065f : 0.045f);
            int activeFill = CustomUiDrawHelper.actionColor(accent, surface);
            int activeInk = contrastText(activeFill);
            for (int i = 0; i < options.length; i++) {
                boolean selected = options[i] == active;
                int modeColor = quickModeSwatchColor(options[i], accent);
                int glowColor = ColorUtils.blendARGB(accent, modeColor, 0.28f);
                chromes[i].apply(selected ? activeFill : idleFill, selected ? activeInk : primary,
                        selected ? activeBorder : idleBorder, glowColor, selected, darkTheme);
            }

            CharSequence statusLabel;
            int swatchColor;
            if (preferSlotReadout && !TextUtils.isEmpty(appliedSlotName)) {
                statusLabel = appliedSlotName;
                swatchColor = ColorUtils.setAlphaComponent(appliedSlotColor == 0 ? accent : appliedSlotColor, 255);
            } else if (active != LumaQuickMode.Mode.NONE) {
                int labelId = active == LumaQuickMode.Mode.WORK ? R.string.LumaQuickModeWork
                        : (active == LumaQuickMode.Mode.NIGHT ? R.string.LumaQuickModeNight : R.string.LumaQuickModeRecording);
                statusLabel = LocaleController.getString(labelId);
                swatchColor = quickModeSwatchColor(active, accent);
            } else {
                statusLabel = LocaleController.getString(CustomUiConfig.isCustomMode()
                        ? R.string.CustomStudioModeCustomShort : R.string.CustomStudioModeBasicShort);
                swatchColor = accent;
            }
            boolean swatchChanged = hasSwatchColor && lastSwatchColor != swatchColor;
            hasSwatchColor = true;
            lastSwatchColor = swatchColor;
            swatchBg.setColor(swatchColor);
            swatchBg.setStroke(Math.max(1, dp(0.9f)),
                    ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 96 : 64));
            int pillFill = ColorUtils.blendARGB(surface, swatchColor, darkTheme ? 0.16f : 0.10f);
            readoutBg.setColor(pillFill);
            readoutBg.setStroke(Math.max(1, dp(0.65f)),
                    ColorUtils.setAlphaComponent(swatchColor, darkTheme ? 86 : 56));
            readoutText.setText(statusLabel);
            readoutText.setTextColor(readableText(swatchColor, pillFill));
            if (swatchChanged && readoutSwatchDot != null) {
                popSwatchDot();
            }
        };
        for (int i = 0; i < options.length; i++) {
            final LumaQuickMode.Mode mode = options[i];
            final int labelRes = labels[i];
            TextView pill = button(context, labelRes, 13);
            pill.setMinHeight(dp(50));
            pill.setMaxLines(1);
            pill.setEllipsize(TextUtils.TruncateAt.END);
            pill.setOnClickListener(v -> {
                if (!canUseControls()) return;
                CustomUiDrawHelper.performHaptic(v, false);
                clearLoadedSlot();
                preferSlotReadout = false;
                LumaQuickMode.Mode next = QuickModeController.toggle(mode);
                updateAppearance();
                refreshStates(true);
                String msg = next == LumaQuickMode.Mode.NONE
                        ? LocaleController.getString(R.string.LumaQuickModeOff)
                        : LocaleController.formatString(R.string.LumaQuickModeOn, LocaleController.getString(labelRes));
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
            });
            chromes[i] = new QuickModePillChrome(pill);
            row.addView(pill, weighted());
        }
        accentBindings.add(accent -> paint.run());
        parent.addView(row, fullWidth(0, 0));
    }

    private void addProfiles(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout slots = horizontal(context, 6, 1f);
        slots.setClipChildren(false);
        slots.setClipToPadding(false);
        slots.setPadding(dp(10), 0, dp(10), 0);
        int initialActive = resolveActiveSlot();
        for (int i = 0; i < CustomUiConfig.USER_SLOT_COUNT; i++) {
            CustomUiConfig.SavedStyle saved = CustomUiConfig.getSavedStyle(i);
            if (saved == null) continue;
            final int slot = i;
            CharSequence slotName = saved.name.isEmpty()
                    ? LocaleController.formatString(R.string.CustomStudioSlotLabel, slot + 1) : saved.name;
            SlotChipView chip = new SlotChipView(context, slotName);
            if (slot == initialActive && QuickModeController.activeMode() == LumaQuickMode.Mode.NONE) {
                preferSlotReadout = true;
                appliedSlotName = slotName;
                appliedSlotColor = saved.accent == 0 ? Theme.getColor(Theme.key_featuredStickers_addButton) : saved.accent;
            }
            accentBindings.add(accent -> {
                int tint = saved.accent == 0 ? Theme.getColor(Theme.key_featuredStickers_addButton) : saved.accent;
                chip.apply(tint, surface, activeSlotIndex == slot, darkTheme);
            });
            chip.setOnClickListener(v -> {
                if (!canUseControls()) return;
                if (!CustomUiConfig.isCurrentSavedStyle(slot, saved)) {
                    dismiss();
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotChanged), Toast.LENGTH_SHORT).show();
                    return;
                }
                CustomUiDrawHelper.performHaptic(v, false);
                if (CustomUiConfig.loadUserSlot(slot)) {
                    lastLoadedSlot = slot;
                    lastLoadedSaved = saved;
                    lastLoadedProfileJson = CustomUiConfig.exportProfileJson();
                    preferSlotReadout = true;
                    appliedSlotName = chip.getLabel();
                    appliedSlotColor = saved.accent == 0 ? Theme.getColor(Theme.key_featuredStickers_addButton) : saved.accent;
                    updateAppearance();
                    popSwatchDot();
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotLoadedToast), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotError), Toast.LENGTH_SHORT).show();
                }
            });
            slots.addView(chip, weighted());
        }
        if (slots.getChildCount() > 0) parent.addView(slots, fullWidth(0, 12));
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
        transparencyValue = value;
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
        transparencySlider = slider;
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
        parent.addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 10, 0, 10, 12));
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

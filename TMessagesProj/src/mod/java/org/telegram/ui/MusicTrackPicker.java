package org.telegram.ui;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.lumamotion.PressMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;
import org.telegram.messenger.forkgram.MusicTrackSelection;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Local-only draft. The ordinary playlist flow still confirms the destination and owns the write. */
final class MusicTrackPicker extends Dialog {
    private static final OvershootInterpolator CHECK_POP = new OvershootInterpolator(1.85f);

    private final LumaScreenPalette.Bindings skin;
    private final MusicTrackSelection draft;
    private final BooleanSupplier owner;
    private final Consumer<List<Track>> submit;
    private final EditText search;
    private final ImageView back;
    private final TextView count, advance, empty;
    private final LinearLayout emptyCard;
    private final ListView list;
    private final Rows adapter = new Rows();
    private List<Track> rows;
    private boolean review, closed, restoreSearch;
    private int first, offset, lastCount = -1;

    MusicTrackPicker(Activity activity, LumaScreenPalette.Bindings skin, MusicTrackSelection selection,
                    BooleanSupplier valid, Consumer<List<Track>> done) {
        super(activity, ColorUtils.calculateLuminance(skin.colors().page()) > .5
                ? android.R.style.Theme_Material_Light_Dialog_NoActionBar : android.R.style.Theme_Material_Dialog_NoActionBar);
        this.skin = skin;
        owner = valid;
        submit = done;
        draft = selection;
        rows = draft.matches("");
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(skin.colors().page()));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setTitle(getString(R.string.ModMusicPickTracks));

        LinearLayout root = new LinearLayout(activity);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFocusableInTouchMode(true);
        skin.bind(root, (v, p) -> v.setBackgroundColor(p.page()));

        final Paint headerRule = new Paint();
        LinearLayout bar = new LinearLayout(activity) {
            @Override protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                int backing = skin.colors().surface();
                headerRule.setColor(hairline(backing, true));
                float h = Math.max(1f, AndroidUtilities.dpf2(0.8f));
                canvas.drawRect(0f, getHeight() - h, getWidth(), getHeight(), headerRule);
            }
        };
        // Telegram also uses RTL languages with supportsRtl disabled. Place controls explicitly.
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBaselineAligned(false);
        bar.setPadding(dp(LocaleController.isRTL ? 10 : 4), dp(4), dp(LocaleController.isRTL ? 4 : 10), dp(4));
        skin.bind(bar, (v, p) -> v.setBackgroundColor(p.surface()));

        back = MusicFolderActivity.icon(activity, R.drawable.ic_ab_back, R.string.Cancel, v -> goBack(), skin);
        skin.bind(back, (v, p) -> {
            v.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceText(), p.surface(), 3.0));
            v.setBackground(Theme.createSelectorDrawable(p.selector(), Theme.RIPPLE_MASK_ALL));
        });
        back.setFocusable(true);
        back.setScaleX(LocaleController.isRTL ? -1 : 1);
        bar.addView(back, LayoutHelper.createLinear(48, 48));

        LinearLayout countWrap = new LinearLayout(activity);
        countWrap.setGravity(Gravity.CENTER);
        count = skin.bind(styledSingle(activity, 13.5f, true), MusicTrackPicker::styleCountBadge);
        count.setFontFeatureSettings("tnum");
        count.setGravity(Gravity.CENTER);
        count.setPadding(dp(12), dp(5), dp(12), dp(5));
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        countWrap.addView(count, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));
        bar.addView(countWrap, LocaleController.isRTL ? 0 : -1, LayoutHelper.createLinear(0, 48, 1f));

        advance = skin.bind(new BounceTextView(activity, 13.5f, true), MusicTrackPicker::styleAdvancePill);
        advance.setGravity(Gravity.CENTER);
        advance.setPadding(dp(16), 0, dp(16), 0);
        advance.setMinWidth(dp(64));
        advance.setFocusable(true);
        advance.setOnClickListener(v -> next());
        ModActionKeys.bind(advance);
        bar.addView(advance, LocaleController.isRTL ? 0 : -1, LayoutHelper.createLinear(WRAP_CONTENT, 48));
        root.addView(bar, LayoutHelper.createLinear(MATCH_PARENT, 56));

        search = MusicFolderActivity.searchField(activity);
        boolean rtl = LocaleController.isRTL;
        search.setCompoundDrawablesWithIntrinsicBounds(rtl ? 0 : R.drawable.msg_search, 0, rtl ? R.drawable.msg_search : 0, 0);
        search.setCompoundDrawablePadding(dp(8));
        skin.bind(search, MusicTrackPicker::styleSearchField);
        search.setGravity(Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        search.setImeOptions(search.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setOnEditorActionListener((v, action, key) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            AndroidUtilities.hideKeyboard(search);
            return true;
        });
        root.addView(search, LayoutHelper.createLinear(MATCH_PARENT, 48, 12, 9, 12, 5));

        emptyCard = new LinearLayout(activity);
        emptyCard.setOrientation(LinearLayout.VERTICAL);
        emptyCard.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyCard.setPadding(dp(24), dp(26), dp(24), dp(22));
        skin.bind(emptyCard, (v, p) -> v.setBackground(elevatedCard(20, p, false, false)));

        ImageView emptyIcon = new ImageView(activity);
        emptyIcon.setImageResource(R.drawable.msg_search);
        emptyIcon.setScaleType(ImageView.ScaleType.CENTER);
        emptyIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        skin.bind(emptyIcon, (v, p) -> {
            boolean dark = isDark(p.surface());
            int tint = ColorUtils.blendARGB(p.surface(), p.rawAccent(), dark ? 0.18f : 0.11f);
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            badge.setColor(tint);
            badge.setStroke(Math.max(1, dp(0.75f)), ColorUtils.setAlphaComponent(p.surfaceAccent(), dark ? 68 : 48));
            v.setBackground(badge);
            v.setColorFilter(CustomUiDrawHelper.readableText(p.surfaceAccent(), tint), PorterDuff.Mode.SRC_IN);
        });
        emptyCard.addView(emptyIcon, LayoutHelper.createLinear(52, 52, 0, 0, 0, 12));

        TextView emptyTitle = skin.bind(styledSingle(activity, 15.5f, true), (v, p) -> v.setTextColor(p.surfaceText()));
        emptyTitle.setText(getString(R.string.NoResult));
        emptyTitle.setGravity(Gravity.CENTER);
        emptyCard.addView(emptyTitle, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 0, 0, 0, 14));

        empty = skin.bind(new BounceTextView(activity, 13.5f, true), MusicTrackPicker::styleSecondaryPill);
        empty.setText(getString(R.string.ModMusicQueueClear));
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), 0, dp(20), 0);
        empty.setMinWidth(dp(88));
        empty.setMinHeight(dp(48));
        empty.setFocusable(true);
        empty.setOnClickListener(v -> {
            if (ready() && !review && rows.isEmpty()) {
                search.setText("");
                search.requestFocus();
            }
        });
        ModActionKeys.bind(empty);
        emptyCard.addView(empty, LayoutHelper.createLinear(WRAP_CONTENT, 48));
        root.addView(emptyCard, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 20, 18, 20, 12));

        list = new ListView(activity);
        list.setItemsCanFocus(true);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(12));
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(adapter);
        root.addView(list, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void afterTextChanged(Editable s) {
                if (!review && ready()) display(draft.matches(s.toString()));
            }
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        });
        setContentView(root);
        // Set the size after installing the floating decor; short searches must not move the controls.
        window.setLayout(MATCH_PARENT, MATCH_PARENT);
        updateBar();
    }

    private static boolean isDark(int color) {
        return ColorUtils.calculateLuminance(color | 0xff000000) <= 0.18;
    }

    private static int hairline(int backing, boolean stronger) {
        boolean dark = isDark(backing);
        return ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK,
                stronger ? (dark ? 46 : 34) : (dark ? 30 : 24));
    }

    private static int cardFill(LumaScreenPalette p, boolean active) {
        boolean dark = isDark(p.surface());
        return active
                ? ColorUtils.blendARGB(p.surface(), p.rawAccent(), dark ? 0.16f : 0.10f)
                : p.surface();
    }

    private static Drawable elevatedCard(int radiusDp, LumaScreenPalette p, boolean active, boolean ripple) {
        boolean dark = isDark(p.surface());
        int fill = cardFill(p, active);
        int topFill = dark ? ColorUtils.blendARGB(fill, Color.WHITE, active ? 0.06f : 0.04f) : fill;
        int focusEdge = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0);
        int idleEdge = active
                ? ColorUtils.setAlphaComponent(focusEdge, dark ? 156 : 128)
                : hairline(p.surface(), false);
        int idleStroke = Math.max(1, dp(active ? 1.0f : 0.8f));
        float radiusPx = dp(radiusDp);
        int shadowColor = active
                ? ColorUtils.setAlphaComponent(focusEdge, dark ? 56 : 34)
                : (dark ? 0x42000000 : 0x16000000);
        int lift = Math.max(1, dp(1.2f));

        GradientDrawable shadow = new GradientDrawable();
        shadow.setCornerRadius(radiusPx + dp(1));
        shadow.setColor(shadowColor);

        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topFill, fill});
        face.setCornerRadius(radiusPx);
        face.setStroke(idleStroke, idleEdge);

        LayerDrawable idle = new LayerDrawable(new Drawable[]{shadow, face});
        idle.setLayerInset(0, 0, lift, 0, 0);
        idle.setLayerInset(1, 0, 0, 0, lift);

        GradientDrawable focusedShadow = new GradientDrawable();
        focusedShadow.setCornerRadius(radiusPx + dp(1));
        focusedShadow.setColor(shadowColor);
        GradientDrawable focusedFace = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topFill, fill});
        focusedFace.setCornerRadius(radiusPx);
        focusedFace.setStroke(dp(2), focusEdge);
        LayerDrawable focused = new LayerDrawable(new Drawable[]{focusedShadow, focusedFace});
        focused.setLayerInset(0, 0, lift, 0, 0);
        focused.setLayerInset(1, 0, 0, 0, lift);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], idle);
        if (!ripple) return states;

        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radiusPx);
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(p.selector()), states,
                new InsetDrawable(mask, 0, 0, 0, lift));
    }

    private static void styleCountBadge(TextView v, LumaScreenPalette p) {
        boolean active = v.isActivated();
        boolean dark = isDark(p.surface());
        int fill = active
                ? ColorUtils.blendARGB(p.surface(), p.rawAccent(), dark ? 0.22f : 0.13f)
                : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 18 : 11);
        int edge = active
                ? ColorUtils.setAlphaComponent(CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0), dark ? 120 : 88)
                : hairline(p.surface(), false);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(fill);
        bg.setStroke(Math.max(1, dp(0.7f)), edge);
        v.setBackground(bg);
        int backing = ColorUtils.compositeColors(fill, p.surface());
        v.setTextColor(CustomUiDrawHelper.readableText(active ? p.surfaceAccent() : p.surfaceSecondary(), backing));
    }

    private static void setBackgroundKeepPadding(View v, Drawable bg) {
        int pl = v.getPaddingLeft(), pt = v.getPaddingTop(), pr = v.getPaddingRight(), pb = v.getPaddingBottom();
        v.setBackground(bg);
        v.setPadding(pl, pt, pr, pb);
    }

    private static void styleAdvancePill(TextView v, LumaScreenPalette p) {
        boolean enabled = v.isEnabled();
        boolean dark = isDark(p.surface());
        int fill = enabled ? p.accentFill() : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 16 : 10);
        int textColor = enabled ? p.onAccent() : p.surfaceSecondary();
        float radiusPx = dp(18);
        GradientDrawable idle = enabled
                ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ColorUtils.blendARGB(fill, Color.WHITE, 0.14f), ColorUtils.blendARGB(fill, Color.BLACK, 0.08f)})
                : new GradientDrawable();
        if (!enabled) idle.setColor(fill);
        idle.setCornerRadius(radiusPx);
        idle.setStroke(Math.max(1, dp(0.75f)),
                enabled ? ColorUtils.setAlphaComponent(p.onAccent(), 0x42) : hairline(p.surface(), false));

        int focusEdge = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), p.surface(), 3.0);
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(fill);
        focused.setCornerRadius(radiusPx);
        focused.setStroke(dp(2), focusEdge);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], idle);

        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radiusPx);
        mask.setColor(Color.WHITE);
        Drawable body = enabled ? new RippleDrawable(ColorStateList.valueOf(p.selector()), states, mask) : states;
        // Keep the full 48dp touch target while rendering a sleek 36dp pill.
        setBackgroundKeepPadding(v, new InsetDrawable(body, 0, dp(6), 0, dp(6)));
        v.setTextColor(textColor);
    }

    private static void styleSecondaryPill(TextView v, LumaScreenPalette p) {
        boolean dark = isDark(p.surface());
        int fill = ColorUtils.blendARGB(p.surface(), p.rawAccent(), dark ? 0.20f : 0.12f);
        int edge = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0);
        float radiusPx = dp(19);
        GradientDrawable idle = new GradientDrawable();
        idle.setColor(fill);
        idle.setCornerRadius(radiusPx);
        idle.setStroke(Math.max(1, dp(0.8f)), ColorUtils.setAlphaComponent(edge, dark ? 116 : 88));

        GradientDrawable focused = new GradientDrawable();
        focused.setColor(fill);
        focused.setCornerRadius(radiusPx);
        focused.setStroke(dp(2), edge);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], idle);

        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radiusPx);
        mask.setColor(Color.WHITE);
        v.setTextColor(CustomUiDrawHelper.readableText(p.surfaceAccent(), fill));
        // Keep the full 48dp touch target while rendering a sleek 38dp pill.
        setBackgroundKeepPadding(v, new InsetDrawable(
                new RippleDrawable(ColorStateList.valueOf(p.selector()), states, mask), 0, dp(5), 0, dp(5)));
    }

    private static void styleSearchField(EditText field, LumaScreenPalette p) {
        boolean dark = isDark(p.surface());
        int fill = dark ? ColorUtils.blendARGB(p.surface(), Color.WHITE, 0.045f) : p.surface();
        int edge = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0);
        float radiusPx = dp(14);
        GradientDrawable idle = new GradientDrawable();
        idle.setColor(fill);
        idle.setCornerRadius(radiusPx);
        idle.setStroke(Math.max(1, dp(0.8f)), hairline(p.surface(), false));

        GradientDrawable focused = new GradientDrawable();
        focused.setColor(fill);
        focused.setCornerRadius(radiusPx);
        focused.setStroke(dp(1.8f), edge);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], idle);
        field.setBackground(states);
        field.setTextColor(CustomUiDrawHelper.readableText(p.surfaceText(), fill));
        field.setHintTextColor(CustomUiDrawHelper.readableText(p.surfaceSecondary(), fill));
        int iconColor = CustomUiDrawHelper.ensureContrast(p.surfaceSecondary(), fill, 3.0);
        Drawable[] icons = field.getCompoundDrawables();
        if (icons[0] != null) icons[0].mutate().setTint(iconColor);
        if (icons[2] != null) icons[2].mutate().setTint(iconColor);
    }

    private static TextView styledSingle(Context context, float sizeSp, boolean bold) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeSp);
        view.setSingleLine(true);
        view.setIncludeFontPadding(false);
        view.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) view.setTypeface(AndroidUtilities.bold());
        return view;
    }

    private static void styleChip(TextView chip, LumaScreenPalette p, boolean accentTint, int baseSurface) {
        boolean dark = isDark(baseSurface);
        int fill = accentTint
                ? ColorUtils.blendARGB(baseSurface, p.rawAccent(), dark ? 0.20f : 0.12f)
                : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 18 : 10);
        int edge = accentTint
                ? ColorUtils.setAlphaComponent(CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0), dark ? 96 : 66)
                : hairline(baseSurface, false);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(8));
        pill.setColor(fill);
        pill.setStroke(Math.max(1, dp(0.65f)), edge);
        chip.setBackground(pill);
        int backing = ColorUtils.compositeColors(fill, baseSurface);
        chip.setTextColor(CustomUiDrawHelper.readableText(
                accentTint ? p.surfaceAccent() : p.surfaceSecondary(), backing));
    }

    private static final class BounceTextView extends TextView {
        BounceTextView(Context context, float sizeSp, boolean bold) {
            super(context);
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeSp);
            setSingleLine(true);
            setIncludeFontPadding(false);
            setEllipsize(TextUtils.TruncateAt.END);
            if (bold) setTypeface(AndroidUtilities.bold());
        }

        @Override public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (isEnabled() && isClickable()) {
                PressMotion.update(this, pressed);
            }
        }
    }

    private static String formatDuration(int ms) {
        int totalSec = Math.max(0, ms) / 1000;
        int hours = totalSec / 3600;
        int mins = (totalSec % 3600) / 60;
        int secs = totalSec % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, mins, secs)
                : String.format(Locale.ROOT, "%d:%02d", mins, secs);
    }

    private static String sourceLabel(Shelf source) {
        if (source == Shelf.BOTS) return getString(R.string.ModMusicBots);
        if (source == Shelf.FILES) return getString(R.string.ModMusicFiles);
        return "";
    }

    private boolean ready() {
        if (closed || !isShowing()) return false;
        if (owner.getAsBoolean()) return true;
        dismiss();
        return false;
    }

    @Override public void dismiss() {
        closed = true;
        count.animate().cancel();
        count.setScaleX(1f);
        count.setScaleY(1f);
        super.dismiss();
    }

    private void updateBar() {
        int selected = draft.count();
        boolean countChanged = lastCount >= 0 && lastCount != selected;
        lastCount = selected;
        count.setText(selected + "/" + draft.limit());
        count.setActivated(selected != 0);
        skin.update(count);
        if (countChanged && LumaMotion.canAnimateInteraction() && count.isAttachedToWindow()) {
            count.animate().cancel();
            count.setScaleX(0.90f);
            count.setScaleY(0.90f);
            count.animate().scaleX(1f).scaleY(1f).setDuration(190L).setInterpolator(CHECK_POP).start();
        }
        count.setContentDescription(LocaleController.formatString(R.string.ModMusicPickCount, selected, draft.limit()));
        back.setContentDescription(getString(review ? R.string.Edit : R.string.Cancel));
        advance.setText(getString(review ? R.string.Next : R.string.ModMusicPickReview));
        advance.setEnabled(selected != 0);
        advance.setAlpha(1f);
        skin.update(advance);
        emptyCard.setVisibility(rows.isEmpty() ? VISIBLE : GONE);
    }

    private void display(List<Track> shown) {
        rows = shown;
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        updateBar();
    }

    private void next() {
        if (!ready() || draft.count() == 0) return;
        if (review) {
            List<Track> selected = draft.snapshot();
            dismiss();
            submit.accept(selected);
            return;
        }
        first = list.getFirstVisiblePosition();
        offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
        restoreSearch = search.hasFocus();
        AndroidUtilities.hideKeyboard(search);
        search.setVisibility(GONE);
        review = true;
        display(draft.snapshot());
    }

    private void goBack() {
        if (!ready()) return;
        if (!review) {
            cancel();
            return;
        }
        review = false;
        search.setVisibility(VISIBLE);
        display(draft.matches(search.getText().toString()));
        list.setSelectionFromTop(first, offset);
        if (restoreSearch) search.requestFocus();
    }

    @Override public void onBackPressed() {
        goBack();
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Track getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Choice row = recycled instanceof Choice old ? old : new Choice();
            row.bind(getItem(position));
            return row;
        }
    }

    private final class Choice extends LinearLayout {
        final TextView number, title, artist, durationChip, sourceChip;
        final MusicMetaRow metaRow;
        Track item;
        List<Track> source;
        private int lastOrder;

        Choice() {
            super(MusicTrackPicker.this.getContext());
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(64));
            setPadding(dp(22), dp(12), dp(22), dp(12));
            setFocusable(true);
            skin.bind(this, (v, p) -> v.setBackground(new InsetDrawable(
                    elevatedCard(14, p, v.isActivated(), true), dp(12), dp(3), dp(12), dp(3))));

            number = skin.bind(styledSingle(getContext(), 13.5f, true), (v, p) -> {
                boolean active = v.isActivated();
                boolean dark = isDark(p.surface());
                if (active) {
                    int fill = p.accentFill();
                    int glow = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), p.surface(), 3.0);
                    GradientDrawable halo = new GradientDrawable();
                    halo.setShape(GradientDrawable.OVAL);
                    halo.setColor(ColorUtils.setAlphaComponent(glow, dark ? 84 : 60));
                    GradientDrawable disc = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{ColorUtils.blendARGB(fill, Color.WHITE, 0.16f),
                                    ColorUtils.blendARGB(fill, Color.BLACK, 0.08f)});
                    disc.setShape(GradientDrawable.OVAL);
                    disc.setStroke(Math.max(1, dp(0.85f)), ColorUtils.setAlphaComponent(p.onAccent(), 0x52));
                    LayerDrawable layered = new LayerDrawable(new Drawable[]{halo, disc});
                    int inset = dp(3);
                    layered.setLayerInset(1, inset, inset, inset, inset);
                    v.setBackground(layered);
                    v.setTextColor(p.onAccent());
                } else {
                    GradientDrawable ring = new GradientDrawable();
                    ring.setShape(GradientDrawable.OVAL);
                    ring.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 10 : 6));
                    ring.setStroke(Math.max(1, dp(1.5f)),
                            ColorUtils.setAlphaComponent(p.surfaceSecondary(), dark ? 124 : 98));
                    LayerDrawable layered = new LayerDrawable(new Drawable[]{ring});
                    int inset = dp(3);
                    layered.setLayerInset(0, inset, inset, inset, inset);
                    v.setBackground(layered);
                    v.setTextColor(p.surfaceSecondary());
                }
            });
            number.setFontFeatureSettings("tnum");
            number.setGravity(Gravity.CENTER);
            number.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(number, LayoutHelper.createLinear(38, 38,
                    LocaleController.isRTL ? 10 : 0, 0, LocaleController.isRTL ? 0 : 10, 0));

            LinearLayout labels = new LinearLayout(getContext());
            labels.setOrientation(VERTICAL);
            labels.setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);

            title = new TextView(getContext());
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setLetterSpacing(-0.01f);
            title.setIncludeFontPadding(false);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            skin.bind(title, (v, p) -> {
                if (v.isActivated()) {
                    v.setTextColor(CustomUiDrawHelper.readableText(p.surfaceAccent(), cardFill(p, true)));
                } else {
                    v.setTextColor(p.surfaceText());
                }
            });
            labels.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            metaRow = new MusicMetaRow(getContext(), LocaleController.isRTL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            artist = styledSingle(getContext(), 12.5f, false);
            artist.setLetterSpacing(0.01f);
            artist.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            artist.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            skin.bind(artist, (v, p) -> v.setTextColor(
                    CustomUiDrawHelper.readableText(p.surfaceSecondary(), cardFill(p, Choice.this.isActivated()))));
            metaRow.addPart(artist, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 6, 0));

            durationChip = styledSingle(getContext(), 11f, true);
            durationChip.setFontFeatureSettings("tnum");
            durationChip.setPadding(dp(7), dp(2), dp(7), dp(2));
            durationChip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            skin.bind(durationChip, (v, p) -> styleChip(v, p, false, cardFill(p, Choice.this.isActivated())));
            metaRow.addPart(durationChip, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 0, 0, 4, 0));

            sourceChip = styledSingle(getContext(), 11f, true);
            sourceChip.setPadding(dp(7), dp(2), dp(7), dp(2));
            sourceChip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            skin.bind(sourceChip, (v, p) -> styleChip(v, p, v.isActivated(), cardFill(p, Choice.this.isActivated())));
            metaRow.addPart(sourceChip, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));

            labels.addView(metaRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 5, 0, 0));
            addView(labels, LocaleController.isRTL ? 0 : -1, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));

            setOnClickListener(v -> {
                if (review || source != rows || !ready()) return;
                MusicTrackSelection.Change change = draft.toggle(item);
                if (change == MusicTrackSelection.Change.LIMIT) {
                    Toast.makeText(getContext(), getString(R.string.ModMusicPlaylistTrackLimit), Toast.LENGTH_SHORT).show();
                    return;
                }
                CustomUiDrawHelper.performHaptic(v, false);
                updateBar();
                for (int i = 0; i < list.getChildCount(); i++) {
                    if (list.getChildAt(i) instanceof Choice row) row.updateNumber(row == this);
                }
            });
            ModActionKeys.bind(this);
        }

        @Override public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (isEnabled() && isClickable()) {
                PressMotion.update(this, pressed);
            }
        }

        @Override protected void onDetachedFromWindow() {
            number.animate().cancel();
            number.setScaleX(1f);
            number.setScaleY(1f);
            super.onDetachedFromWindow();
        }

        void bind(Track track) {
            if (item != track || source != rows) {
                cancelPendingInputEvents();
                setPressed(false);
                number.animate().cancel();
                number.setScaleX(1f);
                number.setScaleY(1f);
            }
            item = track;
            source = rows;
            setClickable(!review);
            title.setText(track.title.isEmpty() ? getString(R.string.ModMusicTitle) : track.title);

            boolean hasArtist = !track.artist.isEmpty();
            artist.setVisibility(hasArtist ? VISIBLE : GONE);
            if (hasArtist) artist.setText(track.artist);

            boolean hasDuration = track.duration > 0;
            durationChip.setVisibility(hasDuration ? VISIBLE : GONE);
            if (hasDuration) durationChip.setText(formatDuration(track.duration));

            String src = sourceLabel(track.source);
            boolean hasSource = !src.isEmpty();
            sourceChip.setVisibility(hasSource ? VISIBLE : GONE);
            if (hasSource) {
                sourceChip.setText(src);
                sourceChip.setActivated(track.source == Shelf.BOTS);
                skin.update(sourceChip);
            }
            metaRow.setVisibility((hasArtist || hasDuration || hasSource) ? VISIBLE : GONE);
            lastOrder = draft.number(track);
            updateNumber(false);
        }

        void updateNumber(boolean animate) {
            int order = draft.number(item);
            boolean active = order != 0;
            int prevOrder = lastOrder;
            boolean changed = active != (prevOrder != 0);
            boolean reordered = !changed && active && order != prevOrder;
            lastOrder = order;
            number.setText(active ? Integer.toString(order) : "");
            number.setActivated(active);
            title.setActivated(active);
            setActivated(active);
            skin.update(number);
            skin.update(title);
            skin.update(artist);
            skin.update(durationChip);
            skin.update(sourceChip);
            skin.update(this);
            if (animate && (changed || reordered) && LumaMotion.canAnimateInteraction() && isAttachedToWindow()) {
                number.animate().cancel();
                float from = reordered ? 0.88f : (active ? 0.72f : 0.86f);
                number.setScaleX(from);
                number.setScaleY(from);
                number.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(reordered ? 160L : 220L)
                        .setInterpolator(CHECK_POP)
                        .start();
            }
            String label = MusicFolderActivity.queueLabel(item);
            setContentDescription(active ? order + ". " + label : label);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (!review) {
                info.setClassName("android.widget.CheckBox");
                info.setSelected(false);
                info.setCheckable(true);
                info.setChecked(draft.number(item) != 0);
            }
        }
    }
}

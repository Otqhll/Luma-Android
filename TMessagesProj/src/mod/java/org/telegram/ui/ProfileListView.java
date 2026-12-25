package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SettingsActionInk;

import java.util.ArrayList;

/** Compact alternative to the carousel. Never show phone numbers or handles in this overview. */
final class ProfileListView extends ScrollView {
    private static final OvershootInterpolator RELEASE_INTERPOLATOR = new OvershootInterpolator(1.6f);
    private static final float[] SHEEN_STOPS = {0f, 0.5f, 1f};
    private static final float[] CROWN_STOPS = {0f, 0.5f, 1f};
    private static final float[] RIM_STOPS = {0f, 0.45f, 1f};
    private static final int TIER_LIGHT = 0;
    private static final int TIER_DARK = 1;
    private static final int TIER_OLED = 2;

    private final LinearLayout rows;
    private final Utilities.Callback<Integer> select;
    private final LumaScreenPalette.Bindings skin;
    private final SharedPreferences.OnSharedPreferenceChangeListener privacy = (prefs, key) -> {
        if (ModPrivacy.affectsPrivacy(key)) reload();
    };

    ProfileListView(Context context, LumaScreenPalette.Bindings skin, Utilities.Callback<Integer> select) {
        super(context);
        this.skin = skin;
        this.select = select;
        setClipToPadding(false);
        setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        rows = new LinearLayout(context);
        rows.setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipToPadding(false);
        rows.setClipChildren(false);
        rows.setPadding(dp(16), dp(8), dp(16), dp(8));
        addView(rows, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MessagesController.getGlobalMainSettings().registerOnSharedPreferenceChangeListener(privacy);
        reload();
    }

    @Override
    protected void onDetachedFromWindow() {
        MessagesController.getGlobalMainSettings().unregisterOnSharedPreferenceChangeListener(privacy);
        super.onDetachedFromWindow();
    }

    void reload() {
        View focused = rows.getFocusedChild();
        // Keep only keyboard focus, never copy the previous row's name or hidden account data.
        Object focusedAccount = focused != null ? focused.getTag() : null;
        rows.removeAllViews();
        ArrayList<Integer> visible = new ArrayList<>();
        ModPrivacy.collectVisibleAccountNumbers(visible);
        for (int account : visible) {
            TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            if (user != null) addProfile(account, user);
        }
        // Give the actual visible rows a common outer contour. Missing users do not leave a gap.
        for (int i = 0, count = rows.getChildCount(); i < count; i++) {
            View row = rows.getChildAt(i);
            final boolean first = i == 0, last = i == count - 1, current = row.isSelected();
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            lp.topMargin = dp(first ? 0 : 2);
            lp.bottomMargin = dp(last ? 0 : 2);
            row.setLayoutParams(lp);
            skin.bind(row, (v, p) -> {
                int top = dp(first ? 20 : 6), bottom = dp(last ? 20 : 6);
                int tier = surfaceTier(p.surface());
                boolean dark = tier != TIER_LIGHT;
                int base = rowFill(p, current);
                int primaryInk = CustomUiDrawHelper.readableText(p.surfaceText(), base);
                int secondaryInk = current ? rowAccent(p, true) : p.surfaceSecondary();
                int fill = frostedFill(base, primaryInk, secondaryInk, dark);
                RowSurfaceDrawable card = new RowSurfaceDrawable(top, bottom, fill, p.rawAccent(), current, first, tier);
                Drawable ripple = Theme.createSimpleSelectorRoundRectDrawable(
                        top, top, bottom, bottom, Color.TRANSPARENT, p.selector(), Color.WHITE);
                v.setBackground(new LayerDrawable(new Drawable[]{card, ripple}));
                v.setPadding(dp(14), dp(11), dp(16), dp(11));
            });
            if (focusedAccount instanceof Integer && focusedAccount.equals(row.getTag())) row.requestFocus();
        }
        if (rows.getChildCount() == 0) {
            TextView empty = new TextView(getContext());
            empty.setText(getString(R.string.AccountGalleryEmpty));
            empty.setTextSize(15);
            empty.setLetterSpacing(0.005f);
            empty.setGravity(Gravity.CENTER);
            empty.setMinimumHeight(dp(88));
            skin.bind(empty, (v, p) -> {
                int tier = surfaceTier(p.surface());
                int secondaryInk = CustomUiDrawHelper.readableText(p.surfaceSecondary(), p.surface());
                int fill = frostedFill(p.surface(), secondaryInk, secondaryInk, tier != TIER_LIGHT);
                v.setTextColor(secondaryInk);
                v.setBackground(new RowSurfaceDrawable(dp(20), dp(20), fill, p.rawAccent(), false, true, tier));
                v.setPadding(dp(16), dp(12), dp(16), dp(12));
            });
            rows.addView(empty, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    private static int surfaceTier(int surface) {
        double lum = ColorUtils.calculateLuminance(surface | 0xff000000);
        return lum <= 0.012 ? TIER_OLED : lum <= 0.18 ? TIER_DARK : TIER_LIGHT;
    }

    private static int rowFill(LumaScreenPalette p, boolean current) {
        if (!current) return p.surface();
        return ColorUtils.blendARGB(p.surface(), p.rawAccent(), surfaceTier(p.surface()) != TIER_LIGHT ? 0.12f : 0.08f);
    }

    private static int frostedFill(int base, int primaryInk, int secondaryInk, boolean dark) {
        int transparency = dark ? 16 : 12;
        float primaryOpacity = SettingsActionInk.cardOpacity(base, primaryInk, transparency);
        float secondaryOpacity = SettingsActionInk.cardOpacity(base, secondaryInk, transparency);
        int alpha = Math.max(0, Math.min(255, Math.round(Math.max(primaryOpacity, secondaryOpacity) * 255f)));
        return ColorUtils.setAlphaComponent(base, alpha);
    }

    private static int rowAccent(LumaScreenPalette p, boolean current) {
        return CustomUiDrawHelper.readableText(p.rawAccent(), rowFill(p, current));
    }

    private void addProfile(int account, TLRPC.User user) {
        boolean current = account == UserConfig.selectedAccount;
        Context context = getContext();
        LinearLayout row = new LinearLayout(context) {
            private boolean usingCustomBounce;

            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }

            @Override
            public void setPressed(boolean pressed) {
                if (isPressed() == pressed) {
                    super.setPressed(pressed);
                    return;
                }
                super.setPressed(pressed);
                if (CustomUiConfig.isCustomMode()) {
                    usingCustomBounce = true;
                    CustomUiDrawHelper.applyPressBounce(this, pressed);
                } else {
                    if (usingCustomBounce) {
                        usingCustomBounce = false;
                        CustomUiDrawHelper.applyPressBounce(this, false);
                    }
                    animate().cancel();
                    if (pressed) {
                        animate().scaleX(0.98f).scaleY(0.98f)
                                .setDuration(85)
                                .setInterpolator(CubicBezierInterpolator.EASE_OUT)
                                .start();
                    } else {
                        animate().scaleX(1f).scaleY(1f)
                                .setDuration(185)
                                .setInterpolator(RELEASE_INTERPOLATOR)
                                .start();
                    }
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                animate().cancel();
                if (usingCustomBounce) {
                    usingCustomBounce = false;
                    CustomUiDrawHelper.applyPressBounce(this, false);
                }
                setScaleX(1f);
                setScaleY(1f);
                super.onDetachedFromWindow();
            }
        };
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(70));
        row.setTag(account);
        // Keep a single combined description on the account button.
        row.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);

        FrameLayout avatarFrame = new FrameLayout(context);
        avatarFrame.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        BackupImageView avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(23));
        avatar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ModPrivacy.bindAvatar(avatar, new AvatarDrawable(), account, user);
        avatarFrame.addView(avatar, LayoutHelper.createFrame(46, 46, Gravity.CENTER));
        skin.bind(avatarFrame, (v, p) -> {
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            if (current) {
                ring.setStroke(Math.max(1, dp(1.75f)), ColorUtils.setAlphaComponent(p.accentFill(), 220));
            } else {
                int tier = surfaceTier(p.surface());
                ring.setStroke(Math.max(1, dp(0.75f)),
                        ColorUtils.setAlphaComponent(tier != TIER_LIGHT ? Color.WHITE : Color.BLACK,
                                tier == TIER_OLED ? 26 : tier == TIER_DARK ? 30 : 18));
            }
            v.setBackground(ring);
        });
        row.addView(avatarFrame, LayoutHelper.createLinear(52, 52));

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView name = new TextView(context);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextSize(16);
        name.setLetterSpacing(-0.01f);
        name.setTypeface(AndroidUtilities.bold());
        skin.bind(name, (v, p) -> v.setTextColor(CustomUiDrawHelper.readableText(p.surfaceText(), rowFill(p, current))));
        name.setText(ModPrivacy.getProfileName(account, user));
        labels.addView(name);
        TextView detail = new TextView(context);
        detail.setTextSize(12.5f);
        detail.setLetterSpacing(0.005f);
        skin.bind(detail, (v, p) -> v.setTextColor(current ? rowAccent(p, true) : p.surfaceSecondary()));
        detail.setText(getString(current ? R.string.AccountGalleryActive : R.string.AccountGallerySwitch));
        labels.addView(detail, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        row.addView(labels, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 12, 0, 12, 0));

        ImageView action = new ImageView(context);
        action.setImageResource(current ? R.drawable.msg_check_s : R.drawable.msg_arrowright);
        if (!current && LocaleController.isRTL) action.setScaleX(-1);
        action.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        action.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        action.setPadding(dp(current ? 5 : 6), dp(current ? 5 : 6), dp(current ? 5 : 6), dp(current ? 5 : 6));
        skin.bind(action, (v, p) -> {
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            if (current) {
                badge.setColor(p.accentFill());
                badge.setStroke(Math.max(1, dp(0.75f)), ColorUtils.setAlphaComponent(Color.WHITE, 64));
                v.setBackground(badge);
                v.setColorFilter(p.onAccent());
            } else {
                boolean dark = surfaceTier(p.surface()) != TIER_LIGHT;
                badge.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 18 : 12));
                v.setBackground(badge);
                v.setColorFilter(p.surfaceSecondary());
            }
        });
        row.addView(action, LayoutHelper.createLinear(30, 30));
        row.setFocusable(true);
        row.setSelected(current);
        row.setContentDescription(name.getText() + ", " + detail.getText());
        row.setOnClickListener(v -> select.run(account));
        rows.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    /** Zero-allocation rounded surface with balanced specular sheen, crown glint, and directional rim. */
    private static final class RowSurfaceDrawable extends Drawable {
        private final int baseFillAlpha;
        private final float topRadius;
        private final float strokeWidth;
        private final float strokeInset;
        private final float glintHeight;
        private final boolean showCrown;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint crownPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path fillPath = new Path();
        private final Path rimPath = new Path();
        private final RectF boundsRect = new RectF();
        private final RectF rimRect = new RectF();
        private final RectF crownRect = new RectF();
        private final float[] radii = new float[8];
        private final float[] rimRadii = new float[8];
        private final Matrix shaderMatrix = new Matrix();
        private final Matrix crownMatrix = new Matrix();
        private final LinearGradient sheenShader;
        private final LinearGradient crownShader;
        private final LinearGradient rimShader;
        private float cachedL = Float.NaN, cachedT = Float.NaN, cachedW = Float.NaN, cachedH = Float.NaN;

        RowSurfaceDrawable(float topRadius, float bottomRadius, int fillColor, int accentColor,
                           boolean current, boolean first, int tier) {
            final boolean oled = tier == TIER_OLED;
            final boolean dark = tier != TIER_LIGHT;
            baseFillAlpha = Color.alpha(fillColor);
            this.topRadius = topRadius;
            strokeWidth = Math.max(1f, dpf2(current ? 0.95f : 0.65f));
            strokeInset = strokeWidth * 0.5f;
            glintHeight = Math.max(1f, dpf2(0.95f));
            showCrown = current || first;
            radii[0] = radii[1] = radii[2] = radii[3] = topRadius;
            radii[4] = radii[5] = radii[6] = radii[7] = bottomRadius;
            float rt = Math.max(0f, topRadius - strokeInset);
            float rb = Math.max(0f, bottomRadius - strokeInset);
            rimRadii[0] = rimRadii[1] = rimRadii[2] = rimRadii[3] = rt;
            rimRadii[4] = rimRadii[5] = rimRadii[6] = rimRadii[7] = rb;

            fillPaint.setColor(fillColor);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokeWidth);

            int[] sheenColors = {
                    ColorUtils.setAlphaComponent(Color.WHITE, current
                            ? (oled ? 22 : dark ? 26 : 44)
                            : (oled ? 14 : dark ? 16 : 32)),
                    ColorUtils.setAlphaComponent(Color.WHITE, oled ? 4 : dark ? 6 : 11),
                    0x00FFFFFF
            };
            sheenShader = new LinearGradient(0f, 0f, 0f, 0.44f, sheenColors, SHEEN_STOPS, Shader.TileMode.CLAMP);
            sheenPaint.setShader(sheenShader);

            if (showCrown) {
                int crownPeak = current
                        ? (oled ? 62 : dark ? 72 : 120)
                        : (oled ? 32 : dark ? 38 : 72);
                crownShader = new LinearGradient(0f, 0f, 1f, 0f,
                        new int[]{0x00FFFFFF, ColorUtils.setAlphaComponent(Color.WHITE, crownPeak), 0x00FFFFFF},
                        CROWN_STOPS, Shader.TileMode.CLAMP);
                crownPaint.setShader(crownShader);
            } else {
                crownShader = null;
            }

            int[] rimColors = current
                    ? new int[]{
                            ColorUtils.setAlphaComponent(accentColor, oled ? 132 : dark ? 140 : 122),
                            ColorUtils.setAlphaComponent(accentColor, oled ? 60 : dark ? 68 : 54),
                            ColorUtils.setAlphaComponent(accentColor, oled ? 84 : dark ? 92 : 74)
                    }
                    : new int[]{
                            ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, oled ? 34 : dark ? 40 : 26),
                            ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, oled ? 14 : dark ? 16 : 12),
                            ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, oled ? 22 : dark ? 24 : 18)
                    };
            rimShader = new LinearGradient(0f, 0f, 0f, 1f, rimColors, RIM_STOPS, Shader.TileMode.CLAMP);
            rimPaint.setShader(rimShader);
        }

        private void updateBoundsIfNeeded(Rect b) {
            final float w = b.width();
            final float h = b.height();
            if (b.left == cachedL && b.top == cachedT && w == cachedW && h == cachedH) return;
            cachedL = b.left;
            cachedT = b.top;
            cachedW = w;
            cachedH = h;
            boundsRect.set(b);
            fillPath.rewind();
            fillPath.addRoundRect(boundsRect, radii, Path.Direction.CW);
            rimRect.set(boundsRect);
            rimRect.inset(strokeInset, strokeInset);
            rimPath.rewind();
            rimPath.addRoundRect(rimRect, rimRadii, Path.Direction.CW);
            shaderMatrix.setScale(w, h);
            shaderMatrix.postTranslate(b.left, b.top);
            sheenShader.setLocalMatrix(shaderMatrix);
            rimShader.setLocalMatrix(shaderMatrix);
            if (showCrown && crownShader != null) {
                float crownW = Math.min(w * 0.56f, Math.max(0f, w - topRadius * 2f));
                float crownL = boundsRect.centerX() - crownW * 0.5f;
                float crownTop = boundsRect.top + strokeInset + dpf2(0.55f);
                crownRect.set(crownL, crownTop, crownL + crownW, crownTop + glintHeight);
                crownMatrix.setScale(Math.max(1f, crownW), 1f);
                crownMatrix.postTranslate(crownL, crownTop);
                crownShader.setLocalMatrix(crownMatrix);
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            updateBoundsIfNeeded(b);
            canvas.drawPath(fillPath, fillPaint);
            if (CustomUiConfig.isEffectiveGlassSheen()) {
                canvas.drawPath(fillPath, sheenPaint);
                if (showCrown && crownRect.width() > dpf2(8f)) {
                    float r = glintHeight * 0.5f;
                    canvas.drawRoundRect(crownRect, r, r, crownPaint);
                }
            }
            canvas.drawPath(rimPath, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha((baseFillAlpha * alpha + 127) / 255);
            sheenPaint.setAlpha(alpha);
            crownPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            sheenPaint.setColorFilter(colorFilter);
            crownPaint.setColorFilter(colorFilter);
            rimPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}

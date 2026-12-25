package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.UserCell;

/** Enlarged typography and surface polish for the main contacts directory. Keep binding, semantics and RTL in UserCell. */
public final class LumaContactsUserCell extends UserCell {
    private static final int NAME_DP = 15, STATUS_DP = 13;
    private static final int DEFAULT_HEIGHT_DP = 58;
    private static final int EMERALD_ONLINE = 0xFF22C55E;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF avatarRect = new RectF();

    private int nameDp = NAME_DP, statusDp = STATUS_DP;
    private int largeHeight;
    private float rowDensity;
    private boolean isOnline;
    private boolean rowChecked;
    private int cachedSurface;
    private boolean cachedDark;

    public LumaContactsUserCell(Context context) {
        super(context, 58, 1, false);
        setCallCellStyle(58);
        ringPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    private void refreshOnlineState() {
        boolean next = false;
        Object obj = getCurrentObject();
        if (obj instanceof TLRPC.User) {
            TLRPC.User user = (TLRPC.User) obj;
            int account = UserConfig.selectedAccount;
            next = !user.bot && !user.deleted
                    && ((user.status != null && user.status.expires > ConnectionsManager.getInstance(account).getCurrentTime())
                    || MessagesController.getInstance(account).onlinePrivacy.containsKey(user.id));
        }
        if (isOnline != next) {
            isOnline = next;
            invalidate();
        }
    }

    @Override
    public void setData(Object object, TLRPC.EncryptedChat ec, CharSequence name, CharSequence status, int resId, boolean divider) {
        if (object == null && name == null && status == null) {
            isOnline = false;
        }
        super.setData(object, ec, name, status, resId, divider);
        if (object != null) {
            refreshOnlineState();
        }
    }

    @Override
    public void update(int mask) {
        super.update(mask);
        refreshOnlineState();
    }

    @Override
    public void setChecked(boolean checked, boolean animated) {
        if (rowChecked != checked) {
            rowChecked = checked;
            invalidate();
        }
        super.setChecked(checked, animated);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final DisplayMetrics metrics = getResources().getDisplayMetrics();
        final int nameSize = ContactsRowTypography.largerDp(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, NAME_DP, metrics), metrics.density, NAME_DP);
        final int statusSize = ContactsRowTypography.largerDp(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, STATUS_DP, metrics), metrics.density, STATUS_DP);

        final FrameLayout.LayoutParams name = (FrameLayout.LayoutParams) nameTextView.getLayoutParams();
        final FrameLayout.LayoutParams status = (FrameLayout.LayoutParams) statusTextView.getLayoutParams();
        final FrameLayout.LayoutParams avatar = (FrameLayout.LayoutParams) avatarImageView.getLayoutParams();
        final boolean typographyChanged = nameSize != nameDp || statusSize != statusDp || rowDensity != metrics.density;
        if (typographyChanged) {
            rowDensity = metrics.density;
            nameDp = nameSize;
            statusDp = statusSize;
            nameTextView.setTextSize(nameDp);
            statusTextView.setTextSize(statusDp);
        }

        final int nameH = (nameDp > NAME_DP || statusDp > STATUS_DP) ? textHeight(nameTextView.getPaint()) : dp(20);
        final int statusH = (nameDp > NAME_DP || statusDp > STATUS_DP) ? textHeight(statusTextView.getPaint()) : dp(19);
        final int gap = dp(nameDp > NAME_DP ? 2 : 1.5f);
        final int blockH = nameH + gap + statusH;
        final int baseRowH = Math.max(dp(DEFAULT_HEIGHT_DP), super.getRowHeightPx());
        final int minRowH = (nameDp > NAME_DP || statusDp > STATUS_DP) ? Math.max(baseRowH, blockH + dp(14)) : baseRowH;
        final int targetNameTop = Math.max(dp(7), (minRowH - blockH) / 2);
        final int targetStatusTop = ContactsRowTypography.nextLineTop(targetNameTop, nameH, gap);
        final int targetRowH = ContactsRowTypography.rowHeight(baseRowH, targetStatusTop, statusH, dp(7));
        final int targetAvatarTop = Math.max(dp(6), (targetRowH - avatar.height) / 2);

        if (name.height != nameH || status.height != statusH || name.topMargin != targetNameTop
                || status.topMargin != targetStatusTop || avatar.topMargin != targetAvatarTop
                || largeHeight != targetRowH) {
            name.height = nameH;
            name.topMargin = targetNameTop;
            status.height = statusH;
            status.topMargin = targetStatusTop;
            avatar.topMargin = targetAvatarTop;
            largeHeight = targetRowH;
        }

        super.onMeasure(widthSpec, heightSpec);
    }

    private static int textHeight(Paint paint) {
        final Paint.FontMetricsInt fm = paint.getFontMetricsInt();
        return Math.max(dp(20), fm.bottom - fm.top + dp(2));
    }

    @Override
    protected int getRowHeightPx() {
        return Math.max(dp(DEFAULT_HEIGHT_DP), Math.max(super.getRowHeightPx(), largeHeight));
    }

    private int resolveOnlineDotColor() {
        if (CustomUiConfig.isCustomMode()) {
            int style = CustomUiConfig.getOnlineDotStyle();
            if (style == CustomUiConfig.ONLINE_DOT_ACCENT) {
                return ColorUtils.setAlphaComponent(
                        CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_chats_onlineCircle, resourcesProvider)), 255);
            }
            if (style == CustomUiConfig.ONLINE_DOT_GLOW) {
                return EMERALD_ONLINE;
            }
        }
        return ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_chats_onlineCircle, resourcesProvider), 255);
    }

    private boolean shouldDrawRowSeparator() {
        if (needDivider) return false;
        ViewParent parent = getParent();
        if (!(parent instanceof RecyclerView)) return false;
        RecyclerView rv = (RecyclerView) parent;
        RecyclerView.Adapter<?> adapter = rv.getAdapter();
        if (!(adapter instanceof RecyclerListView.SectionsAdapter)) return false;
        int pos = rv.getChildAdapterPosition(this);
        if (pos == RecyclerView.NO_POSITION) return false;
        RecyclerListView.SectionsAdapter sections = (RecyclerListView.SectionsAdapter) adapter;
        int section = sections.getSectionForPosition(pos);
        if (section < 0 || section >= sections.getSectionCount()) return false;
        int inSection = sections.getPositionInSectionForPosition(pos);
        if (inSection < 0 || inSection + 1 >= sections.getCountForSection(section)) return false;
        return sections.getItemViewType(section, inSection + 1) == sections.getItemViewType(section, inSection);
    }

    private boolean isDarkSurface(int surface) {
        if (surface != cachedSurface) {
            cachedSurface = surface;
            cachedDark = ColorUtils.calculateLuminance(surface) < 0.4;
        }
        return cachedDark;
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        boolean drawn = super.drawChild(canvas, child, drawingTime);
        if (child == avatarImageView && child.getVisibility() == VISIBLE && child.getWidth() > 0 && child.getHeight() > 0) {
            float l = child.getX();
            float t = child.getY();
            float r = l + child.getWidth();
            float b = t + child.getHeight();
            float radius = Math.min(child.getWidth(), child.getHeight()) * 0.5f;
            ImageReceiver receiver = avatarImageView.getImageReceiver();
            if (receiver != null) {
                int[] radii = receiver.getRoundRadius();
                if (radii != null && radii.length > 0 && radii[0] > 0) {
                    radius = Math.min(radius, radii[0]);
                }
            }
            int surface = ColorUtils.setAlphaComponent(
                    Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider), 255);
            boolean dark = isDarkSurface(surface);
            boolean showOnlineRing = isOnline && !rowChecked;
            float strokeW = dpf2(showOnlineRing ? 1.0f : 0.65f);
            float pad = dpf2(showOnlineRing ? 1.15f : 0.45f) + strokeW * 0.5f;
            avatarRect.set(l - pad, t - pad, r + pad, b + pad);
            ringPaint.setStrokeWidth(strokeW);
            if (showOnlineRing) {
                ringPaint.setColor(ColorUtils.setAlphaComponent(resolveOnlineDotColor(), dark ? 110 : 92));
            } else {
                ringPaint.setColor(dark ? 0x26FFFFFF : 0x18000000);
            }
            float sx = child.getScaleX();
            float sy = child.getScaleY();
            if (sx != 1f || sy != 1f) {
                canvas.save();
                canvas.scale(sx, sy, avatarRect.centerX(), avatarRect.centerY());
                canvas.drawRoundRect(avatarRect, radius + pad, radius + pad, ringPaint);
                canvas.restore();
            } else {
                canvas.drawRoundRect(avatarRect, radius + pad, radius + pad, ringPaint);
            }
        }
        return drawn;
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        int surface = ColorUtils.setAlphaComponent(
                Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider), 255);
        boolean dark = isDarkSurface(surface);

        if (shouldDrawRowSeparator()) {
            float strokeW = Math.max(1f, dpf2(0.55f));
            float y = getHeight() - strokeW * 0.5f;
            int dividerColor = Theme.getColor(Theme.key_divider, resourcesProvider);
            int maxAlpha = dark ? 38 : 28;
            int alpha = Color.alpha(dividerColor);
            dividerPaint.setColor(ColorUtils.setAlphaComponent(dividerColor, alpha > 0 ? Math.min(alpha, maxAlpha) : maxAlpha));
            dividerPaint.setStrokeWidth(strokeW);
            float startX;
            float endX;
            if (LocaleController.isRTL) {
                startX = dp(16);
                endX = nameTextView.getRight() > 0 ? nameTextView.getRight() : getWidth() - dp(72);
            } else {
                startX = nameTextView.getLeft() > 0 ? nameTextView.getLeft() : dp(72);
                endX = getWidth() - dp(16);
            }
            if (endX > startX) {
                canvas.drawLine(startX, y, endX, y, dividerPaint);
            }
        }

        if (isOnline && !rowChecked && avatarImageView.getVisibility() == VISIBLE
                && avatarImageView.getWidth() > 0 && avatarImageView.getHeight() > 0) {
            float inset = dpf2(5.2f);
            float cx = LocaleController.isRTL
                    ? avatarImageView.getX() + inset
                    : avatarImageView.getX() + avatarImageView.getWidth() - inset;
            float cy = avatarImageView.getY() + avatarImageView.getHeight() - inset;
            float dotR = dpf2(4.1f);
            float cutoutR = dotR + dpf2(1.75f);
            int dotColor = resolveOnlineDotColor();

            if (CustomUiConfig.isCustomMode() && CustomUiConfig.getOnlineDotStyle() != CustomUiConfig.ONLINE_DOT_NATIVE) {
                dotPaint.setColor(ColorUtils.setAlphaComponent(dotColor, dark ? 64 : 46));
                canvas.drawCircle(cx, cy, dotR + dpf2(3.15f), dotPaint);
            }
            dotPaint.setColor(surface);
            canvas.drawCircle(cx, cy, cutoutR, dotPaint);
            dotPaint.setColor(dotColor);
            canvas.drawCircle(cx, cy, dotR, dotPaint);
        }
    }
}

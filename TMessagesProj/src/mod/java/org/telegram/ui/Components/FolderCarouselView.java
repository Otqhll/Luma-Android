package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import org.telegram.lumamotion.LumaMotion;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.utils.glass.source.GlassSourceRenderNode;

import java.util.ArrayList;

/** Theme-aware folder rail with hardware backdrop, compact mode, touch and keyboard navigation. */
public class FolderCarouselView extends View {

    public static final int ACTION_SELECT_FILTER = 0;
    public static final int ACTION_OPEN_ARCHIVE = 1;
    public static final int ACTION_OPEN_SETUP = 2;
    public static final int ACTION_OPEN_MUSIC = 3;

    private static final int EXPANDED_HEIGHT_DP = 104;
    private static final int COMPACT_HEIGHT_DP = 46;
    private static final int CAPTION_FLOOR_ALPHA = 214;

    public interface Delegate {
        void onCardSelected(int actionType, int filterId);
        void onManageFoldersRequested();
        default void onCarouselScroll(float normalizedPosition, float delta) {
        }
        default void onCarouselHeightChanged() {
        }
    }

    /** One cached text run per card slot. A swipe moves the slot without resizing it. */
    private static final class Label {
        private CharSequence source, fitted;
        private int width;
        private float advance;

        void draw(Canvas canvas, CharSequence text, float start, float end, float baseline, TextPaint paint) {
            if (TextUtils.isEmpty(text) || end <= start) return;
            int room = (int) (end - start + 0.001f);
            if (source != text || width != room) fit(text, room, paint);
            if (fitted != null) {
                canvas.drawText(fitted, 0, fitted.length(), LocaleController.isRTL ? end - advance : start, baseline, paint);
            }
        }

        private void fit(CharSequence text, int room, TextPaint paint) {
            source = text;
            width = room;
            float budget = room;
            // Cutting joined letters can change their shaped width, notably in Arabic.
            for (int attempt = 0; attempt < 3 && budget > 0; attempt++) {
                CharSequence label = TextUtils.ellipsize(text, paint, budget, TextUtils.TruncateAt.END);
                if (TextUtils.isEmpty(label)) break;
                advance = paint.measureText(label, 0, label.length());
                if (advance <= width) {
                    fitted = label;
                    return;
                }
                budget -= Math.max(paint.getTextSize() * 0.75f, advance - width + 1);
            }
            advance = paint.measureText("…");
            fitted = advance <= width ? "…" : null;
        }
    }

    private static class CardItem {
        int actionType;
        int filterId;
        String title;
        String subtitle;
        int iconRes;
        int accentColor;
        Drawable cachedIcon;
        int unreadCount;
        int chatCount;
        final Label expandedTitle = new Label(), compactTitle = new Label(), detail = new Label();
        String measuredTitle, counter;
        int measuredUnread, measuredVersion;
        float titleWidth, counterWidth;
        int counterFill, preferredInk, counterInk;
        LinearGradient glassRamp;
        int rampSurface, rampTop;
        PorterDuffColorFilter iconFilter;
        int iconFilterColor;
        int detailBase, detailTheme, readableDetail;
        final ArrayList<ImageReceiver> avatars = new ArrayList<>(3);
        final RectF touchBounds = new RectF();
    }

    private final int currentAccount;
    private final Delegate delegate;
    private final ArrayList<CardItem> cards = new ArrayList<>();
    private boolean attached;
    // Hit order matches the last paint order, including perspectives and partially visible neighbours.
    private final ArrayList<CardItem> drawnCards = new ArrayList<>(8);
    private CardItem pressedCard;
    private CardItem feedbackCard; // Includes the short release fade, but never a drag or a new collection.
    private boolean pressedCollapseHandle;

    @Nullable
    private GlassSourceRenderNode frostedGlassSource;
    @Nullable
    private ViewGroup glassBlurRootView;
    private final PointF blurOffsetPoint = new PointF();

    private float scrollPosition = 0f;
    private float scrollVelocity = 0f;
    private int selectedIndex = 0;
    private SpringAnimation snapAnimator;
    private static final float SNAP_SCALE = 1000f;

    // Browsing is not a folder switch: only a confirmed card runs the existing delegate.
    private int previewIndex = -1;
    private CardItem pendingCard;
    private int pendingKey;
    private int pendingDevice;
    private long pendingDownTime;
    private final Paint keyboardRing = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Interactive fold-to-pill morph state (0 = expanded 3D carousel, 1 = sleek compact glass pill)
    private boolean compactMode = false;
    private float morphProgress = 0f;
    private ValueAnimator morphAnimator;

    // Scroll-driven 3D fold-away state (0 = visible, 1 = tucked away while scrolling chats)
    private boolean scrollHidden = false;
    private float scrollHideProgress = 0f;
    private ValueAnimator scrollHideAnimator;

    // Interactive touch glow feedback
    private boolean touchActive = false;
    private float touchPointX;
    private float touchPointY;
    private float touchGlowProgress = 0f;
    private ValueAnimator touchGlowAnimator;
    private final float[] touchInCard = new float[2];
    private final Matrix glowMatrix = new Matrix();
    private RadialGradient touchSpot;

    private VelocityTracker velocityTracker;
    private final int touchSlop;
    private float downX;
    private float downY;
    private float lastTouchX;
    private int dragAxis = 0; // 0 = undecided, 1 = horizontal, 2 = vertical
    private float dragStartMorph = 0f;
    private boolean longPressTriggered;
    private final Runnable longPressRunnable;

    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glassRampMatrix = new Matrix();
    private final Matrix sheenMatrix = new Matrix();
    private final Matrix bevelMatrix = new Matrix();
    private LinearGradient sheenGradient;
    private LinearGradient sheenCrownGradient;
    private LinearGradient selectedRimGradient;
    private LinearGradient idleRimGradient;
    private boolean selectedRimDark;
    private boolean idleRimDark;
    private int selectedRimAccent;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenCrownPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeLipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient badgeLipGradient;
    private final Paint innerGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient innerGlowGradient;
    private int innerGlowAccent;
    private boolean innerGlowValid;
    private final Paint avatarRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean markPaletteValid, lowMarkContrast;
    private int markAccent, markBase, markOutline;
    private boolean indicatorPaletteValid;
    private int indicatorSurface, indicatorThemeInk, indicatorActiveInk, indicatorQuietInk;
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int textVersion;
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subtitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint badgeTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final RectF cardRect = new RectF();
    private final RectF badgeRect = new RectF();
    private final RectF pillTouchRect = new RectF();
    private final RectF collapseHandleRect = new RectF();
    private final Path cardClipPath = new Path();
    private final Path chevronPath = new Path();
    private final FolderProjection projection = new FolderProjection();
    private final Matrix railTouchTransform = new Matrix(), cardTouchTransform = new Matrix();

    public FolderCarouselView(Context context, int currentAccount, Delegate delegate) {
        super(context);
        this.currentAccount = currentAccount;
        this.delegate = delegate;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        keyboardRing.setStyle(Paint.Style.STROKE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setDefaultFocusHighlightEnabled(false);
        borderPaint.setStyle(Paint.Style.STROKE);
        badgeLipPaint.setStyle(Paint.Style.STROKE);
        badgeLipPaint.setColor(Color.WHITE);
        badgeLipGradient = new LinearGradient(0f, 0f, 0f, 0.50f,
                new int[]{0xFFFFFFFF, 0x4CFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP);
        badgeLipPaint.setShader(badgeLipGradient);
        innerGlowPaint.setStyle(Paint.Style.FILL);
        innerHaloPaint.setStyle(Paint.Style.STROKE);
        iconRingPaint.setStyle(Paint.Style.STROKE);
        iconRingPaint.setStrokeWidth(dpf2(0.85f));

        titlePaint.setTypeface(AndroidUtilities.bold());
        badgeTextPaint.setTypeface(AndroidUtilities.bold());
        updateTextSizes();

        avatarRingPaint.setStyle(Paint.Style.STROKE);
        avatarRingPaint.setStrokeWidth(dpf2(1.4f));

        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
        chevronPaint.setStrokeWidth(dpf2(1.7f));

        longPressRunnable = () -> {
            if (dragAxis == 0 && touchActive && controlsAvailable() && pressedCard != null) {
                longPressTriggered = true;
                try {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                } catch (Exception ignored) {
                }
                delegate.onManageFoldersRequested();
            }
        };
    }

    private float textSize(float sp, int limitDp) {
        return Math.min(dp(limitDp), TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                getResources().getDisplayMetrics()));
    }

    private void updateTextSizes() {
        // Fit the fixed-height glass pill without ignoring the user's preferred font scale.
        textVersion++;
        titlePaint.setTextSize(textSize(15f, 20));
        subtitlePaint.setTextSize(textSize(11.5f, 15));
        badgeTextPaint.setTextSize(textSize(11f, 14));
    }

    private void measureCard(CardItem item) {
        boolean changed = item.measuredVersion != textVersion;
        if (changed) {
            item.expandedTitle.source = item.compactTitle.source = item.detail.source = null;
            item.measuredVersion = textVersion;
        }
        if (changed || item.measuredTitle != item.title) {
            item.measuredTitle = item.title;
            item.titleWidth = item.title == null ? 0f : titlePaint.measureText(item.title);
        }
        if (changed || item.measuredUnread != item.unreadCount) {
            item.measuredUnread = item.unreadCount;
            item.counter = item.unreadCount <= 0 ? null : item.unreadCount > 999 ? "999+" : String.valueOf(item.unreadCount);
            item.counterWidth = item.counter == null ? 0f : badgeTextPaint.measureText(item.counter);
        }
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateTextSizes();
        invalidate();
    }

    public void setFrostedGlassSource(@Nullable GlassSourceRenderNode source, @Nullable ViewGroup rootView) {
        this.frostedGlassSource = source;
        this.glassBlurRootView = rootView;
        invalidate();
    }

    public boolean isCompactMode() {
        return compactMode;
    }

    public void setCompactMode(boolean compact, boolean animated) {
        pendingCard = null;
        this.compactMode = compact;
        if (morphAnimator != null) {
            morphAnimator.cancel();
        }
        float target = compact ? 1f : 0f;
        if (animated) {
            float distance = Math.abs(target - morphProgress);
            morphAnimator = ValueAnimator.ofFloat(morphProgress, target);
            morphAnimator.setDuration(LumaMotion.partialDuration(compact ? 230 : 260, !compact, distance));
            morphAnimator.setInterpolator(!compact ? LumaMotion.sheetOpen(CubicBezierInterpolator.EASE_OUT_QUINT)
                    : LumaMotion.transition(CubicBezierInterpolator.EASE_OUT_QUINT, false));
            morphAnimator.addUpdateListener(a -> {
                morphProgress = (float) a.getAnimatedValue();
                requestLayout();
                if (delegate != null) {
                    delegate.onCarouselHeightChanged();
                }
                invalidateParentContainer();
                invalidate();
            });
            morphAnimator.start();
        } else {
            morphProgress = target;
            requestLayout();
            if (delegate != null) {
                delegate.onCarouselHeightChanged();
            }
            invalidateParentContainer();
            invalidate();
        }
    }

    public void setScrollHidden(boolean hidden, boolean animated) {
        if (this.scrollHidden == hidden) {
            return;
        }
        this.scrollHidden = hidden;
        if (hidden) cancelInput();
        updateFocusability();
        if (scrollHideAnimator != null) {
            scrollHideAnimator.cancel();
        }
        float target = hidden ? 1f : 0f;
        if (animated) {
            float distance = Math.abs(target - scrollHideProgress);
            scrollHideAnimator = ValueAnimator.ofFloat(scrollHideProgress, target);
            scrollHideAnimator.setDuration(LumaMotion.partialDuration(hidden ? 230 : 270, !hidden, distance));
            scrollHideAnimator.setInterpolator(!hidden ? LumaMotion.sheetOpen(CubicBezierInterpolator.EASE_OUT_QUINT)
                    : LumaMotion.transition(CubicBezierInterpolator.EASE_OUT_QUINT, false));
            scrollHideAnimator.addUpdateListener(a -> {
                scrollHideProgress = (float) a.getAnimatedValue();
                invalidateParentContainer();
                invalidate();
            });
            scrollHideAnimator.start();
        } else {
            scrollHideProgress = target;
            invalidateParentContainer();
            invalidate();
        }
    }

    private void invalidateParentContainer() {
        if (getParent() instanceof View) {
            View p = (View) getParent();
            p.invalidate();
            if (p.getParent() instanceof View) {
                ((View) p.getParent()).invalidate();
            }
        }
    }

    public float getScrollHideProgress() {
        return scrollHideProgress;
    }

    private void animateTouchGlow(boolean active) {
        touchActive = active;
        if (touchGlowAnimator != null) {
            touchGlowAnimator.cancel();
        }
        touchGlowAnimator = ValueAnimator.ofFloat(touchGlowProgress, active ? 1f : 0f);
        touchGlowAnimator.setDuration(active ? 95 : LumaMotion.partialDuration(240, false, touchGlowProgress));
        touchGlowAnimator.setInterpolator(LumaMotion.transition(CubicBezierInterpolator.EASE_OUT, active));
        touchGlowAnimator.addUpdateListener(a -> {
            touchGlowProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        touchGlowAnimator.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        for (int i = 0; i < cards.size(); i++) {
            CardItem item = cards.get(i);
            for (int a = 0; a < item.avatars.size(); a++) {
                item.avatars.get(a).onAttachedToWindow();
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        cancelInput();
        if (snapAnimator != null) snapAnimator.cancel();
        if (morphAnimator != null) morphAnimator.cancel();
        if (scrollHideAnimator != null) scrollHideAnimator.cancel();
        if (touchGlowAnimator != null) touchGlowAnimator.cancel();
        for (int i = 0; i < cards.size(); i++) {
            CardItem item = cards.get(i);
            for (int a = 0; a < item.avatars.size(); a++) {
                item.avatars.get(a).onDetachedFromWindow();
            }
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = Math.round(lerp(dp(EXPANDED_HEIGHT_DP), dp(COMPACT_HEIGHT_DP), morphProgress));
        setMeasuredDimension(w, h);
    }

    private void detachCurrentAvatars() {
        if (!attached) {
            return;
        }
        for (int i = 0; i < cards.size(); i++) {
            CardItem item = cards.get(i);
            for (int a = 0; a < item.avatars.size(); a++) {
                item.avatars.get(a).onDetachedFromWindow();
            }
        }
    }

    private Drawable loadCardIcon(int iconRes) {
        int res = iconRes != 0 ? iconRes : R.drawable.msg_folders;
        Drawable d = ContextCompat.getDrawable(getContext(), res);
        return d != null ? d.mutate() : null;
    }

    private static int folderIcon(MessagesController.DialogFilter filter) {
        if (filter.isDefault() || !filter.alwaysShow.isEmpty() || !filter.neverShow.isEmpty()) {
            return R.drawable.msg_folders;
        }
        int kinds = filter.flags & MessagesController.DIALOG_FILTER_FLAG_ALL_CHATS;
        int people = MessagesController.DIALOG_FILTER_FLAG_CONTACTS | MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS;
        if (kinds != 0 && (kinds & ~people) == 0) return R.drawable.msg_folders_private;
        if (kinds == MessagesController.DIALOG_FILTER_FLAG_GROUPS) return R.drawable.msg_folders_groups;
        if (kinds == MessagesController.DIALOG_FILTER_FLAG_CHANNELS) return R.drawable.msg_folders_channels;
        if (kinds == MessagesController.DIALOG_FILTER_FLAG_BOTS) return R.drawable.msg_folders_bots;
        if ((filter.flags & MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_READ) != 0) return R.drawable.msg_markunread;
        if ((filter.flags & MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_MUTED) != 0) return R.drawable.msg_unmute;
        return R.drawable.msg_folders;
    }

    private static int resolveFilterAccent(MessagesController.DialogFilter filter) {
        if (!filter.isDefault() && filter.color >= 0 && filter.color < Theme.keys_avatar_nameInMessage.length) {
            return Theme.getColor(Theme.keys_avatar_nameInMessage[filter.color]);
        }
        return Theme.getColor(Theme.key_featuredStickers_addButton);
    }

    public void reloadFolders(int activeFilterId) {
        cancelInput();
        if (snapAnimator != null) snapAnimator.cancel();
        drawnCards.clear();
        pillTouchRect.setEmpty();
        collapseHandleRect.setEmpty();
        detachCurrentAvatars();
        cards.clear();

        AccountInstance acc = AccountInstance.getInstance(currentAccount);
        MessagesController mc = acc.getMessagesController();
        ArrayList<MessagesController.DialogFilter> filters = mc.getDialogFilters();
        boolean hideAllChats = MessagesController.getGlobalMainSettings().getBoolean("hideAllChatsTab", false);

        if (filters != null && filters.size() > 1) {
            for (int i = 0; i < filters.size(); i++) {
                MessagesController.DialogFilter f = filters.get(i);
                if (f.isDefault() && hideAllChats) {
                    continue;
                }
                CardItem card = new CardItem();
                card.actionType = ACTION_SELECT_FILTER;
                card.filterId = f.id;
                card.title = f.isDefault() ? LocaleController.getString(R.string.FilterAllChats) : (f.name != null ? f.name : "");
                card.iconRes = folderIcon(f);
                card.cachedIcon = loadCardIcon(card.iconRes);
                card.accentColor = resolveFilterAccent(f);
                populateFilterStats(acc, mc, f, card);
                card.subtitle = card.chatCount > 0
                        ? LocaleController.formatPluralString("Chats", card.chatCount)
                        : LocaleController.getString(R.string.FolderCardEmpty);
                cards.add(card);
            }
        }

        if (cards.isEmpty()) {
            CardItem archiveCard = new CardItem();
            archiveCard.actionType = ACTION_OPEN_ARCHIVE;
            archiveCard.filterId = -101;
            archiveCard.title = LocaleController.getString(R.string.FolderCardArchive);
            archiveCard.iconRes = R.drawable.msg_archive;
            archiveCard.cachedIcon = loadCardIcon(archiveCard.iconRes);
            archiveCard.accentColor = Theme.getColor(Theme.key_featuredStickers_addButton);
            populateArchiveStats(mc, archiveCard);
            archiveCard.subtitle = archiveCard.chatCount > 0
                    ? LocaleController.formatPluralString("Chats", archiveCard.chatCount)
                    : LocaleController.getString(R.string.FolderCardEmpty);
            cards.add(archiveCard);

            CardItem allChatsCard = new CardItem();
            allChatsCard.actionType = ACTION_SELECT_FILTER;
            allChatsCard.filterId = 0;
            allChatsCard.title = LocaleController.getString(R.string.FilterAllChats);
            allChatsCard.iconRes = R.drawable.msg_folders;
            allChatsCard.cachedIcon = loadCardIcon(allChatsCard.iconRes);
            allChatsCard.accentColor = Theme.getColor(Theme.key_featuredStickers_addButton);
            populateDefaultAllChatsStats(mc, allChatsCard);
            allChatsCard.subtitle = allChatsCard.chatCount > 0
                    ? LocaleController.formatPluralString("Chats", allChatsCard.chatCount)
                    : LocaleController.getString(R.string.FolderCardEmpty);
            cards.add(allChatsCard);

            CardItem setupCard = new CardItem();
            setupCard.actionType = ACTION_OPEN_SETUP;
            setupCard.filterId = -102;
            setupCard.title = LocaleController.getString(R.string.FolderCardSetup);
            setupCard.iconRes = R.drawable.msg_customize;
            setupCard.cachedIcon = loadCardIcon(setupCard.iconRes);
            setupCard.accentColor = Theme.getColor(Theme.key_featuredStickers_addButton);
            setupCard.subtitle = "";
            cards.add(setupCard);
        }

        CardItem music = new CardItem();
        music.actionType = ACTION_OPEN_MUSIC;
        music.filterId = -103;
        music.title = LocaleController.getString(R.string.ModMusicTitle);
        music.subtitle = LocaleController.getString(R.string.ModMusicSubtitle);
        music.iconRes = R.drawable.msg_filled_data_music;
        music.cachedIcon = loadCardIcon(music.iconRes);
        music.accentColor = 0xff21b96b;
        cards.add(music);

        int targetIdx = -1;
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).actionType == ACTION_SELECT_FILTER && cards.get(i).filterId == activeFilterId) {
                targetIdx = i;
                break;
            }
        }
        if (targetIdx < 0) {
            for (int i = 0; i < cards.size(); i++) {
                if (cards.get(i).actionType == ACTION_SELECT_FILTER) {
                    targetIdx = i;
                    break;
                }
            }
        }
        if (targetIdx < 0) {
            targetIdx = 0;
        }
        selectedIndex = targetIdx;
        updateFocusability();
        scrollPosition = selectedIndex;
        scrollVelocity = 0f;
        invalidate();
    }

    public void selectFilterId(int filterId, boolean animated) {
        clearPreview();
        for (int i = 0; i < cards.size(); i++) {
            CardItem item = cards.get(i);
            if (item.actionType == ACTION_SELECT_FILTER && item.filterId == filterId) {
                if (selectedIndex != i || Math.abs(scrollPosition - i) > 0.01f) {
                    selectedIndex = i;
                    if (animated) {
                        animateToIndex(i);
                    } else {
                        if (snapAnimator != null) {
                            snapAnimator.cancel();
                        }
                        scrollPosition = i;
                        scrollVelocity = 0f;
                        invalidate();
                    }
                }
                return;
            }
        }
    }

    private void populateFilterStats(AccountInstance acc, MessagesController mc, MessagesController.DialogFilter filter, CardItem card) {
        if (filter.isDefault()) {
            populateDefaultAllChatsStats(mc, card);
            return;
        }
        int unread = 0;
        int total = 0;
        ArrayList<TLRPC.Dialog> dialogs = mc.getAllDialogs();
        if (dialogs != null) {
            for (int i = 0; i < dialogs.size(); i++) {
                TLRPC.Dialog d = dialogs.get(i);
                if (d == null || DialogObject.isFolderDialogId(d.id)) {
                    continue;
                }
                long checkId = d.id;
                if (DialogObject.isEncryptedDialog(checkId)) {
                    TLRPC.EncryptedChat ec = mc.getEncryptedChat(DialogObject.getEncryptedChatId(checkId));
                    if (ec != null) {
                        checkId = ec.user_id;
                    }
                }
                if (!filter.includesDialog(acc, checkId, d)) {
                    continue;
                }
                total++;
                int dc = mc.getDialogUnreadCount(d);
                if (dc > 0) {
                    unread += dc;
                } else if (d.unread_mark) {
                    unread += 1;
                }
                if (card.avatars.size() < 3) {
                    addDialogAvatar(mc, d.id, card);
                }
            }
        }
        card.unreadCount = unread;
        card.chatCount = total;
    }

    private void populateDefaultAllChatsStats(MessagesController mc, CardItem card) {
        int unread = 0;
        int total = 0;
        ArrayList<TLRPC.Dialog> dialogs = mc.getDialogs(0);
        if (dialogs != null) {
            for (int i = 0; i < dialogs.size(); i++) {
                TLRPC.Dialog d = dialogs.get(i);
                if (d == null || DialogObject.isFolderDialogId(d.id) || d.folder_id != 0) {
                    continue;
                }
                total++;
                int dc = mc.getDialogUnreadCount(d);
                if (dc > 0 && !mc.isDialogMuted(d.id, 0)) {
                    unread += dc;
                } else if (d.unread_mark && !mc.isDialogMuted(d.id, 0)) {
                    unread += 1;
                }
                if (card.avatars.size() < 3) {
                    addDialogAvatar(mc, d.id, card);
                }
            }
        }
        card.unreadCount = unread;
        card.chatCount = total;
    }

    private void populateArchiveStats(MessagesController mc, CardItem card) {
        int unread = 0;
        int total = 0;
        ArrayList<TLRPC.Dialog> dialogs = mc.getDialogs(1);
        if (dialogs != null) {
            for (int i = 0; i < dialogs.size(); i++) {
                TLRPC.Dialog d = dialogs.get(i);
                if (d == null || DialogObject.isFolderDialogId(d.id)) {
                    continue;
                }
                total++;
                int dc = mc.getDialogUnreadCount(d);
                if (dc > 0 && !mc.isDialogMuted(d.id, 0)) {
                    unread += dc;
                }
                if (card.avatars.size() < 3) {
                    addDialogAvatar(mc, d.id, card);
                }
            }
        }
        card.unreadCount = unread;
        card.chatCount = total;
    }

    private void addDialogAvatar(MessagesController mc, long dialogId, CardItem card) {
        TLObject peer = null;
        AvatarDrawable avatarDrawable = new AvatarDrawable();
        if (DialogObject.isEncryptedDialog(dialogId)) {
            TLRPC.EncryptedChat ec = mc.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            if (ec != null) {
                TLRPC.User u = mc.getUser(ec.user_id);
                if (u == null) return;
                avatarDrawable.setInfo(currentAccount, u);
                peer = u;
            }
        } else if (DialogObject.isUserDialog(dialogId)) {
            TLRPC.User u = mc.getUser(dialogId);
            if (u != null) {
                avatarDrawable.setInfo(currentAccount, u);
                peer = u;
            }
        } else {
            TLRPC.Chat c = mc.getChat(-dialogId);
            if (c != null) {
                avatarDrawable.setInfo(currentAccount, c);
                peer = c;
            }
        }
        if (peer == null) {
            return;
        }
        ImageReceiver ir = new ImageReceiver(this);
        ir.setCurrentAccount(currentAccount);
        ir.setRoundRadius(dp(9));
        ir.setForUserOrChat(peer, avatarDrawable);
        if (attached) {
            ir.onAttachedToWindow();
        }
        card.avatars.add(ir);
    }

    private void animateToIndex(int targetIndex) {
        animateToIndex(targetIndex, 0f);
    }

    private void animateToIndex(int targetIndex, float velocityCardsPerSec) {
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        if (!LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            scrollPosition = targetIndex;
            scrollVelocity = 0f;
            invalidate();
            return;
        }
        float start = scrollPosition;
        FloatValueHolder holder = new FloatValueHolder(start * SNAP_SCALE);
        snapAnimator = new SpringAnimation(holder);
        SpringForce force = new SpringForce(targetIndex * SNAP_SCALE);
        force.setStiffness(LumaMotion.springStiffness());
        force.setDampingRatio(LumaMotion.springDamping());
        snapAnimator.setSpring(force);
        float clampedVel = Math.max(-12f, Math.min(12f, velocityCardsPerSec));
        snapAnimator.setStartVelocity(clampedVel * SNAP_SCALE);
        snapAnimator.addUpdateListener((anim, value, velocity) -> {
            float prev = scrollPosition;
            scrollPosition = value / SNAP_SCALE;
            float instVel = Math.max(-10f, Math.min(10f, velocity / SNAP_SCALE));
            scrollVelocity = scrollVelocity * 0.55f + instVel * 0.45f;
            notifyCarouselScroll(scrollPosition - prev);
            invalidate();
        });
        snapAnimator.addEndListener((anim, canceled, value, velocity) -> {
            if (!canceled) {
                scrollVelocity = 0f;
                invalidate();
            }
        });
        snapAnimator.start();
    }

    private void notifyCarouselScroll(float delta) {
        if (delegate == null || cards.isEmpty()) {
            return;
        }
        float maxIdx = Math.max(1f, cards.size() - 1);
        float norm = (scrollPosition / maxIdx) * 2f - 1f;
        int direction = LumaHomeLayout.direction(LocaleController.isRTL);
        delegate.onCarouselScroll(Math.max(-1f, Math.min(1f, norm)) * direction, delta * direction);
    }

    private boolean controlsAvailable() {
        return attached && delegate != null && !cards.isEmpty() && isEnabled() && isShown()
                && hasWindowFocus() && getAlpha() > 0f && !scrollHidden && scrollHideProgress <= 0.45f;
    }

    private void updateFocusability() {
        boolean enabled = delegate != null && isEnabled() && !scrollHidden && !cards.isEmpty();
        setFocusable(enabled);
        setImportantForAccessibility(enabled ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private boolean isSelectedFolder(int index) {
        return index == selectedIndex && cards.get(index).actionType == ACTION_SELECT_FILTER;
    }

    private int shownIndex() {
        return previewIndex >= 0 ? previewIndex : selectedIndex;
    }

    private void clearPreview() {
        pendingCard = null;
        if (previewIndex == -1) return;
        previewIndex = -1;
        scrollPosition = selectedIndex;
        invalidate();
    }

    private void cancelInput() {
        feedbackCard = null;
        clearPreview();
        pressedCard = null;
        pressedCollapseHandle = false;
        removeCallbacks(longPressRunnable);
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
        if (touchActive) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            if (touchGlowAnimator != null) touchGlowAnimator.cancel();
            touchActive = false;
            touchGlowProgress = 0f;
            final boolean restoreCompact = dragAxis == 2;
            dragAxis = 0;
            scrollPosition = selectedIndex;
            scrollVelocity = 0f;
            if (restoreCompact) setCompactMode(compactMode, false);
            invalidate();
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (cards == null) return;
        if (!enabled) cancelInput();
        updateFocusability();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE && longPressRunnable != null) cancelInput();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) cancelInput();
        invalidate();
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        if (!focused) {
            pendingCard = null;
            if (isInTouchMode() && previewIndex >= 0) {
                // Touch mode drops keyboard focus before the same DOWN reaches this card.
                int shown = previewIndex;
                post(() -> {
                    if (!isFocused() && !touchActive && previewIndex == shown) clearPreview();
                });
            } else {
                clearPreview();
            }
        }
        invalidate();
    }

    private boolean currentTarget(CardItem item) {
        if (item.actionType == ACTION_OPEN_MUSIC) return true;
        ArrayList<MessagesController.DialogFilter> filters = AccountInstance.getInstance(currentAccount)
                .getMessagesController().getDialogFilters();
        if (filters == null || filters.size() <= 1) {
            return item.actionType != ACTION_SELECT_FILTER || (item.filterId == 0
                    && (filters == null || filters.isEmpty() || filters.get(0).isDefault()));
        }
        if (item.actionType != ACTION_SELECT_FILTER) return false;
        for (int i = 0; i < filters.size(); i++) {
            MessagesController.DialogFilter filter = filters.get(i);
            if (filter.id != item.filterId) continue;
            if (filter.isDefault()) {
                return !MessagesController.getGlobalMainSettings().getBoolean("hideAllChatsTab", false);
            }
            return TextUtils.equals(item.title, filter.name == null ? "" : filter.name);
        }
        return false;
    }

    private boolean verifyTarget(int index) {
        if (index < 0 || index >= cards.size()) return false;
        if (currentTarget(cards.get(index))) return true;
        // A removed id would make DialogsActivity.scrollToFolder fall back to the last tab.
        reloadFolders(cards.get(selectedIndex).filterId);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        return false;
    }

    private boolean preview(int target) {
        pendingCard = null;
        if (target < 0 || target >= cards.size() || target == shownIndex() || !verifyTarget(target)) return false;
        if (snapAnimator != null) snapAnimator.cancel();
        previewIndex = target;
        scrollPosition = target;
        scrollVelocity = 0f;
        invalidate();
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SCROLLED);
        return true;
    }

    private static boolean activationKey(int code) {
        return code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_SPACE;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (event.isCanceled() || !event.hasNoModifiers() || !isFocused() || !controlsAvailable() || touchActive) {
            pendingCard = null;
            return false;
        }
        final int direction = LumaHomeLayout.direction(LocaleController.isRTL);
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) return preview(shownIndex() - direction);
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT) return preview(shownIndex() + direction);
        if (code == KeyEvent.KEYCODE_MOVE_HOME) return preview(0);
        if (code == KeyEvent.KEYCODE_MOVE_END) return preview(cards.size() - 1);
        if (code == KeyEvent.KEYCODE_ESCAPE && (previewIndex >= 0 || pendingCard != null)) {
            clearPreview();
            return true;
        }
        if (activationKey(code)) {
            if (event.getRepeatCount() == 0) {
                pendingCard = cards.get(shownIndex());
                pendingKey = code;
                pendingDevice = event.getDeviceId();
                pendingDownTime = event.getDownTime();
            }
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override
    public boolean onKeyMultiple(int code, int count, KeyEvent event) {
        if (!activationKey(code)) return super.onKeyMultiple(code, count, event);
        pendingCard = null;
        return true;
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent event) {
        if (!activationKey(code)) return super.onKeyUp(code, event);
        CardItem pressed = pendingCard;
        pendingCard = null;
        return pressed != null && pendingKey == code && pendingDevice == event.getDeviceId()
                && pendingDownTime == event.getDownTime() && event.getRepeatCount() == 0
                && !event.isCanceled() && event.hasNoModifiers() && isFocused() && controlsAvailable() && pressed == cards.get(shownIndex()) && performClick();
    }

    @Override
    public boolean performClick() {
        if (!controlsAvailable() || touchActive) return false;
        pendingCard = null;
        if (compactMode) {
            setCompactMode(false, true);
        } else {
            int target = shownIndex();
            if (!verifyTarget(target)) return false;
            previewIndex = -1;
            selectAndNotify(target);
        }
        super.performClick();
        return true;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!controlsAvailable() || touchActive) return;
        int index = shownIndex();
        if (!currentTarget(cards.get(index))) return;
        CardItem item = cards.get(index);
        String position = LocaleController.formatString(R.string.Of, index + 1, cards.size());
        String label = TextUtils.isEmpty(item.title) ? position : item.title + ", " + position;
        if (item.unreadCount > 0) label += ", " + LocaleController.formatPluralString("NewMessages", item.unreadCount);
        info.setClassName(Button.class.getName());
        info.setContentDescription(label);
        // Scrolling this accessible control only previews a card; it does not change the chat list.
        info.setSelected(isSelectedFolder(index));
        info.setClickable(true);
        info.setLongClickable(true);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK,
                LocaleController.getString(R.string.FolderCardSetup)));
        info.setScrollable(cards.size() > 1);
        if (index > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (index + 1 < cards.size()) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(compactMode ? AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND
                : AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE);
    }

    @Override
    public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(event);
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED && controlsAvailable()) {
            event.setItemCount(cards.size());
            event.setFromIndex(shownIndex());
            event.setToIndex(shownIndex());
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (controlsAvailable() && !touchActive) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return preview(shownIndex() + 1);
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return preview(shownIndex() - 1);
            if (action == AccessibilityNodeInfo.ACTION_CLICK) return performClick();
            if (action == AccessibilityNodeInfo.ACTION_LONG_CLICK) {
                clearPreview();
                delegate.onManageFoldersRequested();
                return true;
            }
            if (action == AccessibilityNodeInfo.ACTION_COLLAPSE || action == AccessibilityNodeInfo.ACTION_EXPAND) {
                boolean compact = action == AccessibilityNodeInfo.ACTION_COLLAPSE;
                if (compactMode == compact) return false;
                setCompactMode(compact, true);
                return true;
            }
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (!controlsAvailable()) {
            if (touchActive) cancelInput();
            return false;
        }
        if (action != MotionEvent.ACTION_DOWN && !touchActive) return false;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelInput();
            animateToIndex(selectedIndex);
            return true;
        }
        float x = event.getX();
        float y = event.getY();
        final int direction = LumaHomeLayout.direction(LocaleController.isRTL);

        if (action == MotionEvent.ACTION_DOWN) {
            if (drawnCards.isEmpty()) return false;
            if (compactMode && morphProgress > 0.65f && !pillTouchRect.contains(x, y)) {
                return false;
            }
            pendingCard = null;
            previewIndex = -1;
            pressedCard = findTappedCard(x, y);
            pressedCollapseHandle = collapseHandleRect.contains(x, y);
            feedbackCard = pressedCollapseHandle ? null : pressedCard;
            if (velocityTracker == null) {
                velocityTracker = VelocityTracker.obtain();
            } else {
                velocityTracker.clear();
            }
            velocityTracker.addMovement(event);

            if (snapAnimator != null) snapAnimator.cancel();
            if (morphAnimator != null) morphAnimator.cancel();
            downX = lastTouchX = touchPointX = x;
            downY = touchPointY = y;
            dragAxis = 0;
            dragStartMorph = morphProgress;
            longPressTriggered = false;
            animateTouchGlow(true);
            if (pressedCard != null) postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
            return true;
        }

        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain();
        }
        velocityTracker.addMovement(event);
        touchPointX = x;
        touchPointY = y;

        if (action == MotionEvent.ACTION_MOVE) {
            float dx = x - downX;
            float dy = y - downY;
            if (dragAxis == 0 && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                feedbackCard = null;
                removeCallbacks(longPressRunnable);
                if (Math.abs(dx) >= Math.abs(dy) * 0.9f) {
                    dragAxis = 1;
                } else {
                    dragAxis = 2;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            if (dragAxis == 1) {
                float stepPx = Math.max(1f, LumaHomeLayout.pitch(getWidth(), dpf2(1f), morphProgress));
                float delta = (lastTouchX - x) * direction / stepPx;
                // Elastic rubber-band resistance past ends
                float next = scrollPosition + delta;
                if (next < 0f || next > cards.size() - 1) {
                    next = scrollPosition + delta * 0.35f;
                }
                float prevPos = scrollPosition;
                scrollPosition = Math.max(-0.38f, Math.min(cards.size() - 0.62f, next));
                scrollVelocity = scrollVelocity * 0.6f + Math.max(-10f, Math.min(10f, delta * 60f)) * 0.4f;
                notifyCarouselScroll(scrollPosition - prevPos);
                lastTouchX = x;
                invalidate();
            } else if (dragAxis == 2) {
                float dragDelta = -dy / Math.max(1f, dp(64));
                morphProgress = Math.max(0f, Math.min(1f, dragStartMorph + dragDelta));
                requestLayout();
                if (delegate != null) {
                    delegate.onCarouselHeightChanged();
                }
                invalidateParentContainer();
                invalidate();
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(longPressRunnable);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            animateTouchGlow(false);
            if (!longPressTriggered) {
                if (dragAxis == 1 && action == MotionEvent.ACTION_UP) {
                    velocityTracker.computeCurrentVelocity(1000);
                    float vx = velocityTracker.getXVelocity() * direction;
                    int target;
                    if (compactMode) {
                        if (vx < -280 || (x - downX) * direction < -dp(26)) {
                            target = Math.min(cards.size() - 1, selectedIndex + 1);
                        } else if (vx > 280 || (x - downX) * direction > dp(26)) {
                            target = Math.max(0, selectedIndex - 1);
                        } else {
                            target = selectedIndex;
                        }
                    } else {
                        target = Math.round(scrollPosition - vx / 2500f);
                        target = Math.max(0, Math.min(cards.size() - 1, target));
                    }
                    if (target >= 0 && target < cards.size() && cards.get(target).actionType != ACTION_SELECT_FILTER) {
                        int fallback = selectedIndex;
                        for (int i = target - 1; i >= 0; i--) {
                            if (cards.get(i).actionType == ACTION_SELECT_FILTER) {
                                fallback = i;
                                break;
                            }
                        }
                        target = fallback;
                    }
                    float stepPx = Math.max(1f, LumaHomeLayout.pitch(getWidth(), dpf2(1f), morphProgress));
                    float velocityCards = Math.max(-12f, Math.min(12f, -vx / stepPx));
                    if (verifyTarget(target)) selectAndNotify(target, velocityCards);
                } else if (dragAxis == 2) {
                    if (action == MotionEvent.ACTION_UP) {
                        velocityTracker.computeCurrentVelocity(1000);
                        float vy = velocityTracker.getYVelocity();
                        boolean targetCompact;
                        if (vy < -300) {
                            targetCompact = true;
                        } else if (vy > 300) {
                            targetCompact = false;
                        } else {
                            targetCompact = morphProgress > (dragStartMorph < 0.5f ? 0.30f : 0.70f);
                        }
                        try {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        } catch (Exception ignored) {
                        }
                        setCompactMode(targetCompact, true);
                    } else {
                        setCompactMode(compactMode, true);
                    }
                } else if (dragAxis == 0 && action == MotionEvent.ACTION_UP) {
                    if (compactMode && pillTouchRect.contains(x, y)) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        } catch (Exception ignored) {
                        }
                        setCompactMode(false, true);
                    } else if (!compactMode && pressedCollapseHandle && collapseHandleRect.contains(x, y)) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        } catch (Exception ignored) {
                        }
                        setCompactMode(true, true);
                    } else {
                        CardItem target = findTappedCard(x, y);
                        int tapped = target != null && target == pressedCard ? cards.indexOf(target) : -1;
                        if (!compactMode && verifyTarget(tapped)) selectAndNotify(tapped);
                        else animateToIndex(selectedIndex);
                    }
                } else {
                    animateToIndex(selectedIndex);
                    setCompactMode(compactMode, true);
                }
            }
            if (velocityTracker != null) {
                velocityTracker.recycle();
                velocityTracker = null;
            }
            dragAxis = 0;
            pressedCard = null;
            pressedCollapseHandle = false;
            return true;
        }
        return super.onTouchEvent(event);
    }

    private CardItem findTappedCard(float x, float y) {
        if (compactMode && morphProgress > 0.65f && pillTouchRect.contains(x, y)) {
            return drawnCards.isEmpty() ? null : drawnCards.get(drawnCards.size() - 1);
        }
        for (int i = drawnCards.size() - 1; i >= 0; i--) {
            CardItem item = drawnCards.get(i);
            if (item.touchBounds.contains(x, y)) return item;
        }
        return null;
    }

    private void selectAndNotify(int index) {
        selectAndNotify(index, 0f);
    }

    private void selectAndNotify(int index, float velocityCardsPerSec) {
        CardItem item = cards.get(index);
        try {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Exception ignored) {
        }
        if (item.actionType == ACTION_SELECT_FILTER) {
            selectedIndex = index;
            animateToIndex(index, velocityCardsPerSec);
            if (delegate != null) {
                delegate.onCardSelected(ACTION_SELECT_FILTER, item.filterId);
            }
        } else {
            animateToIndex(selectedIndex, velocityCardsPerSec * 0.5f);
            if (delegate != null) {
                delegate.onCardSelected(item.actionType, item.filterId);
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        drawnCards.clear();
        collapseHandleRect.setEmpty();
        pillTouchRect.setEmpty();
        if (cards.isEmpty() || getWidth() <= 0 || getHeight() <= 0 || scrollHideProgress >= 0.995f) {
            return;
        }

        final float w = getWidth();
        final float h = getHeight();
        final boolean dark = Theme.isCurrentThemeDark();
        final float hide = scrollHideProgress;
        final float globalAlpha = 1f - hide;

        final boolean hasLiveBlur = frostedGlassSource != null
                && glassBlurRootView != null
                && SharedConfig.chatBlurEnabled()
                && canvas.isHardwareAccelerated()
                && ViewPositionWatcher.computeCoordinatesInParent(this, glassBlurRootView, blurOffsetPoint);

        canvas.save();

        railTouchTransform.reset();
        // Scroll-driven 3D perspective fold-up animation
        if (hide > 0.001f) {
            float pivotX = w * 0.5f;
            float pivotY = dp(4);
            Matrix matrix3d = projection.at(pivotX, pivotY, 0f, 30f * hide);
            matrix3d.postTranslate(0f, -dp(24) * hide);
            canvas.concat(matrix3d);
            float sc = lerp(1f, 0.86f, hide);
            canvas.scale(sc, sc, pivotX, pivotY);
            railTouchTransform.set(matrix3d);
            railTouchTransform.preScale(sc, sc, pivotX, pivotY);
        }

        final float morph = morphProgress;
        final int n = cards.size();
        final int centerNearest = Math.max(0, Math.min(n - 1, Math.round(scrollPosition)));

        float sideVis = Math.max(0f, 1f - morph * 1.45f) * globalAlpha;
        if (sideVis > 0.01f) {
            for (int dist = LumaHomeLayout.visibleNeighbours(w, dpf2(1f), morph, n); dist >= 1; dist--) {
                int left = centerNearest - dist;
                if (left >= 0) drawCard(canvas, left, dark, sideVis, morph, false, hasLiveBlur);
                int right = centerNearest + dist;
                if (right < n) drawCard(canvas, right, dark, sideVis, morph, false, hasLiveBlur);
            }
        }

        drawCard(canvas, centerNearest, dark, globalAlpha, morph, true, hasLiveBlur);

        float dotsAlpha = Math.max(0f, 1f - morph * 2.2f) * globalAlpha;
        if (dotsAlpha > 0.02f) {
            drawBottomIndicators(canvas, w, h, dotsAlpha);
        } else {
            collapseHandleRect.setEmpty();
        }

        canvas.restore();
    }

    private void drawBottomIndicators(Canvas canvas, float w, float h, float alpha) {
        int n = cards.size();
        if (n < 2) return;
        float dotY = h - dp(7);
        float activeW = dpf2(16f);
        float inactiveW = dpf2(4.5f);
        float gap = dpf2(5f);
        final int count = LumaHomeLayout.indicatorCount(n, w, dpf2(1f));
        if (count == 0) return;
        // The cards rubber-band past either end; the position track must stay centred and full width.
        final float progress = LumaHomeLayout.indicatorPosition(scrollPosition, n);
        final int first = Math.max(0, Math.min(n - count, Math.round(progress) - count / 2));
        final int direction = LumaHomeLayout.direction(LocaleController.isRTL);
        float totalW = activeW + (count - 1) * (inactiveW + gap);
        final float startX = (w - totalW) * 0.5f;
        final float endX = (w + totalW) * 0.5f;

        float handleHalf = Math.min(w * 0.5f, Math.max(dp(44), totalW * 0.6f));
        collapseHandleRect.set(w * 0.5f - handleHalf, h - dp(18), w * 0.5f + handleHalf, h);
        railTouchTransform.mapRect(collapseHandleRect);

        // This strip sits directly over artwork, not over the folder card. A narrow, flat track
        // gives the dots a known surface without blurring the wallpaper or drawing a second card.
        final int surface = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite), 255);
        final int themeInk = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        if (!indicatorPaletteValid || surface != indicatorSurface || themeInk != indicatorThemeInk) {
            indicatorPaletteValid = true;
            indicatorSurface = surface;
            indicatorThemeInk = themeInk;
            indicatorActiveInk = CustomUiDrawHelper.readableText(themeInk, surface);
            // Quiet dots stay on the same side of the surface luminance as the moving capsule.
            int quietOpacity = Math.max(153, ColorUtils.calculateMinimumAlpha(indicatorActiveInk, surface, 3f));
            indicatorQuietInk = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(indicatorActiveInk, quietOpacity), surface);
        }
        final int opacity = Math.round(255 * alpha);
        float trackRadius = dpf2(5.5f);
        badgeRect.set(startX - trackRadius, dotY - trackRadius, endX + trackRadius, dotY + trackRadius);
        indicatorPaint.setColor(ColorUtils.setAlphaComponent(indicatorSurface, Math.round(opacity * (Theme.isCurrentThemeDark() ? 0.64f : 0.78f))));
        canvas.drawRoundRect(badgeRect, trackRadius, trackRadius, indicatorPaint);
        borderPaint.setShader(null);
        borderPaint.setStrokeWidth(dpf2(0.55f));
        borderPaint.setColor(ColorUtils.setAlphaComponent(Theme.isCurrentThemeDark() ? Color.WHITE : Color.BLACK, Math.round(opacity * (Theme.isCurrentThemeDark() ? 0.14f : 0.08f))));
        canvas.drawRoundRect(badgeRect, trackRadius, trackRadius, borderPaint);
        float x = startX;
        for (int slot = 0; slot < count; slot++) {
            final int i = first + (direction == 1 ? slot : count - 1 - slot);
            float f = Math.max(0f, 1f - Math.abs(i - progress));
            float dw = lerp(inactiveW, activeW, f);
            float dh = dpf2(3.5f);
            int blended = ColorUtils.blendARGB(indicatorQuietInk, indicatorActiveInk, f);
            indicatorPaint.setColor(ColorUtils.setAlphaComponent(blended, opacity));
            badgeRect.set(x, dotY - dh * 0.5f, Math.min(endX, x + dw), dotY + dh * 0.5f);
            canvas.drawRoundRect(badgeRect, dh * 0.5f, dh * 0.5f, indicatorPaint);
            x += dw + gap;
        }
    }

    private void drawCard(Canvas canvas, int index, boolean dark, float layerAlpha, float morph,
                          boolean isCenterSlot, boolean hasLiveBlur) {
        CardItem item = cards.get(index);
        float diff = (index - scrollPosition) * LumaHomeLayout.direction(LocaleController.isRTL);
        float absDiff = Math.abs(diff);

        float w = getWidth();
        float expandedCardW = LumaHomeLayout.cardWidth(w, dpf2(1f));
        float expandedCardH = dp(82);

        measureCard(item);
        float pillTitleW = Math.min(dp(150), item.titleWidth);
        float pillBadgeW = item.counter == null ? 0f : Math.max(dp(18), item.counterWidth + dp(9)) + dp(7);
        float compactPillW = Math.min(Math.max(0, w - dp(24)), Math.max(dp(134), dp(58) + pillTitleW + pillBadgeW));
        float compactPillH = dp(34);

        float cardW = isCenterSlot ? lerp(expandedCardW, compactPillW, morph) : expandedCardW;
        float cardH = isCenterSlot ? lerp(expandedCardH, compactPillH, morph) : expandedCardH;
        if (cardW < dpf2(12f)) return;

        float cx = LumaHomeLayout.center(w, dpf2(1f), scrollPosition, index, morph, LocaleController.isRTL);
        if (!isCenterSlot && (cx + cardW * 0.5f + dp(8) < 0f || cx - cardW * 0.5f - dp(8) > w)) return;
        float expandedCy = dp(44);
        float compactCy = dp(21);
        float cy = isCenterSlot ? lerp(expandedCy, compactCy, morph) : lerp(expandedCy, compactCy, morph * 0.6f);

        float linearFocus = Math.max(0f, 1f - absDiff);
        float focus = linearFocus * linearFocus * (3f - 2f * linearFocus);
        final boolean selected = isSelectedFolder(index);
        boolean showingPress = item == feedbackCard && touchGlowProgress > 0.01f && dragAxis == 0;
        float pressDip = isCenterSlot && showingPress ? 1f - 0.025f * touchGlowProgress : 1f;
        float scale = (isCenterSlot
                ? lerp(0.94f + 0.06f * focus, 1f, morph)
                : (0.94f + 0.06f * focus) * (1f - morph * 0.18f)) * pressDip;
        float decay = Math.max(0f, 1f - absDiff * 0.35f);
        float alphaFactor = (0.52f + 0.48f * (float) Math.pow(decay, 1.6)) * layerAlpha;
        float tiltMul = CustomUiConfig.isCustomMode() ? (CustomUiConfig.getFolderTiltPct() / 100f) : 1f;
        float effectiveVel = LumaMotion.isActive() ? scrollVelocity : 0f;
        float rotY = FolderProjection.tilt(diff, effectiveVel, tiltMul, morph);
        float foldRotX = isCenterSlot ? (float) Math.sin(morph * Math.PI) * 14f * Math.min(1.2f, Math.max(0.3f, tiltMul)) : morph * 22f;

        canvas.save();
        cardTouchTransform.set(railTouchTransform);

        if (Math.abs(rotY) > 0.1f || Math.abs(foldRotX) > 0.1f) {
            Matrix matrix3d = projection.at(cx, cy, rotY, foldRotX);
            canvas.concat(matrix3d);
            cardTouchTransform.preConcat(matrix3d);
        }
        canvas.scale(scale, scale, cx, cy);
        cardTouchTransform.preScale(scale, scale, cx, cy);

        float left = cx - cardW * 0.5f;
        float top = cy - cardH * 0.5f;
        float right = cx + cardW * 0.5f;
        float bottom = cy + cardH * 0.5f;
        cardRect.set(left, top, right, bottom);
        float baseCardRad = CustomUiConfig.isCustomMode()
                ? CustomUiConfig.scaleRadiusPx(CustomUiConfig.getFolderCardRadiusDp())
                : dp(20);
        float radius = lerp(baseCardRad, cardH * 0.5f, isCenterSlot ? morph : 0f);

        item.touchBounds.set(cardRect);
        cardTouchTransform.mapRect(item.touchBounds);
        if (item.touchBounds.intersect(0, 0, w, getHeight())) drawnCards.add(item);
        if (isCenterSlot) {
            pillTouchRect.set(left - dp(12), top - dp(8), right + dp(12), bottom + dp(10));
            cardTouchTransform.mapRect(pillTouchRect);
        }

        // Two-pass ambient + contact shadow scales with focus and settles when pressed.
        float lift = (0.45f + 0.55f * focus) * (showingPress ? 0.5f : 1f);
        int ambientAlpha = Math.round((dark ? 18 : 14) * alphaFactor * lift);
        if (ambientAlpha >= 5) {
            shadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, ambientAlpha));
            badgeRect.set(left - dp(1), top + dpf2(2.2f * lift), right + dp(1), bottom + dpf2(3.6f * lift));
            canvas.drawRoundRect(badgeRect, radius + dp(1), radius + dp(1), shadowPaint);
        }
        shadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, Math.round((dark ? 26 : 15) * alphaFactor * lift)));
        badgeRect.set(left + dp(1), top + dpf2(1.2f * lift), right - dp(1), bottom + dpf2(1.8f * lift));
        canvas.drawRoundRect(badgeRect, radius, radius, shadowPaint);

        // Clip rounded glass prism interior
        cardClipPath.rewind();
        cardClipPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
        int clipSave = canvas.save();
        canvas.clipPath(cardClipPath);

        // 1. REAL LIVE HARDWARE-ACCELERATED FROSTED BACKDROP REFRACTION inside the 3D glass card!
        if (hasLiveBlur && frostedGlassSource != null && alphaFactor > 0.2f) {
            canvas.save();
            canvas.translate(-blurOffsetPoint.x, -blurOffsetPoint.y);
            frostedGlassSource.draw(canvas,
                    left + blurOffsetPoint.x,
                    top + blurOffsetPoint.y,
                    right + blurOffsetPoint.x,
                    bottom + blurOffsetPoint.y);
            canvas.restore();
        }

        // 2. Theme-adaptive frosted surface fill matching active Telegram theme
        int themeBg = Theme.getColor(Theme.key_windowBackgroundWhite);
        int railAccent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
        int muted = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2);
        // Keep category colours on their icon, rather than washing the entire rail in a second accent.
        int glowColor = selected ? railAccent : muted;
        int targetOpacity = hasLiveBlur ? (dark ? 168 : 194) : (dark ? 192 : 216);
        if (CustomUiConfig.isCustomMode()) {
            targetOpacity = Math.max(52, Math.min(242, Math.round(targetOpacity * (CustomUiConfig.getFolderOpacityPct() / 78f))));
        }
        int surface = selected ? ColorUtils.blendARGB(themeBg, railAccent, dark ? 0.065f : 0.04f) : themeBg;
        // Preserve the choice of transparent glass above the content. For exceptionally
        // clear cards, shade only toward the label instead of adding a second body or outlining text.
        int captionBackdrop = 0;
        if (targetOpacity < CAPTION_FLOOR_ALPHA) {
            if (item.glassRamp == null || item.rampSurface != surface || item.rampTop != targetOpacity) {
                item.rampSurface = surface;
                item.rampTop = targetOpacity;
                item.glassRamp = new LinearGradient(0f, 0f, 0f, 1f,
                        ColorUtils.setAlphaComponent(surface, targetOpacity),
                        ColorUtils.setAlphaComponent(surface, CAPTION_FLOOR_ALPHA), Shader.TileMode.CLAMP);
            }
            captionBackdrop = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(surface, CAPTION_FLOOR_ALPHA),
                    dark ? Color.WHITE : Color.BLACK);
            float folded = isCenterSlot ? morph : 0f;
            float yStart = top + cardH * lerp(.035f, -.10f, folded);
            float yEnd = top + cardH * lerp(.70f, .26f, folded);
            glassRampMatrix.setScale(1f, Math.max(1f, yEnd - yStart));
            glassRampMatrix.postTranslate(0f, yStart);
            item.glassRamp.setLocalMatrix(glassRampMatrix);
            cardFillPaint.setShader(item.glassRamp);
            cardFillPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.round(255 * alphaFactor)));
        } else {
            cardFillPaint.setShader(null);
            cardFillPaint.setColor(ColorUtils.setAlphaComponent(surface, Math.round(targetOpacity * alphaFactor)));
        }
        canvas.drawRect(cardRect, cardFillPaint);

        // Touch coordinates belong to the rail, whereas this canvas is already projected/scaled.
        // Reuse a single gradient and only highlight the actual target from ACTION_DOWN.
        if (showingPress && cardTouchTransform.invert(glowMatrix)) {
            if (touchSpot == null) {
                touchSpot = new RadialGradient(0f, 0f, 1f, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP);
                glowPaint.setShader(touchSpot);
            }
            touchInCard[0] = touchPointX;
            touchInCard[1] = touchPointY;
            glowMatrix.mapPoints(touchInCard);
            float reach = cardW * 0.55f;
            glowMatrix.setScale(reach, reach);
            glowMatrix.postTranslate(touchInCard[0], touchInCard[1]);
            touchSpot.setLocalMatrix(glowMatrix);
            glowPaint.setAlpha(Math.round(32 * touchGlowProgress * alphaFactor));
            canvas.drawRect(cardRect, glowPaint);
        }

        // Subtle accent-tinted inner glow halo on the active selected card, smoothly scaled by focus.
        if (selected && focus > 0.25f) {
            float haloFocus = (focus - 0.25f) / 0.75f;
            haloFocus = haloFocus * haloFocus * (3f - 2f * haloFocus);
            int opaqueAccent = ColorUtils.setAlphaComponent(railAccent, 255);
            if (!innerGlowValid || innerGlowAccent != opaqueAccent) {
                innerGlowValid = true;
                innerGlowAccent = opaqueAccent;
                innerGlowGradient = new RadialGradient(0f, 0f, 1f,
                        new int[]{
                                opaqueAccent,
                                ColorUtils.setAlphaComponent(opaqueAccent, 92),
                                ColorUtils.setAlphaComponent(opaqueAccent, 0)
                        },
                        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
                innerGlowPaint.setShader(innerGlowGradient);
            }
            float folded = isCenterSlot ? morph : 0f;
            float rx = Math.max(1f, cardW * lerp(0.68f, 0.52f, folded));
            float ry = Math.max(1f, cardH * lerp(0.88f, 1.1f, folded));
            float glowCy = top + cardH * lerp(0.14f, 0.18f, folded);
            glowMatrix.setScale(rx, ry);
            glowMatrix.postTranslate(cx, glowCy);
            innerGlowGradient.setLocalMatrix(glowMatrix);
            int bloomAlpha = Math.round((dark ? 38f : 26f) * haloFocus * alphaFactor);
            if (bloomAlpha > 0) {
                innerGlowPaint.setAlpha(bloomAlpha);
                canvas.drawRect(cardRect, innerGlowPaint);
            }
            int wideHaloAlpha = Math.round((dark ? 16f : 11f) * haloFocus * alphaFactor);
            if (wideHaloAlpha > 0) {
                innerHaloPaint.setColor(ColorUtils.setAlphaComponent(opaqueAccent, wideHaloAlpha));
                innerHaloPaint.setStrokeWidth(lerp(dpf2(7.5f), dpf2(4.5f), folded));
                canvas.drawRoundRect(cardRect, radius, radius, innerHaloPaint);
            }
            int tightHaloAlpha = Math.round((dark ? 28f : 19f) * haloFocus * alphaFactor);
            if (tightHaloAlpha > 0) {
                innerHaloPaint.setColor(ColorUtils.setAlphaComponent(opaqueAccent, tightHaloAlpha));
                innerHaloPaint.setStrokeWidth(lerp(dpf2(2.6f), dpf2(1.8f), folded));
                canvas.drawRoundRect(cardRect, radius, radius, innerHaloPaint);
            }
        }

        // Top-crown glass wash + tilt-reactive overhead studio softbox glint
        if (CustomUiConfig.isCustomMode() && CustomUiConfig.isGlassSpecularSheen()) {
            if (sheenCrownGradient == null) {
                sheenCrownGradient = new LinearGradient(0f, 0f, 0f, 0.42f,
                        0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
                sheenCrownPaint.setShader(sheenCrownGradient);
            }
            sheenMatrix.setScale(1f, Math.max(1f, cardH));
            sheenMatrix.postTranslate(0f, top);
            sheenCrownGradient.setLocalMatrix(sheenMatrix);
            sheenCrownPaint.setAlpha(Math.round((dark ? 11 : 18) * alphaFactor));
            canvas.drawRect(cardRect, sheenCrownPaint);

            if (sheenGradient == null) {
                sheenGradient = new LinearGradient(-0.5f, 0f, 0.5f, 0f,
                        new int[]{0x00FFFFFF, 0x2AFFFFFF, 0xE6FFFFFF, 0x2AFFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.24f, 0.50f, 0.76f, 1f}, Shader.TileMode.CLAMP);
                sheenPaint.setShader(sheenGradient);
            }
            float tiltShift = FolderProjection.specularShift(rotY, effectiveVel);
            float glintEnergy = FolderProjection.specularEnergy(rotY, effectiveVel);
            float tiltAmt = Math.min(1f, Math.abs(rotY) / 38f);
            float bandW = Math.max(1f, cardW * lerp(0.60f, 0.40f, tiltAmt));
            float glintCx = cx + tiltShift * cardW;
            sheenMatrix.setScale(bandW, bandW);
            sheenMatrix.postRotate(18f);
            sheenMatrix.postTranslate(glintCx, cy);
            sheenGradient.setLocalMatrix(sheenMatrix);
            int glintAlpha = Math.round(lerp(dark ? 18f : 28f, dark ? 44f : 60f, glintEnergy) * alphaFactor);
            sheenPaint.setAlpha(Math.max(0, Math.min(255, glintAlpha)));
            canvas.drawRect(cardRect, sheenPaint);
        }

        // 6. Interior content (expanded 3D card <-> compact glass capsule crossfade)
        float expandedContentAlpha = Math.max(0f, 1f - morph * 1.8f) * alphaFactor;
        float compactContentAlpha = isCenterSlot ? Math.max(0f, (morph - 0.35f) / 0.65f) * alphaFactor : 0f;

        if (expandedContentAlpha > 0.02f) {
            drawExpandedInterior(canvas, item, left, top, right, bottom, cardW, focus, selected, glowColor, dark, expandedContentAlpha, captionBackdrop, targetOpacity);
        }
        if (compactContentAlpha > 0.02f) {
            drawCompactPillInterior(canvas, item, left, top, right, bottom, glowColor, dark, compactContentAlpha, pillBadgeW);
        }

        canvas.restoreToCount(clipSave);

        // Cached vertical glass bevel rim; accent-tinted catchlight on the active folder.
        borderPaint.setStrokeWidth(dpf2(selected ? 0.95f : 0.65f));
        LinearGradient rimShader;
        if (selected) {
            int opaqueAccent = ColorUtils.setAlphaComponent(railAccent, 255);
            if (selectedRimGradient == null || selectedRimDark != dark || selectedRimAccent != opaqueAccent) {
                selectedRimDark = dark;
                selectedRimAccent = opaqueAccent;
                int rimTop = ColorUtils.blendARGB(opaqueAccent, Color.WHITE, dark ? 0.56f : 0.48f);
                int rimMid = ColorUtils.blendARGB(opaqueAccent, Color.WHITE, dark ? 0.24f : 0.14f);
                int rimBot = ColorUtils.blendARGB(opaqueAccent, Color.BLACK, dark ? 0.12f : 0.16f);
                selectedRimGradient = new LinearGradient(0f, 0f, 0f, 1f,
                        new int[]{
                                ColorUtils.setAlphaComponent(rimTop, dark ? 176 : 182),
                                ColorUtils.setAlphaComponent(rimMid, dark ? 98 : 104),
                                ColorUtils.setAlphaComponent(rimBot, dark ? 54 : 68)
                        },
                        new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
            }
            rimShader = selectedRimGradient;
        } else {
            if (idleRimGradient == null || idleRimDark != dark) {
                idleRimDark = dark;
                idleRimGradient = new LinearGradient(0f, 0f, 0f, 1f,
                        dark ? new int[]{0x58FFFFFF, 0x20FFFFFF, 0x10FFFFFF}
                                : new int[]{0xC0FFFFFF, 0x1A000000, 0x2E000000},
                        new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
            }
            rimShader = idleRimGradient;
        }
        float hs = borderPaint.getStrokeWidth() * 0.5f;
        badgeRect.set(left + hs, top + hs, right - hs, bottom - hs);
        bevelMatrix.setScale(1f, Math.max(1f, badgeRect.height()));
        bevelMatrix.postTranslate(0f, badgeRect.top);
        rimShader.setLocalMatrix(bevelMatrix);
        borderPaint.setShader(rimShader);
        float rimBoost = 1f + 0.24f * Math.min(1f, Math.abs(rotY) / 30f);
        borderPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alphaFactor * rimBoost))));
        float borderRadius = Math.max(0f, radius - hs);
        canvas.drawRoundRect(badgeRect, borderRadius, borderRadius, borderPaint);
        if (isCenterSlot && isFocused() && !isInTouchMode() && !touchActive && controlsAvailable()) {
            // Dual stroke keeps the keyboard cursor visible over translucent or bright artwork.
            float inset = dp(3);
            float corner = Math.max(0f, radius - inset);
            badgeRect.set(left + inset, top + inset, right - inset, bottom - inset);
            keyboardRing.setStrokeWidth(dp(4));
            keyboardRing.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            canvas.drawRoundRect(badgeRect, corner, corner, keyboardRing);
            keyboardRing.setStrokeWidth(dp(2));
            keyboardRing.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            canvas.drawRoundRect(badgeRect, corner, corner, keyboardRing);
        }
        if (selected) {
            drawOpenFolderMark(canvas, cx, top, cardW, railAccent, surface, targetOpacity, alphaFactor);
        }

        canvas.restore();
    }

    private void drawOpenFolderMark(Canvas canvas, float cx, float top, float cardW, int railAccent,
                                    int surface, int targetOpacity, float alphaFactor) {
        // Draw after keyboard focus, which can occupy the same top pixels. Keep the actual
        // accent, adding a contrasting hairline only on glass or when the accent disappears.
        int accent = ColorUtils.setAlphaComponent(railAccent, 255);
        int base = ColorUtils.setAlphaComponent(surface, 255);
        if (!markPaletteValid || markAccent != accent || markBase != base) {
            markPaletteValid = true;
            markAccent = accent;
            markBase = base;
            lowMarkContrast = ColorUtils.calculateContrast(accent, base) < 3.0;
            markOutline = CustomUiDrawHelper.contrastText(accent);
        }
        float halfMark = Math.min(dpf2(11), cardW * 0.18f);
        float y = top + dpf2(5.8f);
        if (lowMarkContrast || targetOpacity < 180) {
            float r = dpf2(1.9f), extra = dpf2(0.8f);
            badgeRect.set(cx - halfMark - extra, y - r, cx + halfMark + extra, y + r);
            indicatorPaint.setColor(ColorUtils.setAlphaComponent(markOutline, Math.round(170 * alphaFactor)));
            canvas.drawRoundRect(badgeRect, r, r, indicatorPaint);
        }
        badgeRect.set(cx - halfMark, y - dpf2(1.1f), cx + halfMark, y + dpf2(1.1f));
        indicatorPaint.setColor(ColorUtils.setAlphaComponent(accent, Math.round(235 * alphaFactor)));
        canvas.drawRoundRect(badgeRect, dpf2(1.1f), dpf2(1.1f), indicatorPaint);
    }

    private void drawCounter(Canvas canvas, CardItem item, float x, float centerY, float width,
                             boolean compact, int fill, float alpha) {
        float height = Math.max(dp(compact ? 17 : 18.5f),
                badgeTextPaint.descent() - badgeTextPaint.ascent() + dp(3));
        float r = height * 0.5f;
        badgeRect.set(x, centerY - r, x + width, centerY + r);
        badgeBgPaint.setColor(ColorUtils.setAlphaComponent(fill, Math.round(255 * alpha)));
        canvas.drawRoundRect(badgeRect, r, r, badgeBgPaint);
        int preferred = Theme.getColor(Theme.key_chats_unreadCounterText);
        if (item.counterInk == 0 || item.counterFill != fill || item.preferredInk != preferred) {
            item.counterFill = fill;
            item.preferredInk = preferred;
            item.counterInk = CustomUiDrawHelper.readableText(preferred, fill);
        }
        int lipAlpha = Math.round((item.counterInk == Color.WHITE ? 96f : 122f) * alpha);
        if (lipAlpha > 0) {
            float lipStroke = Math.max(1f, dpf2(compact ? 0.65f : 0.75f));
            float lipInset = lipStroke * 0.5f;
            float lipRadius = Math.max(0f, r - lipInset);
            bevelMatrix.setScale(1f, Math.max(1f, height - lipStroke));
            bevelMatrix.postTranslate(0f, badgeRect.top + lipInset);
            badgeLipGradient.setLocalMatrix(bevelMatrix);
            badgeLipPaint.setStrokeWidth(lipStroke);
            badgeLipPaint.setAlpha(lipAlpha);
            canvas.drawRoundRect(badgeRect.left + lipInset, badgeRect.top + lipInset,
                    badgeRect.right - lipInset, badgeRect.bottom - lipInset,
                    lipRadius, lipRadius, badgeLipPaint);
        }
        badgeTextPaint.setColor(ColorUtils.setAlphaComponent(item.counterInk, Math.round(255 * alpha)));
        float baseline = centerY - (badgeTextPaint.ascent() + badgeTextPaint.descent()) * 0.5f;
        canvas.drawText(item.counter, badgeRect.centerX() - item.counterWidth * 0.5f, baseline, badgeTextPaint);
    }

    private void drawExpandedInterior(Canvas canvas, CardItem item, float left, float top, float right, float bottom,
                                      float cardW, float focus, boolean selected, int glowColor, boolean dark, float alpha,
                                      int captionBackdrop, int targetOpacity) {
        boolean rtl = LocaleController.isRTL;
        float badgeW = item.counter == null ? 0f : Math.max(dp(22), item.counterWidth + dp(11));
        float iconR = Math.min(dp(13.5f), (cardW - dp(20) - (item.counter == null ? 0 : badgeW + dp(5))) * 0.5f);
        if (iconR >= dp(8)) {
            float iconCx = rtl ? right - dp(10) - iconR : left + dp(10) + iconR;
            float iconCy = top + dp(23);
            int iconTint = item.accentColor != 0 ? item.accentColor : glowColor;
            iconBgPaint.setColor(ColorUtils.setAlphaComponent(iconTint, Math.round(lerp(32f, 49f, focus) * alpha)));
            canvas.drawCircle(iconCx, iconCy, iconR, iconBgPaint);
            iconRingPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE,
                    Math.round(lerp(dark ? 24f : 38f, dark ? 44f : 74f, focus) * alpha)));
            canvas.drawCircle(iconCx, iconCy, iconR, iconRingPaint);

            if (item.cachedIcon != null) {
                int tint = ColorUtils.blendARGB(iconTint, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), dark ? 0.55f : 0.36f);
                applyIconFilter(item, tint, alpha);
                int half = (int) Math.min(dp(8.5f), iconR * 0.67f);
                item.cachedIcon.setBounds((int) (iconCx - half), (int) (iconCy - half), (int) (iconCx + half), (int) (iconCy + half));
                item.cachedIcon.draw(canvas);
            }
        }

        if (item.counter != null) {
            float x = rtl ? left + dp(10) : right - dp(10) - badgeW;
            int fill = selected ? CustomUiDrawHelper.badgeFill(glowColor) : Theme.getColor(Theme.key_chats_unreadCounterMuted);
            drawCounter(canvas, item, x, top + dp(20), badgeW, false, fill, alpha);
        }

        // Hide only the extra decorative avatars when they would crowd the folder name.
        String title = item.title == null ? "" : item.title;
        float minLabel = Math.min(item.titleWidth, 8f * titlePaint.getTextSize());
        int avCount = Math.min(2, item.avatars.size());
        float avSize = dp(18);
        float avOverlap = dp(12);
        float available = Math.max(0, cardW - dp(22));
        while (avCount > 0 && available - avSize - (avCount - 1) * avOverlap - dp(8) < minLabel) avCount--;
        float avatarsWidth = avCount == 0 ? 0 : avSize + (avCount - 1) * avOverlap + dp(8);
        float avTop = bottom - dp(11) - avSize;
        avatarRingPaint.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : 0xFF1A2233, Math.round(150 * alpha)));
        for (int a = avCount - 1; a >= 0; a--) {
            ImageReceiver ir = item.avatars.get(a);
            float offset = dp(10) + (avCount - 1 - a) * avOverlap;
            float ax = rtl ? left + offset : right - offset - avSize;
            ir.setAlpha(alpha);
            ir.setImageCoords(ax, avTop, avSize, avSize);
            ir.draw(canvas);
            canvas.drawCircle(ax + avSize * 0.5f, avTop + avSize * 0.5f, avSize * 0.5f, avatarRingPaint);
        }

        float start = rtl ? left + dp(10) + avatarsWidth : left + dp(12);
        float end = rtl ? right - dp(12) : right - dp(10) - avatarsWidth;
        int primaryText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int secondaryText = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2);
        int titleColor = focus > 0.52f ? primaryText : ColorUtils.blendARGB(primaryText, secondaryText, 0.35f);
        titlePaint.setColor(ColorUtils.setAlphaComponent(titleColor, Math.round(255 * alpha)));

        float subtitleH = subtitlePaint.descent() - subtitlePaint.ascent();
        float linesHeight = titlePaint.descent() - titlePaint.ascent() + dp(1) + subtitleH;
        boolean showSubtitle = !TextUtils.isEmpty(item.subtitle) && (avCount == 0 || title.length() <= 3)
                && linesHeight <= bottom - top - dp(46);
        if (showSubtitle) {
            item.expandedTitle.draw(canvas, title, start, end, bottom - dp(8) - subtitleH - titlePaint.descent(), titlePaint);
            int detail = ColorUtils.setAlphaComponent(secondaryText, 220);
            if (captionBackdrop != 0) {
                if (item.readableDetail == 0 || item.detailBase != captionBackdrop || item.detailTheme != detail) {
                    item.detailBase = captionBackdrop;
                    item.detailTheme = detail;
                    item.readableDetail = CustomUiDrawHelper.readableText(detail, captionBackdrop);
                }
                float need = Math.min(1f, (CAPTION_FLOOR_ALPHA - targetOpacity) / 42f);
                detail = ColorUtils.blendARGB(detail, item.readableDetail, need);
            }
            subtitlePaint.setColor(ColorUtils.setAlphaComponent(detail, Math.round(Color.alpha(detail) * alpha)));
            item.detail.draw(canvas, item.subtitle, start, end, bottom - dp(7) - subtitlePaint.descent(), subtitlePaint);
        } else {
            float baseline = bottom - dp(20) - (titlePaint.ascent() + titlePaint.descent()) * 0.5f;
            item.expandedTitle.draw(canvas, title, start, end, baseline, titlePaint);
        }
    }

    private void drawCompactPillInterior(Canvas canvas, CardItem item, float left, float top, float right, float bottom,
                                         int glowColor, boolean dark, float alpha, float badgeSpace) {
        boolean rtl = LocaleController.isRTL;
        float cy = (top + bottom) * 0.5f;
        float start = left + dp(12);
        float end = right - dp(12);
        float chevCx = rtl ? left + dp(15) : right - dp(15);
        int primaryText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        chevronPaint.setColor(ColorUtils.setAlphaComponent(primaryText, Math.round(180 * alpha)));
        chevronPath.rewind();
        chevronPath.moveTo(chevCx - dp(4), cy - dp(1.8f));
        chevronPath.lineTo(chevCx, cy + dp(2.2f));
        chevronPath.lineTo(chevCx + dp(4), cy - dp(1.8f));
        canvas.drawPath(chevronPath, chevronPaint);

        if (rtl) start = chevCx + dp(9);
        else end = chevCx - dp(9);
        if (item.counter != null && end - start >= badgeSpace + dp(20)) {
            float badgeW = badgeSpace - dp(7);
            drawCounter(canvas, item, rtl ? start : end - badgeW, cy, badgeW, true, glowColor, alpha);
            if (rtl) start += badgeSpace;
            else end -= badgeSpace;
        }

        String title = item.title == null ? "" : item.title;
        float minLabel = Math.min(item.titleWidth, 3.5f * titlePaint.getTextSize());
        if (item.cachedIcon != null && end - start >= dp(22) + minLabel) {
            int tint = dark ? ColorUtils.blendARGB(glowColor, Color.WHITE, 0.55f) : ColorUtils.blendARGB(glowColor, 0xFF0F172A, 0.45f);
            applyIconFilter(item, tint, alpha);
            int sz = dp(15);
            float cursorX = rtl ? end - sz : start;
            item.cachedIcon.setBounds((int) cursorX, (int) (cy - sz * 0.5f), (int) (cursorX + sz), (int) (cy + sz * 0.5f));
            item.cachedIcon.draw(canvas);
            if (rtl) end -= sz + dp(7);
            else start += sz + dp(7);
        }

        titlePaint.setColor(ColorUtils.setAlphaComponent(primaryText, Math.round(255 * alpha)));
        item.compactTitle.draw(canvas, title, start, end, cy - (titlePaint.ascent() + titlePaint.descent()) * 0.5f, titlePaint);
    }

    private static void applyIconFilter(CardItem item, int color, float alpha) {
        int opaque = color | 0xFF000000;
        if (item.iconFilter == null || item.iconFilterColor != opaque) {
            item.iconFilterColor = opaque;
            item.iconFilter = new PorterDuffColorFilter(opaque, PorterDuff.Mode.MULTIPLY);
        }
        item.cachedIcon.setColorFilter(item.iconFilter);
        item.cachedIcon.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alpha))));
    }
}

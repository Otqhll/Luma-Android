package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Camera;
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
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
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

/**
 * Flagship Liquid-Glass / ColorOS 17 3D Folder Cards Carousel with:
 * - Real live hardware-accelerated backdrop blur inside each rotating 3D glass card & pill
 * - Procedural micro-frost crystal grain & dynamic 3D tilt-tracking specular light sweep
 * - Prismatic iridescent glass rim & per-folder jewel tint palette
 * - Interactive vertical 3D fold-to-pill morph & scroll-reactive 3D fold-away animation
 */
public class FolderCarouselView extends View {

    public static final int ACTION_SELECT_FILTER = 0;
    public static final int ACTION_OPEN_ARCHIVE = 1;
    public static final int ACTION_OPEN_SETUP = 2;
    public static final int ACTION_OPEN_MUSIC = 3;

    private static final int EXPANDED_HEIGHT_DP = 104;
    private static final int COMPACT_HEIGHT_DP = 46;

    public interface Delegate {
        void onCardSelected(int actionType, int filterId);
        void onManageFoldersRequested();
        default void onCarouselScroll(float normalizedPosition, float delta) {
        }
        default void onCarouselHeightChanged() {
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
        final ArrayList<ImageReceiver> avatars = new ArrayList<>(3);
    }

    private final int currentAccount;
    private final Delegate delegate;
    private final ArrayList<CardItem> cards = new ArrayList<>();
    private boolean attached;

    @Nullable
    private GlassSourceRenderNode frostedGlassSource;
    @Nullable
    private ViewGroup glassBlurRootView;
    private final PointF blurOffsetPoint = new PointF();

    private float scrollPosition = 0f;
    private int selectedIndex = 0;
    private ValueAnimator snapAnimator;

    // Interactive fold-to-pill morph state (0 = expanded 3D carousel, 1 = sleek compact glass pill)
    private boolean compactMode = false;
    private boolean measuredCompact = false;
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

    private VelocityTracker velocityTracker;
    private final int touchSlop;
    private float downX;
    private float downY;
    private float lastTouchX;
    private float lastTouchY;
    private int dragAxis = 0; // 0 = undecided, 1 = horizontal, 2 = vertical
    private float dragStartMorph = 0f;
    private boolean longPressTriggered;
    private final Runnable longPressRunnable;

    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noisePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avatarRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subtitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint badgeTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final RectF cardRect = new RectF();
    private final RectF badgeRect = new RectF();
    private final RectF pillTouchRect = new RectF();
    private final RectF collapseHandleRect = new RectF();
    private final Path cardClipPath = new Path();
    private final Path chevronPath = new Path();
    private final Camera camera = new Camera();
    private final Matrix matrix3d = new Matrix();

    public FolderCarouselView(Context context, int currentAccount, Delegate delegate) {
        super(context);
        this.currentAccount = currentAccount;
        this.delegate = delegate;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        borderPaint.setStyle(Paint.Style.STROKE);
        iconRingPaint.setStyle(Paint.Style.STROKE);
        iconRingPaint.setStrokeWidth(dpf2(0.85f));

        titlePaint.setTypeface(AndroidUtilities.bold());
        badgeTextPaint.setTypeface(AndroidUtilities.bold());
        badgeTextPaint.setTextSize(dp(10.5f));

        avatarRingPaint.setStyle(Paint.Style.STROKE);
        avatarRingPaint.setStrokeWidth(dpf2(1.4f));

        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
        chevronPaint.setStrokeWidth(dpf2(1.7f));

        longPressRunnable = () -> {
            if (dragAxis == 0 && delegate != null) {
                longPressTriggered = true;
                try {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                } catch (Exception ignored) {
                }
                delegate.onManageFoldersRequested();
            }
        };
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
        this.compactMode = compact;
        if (morphAnimator != null) {
            morphAnimator.cancel();
        }
        float target = compact ? 1f : 0f;
        if (animated) {
            morphAnimator = ValueAnimator.ofFloat(morphProgress, target);
            morphAnimator.setDuration(compact ? 260 : 300);
            morphAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            morphAnimator.addUpdateListener(a -> {
                morphProgress = (float) a.getAnimatedValue();
                measuredCompact = morphProgress > 0.5f;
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
            measuredCompact = compact;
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
        if (scrollHideAnimator != null) {
            scrollHideAnimator.cancel();
        }
        float target = hidden ? 1f : 0f;
        if (animated) {
            scrollHideAnimator = ValueAnimator.ofFloat(scrollHideProgress, target);
            scrollHideAnimator.setDuration(hidden ? 290 : 360);
            scrollHideAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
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
        touchGlowAnimator.setDuration(active ? 120 : 280);
        touchGlowAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT);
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
        removeCallbacks(longPressRunnable);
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
        if (snapAnimator == null || !snapAnimator.isRunning()) {
            scrollPosition = selectedIndex;
        }
        invalidate();
    }

    public void selectFilterId(int filterId, boolean animated) {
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
        card.unreadCount = unread;
        card.chatCount = total;
    }

    private void populateDefaultAllChatsStats(MessagesController mc, CardItem card) {
        int unread = 0;
        int total = 0;
        ArrayList<TLRPC.Dialog> dialogs = mc.getDialogs(0);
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
        ir.setRoundRadius(dp(10));
        ir.setForUserOrChat(peer, avatarDrawable);
        if (attached) {
            ir.onAttachedToWindow();
        }
        card.avatars.add(ir);
    }

    private void animateToIndex(int targetIndex) {
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        float start = scrollPosition;
        snapAnimator = ValueAnimator.ofFloat(start, targetIndex);
        snapAnimator.setDuration(280);
        snapAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        snapAnimator.addUpdateListener(anim -> {
            float prev = scrollPosition;
            scrollPosition = (float) anim.getAnimatedValue();
            notifyCarouselScroll(scrollPosition - prev);
            invalidate();
        });
        snapAnimator.start();
    }

    private void notifyCarouselScroll(float delta) {
        if (delegate == null || cards.isEmpty()) {
            return;
        }
        float maxIdx = Math.max(1f, cards.size() - 1);
        float norm = (scrollPosition / maxIdx) * 2f - 1f;
        delegate.onCarouselScroll(Math.max(-1f, Math.min(1f, norm)), delta);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (cards.isEmpty() || scrollHideProgress > 0.45f) {
            return false;
        }
        int action = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        if (action == MotionEvent.ACTION_DOWN) {
            if (compactMode && morphProgress > 0.65f && !pillTouchRect.contains(x, y)) {
                return false;
            }
            if (velocityTracker == null) {
                velocityTracker = VelocityTracker.obtain();
            } else {
                velocityTracker.clear();
            }
            velocityTracker.addMovement(event);

            if (snapAnimator != null) snapAnimator.cancel();
            if (morphAnimator != null) morphAnimator.cancel();
            downX = lastTouchX = touchPointX = x;
            downY = lastTouchY = touchPointY = y;
            dragAxis = 0;
            dragStartMorph = morphProgress;
            longPressTriggered = false;
            animateTouchGlow(true);
            postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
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
                float stepPx = Math.max(dp(110), getWidth() * 0.36f);
                float delta = (lastTouchX - x) / stepPx;
                // Elastic rubber-band resistance past ends
                float next = scrollPosition + delta;
                if (next < 0f || next > cards.size() - 1) {
                    next = scrollPosition + delta * 0.35f;
                }
                float prevPos = scrollPosition;
                scrollPosition = Math.max(-0.38f, Math.min(cards.size() - 0.62f, next));
                notifyCarouselScroll(scrollPosition - prevPos);
                lastTouchX = x;
                invalidate();
            } else if (dragAxis == 2) {
                float dragDelta = -dy / dp(64);
                morphProgress = Math.max(0f, Math.min(1f, dragStartMorph + dragDelta));
                lastTouchY = y;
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
            animateTouchGlow(false);
            if (!longPressTriggered) {
                if (dragAxis == 1 && action == MotionEvent.ACTION_UP) {
                    velocityTracker.computeCurrentVelocity(1000);
                    float vx = velocityTracker.getXVelocity();
                    int target;
                    if (compactMode) {
                        if (vx < -280 || (x - downX) < -dp(26)) {
                            target = Math.min(cards.size() - 1, selectedIndex + 1);
                        } else if (vx > 280 || (x - downX) > dp(26)) {
                            target = Math.max(0, selectedIndex - 1);
                        } else {
                            target = selectedIndex;
                        }
                    } else {
                        target = Math.round(scrollPosition - vx / 2500f);
                        target = Math.max(0, Math.min(cards.size() - 1, target));
                    }
                    selectAndNotify(target);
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
                    if (compactMode) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        } catch (Exception ignored) {
                        }
                        setCompactMode(false, true);
                    } else if (collapseHandleRect.contains(x, y)) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        } catch (Exception ignored) {
                        }
                        setCompactMode(true, true);
                    } else {
                        int tapped = findTappedCardIndex(x);
                        if (tapped >= 0 && tapped < cards.size()) {
                            selectAndNotify(tapped);
                        } else {
                            animateToIndex(selectedIndex);
                        }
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
            return true;
        }
        return super.onTouchEvent(event);
    }

    private int findTappedCardIndex(float touchX) {
        float centerX = getWidth() * 0.5f;
        float spacing = Math.min(dp(140), getWidth() * 0.37f);
        int best = -1;
        float bestDist = dp(86);
        for (int i = 0; i < cards.size(); i++) {
            float diff = i - scrollPosition;
            float cx = centerX + diff * spacing;
            float d = Math.abs(touchX - cx);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private void selectAndNotify(int index) {
        CardItem item = cards.get(index);
        try {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Exception ignored) {
        }
        if (item.actionType == ACTION_SELECT_FILTER) {
            selectedIndex = index;
            animateToIndex(index);
            if (delegate != null) {
                delegate.onCardSelected(ACTION_SELECT_FILTER, item.filterId);
            }
        } else {
            animateToIndex(selectedIndex);
            if (delegate != null) {
                delegate.onCardSelected(item.actionType, item.filterId);
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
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

        // Scroll-driven 3D perspective fold-up animation
        if (hide > 0.001f) {
            float pivotX = w * 0.5f;
            float pivotY = dp(4);
            camera.save();
            camera.rotateX(30f * hide);
            camera.getMatrix(matrix3d);
            camera.restore();
            matrix3d.preTranslate(-pivotX, -pivotY);
            matrix3d.postTranslate(pivotX, pivotY - dp(24) * hide);
            canvas.concat(matrix3d);
            float sc = lerp(1f, 0.86f, hide);
            canvas.scale(sc, sc, pivotX, pivotY);
        }

        final float morph = morphProgress;
        final int n = cards.size();
        final int centerNearest = Math.max(0, Math.min(n - 1, Math.round(scrollPosition)));

        float sideVis = Math.max(0f, 1f - morph * 1.45f) * globalAlpha;
        if (sideVis > 0.01f) {
            for (int dist = n; dist >= 1; dist--) {
                int left = centerNearest - dist;
                if (left >= 0 && Math.abs(left - scrollPosition) <= 2.3f) {
                    drawCard(canvas, left, dark, sideVis, morph, false, hasLiveBlur);
                }
                int right = centerNearest + dist;
                if (right < n && Math.abs(right - scrollPosition) <= 2.3f) {
                    drawCard(canvas, right, dark, sideVis, morph, false, hasLiveBlur);
                }
            }
        }

        drawCard(canvas, centerNearest, dark, globalAlpha, morph, true, hasLiveBlur);

        float dotsAlpha = Math.max(0f, 1f - morph * 2.2f) * globalAlpha;
        if (dotsAlpha > 0.02f) {
            drawBottomIndicators(canvas, w, h, dark, dotsAlpha);
        } else {
            collapseHandleRect.setEmpty();
        }

        canvas.restore();
    }

    private void drawBottomIndicators(Canvas canvas, float w, float h, boolean dark, float alpha) {
        int n = cards.size();
        float dotY = h - dp(7);
        float activeW = dp(16);
        float inactiveW = dp(4.5f);
        float gap = dp(5);
        float totalW = activeW + Math.max(0, n - 1) * (inactiveW + gap);
        float startX = (w - totalW) * 0.5f;

        collapseHandleRect.set(w * 0.5f - Math.max(dp(44), totalW * 0.65f), h - dp(20),
                w * 0.5f + Math.max(dp(44), totalW * 0.65f), h + dp(4));

        int activeColor = dark ? 0xE6FFFFFF : 0xCC1B2433;
        int idleColor = dark ? 0x4CFFFFFF : 0x381B2433;

        float x = startX;
        for (int i = 0; i < n; i++) {
            float f = Math.max(0f, 1f - Math.abs(i - scrollPosition));
            float dw = lerp(inactiveW, activeW, f);
            float dh = dp(3.5f);
            int blended = ColorUtils.blendARGB(idleColor, activeColor, f);
            indicatorPaint.setColor(ColorUtils.setAlphaComponent(blended, Math.round(Color.alpha(blended) * alpha)));
            badgeRect.set(x, dotY - dh * 0.5f, x + dw, dotY + dh * 0.5f);
            canvas.drawRoundRect(badgeRect, dh * 0.5f, dh * 0.5f, indicatorPaint);
            x += dw + gap;
        }
    }

    private void drawCard(Canvas canvas, int index, boolean dark, float layerAlpha, float morph,
                          boolean isCenterSlot, boolean hasLiveBlur) {
        CardItem item = cards.get(index);
        float diff = index - scrollPosition;
        float absDiff = Math.abs(diff);

        float w = getWidth();
        float expandedCardW = Math.min(dp(168), w * 0.455f);
        float expandedCardH = dp(82);
        float spacing = Math.min(dp(136), w * 0.36f) * (1f - morph * 0.65f);

        titlePaint.setTextSize(dp(13.5f));
        float pillTitleW = Math.min(dp(150), titlePaint.measureText(item.title != null ? item.title : ""));
        float pillBadgeW = item.unreadCount > 0 ? dp(36) : 0f;
        float compactPillW = Math.max(dp(134), Math.min(w - dp(40), dp(60) + pillTitleW + pillBadgeW));
        float compactPillH = dp(34);

        float cardW = isCenterSlot ? lerp(expandedCardW, compactPillW, morph) : expandedCardW;
        float cardH = isCenterSlot ? lerp(expandedCardH, compactPillH, morph) : expandedCardH;

        float cx = w * 0.5f + diff * spacing;
        float expandedCy = dp(44);
        float compactCy = dp(21);
        float cy = isCenterSlot ? lerp(expandedCy, compactCy, morph) : lerp(expandedCy, compactCy, morph * 0.6f);

        float focus = Math.max(0f, 1f - absDiff);
        float pressDip = (isCenterSlot && touchGlowProgress > 0.01f && dragAxis == 0) ? (1f - 0.025f * touchGlowProgress) : 1f;
        float scale = (isCenterSlot
                ? lerp(0.84f + 0.16f * focus, 1f, morph)
                : (0.82f + 0.14f * focus) * (1f - morph * 0.18f)) * pressDip;
        float alphaFactor = Math.max(0.28f, 1f - absDiff * 0.35f) * layerAlpha;
        float tiltMul = CustomUiConfig.isCustomMode() ? (CustomUiConfig.getFolderTiltPct() / 100f) : 1f;
        float rotY = Math.max(-36f, Math.min(36f, -diff * 17f * tiltMul)) * (1f - morph);
        float foldRotX = isCenterSlot ? (float) Math.sin(morph * Math.PI) * 14f * Math.min(1.2f, Math.max(0.3f, tiltMul)) : morph * 22f;

        canvas.save();

        if (Math.abs(rotY) > 0.1f || Math.abs(foldRotX) > 0.1f) {
            camera.save();
            if (Math.abs(rotY) > 0.1f) camera.rotateY(rotY);
            if (Math.abs(foldRotX) > 0.1f) camera.rotateX(foldRotX);
            camera.getMatrix(matrix3d);
            camera.restore();
            matrix3d.preTranslate(-cx, -cy);
            matrix3d.postTranslate(cx, cy);
            canvas.concat(matrix3d);
        }
        canvas.scale(scale, scale, cx, cy);

        float left = cx - cardW * 0.5f;
        float top = cy - cardH * 0.5f;
        float right = cx + cardW * 0.5f;
        float bottom = cy + cardH * 0.5f;
        cardRect.set(left, top, right, bottom);
        float baseCardRad = CustomUiConfig.isCustomMode()
                ? CustomUiConfig.scaleRadiusPx(CustomUiConfig.getFolderCardRadiusDp())
                : dp(20);
        float radius = lerp(baseCardRad, cardH * 0.5f, isCenterSlot ? morph : 0f);

        if (isCenterSlot) {
            pillTouchRect.set(left - dp(12), top - dp(8), right + dp(12), bottom + dp(10));
        }

        // Soft floating elevation shadow + luminous ambient underglow under active 3D card
        int baseAccentPre = item.accentColor != 0 ? item.accentColor : Theme.getColor(Theme.key_featuredStickers_addButton);
        int glowColPre = (CustomUiConfig.isCustomMode() && CustomUiConfig.getAccentOverride() != 0)
                ? CustomUiConfig.getEffectiveAccent(baseAccentPre) : baseAccentPre;
        if (focus > 0.52f && CustomUiConfig.isCustomMode()) {
            shadowPaint.setColor(ColorUtils.setAlphaComponent(glowColPre, Math.round((dark ? 62 : 34) * focus * alphaFactor)));
            badgeRect.set(left + dp(6), top + dp(8), right - dp(6), bottom + dp(8.5f));
            canvas.drawRoundRect(badgeRect, radius, radius, shadowPaint);
        }
        shadowPaint.setColor(ColorUtils.setAlphaComponent(0xFF000000, Math.round((dark ? 82 : 38) * alphaFactor)));
        badgeRect.set(left + dp(2), top + dp(3.5f), right - dp(2), bottom + dp(5));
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
        int baseStart = dark
                ? ColorUtils.blendARGB(themeBg, Color.WHITE, 0.05f)
                : ColorUtils.blendARGB(themeBg, Color.WHITE, 0.25f);
        int baseEnd = dark
                ? ColorUtils.blendARGB(themeBg, Color.BLACK, 0.14f)
                : ColorUtils.blendARGB(themeBg, Theme.getColor(Theme.key_windowBackgroundGray), 0.35f);
        int targetOpacity = hasLiveBlur
                ? (dark ? (focus > 0.5f ? 148 : 124) : (focus > 0.5f ? 176 : 152))
                : (dark ? (focus > 0.5f ? 214 : 182) : (focus > 0.5f ? 232 : 204));
        if (CustomUiConfig.isCustomMode()) {
            targetOpacity = Math.round(targetOpacity * (CustomUiConfig.getFolderOpacityPct() / 78f));
            targetOpacity = Math.max(60, Math.min(246, targetOpacity));
        }
        int baseAlpha = Math.round(targetOpacity * alphaFactor);
        cardFillPaint.setShader(new LinearGradient(left, top, right, bottom,
                ColorUtils.setAlphaComponent(baseStart, baseAlpha),
                ColorUtils.setAlphaComponent(baseEnd, Math.min(255, baseAlpha + 16)),
                Shader.TileMode.CLAMP));
        canvas.drawRect(cardRect, cardFillPaint);

        // 3. Subtle folder-accent radial tint
        int baseAccent = item.accentColor != 0 ? item.accentColor : Theme.getColor(Theme.key_featuredStickers_addButton);
        int glowColor = (CustomUiConfig.isCustomMode() && CustomUiConfig.getAccentOverride() != 0)
                ? CustomUiConfig.getEffectiveAccent(baseAccent) : baseAccent;
        int glowAlpha = Math.round((focus > 0.52f ? (dark ? 42 : 28) : (dark ? 20 : 14)) * alphaFactor);
        float glareX = left + cardW * Math.max(0.08f, Math.min(0.92f, 0.26f - diff * 0.30f));
        glowPaint.setShader(new RadialGradient(glareX, top + cardH * 0.20f, Math.max(cardW, cardH) * 0.86f,
                ColorUtils.setAlphaComponent(glowColor, glowAlpha),
                0x00000000, Shader.TileMode.CLAMP));
        canvas.drawRect(cardRect, glowPaint);

        // 4. Interactive touch specular highlight under finger
        if (isCenterSlot && touchGlowProgress > 0.02f) {
            glowPaint.setShader(new RadialGradient(touchPointX, touchPointY, cardW * 0.55f,
                    ColorUtils.setAlphaComponent(Color.WHITE, Math.round(32 * touchGlowProgress * alphaFactor)),
                    0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRect(cardRect, glowPaint);
        }

        // 5. Subtle specular highlight across the glass surface
        if (!CustomUiConfig.isCustomMode() || CustomUiConfig.isGlassSpecularSheen()) {
            float sweepShift = -diff * cardW * 0.30f;
            sheenPaint.setShader(new LinearGradient(
                    left + sweepShift, top,
                    left + cardW * 0.65f + sweepShift, bottom,
                    new int[]{
                            ColorUtils.setAlphaComponent(Color.WHITE, Math.round((dark ? 34 : 84) * alphaFactor)),
                            ColorUtils.setAlphaComponent(Color.WHITE, Math.round((dark ? 8 : 20) * alphaFactor)),
                            0x00FFFFFF
                    },
                    new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(cardRect, sheenPaint);
        }

        // 6. Interior content (expanded 3D card <-> compact glass capsule crossfade)
        float expandedContentAlpha = Math.max(0f, 1f - morph * 1.8f) * alphaFactor;
        float compactContentAlpha = isCenterSlot ? Math.max(0f, (morph - 0.35f) / 0.65f) * alphaFactor : 0f;

        if (expandedContentAlpha > 0.02f) {
            drawExpandedInterior(canvas, item, left, top, right, bottom, cardW, focus, glowColor, dark, expandedContentAlpha);
        }
        if (compactContentAlpha > 0.02f) {
            drawCompactPillInterior(canvas, item, left, top, right, bottom, glowColor, dark, compactContentAlpha);
        }

        canvas.restoreToCount(clipSave);

        // 7. Liquid Prism Glass / crystal border rim
        int dividerCol = Theme.getColor(Theme.key_divider);
        borderPaint.setStrokeWidth(dpf2(focus > 0.52f ? 1.28f : 0.85f));
        if (focus > 0.52f) {
            int prismEnd = CustomUiConfig.isEffectiveGlassPrismRim()
                    ? CustomUiDrawHelper.shiftHue(glowColor, 52f)
                    : dividerCol;
            borderPaint.setShader(new LinearGradient(left, top, right, bottom,
                    new int[]{
                            ColorUtils.setAlphaComponent(dark ? Color.WHITE : glowColor, Math.round((dark ? 138 : 132) * alphaFactor)),
                            ColorUtils.setAlphaComponent(glowColor, Math.round(125 * alphaFactor)),
                            ColorUtils.setAlphaComponent(prismEnd, Math.round((CustomUiConfig.isEffectiveGlassPrismRim() ? 105 : 70) * alphaFactor))
                    },
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        } else {
            borderPaint.setShader(null);
            borderPaint.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : dividerCol, Math.round((dark ? 48 : 96) * alphaFactor)));
        }
        float hs = borderPaint.getStrokeWidth() * 0.5f;
        badgeRect.set(left + hs, top + hs, right - hs, bottom - hs);
        canvas.drawRoundRect(badgeRect, radius - hs, radius - hs, borderPaint);

        canvas.restore();
    }

    private void drawExpandedInterior(Canvas canvas, CardItem item, float left, float top, float right, float bottom,
                                      float cardW, float focus, int glowColor, boolean dark, float alpha) {
        float iconCx = left + dp(23);
        float iconCy = top + dp(23);
        float iconR = dp(13.5f);
        iconBgPaint.setColor(ColorUtils.setAlphaComponent(glowColor, Math.round((focus > 0.52f ? 78 : 50) * alpha)));
        canvas.drawCircle(iconCx, iconCy, iconR, iconBgPaint);
        iconRingPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.round((focus > 0.52f ? 102 : 46) * alpha)));
        canvas.drawCircle(iconCx, iconCy, iconR, iconRingPaint);

        if (item.cachedIcon != null) {
            int tint = focus > 0.52f
                    ? (dark ? ColorUtils.blendARGB(glowColor, Color.WHITE, 0.72f) : ColorUtils.blendARGB(glowColor, 0xFF0F172A, 0.45f))
                    : ColorUtils.blendARGB(glowColor, dark ? Color.WHITE : 0xFF1E293B, 0.55f);
            item.cachedIcon.setColorFilter(new PorterDuffColorFilter(
                    ColorUtils.setAlphaComponent(tint, Math.round(255 * alpha)), PorterDuff.Mode.MULTIPLY));
            int half = dp(8.5f);
            item.cachedIcon.setBounds((int) (iconCx - half), (int) (iconCy - half), (int) (iconCx + half), (int) (iconCy + half));
            item.cachedIcon.draw(canvas);
        }

        if (item.unreadCount > 0) {
            String badgeStr = item.unreadCount > 999 ? "999+" : String.valueOf(item.unreadCount);
            float textW = badgeTextPaint.measureText(badgeStr);
            float pillW = Math.max(dp(22), textW + dp(11));
            float pillH = dp(18.5f);
            float bRight = right - dp(10);
            float bTop = top + dp(11);
            badgeRect.set(bRight - pillW, bTop, bRight, bTop + pillH);

            if (focus > 0.52f) {
                badgeBgPaint.setShader(null);
                badgeBgPaint.setColor(ColorUtils.setAlphaComponent(glowColor, Math.round(240 * alpha)));
            } else {
                badgeBgPaint.setShader(null);
                badgeBgPaint.setColor(ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_chats_unreadCounterMuted), Math.round(210 * alpha)));
            }
            canvas.drawRoundRect(badgeRect, pillH * 0.5f, pillH * 0.5f, badgeBgPaint);

            int badgeTextColor = Theme.getColor(Theme.key_chats_unreadCounterText);
            badgeTextPaint.setColor(ColorUtils.setAlphaComponent(badgeTextColor, Math.round(255 * alpha)));
            Paint.FontMetrics fm = badgeTextPaint.getFontMetrics();
            float baseline = badgeRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(badgeStr, badgeRect.centerX() - textW * 0.5f, baseline, badgeTextPaint);
        }

        int avCount = item.avatars.size();
        float avSize = dp(18);
        float avOverlap = dp(12);
        float avRightEdge = right - dp(10);
        float avTop = bottom - dp(11) - avSize;
        avatarRingPaint.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : 0xFF1A2233, Math.round(150 * alpha)));
        for (int a = avCount - 1; a >= 0; a--) {
            ImageReceiver ir = item.avatars.get(a);
            float ax = avRightEdge - avSize - (avCount - 1 - a) * avOverlap;
            ir.setAlpha(alpha);
            ir.setImageCoords(ax, avTop, avSize, avSize);
            ir.draw(canvas);
            canvas.drawCircle(ax + avSize * 0.5f, avTop + avSize * 0.5f, avSize * 0.5f, avatarRingPaint);
        }

        float avatarsWidth = avCount > 0 ? (avSize + (avCount - 1) * avOverlap + dp(8)) : 0;
        float maxTitleW = Math.max(dp(40), cardW - dp(22) - avatarsWidth);

        int primaryText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int secondaryText = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2);
        int titleColor = focus > 0.52f ? primaryText : ColorUtils.blendARGB(primaryText, secondaryText, 0.35f);
        titlePaint.setTextSize(dp(13.5f));
        titlePaint.setColor(ColorUtils.setAlphaComponent(titleColor, Math.round(255 * alpha)));
        CharSequence ellipsized = TextUtils.ellipsize(item.title != null ? item.title : "", titlePaint, maxTitleW, TextUtils.TruncateAt.END);

        boolean showSubtitle = !TextUtils.isEmpty(item.subtitle) && (avCount == 0 || ellipsized.length() <= 3);
        if (showSubtitle) {
            canvas.drawText(ellipsized, 0, ellipsized.length(), left + dp(12), bottom - dp(22), titlePaint);
            subtitlePaint.setTextSize(dp(10.5f));
            subtitlePaint.setColor(ColorUtils.setAlphaComponent(secondaryText, Math.round(220 * alpha)));
            CharSequence ellSub = TextUtils.ellipsize(item.subtitle, subtitlePaint, maxTitleW, TextUtils.TruncateAt.END);
            canvas.drawText(ellSub, 0, ellSub.length(), left + dp(12), bottom - dp(10), subtitlePaint);
        } else {
            canvas.drawText(ellipsized, 0, ellipsized.length(), left + dp(12), bottom - dp(13), titlePaint);
        }
    }

    private void drawCompactPillInterior(Canvas canvas, CardItem item, float left, float top, float right, float bottom,
                                         int glowColor, boolean dark, float alpha) {
        float cy = (top + bottom) * 0.5f;
        float cursorX = left + dp(12);

        if (item.cachedIcon != null) {
            int tint = dark ? ColorUtils.blendARGB(glowColor, Color.WHITE, 0.55f) : ColorUtils.blendARGB(glowColor, 0xFF0F172A, 0.45f);
            item.cachedIcon.setColorFilter(new PorterDuffColorFilter(
                    ColorUtils.setAlphaComponent(tint, Math.round(255 * alpha)), PorterDuff.Mode.MULTIPLY));
            int sz = dp(15);
            item.cachedIcon.setBounds((int) cursorX, (int) (cy - sz * 0.5f), (int) (cursorX + sz), (int) (cy + sz * 0.5f));
            item.cachedIcon.draw(canvas);
            cursorX += sz + dp(7);
        }

        float chevCx = right - dp(15);
        int primaryText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        chevronPaint.setColor(ColorUtils.setAlphaComponent(primaryText, Math.round(180 * alpha)));
        chevronPath.rewind();
        chevronPath.moveTo(chevCx - dp(4), cy - dp(1.8f));
        chevronPath.lineTo(chevCx, cy + dp(2.2f));
        chevronPath.lineTo(chevCx + dp(4), cy - dp(1.8f));
        canvas.drawPath(chevronPath, chevronPaint);

        float rightLimit = chevCx - dp(9);

        if (item.unreadCount > 0) {
            String badgeStr = item.unreadCount > 999 ? "999+" : String.valueOf(item.unreadCount);
            float tw = badgeTextPaint.measureText(badgeStr);
            float pw = Math.max(dp(18), tw + dp(9));
            float ph = dp(17);
            float bLeft = rightLimit - pw;
            badgeRect.set(bLeft, cy - ph * 0.5f, rightLimit, cy + ph * 0.5f);
            badgeBgPaint.setColor(ColorUtils.setAlphaComponent(glowColor, Math.round(230 * alpha)));
            canvas.drawRoundRect(badgeRect, ph * 0.5f, ph * 0.5f, badgeBgPaint);

            badgeTextPaint.setColor(ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_chats_unreadCounterText), Math.round(255 * alpha)));
            Paint.FontMetrics bfm = badgeTextPaint.getFontMetrics();
            canvas.drawText(badgeStr, badgeRect.centerX() - tw * 0.5f, badgeRect.centerY() - (bfm.ascent + bfm.descent) * 0.5f, badgeTextPaint);
            rightLimit = bLeft - dp(7);
        }

        float availW = Math.max(dp(30), rightLimit - cursorX);
        titlePaint.setTextSize(dp(13.5f));
        titlePaint.setColor(ColorUtils.setAlphaComponent(primaryText, Math.round(255 * alpha)));
        CharSequence ell = TextUtils.ellipsize(item.title != null ? item.title : "", titlePaint, availW, TextUtils.TruncateAt.END);
        Paint.FontMetrics tfm = titlePaint.getFontMetrics();
        canvas.drawText(ell, 0, ell.length(), cursorX, cy - (tfm.ascent + tfm.descent) * 0.5f, titlePaint);
    }
}

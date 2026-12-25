package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Components.Premium.LimitReachedBottomSheet.TYPE_ACCOUNTS;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.OptionSelector;
import org.telegram.ui.Components.Premium.LimitReachedBottomSheet;

import java.util.ArrayList;

/**
 * Native Telegram themed Account Switcher Gallery with clean opaque background
 * and guarded swipe-down dismiss that prevents touch leakage to underlying fragments.
 */
public class AccountGalleryActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private LumaScreenPalette.Bindings skin;

    private OptionSelector layoutSelector;
    private FrameLayout profiles;
    private ProfileListView profileList;
    private boolean listMode;
    private AccountCarouselView carouselView;
    private boolean isDismissing = false;
    private boolean hasBackdropWallpaper = false;

    @Override
    public boolean onFragmentCreate() {
        isDismissing = false;
        if (!super.onFragmentCreate()) return false;
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.customUiStyleChangedFork);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.customUiStyleChangedFork);
        super.onFragmentDestroy();
    }

    private void refreshSkin() {
        if (skin != null) skin.use(LumaScreenPalette.from(getResourceProvider()));
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        refreshSkin();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.customUiStyleChangedFork) refreshSkin();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshSkin();
        MainScreenBackground.syncSystemWallpaperWindow(getParentActivity(), false, 0);
        if (carouselView != null && carouselView.isAttachedToWindow()) carouselView.loadAccounts();
        if (profileList != null && profileList.isAttachedToWindow()) profileList.reload();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.AccountGalleryTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1 && !isDismissing) {
                    isDismissing = true;
                    finishFragment();
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        skin = new LumaScreenPalette.Bindings(LumaScreenPalette.from(getResourceProvider()));
        skin.bind(root, (v, p) -> v.setBackgroundColor(hasBackdropWallpaper ? Color.TRANSPARENT : p.page()));

        listMode = !PersonalOption.PROFILE_CARDS.enabled();
        layoutSelector = new OptionSelector(context, index -> {
            if (isDismissing) return;
            PersonalOption.PROFILE_CARDS.setEnabled(index == 0);
            showProfiles(index == 1);
        },
                R.string.ModProfilesCards, R.string.ModProfilesList);
        skin.bind(layoutSelector, (v, p) -> v.refresh(listMode ? 1 : 0, p.rawAccent(), p.surface()));
        root.addView(layoutSelector, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 16, 8, 16, 4));
        profiles = new FrameLayout(context);
        root.addView(profiles, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        showProfiles(listMode);

        FrameLayout bottomBar = new FrameLayout(context);
        bottomBar.setPadding(dp(20), dp(12), dp(20), dp(18));
        skin.bind(bottomBar, (v, p) -> {
            boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
            GradientDrawable barFill = new GradientDrawable();
            barFill.setColor(hasBackdropWallpaper
                    ? ColorUtils.setAlphaComponent(p.surface(), dark ? 216 : 228)
                    : ColorUtils.setAlphaComponent(p.page(), 240));
            GradientDrawable topHairline = new GradientDrawable();
            topHairline.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 26 : 16));
            LayerDrawable barBg = new LayerDrawable(new Drawable[]{barFill, topHairline});
            barBg.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            barBg.setLayerHeight(1, Math.max(1, dp(0.75f)));
            v.setBackground(barBg);
        });

        TextView addAccountBtn = new TextView(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                CustomUiDrawHelper.applyPressBounce(this, pressed);
            }
        };
        addAccountBtn.setText(LocaleController.getString(R.string.AccountGalleryAdd));
        addAccountBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        addAccountBtn.setMinHeight(dp(48));
        addAccountBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
        addAccountBtn.setTypeface(AndroidUtilities.bold());
        addAccountBtn.setGravity(Gravity.CENTER);
        addAccountBtn.setElevation(dpf2(2f));
        skin.bind(addAccountBtn, (v, p) -> {
            int fill = p.accentFill();
            int start = ColorUtils.blendARGB(fill, Color.WHITE, 0.12f);
            int end = ColorUtils.blendARGB(fill, Color.BLACK, 0.12f);
            int ink = CustomUiDrawHelper.contrastText(fill);
            if (ColorUtils.calculateContrast(ink, start) < 4.5 || ColorUtils.calculateContrast(ink, end) < 4.5) {
                start = fill;
                end = fill;
            }
            v.setTextColor(ink);
            GradientDrawable grad = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
            grad.setCornerRadius(dp(16));
            grad.setStroke(Math.max(1, dp(0.75f)), 0x38FFFFFF);
            Drawable ripple = Theme.getRoundRectSelectorDrawable(dp(16), ColorUtils.setAlphaComponent(ink, 42));
            v.setBackground(new LayerDrawable(new Drawable[]{grad, ripple}));
        });
        addAccountBtn.setOnClickListener(v -> {
            if (!isDismissing) {
                CustomUiDrawHelper.performHaptic(v, false);
                onAddAccountClicked();
            }
        });
        bottomBar.addView(addAccountBtn, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        root.addView(bottomBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        FrameLayout surface = LumaSettingsSurface.wrap(this, root, active -> {
            hasBackdropWallpaper = active;
            if (skin != null) {
                skin.update(root);
                skin.update(bottomBar);
                if (carouselView != null) skin.update(carouselView);
            }
        });
        fragmentView = surface;
        return fragmentView;
    }

    private void showProfiles(boolean asList) {
        if (isDismissing) return;
        listMode = asList;
        skin.update(layoutSelector);
        // Attach only the active view. Switching layouts releases the old avatar receivers and listener.
        profiles.removeAllViews();
        Context context = profiles.getContext();
        profileList = asList ? new ProfileListView(context, skin, this::chooseAccount) : null;
        carouselView = asList ? null : new AccountCarouselView(context);
        profiles.addView(asList ? profileList : carouselView,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
    }

    private void chooseAccount(int target) {
        LaunchActivity owner = LaunchActivity.instance;
        int source = UserConfig.selectedAccount;
        if (isDismissing || isPaused() || isFinished || isFinishing()
                || owner == null || owner != getParentActivity() || owner.isFinishing() || owner.isDestroyed()
                || source != getCurrentAccount() || !UserConfig.isValidAccount(source)
                || !ModPrivacy.isVisibleActivatedAccount(target)) return;
        long sourceUserId = UserConfig.getInstance(source).getClientUserId();
        long userId = UserConfig.getInstance(target).getClientUserId();
        triggerDismissSafely();
        if (target != source) {
            AndroidUtilities.runOnUIThread(() -> {
                // The gallery closes normally before this runs. A new host or
                // a more recent selection must not inherit the previous tap.
                if (LaunchActivity.instance == owner && !owner.isFinishing() && !owner.isDestroyed()
                        && source == UserConfig.selectedAccount
                        && sourceUserId == UserConfig.getInstance(source).getClientUserId()
                        && ModPrivacy.isVisibleActivatedAccount(target)
                        && userId == UserConfig.getInstance(target).getClientUserId()) {
                    LaunchActivity.instance.switchToAccount(target, true);
                }
            }, 80);
        }
    }

    private void triggerDismissSafely() {
        if (isDismissing) {
            return;
        }
        isDismissing = true;
        if (carouselView != null) {
            carouselView.setEnabled(false);
        }
        AndroidUtilities.runOnUIThread(this::finishFragment);
    }

    private void onAddAccountClicked() {
        int freeAccounts = 0;
        Integer availableAccount = null;
        for (int a = UserConfig.MAX_ACCOUNT_COUNT - 1; a >= 0; a--) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                freeAccounts++;
                if (availableAccount == null) {
                    availableAccount = a;
                }
            }
        }
        if (!UserConfig.hasPremiumOnAccounts()) {
            freeAccounts -= (UserConfig.MAX_ACCOUNT_COUNT - UserConfig.MAX_ACCOUNT_DEFAULT_COUNT);
        }
        if (freeAccounts > 0 && availableAccount != null) {
            presentFragment(new LoginActivity(availableAccount));
        } else if (getContext() != null) {
            showDialog(new LimitReachedBottomSheet(this, getContext(), TYPE_ACCOUNTS, currentAccount, null));
        }
    }

    private static class AccountCard {
        int accountNum;
        ProfileLabel displayName, handle, phone, action;
        int avatarColor;
        LinearGradient cover;
        RadialGradient ambientGlow;
        float coverWidth, coverHeight;
        boolean isCurrent;
        ImageReceiver avatarReceiver;
        final RectF applyBtnBounds = new RectF();
    }

    private class AccountCarouselView extends View {
        private final ArrayList<AccountCard> items = new ArrayList<>();
        private boolean attached;
        private int accent, surface, activeFill, activeText, buttonFill, actionText, secondaryText;
        private int dotActive, dotInactive, dotTrayFill, dotTrayRim;
        private boolean darkSurface;
        private float scrollPos = 0f;
        private int activeIdx = 0;
        private ValueAnimator animator;

        private VelocityTracker velocityTracker;
        private final int touchSlop;
        private float downX;
        private float downY;
        private float lastX;
        private int dragMode = 0; // 0 = undecided, 1 = horizontal, 2 = vertical dismiss, 3 = non-tap
        private boolean actionPressed = false;
        private float dismissOffsetY = 0f;
        private ValueAnimator dismissSnapAnim;

        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint avatarRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix coverMatrix = new Matrix();
        private final Matrix glowMatrix = new Matrix();
        private static final float[] GLOW_STOPS = {0f, 0.52f, 1f};
        private final int[] glowColors = new int[3];
        private final float[] glowHsl = new float[3];
        private final LinearGradient coverSheen = new LinearGradient(
                0f, 0f, 0f, 1f,
                new int[]{0x42FFFFFF, 0x12FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);
        private final Path coverPath = new Path();
        private final Path tick = new Path();
        private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint subPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint btnPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final ProfileLabel.Ellipsizer fitName = ellipsizer(namePaint);
        private final ProfileLabel.Ellipsizer fitDetail = ellipsizer(subPaint);
        private final ProfileLabel.Ellipsizer fitAction = ellipsizer(btnPaint);
        private final ProfileLabel empty = new ProfileLabel(LocaleController.getString(R.string.AccountGalleryEmpty), fitDetail);
        private final RectF cardRect = new RectF();
        private final RectF tmpRect = new RectF();
        private final RectF btnRect = new RectF();
        private final SharedPreferences.OnSharedPreferenceChangeListener privacyListener = (prefs, key) -> {
            // Discard both the photo and stale touch targets when masking changes.
            if (ModPrivacy.affectsPrivacy(key)) loadAccounts();
        };

        AccountCarouselView(Context context) {
            super(context);
            setFocusable(true);
            setClickable(true);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dpf2(1f));
            avatarRimPaint.setStyle(Paint.Style.STROKE);
            badgePaint.setStrokeWidth(dpf2(2));
            badgePaint.setStrokeCap(Paint.Cap.ROUND);
            badgePaint.setStrokeJoin(Paint.Join.ROUND);
            tick.moveTo(-dpf2(4), 0);
            tick.lineTo(-dpf2(1), dpf2(3));
            tick.lineTo(dpf2(5), -dpf2(3));

            namePaint.setTypeface(AndroidUtilities.bold());
            namePaint.setTextAlign(Paint.Align.CENTER);
            subPaint.setTextAlign(Paint.Align.CENTER);
            btnPaint.setTypeface(AndroidUtilities.bold());
            btnPaint.setTextAlign(Paint.Align.CENTER);
            skin.bind(this, AccountCarouselView::applyPalette);
        }

        private void applyPalette(LumaScreenPalette p) {
            accent = p.rawAccent();
            surface = p.surface();
            darkSurface = ColorUtils.calculateLuminance(surface) <= 0.45;
            activeFill = ColorUtils.blendARGB(surface, accent, .13f);
            activeText = CustomUiDrawHelper.readableText(accent, activeFill);
            buttonFill = p.accentFill();
            actionText = p.onAccent();
            secondaryText = p.surfaceSecondary();
            dotTrayFill = ColorUtils.setAlphaComponent(surface, darkSurface ? 204 : 224);
            dotTrayRim = ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK, darkSurface ? 38 : 24);
            int trayContrastBg = ColorUtils.compositeColors(dotTrayFill, darkSurface ? Color.WHITE : Color.BLACK);
            dotActive = CustomUiDrawHelper.ensureContrast(p.accentFill(),
                    hasBackdropWallpaper ? trayContrastBg : p.page(), 3.0);
            dotInactive = ColorUtils.setAlphaComponent(
                    hasBackdropWallpaper ? p.surfaceSecondary() : p.secondary(), darkSurface ? 122 : 100);
            for (AccountCard card : items) {
                card.cover = null;
                card.ambientGlow = null;
            }
            // Keep the focused card and its receiver: a paint change is not an account reload.
            invalidate();
        }

        private ProfileLabel.Ellipsizer ellipsizer(TextPaint paint) {
            return (text, width) -> TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END);
        }

        private void updateLabels(AccountCard card, TLRPC.User user) {
            card.displayName = new ProfileLabel(ModPrivacy.getProfileName(card.accountNum, user), fitName);
            String username = user == null || ModPrivacy.hideSensitiveUsername() ? null : UserObject.getPublicUsername(user);
            card.handle = new ProfileLabel(TextUtils.isEmpty(username) ? "" : "@" + username, fitDetail);
            card.phone = new ProfileLabel(ModPrivacy.getAccountPhone(user), fitDetail);
        }

        private void loadAccounts() {
            detachReceivers();
            items.clear();
            if (animator != null) animator.cancel();
            if (dismissSnapAnim != null) dismissSnapAnim.cancel();
            dismissOffsetY = 0f;
            dragMode = 0;
            actionPressed = false;
            if (velocityTracker != null) {
                velocityTracker.recycle();
                velocityTracker = null;
            }
            activeIdx = 0;
            scrollPos = 0;

            ArrayList<Integer> accountNums = new ArrayList<>();
            ModPrivacy.collectVisibleAccountNumbers(accountNums);

            for (int i = 0; i < accountNums.size(); i++) {
                int acc = accountNums.get(i);
                TLRPC.User user = UserConfig.getInstance(acc).getCurrentUser();
                if (user == null) {
                    continue;
                }
                AccountCard card = new AccountCard();
                card.accountNum = acc;
                updateLabels(card, user);
                card.isCurrent = (acc == UserConfig.selectedAccount);
                card.action = new ProfileLabel(LocaleController.getString(card.isCurrent
                        ? R.string.AccountGalleryActive : R.string.AccountGallerySwitch), fitAction);

                ImageReceiver ir = new ImageReceiver(this);
                ir.setInvalidateAll(true);
                ir.setRoundRadius(dp(48));
                AvatarDrawable ad = new AvatarDrawable();
                ModPrivacy.bindAvatar(ir, ad, acc, user);
                card.avatarColor = ColorUtils.setAlphaComponent(ad.getColor(), 255);
                if (attached) {
                    ir.onAttachedToWindow();
                }
                card.avatarReceiver = ir;

                if (card.isCurrent) {
                    activeIdx = items.size();
                    scrollPos = activeIdx;
                }
                items.add(card);
            }
            setClickable(!items.isEmpty());
            setContentDescription(items.isEmpty() ? LocaleController.getString(R.string.AccountGalleryEmpty) : null);
            sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            invalidate();
        }

        private void detachReceivers() {
            if (!attached) {
                return;
            }
            for (int i = 0; i < items.size(); i++) {
                items.get(i).avatarReceiver.onDetachedFromWindow();
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            MessagesController.getGlobalMainSettings().registerOnSharedPreferenceChangeListener(privacyListener);
            attached = true;
            loadAccounts();
        }

        @Override
        protected void onDetachedFromWindow() {
            MessagesController.getGlobalMainSettings().unregisterOnSharedPreferenceChangeListener(privacyListener);
            detachReceivers();
            super.onDetachedFromWindow();
            attached = false;
            if (animator != null) animator.cancel();
            if (dismissSnapAnim != null) dismissSnapAnim.cancel();
            if (velocityTracker != null) {
                velocityTracker.recycle();
                velocityTracker = null;
            }
        }

        private void snapTo(int idx) {
            int oldIndex = activeIdx;
            activeIdx = Math.max(0, Math.min(items.size() - 1, idx));
            if (oldIndex != activeIdx) {
                sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
            }
            if (animator != null) {
                animator.cancel();
            }
            if (scrollPos == activeIdx || !SharedConfig.animationsEnabled()) {
                scrollPos = activeIdx;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(scrollPos, activeIdx);
            animator.setDuration(240);
            animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            animator.addUpdateListener(a -> {
                scrollPos = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            // Strict guard: consume all remaining events once dismiss has started
            if (isDismissing) {
                return true;
            }
            if (items.isEmpty()) {
                return false;
            }
            int action = event.getActionMasked();
            if (velocityTracker == null && action != MotionEvent.ACTION_DOWN) {
                // A privacy change may have replaced the card under this gesture.
                return true;
            }
            if (velocityTracker == null) {
                velocityTracker = VelocityTracker.obtain();
            }
            velocityTracker.addMovement(event);

            float x = event.getX();
            float y = event.getY();

            if (action == MotionEvent.ACTION_DOWN) {
                if (animator != null) animator.cancel();
                if (dismissSnapAnim != null && dismissSnapAnim.isRunning()) {
                    dismissSnapAnim.cancel();
                    dismissOffsetY = 0;
                    invalidate();
                }
                downX = lastX = x;
                downY = y;
                dragMode = 0;
                if (items.isEmpty()) return false;
                int center = Math.max(0, Math.min(items.size() - 1, Math.round(scrollPos)));
                actionPressed = items.get(center).applyBtnBounds.contains(x, y);
                if (actionPressed) invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                if (dragMode == 0) dragMode = 3;
                if (actionPressed) {
                    actionPressed = false;
                    invalidate();
                }
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (dragMode == 0 && (Math.abs(x - downX) > touchSlop || Math.abs(y - downY) > touchSlop)) {
                    if (actionPressed) {
                        actionPressed = false;
                        invalidate();
                    }
                    if (Math.abs(x - downX) >= Math.abs(y - downY) * 0.9f) {
                        dragMode = 1;
                    } else if (y > downY) {
                        dragMode = 2;
                    } else {
                        dragMode = 3;
                    }
                    if (dragMode != 0 && getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                if (dragMode == 1) {
                    float cardStep = cardSpacing();
                    scrollPos = Math.max(-0.25f, Math.min(items.size() - 0.75f, scrollPos + (lastX - x) / cardStep));
                    lastX = x;
                    invalidate();
                } else if (dragMode == 2) {
                    dismissOffsetY = Math.max(0f, y - downY);
                    invalidate();
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (actionPressed) {
                    actionPressed = false;
                    invalidate();
                }
                if (dragMode == 1 && action == MotionEvent.ACTION_UP) {
                    velocityTracker.computeCurrentVelocity(1000);
                    float vx = velocityTracker.getXVelocity();
                    int next = Math.round(scrollPos - Math.max(-1f, Math.min(1f, vx / (2600f * AndroidUtilities.density))));
                    snapTo(next);
                } else if (dragMode == 2) {
                    velocityTracker.computeCurrentVelocity(1000);
                    float vy = velocityTracker.getYVelocity();
                    if (action == MotionEvent.ACTION_UP && (dismissOffsetY > dp(100) || vy > 680f * AndroidUtilities.density)) {
                        if (velocityTracker != null) {
                            velocityTracker.recycle();
                            velocityTracker = null;
                        }
                        dragMode = 0;
                        triggerDismissSafely();
                        return true;
                    } else if (SharedConfig.animationsEnabled()) {
                        dismissSnapAnim = ValueAnimator.ofFloat(dismissOffsetY, 0f);
                        dismissSnapAnim.setDuration(220);
                        dismissSnapAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                        dismissSnapAnim.addUpdateListener(a -> {
                            dismissOffsetY = (float) a.getAnimatedValue();
                            invalidate();
                        });
                        dismissSnapAnim.start();
                    } else {
                        dismissOffsetY = 0;
                        invalidate();
                    }
                } else if (dragMode == 0 && action == MotionEvent.ACTION_UP
                        && Math.abs(x - downX) <= touchSlop && Math.abs(y - downY) <= touchSlop) {
                    handleTap(x, y);
                } else {
                    snapTo(activeIdx);
                }
                if (velocityTracker != null) {
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                dragMode = 0;
                return true;
            }
            return true;
        }

        private void handleTap(float x, float y) {
            if (isDismissing) {
                return;
            }
            int center = Math.max(0, Math.min(items.size() - 1, Math.round(scrollPos)));
            AccountCard centerCard = items.get(center);
            if (centerCard.applyBtnBounds.contains(downX, downY) && centerCard.applyBtnBounds.contains(x, y)) {
                activeIdx = center;
                performClick();
                return;
            }
            float mid = getWidth() * 0.5f;
            float side = cardWidth() * 0.5f;
            if (x < mid - side && center > 0) {
                snapTo(center - 1);
            } else if (x > mid + side && center < items.size() - 1) {
                snapTo(center + 1);
            } else {
                snapTo(center);
            }
        }

        @Override
        public boolean performClick() {
            if (isDismissing || items.isEmpty()) return false;
            AccountCard card = items.get(activeIdx);
            if (!ModPrivacy.isVisibleActivatedAccount(card.accountNum)) {
                loadAccounts();
                return false;
            }
            super.performClick();
            chooseAccount(card.accountNum);
            return true;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (items.isEmpty()) return;
            AccountCard card = items.get(activeIdx);
            info.setClassName("android.widget.Button");
            info.setContentDescription(card.displayName.text + ", " + card.action.text + ", "
                    + LocaleController.formatString(R.string.Of, activeIdx + 1, items.size()));
            info.setScrollable(items.size() > 1);
            if (activeIdx > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if (activeIdx + 1 < items.size()) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        }

        private boolean moveSelection(int delta) {
            int target = activeIdx + delta;
            if (isDismissing || target < 0 || target >= items.size()) return false;
            snapTo(target);
            return true;
        }

        @Override
        public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return moveSelection(1);
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return moveSelection(-1);
            return super.performAccessibilityAction(action, arguments);
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return moveSelection(1);
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return moveSelection(-1);
            return super.onKeyDown(keyCode, event);
        }

        private float cardSpacing() {
            return cardWidth() + dp(5);
        }

        private boolean showDots() {
            return items.size() > 1 && getHeight() >= dp(148);
        }

        private float cardHeight() {
            return Math.max(1f, Math.min(getHeight() - dp(showDots() ? 50 : 16), dp(338)));
        }

        private float cardWidth() {
            return Math.min(getWidth() * (items.size() > 1 ? 0.78f : 0.88f),
                    dp(cardHeight() < dp(260) ? 408 : 314));
        }

        private float cardCenterY() {
            return (getHeight() - (showDots() ? dp(34) : 0)) * 0.5f + dismissOffsetY * 0.75f;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            if (items.isEmpty()) {
                subPaint.setColor(skin.colors().secondary());
                subPaint.setTextSize(dp(15));
                drawLabel(canvas, empty, subPaint,
                        getWidth() * 0.5f, getHeight() * 0.5f, getWidth() - dp(32));
                return;
            }
            int n = items.size();
            int nearest = Math.max(0, Math.min(n - 1, Math.round(scrollPos)));
            if (nearest - 1 >= 0) {
                drawAmbientGlow(canvas, nearest - 1);
            }
            if (nearest + 1 < n) {
                drawAmbientGlow(canvas, nearest + 1);
            }
            drawAmbientGlow(canvas, nearest);
            for (int d = n; d >= 1; d--) {
                if (nearest - d >= 0) {
                    drawProfileCard(canvas, nearest - d);
                }
                if (nearest + d < n) {
                    drawProfileCard(canvas, nearest + d);
                }
            }
            drawProfileCard(canvas, nearest);

            if (showDots()) {
                drawPaginationDots(canvas, n);
            }
        }

        private void drawPaginationDots(Canvas canvas, int n) {
            final float dotMinW = dpf2(6f);
            final float dotMaxW = dpf2(18f);
            final float dotGap = dpf2(6f);
            final float halfH = dpf2(3f);
            final float dotY = cardCenterY() + cardHeight() * 0.5f + dpf2(22f);

            float totalW = (n - 1) * dotGap;
            for (int i = 0; i < n; i++) {
                float raw = Math.max(0f, 1f - Math.abs(i - scrollPos));
                float f = raw * raw * (3f - 2f * raw);
                totalW += lerp(dotMinW, dotMaxW, f);
            }
            float startX = (getWidth() - totalW) * 0.5f;

            if (hasBackdropWallpaper) {
                float padH = dpf2(8f);
                float padV = dpf2(4.5f);
                float trayR = halfH + padV;
                tmpRect.set(startX - padH, dotY - trayR, startX + totalW + padH, dotY + trayR);
                dotPaint.setColor(dotTrayFill);
                canvas.drawRoundRect(tmpRect, trayR, trayR, dotPaint);
                float rimW = Math.max(1f, dpf2(0.75f));
                float rimHalf = rimW * 0.5f;
                borderPaint.setStrokeWidth(rimW);
                borderPaint.setColor(dotTrayRim);
                tmpRect.inset(rimHalf, rimHalf);
                canvas.drawRoundRect(tmpRect, Math.max(0f, trayR - rimHalf), Math.max(0f, trayR - rimHalf), borderPaint);
            }

            float cursorX = startX;
            final float glowOuter = dpf2(3.2f);
            final float glowInner = dpf2(1.4f);
            final float glintInset = dpf2(2.2f);
            final float glintH = Math.max(1f, dpf2(1f));
            for (int i = 0; i < n; i++) {
                float raw = Math.max(0f, 1f - Math.abs(i - scrollPos));
                float f = raw * raw * (3f - 2f * raw);
                float dotW = lerp(dotMinW, dotMaxW, f);

                if (f > 0.01f) {
                    dotPaint.setColor(ColorUtils.setAlphaComponent(dotActive,
                            Math.round((darkSurface ? 46 : 30) * f)));
                    tmpRect.set(cursorX - glowOuter, dotY - halfH - glowOuter,
                            cursorX + dotW + glowOuter, dotY + halfH + glowOuter);
                    canvas.drawRoundRect(tmpRect, halfH + glowOuter, halfH + glowOuter, dotPaint);

                    dotPaint.setColor(ColorUtils.setAlphaComponent(dotActive,
                            Math.round((darkSurface ? 60 : 40) * f)));
                    tmpRect.set(cursorX - glowInner, dotY - halfH - glowInner,
                            cursorX + dotW + glowInner, dotY + halfH + glowInner);
                    canvas.drawRoundRect(tmpRect, halfH + glowInner, halfH + glowInner, dotPaint);
                }

                dotPaint.setColor(ColorUtils.blendARGB(dotInactive, dotActive, f));
                tmpRect.set(cursorX, dotY - halfH, cursorX + dotW, dotY + halfH);
                canvas.drawRoundRect(tmpRect, halfH, halfH, dotPaint);

                if (f > 0.25f && dotW > glintInset * 2f + dpf2(2f)) {
                    float glintTop = dotY - halfH + dpf2(0.9f);
                    dotPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.round(70 * f)));
                    tmpRect.set(cursorX + glintInset, glintTop, cursorX + dotW - glintInset, glintTop + glintH);
                    canvas.drawRoundRect(tmpRect, glintH * 0.5f, glintH * 0.5f, dotPaint);
                }
                cursorX += dotW + dotGap;
            }
        }

        private void drawAmbientGlow(Canvas canvas, int idx) {
            AccountCard card = items.get(idx);
            float offset = idx - scrollPos;
            float focus = 1f - Math.abs(offset);
            if (focus <= 0.02f) return;
            float dismissFade = Math.max(0f, 1f - dismissOffsetY / Math.max(1f, dp(220)));
            if (dismissFade <= 0.01f) return;
            float eased = focus * focus * (3f - 2f * focus) * dismissFade;
            if (card.ambientGlow == null) {
                int hue = ColorUtils.blendARGB(card.avatarColor, accent, 0.28f);
                ColorUtils.colorToHSL(hue, glowHsl);
                if (glowHsl[1] >= 0.08f) {
                    glowHsl[1] = Math.max(0.38f, Math.min(0.88f, glowHsl[1]));
                }
                glowHsl[2] = darkSurface
                        ? Math.max(0.46f, Math.min(0.72f, glowHsl[2]))
                        : Math.max(0.38f, Math.min(0.62f, glowHsl[2]));
                hue = ColorUtils.HSLToColor(glowHsl);
                int centerAlpha = darkSurface
                        ? (hasBackdropWallpaper ? 46 : 56)
                        : (hasBackdropWallpaper ? 28 : 38);
                int midAlpha = darkSurface
                        ? (hasBackdropWallpaper ? 18 : 24)
                        : (hasBackdropWallpaper ? 10 : 16);
                glowColors[0] = ColorUtils.setAlphaComponent(hue, centerAlpha);
                glowColors[1] = ColorUtils.setAlphaComponent(hue, midAlpha);
                glowColors[2] = ColorUtils.setAlphaComponent(hue, 0);
                card.ambientGlow = new RadialGradient(0f, 0f, 1f, glowColors, GLOW_STOPS, Shader.TileMode.CLAMP);
            }
            float cardW = cardWidth();
            float cardH = cardHeight();
            float cx = getWidth() * 0.5f + offset * cardSpacing();
            float cy = cardCenterY() - cardH * 0.06f;
            float rx = cardW * 0.72f;
            float ry = cardH * 0.64f;
            glowMatrix.setScale(rx, ry);
            glowMatrix.postTranslate(cx, cy);
            card.ambientGlow.setLocalMatrix(glowMatrix);
            glowPaint.setShader(card.ambientGlow);
            glowPaint.setAlpha(Math.round(255f * eased));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, glowPaint);
        }

        private void drawProfileCard(Canvas canvas, int idx) {
            AccountCard card = items.get(idx);
            float offset = idx - scrollPos;
            float abs = Math.abs(offset);
            if (abs > 2.2f) {
                return;
            }

            float focus = Math.max(0f, 1f - abs);
            float cardW = cardWidth();
            float cardH = cardHeight();
            float scale = lerp(0.9f, 1f, focus);
            float cx = getWidth() * 0.5f + offset * cardSpacing();
            if (cx + cardW / 2 < 0 || cx - cardW / 2 > getWidth()) return;
            float cy = cardCenterY();
            float radius = Math.min(dp(24), cardH * 0.25f);

            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(scale, scale);
            cardRect.set(-cardW / 2, -cardH / 2, cardW / 2, cardH / 2);

            // Two-layer ambient + tight contact shadow for unmistakable depth on light and dark themes.
            float shadowAlpha = lerp(0.45f, 1f, focus);
            float ambExpand = dpf2(1.5f);
            float ambDy = dpf2(5f);
            shadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK,
                    Math.round((darkSurface ? 56 : 22) * shadowAlpha)));
            tmpRect.set(cardRect.left - ambExpand, cardRect.top + ambDy - ambExpand * 0.5f,
                    cardRect.right + ambExpand, cardRect.bottom + ambDy + ambExpand * 0.5f);
            canvas.drawRoundRect(tmpRect, radius + ambExpand, radius + ambExpand, shadowPaint);

            float tightDy = dpf2(1.6f);
            shadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK,
                    Math.round((darkSurface ? 40 : 14) * shadowAlpha)));
            tmpRect.set(cardRect.left, cardRect.top + tightDy, cardRect.right, cardRect.bottom + tightDy);
            canvas.drawRoundRect(tmpRect, radius, radius, shadowPaint);

            int baseFill = hasBackdropWallpaper
                    ? ColorUtils.setAlphaComponent(surface, Math.round(lerp(206, 244, focus)))
                    : ColorUtils.blendARGB(skin.colors().page(), surface, lerp(0.55f, 1f, focus));
            cardPaint.setColor(baseFill);
            canvas.drawRoundRect(cardRect, radius, radius, cardPaint);
            if (cardH >= dp(264)) drawCover(canvas, card, radius, focus);

            if (card.isCurrent) {
                float stroke = dpf2(1.8f);
                float inset = stroke * 0.5f;
                borderPaint.setStrokeWidth(stroke);
                borderPaint.setColor(ColorUtils.setAlphaComponent(buttonFill, Math.round(lerp(110, 232, focus))));
                tmpRect.set(cardRect.left + inset, cardRect.top + inset, cardRect.right - inset, cardRect.bottom - inset);
                canvas.drawRoundRect(tmpRect, Math.max(0f, radius - inset), Math.max(0f, radius - inset), borderPaint);
            } else {
                float stroke = Math.max(1f, dpf2(0.75f));
                float inset = stroke * 0.5f;
                borderPaint.setStrokeWidth(stroke);
                borderPaint.setColor(ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK,
                        darkSurface ? 32 : 24));
                tmpRect.set(cardRect.left + inset, cardRect.top + inset, cardRect.right - inset, cardRect.bottom - inset);
                canvas.drawRoundRect(tmpRect, Math.max(0f, radius - inset), Math.max(0f, radius - inset), borderPaint);
            }

            // Reserve the action area first, then fit the avatar and text above it.
            float inset = cardH < dp(260) ? dp(12) : dp(20);
            float buttonH = Math.min(dp(48), cardH * 0.42f);
            float buttonBottom = cardRect.bottom - Math.min(inset, cardH * 0.08f);
            tmpRect.set(cardRect.left + inset, buttonBottom - buttonH, cardRect.right - inset, buttonBottom);
            if (focus > 0.8f) {
                card.applyBtnBounds.set(cx + tmpRect.left * scale, cy + tmpRect.top * scale,
                        cx + tmpRect.right * scale, cy + tmpRect.bottom * scale);
            } else {
                card.applyBtnBounds.setEmpty();
            }

            // Do not display identifiers on the partially visible neighbouring cards.
            if (focus > 0.28f) {
                float visibility = Math.min(1f, (focus - 0.28f) * 2.2f);
                drawIdentity(canvas, card, tmpRect.top, visibility);
                boolean pressed = actionPressed && idx == activeIdx && focus > 0.8f;
                canvas.save();
                if (pressed) {
                    canvas.scale(0.97f, 0.97f, tmpRect.centerX(), tmpRect.centerY());
                }
                btnRect.set(tmpRect);
                int fill = card.isCurrent ? activeFill : buttonFill;
                if (pressed) fill = ColorUtils.blendARGB(fill, darkSurface ? Color.WHITE : Color.BLACK, 0.08f);
                pillPaint.setColor(fill);
                pillPaint.setAlpha(Math.round(255 * visibility));
                canvas.drawRoundRect(btnRect, dp(16), dp(16), pillPaint);
                float borderW = Math.max(1f, dpf2(0.75f));
                float borderHalf = borderW * 0.5f;
                borderPaint.setStrokeWidth(borderW);
                borderPaint.setColor(ColorUtils.setAlphaComponent(
                        card.isCurrent ? buttonFill : Color.WHITE,
                        Math.round((card.isCurrent ? 64 : 52) * visibility)));
                canvas.drawRoundRect(btnRect.left + borderHalf, btnRect.top + borderHalf,
                        btnRect.right - borderHalf, btnRect.bottom - borderHalf,
                        Math.max(0f, dp(16) - borderHalf), Math.max(0f, dp(16) - borderHalf), borderPaint);
                btnPaint.setColor(card.isCurrent ? activeText : actionText);
                btnPaint.setAlpha(Math.round(255 * visibility));
                btnPaint.setTextSize(Math.min(dpf2(15), buttonH * 0.46f));
                drawLabel(canvas, card.action, btnPaint, 0, btnRect.centerY(), btnRect.width() - dp(12));
                canvas.restore();
            }
            canvas.restore();
        }

        private void drawCover(Canvas canvas, AccountCard card, float radius, float focus) {
            float width = cardRect.width();
            float height = cardRect.height();
            float depth = height * 0.28f;
            if (card.cover == null || card.coverWidth != width || card.coverHeight != height) {
                card.coverWidth = width;
                card.coverHeight = height;
                int left = ColorUtils.blendARGB(card.avatarColor, accent, 0.18f);
                int right = ColorUtils.blendARGB(accent, card.avatarColor, 0.30f);
                card.cover = new LinearGradient(cardRect.left, cardRect.top, cardRect.right, cardRect.top + depth,
                        ColorUtils.blendARGB(surface, left, 0.9f), ColorUtils.blendARGB(surface, right, 0.68f),
                        Shader.TileMode.CLAMP);
            }
            canvas.save();
            coverPath.rewind();
            coverPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
            canvas.clipPath(coverPath);
            canvas.translate(0, cardRect.top);
            // The curve meets the avatar, leaving the account labels on a solid background.
            coverPath.rewind();
            coverPath.moveTo(cardRect.left, 0);
            coverPath.lineTo(cardRect.right, 0);
            coverPath.lineTo(cardRect.right, depth * 0.86f);
            coverPath.quadTo(0, depth * 1.18f, cardRect.left, depth * 0.86f);
            coverPath.close();
            canvas.clipPath(coverPath);
            canvas.translate(0, -cardRect.top);
            coverPaint.setShader(card.cover);
            coverPaint.setAlpha(Math.round(lerp(158, 255, focus)));
            canvas.drawRect(cardRect, coverPaint);
            coverPaint.setShader(null);
            coverPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, 18));
            for (int i = 0; i < 3; i++) {
                float r = depth * (0.76f + i * 0.32f);
                canvas.drawCircle(cardRect.right - width * 0.08f, cardRect.top - depth * 0.32f, r, coverPaint);
            }
            coverPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, 14));
            canvas.drawCircle(cardRect.left, cardRect.top + depth * 1.32f, depth, coverPaint);
            coverMatrix.setScale(width, depth * 1.1f);
            coverMatrix.postTranslate(cardRect.left, cardRect.top);
            coverSheen.setLocalMatrix(coverMatrix);
            sheenPaint.setShader(coverSheen);
            sheenPaint.setAlpha(Math.round(lerp(90, 210, focus)));
            canvas.drawRect(cardRect.left, cardRect.top, cardRect.right, cardRect.top + depth * 1.1f, sheenPaint);
            canvas.restore();
        }

        private void drawCurrentBadge(Canvas canvas, float x, float y, float opacity) {
            canvas.save();
            canvas.translate(x, y);
            int alpha = Math.round(opacity * 255);
            badgePaint.setStyle(Paint.Style.FILL);
            badgePaint.setColor(surface);
            badgePaint.setAlpha(alpha);
            canvas.drawCircle(0, 0, dp(13), badgePaint);
            badgePaint.setColor(buttonFill);
            badgePaint.setAlpha(alpha);
            canvas.drawCircle(0, 0, dp(10.5f), badgePaint);
            badgePaint.setStyle(Paint.Style.STROKE);
            badgePaint.setColor(actionText);
            badgePaint.setAlpha(alpha);
            canvas.drawPath(tick, badgePaint);
            canvas.restore();
        }

        private void drawIdentity(Canvas canvas, AccountCard card, float bottom, float opacity) {
            float room = bottom - cardRect.top;
            float centerY = (cardRect.top + bottom) * 0.5f;
            boolean compact = room < dp(196);
            int lines = Math.min(2, Math.max(0, (int) ((room - dp(38)) / dp(21))));
            boolean handle = lines > 0 && !card.handle.text.isEmpty();
            boolean phone = lines > (handle ? 1 : 0) && !card.phone.text.isEmpty();
            float textHeight = dp(26) + ((handle ? 1 : 0) + (phone ? 1 : 0)) * dp(21);
            float textX = 0;
            float textY = centerY - textHeight / 2 + dp(13);
            float textWidth = cardRect.width() - dp(32);
            float avatarSize = Math.min(dp(94), Math.min(cardRect.width() * 0.4f, room - textHeight - dp(44)));
            float avatarX = 0;
            float avatarY = centerY - (textHeight + dp(18)) / 2;
            if (compact) {
                avatarSize = cardRect.width() < dp(254) ? 0 : Math.min(dp(68), room - dp(22));
                if (avatarSize >= dp(40)) {
                    avatarX = cardRect.left + dp(22) + avatarSize / 2;
                    avatarY = centerY;
                    textX = (avatarSize + dp(26)) / 2;
                    textWidth = cardRect.width() - 2 * (textX + dp(21));
                    if (LocaleController.isRTL) {
                        textX = -textX;
                        avatarX = -avatarX;
                    }
                }
            } else {
                textY += (avatarSize + dp(18)) / 2;
            }
            if (avatarSize >= dp(40)) {
                int avAlpha = Math.round(255 * opacity);
                cardPaint.setColor(surface);
                cardPaint.setAlpha(avAlpha);
                canvas.drawCircle(avatarX, avatarY, avatarSize / 2 + dp(4), cardPaint);
                card.avatarReceiver.setImageCoords(avatarX - avatarSize / 2, avatarY - avatarSize / 2, avatarSize, avatarSize);
                card.avatarReceiver.setAlpha(opacity);
                card.avatarReceiver.draw(canvas);
                float rimW = Math.max(1f, dpf2(card.isCurrent ? 1.5f : 0.75f));
                avatarRimPaint.setStrokeWidth(rimW);
                avatarRimPaint.setColor(card.isCurrent
                        ? ColorUtils.setAlphaComponent(buttonFill, avAlpha)
                        : ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK,
                                Math.round((darkSurface ? 36 : 24) * opacity)));
                canvas.drawCircle(avatarX, avatarY, avatarSize / 2 + rimW * 0.5f, avatarRimPaint);
                if (card.isCurrent && avatarSize >= dp(60)) {
                    float badgeOffsetX = avatarSize * (LocaleController.isRTL ? -0.35f : 0.35f);
                    drawCurrentBadge(canvas, avatarX + badgeOffsetX, avatarY + avatarSize * 0.35f, opacity);
                }
            }
            namePaint.setColor(skin.colors().surfaceText());
            namePaint.setAlpha(Math.round(255 * opacity));
            namePaint.setTextSize(Math.min(dp(compact ? 17 : 20), room * 0.5f));
            drawLabel(canvas, card.displayName, namePaint, textX, textY, textWidth);
            subPaint.setColor(secondaryText);
            // Keep the text block in place during the swipe. Only the focused
            // card may show a username or phone, and only if privacy allows it.
            if (opacity < 0.94f) return;
            subPaint.setAlpha(Math.round(255 * Math.min(1f, (opacity - 0.94f) / 0.06f)));
            subPaint.setTextSize(dp(14));
            if (handle) {
                textY += dp(23);
                drawLabel(canvas, card.handle, subPaint, textX, textY, textWidth);
            }
            if (phone) {
                drawLabel(canvas, card.phone, subPaint, textX, textY + dp(handle ? 21 : 23), textWidth);
            }
        }

        private void drawLabel(Canvas canvas, ProfileLabel text, TextPaint paint, float x, float y, float width) {
            CharSequence label = text.fit(width, paint.getTextSize());
            canvas.drawText(label, 0, label.length(), x, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}

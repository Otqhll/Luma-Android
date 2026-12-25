package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.utils.TextWatcherImpl;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.NumberPicker;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import static org.telegram.messenger.AndroidUtilities.dpf2;

final class ChatShortcuts {
    private ChatShortcuts() {}

    private static boolean active(ChatActivity host) {
        if (host == null) return false;
        Activity activity = host.getParentActivity();
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && !host.isFinished && !host.isRemovingFromStack() && !host.isPaused() && host.canNavigateHistory();
    }

    /** Do not apply a queued shortcut to a different account, screen or conversation. */
    private record Session(ChatActivity host, Activity activity, int account, long self, long peer, long topic) {
        boolean accepts(DialogInterface source) {
            return source instanceof Dialog dialog && dialog.isShowing() && host.getVisibleDialog() == dialog
                    && !(dialog instanceof AlertDialog alert && alert.isDismissed())
                    && !(dialog instanceof BottomSheet sheet && sheet.isDismissed())
                    && active(host) && host.getParentActivity() == activity && host.getCurrentAccount() == account
                    && host.getDialogId() == peer && host.getTopicId() == topic
                    && UserConfig.getInstance(account).getClientUserId() == self;
        }
    }

    static void show(ChatActivity host) {
        if (!active(host)) return;
        int account = host.getCurrentAccount();
        long self = UserConfig.getInstance(account).getClientUserId();
        Session session = new Session(host, host.getParentActivity(), account, self, host.getDialogId(), host.getTopicId());
        long migratedPeer = host.lumaMigratedHistoryPeer();
        String[] actions = {getString(R.string.JumpToDate), getString(R.string.ModJumpToNumber),
                host.getDialogId() == self ? null : getString(R.string.SavedMessages), getString(R.string.ModMusicTitle),
                DraftTools.available(host) ? getString(R.string.ModDraftTools) : null,
                migratedPeer != 0 ? getString(R.string.ModJumpToMigratedNumber) : null};
        int[] icons = {R.drawable.msg_calendar, R.drawable.msg_search, R.drawable.msg_saved, R.drawable.msg_filled_data_music,
                R.drawable.msg_text_outlined, R.drawable.msg_go_up};
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.ModChatShortcuts);
        AlertDialog.Builder builder = title.header(
                new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider()), null)
                .setItems(actions, icons, (d, index) -> {
                    if (!session.accepts(d)) return;
                    switch (index) {
                        case 0 -> calendar(session);
                        case 1 -> askDestination(session, false, 0);
                        case 2 -> {
                            Bundle args = new Bundle();
                            args.putLong("user_id", self);
                            ChatActivity saved = new ChatActivity(args);
                            saved.setCurrentAccount(account);
                            host.presentFragment(saved);
                        }
                        case 3 -> host.presentFragment(new MusicFolderActivity(account));
                        case 4 -> DraftTools.show(host);
                        case 5 -> askDestination(session, false, migratedPeer);
                    }
                }).setNegativeButton(getString(R.string.Cancel), null);
        boolean hasQuickDates = ChatDatePresets.dates(System.currentTimeMillis(), TimeZone.getDefault()).length > 0;
        boolean narrow = session.activity().getResources().getConfiguration().screenWidthDp < 384;
        if (hasQuickDates) {
            builder.setNeutralButton(getString(narrow ? R.string.ModQuickDatesShort : R.string.ModQuickDates), (d, which) -> {
                if (session.accepts(d)) quickDates(session);
            });
        }
        AlertDialog menu = builder.create();
        DialogCapturePolicy.inherit(menu, session.activity());
        if (host.showDialog(menu) == null) return;
        title.afterShow(menu);
        if (hasQuickDates && menu.getWindow() != null && menu.getButton(DialogInterface.BUTTON_NEUTRAL) instanceof TextView action) {
            String full = getString(R.string.ModQuickDates);
            String compact = getString(R.string.ModQuickDatesShort);
            action.setContentDescription(full);
            menu.getWindow().getDecorView().addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                if (r <= l || r - l == oldR - oldL) return;
                String caption = r - l < dp(352) ? compact : full;
                if (!caption.contentEquals(action.getText())) action.setText(caption);
            });
        }
    }

    private static void calendar(Session session) {
        ChatActivity host = session.host();
        class Selection {
            Dialog sheet;
            void pick(int date) {
                if (session.accepts(sheet)) host.jumpToDate(date);
            }
        }
        Selection selection = new Selection();
        BottomSheet.Builder builder = AlertsCreator.createCalendarPickerDialog(session.activity(),
                ChatDatePresets.FIRST_DATE_MILLIS, selection::pick, host.getResourceProvider());
        if (builder == null) return;
        selection.sheet = builder.create();
        DialogCapturePolicy.inherit(selection.sheet, session.activity());
        if (host.showDialog(selection.sheet) != null) {
            attachCalendarGlassLens(selection.sheet, host.getResourceProvider());
        }
    }

    private static void attachCalendarGlassLens(Dialog sheet, Theme.ResourcesProvider resources) {
        if (sheet == null || sheet.getWindow() == null) return;
        ViewGroup wheelRow = findNumberPickerRow(sheet.getWindow().getDecorView(), 0);
        if (wheelRow == null) return;
        if (wheelRow.getBackground() instanceof WheelLensBackdropDrawable) return;
        ArrayList<NumberPicker> pickers = new ArrayList<>(3);
        for (int i = 0, n = wheelRow.getChildCount(); i < n; i++) {
            if (wheelRow.getChildAt(i) instanceof NumberPicker picker) {
                pickers.add(picker);
            }
        }
        if (pickers.size() < 2) return;
        for (int i = 0, n = pickers.size(); i < n; i++) {
            pickers.get(i).setDrawDividers(false);
        }
        CalendarWheelLens lens = new CalendarWheelLens(wheelRow, pickers, resources);
        Drawable existing = wheelRow.getBackground();
        wheelRow.setBackground(existing == null ? lens.backdrop : new LayerDrawable(new Drawable[]{existing, lens.backdrop}));
        wheelRow.getOverlay().add(lens.overlay);
        View.OnLayoutChangeListener listener = (v, l, t, r, b, ol, ot, or, ob) -> lens.sync();
        wheelRow.addOnLayoutChangeListener(listener);
        for (int i = 0, n = pickers.size(); i < n; i++) {
            pickers.get(i).addOnLayoutChangeListener(listener);
        }
        Runnable cleanup = new Runnable() {
            private boolean done;
            @Override
            public void run() {
                if (done) return;
                done = true;
                wheelRow.removeOnLayoutChangeListener(listener);
                for (int i = 0, n = pickers.size(); i < n; i++) {
                    pickers.get(i).removeOnLayoutChangeListener(listener);
                }
            }
        };
        wheelRow.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {}
            @Override public void onViewDetachedFromWindow(@NonNull View v) {
                wheelRow.removeOnAttachStateChangeListener(this);
                cleanup.run();
            }
        });
        lens.sync();
    }

    private static ViewGroup findNumberPickerRow(View node, int depth) {
        if (!(node instanceof ViewGroup group) || depth > 16) return null;
        int directPickers = 0;
        for (int i = 0, n = group.getChildCount(); i < n; i++) {
            if (group.getChildAt(i) instanceof NumberPicker) directPickers++;
        }
        if (directPickers >= 2) return group;
        ViewGroup fallback = null;
        for (int i = 0, n = group.getChildCount(); i < n; i++) {
            ViewGroup found = findNumberPickerRow(group.getChildAt(i), depth + 1);
            if (found == null) continue;
            if (found instanceof LinearLayout linear && linear.getOrientation() == LinearLayout.HORIZONTAL) {
                return found;
            }
            if (fallback == null) fallback = found;
        }
        return fallback;
    }

    /** Two-plane sculpted frosted glass center lens synced to Telegram's NumberPicker wheel band. */
    private static final class CalendarWheelLens {
        private static final float[] FILL_STOPS = {0f, 0.48f, 1f};
        private static final float[] VIGNETTE_STOPS = {0f, 0.52f, 1f};
        private static final float[] SHEEN_STOPS = {0f, 0.52f, 1f};
        private static final float[] RIM_STOPS = {0f, 0.45f, 1f};
        private static final float[] PRISM_STOPS = {0f, 0.34f, 0.68f, 1f};
        private static final float[] FEATHER_STOPS = {0f, 0.2f, 0.5f, 0.8f, 1f};

        private final ViewGroup wheelRow;
        private final ArrayList<NumberPicker> pickers;
        private final Theme.ResourcesProvider resources;
        final RectF band = new RectF();
        final WheelLensBackdropDrawable backdrop;
        final WheelLensOverlayDrawable overlay;

        int width;
        int height;
        float cornerRadius;
        int rawBg;
        int opaqueBg;
        int accent;
        boolean dark;
        boolean translucent;
        boolean sheenEnabled;
        boolean prismEnabled;

        private int cachedWidth = -1;
        private int cachedHeight = -1;
        private float cachedBandTop = -1f;
        private float cachedBandBottom = -1f;
        private float cachedBandLeft = -1f;
        private float cachedBandRight = -1f;
        private int cachedRawBg;
        private int cachedAccent;
        private boolean cachedSheen;
        private boolean cachedPrism;

        LinearGradient fillShader;
        LinearGradient topVignetteShader;
        LinearGradient bottomVignetteShader;
        LinearGradient sheenShader;
        LinearGradient rimShader;
        LinearGradient topSpecularShader;
        LinearGradient bottomSpecularShader;

        CalendarWheelLens(ViewGroup wheelRow, ArrayList<NumberPicker> pickers, Theme.ResourcesProvider resources) {
            this.wheelRow = wheelRow;
            this.pickers = pickers;
            this.resources = resources;
            this.backdrop = new WheelLensBackdropDrawable(this);
            this.overlay = new WheelLensOverlayDrawable(this);
        }

        void sync() {
            int w = wheelRow.getWidth();
            int h = wheelRow.getHeight();
            if (w <= 0 || h <= 0) return;
            NumberPicker sample = null;
            for (int i = 0, n = pickers.size(); i < n; i++) {
                NumberPicker candidate = pickers.get(i);
                if (candidate.getVisibility() == View.VISIBLE && candidate.getHeight() > 0) {
                    sample = candidate;
                    break;
                }
            }
            if (sample == null) return;
            width = w;
            height = h;
            float ph = sample.getHeight();
            int count = sample.getItemsCount() > 0 ? sample.getItemsCount() : 5;
            float textSize = dp(18);
            float totalGap = ph - (count - 1) * textSize;
            float gap = Math.max(0f, (int) (totalGap / count + 0.5f));
            float bandH = Math.max(dp(36), Math.min(ph, textSize + gap));
            float centerY = sample.getTop() + ph * 0.5f;
            float sideInset = Math.min(dp(12), w * 0.04f);
            band.set(sideInset, centerY - bandH * 0.5f, w - sideInset, centerY + bandH * 0.5f);
            cornerRadius = Math.min(bandH * 0.38f, Math.min(dp(16), Math.max(dp(10), CustomUiConfig.scaleRadiusPx(13f))));

            rawBg = Theme.getColor(Theme.key_dialogBackground, resources);
            translucent = Color.alpha(rawBg) < 255;
            if (translucent) {
                int fallback = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, resources), 255);
                opaqueBg = Color.alpha(rawBg) > 0 ? ColorUtils.compositeColors(rawBg, fallback) : fallback;
            } else {
                opaqueBg = rawBg;
            }
            dark = ColorUtils.calculateLuminance(opaqueBg | 0xFF000000) < 0.45;
            accent = ColorUtils.setAlphaComponent(
                    CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, resources)), 255);
            sheenEnabled = CustomUiConfig.isEffectiveGlassSheen();
            prismEnabled = CustomUiConfig.isEffectiveGlassPrismRim();

            ensureShaders();
            backdrop.setBounds(0, 0, w, h);
            overlay.setBounds(0, 0, w, h);
            backdrop.invalidateSelf();
            overlay.invalidateSelf();
        }

        boolean ensureShaders() {
            if (fillShader != null
                    && cachedWidth == width && cachedHeight == height
                    && cachedBandTop == band.top && cachedBandBottom == band.bottom
                    && cachedBandLeft == band.left && cachedBandRight == band.right
                    && cachedRawBg == rawBg && cachedAccent == accent
                    && cachedSheen == sheenEnabled && cachedPrism == prismEnabled) {
                return width > 0 && height > 0 && !band.isEmpty();
            }
            if (width <= 0 || height <= 0 || band.isEmpty()) return false;
            cachedWidth = width;
            cachedHeight = height;
            cachedBandTop = band.top;
            cachedBandBottom = band.bottom;
            cachedBandLeft = band.left;
            cachedBandRight = band.right;
            cachedRawBg = rawBg;
            cachedAccent = accent;
            cachedSheen = sheenEnabled;
            cachedPrism = prismEnabled;

            int fillTop = dark
                    ? ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, accent, 0.22f), 28)
                    : ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, 0xFFE6EEF8, 0.56f), 34);
            int fillMid = dark
                    ? ColorUtils.setAlphaComponent(Color.WHITE, 14)
                    : ColorUtils.setAlphaComponent(accent, 12);
            int fillBottom = dark
                    ? ColorUtils.setAlphaComponent(accent, 22)
                    : ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, Color.BLACK, 0.22f), 24);
            fillShader = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{fillTop, fillMid, fillBottom}, FILL_STOPS, Shader.TileMode.CLAMP);

            int vigColor = translucent ? (dark ? Color.BLACK : Color.WHITE) : opaqueBg;
            int vigStartAlpha = translucent ? (dark ? 0x44 : 0x52) : (dark ? 0xBE : 0xC6);
            int vigMidAlpha = translucent ? (dark ? 0x1A : 0x1E) : (dark ? 0x50 : 0x54);
            int vigStart = ColorUtils.setAlphaComponent(vigColor, vigStartAlpha);
            int vigMid = ColorUtils.setAlphaComponent(vigColor, vigMidAlpha);
            int vigEnd = ColorUtils.setAlphaComponent(vigColor, 0);
            topVignetteShader = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{vigStart, vigMid, vigEnd}, VIGNETTE_STOPS, Shader.TileMode.CLAMP);
            bottomVignetteShader = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{vigEnd, vigMid, vigStart}, VIGNETTE_STOPS, Shader.TileMode.CLAMP);

            int sheenTop = ColorUtils.setAlphaComponent(Color.WHITE, dark ? 24 : 20);
            int sheenMid = ColorUtils.setAlphaComponent(Color.WHITE, dark ? 9 : 7);
            sheenShader = new LinearGradient(0f, 0f, 0f, 0.46f,
                    new int[]{sheenTop, sheenMid, 0x00FFFFFF}, SHEEN_STOPS, Shader.TileMode.CLAMP);

            if (prismEnabled) {
                int spec = ColorUtils.setAlphaComponent(
                        dark ? Color.WHITE : ColorUtils.blendARGB(Color.WHITE, accent, 0.3f), dark ? 94 : 112);
                int mid = ColorUtils.setAlphaComponent(accent, dark ? 58 : 74);
                int tail = ColorUtils.setAlphaComponent(CustomUiDrawHelper.shiftHue(accent, 42f), dark ? 76 : 86);
                rimShader = new LinearGradient(0f, 0f, 1f, 1f,
                        new int[]{spec, mid, mid, tail}, PRISM_STOPS, Shader.TileMode.CLAMP);
            } else {
                int rimTop = dark
                        ? ColorUtils.setAlphaComponent(Color.WHITE, 90)
                        : ColorUtils.setAlphaComponent(accent, 84);
                int rimMid = ColorUtils.setAlphaComponent(accent, dark ? 44 : 46);
                int rimBottom = dark
                        ? ColorUtils.setAlphaComponent(Color.WHITE, 36)
                        : ColorUtils.setAlphaComponent(Color.BLACK, 34);
                rimShader = new LinearGradient(0f, 0f, 0f, 1f,
                        new int[]{rimTop, rimMid, rimBottom}, RIM_STOPS, Shader.TileMode.CLAMP);
            }

            int topGlint = dark
                    ? ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, accent, 0.16f), 146)
                    : ColorUtils.setAlphaComponent(Color.WHITE, 212);
            int topGlintZero = ColorUtils.setAlphaComponent(topGlint, 0);
            int topGlintMid = ColorUtils.setAlphaComponent(topGlint, dark ? 86 : 128);
            topSpecularShader = new LinearGradient(0f, 0f, 1f, 0f,
                    new int[]{topGlintZero, topGlintMid, topGlint, topGlintMid, topGlintZero},
                    FEATHER_STOPS, Shader.TileMode.CLAMP);

            int botGlint = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, Color.WHITE, dark ? 0.25f : 0.1f),
                    dark ? 82 : 70);
            int botGlintZero = ColorUtils.setAlphaComponent(botGlint, 0);
            int botGlintMid = ColorUtils.setAlphaComponent(botGlint, dark ? 44 : 38);
            bottomSpecularShader = new LinearGradient(0f, 0f, 1f, 0f,
                    new int[]{botGlintZero, botGlintMid, botGlint, botGlintMid, botGlintZero},
                    FEATHER_STOPS, Shader.TileMode.CLAMP);
            return true;
        }
    }

    private static final class WheelLensBackdropDrawable extends Drawable {
        private final CalendarWheelLens lens;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();

        WheelLensBackdropDrawable(CalendarWheelLens lens) {
            this.lens = lens;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (!lens.ensureShaders()) return;
            RectF b = lens.band;
            float r = lens.cornerRadius;
            matrix.setScale(b.width(), b.height());
            matrix.postTranslate(b.left, b.top);
            lens.fillShader.setLocalMatrix(matrix);
            fillPaint.setShader(lens.fillShader);
            canvas.drawRoundRect(b, r, r, fillPaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class WheelLensOverlayDrawable extends Drawable {
        private final CalendarWheelLens lens;
        private final Paint vignettePaint = new Paint();
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hairlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rimRect = new RectF();
        private final Matrix matrix = new Matrix();

        WheelLensOverlayDrawable(CalendarWheelLens lens) {
            this.lens = lens;
            rimPaint.setStyle(Paint.Style.STROKE);
            hairlinePaint.setStyle(Paint.Style.STROKE);
            hairlinePaint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (!lens.ensureShaders()) return;
            RectF b = lens.band;
            float r = lens.cornerRadius;

            float topEnd = Math.max(0f, b.top - dpf2(2f));
            if (topEnd > 1f) {
                matrix.setScale(1f, topEnd);
                matrix.postTranslate(0f, 0f);
                lens.topVignetteShader.setLocalMatrix(matrix);
                vignettePaint.setShader(lens.topVignetteShader);
                canvas.drawRect(0f, 0f, lens.width, topEnd, vignettePaint);
            }
            float botStart = Math.min(lens.height, b.bottom + dpf2(2f));
            float botH = lens.height - botStart;
            if (botH > 1f) {
                matrix.setScale(1f, botH);
                matrix.postTranslate(0f, botStart);
                lens.bottomVignetteShader.setLocalMatrix(matrix);
                vignettePaint.setShader(lens.bottomVignetteShader);
                canvas.drawRect(0f, botStart, lens.width, lens.height, vignettePaint);
            }

            if (lens.sheenEnabled) {
                matrix.setScale(b.width(), b.height());
                matrix.postTranslate(b.left, b.top);
                lens.sheenShader.setLocalMatrix(matrix);
                sheenPaint.setShader(lens.sheenShader);
                canvas.drawRoundRect(b, r, r, sheenPaint);
            }

            float rimStroke = Math.max(1f, dpf2(0.75f));
            float rimInset = rimStroke * 0.5f;
            rimRect.set(b.left + rimInset, b.top + rimInset, b.right - rimInset, b.bottom - rimInset);
            if (!rimRect.isEmpty()) {
                matrix.setScale(rimRect.width(), rimRect.height());
                matrix.postTranslate(rimRect.left, rimRect.top);
                lens.rimShader.setLocalMatrix(matrix);
                rimPaint.setStrokeWidth(rimStroke);
                rimPaint.setShader(lens.rimShader);
                float innerR = Math.max(0f, r - rimInset);
                canvas.drawRoundRect(rimRect, innerR, innerR, rimPaint);
            }

            float specInsetX = Math.max(r * 0.65f, dp(8));
            float lineLeft = b.left + specInsetX;
            float lineRight = b.right - specInsetX;
            float lineW = lineRight - lineLeft;
            if (lineW > dp(8)) {
                float lineStroke = Math.max(1f, dpf2(0.95f));
                float lineHalf = lineStroke * 0.5f;
                hairlinePaint.setStrokeWidth(lineStroke);

                matrix.setScale(lineW, 1f);
                matrix.postTranslate(lineLeft, 0f);
                lens.topSpecularShader.setLocalMatrix(matrix);
                hairlinePaint.setShader(lens.topSpecularShader);
                float topY = b.top + (lens.dark ? lineHalf : rimStroke + lineHalf);
                canvas.drawLine(lineLeft, topY, lineRight, topY, hairlinePaint);

                lens.bottomSpecularShader.setLocalMatrix(matrix);
                hairlinePaint.setShader(lens.bottomSpecularShader);
                float botY = b.bottom - lineHalf;
                canvas.drawLine(lineLeft, botY, lineRight, botY, hairlinePaint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static void quickDates(Session session) {
        int[] dates = ChatDatePresets.dates(System.currentTimeMillis(), TimeZone.getDefault());
        ChatActivity host = session.host();
        int[] labels = {R.string.ModQuickYesterday, R.string.ModQuickWeek, R.string.ModQuickMonth};
        String[] items = new String[dates.length + 1];
        items[dates.length] = getString(R.string.ModEnterDate);
        for (int i = 0; i < dates.length; i++) {
            items[i] = LocaleController.formatString(labels[i], LocaleController.formatSmallDateChat(dates[i]));
        }
        int[] icons = new int[items.length];
        for (int i = 0; i < dates.length; i++) icons[i] = R.drawable.msg_calendar;
        icons[dates.length] = R.drawable.msg_edit;
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.JumpToDate);
        AlertDialog menu = title.header(new AlertDialog.Builder(session.activity(), host.getResourceProvider()), null)
                .setItems(items, icons, (d, index) -> {
                    if (!session.accepts(d)) return;
                    if (index == dates.length) askDestination(session, true, 0);
                    else if (index >= 0 && index < dates.length) host.jumpToDate(dates[index]);
                })
                .setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(menu, session.activity());
        if (host.showDialog(menu) != null) title.afterShow(menu);
    }

    private static int destination(CharSequence value, boolean date) {
        return date ? ChatDatePresets.enteredDate(value, System.currentTimeMillis(), TimeZone.getDefault())
                : MessageTextTools.messageId(value);
    }

    // Spell out an accepted date in the existing heading. Never displace the
    // input or the action row, and keep the original window and field labels.
    private static void showParsedDate(TextView heading, View go, int seconds) {
        String label = getString(R.string.ModEnterDate);
        String action = null;
        if (seconds > 0) {
            Locale locale = LocaleController.getInstance().getCurrentLocale();
            if (locale == null) locale = Locale.getDefault();
            Calendar day = new GregorianCalendar(TimeZone.getDefault(), Locale.ROOT);
            day.setTimeInMillis(seconds * 1000L);
            DateFormat full = DateFormat.getDateInstance(DateFormat.FULL, locale);
            full.setCalendar(day);
            String date = full.format(day.getTime());
            action = getString(R.string.ModGoToMessage) + " · " + date;
            int width = heading.getWidth() - heading.getCompoundPaddingLeft() - heading.getCompoundPaddingRight();
            if (heading.getPaint().measureText(date) > width) {
                String weekday = day.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, locale);
                DateFormat shorter = DateFormat.getDateInstance(DateFormat.MEDIUM, locale);
                shorter.setCalendar(day);
                String compact = shorter.format(day.getTime());
                date = weekday == null ? compact : weekday + " · " + compact;
                if (heading.getPaint().measureText(date) > width) date = compact;
            }
            if (heading.getPaint().measureText(date) <= width) label = date;
        }
        if (!label.contentEquals(heading.getText())) heading.setText(label);
        if (!android.text.TextUtils.equals(action, go.getContentDescription())) go.setContentDescription(action);
    }

    private static void askDestination(Session session, boolean date, long migratedPeer) {
        ChatActivity host = session.host();
        FrameLayout box = new FrameLayout(host.getParentActivity());
        box.setPadding(dp(20), 0, dp(20), dp(8));
        class DestinationField extends EditText {
            int pressed;

            DestinationField() { super(host.getParentActivity()); }

            @Override public void onWindowFocusChanged(boolean focused) {
                if (!focused) pressed = KeyEvent.KEYCODE_UNKNOWN;
                super.onWindowFocusChanged(focused);
            }
        }
        DestinationField field = new DestinationField();
        field.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(host.getThemedColor(Theme.key_dialogTextGray));
        int rawBg = host.getThemedColor(Theme.key_dialogBackground);
        int fieldSurface = Color.alpha(rawBg) == 255 ? rawBg
                : ColorUtils.compositeColors(rawBg,
                        ColorUtils.setAlphaComponent(host.getThemedColor(Theme.key_windowBackgroundWhite), 255));
        int fieldAccent = CustomUiDrawHelper.ensureContrast(
                CustomUiConfig.getEffectiveAccent(host.getThemedColor(Theme.key_dialogInputFieldActivated)), fieldSurface, 3.0);
        field.setBackgroundTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{fieldAccent, host.getThemedColor(Theme.key_dialogInputField)}));
        field.setHighlightColor(ColorUtils.setAlphaComponent(fieldAccent, 72));
        field.setHint(getString(date ? R.string.ModDateExample : R.string.ModMessageNumber));
        field.setSingleLine();
        // A numeric key listener silently strips signs and separators from pasted
        // text. Ask for the keypad, but validate the complete, unchanged input.
        field.setRawInputType(date ? InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE
                : InputType.TYPE_CLASS_NUMBER);
        field.setTextDirection(View.TEXT_DIRECTION_LTR);
        if (!date) {
            String full = getString(R.string.ModMessageNumber);
            field.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                if (r <= l || r - l == oldR - oldL) return;
                int room = r - l - field.getCompoundPaddingLeft() - field.getCompoundPaddingRight();
                String hint = field.getPaint().measureText(full) <= room ? full : "ID";
                if (!hint.contentEquals(field.getHint())) field.setHint(hint);
            });
        }
        field.setSaveEnabled(false);
        int options = EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            options |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        field.setImeOptions(options);
        box.addView(field, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        CompactDialogHeading title = CompactDialogHeading.forHost(host, date ? R.string.ModEnterDate
                : migratedPeer != 0 ? R.string.ModJumpToMigratedNumber : R.string.ModJumpToNumber);
        field.setId(View.generateViewId());
        title.label().setLabelFor(field.getId());
        AlertDialog dialog = title.header(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider()), null)
                .setView(box)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.ModGoToMessage), (d, i) -> {
                    if (!session.accepts(d)) return;
                    int target = destination(field.getText(), date);
                    if (target <= 0) return;
                    if (date) host.jumpToDate(target);
                    else if (migratedPeer == 0 || migratedPeer == host.lumaMigratedHistoryPeer()) {
                        host.scrollToMessageId(target, 0, true, migratedPeer == 0 ? 0 : 1, false, 0);
                    }
                }).create();
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        dialog.setFocusable(true);
        if (host.showDialog(dialog) == null) return;
        title.afterShow(dialog);
        View go = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (go == null) return;
        go.setEnabled(false);
        if (date) {
            TextView heading = title.label();
            heading.setContentDescription(getString(R.string.ModEnterDate));
            heading.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                if (r > l && r - l != oldR - oldL) showParsedDate(heading, go, destination(field.getText(), true));
            });
        }
        // A hardware Enter can span an edit, focus transfer or IME action. A release
        // belongs only to its own unmodified press, never to the next date or ID.
        class Submit implements TextWatcherImpl, View.OnKeyListener {
            int device;
            long time;
            int lastTarget;

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                int target = destination(s, date);
                // Don't redirect an in-flight tap. Recommitting the same date
                // through the IME is harmless and should not require a second tap.
                if (target != lastTarget) {
                    field.pressed = KeyEvent.KEYCODE_UNKNOWN;
                    go.cancelPendingInputEvents();
                    go.setPressed(false);
                    lastTarget = target;
                    if (date) showParsedDate(title.label(), go, target);
                }
                go.setEnabled(target > 0);
                if (field.getError() != null) field.setError(null);
            }

            boolean confirm() {
                field.pressed = KeyEvent.KEYCODE_UNKNOWN;
                if (!session.accepts(dialog) || !field.isEnabled() || !field.isShown()) return false;
                if (go.isEnabled()) return go.performClick();
                CustomUiDrawHelper.performHaptic(field, false);
                field.setError(getString(date ? R.string.ModDateInvalid : R.string.ModMessageNumberInvalid));
                return true;
            }

            @Override public boolean onKey(View v, int key, KeyEvent event) {
                if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    field.pressed = event.hasNoModifiers() && !event.isCanceled() && field.hasFocus()
                            && session.accepts(dialog) ? key : KeyEvent.KEYCODE_UNKNOWN;
                    device = event.getDeviceId();
                    time = event.getDownTime();
                } else if (event.getAction() == KeyEvent.ACTION_UP && key == field.pressed
                        && device == event.getDeviceId() && time == event.getDownTime()) {
                    field.pressed = KeyEvent.KEYCODE_UNKNOWN;
                    if (field.hasFocus() && event.hasNoModifiers() && !event.isCanceled()) confirm();
                }
                return true;
            }
        }
        Submit submit = new Submit();
        field.addTextChangedListener(submit);
        field.setOnKeyListener(submit);
        field.setOnFocusChangeListener((v, focused) -> field.pressed = KeyEvent.KEYCODE_UNKNOWN);
        field.setOnEditorActionListener((v, action, event) ->
                event != null ? submit.onKey(v, event.getKeyCode(), event)
                        : action == EditorInfo.IME_ACTION_GO && submit.confirm());
        field.requestFocus();
        field.post(() -> {
            if (session.accepts(dialog)) AndroidUtilities.showKeyboard(field);
        });
    }
}

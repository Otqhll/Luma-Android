package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.LumaCacheAnalyzer;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

/** Sleek Luma cache analyzer showing a proportional storage breakdown bar, categories, and swipe-to-delete files. */
public class LumaCacheAnalyzerActivity extends BaseFragment {
    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CATEGORY = 1;
    private static final int TYPE_FILE_HEADER = 2;
    private static final int TYPE_FILE = 3;
    private static final int TYPE_EMPTY = 4;
    private static final int MAX_CATEGORIES = LumaCacheAnalyzer.Category.values().length;
    private static final int LEGEND_ROWS = (MAX_CATEGORIES + 1) / 2;
    private static final int SWIPE_DELETE_COLOR = 0xFFE5484D;
    private static final DecelerateInterpolator REVEAL_DECEL = new DecelerateInterpolator(2.2f);
    private static final LinearInterpolator SHIMMER_LINEAR = new LinearInterpolator();

    private final List<LumaCacheAnalyzer.CategorySummary> categories = new ArrayList<>();
    private final List<LumaCacheAnalyzer.FileEntry> largestFiles = new ArrayList<>();
    private final List<File> allowedRoots = new ArrayList<>();
    private long totalBytes;
    private int totalFiles;
    private boolean scanning = true;
    private int scanGeneration;
    private int completedVersion;
    private Adapter adapter;
    private RecyclerListView listView;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(getString(R.string.LumaCacheAnalyzerTitle));
        actionBar.setAllowOverlayTitle(true);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == 1) startScan();
            }
        });
        actionBar.createMenu().addItem(1, R.drawable.msg_reset)
                .setContentDescription(getString(R.string.Refresh));

        FrameLayout root = new FrameLayout(context);
        SettingsBackdrop.add(this, root, false);

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setPadding(dp(12), dp(8), dp(12), dp(28));
        listView.setClipToPadding(false);
        listView.setSelectorDrawableColor(Color.TRANSPARENT);
        adapter = new Adapter();
        listView.setAdapter(adapter);
        root.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        final Drawable swipeIcon = loadTintedIcon(context, R.drawable.msg_delete, Color.WHITE);
        ItemTouchHelper swipe = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF bgRect = new RectF();

            @Override
            public int getMovementFlags(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                return vh.getItemViewType() == TYPE_FILE
                        ? makeMovementFlags(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) : 0;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                                  @NonNull RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView rv,
                                    @NonNull RecyclerView.ViewHolder vh, float dX, float dY,
                                    int actionState, boolean isCurrentlyActive) {
                View item = vh.itemView;
                float absDx = Math.abs(dX);
                if (absDx > 2f) {
                    float top = item.getTop() + dp(3.5f);
                    float bottom = item.getBottom() - dp(3.5f);
                    float rad = dp(16);
                    float progress = Math.min(1f, absDx / Math.max(1f, item.getWidth() * 0.28f));
                    bg.setColor(SWIPE_DELETE_COLOR);
                    bg.setAlpha(Math.round(92 + 138 * progress));
                    bgRect.set(item.getLeft(), top, item.getRight(), bottom);
                    c.drawRoundRect(bgRect, rad, rad, bg);
                    if (swipeIcon != null && progress > 0.14f) {
                        int iconSize = dp(22);
                        float scale = 0.78f + 0.22f * progress;
                        float half = iconSize * 0.5f * scale;
                        float cy = (top + bottom) * 0.5f;
                        float cx = dX < 0 ? item.getRight() - dp(24) : item.getLeft() + dp(24);
                        swipeIcon.setBounds(
                                Math.round(cx - half), Math.round(cy - half),
                                Math.round(cx + half), Math.round(cy + half));
                        swipeIcon.setAlpha(Math.round(255 * Math.min(1f, (progress - 0.14f) / 0.55f)));
                        swipeIcon.draw(c);
                    }
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive);
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
                int pos = vh.getAdapterPosition();
                int fileIdx = fileIndexForPosition(pos);
                if (fileIdx < 0 || fileIdx >= largestFiles.size()) {
                    adapter.notifyDataSetChanged();
                    return;
                }
                deleteSingleFile(largestFiles.get(fileIdx));
            }
        });
        swipe.attachToRecyclerView(listView);

        listView.setOnItemClickListener((view, position) -> {
            int type = adapter.getItemViewType(position);
            if (type == TYPE_CATEGORY) {
                int idx = position - 1;
                if (idx >= 0 && idx < categories.size()) {
                    CustomUiDrawHelper.performHaptic(view, false);
                    confirmClearCategory(categories.get(idx));
                }
            } else if (type == TYPE_FILE) {
                int idx = fileIndexForPosition(position);
                if (idx >= 0 && idx < largestFiles.size()) {
                    CustomUiDrawHelper.performHaptic(view, false);
                    deleteSingleFile(largestFiles.get(idx));
                }
            }
        });

        fragmentView = root;
        startScan();
        return fragmentView;
    }

    private static Drawable loadTintedIcon(Context context, int resId, int color) {
        Drawable raw = context.getDrawable(resId);
        if (raw == null) return null;
        Drawable d = raw.mutate();
        d.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        return d;
    }

    private boolean isDarkTheme() {
        Theme.ResourcesProvider provider = getResourceProvider();
        return provider != null ? provider.isDark() : Theme.isCurrentThemeDark();
    }

    private int fileIndexForPosition(int position) {
        if (largestFiles.isEmpty()) return -1;
        return position - (1 + categories.size() + 1);
    }

    private List<File> collectCacheRoots() {
        LinkedHashSet<File> roots = new LinkedHashSet<>();
        Context app = ApplicationLoader.applicationContext;
        if (app != null) {
            if (app.getCacheDir() != null) roots.add(app.getCacheDir());
            if (app.getExternalCacheDir() != null) roots.add(app.getExternalCacheDir());
        }
        int[] types = {
                FileLoader.MEDIA_DIR_IMAGE,
                FileLoader.MEDIA_DIR_AUDIO,
                FileLoader.MEDIA_DIR_VIDEO,
                FileLoader.MEDIA_DIR_DOCUMENT,
                FileLoader.MEDIA_DIR_CACHE,
                FileLoader.MEDIA_DIR_STORIES
        };
        for (int t : types) {
            try {
                File dir = FileLoader.getDirectory(t);
                if (dir != null && dir.isDirectory()) roots.add(dir);
            } catch (RuntimeException ignored) {
                // Skip unavailable media directories cleanly.
            }
        }
        return new ArrayList<>(roots);
    }

    private void startScan() {
        final int generation = ++scanGeneration;
        scanning = true;
        if (adapter != null) adapter.notifyDataSetChanged();
        Utilities.globalQueue.postRunnable(() -> {
            List<File> roots = collectCacheRoots();
            LumaCacheAnalyzer.ScanResult result = LumaCacheAnalyzer.scanRoots(roots);
            List<LumaCacheAnalyzer.CategorySummary> nonEmpty = new ArrayList<>();
            for (LumaCacheAnalyzer.CategorySummary cs : result.categories().values()) {
                if (cs.bytes() > 0L) nonEmpty.add(cs);
            }
            nonEmpty.sort((a, b) -> Long.compare(b.bytes(), a.bytes()));
            AndroidUtilities.runOnUIThread(() -> {
                if (generation != scanGeneration || fragmentView == null || isFinishing()) return;
                allowedRoots.clear();
                allowedRoots.addAll(roots);
                categories.clear();
                categories.addAll(nonEmpty);
                largestFiles.clear();
                largestFiles.addAll(result.largestFiles());
                totalBytes = result.totalBytes();
                totalFiles = result.totalFiles();
                completedVersion++;
                scanning = false;
                if (adapter != null) adapter.notifyDataSetChanged();
                if (listView != null) listView.post(() -> LumaMotion.cascadeChildren(listView, 8));
            });
        });
    }

    private void confirmClearCategory(LumaCacheAnalyzer.CategorySummary summary) {
        Context context = getParentActivity();
        if (context == null) return;
        String catName = categoryName(summary.category());
        String size = LumaCacheAnalyzer.formatBytes(summary.bytes());
        Dialog dialog = showDialog(new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(LocaleController.formatString(R.string.LumaCacheClearCategoryTitle, catName))
                .setMessage(LocaleController.formatString(R.string.LumaCacheClearCategoryMsg, summary.fileCount(), size))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (d, w) -> {
                    final List<File> snapshotRoots = new ArrayList<>(allowedRoots);
                    Utilities.globalQueue.postRunnable(() -> {
                        long freed = LumaCacheAnalyzer.deleteCategory(summary.category(), snapshotRoots);
                        AndroidUtilities.runOnUIThread(() -> {
                            if (fragmentView == null || isFinishing()) return;
                            Context act = getParentActivity();
                            if (act != null) {
                                Toast.makeText(act, LocaleController.formatString(R.string.LumaCacheFreedToast,
                                        LumaCacheAnalyzer.formatBytes(freed)), Toast.LENGTH_SHORT).show();
                            }
                            startScan();
                        });
                    });
                }).create());
        if (dialog instanceof AlertDialog alert) alert.redPositive();
    }

    private void deleteSingleFile(LumaCacheAnalyzer.FileEntry entry) {
        final List<File> snapshotRoots = new ArrayList<>(allowedRoots);
        Utilities.globalQueue.postRunnable(() -> {
            boolean ok = LumaCacheAnalyzer.deleteSafely(entry.file(), snapshotRoots);
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || isFinishing()) return;
                Context act = getParentActivity();
                if (act != null) {
                    Toast.makeText(act, ok
                            ? LocaleController.formatString(R.string.LumaCacheFreedToast, LumaCacheAnalyzer.formatBytes(entry.bytes()))
                            : getString(R.string.LumaCacheDeleteFailed), Toast.LENGTH_SHORT).show();
                }
                startScan();
            });
        });
    }

    private static int categoryColor(LumaCacheAnalyzer.Category c, boolean dark) {
        return switch (c) {
            case VIDEO -> dark ? 0xFF5B8CFF : 0xFF2F6BFF;
            case PHOTO -> dark ? 0xFF34D399 : 0xFF0E9F6E;
            case AUDIO -> dark ? 0xFFFBBF24 : 0xFFD97706;
            case STICKERS -> dark ? 0xFFFB7185 : 0xFFE11D48;
            case DOCUMENT -> dark ? 0xFFA78BFA : 0xFF7C3AED;
            case OTHER -> dark ? 0xFF94A3B8 : 0xFF64748B;
        };
    }

    private static String categoryName(LumaCacheAnalyzer.Category c) {
        return switch (c) {
            case VIDEO -> getString(R.string.LumaCacheCatVideo);
            case PHOTO -> getString(R.string.LumaCacheCatPhoto);
            case AUDIO -> getString(R.string.LumaCacheCatAudio);
            case STICKERS -> getString(R.string.LumaCacheCatStickers);
            case DOCUMENT -> getString(R.string.LumaCacheCatDocument);
            case OTHER -> getString(R.string.LumaCacheCatOther);
        };
    }

    private static String formatPercent(long part, long total) {
        if (part <= 0L || total <= 0L) return "0%";
        if (part >= total) return "100%";
        double pct = (part * 100.0) / total;
        if (pct < 1.0) return "<1%";
        long rounded = Math.round(pct);
        return (rounded >= 100L ? 99L : rounded) + "%";
    }

    /** Water-filling proportional segment widths summing exactly to usable width (minus hairline gaps). */
    private static void computeSegmentWidths(
            int count, long[] bytes, long totalBytes,
            float totalWidth, float gapPx, float minSegPx,
            float[] outWidths, boolean[] clamped) {
        if (count <= 0 || totalWidth <= 0f || totalBytes <= 0L) return;
        if (count == 1) {
            outWidths[0] = totalWidth;
            return;
        }
        float usable = totalWidth - gapPx * (count - 1);
        if (usable <= 0f) {
            float equal = totalWidth / count;
            for (int i = 0; i < count; i++) outWidths[i] = equal;
            return;
        }
        float effMin = Math.min(minSegPx, usable / count);
        Arrays.fill(clamped, 0, count, false);
        float remainingWidth = usable;
        long remainingBytes = totalBytes;
        for (int pass = 0; pass < count; pass++) {
            boolean anyClamped = false;
            for (int i = 0; i < count; i++) {
                if (clamped[i]) continue;
                float ideal = remainingBytes > 0L ? remainingWidth * (bytes[i] / (float) remainingBytes) : 0f;
                if (ideal < effMin) {
                    clamped[i] = true;
                    outWidths[i] = effMin;
                    remainingWidth -= effMin;
                    remainingBytes -= bytes[i];
                    anyClamped = true;
                }
            }
            if (!anyClamped) break;
        }
        for (int i = 0; i < count; i++) {
            if (!clamped[i]) {
                outWidths[i] = remainingBytes > 0L
                        ? Math.max(0f, remainingWidth * (bytes[i] / (float) remainingBytes))
                        : 0f;
            }
        }
    }

    private Drawable roundedCardBackground(int surface, boolean dark, float topRad, float bottomRad, boolean interactive, boolean drawStroke) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadii(new float[]{topRad, topRad, topRad, topRad, bottomRad, bottomRad, bottomRad, bottomRad});
        fill.setColor(ColorUtils.setAlphaComponent(surface, dark ? 216 : 236));
        if (drawStroke) {
            fill.setStroke(Math.max(1, dp(0.6f)),
                    ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 18));
        }
        if (!interactive) return fill;
        int ripple = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 26 : 16);
        int tr = Math.round(topRad);
        int br = Math.round(bottomRad);
        Drawable selector = Theme.createSimpleSelectorRoundRectDrawable(tr, tr, br, br, Color.TRANSPARENT, ripple, Color.WHITE);
        return new LayerDrawable(new Drawable[]{fill, selector});
    }

    private static Drawable dotBadgeBackground(int color, boolean dark, int cornerRadiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(cornerRadiusPx);
        d.setColor(ColorUtils.setAlphaComponent(color, dark ? 44 : 26));
        d.setStroke(Math.max(1, dp(0.5f)), ColorUtils.setAlphaComponent(color, dark ? 64 : 42));
        return d;
    }

    /** Rounded pill segmented storage breakdown bar with animated reveal, RTL layout, and zero onDraw allocations. */
    private static final class SegmentedBreakdownBar extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint segPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF segRect = new RectF();
        private final Path segPath = new Path();
        private final float[] segRadii = new float[8];
        private final Matrix sheenMatrix = new Matrix();
        private final Matrix shimmerMatrix = new Matrix();
        private final LinearGradient sheenShader = new LinearGradient(
                0f, 0f, 0f, 0.58f,
                new int[]{0x38FFFFFF, 0x0CFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        private LinearGradient shimmerShader;
        private boolean shimmerDark;

        private final long[] segBytes = new long[MAX_CATEGORIES];
        private final int[] segColors = new int[MAX_CATEGORIES];
        private final float[] segWidths = new float[MAX_CATEGORIES];
        private final boolean[] clamped = new boolean[MAX_CATEGORIES];
        private int segmentCount;
        private long totalBytes;
        private boolean scanning;
        private boolean dark;
        private float reveal = 1f;
        private float shimmerPhase;
        private int lastVersion = -1;
        private float lastWidth = -1f;
        private boolean widthsDirty = true;
        private final float gapPx;
        private final float minSegPx;
        private final float innerCornerPx;
        private ValueAnimator revealAnim;
        private ValueAnimator shimmerAnim;

        SegmentedBreakdownBar(Context context) {
            super(context);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(1f, dpf2(0.55f)));
            sheenPaint.setShader(sheenShader);
            gapPx = Math.max(dp(2), Math.round(dpf2(2f)));
            minSegPx = dp(8);
            innerCornerPx = dpf2(2.2f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void bind(List<LumaCacheAnalyzer.CategorySummary> items, long total, boolean isScanning,
                  boolean isDark, int ink, int version) {
            this.dark = isDark;
            this.scanning = isScanning;
            this.totalBytes = total;
            trackPaint.setColor(ColorUtils.setAlphaComponent(ink, isDark ? 30 : 20));
            rimPaint.setColor(ColorUtils.setAlphaComponent(isDark ? Color.WHITE : Color.BLACK, isDark ? 30 : 18));
            if (shimmerShader == null || shimmerDark != isDark) {
                shimmerDark = isDark;
                int peak = isDark ? 0x38FFFFFF : 0x55FFFFFF;
                shimmerShader = new LinearGradient(
                        0f, 0f, 0.42f, 0f,
                        new int[]{0x00FFFFFF, peak, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                shimmerPaint.setShader(shimmerShader);
            }
            segmentCount = isScanning ? 0 : Math.min(MAX_CATEGORIES, items.size());
            for (int i = 0; i < segmentCount; i++) {
                LumaCacheAnalyzer.CategorySummary cs = items.get(i);
                segBytes[i] = cs.bytes();
                segColors[i] = categoryColor(cs.category(), isDark);
            }
            widthsDirty = true;

            if (isScanning) {
                cancelReveal();
                reveal = 0f;
                startShimmerIfReady();
            } else {
                cancelShimmer();
                if (version != lastVersion && segmentCount > 0) {
                    lastVersion = version;
                    startReveal();
                } else {
                    reveal = 1f;
                }
            }
            invalidate();
        }

        private void startReveal() {
            cancelReveal();
            if (!LumaMotion.canAnimateInteraction() || !isAttachedToWindow()) {
                reveal = 1f;
                return;
            }
            reveal = 0f;
            if (revealAnim == null) {
                revealAnim = ValueAnimator.ofFloat(0f, 1f);
                revealAnim.addUpdateListener(anim -> {
                    reveal = (float) anim.getAnimatedValue();
                    invalidate();
                });
            }
            revealAnim.setDuration(560L);
            revealAnim.setInterpolator(LumaMotion.transition(REVEAL_DECEL, true));
            revealAnim.start();
        }

        private void startShimmerIfReady() {
            if (!scanning || !isAttachedToWindow() || !LumaMotion.canAnimateInteraction()) return;
            if (shimmerAnim != null && shimmerAnim.isRunning()) return;
            if (shimmerAnim == null) {
                shimmerAnim = ValueAnimator.ofFloat(0f, 1f);
                shimmerAnim.setDuration(1200L);
                shimmerAnim.setRepeatCount(ValueAnimator.INFINITE);
                shimmerAnim.setRepeatMode(ValueAnimator.RESTART);
                shimmerAnim.setInterpolator(SHIMMER_LINEAR);
                shimmerAnim.addUpdateListener(anim -> {
                    shimmerPhase = (float) anim.getAnimatedValue();
                    invalidate();
                });
            }
            shimmerAnim.start();
        }

        private void cancelReveal() {
            if (revealAnim != null && revealAnim.isRunning()) revealAnim.cancel();
        }

        private void cancelShimmer() {
            if (shimmerAnim != null && shimmerAnim.isRunning()) shimmerAnim.cancel();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (scanning) {
                startShimmerIfReady();
            } else if (reveal < 1f && segmentCount > 0) {
                reveal = 1f;
                invalidate();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelReveal();
            cancelShimmer();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float rimW = rimPaint.getStrokeWidth();
            float inset = rimW * 0.5f;
            trackRect.set(inset, inset, w - inset, h - inset);
            float trackW = trackRect.width();
            float trackH = trackRect.height();
            if (trackW <= 0f || trackH <= 0f) return;
            float radius = trackH * 0.5f;

            canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

            if (scanning) {
                if (shimmerShader != null && LumaMotion.canAnimateInteraction()) {
                    float shift = (shimmerPhase * 1.55f - 0.5f) * trackW;
                    shimmerMatrix.setScale(trackW, 1f);
                    shimmerMatrix.postTranslate(trackRect.left + shift, 0f);
                    shimmerShader.setLocalMatrix(shimmerMatrix);
                    canvas.drawRoundRect(trackRect, radius, radius, shimmerPaint);
                }
                canvas.drawRoundRect(trackRect, radius, radius, rimPaint);
                return;
            }

            if (segmentCount > 0 && totalBytes > 0L && reveal > 0.005f) {
                if (widthsDirty || Math.abs(lastWidth - trackW) > 0.5f) {
                    computeSegmentWidths(segmentCount, segBytes, totalBytes, trackW, gapPx, minSegPx, segWidths, clamped);
                    lastWidth = trackW;
                    widthsDirty = false;
                }
                sheenMatrix.setScale(1f, trackH);
                sheenMatrix.postTranslate(0f, trackRect.top);
                sheenShader.setLocalMatrix(sheenMatrix);
                sheenPaint.setAlpha(dark ? 190 : 230);

                float activeGap = segmentCount > 1 ? gapPx * reveal : 0f;
                float cursor = 0f;
                boolean rtl = LocaleController.isRTL;
                for (int i = 0; i < segmentCount; i++) {
                    float segW = segWidths[i] * reveal;
                    if (segW < 0.6f) {
                        cursor += segW + activeGap;
                        continue;
                    }
                    float left = rtl ? (trackRect.right - cursor - segW) : (trackRect.left + cursor);
                    float right = left + segW;
                    segRect.set(left, trackRect.top, right, trackRect.bottom);
                    segPaint.setColor(segColors[i]);

                    if (segmentCount == 1) {
                        canvas.drawRoundRect(segRect, radius, radius, segPaint);
                        canvas.drawRoundRect(segRect, radius, radius, sheenPaint);
                    } else {
                        float startR = i == 0 ? Math.min(radius, segW * 0.5f) : Math.min(innerCornerPx, segW * 0.35f);
                        float endR = i == segmentCount - 1 ? Math.min(radius, segW * 0.5f) : Math.min(innerCornerPx, segW * 0.35f);
                        float leftR = rtl ? endR : startR;
                        float rightR = rtl ? startR : endR;
                        segRadii[0] = segRadii[1] = segRadii[6] = segRadii[7] = leftR;
                        segRadii[2] = segRadii[3] = segRadii[4] = segRadii[5] = rightR;
                        segPath.rewind();
                        segPath.addRoundRect(segRect, segRadii, Path.Direction.CW);
                        canvas.drawPath(segPath, segPaint);
                        canvas.drawPath(segPath, sheenPaint);
                    }
                    cursor += segW + activeGap;
                }
            }
            canvas.drawRoundRect(trackRect, radius, radius, rimPaint);
        }
    }

    /** Lightweight single-category mini bar with zero allocations on bind or draw. */
    private static final class CategoryBarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float ratio;

        CategoryBarView(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void bind(float ratio, int fillColor, int trackColor) {
            this.ratio = Math.max(0f, Math.min(1f, ratio));
            fillPaint.setColor(fillColor);
            trackPaint.setColor(trackColor);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * 0.5f;
            canvas.drawRoundRect(0f, 0f, w, h, r, r, trackPaint);
            if (ratio <= 0f) return;
            float fillW = Math.max(h, Math.min(w, w * ratio));
            if (LocaleController.isRTL) {
                canvas.drawRoundRect(w - fillW, 0f, w, h, r, r, fillPaint);
            } else {
                canvas.drawRoundRect(0f, 0f, fillW, h, r, r, fillPaint);
            }
        }
    }

    /** Tactile row container with optional inset hairline divider and continuous outer group rim. */
    private static final class CategoryRowView extends LinearLayout {
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path borderPath = new Path();
        private final RectF borderRect = new RectF();
        private boolean showDivider;
        private boolean groupFirst;
        private boolean groupLast;
        private boolean drawGroupBorder;
        private float outerRadius;
        private final int dividerStartPx;
        private final int dividerEndPx;

        CategoryRowView(Context context) {
            super(context);
            float sw = Math.max(1f, dpf2(0.6f));
            dividerPaint.setStrokeWidth(sw);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(sw);
            dividerStartPx = dp(56);
            dividerEndPx = dp(14);
        }

        void setChrome(boolean showDivider, boolean isFirst, boolean isLast,
                       float outerRadius, int dividerColor, int borderColor) {
            this.showDivider = showDivider;
            this.groupFirst = isFirst;
            this.groupLast = isLast;
            this.drawGroupBorder = !(isFirst && isLast);
            this.outerRadius = outerRadius;
            dividerPaint.setColor(dividerColor);
            borderPaint.setColor(borderColor);
            invalidate();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float sw = borderPaint.getStrokeWidth();
            float half = sw * 0.5f;
            if (showDivider) {
                float y = h - half;
                if (LocaleController.isRTL) {
                    canvas.drawLine(dividerEndPx, y, w - dividerStartPx, y, dividerPaint);
                } else {
                    canvas.drawLine(dividerStartPx, y, w - dividerEndPx, y, dividerPaint);
                }
            }
            if (drawGroupBorder) {
                if (groupFirst) {
                    float r = Math.max(0f, outerRadius - half);
                    borderPath.rewind();
                    borderPath.moveTo(half, h);
                    borderPath.lineTo(half, half + r);
                    borderRect.set(half, half, half + 2f * r, half + 2f * r);
                    borderPath.arcTo(borderRect, 180f, 90f, false);
                    borderPath.lineTo(w - half - r, half);
                    borderRect.set(w - half - 2f * r, half, w - half, half + 2f * r);
                    borderPath.arcTo(borderRect, 270f, 90f, false);
                    borderPath.lineTo(w - half, h);
                    canvas.drawPath(borderPath, borderPaint);
                } else if (groupLast) {
                    float r = Math.max(0f, outerRadius - half);
                    borderPath.rewind();
                    borderPath.moveTo(half, 0f);
                    borderPath.lineTo(half, h - half - r);
                    borderRect.set(half, h - half - 2f * r, half + 2f * r, h - half);
                    borderPath.arcTo(borderRect, 180f, -90f, false);
                    borderPath.lineTo(w - half - r, h - half);
                    borderRect.set(w - half - 2f * r, h - half - 2f * r, w - half, h - half);
                    borderPath.arcTo(borderRect, 90f, -90f, false);
                    borderPath.lineTo(w - half, 0f);
                    canvas.drawPath(borderPath, borderPaint);
                } else {
                    canvas.drawLine(half, 0f, half, h, borderPaint);
                    canvas.drawLine(w - half, 0f, w - half, h, borderPaint);
                }
            }
        }
    }

    /** Rounded swipeable file card with subtle tactile press bounce. */
    private static final class BouncyCardLayout extends LinearLayout {
        BouncyCardLayout(Context context) {
            super(context);
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }
    }

    private final class HeroHolder extends RecyclerView.ViewHolder {
        final TextView eyebrow;
        final TextView countBadge;
        final GradientDrawable countBadgeBg;
        final TextView totalValue;
        final TextView hint;
        final SegmentedBreakdownBar bar;
        final LinearLayout legendContainer;
        final LinearLayout[] legendRows = new LinearLayout[LEGEND_ROWS];
        final View[] legendSlots = new View[MAX_CATEGORIES];
        final GradientDrawable[] legendDotDrawables = new GradientDrawable[MAX_CATEGORIES];
        final TextView[] legendLabels = new TextView[MAX_CATEGORIES];
        final TextView[] legendPercents = new TextView[MAX_CATEGORIES];

        HeroHolder(Context c) {
            super(new LinearLayout(c));
            LinearLayout card = (LinearLayout) itemView;
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(15), dp(16), dp(16));
            card.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            lp.bottomMargin = dp(12);
            card.setLayoutParams(lp);

            LinearLayout eyebrowRow = new LinearLayout(c);
            eyebrowRow.setOrientation(LinearLayout.HORIZONTAL);
            eyebrowRow.setGravity(Gravity.CENTER_VERTICAL);
            eyebrow = new TextView(c);
            eyebrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            eyebrow.setTypeface(AndroidUtilities.bold());
            eyebrow.setLetterSpacing(0.02f);
            eyebrow.setMaxLines(1);
            eyebrow.setEllipsize(TextUtils.TruncateAt.END);
            eyebrowRow.addView(eyebrow, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

            countBadge = new TextView(c);
            countBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            countBadge.setTypeface(AndroidUtilities.bold());
            countBadge.setFontFeatureSettings("tnum");
            countBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
            countBadge.setMaxLines(1);
            countBadgeBg = new GradientDrawable();
            countBadgeBg.setCornerRadius(dp(10));
            countBadge.setBackground(countBadgeBg);
            LinearLayout.LayoutParams badgeLp = LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
            badgeLp.setMarginStart(dp(8));
            eyebrowRow.addView(countBadge, badgeLp);
            card.addView(eyebrowRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            totalValue = new TextView(c);
            totalValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 31);
            totalValue.setTypeface(AndroidUtilities.bold());
            totalValue.setFontFeatureSettings("tnum");
            totalValue.setIncludeFontPadding(false);
            card.addView(totalValue, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));

            hint = new TextView(c);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hint.setText(getString(R.string.LumaCacheAnalyzerHint));
            card.addView(hint, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            bar = new SegmentedBreakdownBar(c);
            card.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 13, 0, 14, 0, 0));

            legendContainer = new LinearLayout(c);
            legendContainer.setOrientation(LinearLayout.VERTICAL);
            for (int r = 0; r < LEGEND_ROWS; r++) {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                for (int col = 0; col < 2; col++) {
                    int idx = r * 2 + col;
                    LinearLayout slot = new LinearLayout(c);
                    slot.setOrientation(LinearLayout.HORIZONTAL);
                    slot.setGravity(Gravity.CENTER_VERTICAL);

                    View dot = new View(c);
                    GradientDrawable dotBg = new GradientDrawable();
                    dotBg.setShape(GradientDrawable.OVAL);
                    dot.setBackground(dotBg);
                    LinearLayout.LayoutParams dotLp = LayoutHelper.createLinear(8, 8);
                    dotLp.setMarginEnd(dp(6));
                    slot.addView(dot, dotLp);

                    TextView label = new TextView(c);
                    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    label.setMaxLines(1);
                    label.setEllipsize(TextUtils.TruncateAt.END);
                    slot.addView(label, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

                    TextView pct = new TextView(c);
                    pct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    pct.setTypeface(AndroidUtilities.bold());
                    pct.setFontFeatureSettings("tnum");
                    pct.setMaxLines(1);
                    LinearLayout.LayoutParams pctLp = LayoutHelper.createLinear(
                            LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
                    pctLp.setMarginStart(dp(6));
                    slot.addView(pct, pctLp);

                    LinearLayout.LayoutParams slotLp = new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
                    if (col == 0) slotLp.setMarginEnd(dp(12));
                    row.addView(slot, slotLp);

                    legendSlots[idx] = slot;
                    legendDotDrawables[idx] = dotBg;
                    legendLabels[idx] = label;
                    legendPercents[idx] = pct;
                }
                legendRows[r] = row;
                legendContainer.addView(row, LayoutHelper.createLinear(
                        LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, r == 0 ? 12 : 7, 0, 0));
            }
            card.addView(legendContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    private final class CategoryHolder extends RecyclerView.ViewHolder {
        final CategoryRowView card;
        final FrameLayout dotBadge;
        final GradientDrawable dotBg;
        final TextView title;
        final TextView size;
        final TextView sub;
        final TextView share;
        final CategoryBarView bar;

        CategoryHolder(Context c) {
            super(new CategoryRowView(c));
            card = (CategoryRowView) itemView;
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            card.setLayoutParams(new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            dotBadge = new FrameLayout(c);
            View dot = new View(c);
            dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dot.setBackground(dotBg);
            dotBadge.addView(dot, LayoutHelper.createFrame(10, 10, Gravity.CENTER));
            LinearLayout.LayoutParams badgeLp = LayoutHelper.createLinear(30, 30);
            badgeLp.setMarginEnd(dp(12));
            card.addView(dotBadge, badgeLp);

            LinearLayout content = new LinearLayout(c);
            content.setOrientation(LinearLayout.VERTICAL);

            LinearLayout top = new LinearLayout(c);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            title = new TextView(c);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            title.setTypeface(AndroidUtilities.bold());
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(title, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
            size = new TextView(c);
            size.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            size.setTypeface(AndroidUtilities.bold());
            size.setFontFeatureSettings("tnum");
            size.setMaxLines(1);
            LinearLayout.LayoutParams sizeLp = LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
            sizeLp.setMarginStart(dp(8));
            top.addView(size, sizeLp);
            content.addView(top);

            LinearLayout meta = new LinearLayout(c);
            meta.setOrientation(LinearLayout.HORIZONTAL);
            meta.setGravity(Gravity.CENTER_VERTICAL);
            sub = new TextView(c);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(sub, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
            share = new TextView(c);
            share.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            share.setTypeface(AndroidUtilities.bold());
            share.setFontFeatureSettings("tnum");
            share.setMaxLines(1);
            LinearLayout.LayoutParams shareLp = LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
            shareLp.setMarginStart(dp(8));
            meta.addView(share, shareLp);
            content.addView(meta, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 7));

            bar = new CategoryBarView(c);
            content.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 5));

            card.addView(content, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        }
    }

    private final class FileHolder extends RecyclerView.ViewHolder {
        final BouncyCardLayout row;
        final FrameLayout dotBadge;
        final GradientDrawable dotBg;
        final TextView name;
        final TextView cat;
        final TextView size;

        FileHolder(Context c) {
            super(new BouncyCardLayout(c));
            row = (BouncyCardLayout) itemView;
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(11), dp(14), dp(11));
            row.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            RecyclerView.LayoutParams rowLp = new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            rowLp.topMargin = dp(3.5f);
            rowLp.bottomMargin = dp(3.5f);
            row.setLayoutParams(rowLp);

            dotBadge = new FrameLayout(c);
            View dot = new View(c);
            dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dot.setBackground(dotBg);
            dotBadge.addView(dot, LayoutHelper.createFrame(8, 8, Gravity.CENTER));
            LinearLayout.LayoutParams badgeLp = LayoutHelper.createLinear(26, 26);
            badgeLp.setMarginEnd(dp(11));
            row.addView(dotBadge, badgeLp);

            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(LinearLayout.VERTICAL);
            name = new TextView(c);
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            texts.addView(name);
            cat = new TextView(c);
            cat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            cat.setMaxLines(1);
            cat.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(cat, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
            row.addView(texts, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

            size = new TextView(c);
            size.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            size.setTypeface(AndroidUtilities.bold());
            size.setFontFeatureSettings("tnum");
            size.setMaxLines(1);
            LinearLayout.LayoutParams sizeLp = LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
            sizeLp.setMarginStart(dp(10));
            row.addView(size, sizeLp);
        }
    }

    private final class EmptyHolder extends RecyclerView.ViewHolder {
        final FrameLayout iconCircle;
        final ImageView icon;
        final TextView title;
        final TextView subtitle;

        EmptyHolder(Context c) {
            super(new LinearLayout(c));
            LinearLayout card = (LinearLayout) itemView;
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(24), dp(32), dp(24), dp(32));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            lp.topMargin = dp(8);
            card.setLayoutParams(lp);

            iconCircle = new FrameLayout(c);
            icon = new ImageView(c);
            icon.setImageResource(R.drawable.ic_ab_done);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            iconCircle.addView(icon, LayoutHelper.createFrame(26, 26, Gravity.CENTER));
            card.addView(iconCircle, LayoutHelper.createLinear(56, 56, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14));

            title = new TextView(c);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            title.setTypeface(AndroidUtilities.bold());
            title.setGravity(Gravity.CENTER);
            title.setText(getString(R.string.LumaCacheEmpty));
            card.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitle = new TextView(c);
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            subtitle.setGravity(Gravity.CENTER);
            subtitle.setText(getString(R.string.LumaCacheAnalyzerHint));
            card.addView(subtitle, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
        }
    }

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemCount() {
            if (scanning || totalBytes == 0L) return 1;
            return 1 + categories.size() + (largestFiles.isEmpty() ? 0 : 1 + largestFiles.size());
        }

        @Override
        public int getItemViewType(int position) {
            if (scanning) return TYPE_HEADER;
            if (totalBytes == 0L) return TYPE_EMPTY;
            if (position == 0) return TYPE_HEADER;
            if (position <= categories.size()) return TYPE_CATEGORY;
            if (position == categories.size() + 1) return TYPE_FILE_HEADER;
            return TYPE_FILE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            if (viewType == TYPE_HEADER) return new HeroHolder(c);
            if (viewType == TYPE_EMPTY) return new EmptyHolder(c);
            if (viewType == TYPE_CATEGORY) return new CategoryHolder(c);
            if (viewType == TYPE_FILE) return new FileHolder(c);
            TextView tv = new TextView(c);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setLetterSpacing(0.02f);
            tv.setPaddingRelative(dp(12), dp(18), dp(12), dp(7));
            tv.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            tv.setLayoutParams(new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            return new RecyclerView.ViewHolder(tv) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = getItemViewType(position);
            Theme.ResourcesProvider provider = getResourceProvider();
            boolean dark = isDarkTheme();
            int surface = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
            int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);
            int muted = CustomUiDrawHelper.readableText(
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, provider), surface);
            int accent = CustomUiConfig.getEffectiveAccent(
                    Theme.getColor(Theme.key_featuredStickers_addButton, provider));
            int dividerColor = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 26 : 16);

            if (type == TYPE_HEADER) {
                HeroHolder h = (HeroHolder) holder;
                float r = dp(18);
                h.itemView.setBackground(roundedCardBackground(surface, dark, r, r, false, true));
                h.eyebrow.setTextColor(muted);
                h.hint.setTextColor(muted);
                if (scanning) {
                    h.eyebrow.setText(getString(R.string.LumaCacheAnalyzerTitle));
                    h.countBadge.setVisibility(View.GONE);
                    h.totalValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                    h.totalValue.setTextColor(ink);
                    h.totalValue.setText(getString(R.string.LumaCacheScanning));
                    h.hint.setVisibility(View.GONE);
                    h.legendContainer.setVisibility(View.GONE);
                    h.bar.bind(categories, 0L, true, dark, ink, completedVersion);
                } else {
                    h.eyebrow.setText(getString(R.string.LumaCacheAnalyzerTitle));
                    int badgeFill = ColorUtils.setAlphaComponent(accent, dark ? 44 : 26);
                    int badgeComposite = ColorUtils.compositeColors(badgeFill, surface);
                    h.countBadgeBg.setColor(badgeFill);
                    h.countBadgeBg.setStroke(Math.max(1, dp(0.5f)), ColorUtils.setAlphaComponent(accent, dark ? 72 : 48));
                    h.countBadge.setTextColor(CustomUiDrawHelper.readableText(accent, badgeComposite));
                    h.countBadge.setText(LocaleController.formatPluralString("Files", totalFiles, totalFiles));
                    h.countBadge.setVisibility(View.VISIBLE);

                    h.totalValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 31);
                    h.totalValue.setTextColor(ink);
                    h.totalValue.setText(LumaCacheAnalyzer.formatBytes(totalBytes));
                    h.hint.setVisibility(View.VISIBLE);
                    h.bar.bind(categories, totalBytes, false, dark, ink, completedVersion);

                    int count = Math.min(MAX_CATEGORIES, categories.size());
                    h.legendContainer.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
                    for (int row = 0; row < LEGEND_ROWS; row++) {
                        int firstIdx = row * 2;
                        h.legendRows[row].setVisibility(firstIdx < count ? View.VISIBLE : View.GONE);
                    }
                    for (int i = 0; i < MAX_CATEGORIES; i++) {
                        if (i < count) {
                            LumaCacheAnalyzer.CategorySummary cs = categories.get(i);
                            h.legendSlots[i].setVisibility(View.VISIBLE);
                            h.legendDotDrawables[i].setColor(categoryColor(cs.category(), dark));
                            h.legendLabels[i].setTextColor(ink);
                            h.legendLabels[i].setText(categoryName(cs.category()));
                            h.legendPercents[i].setTextColor(muted);
                            h.legendPercents[i].setText(formatPercent(cs.bytes(), totalBytes));
                        } else {
                            h.legendSlots[i].setVisibility(View.INVISIBLE);
                        }
                    }
                }
            } else if (type == TYPE_EMPTY) {
                EmptyHolder h = (EmptyHolder) holder;
                float r = dp(18);
                int emerald = categoryColor(LumaCacheAnalyzer.Category.PHOTO, dark);
                h.itemView.setBackground(roundedCardBackground(surface, dark, r, r, false, true));
                h.iconCircle.setBackground(dotBadgeBackground(emerald, dark, dp(28)));
                h.icon.setColorFilter(emerald, PorterDuff.Mode.SRC_IN);
                h.title.setTextColor(ink);
                h.subtitle.setTextColor(muted);
            } else if (type == TYPE_FILE_HEADER) {
                TextView tv = (TextView) holder.itemView;
                int bgBase = Theme.getColor(Theme.key_windowBackgroundGray, provider);
                tv.setTextColor(CustomUiDrawHelper.readableText(
                        Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, provider), bgBase));
                tv.setText(getString(R.string.LumaCacheTopFiles));
            } else if (type == TYPE_CATEGORY) {
                int idx = position - 1;
                LumaCacheAnalyzer.CategorySummary cs = categories.get(idx);
                boolean isFirst = idx == 0;
                boolean isLast = idx == categories.size() - 1;
                float outer = dp(16);
                int catColor = categoryColor(cs.category(), dark);
                CategoryHolder h = (CategoryHolder) holder;
                int borderColor = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 18);
                h.card.setBackground(roundedCardBackground(
                        surface, dark, isFirst ? outer : 0f, isLast ? outer : 0f, true, isFirst && isLast));
                h.card.setChrome(!isLast, isFirst, isLast, outer, dividerColor, borderColor);
                h.dotBadge.setBackground(dotBadgeBackground(catColor, dark, dp(10)));
                h.dotBg.setColor(catColor);
                h.title.setTextColor(ink);
                h.title.setText(categoryName(cs.category()));
                h.size.setTextColor(CustomUiDrawHelper.readableText(catColor, surface));
                h.size.setText(LumaCacheAnalyzer.formatBytes(cs.bytes()));
                h.sub.setTextColor(muted);
                h.sub.setText(LocaleController.formatPluralString("Files", cs.fileCount(), cs.fileCount()));
                h.share.setTextColor(muted);
                h.share.setText(formatPercent(cs.bytes(), totalBytes));
                float ratio = totalBytes > 0L ? Math.max(0.02f, Math.min(1f, cs.bytes() / (float) totalBytes)) : 0f;
                h.bar.bind(ratio, catColor, ColorUtils.setAlphaComponent(ink, dark ? 28 : 18));
            } else {
                LumaCacheAnalyzer.FileEntry fe = largestFiles.get(fileIndexForPosition(position));
                float r = dp(16);
                int catColor = categoryColor(fe.category(), dark);
                FileHolder h = (FileHolder) holder;
                h.row.setBackground(roundedCardBackground(surface, dark, r, r, true, true));
                h.dotBadge.setBackground(dotBadgeBackground(catColor, dark, dp(9)));
                h.dotBg.setColor(catColor);
                h.name.setTextColor(ink);
                h.name.setText(fe.name());
                h.cat.setTextColor(muted);
                h.cat.setText(categoryName(fe.category()));
                h.size.setTextColor(CustomUiDrawHelper.readableText(catColor, surface));
                h.size.setText(LumaCacheAnalyzer.formatBytes(fe.bytes()));
            }
        }
    }
}

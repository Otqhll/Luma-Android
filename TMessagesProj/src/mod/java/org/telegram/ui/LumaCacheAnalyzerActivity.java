package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
    private LumaCacheAnalyzer.Category selectedCategory;
    private LumaCacheAnalyzer.Category focusedCategory;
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
            if (adapter.getItemViewType(position) == TYPE_FILE) {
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
        selectedCategory = null;
        focusedCategory = null;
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

    private LumaCacheAnalyzer.Category effectiveCategory() {
        return focusedCategory != null ? focusedCategory : selectedCategory;
    }

    private void toggleCategorySelection(LumaCacheAnalyzer.Category cat) {
        if (cat == null) return;
        if (selectedCategory == cat) {
            selectedCategory = null;
            if (focusedCategory == cat) focusedCategory = null;
        } else {
            selectedCategory = cat;
        }
        syncHighlightState(true);
    }

    private void setFocusedCategory(LumaCacheAnalyzer.Category cat, boolean focused) {
        if (focused) {
            if (focusedCategory == cat) return;
            focusedCategory = cat;
            syncHighlightState(true);
        } else if (focusedCategory == cat) {
            focusedCategory = null;
            syncHighlightState(true);
        }
    }

    private void clearHighlight() {
        if (selectedCategory == null && focusedCategory == null) return;
        selectedCategory = null;
        focusedCategory = null;
        syncHighlightState(true);
    }

    private void syncHighlightState(boolean animate) {
        if (listView == null) return;
        LumaCacheAnalyzer.Category active = effectiveCategory();
        Theme.ResourcesProvider provider = getResourceProvider();
        boolean dark = isDarkTheme();
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);

        RecyclerView.ViewHolder heroVh = listView.findViewHolderForAdapterPosition(0);
        if (heroVh instanceof HeroHolder h) {
            h.bar.setHighlightedCategory(active, animate);
            syncLegendSlots(h, active, dark, surface, ink, animate);
        }
        int childCount = listView.getChildCount();
        for (int i = 0; i < childCount; i++) {
            RecyclerView.ViewHolder vh = listView.getChildViewHolder(listView.getChildAt(i));
            if (vh instanceof CategoryHolder ch) {
                int idx = ch.getAdapterPosition() - 1;
                if (idx >= 0 && idx < categories.size()) {
                    syncCategoryRow(ch, categories.get(idx).category(), active, dark, animate);
                }
            }
        }
    }

    private void syncLegendSlots(HeroHolder h, LumaCacheAnalyzer.Category active,
                                 boolean dark, int surface, int ink, boolean animate) {
        boolean anyActive = active != null;
        int count = Math.min(MAX_CATEGORIES, categories.size());
        int strokeW = Math.max(1, dp(0.7f));
        for (int i = 0; i < count; i++) {
            LumaCacheAnalyzer.Category cat = categories.get(i).category();
            int catColor = categoryColor(cat, dark);
            boolean isSelected = cat == active;
            float targetAlpha = (!anyActive || isSelected) ? 1f : 0.36f;
            View slot = h.legendSlots[i];
            slot.setSelected(isSelected);
            slot.animate().cancel();
            if (animate && LumaMotion.canAnimateInteraction() && slot.isAttachedToWindow()) {
                slot.animate().alpha(targetAlpha).setDuration(180L).setInterpolator(REVEAL_DECEL).start();
            } else {
                slot.setAlpha(targetAlpha);
            }
            if (isSelected) {
                int fill = ColorUtils.setAlphaComponent(catColor, dark ? 52 : 30);
                int composite = ColorUtils.compositeColors(fill, ColorUtils.setAlphaComponent(surface, 255));
                h.legendSlotBgs[i].setColor(fill);
                h.legendSlotBgs[i].setStroke(strokeW, ColorUtils.setAlphaComponent(catColor, dark ? 142 : 108));
                h.legendLabels[i].setTextColor(CustomUiDrawHelper.readableText(catColor, composite));
            } else {
                h.legendSlotBgs[i].setColor(Color.TRANSPARENT);
                h.legendSlotBgs[i].setStroke(0, Color.TRANSPARENT);
                h.legendLabels[i].setTextColor(ink);
            }
        }
    }

    private void syncCategoryRow(CategoryHolder ch, LumaCacheAnalyzer.Category cat,
                                 LumaCacheAnalyzer.Category active, boolean dark, boolean animate) {
        boolean anyActive = active != null;
        boolean isSelected = cat == active;
        float targetAlpha = (!anyActive || isSelected) ? 1f : 0.48f;
        ch.card.setSelected(isSelected);
        ch.card.animate().cancel();
        if (animate && LumaMotion.canAnimateInteraction() && ch.card.isAttachedToWindow()) {
            ch.card.animate().alpha(targetAlpha).setDuration(180L).setInterpolator(REVEAL_DECEL).start();
        } else {
            ch.card.setAlpha(targetAlpha);
        }
        ch.card.setHighlight(isSelected, categoryColor(cat, dark), dark, animate);
    }

    private static void applyDotBadge(GradientDrawable bg, int color, boolean dark, int cornerRadiusPx) {
        bg.setCornerRadius(cornerRadiusPx);
        bg.setColor(ColorUtils.setAlphaComponent(color, dark ? 44 : 26));
        bg.setStroke(Math.max(1, dp(0.5f)), ColorUtils.setAlphaComponent(color, dark ? 64 : 42));
    }

    private static int elevateLuminance(int color, boolean dark, float[] hsl) {
        ColorUtils.colorToHSL(color, hsl);
        if (dark) {
            hsl[1] = Math.min(1f, hsl[1] * 1.12f);
            hsl[2] = Math.min(0.84f, hsl[2] + 0.14f);
        } else {
            hsl[1] = Math.min(1f, hsl[1] * 1.10f);
            hsl[2] = Math.min(0.76f, hsl[2] + 0.11f);
        }
        return ColorUtils.HSLToColor(hsl);
    }

    private static Drawable createClearButtonBackground(int sizePx, int rippleColor, int focusColor, boolean dark) {
        GradientDrawable focusRing = new GradientDrawable();
        focusRing.setShape(GradientDrawable.OVAL);
        focusRing.setColor(ColorUtils.setAlphaComponent(focusColor, dark ? 34 : 22));
        focusRing.setStroke(Math.max(1, dp(1.4f)), ColorUtils.setAlphaComponent(focusColor, dark ? 225 : 196));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focusRing);
        Drawable ripple = Theme.createSimpleSelectorCircleDrawable(sizePx, Color.TRANSPARENT, rippleColor);
        return new InsetDrawable(new LayerDrawable(new Drawable[]{states, ripple}), dp(4));
    }

    /** Interactive pill storage breakdown bar with animated reveal, 180ms segment spotlight, RTL, accessibility, and zero onDraw allocations. */
    private static final class SegmentedBreakdownBar extends View {
        interface Listener {
            void onToggleCategory(LumaCacheAnalyzer.Category category);
            void onClearSelection();
        }

        private static final float DIMMED_ALPHA = 0.36f;
        private static final long HIGHLIGHT_DURATION_MS = 180L;

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint segPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint crestPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF segRect = new RectF();
        private final Path segPath = new Path();
        private final float[] segRadii = new float[8];
        private final float[] hslBuf = new float[3];
        private final Matrix sheenMatrix = new Matrix();
        private final Matrix shimmerMatrix = new Matrix();
        private final LinearGradient sheenShader = new LinearGradient(
                0f, 0f, 0f, 0.58f,
                new int[]{0x38FFFFFF, 0x0CFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        private final LinearGradient crestShader = new LinearGradient(
                0f, 0f, 0f, 0.72f,
                new int[]{0xA6FFFFFF, 0x30FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP);
        private LinearGradient shimmerShader;
        private boolean shimmerDark;

        private final long[] segBytes = new long[MAX_CATEGORIES];
        private final int[] segColors = new int[MAX_CATEGORIES];
        private final int[] segLitColors = new int[MAX_CATEGORIES];
        private final LumaCacheAnalyzer.Category[] segCategories = new LumaCacheAnalyzer.Category[MAX_CATEGORIES];
        private final String[] segDescriptions = new String[MAX_CATEGORIES];
        private final float[] segWidths = new float[MAX_CATEGORIES];
        private final float[] segAlpha = new float[MAX_CATEGORIES];
        private final float[] segFromAlpha = new float[MAX_CATEGORIES];
        private final float[] segToAlpha = new float[MAX_CATEGORIES];
        private final float[] segFocus = new float[MAX_CATEGORIES];
        private final float[] segFromFocus = new float[MAX_CATEGORIES];
        private final float[] segToFocus = new float[MAX_CATEGORIES];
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
        private final float verticalHeadroomPx;
        private final float maxLiftPx;
        private final int touchSlopPx;
        private float touchDownX, touchDownY;
        private boolean touchTracking;
        private int pendingClickIndex = -1;
        private LumaCacheAnalyzer.Category highlightedCategory;
        private Listener listener;
        private String defaultDescription = "";
        private ValueAnimator revealAnim;
        private ValueAnimator shimmerAnim;
        private ValueAnimator highlightAnim;

        SegmentedBreakdownBar(Context context) {
            super(context);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(1f, dpf2(0.55f)));
            highlightRimPaint.setStyle(Paint.Style.STROKE);
            highlightRimPaint.setStrokeWidth(Math.max(1.2f, dpf2(0.95f)));
            sheenPaint.setShader(sheenShader);
            crestPaint.setShader(crestShader);
            gapPx = Math.max(dp(2), Math.round(dpf2(2f)));
            minSegPx = dp(8);
            innerCornerPx = dpf2(2.2f);
            verticalHeadroomPx = dpf2(2f);
            maxLiftPx = dpf2(1.5f);
            touchSlopPx = ViewConfiguration.get(context).getScaledTouchSlop();
            Arrays.fill(segAlpha, 1f);
            Arrays.fill(segToAlpha, 1f);
            setFocusable(true);
            setClickable(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(View.class.getName());
                    info.setSelected(highlightedCategory != null);
                    if (!scanning && segmentCount > 0) {
                        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                                AccessibilityNodeInfo.ACTION_CLICK,
                                highlightedCategory != null ? categoryName(highlightedCategory) : getString(R.string.LumaCacheAnalyzerTitle)));
                    }
                }
            });
        }

        void setListener(Listener listener) {
            this.listener = listener;
        }

        void bind(List<LumaCacheAnalyzer.CategorySummary> items, long total, int filesCount,
                  boolean isScanning, boolean isDark, int ink, int version,
                  @Nullable LumaCacheAnalyzer.Category activeCategory) {
            this.dark = isDark;
            this.scanning = isScanning;
            this.totalBytes = total;
            this.highlightedCategory = isScanning ? null : activeCategory;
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
                int base = categoryColor(cs.category(), isDark);
                segCategories[i] = cs.category();
                segBytes[i] = cs.bytes();
                segColors[i] = base;
                segLitColors[i] = elevateLuminance(base, isDark, hslBuf);
                segDescriptions[i] = categoryName(cs.category()) + ", "
                        + LumaCacheAnalyzer.formatBytes(cs.bytes()) + ", "
                        + formatPercent(cs.bytes(), total);
                boolean isSel = activeCategory != null && cs.category() == activeCategory;
                float a = (activeCategory == null || isSel) ? 1f : DIMMED_ALPHA;
                float f = isSel ? 1f : 0f;
                segAlpha[i] = segFromAlpha[i] = segToAlpha[i] = a;
                segFocus[i] = segFromFocus[i] = segToFocus[i] = f;
            }
            defaultDescription = isScanning
                    ? getString(R.string.LumaCacheScanning)
                    : LocaleController.formatString(R.string.LumaCacheTotal,
                            LumaCacheAnalyzer.formatBytes(total), filesCount);
            widthsDirty = true;
            cancelHighlight();
            updateAccessibilityDescription();

            if (isScanning) {
                cancelReveal();
                reveal = 0f;
                setFocusable(false);
                startShimmerIfReady();
            } else {
                cancelShimmer();
                setFocusable(segmentCount > 0);
                if (version != lastVersion && segmentCount > 0) {
                    lastVersion = version;
                    startReveal();
                } else {
                    reveal = 1f;
                }
            }
            invalidate();
        }

        void setHighlightedCategory(@Nullable LumaCacheAnalyzer.Category category, boolean animate) {
            if (scanning || segmentCount == 0) {
                highlightedCategory = null;
                return;
            }
            if (highlightedCategory == category) return;
            highlightedCategory = category;
            for (int i = 0; i < segmentCount; i++) {
                segFromAlpha[i] = segAlpha[i];
                segFromFocus[i] = segFocus[i];
                boolean isSel = category != null && segCategories[i] == category;
                segToAlpha[i] = (category == null || isSel) ? 1f : DIMMED_ALPHA;
                segToFocus[i] = isSel ? 1f : 0f;
            }
            cancelHighlight();
            updateAccessibilityDescription();
            if (!animate || !LumaMotion.canAnimateInteraction() || !isAttachedToWindow()) {
                snapHighlightToTargets();
                invalidate();
                return;
            }
            if (highlightAnim == null) {
                highlightAnim = ValueAnimator.ofFloat(0f, 1f);
                highlightAnim.setDuration(HIGHLIGHT_DURATION_MS);
                highlightAnim.addUpdateListener(anim -> {
                    float t = (float) anim.getAnimatedValue();
                    for (int i = 0; i < segmentCount; i++) {
                        segAlpha[i] = segFromAlpha[i] + (segToAlpha[i] - segFromAlpha[i]) * t;
                        segFocus[i] = segFromFocus[i] + (segToFocus[i] - segFromFocus[i]) * t;
                    }
                    invalidate();
                });
            }
            highlightAnim.setInterpolator(LumaMotion.transition(REVEAL_DECEL, true));
            highlightAnim.start();
        }

        private void snapHighlightToTargets() {
            for (int i = 0; i < segmentCount; i++) {
                segAlpha[i] = segToAlpha[i];
                segFocus[i] = segToFocus[i];
            }
        }

        private void updateAccessibilityDescription() {
            if (highlightedCategory != null) {
                for (int i = 0; i < segmentCount; i++) {
                    if (segCategories[i] == highlightedCategory) {
                        setContentDescription(segDescriptions[i]);
                        return;
                    }
                }
            }
            setContentDescription(defaultDescription);
        }

        private int indexOfCategory(@Nullable LumaCacheAnalyzer.Category category) {
            if (category == null) return -1;
            for (int i = 0; i < segmentCount; i++) {
                if (segCategories[i] == category) return i;
            }
            return -1;
        }

        private int segmentIndexAt(float x) {
            if (segmentCount <= 0 || totalBytes <= 0L) return -1;
            float rimW = rimPaint.getStrokeWidth();
            float inset = rimW * 0.5f;
            float trackW = getWidth() - 2f * inset;
            if (trackW <= 0f) return -1;
            if (widthsDirty || Math.abs(lastWidth - trackW) > 0.5f) {
                computeSegmentWidths(segmentCount, segBytes, totalBytes, trackW, gapPx, minSegPx, segWidths, clamped);
                lastWidth = trackW;
                widthsDirty = false;
            }
            float pad = dp(6);
            if (x < inset - pad || x > inset + trackW + pad) return -1;
            float activeGap = segmentCount > 1 ? gapPx * reveal : 0f;
            float halfGap = activeGap * 0.5f;
            boolean rtl = LocaleController.isRTL;
            float cursor = 0f;
            for (int i = 0; i < segmentCount; i++) {
                float segW = segWidths[i] * reveal;
                float start = rtl ? (inset + trackW - cursor - segW) : (inset + cursor);
                float end = start + segW;
                if (i == segmentCount - 1 || (x >= start - halfGap && x <= end + halfGap)) {
                    return i;
                }
                cursor += segW + activeGap;
            }
            return -1;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (scanning || segmentCount <= 0 || totalBytes <= 0L || reveal < 0.25f || !isEnabled()) {
                touchTracking = false;
                return super.onTouchEvent(event);
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                touchDownX = event.getX();
                touchDownY = event.getY();
                touchTracking = true;
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && touchTracking) {
                float dx = event.getX() - touchDownX;
                float dy = event.getY() - touchDownY;
                if (dx * dx + dy * dy > touchSlopPx * touchSlopPx) {
                    touchTracking = false;
                }
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                touchTracking = false;
                return true;
            } else if (action == MotionEvent.ACTION_UP && touchTracking) {
                touchTracking = false;
                int idx = segmentIndexAt(event.getX());
                if (idx >= 0) {
                    pendingClickIndex = idx;
                    CustomUiDrawHelper.performHaptic(this, false);
                    performClick();
                }
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        public boolean performClick() {
            super.performClick();
            if (listener == null || scanning || segmentCount <= 0) {
                pendingClickIndex = -1;
                return false;
            }
            int idx = pendingClickIndex;
            pendingClickIndex = -1;
            if (idx >= 0 && idx < segmentCount) {
                listener.onToggleCategory(segCategories[idx]);
                return true;
            }
            if (highlightedCategory != null) {
                listener.onClearSelection();
            } else {
                listener.onToggleCategory(segCategories[0]);
            }
            return true;
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            if (listener == null || scanning || segmentCount <= 0) {
                return super.onKeyDown(keyCode, event);
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                boolean forward = (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) != LocaleController.isRTL;
                int current = indexOfCategory(highlightedCategory);
                int next = current < 0 ? (forward ? 0 : segmentCount - 1)
                        : current + (forward ? 1 : -1);
                if (next >= 0 && next < segmentCount) {
                    CustomUiDrawHelper.performHaptic(this, false);
                    listener.onToggleCategory(segCategories[next]);
                    return true;
                }
                return false;
            }
            if (keyCode == KeyEvent.KEYCODE_ESCAPE && event.getRepeatCount() == 0 && highlightedCategory != null) {
                listener.onClearSelection();
                return true;
            }
            if ((keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_SPACE) && event.getRepeatCount() == 0) {
                pendingClickIndex = -1;
                CustomUiDrawHelper.performHaptic(this, false);
                performClick();
                return true;
            }
            return super.onKeyDown(keyCode, event);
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
                    if (!scanning || !LumaMotion.canAnimateInteraction()) {
                        cancelShimmer();
                        return;
                    }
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

        private void cancelHighlight() {
            if (highlightAnim != null && highlightAnim.isRunning()) highlightAnim.cancel();
        }

        void cancelAnimations() {
            cancelReveal();
            cancelShimmer();
            cancelHighlight();
            snapHighlightToTargets();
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
            cancelAnimations();
            super.onDetachedFromWindow();
        }

        private void drawSegment(Canvas canvas, int i, float left, float right, float top, float bottom,
                                 float radius, boolean rtl) {
            float segW = right - left;
            float focus = segFocus[i];
            float alpha = segAlpha[i];
            float lift = maxLiftPx * focus;
            float segTop = top - lift;
            float segBottom = bottom + lift;
            float segR = radius + lift;
            segRect.set(left, segTop, right, segBottom);

            int drawColor = focus > 0.005f ? ColorUtils.blendARGB(segColors[i], segLitColors[i], focus) : segColors[i];
            segPaint.setColor(drawColor);
            segPaint.setAlpha(Math.round(255f * alpha));

            sheenMatrix.setScale(1f, segRect.height());
            sheenMatrix.postTranslate(0f, segTop);
            sheenShader.setLocalMatrix(sheenMatrix);
            sheenPaint.setAlpha(Math.round((dark ? 190f : 230f) * alpha));

            boolean drawCrest = focus > 0.01f;
            if (drawCrest) {
                crestShader.setLocalMatrix(sheenMatrix);
                crestPaint.setAlpha(Math.round((dark ? 225f : 245f) * focus * alpha));
                int rimColor = ColorUtils.blendARGB(Color.WHITE, segLitColors[i], dark ? 0.25f : 0.15f);
                highlightRimPaint.setColor(rimColor);
                highlightRimPaint.setAlpha(Math.round((dark ? 210f : 230f) * focus));
            }

            if (segmentCount == 1) {
                canvas.drawRoundRect(segRect, segR, segR, segPaint);
                canvas.drawRoundRect(segRect, segR, segR, sheenPaint);
                if (drawCrest) {
                    canvas.drawRoundRect(segRect, segR, segR, crestPaint);
                    float rimHalf = highlightRimPaint.getStrokeWidth() * 0.5f;
                    segRect.inset(rimHalf, rimHalf);
                    canvas.drawRoundRect(segRect, Math.max(0f, segR - rimHalf), Math.max(0f, segR - rimHalf), highlightRimPaint);
                }
            } else {
                float innerR = innerCornerPx + lift * 0.65f;
                float startR = i == 0 ? Math.min(segR, segW * 0.5f) : Math.min(innerR, segW * 0.35f);
                float endR = i == segmentCount - 1 ? Math.min(segR, segW * 0.5f) : Math.min(innerR, segW * 0.35f);
                float leftR = rtl ? endR : startR;
                float rightR = rtl ? startR : endR;
                segRadii[0] = segRadii[1] = segRadii[6] = segRadii[7] = leftR;
                segRadii[2] = segRadii[3] = segRadii[4] = segRadii[5] = rightR;
                segPath.rewind();
                segPath.addRoundRect(segRect, segRadii, Path.Direction.CW);
                canvas.drawPath(segPath, segPaint);
                canvas.drawPath(segPath, sheenPaint);
                if (drawCrest) {
                    canvas.drawPath(segPath, crestPaint);
                    float rimHalf = highlightRimPaint.getStrokeWidth() * 0.5f;
                    segRect.inset(rimHalf, rimHalf);
                    segRadii[0] = segRadii[1] = segRadii[6] = segRadii[7] = Math.max(0f, leftR - rimHalf);
                    segRadii[2] = segRadii[3] = segRadii[4] = segRadii[5] = Math.max(0f, rightR - rimHalf);
                    segPath.rewind();
                    segPath.addRoundRect(segRect, segRadii, Path.Direction.CW);
                    canvas.drawPath(segPath, highlightRimPaint);
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float rimW = rimPaint.getStrokeWidth();
            float insetX = rimW * 0.5f;
            float insetY = verticalHeadroomPx + rimW * 0.5f;
            trackRect.set(insetX, insetY, w - insetX, h - insetY);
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
                float activeGap = segmentCount > 1 ? gapPx * reveal : 0f;
                boolean rtl = LocaleController.isRTL;
                boolean hasElevated = false;

                float cursor = 0f;
                for (int i = 0; i < segmentCount; i++) {
                    float segW = segWidths[i] * reveal;
                    if (segW < 0.6f) {
                        cursor += segW + activeGap;
                        continue;
                    }
                    if (segFocus[i] > 0.01f) {
                        hasElevated = true;
                        cursor += segW + activeGap;
                        continue;
                    }
                    float left = rtl ? (trackRect.right - cursor - segW) : (trackRect.left + cursor);
                    drawSegment(canvas, i, left, left + segW, trackRect.top, trackRect.bottom, radius, rtl);
                    cursor += segW + activeGap;
                }

                canvas.drawRoundRect(trackRect, radius, radius, rimPaint);

                if (hasElevated) {
                    cursor = 0f;
                    for (int i = 0; i < segmentCount; i++) {
                        float segW = segWidths[i] * reveal;
                        if (segW >= 0.6f && segFocus[i] > 0.01f) {
                            float left = rtl ? (trackRect.right - cursor - segW) : (trackRect.left + cursor);
                            drawSegment(canvas, i, left, left + segW, trackRect.top, trackRect.bottom, radius, rtl);
                        }
                        cursor += segW + activeGap;
                    }
                }
                return;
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

    /** Tactile row container with optional inset hairline divider, continuous outer group rim, animated highlight wash, and unclipped focus ring. */
    private static final class CategoryRowView extends LinearLayout {
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path borderPath = new Path();
        private final RectF borderRect = new RectF();
        private final RectF highlightRect = new RectF();
        private final float[] highlightRadii = new float[8];
        private boolean showDivider;
        private boolean groupFirst;
        private boolean groupLast;
        private boolean drawGroupBorder;
        private float outerRadius;
        private float highlightAmount;
        private float highlightFrom;
        private float highlightTo;
        private boolean highlighted;
        private int highlightColor;
        private boolean highlightDark;
        private ValueAnimator highlightAnim;
        private final int dividerStartPx;
        private final int dividerEndPx;
        private final float barWidthPx;
        private final float barInsetYPx;
        private final float barEdgeXPx;
        private final float barCornerPadPx;
        private final float innerFocusRadiusPx;
        private final float focusHaloStrokePx;
        private final float focusRingStrokePx;

        CategoryRowView(Context context) {
            super(context);
            float sw = Math.max(1f, dpf2(0.6f));
            dividerPaint.setStrokeWidth(sw);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(sw);
            focusHaloPaint.setStyle(Paint.Style.STROKE);
            focusHaloStrokePx = dpf2(2.6f);
            focusHaloPaint.setStrokeWidth(focusHaloStrokePx);
            focusRingPaint.setStyle(Paint.Style.STROKE);
            focusRingStrokePx = Math.max(1.5f, dpf2(1.45f));
            focusRingPaint.setStrokeWidth(focusRingStrokePx);
            dividerStartPx = dp(56);
            dividerEndPx = dp(14);
            barWidthPx = dpf2(3.2f);
            barInsetYPx = dp(9);
            barEdgeXPx = dpf2(2.5f);
            barCornerPadPx = dpf2(2f);
            innerFocusRadiusPx = dp(2);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setDefaultFocusHighlightEnabled(false);
            }
        }

        private static float cornerClearance(float radius, float edgeX) {
            if (radius <= 0f || edgeX >= radius) return 0f;
            float dx = radius - edgeX;
            return radius - (float) Math.sqrt(Math.max(0f, radius * radius - dx * dx));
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

        void setHighlight(boolean active, int color, boolean dark, boolean animate) {
            this.highlightColor = color;
            this.highlightDark = dark;
            if (highlighted == active) {
                if (active) invalidate();
                return;
            }
            highlighted = active;
            highlightFrom = highlightAmount;
            highlightTo = active ? 1f : 0f;
            cancelHighlight();
            if (!animate || !LumaMotion.canAnimateInteraction() || !isAttachedToWindow()) {
                highlightAmount = highlightTo;
                invalidate();
                return;
            }
            if (highlightAnim == null) {
                highlightAnim = ValueAnimator.ofFloat(0f, 1f);
                highlightAnim.setDuration(180L);
                highlightAnim.addUpdateListener(anim -> {
                    float t = (float) anim.getAnimatedValue();
                    highlightAmount = highlightFrom + (highlightTo - highlightFrom) * t;
                    invalidate();
                });
            }
            highlightAnim.setInterpolator(LumaMotion.transition(REVEAL_DECEL, true));
            highlightAnim.start();
        }

        void cancelHighlight() {
            if (highlightAnim != null && highlightAnim.isRunning()) highlightAnim.cancel();
            highlightAmount = highlightTo;
        }

        @Override
        protected void onFocusChanged(boolean gainFocus, int direction, @Nullable Rect previouslyFocusedRect) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
            invalidate();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (isFocused()) invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelHighlight();
            animate().cancel();
            super.onDetachedFromWindow();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        private void drawContourStroke(Canvas canvas, float w, float h, float inset,
                                       float topR, float bottomR, Paint paint) {
            highlightRect.set(inset, inset, w - inset, h - inset);
            if (highlightRect.width() <= 0f || highlightRect.height() <= 0f) return;
            float maxR = Math.min(highlightRect.width(), highlightRect.height()) * 0.5f;
            float tr = Math.min(maxR, Math.max(0f, topR - inset));
            float br = Math.min(maxR, Math.max(0f, bottomR - inset));
            highlightRadii[0] = highlightRadii[1] = highlightRadii[2] = highlightRadii[3] = tr;
            highlightRadii[4] = highlightRadii[5] = highlightRadii[6] = highlightRadii[7] = br;
            borderPath.rewind();
            borderPath.addRoundRect(highlightRect, highlightRadii, Path.Direction.CW);
            canvas.drawPath(borderPath, paint);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (highlightAmount > 0.01f && w > 0f && h > 0f) {
                float tr = groupFirst ? outerRadius : 0f;
                float br = groupLast ? outerRadius : 0f;
                highlightRect.set(0f, 0f, w, h);
                highlightFillPaint.setColor(highlightColor);
                highlightFillPaint.setAlpha(Math.round((highlightDark ? 36f : 22f) * highlightAmount));
                if (tr > 0f || br > 0f) {
                    highlightRadii[0] = highlightRadii[1] = highlightRadii[2] = highlightRadii[3] = tr;
                    highlightRadii[4] = highlightRadii[5] = highlightRadii[6] = highlightRadii[7] = br;
                    borderPath.rewind();
                    borderPath.addRoundRect(highlightRect, highlightRadii, Path.Direction.CW);
                    canvas.drawPath(borderPath, highlightFillPaint);
                } else {
                    canvas.drawRect(highlightRect, highlightFillPaint);
                }
                float maxInsetY = h * 0.30f;
                float topClear = cornerClearance(tr, barEdgeXPx);
                float bottomClear = cornerClearance(br, barEdgeXPx);
                float insetTop = Math.min(maxInsetY, Math.max(barInsetYPx, topClear + barCornerPadPx));
                float insetBottom = Math.min(maxInsetY, Math.max(barInsetYPx, bottomClear + barCornerPadPx));
                float barL = LocaleController.isRTL ? (w - barEdgeXPx - barWidthPx) : barEdgeXPx;
                highlightBarPaint.setColor(highlightColor);
                highlightBarPaint.setAlpha(Math.round((highlightDark ? 235f : 215f) * highlightAmount));
                float r = barWidthPx * 0.5f;
                canvas.drawRoundRect(barL, insetTop, barL + barWidthPx, h - insetBottom, r, r, highlightBarPaint);
            }
            super.dispatchDraw(canvas);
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
            if (isFocused() && !isInTouchMode()) {
                int focusColor = highlightColor != 0 ? highlightColor : borderPaint.getColor();
                float topR = groupFirst ? outerRadius : innerFocusRadiusPx;
                float bottomR = groupLast ? outerRadius : innerFocusRadiusPx;
                focusHaloPaint.setColor(focusColor);
                focusHaloPaint.setAlpha(highlightDark ? 66 : 42);
                drawContourStroke(canvas, w, h, focusHaloStrokePx * 0.5f + dpf2(0.5f), topR, bottomR, focusHaloPaint);
                focusRingPaint.setColor(focusColor);
                focusRingPaint.setAlpha(highlightDark ? 236 : 210);
                drawContourStroke(canvas, w, h, focusRingStrokePx * 0.5f + dpf2(1.0f), topR, bottomR, focusRingPaint);
            }
        }
    }

    /** Celebratory static emerald glass card for the clean-cache state; zero onDraw allocations and zero idle shimmer. */
    private static final class CleanCacheCardView extends LinearLayout {
        private static final float[] HALO_STOPS = {0f, 0.45f, 1f};
        private static final float[] SHEEN_STOPS = {0f, 0.50f, 1f};
        private static final float[] CROWN_STOPS = {0f, 0.5f, 1f};
        private static final float[] RIM_STOPS = {0f, 0.46f, 1f};
        private static final float CROWN_WIDTH_FRACTION = 0.52f;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint haloRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint crownPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cardRect = new RectF();
        private final RectF rimRect = new RectF();
        private final RectF crownRect = new RectF();
        private final Path cardPath = new Path();
        private final Matrix haloMatrix = new Matrix();
        private final Matrix sheenMatrix = new Matrix();
        private final Matrix crownMatrix = new Matrix();
        private final Matrix rimMatrix = new Matrix();
        private final int[] tmp3 = new int[3];
        private RadialGradient haloShader;
        private LinearGradient sheenShader;
        private LinearGradient crownShader;
        private LinearGradient rimShader;
        private View badgeAnchor;
        private float cornerRadius;
        private int cachedSurface;
        private int cachedEmerald;
        private boolean cachedDark;
        private boolean cachedOled;
        private boolean shaderDirty = true;
        private float cachedW = Float.NaN;
        private float cachedH = Float.NaN;
        private float cachedHaloCx = Float.NaN;
        private float cachedHaloCy = Float.NaN;
        private float cachedHaloR = Float.NaN;
        private int innerRingColor;
        private int outerRingColor;
        private int cardCompositeColor;

        CleanCacheCardView(Context context) {
            super(context);
            setWillNotDraw(false);
            haloRingPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
            outerRimPaint.setStyle(Paint.Style.STROKE);
        }

        void setBadgeAnchor(View anchor) {
            this.badgeAnchor = anchor;
        }

        int getCardCompositeColor() {
            return cardCompositeColor;
        }

        void configure(int surface, int emerald, boolean dark, boolean oled, float radiusPx) {
            int solidSurface = ColorUtils.setAlphaComponent(surface, 255);
            int tinted = ColorUtils.blendARGB(solidSurface, emerald, oled ? 0.065f : dark ? 0.075f : 0.048f);
            int fillAlpha = dark ? 224 : 242;
            fillPaint.setColor(ColorUtils.setAlphaComponent(tinted, fillAlpha));
            cardCompositeColor = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(tinted, fillAlpha), solidSurface);
            cornerRadius = radiusPx;
            innerRingColor = ColorUtils.setAlphaComponent(emerald, oled ? 76 : dark ? 86 : 64);
            outerRingColor = ColorUtils.setAlphaComponent(emerald, oled ? 36 : dark ? 42 : 30);

            if (shaderDirty || cachedSurface != solidSurface || cachedEmerald != emerald
                    || cachedDark != dark || cachedOled != oled) {
                cachedSurface = solidSurface;
                cachedEmerald = emerald;
                cachedDark = dark;
                cachedOled = oled;
                shaderDirty = false;

                tmp3[0] = ColorUtils.setAlphaComponent(emerald, oled ? 68 : dark ? 76 : 44);
                tmp3[1] = ColorUtils.setAlphaComponent(emerald, oled ? 22 : dark ? 26 : 16);
                tmp3[2] = 0x00000000;
                haloShader = new RadialGradient(0f, 0f, 1f, tmp3, HALO_STOPS, Shader.TileMode.CLAMP);
                haloGlowPaint.setShader(haloShader);

                tmp3[0] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 22 : dark ? 26 : 54);
                tmp3[1] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 7 : dark ? 9 : 16);
                tmp3[2] = 0x00FFFFFF;
                sheenShader = new LinearGradient(0f, 0f, 0f, 0.44f, tmp3, SHEEN_STOPS, Shader.TileMode.CLAMP);
                sheenPaint.setShader(sheenShader);

                tmp3[0] = 0x00FFFFFF;
                tmp3[1] = ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(emerald, Color.WHITE, dark ? 0.65f : 0.78f),
                        oled ? 92 : dark ? 104 : 150);
                tmp3[2] = 0x00FFFFFF;
                crownShader = new LinearGradient(0f, 0f, 1f, 0f, tmp3, CROWN_STOPS, Shader.TileMode.CLAMP);
                crownPaint.setShader(crownShader);

                int rimTop = ColorUtils.blendARGB(emerald, Color.WHITE, dark ? 0.48f : 0.30f);
                tmp3[0] = ColorUtils.setAlphaComponent(rimTop, oled ? 116 : dark ? 128 : 98);
                tmp3[1] = ColorUtils.setAlphaComponent(emerald, oled ? 44 : dark ? 52 : 36);
                tmp3[2] = ColorUtils.setAlphaComponent(emerald, oled ? 68 : dark ? 76 : 54);
                rimShader = new LinearGradient(0f, 0f, 0f, 1f, tmp3, RIM_STOPS, Shader.TileMode.CLAMP);
                rimPaint.setShader(rimShader);

                cachedW = Float.NaN;
                cachedHaloR = Float.NaN;
            }
            invalidate();
        }

        private void updateBounds(float w, float h, float r) {
            if (w == cachedW && h == cachedH) return;
            cachedW = w;
            cachedH = h;
            cardPath.rewind();
            cardPath.addRoundRect(cardRect, r, r, Path.Direction.CW);
            if (sheenShader != null) {
                sheenMatrix.setScale(w, h);
                sheenShader.setLocalMatrix(sheenMatrix);
            }
            if (rimShader != null) {
                rimMatrix.setScale(w, h);
                rimShader.setLocalMatrix(rimMatrix);
            }
            if (crownShader != null) {
                float crownW = w * CROWN_WIDTH_FRACTION;
                float crownL = (w - crownW) * 0.5f;
                crownMatrix.setScale(Math.max(1f, crownW), 1f);
                crownMatrix.postTranslate(crownL, 0f);
                crownShader.setLocalMatrix(crownMatrix);
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            cardRect.set(0f, 0f, w, h);
            float r = Math.min(cornerRadius, Math.min(w, h) * 0.5f);
            updateBounds(w, h, r);

            canvas.drawRoundRect(cardRect, r, r, fillPaint);

            float badgeCx = w * 0.5f;
            float badgeCy = dp(66);
            float badgeR = dp(30);
            if (badgeAnchor != null && badgeAnchor.getWidth() > 0 && badgeAnchor.getHeight() > 0) {
                badgeCx = badgeAnchor.getLeft() + badgeAnchor.getWidth() * 0.5f;
                badgeCy = badgeAnchor.getTop() + badgeAnchor.getHeight() * 0.5f;
                badgeR = Math.min(badgeAnchor.getWidth(), badgeAnchor.getHeight()) * 0.5f;
            }
            float haloR = Math.max(badgeR * 2.85f, dp(88));

            int save = canvas.save();
            canvas.clipPath(cardPath);
            if (haloShader != null) {
                if (badgeCx != cachedHaloCx || badgeCy != cachedHaloCy || haloR != cachedHaloR) {
                    cachedHaloCx = badgeCx;
                    cachedHaloCy = badgeCy;
                    cachedHaloR = haloR;
                    haloMatrix.setScale(haloR, haloR);
                    haloMatrix.postTranslate(badgeCx, badgeCy);
                    haloShader.setLocalMatrix(haloMatrix);
                }
                canvas.drawRect(cardRect, haloGlowPaint);
            }
            haloRingPaint.setStrokeWidth(Math.max(1f, dpf2(1.0f)));
            haloRingPaint.setColor(innerRingColor);
            canvas.drawCircle(badgeCx, badgeCy, badgeR + dp(10.5f), haloRingPaint);
            haloRingPaint.setStrokeWidth(Math.max(1f, dpf2(0.75f)));
            haloRingPaint.setColor(outerRingColor);
            canvas.drawCircle(badgeCx, badgeCy, badgeR + dp(22f), haloRingPaint);

            if (sheenShader != null && CustomUiConfig.isEffectiveGlassSheen()) {
                canvas.drawRect(cardRect, sheenPaint);
            }
            canvas.restoreToCount(save);

            if (crownShader != null) {
                float crownW = w * CROWN_WIDTH_FRACTION;
                float crownL = (w - crownW) * 0.5f;
                float glintH = Math.max(1f, dpf2(1.05f));
                float glintTop = cachedDark ? dpf2(0.7f) : dpf2(0.95f);
                crownRect.set(crownL, glintTop, crownL + crownW, glintTop + glintH);
                canvas.drawRoundRect(crownRect, glintH * 0.5f, glintH * 0.5f, crownPaint);
            }

            if (!cachedDark) {
                float outerSw = Math.max(1f, dpf2(0.6f));
                outerRimPaint.setStrokeWidth(outerSw);
                outerRimPaint.setColor(0x16000000);
                rimRect.set(cardRect);
                rimRect.inset(outerSw * 0.5f, outerSw * 0.5f);
                canvas.drawRoundRect(rimRect, Math.max(0f, r - outerSw * 0.5f),
                        Math.max(0f, r - outerSw * 0.5f), outerRimPaint);
            }

            if (rimShader != null) {
                float rimSw = Math.max(1f, dpf2(0.85f));
                float inset = cachedDark ? rimSw * 0.5f : rimSw * 1.15f;
                rimPaint.setStrokeWidth(rimSw);
                rimRect.set(cardRect);
                rimRect.inset(inset, inset);
                canvas.drawRoundRect(rimRect, Math.max(0f, r - inset),
                        Math.max(0f, r - inset), rimPaint);
            }
        }
    }

    /** Layered emerald glass circular check badge with zero draw allocations. */
    private static final class CheckBadgeDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerGlintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private final int[] fillColors = new int[2];
        private final int[] glintColors = new int[3];
        private final float[] glintStops = {0f, 0.5f, 1f};
        private LinearGradient fillShader;
        private LinearGradient glintShader;
        private int cachedEmerald;
        private boolean cachedDark;
        private boolean dirty = true;
        private int badgeComposite;
        private float cachedCx = Float.NaN, cachedCy = Float.NaN, cachedR = Float.NaN;

        CheckBadgeDrawable() {
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(1.2f, dpf2(1.15f)));
        }

        int getBadgeComposite() {
            return badgeComposite;
        }

        void update(int emerald, int cardComposite, boolean dark) {
            int topFill = ColorUtils.setAlphaComponent(emerald, dark ? 72 : 46);
            int bottomFill = ColorUtils.setAlphaComponent(emerald, dark ? 34 : 20);
            badgeComposite = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(emerald, dark ? 52 : 34),
                    ColorUtils.setAlphaComponent(cardComposite, 255));
            if (dirty || cachedEmerald != emerald || cachedDark != dark) {
                dirty = false;
                cachedEmerald = emerald;
                cachedDark = dark;
                fillColors[0] = topFill;
                fillColors[1] = bottomFill;
                fillShader = new LinearGradient(0f, 0f, 0f, 1f, fillColors, null, Shader.TileMode.CLAMP);
                fillPaint.setShader(fillShader);
                glintColors[0] = ColorUtils.setAlphaComponent(Color.WHITE, dark ? 86 : 140);
                glintColors[1] = ColorUtils.setAlphaComponent(Color.WHITE, dark ? 18 : 34);
                glintColors[2] = 0x00FFFFFF;
                glintShader = new LinearGradient(0f, 0f, 0f, 0.56f, glintColors, glintStops, Shader.TileMode.CLAMP);
                innerGlintPaint.setShader(glintShader);
                rimPaint.setColor(ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(emerald, Color.WHITE, dark ? 0.30f : 0.08f),
                        dark ? 168 : 124));
                cachedR = Float.NaN;
                invalidateSelf();
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty() || fillShader == null) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float r = Math.min(b.width(), b.height()) * 0.5f;
            if (r <= 0f) return;
            if (cx != cachedCx || cy != cachedCy || r != cachedR) {
                cachedCx = cx;
                cachedCy = cy;
                cachedR = r;
                matrix.setScale(1f, r * 2f);
                matrix.postTranslate(0f, cy - r);
                fillShader.setLocalMatrix(matrix);
                glintShader.setLocalMatrix(matrix);
            }
            canvas.drawCircle(cx, cy, r, fillPaint);
            canvas.drawCircle(cx, cy, r, innerGlintPaint);
            float sw = rimPaint.getStrokeWidth();
            canvas.drawCircle(cx, cy, Math.max(0f, r - sw * 0.5f), rimPaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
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
        final GradientDrawable[] legendSlotBgs = new GradientDrawable[MAX_CATEGORIES];
        final GradientDrawable[] legendDotDrawables = new GradientDrawable[MAX_CATEGORIES];
        final TextView[] legendLabels = new TextView[MAX_CATEGORIES];
        final TextView[] legendPercents = new TextView[MAX_CATEGORIES];
        final LumaCacheAnalyzer.Category[] legendCategories = new LumaCacheAnalyzer.Category[MAX_CATEGORIES];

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
            bar.setListener(new SegmentedBreakdownBar.Listener() {
                @Override
                public void onToggleCategory(LumaCacheAnalyzer.Category category) {
                    toggleCategorySelection(category);
                }

                @Override
                public void onClearSelection() {
                    clearHighlight();
                }
            });
            card.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 17, 0, 12, 0, 0));

            legendContainer = new LinearLayout(c);
            legendContainer.setOrientation(LinearLayout.VERTICAL);
            int slotRadius = dp(9);
            for (int r = 0; r < LEGEND_ROWS; r++) {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                for (int col = 0; col < 2; col++) {
                    final int idx = r * 2 + col;
                    LinearLayout slot = new LinearLayout(c);
                    slot.setOrientation(LinearLayout.HORIZONTAL);
                    slot.setGravity(Gravity.CENTER_VERTICAL);
                    slot.setPadding(dp(6), dp(4), dp(6), dp(4));
                    slot.setMinimumHeight(dp(28));
                    GradientDrawable slotBg = new GradientDrawable();
                    slotBg.setCornerRadius(slotRadius);
                    slotBg.setColor(Color.TRANSPARENT);
                    slot.setBackground(slotBg);
                    slot.setClickable(true);
                    slot.setFocusable(true);
                    slot.setOnClickListener(v -> {
                        LumaCacheAnalyzer.Category cat = legendCategories[idx];
                        if (cat != null) {
                            CustomUiDrawHelper.performHaptic(v, false);
                            toggleCategorySelection(cat);
                        }
                    });
                    slot.setOnFocusChangeListener((v, hasFocus) -> {
                        LumaCacheAnalyzer.Category cat = legendCategories[idx];
                        if (cat != null) setFocusedCategory(cat, hasFocus);
                    });
                    slot.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                        @Override
                        public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                            super.onInitializeAccessibilityNodeInfo(host, info);
                            info.setSelected(host.isSelected());
                        }
                    });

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
                    if (col == 0) slotLp.setMarginEnd(dp(6));
                    row.addView(slot, slotLp);

                    legendSlots[idx] = slot;
                    legendSlotBgs[idx] = slotBg;
                    legendDotDrawables[idx] = dotBg;
                    legendLabels[idx] = label;
                    legendPercents[idx] = pct;
                }
                legendRows[r] = row;
                legendContainer.addView(row, LayoutHelper.createLinear(
                        LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, r == 0 ? 9 : 3, 0, 0));
            }
            card.addView(legendContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    private final class CategoryHolder extends RecyclerView.ViewHolder {
        final CategoryRowView card;
        final FrameLayout dotBadge;
        final GradientDrawable dotBadgeBg;
        final GradientDrawable dotBg;
        final TextView title;
        final TextView size;
        final TextView sub;
        final TextView share;
        final CategoryBarView bar;
        final ImageView clearBtn;
        LumaCacheAnalyzer.CategorySummary boundSummary;

        CategoryHolder(Context c) {
            super(new CategoryRowView(c));
            card = (CategoryRowView) itemView;
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPaddingRelative(dp(14), dp(12), dp(4), dp(12));
            card.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            card.setLayoutParams(new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            card.setClickable(true);
            card.setFocusable(true);
            card.setLongClickable(true);
            card.setOnClickListener(v -> {
                if (boundSummary != null) {
                    CustomUiDrawHelper.performHaptic(v, false);
                    toggleCategorySelection(boundSummary.category());
                }
            });
            card.setOnLongClickListener(v -> {
                if (boundSummary != null) {
                    CustomUiDrawHelper.performHaptic(v, true);
                    confirmClearCategory(boundSummary);
                    return true;
                }
                return false;
            });
            card.setOnFocusChangeListener((v, hasFocus) -> {
                if (boundSummary != null) setFocusedCategory(boundSummary.category(), hasFocus);
            });
            card.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setSelected(host.isSelected());
                }
            });

            dotBadge = new FrameLayout(c);
            dotBadgeBg = new GradientDrawable();
            dotBadge.setBackground(dotBadgeBg);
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

            clearBtn = new ImageView(c);
            clearBtn.setImageResource(R.drawable.msg_delete);
            clearBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            clearBtn.setClickable(true);
            clearBtn.setFocusable(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                clearBtn.setDefaultFocusHighlightEnabled(false);
            }
            clearBtn.setOnClickListener(v -> {
                if (boundSummary != null) {
                    CustomUiDrawHelper.performHaptic(v, false);
                    confirmClearCategory(boundSummary);
                }
            });
            clearBtn.setOnFocusChangeListener((v, hasFocus) -> {
                if (boundSummary != null) setFocusedCategory(boundSummary.category(), hasFocus);
            });
            LinearLayout.LayoutParams clearLp = LayoutHelper.createLinear(48, 48);
            card.addView(clearBtn, clearLp);
        }
    }

    private final class FileHolder extends RecyclerView.ViewHolder {
        final BouncyCardLayout row;
        final FrameLayout dotBadge;
        final GradientDrawable dotBadgeBg;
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
            dotBadgeBg = new GradientDrawable();
            dotBadge.setBackground(dotBadgeBg);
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
        final CleanCacheCardView card;
        final FrameLayout iconCircle;
        final CheckBadgeDrawable badgeDrawable;
        final ImageView icon;
        final TextView zeroPill;
        final GradientDrawable zeroPillBg;
        final TextView title;
        final TextView subtitle;

        EmptyHolder(Context c) {
            super(new CleanCacheCardView(c));
            card = (CleanCacheCardView) itemView;
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(24), dp(36), dp(24), dp(32));
            card.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            lp.topMargin = dp(8);
            card.setLayoutParams(lp);

            iconCircle = new FrameLayout(c);
            badgeDrawable = new CheckBadgeDrawable();
            iconCircle.setBackground(badgeDrawable);
            icon = new ImageView(c);
            icon.setImageResource(R.drawable.ic_ab_done);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            iconCircle.addView(icon, LayoutHelper.createFrame(28, 28, Gravity.CENTER));
            card.addView(iconCircle, LayoutHelper.createLinear(60, 60, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 16));
            card.setBadgeAnchor(iconCircle);

            zeroPill = new TextView(c);
            zeroPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            zeroPill.setTypeface(AndroidUtilities.bold());
            zeroPill.setFontFeatureSettings("tnum");
            zeroPill.setLetterSpacing(0.03f);
            zeroPill.setIncludeFontPadding(false);
            zeroPill.setMaxLines(1);
            zeroPill.setText(LumaCacheAnalyzer.formatBytes(0L));
            zeroPill.setPadding(dp(11), dp(3.5f), dp(11), dp(3.5f));
            zeroPillBg = new GradientDrawable();
            zeroPillBg.setCornerRadius(dp(12));
            zeroPill.setBackground(zeroPillBg);
            card.addView(zeroPill, LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 10));

            title = new TextView(c);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            title.setTypeface(AndroidUtilities.bold());
            title.setLetterSpacing(-0.01f);
            title.setGravity(Gravity.CENTER);
            title.setText(getString(R.string.LumaCacheEmpty));
            card.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitle = new TextView(c);
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            subtitle.setLineSpacing(dpf2(2f), 1.15f);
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
        public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
            if (holder instanceof HeroHolder h) {
                h.bar.cancelAnimations();
                for (int i = 0; i < MAX_CATEGORIES; i++) {
                    h.legendSlots[i].animate().cancel();
                }
            } else if (holder instanceof CategoryHolder ch) {
                ch.card.cancelHighlight();
                ch.card.animate().cancel();
            }
            super.onViewRecycled(holder);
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
            LumaCacheAnalyzer.Category active = effectiveCategory();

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
                    h.bar.bind(categories, 0L, 0, true, dark, ink, completedVersion, null);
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
                    h.bar.bind(categories, totalBytes, totalFiles, false, dark, ink, completedVersion, active);

                    int count = Math.min(MAX_CATEGORIES, categories.size());
                    h.legendContainer.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
                    for (int row = 0; row < LEGEND_ROWS; row++) {
                        int firstIdx = row * 2;
                        h.legendRows[row].setVisibility(firstIdx < count ? View.VISIBLE : View.GONE);
                    }
                    for (int i = 0; i < MAX_CATEGORIES; i++) {
                        if (i < count) {
                            LumaCacheAnalyzer.CategorySummary cs = categories.get(i);
                            String catName = categoryName(cs.category());
                            String pctText = formatPercent(cs.bytes(), totalBytes);
                            h.legendCategories[i] = cs.category();
                            h.legendSlots[i].setVisibility(View.VISIBLE);
                            h.legendSlots[i].setClickable(true);
                            h.legendSlots[i].setFocusable(true);
                            h.legendSlots[i].setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                            h.legendSlots[i].setContentDescription(catName + ", "
                                    + LumaCacheAnalyzer.formatBytes(cs.bytes()) + ", " + pctText);
                            h.legendDotDrawables[i].setColor(categoryColor(cs.category(), dark));
                            h.legendLabels[i].setTextColor(ink);
                            h.legendLabels[i].setText(catName);
                            h.legendPercents[i].setTextColor(muted);
                            h.legendPercents[i].setText(pctText);
                        } else {
                            h.legendCategories[i] = null;
                            h.legendSlots[i].setVisibility(View.INVISIBLE);
                            h.legendSlots[i].setClickable(false);
                            h.legendSlots[i].setFocusable(false);
                            h.legendSlots[i].setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                            h.legendSlots[i].animate().cancel();
                            h.legendSlots[i].setAlpha(1f);
                        }
                    }
                    syncLegendSlots(h, active, dark, surface, ink, false);
                }
            } else if (type == TYPE_EMPTY) {
                EmptyHolder h = (EmptyHolder) holder;
                float r = dp(20);
                int emerald = categoryColor(LumaCacheAnalyzer.Category.PHOTO, dark);
                boolean oled = dark && ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(surface, 255)) <= 0.012;
                h.card.configure(surface, emerald, dark, oled, r);
                int cardComposite = h.card.getCardCompositeColor();
                h.badgeDrawable.update(emerald, cardComposite, dark);
                int badgeComposite = h.badgeDrawable.getBadgeComposite();
                h.icon.setColorFilter(
                        CustomUiDrawHelper.ensureContrast(emerald, badgeComposite, 4.5), PorterDuff.Mode.SRC_IN);
                int pillFill = ColorUtils.setAlphaComponent(emerald, dark ? 44 : 26);
                int pillComposite = ColorUtils.compositeColors(pillFill, cardComposite);
                h.zeroPillBg.setColor(pillFill);
                h.zeroPillBg.setStroke(Math.max(1, dp(0.6f)),
                        ColorUtils.setAlphaComponent(emerald, dark ? 116 : 82));
                h.zeroPill.setTextColor(CustomUiDrawHelper.readableText(emerald, pillComposite));
                h.title.setTextColor(CustomUiDrawHelper.readableText(ink, cardComposite));
                h.subtitle.setTextColor(CustomUiDrawHelper.readableText(muted, cardComposite));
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
                String catName = categoryName(cs.category());
                CategoryHolder h = (CategoryHolder) holder;
                h.boundSummary = cs;
                int borderColor = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 18);
                h.card.setBackground(roundedCardBackground(
                        surface, dark, isFirst ? outer : 0f, isLast ? outer : 0f, true, isFirst && isLast));
                h.card.setChrome(!isLast, isFirst, isLast, outer, dividerColor, borderColor);
                applyDotBadge(h.dotBadgeBg, catColor, dark, dp(10));
                h.dotBg.setColor(catColor);
                h.title.setTextColor(ink);
                h.title.setText(catName);
                h.size.setTextColor(CustomUiDrawHelper.readableText(catColor, surface));
                h.size.setText(LumaCacheAnalyzer.formatBytes(cs.bytes()));
                h.sub.setTextColor(muted);
                h.sub.setText(LocaleController.formatPluralString("Files", cs.fileCount(), cs.fileCount()));
                h.share.setTextColor(muted);
                h.share.setText(formatPercent(cs.bytes(), totalBytes));
                float ratio = totalBytes > 0L ? Math.max(0.02f, Math.min(1f, cs.bytes() / (float) totalBytes)) : 0f;
                h.bar.bind(ratio, catColor, ColorUtils.setAlphaComponent(ink, dark ? 28 : 18));
                int clearTint = CustomUiDrawHelper.ensureContrast(muted, surface, 3.0);
                int clearRipple = ColorUtils.setAlphaComponent(SWIPE_DELETE_COLOR, dark ? 52 : 34);
                h.clearBtn.setColorFilter(clearTint, PorterDuff.Mode.SRC_IN);
                h.clearBtn.setBackground(createClearButtonBackground(dp(40), clearRipple, catColor, dark));
                h.clearBtn.setContentDescription(LocaleController.formatString(R.string.LumaCacheClearCategoryTitle, catName));
                syncCategoryRow(h, cs.category(), active, dark, false);
            } else {
                LumaCacheAnalyzer.FileEntry fe = largestFiles.get(fileIndexForPosition(position));
                float r = dp(16);
                int catColor = categoryColor(fe.category(), dark);
                FileHolder h = (FileHolder) holder;
                h.row.setBackground(roundedCardBackground(surface, dark, r, r, true, true));
                applyDotBadge(h.dotBadgeBg, catColor, dark, dp(9));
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

package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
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
import java.util.LinkedHashSet;
import java.util.List;

/** Sleek Luma cache analyzer showing top categories and largest cached files with swipe-to-delete. */
public class LumaCacheAnalyzerActivity extends BaseFragment {
    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CATEGORY = 1;
    private static final int TYPE_FILE_HEADER = 2;
    private static final int TYPE_FILE = 3;
    private static final int TYPE_EMPTY = 4;

    private final List<LumaCacheAnalyzer.CategorySummary> categories = new ArrayList<>();
    private final List<LumaCacheAnalyzer.FileEntry> largestFiles = new ArrayList<>();
    private final List<File> allowedRoots = new ArrayList<>();
    private long totalBytes;
    private int totalFiles;
    private boolean scanning = true;
    private int scanGeneration;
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
        actionBar.createMenu().addItem(1, R.drawable.msg_reset);

        FrameLayout root = new FrameLayout(context);
        SettingsBackdrop.add(this, root, false);

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setPadding(dp(12), dp(8), dp(12), dp(24));
        listView.setClipToPadding(false);
        adapter = new Adapter();
        listView.setAdapter(adapter);
        root.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        ItemTouchHelper swipe = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);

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
                if (Math.abs(dX) > 2f) {
                    bg.setColor(0xD9E5484D);
                    c.drawRoundRect(item.getLeft(), item.getTop() + dp(3), item.getRight(), item.getBottom() - dp(3),
                            dp(14), dp(14), bg);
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
                if (idx >= 0 && idx < categories.size()) confirmClearCategory(categories.get(idx));
            } else if (type == TYPE_FILE) {
                int idx = fileIndexForPosition(position);
                if (idx >= 0 && idx < largestFiles.size()) deleteSingleFile(largestFiles.get(idx));
            }
        });

        fragmentView = root;
        startScan();
        return fragmentView;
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
        showDialog(new AlertDialog.Builder(context, getResourceProvider())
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

    private static void updateBarWidth(View barFill, int hostWidth, float ratio) {
        ViewGroup.LayoutParams lp = barFill.getLayoutParams();
        int w = Math.max(dp(6), Math.round(hostWidth * ratio));
        if (lp.width != w) {
            lp.width = w;
            barFill.setLayoutParams(lp);
        }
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

    private GradientDrawable cardBackground(int surface) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(16));
        boolean dark = Theme.isCurrentThemeDark();
        d.setColor(ColorUtils.setAlphaComponent(surface, dark ? 210 : 228));
        d.setStroke(Math.max(1, dp(0.6f)),
                ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 16));
        return d;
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
            View v;
            if (viewType == TYPE_HEADER || viewType == TYPE_EMPTY || viewType == TYPE_FILE_HEADER) {
                TextView tv = new TextView(c);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, viewType == TYPE_FILE_HEADER ? 13 : 15);
                if (viewType != TYPE_FILE_HEADER) tv.setTypeface(AndroidUtilities.bold());
                tv.setPadding(dp(14), dp(12), dp(14), dp(8));
                v = tv;
            } else if (viewType == TYPE_CATEGORY) {
                LinearLayout card = new LinearLayout(c);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                LinearLayout top = new LinearLayout(c);
                top.setOrientation(LinearLayout.HORIZONTAL);
                TextView title = new TextView(c);
                title.setTag("title");
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                title.setTypeface(AndroidUtilities.bold());
                top.addView(title, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
                TextView size = new TextView(c);
                size.setTag("size");
                size.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                size.setTypeface(AndroidUtilities.bold());
                top.addView(size, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                card.addView(top);
                TextView sub = new TextView(c);
                sub.setTag("sub");
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                card.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 8));
                FrameLayout barHost = new FrameLayout(c);
                barHost.setTag("barHost");
                View fill = new View(c);
                fill.setTag("barFill");
                barHost.addView(fill, LayoutHelper.createFrame(0, 5, Gravity.START | Gravity.CENTER_VERTICAL));
                card.addView(barHost, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 6));
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
                lp.topMargin = dp(4);
                lp.bottomMargin = dp(4);
                card.setLayoutParams(lp);
                v = card;
            } else {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(10), dp(14), dp(10));
                LinearLayout texts = new LinearLayout(c);
                texts.setOrientation(LinearLayout.VERTICAL);
                TextView name = new TextView(c);
                name.setTag("name");
                name.setMaxLines(1);
                name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                texts.addView(name);
                TextView cat = new TextView(c);
                cat.setTag("cat");
                cat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                texts.addView(cat);
                row.addView(texts, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
                TextView size = new TextView(c);
                size.setTag("size");
                size.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                size.setTypeface(AndroidUtilities.bold());
                row.addView(size, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));
                RecyclerView.LayoutParams rowLp = new RecyclerView.LayoutParams(
                        LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
                rowLp.topMargin = dp(3);
                rowLp.bottomMargin = dp(3);
                row.setLayoutParams(rowLp);
                v = row;
            }
            return new RecyclerView.ViewHolder(v) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = getItemViewType(position);
            int surface = Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider());
            int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider());
            int muted = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, getResourceProvider());
            int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, getResourceProvider()));
            View v = holder.itemView;

            if (type == TYPE_HEADER) {
                TextView tv = (TextView) v;
                tv.setTextColor(ink);
                tv.setText(scanning ? getString(R.string.LumaCacheScanning)
                        : LocaleController.formatString(R.string.LumaCacheTotal, LumaCacheAnalyzer.formatBytes(totalBytes), totalFiles));
            } else if (type == TYPE_EMPTY) {
                TextView tv = (TextView) v;
                tv.setTextColor(muted);
                tv.setGravity(Gravity.CENTER);
                tv.setText(getString(R.string.LumaCacheEmpty));
            } else if (type == TYPE_FILE_HEADER) {
                TextView tv = (TextView) v;
                tv.setTextColor(muted);
                tv.setText(getString(R.string.LumaCacheTopFiles));
            } else if (type == TYPE_CATEGORY) {
                LumaCacheAnalyzer.CategorySummary cs = categories.get(position - 1);
                v.setBackground(cardBackground(surface));
                TextView title = v.findViewWithTag("title");
                TextView size = v.findViewWithTag("size");
                TextView sub = v.findViewWithTag("sub");
                FrameLayout barHost = v.findViewWithTag("barHost");
                View barFill = v.findViewWithTag("barFill");
                title.setTextColor(ink);
                title.setText(categoryName(cs.category()));
                size.setTextColor(CustomUiDrawHelper.readableText(accent, surface));
                size.setText(LumaCacheAnalyzer.formatBytes(cs.bytes()));
                sub.setTextColor(muted);
                sub.setText(LocaleController.formatString(R.string.LumaCacheFilesCount, cs.fileCount(),
                        LumaCacheAnalyzer.formatBytes(cs.bytes())));
                GradientDrawable track = new GradientDrawable();
                track.setCornerRadius(dp(3));
                track.setColor(ColorUtils.setAlphaComponent(ink, 26));
                barHost.setBackground(track);
                GradientDrawable fill = new GradientDrawable();
                fill.setCornerRadius(dp(3));
                fill.setColor(accent);
                barFill.setBackground(fill);
                float ratio = totalBytes > 0L ? Math.max(0.03f, Math.min(1f, cs.bytes() / (float) totalBytes)) : 0f;
                int hostWidth = barHost.getWidth();
                if (hostWidth > 0) {
                    updateBarWidth(barFill, hostWidth, ratio);
                } else {
                    barHost.post(() -> {
                        int measured = barHost.getWidth();
                        if (measured > 0) updateBarWidth(barFill, measured, ratio);
                    });
                }
            } else {
                LumaCacheAnalyzer.FileEntry fe = largestFiles.get(fileIndexForPosition(position));
                v.setBackground(cardBackground(surface));
                TextView name = v.findViewWithTag("name");
                TextView cat = v.findViewWithTag("cat");
                TextView size = v.findViewWithTag("size");
                name.setTextColor(ink);
                name.setText(fe.name());
                cat.setTextColor(muted);
                cat.setText(categoryName(fe.category()));
                size.setTextColor(CustomUiDrawHelper.readableText(accent, surface));
                size.setText(LumaCacheAnalyzer.formatBytes(fe.bytes()));
            }
        }
    }
}

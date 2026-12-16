package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

import java.util.ArrayList;
import java.util.Collections;

/** Results use localized labels only. The editors and any saved values stay out of the index. */
final class StudioSearchList extends FrameLayout {
    private final ListView list;
    private final Results adapter;
    private final Utilities.Callback<StudioEntry> select;

    StudioSearchList(Context context, int accent, Utilities.Callback<StudioEntry> select) {
        super(context);
        this.select = select;
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        setBackgroundColor(surface);
        TextView empty = new TextView(context);
        empty.setGravity(Gravity.CENTER);
        empty.setText(LocaleController.getString(R.string.CustomStudioNoResults));
        empty.setPadding(dp(20), 0, dp(20), 0);
        empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        empty.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), surface));
        empty.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(empty);
        list = new ListView(context);
        list.setDivider(null);
        list.setSelector(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        list.setEmptyView(empty);
        adapter = new Results(CustomUiDrawHelper.readableText(accent, surface));
        list.setOnItemClickListener((parent, view, position, id) -> select.run(adapter.getItem(position)));
        list.setAdapter(adapter);
        addView(list);
        search("");
    }

    void search(String text) {
        StudioSearchQuery query = new StudioSearchQuery(text);
        adapter.results.clear();
        for (Result result : adapter.index) {
            result.rank = query.rank(result.title, result.path, result.entry.section == null);
            if (result.rank >= 0) adapter.results.add(result);
        }
        Collections.sort(adapter.results, (left, right) -> Integer.compare(left.rank, right.rank));
        adapter.notifyDataSetChanged();
        list.setSelection(0);
    }

    void submit() {
        if (adapter.getCount() == 1) select.run(adapter.getItem(0));
    }

    private static final class Result {
        final StudioEntry entry;
        final String title;
        final String path;
        int rank;

        Result(StudioEntry entry) {
            this.entry = entry;
            title = entry.title();
            path = entry.path();
        }
    }

    private static final class Results extends BaseAdapter {
        final ArrayList<Result> index = new ArrayList<>();
        final ArrayList<Result> results = new ArrayList<>();
        private final int pathColor;

        Results(int pathColor) {
            this.pathColor = pathColor;
            for (StudioEntry entry : StudioEntry.values()) index.add(new Result(entry));
        }

        @Override public int getCount() { return results.size(); }
        @Override public StudioEntry getItem(int position) { return results.get(position).entry; }
        @Override public long getItemId(int position) { return getItem(position).ordinal(); }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            Row row = recycled == null ? new Row(parent.getContext(), pathColor) : (Row) recycled;
            Result result = results.get(position);
            row.title.setText(result.title);
            row.path.setText(result.path);
            row.path.setVisibility(result.path.equalsIgnoreCase(result.title) ? GONE : VISIBLE);
            return row;
        }
    }

    private static final class Row extends LinearLayout {
        final TextView title;
        final TextView path;

        Row(Context context, int accent) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(60));
            setPadding(dp(20), dp(10), dp(20), dp(10));
            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            addView(title);
            path = new TextView(context);
            path.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            path.setTextColor(accent);
            path.setPadding(0, dp(2), 0, 0);
            addView(path);
        }
    }
}

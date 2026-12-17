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

/** Shared by the appearance studio and mod settings. Choosing a result only navigates. */
final class StudioSearchList extends FrameLayout {
    private final ListView list;
    private final Results adapter;
    private final SettingsSearchIndex index;

    StudioSearchList(Context context, int accent, Utilities.Callback<StudioEntry> select) {
        this(context, accent, studioIndex(select));
    }

    private static SettingsSearchIndex studioIndex(Utilities.Callback<StudioEntry> select) {
        SettingsSearchIndex index = new SettingsSearchIndex();
        for (StudioEntry entry : StudioEntry.values()) {
            index.add(entry.title(), entry.path(), entry.section == null, () -> select.run(entry));
        }
        return index;
    }

    StudioSearchList(Context context, int accent, SettingsSearchIndex index) {
        super(context);
        this.index = index;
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
        adapter = new Results(index, CustomUiDrawHelper.readableText(accent, surface));
        list.setOnItemClickListener((parent, view, position, id) -> adapter.getItem(position).reveal.run());
        list.setAdapter(adapter);
        addView(list);
        search("");
    }

    void search(String text) {
        index.search(text);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
    }

    void submit() {
        index.submit();
    }

    private static final class Results extends BaseAdapter {
        private final SettingsSearchIndex index;
        private final int pathColor;

        Results(SettingsSearchIndex index, int pathColor) {
            this.index = index;
            this.pathColor = pathColor;
        }

        @Override public int getCount() { return index.size(); }
        @Override public SettingsSearchIndex.Result getItem(int position) { return index.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            Row row = recycled == null ? new Row(parent.getContext(), pathColor) : (Row) recycled;
            SettingsSearchIndex.Result result = getItem(position);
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

package org.telegram.ui;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.MusicCatalog.Track;
import org.telegram.messenger.forkgram.MusicTrackSelection;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Local-only draft. The ordinary playlist flow still confirms the destination and owns the write. */
final class MusicTrackPicker extends Dialog {
    private final LumaScreenPalette.Bindings skin;
    private final MusicTrackSelection draft;
    private final BooleanSupplier owner;
    private final Consumer<List<Track>> submit;
    private final EditText search;
    private final ImageView back;
    private final TextView count, advance, empty;
    private final ListView list;
    private final Rows adapter = new Rows();
    private List<Track> rows;
    private boolean review, closed, restoreSearch;
    private int first, offset;

    MusicTrackPicker(Activity activity, LumaScreenPalette.Bindings skin, MusicTrackSelection selection,
                    BooleanSupplier valid, Consumer<List<Track>> done) {
        super(activity, androidx.core.graphics.ColorUtils.calculateLuminance(skin.colors().page()) > .5
                ? android.R.style.Theme_Material_Light_Dialog_NoActionBar : android.R.style.Theme_Material_Dialog_NoActionBar);
        this.skin = skin;
        owner = valid;
        submit = done;
        draft = selection;
        rows = draft.matches("");
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(skin.colors().page()));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setTitle(getString(R.string.ModMusicPickTracks));

        LinearLayout root = new LinearLayout(activity);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFocusableInTouchMode(true);
        skin.bind(root, (v, p) -> v.setBackgroundColor(p.page()));
        LinearLayout bar = new LinearLayout(activity);
        // Telegram also uses RTL languages with supportsRtl disabled. Place controls explicitly.
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBaselineAligned(false);
        back = MusicFolderActivity.icon(activity, R.drawable.ic_ab_back, R.string.Cancel, v -> goBack(), skin);
        back.setFocusable(true);
        back.setScaleX(LocaleController.isRTL ? -1 : 1);
        bar.addView(back, LayoutHelper.createLinear(48, 48));
        count = skin.bind(MusicFolderActivity.single(activity, 15, Color.TRANSPARENT), (v, p) -> v.setTextColor(p.text()));
        count.setGravity(Gravity.CENTER);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar.addView(count, LocaleController.isRTL ? 0 : -1, LayoutHelper.createLinear(0, 48, 1f));
        advance = skin.bind(MusicFolderActivity.single(activity, 14, Color.TRANSPARENT), MusicTrackPicker::styleAction);
        advance.setGravity(Gravity.CENTER);
        advance.setPadding(dp(8), 0, dp(8), 0);
        advance.setMinWidth(dp(48));
        advance.setFocusable(true);
        advance.setOnClickListener(v -> next());
        ModActionKeys.bind(advance);
        bar.addView(advance, LocaleController.isRTL ? 0 : -1, LayoutHelper.createLinear(WRAP_CONTENT, 48));
        root.addView(bar, LayoutHelper.createLinear(MATCH_PARENT, 48));

        search = MusicFolderActivity.searchField(activity);
        skin.bind(search, MusicFolderActivity::styleSearch);
        search.setGravity(Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        search.setImeOptions(search.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setOnEditorActionListener((v, action, key) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            AndroidUtilities.hideKeyboard(search);
            return true;
        });
        root.addView(search, LayoutHelper.createLinear(MATCH_PARENT, 48, 10, 0, 10, 4));
        empty = skin.bind(MusicFolderActivity.single(activity, 14, Color.TRANSPARENT), MusicTrackPicker::styleAction);
        empty.setText(getString(R.string.ModMusicQueueClear));
        empty.setGravity(Gravity.CENTER);
        empty.setFocusable(true);
        empty.setOnClickListener(v -> {
            if (ready() && !review && rows.isEmpty()) {
                search.setText("");
                search.requestFocus();
            }
        });
        ModActionKeys.bind(empty);
        root.addView(empty, LayoutHelper.createLinear(MATCH_PARENT, 48));
        list = new ListView(activity);
        list.setItemsCanFocus(true);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(adapter);
        root.addView(list, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void afterTextChanged(Editable s) {
                if (!review && ready()) display(draft.matches(s.toString()));
            }
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        });
        setContentView(root);
        // Set the size after installing the floating decor; short searches must not move the controls.
        window.setLayout(MATCH_PARENT, MATCH_PARENT);
        updateBar();
    }

    private static void styleAction(TextView v, LumaScreenPalette p) {
        v.setTextColor(p.accent());
        v.setBackground(Theme.createSelectorDrawable(p.selector(), Theme.RIPPLE_MASK_ALL));
    }

    private boolean ready() {
        if (closed || !isShowing()) return false;
        if (owner.getAsBoolean()) return true;
        dismiss();
        return false;
    }

    @Override public void dismiss() {
        closed = true;
        super.dismiss();
    }

    private void updateBar() {
        count.setText(draft.count() + "/" + draft.limit());
        count.setContentDescription(LocaleController.formatString(R.string.ModMusicPickCount, draft.count(), draft.limit()));
        back.setContentDescription(getString(review ? R.string.Edit : R.string.Cancel));
        advance.setText(getString(review ? R.string.Next : R.string.ModMusicPickReview));
        advance.setEnabled(draft.count() != 0);
        advance.setAlpha(draft.count() == 0 ? .45f : 1f);
        empty.setVisibility(rows.isEmpty() ? VISIBLE : GONE);
    }

    private void display(List<Track> shown) {
        rows = shown;
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        updateBar();
    }

    private void next() {
        if (!ready() || draft.count() == 0) return;
        if (review) {
            List<Track> selected = draft.snapshot();
            dismiss();
            submit.accept(selected);
            return;
        }
        first = list.getFirstVisiblePosition();
        offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
        restoreSearch = search.hasFocus();
        AndroidUtilities.hideKeyboard(search);
        search.setVisibility(GONE);
        review = true;
        display(draft.snapshot());
    }

    private void goBack() {
        if (!ready()) return;
        if (!review) {
            cancel();
            return;
        }
        review = false;
        search.setVisibility(VISIBLE);
        display(draft.matches(search.getText().toString()));
        list.setSelectionFromTop(first, offset);
        if (restoreSearch) search.requestFocus();
    }

    @Override public void onBackPressed() {
        goBack();
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Track getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Choice row = recycled instanceof Choice old ? old : new Choice();
            row.bind(getItem(position));
            return row;
        }
    }

    private final class Choice extends LinearLayout {
        final TextView number, title;
        Track item;
        List<Track> source;

        Choice() {
            super(MusicTrackPicker.this.getContext());
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(56));
            setFocusable(true);
            skin.bind(this, (v, p) -> v.setBackground(Theme.createSelectorDrawable(p.selector(), Theme.RIPPLE_MASK_ALL)));
            number = skin.bind(MusicFolderActivity.single(getContext(), 14, Color.TRANSPARENT), (v, p) -> {
                v.setTextColor(p.onAccent());
                v.setBackground(Theme.createRoundRectDrawable(dp(20), v.isActivated() ? p.accentFill() : p.surface()));
            });
            number.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14);
            number.setGravity(Gravity.CENTER);
            addView(number, LayoutHelper.createLinear(40, 40, 10, 0, 10, 0));
            title = new TextView(getContext());
            title.setTextSize(15);
            skin.bind(title, (v, p) -> v.setTextColor(p.text()));
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            addView(title, LocaleController.isRTL ? 0 : -1, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f,
                    LocaleController.isRTL ? 10 : 0, 4, LocaleController.isRTL ? 0 : 10, 4));
            setOnClickListener(v -> {
                if (review || source != rows || !ready()) return;
                MusicTrackSelection.Change change = draft.toggle(item);
                if (change == MusicTrackSelection.Change.LIMIT) {
                    Toast.makeText(getContext(), getString(R.string.ModMusicPlaylistTrackLimit), Toast.LENGTH_SHORT).show();
                    return;
                }
                updateBar();
                for (int i = 0; i < list.getChildCount(); i++) {
                    if (list.getChildAt(i) instanceof Choice row) row.updateNumber();
                }
            });
            ModActionKeys.bind(this);
        }

        void bind(Track track) {
            if (item != track || source != rows) {
                cancelPendingInputEvents();
                setPressed(false);
            }
            item = track;
            source = rows;
            setClickable(!review);
            title.setText(MusicFolderActivity.queueLabel(track));
            updateNumber();
        }

        void updateNumber() {
            int order = draft.number(item);
            number.setText(order == 0 ? "" : Integer.toString(order));
            number.setActivated(order != 0);
            skin.update(number);
            setContentDescription(order == 0 ? title.getText() : order + ". " + title.getText());
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (!review) {
                info.setClassName("android.widget.CheckBox");
                info.setSelected(false);
                info.setCheckable(true);
                info.setChecked(draft.number(item) != 0);
            }
        }
    }
}

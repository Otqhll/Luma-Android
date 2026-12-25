package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.PressMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

/** Search a single existing bot chat. No bot API, account-wide search or outgoing message. */
final class MusicBotImport implements NotificationCenter.NotificationCenterDelegate {
    private static final int MATCH = LayoutHelper.MATCH_PARENT, WRAP = LayoutHelper.WRAP_CONTENT;
    private static final int SEARCH_PAGE = 50;
    private static final int SEARCH_MAX_PAGES = 3;
    private static final int BOT_ROW_DP = 76;
    private static final int TRACK_ROW_DP = 92;

    private final MusicFolderActivity host;
    private final int account;
    private final Runnable timeout = () -> finish(null);
    private AlertDialog activeDialog;
    private MessageObject pending;
    private String fileName;
    private int requestId;

    MusicBotImport(MusicFolderActivity host) {
        this.host = host;
        account = host.getCurrentAccount();
    }

    private LumaScreenPalette dialogPalette() {
        LumaScreenPalette base = host.palette();
        int dialogBg = Theme.getColor(Theme.key_dialogBackground, host.getResourceProvider());
        if (Color.alpha(dialogBg) == 0) return base;
        int fallback = Theme.getColor(Theme.key_windowBackgroundWhite, host.getResourceProvider());
        int opaqueFallback = Color.alpha(fallback) == 255 ? fallback
                : Color.alpha(fallback) == 0 ? base.surface()
                : ColorUtils.compositeColors(fallback, base.surface());
        int opaqueBg = Color.alpha(dialogBg) == 255 ? dialogBg
                : ColorUtils.compositeColors(dialogBg, opaqueFallback);
        boolean dark = MusicFolderActivity.isDarkColor(opaqueBg);
        int cardSurface = dark
                ? ColorUtils.blendARGB(opaqueBg, Color.WHITE, 0.06f)
                : ColorUtils.blendARGB(opaqueBg, Color.BLACK, 0.025f);
        int text = Theme.getColor(Theme.key_dialogTextBlack, host.getResourceProvider());
        int secondary = Theme.getColor(Theme.key_dialogTextGray, host.getResourceProvider());
        int selector = Theme.getColor(Theme.key_dialogButtonSelector, host.getResourceProvider());
        return LumaScreenPalette.resolve(opaqueBg, cardSurface, text, secondary, base.rawAccent(), selector);
    }

    private AlertDialog showCardDialog(Activity owner, View content, int accessibleTitle, int negativeLabel) {
        if (owner == null || !host.available() || host.isPaused()) return null;
        dismissActiveDialog();
        AlertDialog dialog = new AlertDialog.Builder(owner, host.getResourceProvider()) {
            @Override
            protected AlertDialog createAlertDialog(Context context, int style, Theme.ResourcesProvider provider) {
                return new AlertDialog(context, style, provider) {
                    @Override public void dismiss() {
                        if (activeDialog == this) activeDialog = null;
                        super.dismiss();
                    }
                };
            }
        }.setCustomViewOffset(0)
                .setView(content)
                .setNegativeButton(getString(negativeLabel), null)
                .create();
        if (Build.VERSION.SDK_INT >= 28) {
            content.setAccessibilityPaneTitle(getString(accessibleTitle));
        } else {
            content.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        }
        DialogCapturePolicy.inherit(dialog, owner);
        if (host.showDialog(dialog) == null) return null;
        activeDialog = dialog;
        ModActionKeys.enableButtons(dialog);
        return dialog;
    }

    private void dismissActiveDialog() {
        AlertDialog current = activeDialog;
        activeDialog = null;
        if (current != null && current.isShowing() && !current.isDismissed()) {
            current.dismiss();
        }
    }

    private TextView buildHeader(LinearLayout root, Context context, LumaScreenPalette p,
                                 int iconRes, String titleText, String subtitleText, String chipText) {
        boolean rtl = LocaleController.isRTL;
        MusicMetaRow header = new MusicMetaRow(context, rtl);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLogicalPadding(dp(20), dp(14), dp(20), dp(12));

        ImageView badge = new ImageView(context);
        badge.setImageResource(iconRes);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int badgeFill = MusicFolderActivity.softAccent(p.surface(), p.rawAccent());
        badge.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), badgeFill, 3.0));
        badge.setBackground(MusicFolderActivity.controlShapePx(14, badgeFill,
                ColorUtils.setAlphaComponent(p.surfaceAccent(), 64), Math.max(1, dp(0.75f))));
        header.addPart(badge, LayoutHelper.createLinear(40, 40, 0, 0, 12, 0));

        LinearLayout copy = MusicFolderActivity.column(context);
        TextView title = MusicFolderActivity.single(context, 17, p.text());
        title.setText(titleText);
        title.setGravity(LayoutHelper.getAbsoluteGravityStart());
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        copy.addView(title, LayoutHelper.createLinear(MATCH, WRAP));

        if (!TextUtils.isEmpty(subtitleText)) {
            TextView sub = MusicFolderActivity.single(context, 13, p.secondary());
            sub.setText(subtitleText);
            sub.setGravity(LayoutHelper.getAbsoluteGravityStart());
            copy.addView(sub, LayoutHelper.createLinear(MATCH, WRAP, 0, 1, 0, 0));
        }
        header.addPart(copy, LayoutHelper.createLinear(0, WRAP, 1f, 0, 0, 8, 0));

        TextView chip = null;
        if (chipText != null) {
            chip = statusChip(context, chipText, p, true);
            header.addPart(chip, LayoutHelper.createLinear(WRAP, WRAP));
        }
        root.addView(header, LayoutHelper.createLinear(MATCH, WRAP));

        View rule = new View(context);
        rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        rule.setBackgroundColor(MusicFolderActivity.hairlineColor(p.page(), false));
        LinearLayout.LayoutParams ruleLp = LayoutHelper.createLinear(MATCH, 1, 20, 0, 20, 8);
        ruleLp.height = Math.max(1, dp(0.75f));
        root.addView(rule, ruleLp);
        return chip;
    }

    private static TextView statusChip(Context context, String text, LumaScreenPalette p, boolean accented) {
        TextView chip = new TextView(context);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setTextSize(11.5f);
        chip.setTypeface(AndroidUtilities.bold());
        chip.setFontFeatureSettings("tnum");
        chip.setIncludeFontPadding(false);
        chip.setPadding(dp(8), dp(3.5f), dp(8), dp(3.5f));
        chip.setText(text);
        boolean dark = MusicFolderActivity.isDarkColor(p.surface());
        int fill = accented
                ? MusicFolderActivity.softAccent(p.surface(), p.rawAccent())
                : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 16 : 12);
        int edge = accented
                ? ColorUtils.setAlphaComponent(p.surfaceAccent(), 60)
                : MusicFolderActivity.hairlineColor(p.surface(), false);
        int backing = ColorUtils.compositeColors(fill, p.surface());
        int fg = accented
                ? CustomUiDrawHelper.readableText(p.surfaceAccent(), backing)
                : CustomUiDrawHelper.readableText(p.surfaceSecondary(), backing);
        chip.setTextColor(fg);
        chip.setBackground(MusicFolderActivity.controlShapePx(10, fill, edge, Math.max(1, dp(0.65f))));
        return chip;
    }

    private static Drawable cardBackground(LumaScreenPalette p, int radiusDp) {
        boolean dark = MusicFolderActivity.isDarkColor(p.page());
        int fill = p.surface();
        int edge = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0);
        int idleRim = ColorUtils.blendARGB(
                MusicFolderActivity.hairlineColor(fill, dark),
                p.surfaceAccent(), dark ? 0.14f : 0.08f);
        GradientDrawable shadow = MusicFolderActivity.controlShape(radiusDp + 1,
                dark ? 0x48000000 : 0x1A000000, 0, 0);
        GradientDrawable idleFace = MusicFolderActivity.gradientShape(
                GradientDrawable.Orientation.TOP_BOTTOM,
                dark ? ColorUtils.blendARGB(fill, Color.WHITE, 0.035f) : fill,
                fill, radiusDp, Math.max(1, dp(0.75f)), idleRim);
        LayerDrawable idle = new LayerDrawable(new Drawable[]{shadow, idleFace});
        int lift = Math.max(1, dp(1.25f));
        idle.setLayerInset(0, 0, lift, 0, 0);
        idle.setLayerInset(1, 0, 0, 0, lift);
        GradientDrawable focused = MusicFolderActivity.gradientShape(
                GradientDrawable.Orientation.TOP_BOTTOM,
                dark ? ColorUtils.blendARGB(fill, Color.WHITE, 0.045f) : fill,
                fill, radiusDp, dp(2), edge);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], idle);
        Drawable ripple = new RippleDrawable(ColorStateList.valueOf(p.selector()),
                states, MusicFolderActivity.controlShape(radiusDp, Color.WHITE, 0, 0));
        return new InsetDrawable(ripple, dp(12), dp(3.5f), dp(12), dp(3.5f));
    }

    private void showEmptyDialog(Activity owner, int titleRes, String subtitle, int messageRes, int iconRes) {
        if (owner == null || !host.available() || host.isPaused()) return;
        LumaScreenPalette p = dialogPalette();
        LinearLayout root = MusicFolderActivity.column(owner);
        root.setPadding(dp(20), dp(18), dp(20), dp(10));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout card = MusicFolderActivity.column(owner);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(24), dp(20), dp(22));
        boolean dark = MusicFolderActivity.isDarkColor(p.page());
        card.setBackground(MusicFolderActivity.gradientShape(
                GradientDrawable.Orientation.TOP_BOTTOM,
                dark ? ColorUtils.blendARGB(p.surface(), Color.WHITE, 0.03f) : p.surface(),
                p.surface(), 18, Math.max(1, dp(0.75f)),
                MusicFolderActivity.hairlineColor(p.surface(), dark)));

        int fill = MusicFolderActivity.softAccent(p.surface(), p.rawAccent());
        ImageView badge = new ImageView(owner);
        badge.setImageResource(iconRes);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0));
        badge.setBackground(MusicFolderActivity.controlShapePx(28, fill,
                ColorUtils.setAlphaComponent(p.surfaceAccent(), 68), Math.max(1, dp(0.8f))));
        card.addView(badge, LayoutHelper.createLinear(56, 56, 0, 0, 0, 14));

        TextView title = new TextView(owner);
        title.setTextSize(17);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(p.surfaceText());
        title.setGravity(Gravity.CENTER);
        title.setText(getString(titleRes));
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        card.addView(title, LayoutHelper.createLinear(MATCH, WRAP));

        if (!TextUtils.isEmpty(subtitle)) {
            TextView chip = statusChip(owner, subtitle, p, true);
            card.addView(chip, LayoutHelper.createLinear(WRAP, WRAP, 0, 8, 0, 0));
        }

        TextView body = new TextView(owner);
        body.setTextSize(14);
        body.setTextColor(p.surfaceSecondary());
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(dp(2), 1f);
        body.setText(getString(messageRes));
        card.addView(body, LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 0));

        root.addView(card, LayoutHelper.createLinear(MATCH, WRAP));
        showCardDialog(owner, root, titleRes, R.string.Close);
    }

    private static int listViewportHeightDp(Activity owner, int rowDp, int count, int extraReservedDp) {
        float density = owner.getResources().getDisplayMetrics().density;
        int screenDp = !Float.isNaN(density) && !Float.isInfinite(density) && density > 0f
                ? Math.round(owner.getResources().getDisplayMetrics().heightPixels / density) : 640;
        int maxAllowedDp = Math.max(rowDp, Math.round(screenDp * 0.50f) - extraReservedDp);
        return Math.min(maxAllowedDp, rowDp * Math.min(5, Math.max(1, count)) + 8);
    }

    void open() {
        Activity owner = host.getParentActivity();
        if (owner == null || !host.available() || host.isPaused()) return;
        ArrayList<TLRPC.User> bots = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (TLRPC.Dialog dialog : host.getMessagesController().getAllDialogs()) {
            if (!DialogObject.isUserDialog(dialog.id) || !seen.add(dialog.id)) continue;
            TLRPC.User user = host.getMessagesController().getUser(dialog.id);
            if (user == null || user.deleted || !user.bot || host.getMessagesController().isPeerNoForwards(user.id)) continue;
            bots.add(user);
        }
        if (bots.isEmpty()) {
            showEmptyDialog(owner, R.string.ModMusicFromBot, null, R.string.ModMusicNoBots, R.drawable.msg_bot);
            return;
        }
        showBotPicker(owner, bots);
    }

    private void showBotPicker(Activity owner, ArrayList<TLRPC.User> bots) {
        LumaScreenPalette p = dialogPalette();
        LinearLayout root = MusicFolderActivity.column(owner);
        buildHeader(root, owner, p, R.drawable.msg_bot,
                getString(R.string.ModMusicFromBot), getString(R.string.ModMusicBots), String.valueOf(bots.size()));

        ListView list = new ListView(owner);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        list.setItemsCanFocus(true);
        list.setClipToPadding(false);
        list.setPadding(0, dp(2), 0, dp(6));

        AlertDialog[] holder = new AlertDialog[1];
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return bots.size(); }
            @Override public TLRPC.User getItem(int position) { return bots.get(position); }
            @Override public long getItemId(int position) { return bots.get(position).id; }

            @Override public View getView(int position, View convert, ViewGroup parent) {
                BotCardRow row = convert instanceof BotCardRow existing ? existing : new BotCardRow(parent.getContext(), p);
                TLRPC.User user = getItem(position);
                row.bind(user, () -> {
                    AlertDialog current = holder[0];
                    if (current != null && ModDialogChoices.acceptsClick(host, owner, account, current) && host.available()) {
                        current.dismiss();
                        search(user);
                    }
                });
                return row;
            }
        });
        root.addView(list, LayoutHelper.createLinear(MATCH, listViewportHeightDp(owner, BOT_ROW_DP, bots.size(), 0)));
        holder[0] = showCardDialog(owner, root, R.string.ModMusicFromBot, R.string.Cancel);
    }

    private void search(TLRPC.User botUser) {
        close();
        host.busy(true);
        String botName = cleanBotName(botUser);
        searchPage(botUser.id, botName, 0, SEARCH_MAX_PAGES, new ArrayList<>(), new HashSet<>());
    }

    private static String cleanBotName(TLRPC.User user) {
        String name = MusicCatalog.clean(user.first_name);
        if (!name.isEmpty()) return name;
        return user.username == null ? getString(R.string.ModMusicBots) : "@" + user.username;
    }

    private void searchPage(long dialog, String botName, int offset, int pagesLeft,
                            ArrayList<MessageObject> tracks, HashSet<Integer> seen) {
        TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
        req.peer = host.getMessagesController().getInputPeer(dialog);
        req.q = "";
        req.filter = new TLRPC.TL_inputMessagesFilterMusic();
        req.offset_id = offset;
        req.limit = SEARCH_PAGE;
        requestId = host.getConnectionsManager().sendRequestTyped(req, AndroidUtilities::runOnUIThread, (res, error) -> {
            if (requestId == 0 || !host.available()) return;
            requestId = 0;
            if (res == null) {
                finishSearch(botName, tracks, R.string.ModMusicNetworkError);
                return;
            }
            int next = 0;
            if (res.messages != null) {
                for (TLRPC.Message m : res.messages) {
                    if (m.id <= 0 || (offset > 0 && m.id >= offset)) continue;
                    // Advance using the full page, including entries intentionally excluded below.
                    if (next == 0 || m.id < next) next = m.id;
                    if (tracks.size() >= SEARCH_PAGE || !seen.add(m.id) || m.out || m.ttl != 0
                            || m.ttl_period != 0 || m.media == null || m.media.ttl_seconds != 0) continue;
                    MessageObject obj = new MessageObject(account, m, false, false);
                    if (obj.getDialogId() == dialog && eligible(obj)) tracks.add(obj);
                }
            }
            if (pagesLeft > 1 && tracks.size() < SEARCH_PAGE && next > 0 && !host.isPaused()
                    && ((res.messages != null && res.messages.size() >= SEARCH_PAGE) || res.count > seen.size())) {
                searchPage(dialog, botName, next, pagesLeft - 1, tracks, seen);
                return;
            }
            finishSearch(botName, tracks, R.string.ModMusicNoTracks);
        });
        host.getConnectionsManager().bindRequestToGuid(requestId, host.getClassGuid());
    }

    private void finishSearch(String botName, ArrayList<MessageObject> tracks, int emptyMessage) {
        host.busy(false);
        Activity owner = host.getParentActivity();
        if (owner == null || !host.available() || host.isPaused()) return;
        if (tracks.isEmpty()) {
            int icon = emptyMessage == R.string.ModMusicNetworkError ? R.drawable.msg_bot : R.drawable.msg_filled_data_music;
            showEmptyDialog(owner, R.string.ModMusicFromBot, botName, emptyMessage, icon);
            return;
        }
        showTrackPicker(owner, botName, tracks);
    }

    private void showTrackPicker(Activity owner, String botName, ArrayList<MessageObject> allTracks) {
        LumaScreenPalette p = dialogPalette();
        LinearLayout root = MusicFolderActivity.column(owner);
        TextView countChip = buildHeader(root, owner, p, R.drawable.msg_filled_data_music,
                getString(R.string.ModMusicChoose), botName, String.valueOf(allTracks.size()));

        ArrayList<MessageObject> visibleTracks = new ArrayList<>(allTracks);
        boolean showSearch = allTracks.size() > 6;
        EditText filterField = showSearch ? MusicFolderActivity.searchField(owner) : null;

        ListView list = new ListView(owner);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        list.setItemsCanFocus(true);
        list.setClipToPadding(false);
        list.setPadding(0, dp(2), 0, dp(6));

        AlertDialog[] holder = new AlertDialog[1];
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visibleTracks.size(); }
            @Override public MessageObject getItem(int position) { return visibleTracks.get(position); }
            @Override public long getItemId(int position) { return visibleTracks.get(position).getId(); }

            @Override public View getView(int position, View convert, ViewGroup parent) {
                BotTrackRow row = convert instanceof BotTrackRow existing ? existing : new BotTrackRow(parent.getContext(), p);
                MessageObject track = getItem(position);
                row.bind(track, () -> {
                    AlertDialog current = holder[0];
                    if (current != null && ModDialogChoices.acceptsClick(host, owner, account, current) && host.available()) {
                        if (filterField != null) AndroidUtilities.hideKeyboard(filterField);
                        current.dismiss();
                        download(track);
                    }
                });
                return row;
            }
        };
        list.setAdapter(adapter);

        int viewportHeightDp = listViewportHeightDp(owner, TRACK_ROW_DP, allTracks.size(), showSearch ? 60 : 0);
        if (showSearch) {
            boolean rtl = LocaleController.isRTL;
            FrameLayout searchWrap = new FrameLayout(owner);
            filterField.setCompoundDrawablesWithIntrinsicBounds(rtl ? 0 : R.drawable.msg_search, 0, rtl ? R.drawable.msg_search : 0, 0);
            filterField.setCompoundDrawablePadding(dp(8));
            filterField.setGravity(Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
            filterField.setImeOptions(filterField.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            MusicFolderActivity.styleSearch(filterField, p);
            filterField.setPadding(dp(rtl ? 48 : 14), 0, dp(rtl ? 14 : 48), 0);
            filterField.setOnEditorActionListener((v, action, event) -> {
                if (action != EditorInfo.IME_ACTION_DONE && action != EditorInfo.IME_ACTION_SEARCH) return false;
                AndroidUtilities.hideKeyboard(filterField);
                return true;
            });
            searchWrap.addView(filterField, LayoutHelper.createFrame(MATCH, 48));

            ImageView clear = new ImageView(owner);
            clear.setImageResource(R.drawable.msg_clear_input);
            clear.setScaleType(ImageView.ScaleType.CENTER);
            int searchFill = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(p.surface(), MusicFolderActivity.isDarkColor(p.surface()) ? 0xEB : 0xF5),
                    p.page());
            clear.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceSecondary(), searchFill, 3.0));
            clear.setContentDescription(getString(R.string.ClearButton));
            clear.setBackground(MusicFolderActivity.roundedAction(12, Color.TRANSPARENT, p));
            clear.setFocusable(true);
            clear.setVisibility(View.GONE);
            clear.setOnClickListener(v -> filterField.setText(""));
            ModActionKeys.bind(clear);
            searchWrap.addView(clear, LayoutHelper.createFrame(48, 48, (rtl ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL));
            root.addView(searchWrap, LayoutHelper.createLinear(MATCH, 48, 14, 0, 14, 6));

            LinearLayout noMatches = buildEmptyFilterCard(owner, p, () -> filterField.setText(""));
            noMatches.setMinimumHeight(dp(Math.min(viewportHeightDp, 164)));
            noMatches.setVisibility(View.GONE);
            root.addView(noMatches, LayoutHelper.createLinear(MATCH, WRAP, 14, 4, 14, 8));

            filterField.addTextChangedListener(new TextWatcher() {
                @Override public void afterTextChanged(Editable s) {
                    String needle = s.toString().trim().toLowerCase(Locale.ROOT);
                    clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                    visibleTracks.clear();
                    if (needle.isEmpty()) {
                        visibleTracks.addAll(allTracks);
                    } else {
                        for (MessageObject track : allTracks) {
                            String title = MusicCatalog.clean(track.getMusicTitle()).toLowerCase(Locale.ROOT);
                            String artist = MusicCatalog.clean(track.getMusicAuthor()).toLowerCase(Locale.ROOT);
                            if (title.contains(needle) || artist.contains(needle)) visibleTracks.add(track);
                        }
                    }
                    boolean empty = visibleTracks.isEmpty();
                    list.setVisibility(empty ? View.GONE : View.VISIBLE);
                    noMatches.setVisibility(empty ? View.VISIBLE : View.GONE);
                    if (countChip != null) {
                        countChip.setText(needle.isEmpty()
                                ? String.valueOf(allTracks.size())
                                : visibleTracks.size() + " / " + allTracks.size());
                    }
                    adapter.notifyDataSetChanged();
                    if (!empty) list.setSelection(0);
                }

                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            });
        }

        root.addView(list, LayoutHelper.createLinear(MATCH, viewportHeightDp));
        holder[0] = showCardDialog(owner, root, R.string.ModMusicChoose, R.string.Cancel);
    }

    private static LinearLayout buildEmptyFilterCard(Context context, LumaScreenPalette p, Runnable clearAction) {
        LinearLayout card = MusicFolderActivity.column(context);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(16), dp(18), dp(16), dp(18));
        int fill = MusicFolderActivity.softAccent(p.surface(), p.rawAccent());
        card.setBackground(MusicFolderActivity.controlShapePx(16, fill,
                ColorUtils.setAlphaComponent(p.surfaceAccent(), 52), Math.max(1, dp(0.75f))));

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.msg_search);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(icon, LayoutHelper.createLinear(28, 28, 0, 0, 0, 8));

        TextView message = new TextView(context);
        message.setTextSize(14.5f);
        message.setTextColor(CustomUiDrawHelper.readableText(p.surfaceText(), fill));
        message.setGravity(Gravity.CENTER);
        message.setText(getString(R.string.ModMusicNone));
        card.addView(message, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 10));

        TextView clearButton = new TextView(context) {
            @Override public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                if (isEnabled()) PressMotion.update(this, pressed);
            }
        };
        clearButton.setTextSize(13.5f);
        clearButton.setTypeface(AndroidUtilities.bold());
        clearButton.setText(getString(R.string.ModMusicQueueClear));
        clearButton.setTextColor(CustomUiDrawHelper.readableText(p.surfaceAccent(), p.surface()));
        clearButton.setGravity(Gravity.CENTER);
        clearButton.setMinHeight(dp(48));
        clearButton.setPadding(dp(18), dp(6), dp(18), dp(6));
        clearButton.setBackground(MusicFolderActivity.roundedAction(12, p.surface(), p));
        clearButton.setFocusable(true);
        clearButton.setOnClickListener(v -> clearAction.run());
        ModActionKeys.bind(clearButton);
        card.addView(clearButton, LayoutHelper.createLinear(WRAP, WRAP));
        return card;
    }

    private boolean eligible(MessageObject obj) {
        TLRPC.Document doc = obj.getDocument();
        return doc != null && doc.size > 0 && doc.size <= MusicCatalog.MAX_TRACK && obj.isMusic()
                && obj.canForwardMessage() && !obj.isSecretMedia()
                && !host.getMessagesController().isPeerNoForwards(obj.getDialogId());
    }

    private void download(MessageObject track) {
        if (!eligible(track)) {
            host.toast(R.string.ModMusicError);
            return;
        }
        host.busy(true);
        pending = track;
        TLRPC.Document doc = track.getDocument();
        File file = host.getFileLoader().getPathToAttach(doc, true);
        if (file == null || !file.isFile()) file = host.getFileLoader().getPathToAttach(doc);
        if (file != null && file.isFile()) {
            finish(file);
            return;
        }
        fileName = FileLoader.getAttachFileName(doc);
        NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoadFailed);
        AndroidUtilities.runOnUIThread(timeout, 120000);
        host.getFileLoader().loadFile(doc, track, FileLoader.PRIORITY_NORMAL, 1);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (fileName == null || args == null || args.length == 0 || !fileName.equals(args[0])) return;
        finish(id == NotificationCenter.fileLoaded && args.length > 1 && args[1] instanceof File f ? f : null);
    }

    private void finish(File file) {
        MessageObject track = pending;
        close();
        if (!host.available()) return;
        if (track == null || file == null || !file.isFile() || !eligible(track) || file.length() != track.getDocument().size) {
            host.busy(false);
            host.toast(R.string.ModMusicError);
            return;
        }
        host.importBotAudio(file, track.getMusicTitle());
    }

    void close() {
        dismissActiveDialog();
        if (requestId != 0) host.getConnectionsManager().cancelRequest(requestId, true);
        requestId = 0;
        pending = null;
        fileName = null;
        AndroidUtilities.cancelRunOnUIThread(timeout);
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoadFailed);
    }

    /** Elevated bot selection card with local avatar, handle chip, chevron, and press bounce. */
    private static final class BotCardRow extends MusicMetaRow {
        private final AvatarDrawable avatar = new AvatarDrawable();
        private final ImageView avatarView;
        private final TextView name;
        private final TextView handleChip;
        private Runnable onPick;

        BotCardRow(Context context, LumaScreenPalette p) {
            super(context, LocaleController.isRTL);
            boolean rtl = LocaleController.isRTL;
            setGravity(Gravity.CENTER_VERTICAL);
            setFocusable(true);
            setMinimumHeight(dp(BOT_ROW_DP));
            setBackground(cardBackground(p, 14));
            setLogicalPadding(dp(24), dp(12), dp(22), dp(12));

            avatarView = new ImageView(context);
            avatarView.setImageDrawable(avatar);
            avatarView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addPart(avatarView, LayoutHelper.createLinear(42, 42, 0, 0, 12, 0));

            LinearLayout labels = MusicFolderActivity.column(context);
            name = MusicFolderActivity.single(context, 15, p.surfaceText());
            name.setGravity(LayoutHelper.getAbsoluteGravityStart());
            labels.addView(name, LayoutHelper.createLinear(MATCH, WRAP));

            LinearLayout chipWrap = new LinearLayout(context);
            chipWrap.setGravity(LayoutHelper.getAbsoluteGravityStart());
            handleChip = statusChip(context, "", p, true);
            handleChip.setMaxLines(1);
            chipWrap.addView(handleChip, LayoutHelper.createLinear(WRAP, WRAP));
            labels.addView(chipWrap, LayoutHelper.createLinear(MATCH, WRAP, 0, 4, 0, 0));
            addPart(labels, LayoutHelper.createLinear(0, WRAP, 1f, 0, 0, 8, 0));

            ImageView chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_ab_back);
            chevron.setScaleType(ImageView.ScaleType.CENTER);
            chevron.setScaleX(rtl ? 1f : -1f);
            boolean dark = MusicFolderActivity.isDarkColor(p.surface());
            int chevronFill = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 16 : 11);
            int chevronBacking = ColorUtils.compositeColors(chevronFill, p.surface());
            chevron.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceSecondary(), chevronBacking, 3.0));
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            chevron.setBackground(MusicFolderActivity.controlShape(14, chevronFill, 0, 0));
            addPart(chevron, LayoutHelper.createLinear(28, 28));

            setOnClickListener(v -> {
                if (onPick != null) onPick.run();
            });
            ModActionKeys.bind(this);
        }

        void bind(TLRPC.User user, Runnable action) {
            onPick = action;
            avatar.setInfo(user);
            avatarView.invalidate();
            String displayName = cleanBotName(user);
            String chipText = user.username != null && !user.username.isEmpty()
                    ? "@" + user.username : getString(R.string.ModMusicBots);
            name.setText(displayName);
            handleChip.setText(chipText);
            setContentDescription(displayName + ", " + chipText);
        }
    }

    /** Elevated track import card with bot artwork tile, duration/size chips, download badge, and press bounce. */
    private static final class BotTrackRow extends MusicMetaRow {
        private final TextView title;
        private final TextView artist;
        private final LinearLayout chipsRow;
        private final TextView durationChip;
        private final TextView sizeChip;
        private Runnable onPick;

        BotTrackRow(Context context, LumaScreenPalette p) {
            super(context, LocaleController.isRTL);
            boolean rtl = LocaleController.isRTL;
            setGravity(Gravity.CENTER_VERTICAL);
            setFocusable(true);
            setMinimumHeight(dp(TRACK_ROW_DP));
            setBackground(cardBackground(p, 14));
            setLogicalPadding(dp(24), dp(12), dp(22), dp(12));

            ImageView tile = new ImageView(context);
            tile.setImageResource(R.drawable.msg_filled_data_music);
            tile.setScaleType(ImageView.ScaleType.CENTER);
            tile.setColorFilter(Color.WHITE);
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable shadow = MusicFolderActivity.controlShape(12,
                    MusicFolderActivity.isDarkColor(p.surface()) ? 0x66193A5C : 0x36214975, 0, 0);
            GradientDrawable face = MusicFolderActivity.gradientShape(
                    GradientDrawable.Orientation.TL_BR, 0xff3b78b5, 0xff214975,
                    11, Math.max(1, dp(0.75f)), 0x48FFFFFF);
            LayerDrawable art = new LayerDrawable(new Drawable[]{shadow, face});
            int lift = Math.max(1, dp(1.5f));
            art.setLayerInset(0, 0, lift, 0, 0);
            art.setLayerInset(1, 0, 0, 0, lift);
            tile.setBackground(art);
            addPart(tile, LayoutHelper.createLinear(44, 44, 0, 0, 12, 0));

            LinearLayout labels = MusicFolderActivity.column(context);
            title = MusicFolderActivity.single(context, 15, p.surfaceText());
            title.setGravity(LayoutHelper.getAbsoluteGravityStart());
            labels.addView(title, LayoutHelper.createLinear(MATCH, WRAP));

            artist = MusicFolderActivity.single(context, 13, p.surfaceSecondary());
            artist.setGravity(LayoutHelper.getAbsoluteGravityStart());
            labels.addView(artist, LayoutHelper.createLinear(MATCH, WRAP, 0, 1, 0, 0));

            chipsRow = new LinearLayout(context);
            chipsRow.setOrientation(LinearLayout.HORIZONTAL);
            chipsRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            chipsRow.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
            durationChip = statusChip(context, "", p, false);
            sizeChip = statusChip(context, "", p, true);
            if (rtl) {
                chipsRow.addView(sizeChip, LayoutHelper.createLinear(WRAP, WRAP));
                chipsRow.addView(durationChip, LayoutHelper.createLinear(WRAP, WRAP, 6, 0, 0, 0));
            } else {
                chipsRow.addView(durationChip, LayoutHelper.createLinear(WRAP, WRAP, 0, 0, 6, 0));
                chipsRow.addView(sizeChip, LayoutHelper.createLinear(WRAP, WRAP));
            }
            labels.addView(chipsRow, LayoutHelper.createLinear(MATCH, WRAP, 0, 5, 0, 0));
            addPart(labels, LayoutHelper.createLinear(0, WRAP, 1f, 0, 0, 10, 0));

            ImageView downloadBadge = new ImageView(context);
            downloadBadge.setImageResource(R.drawable.msg_download);
            downloadBadge.setScaleType(ImageView.ScaleType.CENTER);
            downloadBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int badgeFill = MusicFolderActivity.softAccent(p.surface(), p.rawAccent());
            downloadBadge.setColorFilter(CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), badgeFill, 3.0));
            downloadBadge.setBackground(MusicFolderActivity.controlShapePx(18, badgeFill,
                    ColorUtils.setAlphaComponent(p.surfaceAccent(), 64), Math.max(1, dp(0.65f))));
            addPart(downloadBadge, LayoutHelper.createLinear(36, 36));

            setOnClickListener(v -> {
                if (onPick != null) onPick.run();
            });
            ModActionKeys.bind(this);
        }

        void bind(MessageObject track, Runnable action) {
            onPick = action;
            String rawTitle = MusicCatalog.clean(track.getMusicTitle());
            String trackTitle = rawTitle.isEmpty() ? getString(R.string.ModMusicTitle) : rawTitle;
            String rawArtist = MusicCatalog.clean(track.getMusicAuthor());
            String trackArtist = rawArtist.isEmpty() ? getString(R.string.ModMusicBots) : rawArtist;
            title.setText(trackTitle);
            artist.setText(trackArtist);

            double durationSec = track.getDuration();
            boolean hasDuration = !Double.isNaN(durationSec) && !Double.isInfinite(durationSec) && durationSec > 0;
            String durationText = "";
            if (hasDuration) {
                int durationMs = (int) Math.min(Integer.MAX_VALUE, Math.round(durationSec * 1000.0));
                durationText = MusicFolderActivity.clock(durationMs);
                durationChip.setText(durationText);
                durationChip.setVisibility(View.VISIBLE);
            } else {
                durationChip.setVisibility(View.GONE);
            }

            TLRPC.Document doc = track.getDocument();
            boolean hasSize = doc != null && doc.size > 0;
            String sizeText = "";
            if (hasSize) {
                sizeText = AndroidUtilities.formatFileSize(doc.size, true, true);
                sizeChip.setText(sizeText);
                sizeChip.setVisibility(View.VISIBLE);
            } else {
                sizeChip.setVisibility(View.GONE);
            }
            chipsRow.setVisibility(hasDuration || hasSize ? View.VISIBLE : View.GONE);

            StringBuilder description = new StringBuilder(trackTitle).append(", ").append(trackArtist);
            if (hasDuration) description.append(", ").append(durationText);
            if (hasSize) description.append(", ").append(sizeText);
            setContentDescription(description);
        }
    }
}

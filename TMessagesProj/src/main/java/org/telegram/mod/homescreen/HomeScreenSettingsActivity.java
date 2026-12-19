package org.telegram.mod.homescreen;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.mod.homescreen.HomeScreenSettings.Option;
import org.telegram.mod.homescreen.HomeScreenSettings.Wallpaper;
import org.telegram.ui.Cells.DialogCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;

public class HomeScreenSettingsActivity extends UniversalFragment {
    public static final int MENU_ID = 10002;
    private static final int PICK_PHOTO = 815;
    private static final int NONE = 1, AURORA = 2, SUNSET = 3, PHOTO = 4;
    private static final int DIVIDERS = 5, HIGHLIGHT = 6, THUMBNAILS = 7;

    private FrameLayout preview;
    private HomeScreenWallpaper wallpaper;
    private final DialogCell[] rows = new DialogCell[2];
    private boolean importing;

    public static UItem menuItem() {
        return SettingsActivity.SettingCell.Factory.of(MENU_ID, IconBackgroundColors.PURPLE.top,
                IconBackgroundColors.PURPLE.bottom, R.drawable.mod_settings_home,
                getString(R.string.SettingsHomeScreen), getString(R.string.SettingsHomeScreenInfo));
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.SettingsHomeScreen);
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        preview = new FrameLayout(context);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        wallpaper = new HomeScreenWallpaper(context);
        preview.addView(wallpaper, LayoutHelper.createFrameMatchParent());
        LinearLayout chats = new LinearLayout(context);
        chats.setOrientation(LinearLayout.VERTICAL);
        preview.addView(chats, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));
        for (int i = 0; i < rows.length; i++) {
            DialogCell.CustomDialog example = new DialogCell.CustomDialog();
            example.name = getString(i == 0 ? R.string.ThemePreviewDialog4 : R.string.ThemePreviewDialog6);
            example.message = getString(i == 0 ? R.string.ThemePreviewDialogMessage4 : R.string.ThemePreviewDialogMessage6);
            example.id = i + 1;
            example.unread_count = i == 0 ? 2 : 0;
            example.date = getConnectionsManager().getCurrentTime() - (i + 1) * 300;
            rows[i] = new DialogCell(null, context, false, false, currentAccount, getResourceProvider());
            HomeScreenSettings.bindRow(rows[i], true, i + 1 < rows.length);
            rows[i].setDialog(example);
            chats.addView(rows[i], LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }
        super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        NotificationCenter.getGlobalInstance().listen(listView, NotificationCenter.homeScreenSettingsChanged, args -> {
            if (wallpaper.refresh()) {
                listView.adapter.update(true);
            }
        });
        return fragmentView;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        Wallpaper selected = HomeScreenSettings.wallpaper();
        items.add(UItem.asHeader(10, getString(R.string.HomeScreenWallpaper)));
        // Keep the preview at two rows even when the photo has a large intrinsic height.
        int rowHeight = SharedConfig.useThreeLinesLayout ? rows[0].heightThreeLines : rows[0].heightDefault;
        items.add(UItem.asCustom(preview, rows.length * (rowHeight + 1)));
        items.add(UItem.asRadio(NONE, getString(R.string.HomeScreenPlain)).setChecked(selected == Wallpaper.NONE).setEnabled(!importing));
        items.add(UItem.asRadio(AURORA, getString(R.string.HomeScreenAurora)).setChecked(selected == Wallpaper.AURORA).setEnabled(!importing));
        items.add(UItem.asRadio(SUNSET, getString(R.string.HomeScreenSunset)).setChecked(selected == Wallpaper.SUNSET).setEnabled(!importing));
        items.add(UItem.asRadio(PHOTO, getString(importing ? R.string.Loading : R.string.HomeScreenPhoto)).setChecked(selected == Wallpaper.PHOTO).setEnabled(!importing));
        if (selected != Wallpaper.NONE) {
            items.add(UItem.asHeader(11, getString(R.string.HomeScreenOpacity)));
            items.add(UItem.asSlideView(HomeScreenSettings.OPACITY_LABELS, HomeScreenSettings.opacityStep(), index -> {
                HomeScreenSettings.setOpacityStep(index);
                wallpaper.refresh();
                HomeScreenWallpaper.notifyChanged();
            }));
        }
        items.add(UItem.asShadow(getString(R.string.HomeScreenWallpaperInfo)));
        items.add(UItem.asHeader(12, getString(R.string.ChatList)));
        items.add(UItem.asCheck(HIGHLIGHT, getString(R.string.HomeScreenHighlight)).setChecked(Option.HIGHLIGHT.enabled()));
        items.add(UItem.asCheck(DIVIDERS, getString(R.string.HomeScreenDividers)).setChecked(Option.DIVIDERS.enabled()));
        items.add(UItem.asCheck(THUMBNAILS, getString(R.string.HomeScreenThumbnails)).setChecked(Option.THUMBNAILS.enabled()));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case NONE:
                HomeScreenWallpaper.selectPreset(Wallpaper.NONE);
                return;
            case AURORA:
                HomeScreenWallpaper.selectPreset(Wallpaper.AURORA);
                return;
            case SUNSET:
                HomeScreenWallpaper.selectPreset(Wallpaper.SUNSET);
                return;
            case PHOTO:
                try {
                    Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                    startActivityForResult(picker, PICK_PHOTO);
                } catch (Exception e) {
                    FileLog.e(e);
                    showPhotoError();
                }
                return;
            case HIGHLIGHT:
                Option.HIGHLIGHT.toggle();
                break;
            case DIVIDERS:
                Option.DIVIDERS.toggle();
                break;
            case THUMBNAILS:
                Option.THUMBNAILS.toggle();
                break;
            default:
                return;
        }
        for (int i = 0; i < rows.length; i++) {
            HomeScreenSettings.bindRow(rows[i], true, i + 1 < rows.length);
            rows[i].invalidate();
        }
        listView.adapter.update(true);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.homeScreenSettingsChanged, true);
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (requestCode != PICK_PHOTO || resultCode != Activity.RESULT_OK) {
            return;
        }
        if (data == null || data.getData() == null) {
            showPhotoError();
            return;
        }
        importing = true;
        listView.adapter.update(true);
        HomeScreenWallpaper.importPhoto(data.getData(), success -> {
            importing = false;
            if (!isFinished) {
                wallpaper.refresh();
                listView.adapter.update(true);
                if (!success) {
                    showPhotoError();
                }
            }
        });
    }

    private void showPhotoError() {
        BulletinFactory.of(this).createErrorBulletin(getString(R.string.HomeScreenPhotoError)).show();
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}

package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;

/** Search a single existing bot chat. No bot API, account-wide search or outgoing message. */
final class MusicBotImport implements NotificationCenter.NotificationCenterDelegate {
    private final MusicFolderActivity host;
    private final int account;
    private final Runnable timeout = () -> finish(null);
    private MessageObject pending;
    private String fileName;
    private int requestId;

    MusicBotImport(MusicFolderActivity host) {
        this.host = host;
        account = host.getCurrentAccount();
    }

    private void choose(int title, ArrayList<String> labels, java.util.function.IntConsumer action) {
        Activity owner = host.getParentActivity();
        if (owner == null || !host.available()) return;
        AlertDialog dialog = new AlertDialog.Builder(owner, host.getResourceProvider())
                .setTitle(getString(title))
                .setItems(labels.toArray(new String[0]), (d, index) -> {
                    if (d instanceof AlertDialog current && ModDialogChoices.acceptsClick(host, owner, account, current)
                            && host.available()) action.accept(index);
                }).setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(dialog, owner);
        host.showDialog(dialog);
    }

    void open() {
        ArrayList<Long> ids = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (TLRPC.Dialog dialog : host.getMessagesController().getAllDialogs()) {
            if (!DialogObject.isUserDialog(dialog.id) || !seen.add(dialog.id)) continue;
            TLRPC.User user = host.getMessagesController().getUser(dialog.id);
            if (user == null || user.deleted || !user.bot || host.getMessagesController().isPeerNoForwards(user.id)) continue;
            ids.add(user.id);
            names.add(MusicCatalog.clean(user.first_name) + (user.username == null ? "" : " · @" + user.username));
        }
        if (names.isEmpty()) host.toast(R.string.ModMusicNoBots);
        else choose(R.string.ModMusicFromBot, names, i -> search(ids.get(i)));
    }

    private static final int SEARCH_PAGE = 50;
    private static final int SEARCH_MAX_PAGES = 3;

    private void search(long dialog) {
        close();
        host.busy(true);
        searchPage(dialog, 0, SEARCH_MAX_PAGES, new ArrayList<>(), new HashSet<>());
    }

    private void searchPage(long dialog, int offset, int pagesLeft, ArrayList<MessageObject> tracks, HashSet<Integer> seen) {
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
                finishSearch(tracks, R.string.ModMusicNetworkError);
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
                searchPage(dialog, next, pagesLeft - 1, tracks, seen);
                return;
            }
            finishSearch(tracks, R.string.ModMusicNoTracks);
        });
        host.getConnectionsManager().bindRequestToGuid(requestId, host.getClassGuid());
    }

    private void finishSearch(ArrayList<MessageObject> tracks, int emptyMessage) {
        host.busy(false);
        if (tracks.isEmpty()) {
            host.toast(emptyMessage);
            return;
        }
        ArrayList<String> labels = new ArrayList<>(tracks.size());
        for (MessageObject track : tracks) {
            labels.add(MusicCatalog.clean(track.getMusicTitle()) + " · " + MusicCatalog.clean(track.getMusicAuthor()));
        }
        choose(R.string.ModMusicChoose, labels, i -> download(tracks.get(i)));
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
        if (requestId != 0) host.getConnectionsManager().cancelRequest(requestId, true);
        requestId = 0;
        pending = null;
        fileName = null;
        AndroidUtilities.cancelRunOnUIThread(timeout);
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoadFailed);
    }
}

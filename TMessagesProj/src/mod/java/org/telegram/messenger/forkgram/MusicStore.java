package org.telegram.messenger.forkgram;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The library lives entirely in private, non-backed-up storage. All mutations and logout run serially. */
public final class MusicStore {
    public enum NameConflict { TAKEN, LIMIT }

    public static final class Library {
        public final ArrayList<Track> tracks = new ArrayList<>();
        public final HashSet<String> likes = new HashSet<>();
        public final ArrayList<MusicPlaylist> playlists = new ArrayList<>();
        public long createdPlaylistId;
        public boolean duplicate;
        public boolean playlistChanged;
        public boolean selectionChanged;
        public NameConflict nameConflict;
    }

    private static final DispatchQueue queue = new DispatchQueue("personalMusic");
    private final int account;
    private final long owner;
    private final File folder;

    public MusicStore(int account) {
        this.account = account;
        owner = UserConfig.getInstance(account).getClientUserId();
        folder = folder(account, owner);
    }

    private static File folder(int account, long owner) {
        return new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "music_" + account + "_" + owner);
    }

    public static void clear(int account, long owner) {
        if (owner == 0) return;
        queue.postRunnable(() -> {
            File root = folder(account, owner);
            File[] files = root.listFiles();
            if (files != null) for (File file : files) file.delete();
            root.delete();
        });
    }

    public boolean active() {
        return owner != 0 && ModPrivacy.isVisibleActivatedAccount(account)
                && UserConfig.getInstance(account).getClientUserId() == owner;
    }

    private File file(String key) {
        if (!MusicCatalog.isDigest(key)) throw new IllegalArgumentException();
        return new File(folder, key);
    }

    public File audio(Track track) {
        if (track.resource != 0 || !active()) throw new IllegalStateException();
        return file(track.key);
    }

    private interface Edit {
        void run(SQLiteDatabase db, Library library) throws Exception;
    }

    private void execute(Edit edit, Consumer<Library> done) {
        queue.postRunnable(() -> {
            if (!active()) return;
            try {
                if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) throw new IOException();
                Library library = new Library();
                try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(new File(folder, "catalog.db"), null)) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS tracks(id TEXT PRIMARY KEY, title TEXT, artist TEXT, duration INTEGER, bot INTEGER)");
                    db.execSQL("CREATE TABLE IF NOT EXISTS likes(id TEXT PRIMARY KEY)");
                    MusicPlaylistTable.ensureSchema(db);
                    db.execSQL("CREATE TABLE IF NOT EXISTS pending_removal(saved_row INTEGER,id TEXT NOT NULL,"
                            + "title TEXT,artist TEXT,duration INTEGER,bot INTEGER,liked INTEGER,position INTEGER,playlist_id INTEGER)");
                    recoverRemoval(db);
                    if (edit != null) edit.run(db, library);
                    try (Cursor c = db.rawQuery("SELECT id,title,artist,duration,bot FROM tracks ORDER BY rowid DESC", null)) {
                        while (c.moveToNext()) {
                            String key = c.getString(0);
                            if (MusicCatalog.isDigest(key) && file(key).isFile()) {
                                library.tracks.add(new Track(key, c.getString(1), c.getString(2), c.getInt(3),
                                        c.getInt(4) == 1 ? Shelf.BOTS : Shelf.FILES, 0));
                            }
                        }
                    }
                    try (Cursor c = db.rawQuery("SELECT id FROM likes", null)) {
                        while (c.moveToNext()) library.likes.add(c.getString(0));
                    }
                    MusicPlaylistTable.load(db, library.playlists);
                }
                AndroidUtilities.runOnUIThread(() -> { if (done != null && active()) done.accept(library); });
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> { if (done != null && active()) done.accept(null); });
            }
        });
    }

    public void load(Consumer<Library> done) {
        execute(null, done);
    }

    private void editPlaylists(Edit edit, Consumer<Library> done) {
        editPlaylists(null, edit, done);
    }

    private void editPlaylists(MusicPlaylist expected, Edit edit, Consumer<Library> done) {
        execute((db, library) -> {
            db.beginTransaction();
            try {
                // Check the exact list shown in the dialog while holding the same transaction as the write.
                if (expected != null && !MusicPlaylistTable.matches(db, expected)) {
                    library.playlistChanged = true;
                } else {
                    edit.run(db, library);
                }
                if (!active()) throw new IllegalStateException();
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }, done);
    }

    private boolean currentTrack(SQLiteDatabase db, Track track) {
        if (!MusicPlaylist.isLocal(track)) throw new IllegalArgumentException();
        return file(track.key).isFile()
                && DatabaseUtils.queryNumEntries(db, "tracks", "id=? AND title=? AND artist=? AND duration=? AND bot=?",
                new String[]{track.key, track.title, track.artist, Integer.toString(track.duration),
                        track.source == Shelf.BOTS ? "1" : "0"}) == 1;
    }

    // Validate only the chosen rows, in the same transaction and before the first insert.
    private boolean currentSelection(SQLiteDatabase db, List<Track> tracks, Library library) {
        for (Track track : tracks) {
            if (!currentTrack(db, track)) {
                library.selectionChanged = true;
                return false;
            }
        }
        return true;
    }

    // Low-level callers expect null on rejection. Screens can instead refresh from the returned catalog.
    private static Consumer<Library> appliedOnly(Consumer<Library> done) {
        return result -> {
            if (done != null) {
                done.accept(result != null && (result.selectionChanged || result.nameConflict != null)
                        ? null : result);
            }
        };
    }

    public void createPlaylist(String name, List<Track> initial, Consumer<Library> done) {
        createPlaylistFromSelection(name, initial, appliedOnly(done));
    }

    public void createPlaylistFromSelection(String name, List<Track> initial, Consumer<Library> done) {
        List<Track> snapshot = initial == null ? Collections.emptyList() : new ArrayList<>(initial);
        editPlaylists((db, library) -> {
            if (snapshot.size() > MusicPlaylist.MAX_TRACKS) throw new IllegalArgumentException();
            if (!currentSelection(db, snapshot, library)) return;
            if (MusicPlaylistTable.nameInUse(db, name, 0)) {
                library.nameConflict = NameConflict.TAKEN;
                return;
            }
            library.createdPlaylistId = MusicPlaylistTable.create(db, name);
            if (library.createdPlaylistId == 0) {
                library.nameConflict = NameConflict.LIMIT;
                return;
            }
            for (Track track : snapshot) {
                MusicPlaylistTable.insert(db, library.createdPlaylistId, track.key);
            }
        }, done);
    }

    public void renamePlaylist(long id, String name, Consumer<Library> done) {
        editPlaylists((db, library) -> MusicPlaylistTable.rename(db, id, name), done);
    }

    private void reject(Consumer<Library> done) {
        if (done != null) AndroidUtilities.runOnUIThread(() -> { if (active()) done.accept(null); });
    }

    public void renamePlaylist(MusicPlaylist expected, String name, Consumer<Library> done) {
        if (expected == null) {
            reject(done);
            return;
        }
        editPlaylists(expected, (db, library) -> {
            if (MusicPlaylistTable.nameInUse(db, name, expected.id)) {
                library.nameConflict = NameConflict.TAKEN;
                return;
            }
            MusicPlaylistTable.rename(db, expected.id, name);
        }, done);
    }

    public void deletePlaylist(long id, Consumer<Library> done) {
        editPlaylists((db, library) -> MusicPlaylistTable.delete(db, id), done);
    }

    public void deletePlaylist(MusicPlaylist expected, Consumer<Library> done) {
        if (expected == null) {
            reject(done);
            return;
        }
        editPlaylists(expected, (db, library) -> MusicPlaylistTable.delete(db, expected.id), done);
    }

    public void addToPlaylist(long id, Track track, Consumer<Library> done) {
        addToPlaylist(id, Collections.singletonList(track), done);
    }

    public void addToPlaylist(long id, List<Track> selection, Consumer<Library> done) {
        addToPlaylist(id, null, selection, appliedOnly(done));
    }

    public void addToPlaylist(MusicPlaylist expected, List<Track> selection, Consumer<Library> done) {
        if (expected == null) {
            reject(done);
            return;
        }
        addToPlaylist(expected.id, expected, selection, done);
    }

    private void addToPlaylist(long id, MusicPlaylist expected, List<Track> selection, Consumer<Library> done) {
        List<Track> snapshot = selection == null ? Collections.emptyList() : new ArrayList<>(selection);
        editPlaylists(expected, (db, library) -> {
            if (snapshot.isEmpty() || snapshot.size() > MusicPlaylist.MAX_TRACKS) throw new IllegalArgumentException();
            if (!currentSelection(db, snapshot, library)) return;
            ArrayList<String> keys = new ArrayList<>(snapshot.size());
            for (Track track : snapshot) {
                keys.add(track.key);
            }
            MusicPlaylistTable.append(db, id, keys);
        }, done);
    }

    public void swapPlaylistTracks(long id, Track first, Track second, Consumer<Library> done) {
        swapPlaylistTracks(id, null, first, second, appliedOnly(done));
    }

    public void swapPlaylistTracks(MusicPlaylist expected, Track first, Track second, Consumer<Library> done) {
        if (expected == null) {
            reject(done);
            return;
        }
        swapPlaylistTracks(expected.id, expected, first, second, done);
    }

    private void swapPlaylistTracks(long id, MusicPlaylist expected, Track first, Track second, Consumer<Library> done) {
        editPlaylists(expected, (db, library) -> {
            if (!currentSelection(db, Arrays.asList(first, second), library)) return;
            MusicPlaylistTable.swapAdjacent(db, id, first.key, second.key);
        }, done);
    }

    public void removeFromPlaylist(long id, Track track, Consumer<Library> done) {
        editPlaylists((db, library) -> {
            if (track == null || !MusicCatalog.isDigest(track.key)) throw new IllegalArgumentException();
            MusicPlaylistTable.remove(db, id, track.key);
        }, done);
    }

    public void removeFromPlaylist(MusicPlaylist expected, Track track, Consumer<Library> done) {
        if (expected == null) {
            reject(done);
            return;
        }
        editPlaylists(expected, (db, library) -> {
            if (track == null || !MusicCatalog.isDigest(track.key)) throw new IllegalArgumentException();
            MusicPlaylistTable.remove(db, expected.id, track.key);
        }, done);
    }

    public void setLiked(Track track, boolean liked, Consumer<Library> done) {
        editPlaylists((db, library) -> {
            if (!currentTrack(db, track)) return;
            String[] args = {track.key};
            // Another window may already have fulfilled this exact request.
            if ((DatabaseUtils.queryNumEntries(db, "likes", "id=?", args) != 0) == liked) return;
            if (liked) db.execSQL("INSERT INTO likes VALUES(?)", args);
            else db.delete("likes", "id=?", args);
        }, done);
    }

    // Keep the affected rows in the same commit as the delete. A failed COMMIT never
    // touches the audio; an interrupted unlink can be undone without moving any files.
    private void recoverRemoval(SQLiteDatabase db) {
        String key;
        try (Cursor rows = db.rawQuery("SELECT id FROM pending_removal LIMIT 1", null)) {
            if (!rows.moveToFirst()) return;
            key = rows.getString(0);
        }
        String[] args = {key};
        db.beginTransaction();
        try {
            // Only this owner's committed edit is eligible. Never delete on recovery.
            if (MusicCatalog.isDigest(key) && file(key).exists()
                    && DatabaseUtils.queryNumEntries(db, "tracks", "id=?", args) == 0) {
                // Keep newer rows and positions intact if the catalog changed during recovery.
                db.execSQL("INSERT INTO tracks(rowid,id,title,artist,duration,bot) "
                        + "SELECT CASE WHEN saved_row IN (SELECT rowid FROM tracks) THEN NULL ELSE saved_row END,"
                        + "id,title,artist,duration,bot FROM pending_removal WHERE id=? LIMIT 1", args);
                db.execSQL("INSERT OR IGNORE INTO likes(id) SELECT id FROM pending_removal WHERE id=? AND liked=1 LIMIT 1", args);
                // Descending positions ensure a new tail ID cannot consume another saved position.
                db.execSQL("INSERT OR IGNORE INTO playlist_tracks(position,playlist_id,track_id) "
                        + "SELECT CASE WHEN p.position IN (SELECT position FROM playlist_tracks) THEN NULL ELSE p.position END,"
                        + "p.playlist_id,p.id FROM pending_removal p JOIN playlists l ON l.id=p.playlist_id "
                        + "WHERE p.id=? AND p.position IS NOT NULL AND "
                        + "(SELECT COUNT(*) FROM playlist_tracks t WHERE t.playlist_id=p.playlist_id)<? ORDER BY p.position DESC",
                        new Object[]{key, MusicPlaylist.MAX_TRACKS});
            }
            db.delete("pending_removal", "id=?", args);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void removeLocal(SQLiteDatabase db, Track track, AtomicBoolean removed) throws Exception {
        if (!MusicPlaylist.isLocal(track) || track.resource != 0) throw new IllegalArgumentException();
        String[] args = {track.key};
        if (DatabaseUtils.queryNumEntries(db, "tracks", "id=?", args) == 0) return;
        File audio = file(track.key);
        File absFolder = folder.getAbsoluteFile();
        File parent = absFolder.getParentFile();
        if (parent == null) throw new IOException();
        File ownerFolder = new File(parent.getCanonicalFile(), absFolder.getName());
        if (!audio.isFile() || !audio.getCanonicalFile().equals(new File(ownerFolder, track.key))) throw new IOException();
        // Pin this inode so even an unlink + same-name reimport cannot reuse it mid-edit.
        try (FileInputStream held = new FileInputStream(audio)) {
            StructStat pinned = Os.fstat(held.getFD());
            StructStat before = Os.lstat(audio.getPath());
            if (!OsConstants.S_ISREG(before.st_mode) || before.st_dev != pinned.st_dev
                    || before.st_ino != pinned.st_ino) throw new IOException();
            db.beginTransaction();
            try {
                db.execSQL("INSERT INTO pending_removal(saved_row,id,title,artist,duration,bot,liked,position,playlist_id) "
                        + "SELECT t.rowid,t.id,t.title,t.artist,t.duration,t.bot,l.id IS NOT NULL,p.position,p.playlist_id "
                        + "FROM tracks t LEFT JOIN likes l ON t.id=l.id LEFT JOIN playlist_tracks p ON p.track_id=t.id "
                        + "WHERE t.id=? AND t.title=? AND t.artist=? AND t.duration=? AND t.bot=?",
                        new Object[]{track.key, track.title, track.artist, track.duration, track.source == Shelf.BOTS ? 1 : 0});
                if (DatabaseUtils.queryNumEntries(db, "pending_removal", "id=?", args) == 0
                        || db.delete("tracks", "id=?", args) != 1) throw new IOException();
                db.delete("likes", "id=?", args);
                MusicPlaylistTable.forget(db, track.key);
                if (!active() || DatabaseUtils.queryNumEntries(db, "tracks", "id=?", args) != 0
                        || DatabaseUtils.queryNumEntries(db, "likes", "id=?", args) != 0
                        || DatabaseUtils.queryNumEntries(db, "playlist_tracks", "track_id=?", args) != 0) {
                    throw new IllegalStateException();
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            try {
                if (!active()) throw new IllegalStateException();
                StructStat after = Os.lstat(audio.getPath());
                if (before.st_dev != after.st_dev || before.st_ino != after.st_ino
                        || before.st_size != after.st_size || before.st_mtime != after.st_mtime
                        || !OsConstants.S_ISREG(after.st_mode) || !audio.delete()) throw new IOException();
                removed.set(true);
            } finally {
                if (removed.get()) db.delete("pending_removal", "id=?", args);
                else recoverRemoval(db);
            }
        }
    }

    public void remove(Track track, Consumer<Library> done) {
        remove(track, (removed, library) -> { if (done != null) done.accept(library); });
    }

    /** File removal and the subsequent catalog refresh can succeed independently. */
    public void remove(Track track, BiConsumer<Boolean, Library> done) {
        if (track == null || track.resource != 0) return;
        AtomicBoolean removed = new AtomicBoolean();
        execute((db, library) -> removeLocal(db, track, removed),
                result -> { if (done != null) done.accept(removed.get(), result); });
    }

    public void importFile(Uri uri, Consumer<Library> done) {
        execute((db, library) -> {
            Context context = ApplicationLoader.applicationContext;
            if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()) || AndroidUtilities.isInternalUri(uri)
                    || uri.getAuthority() == null || uri.getAuthority().startsWith(context.getPackageName())) throw new IOException();
            ContentResolver resolver = context.getContentResolver();
            String type = resolver.getType(uri);
            if (type != null && !type.startsWith("audio/")) throw new IOException();
            String name = "";
            try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) name = MusicCatalog.clean(cursor.getString(0));
            }
            try (ParcelFileDescriptor fd = resolver.openFileDescriptor(uri, "r")) {
                if (fd == null || fd.getStatSize() > MusicCatalog.MAX_TRACK || AndroidUtilities.isInternalUri(fd.getFd())) {
                    throw new IOException();
                }
                try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
                    save(db, library, in, name, false);
                }
            }
        }, done);
    }

    public void importBotAudio(File source, String name, Consumer<Library> done) {
        execute((db, library) -> {
            if (source == null) throw new IOException();
            try (FileInputStream in = new FileInputStream(source)) {
                save(db, library, in, name, true);
            }
        }, done);
    }

    private void save(SQLiteDatabase db, Library library, InputStream input, String name, boolean bot) throws IOException {
        long free = MusicCatalog.MAX_LIBRARY;
        File[] files = folder.listFiles();
        if (files == null) throw new IOException();
        int remainingFiles = 0;
        for (File f : files) {
            if (f.getName().endsWith(".part")) f.delete();
            else {
                remainingFiles++;
                if (MusicCatalog.isDigest(f.getName())) free -= f.length();
            }
        }
        File tmp = File.createTempFile("audio", ".part", folder);
        try {
            MusicCatalog.Fingerprint candidate;
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                candidate = MusicCatalog.fingerprint(input, out, Math.min(free, folder.getUsableSpace() - 8 * 1024 * 1024), true);
            }
            String key = candidate.key();
            File dest = file(key);
            try (Cursor c = db.rawQuery("SELECT 1 FROM tracks WHERE id=?", new String[]{key})) {
                if (c.moveToFirst() && dest.isFile()) {
                    library.duplicate = true;
                    return;
                }
            }
            if (!candidate.writtenFully() || remainingFiles >= 505) throw new IOException();
            ContentValues values = metadata(tmp, name);
            values.put("id", key);
            values.put("bot", bot ? 1 : 0);
            if (!active() || !tmp.renameTo(dest)) throw new IOException();
            try {
                db.replaceOrThrow("tracks", null, values);
            } catch (RuntimeException e) {
                dest.delete();
                throw e;
            }
        } finally {
            tmp.delete();
        }
    }

    private static ContentValues metadata(File audio, String fallback) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(audio.getAbsolutePath());
            boolean valid = false;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null || mime.startsWith("video/")) throw new IOException();
                valid |= mime.startsWith("audio/");
            }
            if (!valid) throw new IOException();
        } finally {
            extractor.release();
        }
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(audio.getAbsolutePath());
            String rawDuration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (rawDuration == null) throw new IOException();
            long durationMs;
            try {
                durationMs = Long.parseLong(rawDuration);
            } catch (NumberFormatException e) {
                throw new IOException(e);
            }
            if (durationMs <= 0 || durationMs > Integer.MAX_VALUE) throw new IOException();
            int duration = (int) durationMs;
            String title = MusicCatalog.clean(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE));
            ContentValues values = new ContentValues();
            values.put("title", title.isEmpty() ? MusicCatalog.clean(fallback) : title);
            values.put("artist", MusicCatalog.clean(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)));
            values.put("duration", duration);
            return values;
        } finally {
            reader.release();
        }
    }
}

package org.telegram.messenger.forkgram;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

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
import java.util.HashSet;
import java.util.function.Consumer;

/** The library lives entirely in private, non-backed-up storage. All mutations and logout run serially. */
public final class MusicStore {
    public static final class Library {
        public final ArrayList<Track> tracks = new ArrayList<>();
        public final HashSet<String> likes = new HashSet<>();
        public boolean duplicate;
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
                }
                AndroidUtilities.runOnUIThread(() -> { if (active()) done.accept(library); });
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> { if (active()) done.accept(null); });
            }
        });
    }

    public void load(Consumer<Library> done) {
        execute(null, done);
    }

    public void toggleLike(Track track, Consumer<Library> done) {
        execute((db, library) -> {
            if (db.delete("likes", "id=?", new String[]{track.key}) == 0) {
                db.execSQL("INSERT INTO likes VALUES(?)", new Object[]{track.key});
            }
        }, done);
    }

    public void remove(Track track, Consumer<Library> done) {
        if (track.resource != 0) return;
        execute((db, library) -> {
            File audio = file(track.key);
            if (audio.exists() && !audio.delete()) throw new IOException();
            db.delete("tracks", "id=?", new String[]{track.key});
            db.delete("likes", "id=?", new String[]{track.key});
        }, done);
    }

    public void importFile(Uri uri, Consumer<Library> done) {
        execute((db, library) -> {
            Context context = ApplicationLoader.applicationContext;
            if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()) || AndroidUtilities.isInternalUri(uri)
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
            try (FileInputStream in = new FileInputStream(source)) {
                save(db, library, in, name, true);
            }
        }, done);
    }

    private void save(SQLiteDatabase db, Library library, InputStream input, String name, boolean bot) throws IOException {
        long free = MusicCatalog.MAX_LIBRARY;
        File[] files = folder.listFiles();
        if (files == null) throw new IOException();
        for (File f : files) {
            if (f.getName().endsWith(".part")) f.delete();
            else if (MusicCatalog.isDigest(f.getName())) free -= f.length();
        }
        File tmp = File.createTempFile("audio", ".part", folder);
        try {
            String key;
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                key = MusicCatalog.copy(input, out, Math.min(free, folder.getUsableSpace() - 8 * 1024 * 1024));
            }
            File dest = file(key);
            try (Cursor c = db.rawQuery("SELECT 1 FROM tracks WHERE id=?", new String[]{key})) {
                if (c.moveToFirst() && dest.isFile()) {
                    library.duplicate = true;
                    return;
                }
            }
            if (files.length >= 505) throw new IOException();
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
            int duration = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if (duration <= 0) throw new IOException();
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

package org.telegram.lumaassistant;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.CookieHandler;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import javax.net.ssl.HttpsURLConnection;

/**
 * Fixed, anonymous model install. App-private files only; callers supply the app's no-backup directory.
 * No prompts, account IDs, authentication headers, retries, or arbitrary model URLs are accepted.
 */
public final class ModelStore {
    private static final ReentrantReadWriteLock LOCK = new ReentrantReadWriteLock();
    private static final String DIRECTORY = "luma-assistant";
    // Keep the installed Lite filename as the one legacy-compatible slot for all catalog models.
    private static final String FILE_NAME = "qwen25-05b-q8.task";
    private static final String TEMP_PREFIX = ".model-";
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private static final long FREE_MARGIN = 64L * 1024L * 1024L;
    private static final long MAX_DOWNLOAD_NANOS = TimeUnit.MINUTES.toNanos(30);
    private static final Executor ABORTS = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "Luma model download abort");
        thread.setDaemon(true);
        return thread;
    });
    private static volatile Verified verified;

    public enum Problem { BUSY, STORAGE, NO_SPACE, NETWORK, INTEGRITY, CANCELED, REPLACEMENT_CHANGED }

    public static final class Failure extends IOException {
        public final Problem problem;

        Failure(Problem problem) {
            super(problem.name());
            this.problem = problem;
        }
    }

    private final File directory;
    private final File destination;

    public ModelStore(File appNoBackupFilesDir) {
        directory = new File(appNoBackupFilesDir, DIRECTORY);
        destination = new File(directory, FILE_NAME);
    }

    public File modelFile() {
        return destination;
    }

    /** Fast display hint only. The runtime must call openVerifiedModel before using the model. */
    public ModelSpec installedCandidate() {
        return destination.isFile() ? ModelSpec.candidateForBytes(destination.length()) : null;
    }

    public boolean hasModelFile() {
        return destination.exists();
    }

    /** Captures only the slot's local attributes. The UI obtains this before showing confirmation. */
    public Replacement snapshotForReplacement() {
        return new Replacement(Stamp.of(destination));
    }

    public static final class Replacement {
        private final Stamp stamp;

        private Replacement(Stamp stamp) {
            this.stamp = stamp;
        }

        public boolean hasFile() {
            return stamp.present;
        }
    }

    File download(ModelSpec spec, Replacement snapshot, boolean replaceConfirmed,
                  ModelDownloadGate gate, IntConsumer progress) throws IOException {
        BooleanSupplier canceled = gate::isCanceled;
        if (spec == null || spec.bytes <= 0 || spec.bytes > ModelSpec.MAX_BYTES) throw new Failure(Problem.INTEGRITY);
        if (!LOCK.writeLock().tryLock()) throw new Failure(Problem.BUSY);
        File temp = null;
        HttpsURLConnection connection = null;
        final long start = System.nanoTime();
        try {
            checkCanceled(canceled);
            requireUnchanged(snapshot, replaceConfirmed);
            if (!directory.isDirectory() && !directory.mkdirs()) throw new Failure(Problem.STORAGE);
            deleteParts();
            if (directory.getUsableSpace() < spec.bytes + FREE_MARGIN) throw new Failure(Problem.NO_SPACE);

            connection = connect(new URL(spec.url), gate);
            checkCanceled(canceled);
            long contentLength = parseContentLength(connection.getHeaderField("Content-Length"));
            if (contentLength != -1 && contentLength != spec.bytes) throw new Failure(Problem.INTEGRITY);
            String contentEncoding = connection.getHeaderField("Content-Encoding");
            if (contentEncoding != null && !"identity".equalsIgnoreCase(contentEncoding)) {
                throw new Failure(Problem.INTEGRITY);
            }
            temp = File.createTempFile(TEMP_PREFIX, ".part", directory);

            final InputStream responseStream;
            try {
                responseStream = connection.getInputStream();
            } catch (IOException e) {
                checkCanceled(canceled);
                throw new Failure(Problem.NETWORK);
            }
            try (InputStream input = new BufferedInputStream(responseStream, BUFFER_BYTES)) {
                copyVerified(input, temp, spec.bytes, hex(spec.sha256), canceled, progress, start);
            }
            requireUnchanged(snapshot, replaceConfirmed);
            checkCanceled(canceled);
            // Stop and commit race on one gate, not separate checks. Only the winner changes state.
            if (!gate.beginCommit()) throw new Failure(Problem.CANCELED);
            // Temp and destination share one app-private directory. The old model stays until atomic success.
            if (!temp.renameTo(destination)) throw new Failure(Problem.STORAGE);
            verified = new Verified(spec, Stamp.of(destination));
            return destination;
        } catch (Failure e) {
            if (gate.isCanceled()) throw new Failure(Problem.CANCELED);
            throw e;
        } catch (InterruptedIOException e) {
            if (!gate.isCommitting() && (gate.isCanceled() || Thread.currentThread().isInterrupted())) {
                throw new Failure(Problem.CANCELED);
            }
            throw new Failure(gate.isCommitting() ? Problem.STORAGE : Problem.NETWORK);
        } catch (IOException e) {
            if (!gate.isCommitting() && (gate.isCanceled() || Thread.currentThread().isInterrupted())) {
                throw new Failure(Problem.CANCELED);
            }
            throw new Failure(connection == null ? Problem.NETWORK : Problem.STORAGE);
        } finally {
            gate.clearAbortAction();
            closeConnection(connection);
            if (temp != null && temp.exists()) temp.delete();
            LOCK.writeLock().unlock();
        }
    }

    private void requireUnchanged(Replacement snapshot, boolean confirmed) throws Failure {
        Stamp current = Stamp.of(destination);
        if (snapshot == null || !snapshot.stamp.matches(current) || (current.present && !confirmed)) {
            throw new Failure(Problem.REPLACEMENT_CHANGED);
        }
    }

    /** Remove this one model and any abandoned partial downloads; never touches chats or other files. */
    public void delete(Replacement snapshot) throws IOException {
        if (!LOCK.writeLock().tryLock()) throw new Failure(Problem.BUSY);
        try {
            requireUnchanged(snapshot, true);
            if (destination.exists() && !destination.delete()) throw new Failure(Problem.STORAGE);
            verified = null;
            deleteParts();
        } finally {
            LOCK.writeLock().unlock();
        }
    }

    /**
     * Call on the worker thread and close the lease on that thread after native session/engine cleanup.
     * Hashes on cold start or if the private model's size/mtime changes.
     */
    public ModelUse openVerifiedModel(ModelSpec spec, BooleanSupplier canceled) throws IOException {
        if (spec == null) throw new Failure(Problem.INTEGRITY);
        if (!LOCK.readLock().tryLock()) throw new Failure(Problem.BUSY);
        boolean success = false;
        try {
            checkCanceled(canceled);
            if (!destination.isFile()) throw new Failure(Problem.INTEGRITY);
            Stamp stamp = Stamp.of(destination);
            if (stamp.length != spec.bytes) throw new Failure(Problem.INTEGRITY);
            Verified previous = verified;
            if (previous == null || previous.spec != spec || !stamp.matches(previous.stamp)) {
                MessageDigest digest = sha256();
                long count = 0;
                // Already read into a fixed-size buffer below; avoid a second unused read buffer.
                try (InputStream input = new FileInputStream(destination)) {
                    byte[] buffer = new byte[BUFFER_BYTES];
                    for (int n; (n = input.read(buffer)) != -1;) {
                        checkCanceled(canceled);
                        count += n;
                        if (count > spec.bytes) throw new Failure(Problem.INTEGRITY);
                        digest.update(buffer, 0, n);
                    }
                }
                if (count != spec.bytes || !MessageDigest.isEqual(digest.digest(), hex(spec.sha256))
                        || !stamp.matches(Stamp.of(destination))) throw new Failure(Problem.INTEGRITY);
                verified = new Verified(spec, stamp);
            }
            checkCanceled(canceled);
            ModelUse use = new ModelUse(destination);
            success = true;
            return use;
        } finally {
            if (!success) LOCK.readLock().unlock();
        }
    }

    public static final class ModelUse implements AutoCloseable {
        private final File file;
        private boolean closed;

        private ModelUse(File file) {
            this.file = file;
        }

        public File file() {
            if (closed) throw new IllegalStateException("Model lease closed");
            return file;
        }

        @Override public void close() {
            if (!closed) {
                LOCK.readLock().unlock();
                closed = true;
            }
        }
    }

    static void copyVerified(InputStream input, File temp, long exactBytes, byte[] digestExpected,
                             BooleanSupplier canceled, IntConsumer progress, long start) throws IOException {
        if (exactBytes <= 0 || exactBytes > ModelSpec.MAX_BYTES || digestExpected.length != 32) {
            throw new Failure(Problem.INTEGRITY);
        }
        byte[] buffer = new byte[BUFFER_BYTES];
        MessageDigest digest = sha256();
        long bytes = 0;
        int previous = 0;
        try (FileOutputStream stream = new FileOutputStream(temp);
             BufferedOutputStream output = new BufferedOutputStream(stream, BUFFER_BYTES)) {
            while (true) {
                checkCanceled(canceled);
                if (System.nanoTime() - start > MAX_DOWNLOAD_NANOS) throw new Failure(Problem.NETWORK);
                final int count;
                try {
                    count = input.read(buffer);
                } catch (IOException e) {
                    checkCanceled(canceled);
                    throw new Failure(Problem.NETWORK);
                }
                if (count == -1) break;
                if (count == 0) continue;
                bytes += count;
                if (bytes > exactBytes) throw new Failure(Problem.INTEGRITY);
                output.write(buffer, 0, count);
                digest.update(buffer, 0, count);
                int percent = (int) (99L * bytes / exactBytes);
                if (percent != previous) {
                    previous = percent;
                    progress.accept(percent);
                }
            }
            checkCanceled(canceled);
            if (bytes != exactBytes || !MessageDigest.isEqual(digest.digest(), digestExpected)) {
                throw new Failure(Problem.INTEGRITY);
            }
            output.flush();
            stream.getFD().sync();
        }
    }

    static boolean allowedSource(URL url) {
        if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null || url.getRef() != null
                || (url.getPort() != -1 && url.getPort() != 443)) return false;
        String host = url.getHost();
        return "huggingface.co".equalsIgnoreCase(host) || "cdn-lfs.huggingface.co".equalsIgnoreCase(host)
                || "cas-bridge.xethub.hf.co".equalsIgnoreCase(host)
                || host.toLowerCase(java.util.Locale.ROOT).endsWith(".cdn.hf.co");
    }

    private static HttpsURLConnection connect(URL url, ModelDownloadGate gate) throws IOException {
        BooleanSupplier canceled = gate::isCanceled;
        // Refuse to use a future app-wide cookie jar; this feature never sends account or browser cookies.
        if (CookieHandler.getDefault() != null) throw new Failure(Problem.NETWORK);
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            checkCanceled(canceled);
            if (!allowedSource(url)) throw new Failure(Problem.NETWORK);
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            boolean returnConnection = false;
            try {
                connection.setRequestMethod("GET");
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(12_000);
                connection.setReadTimeout(15_000);
                connection.setUseCaches(false);
                connection.setRequestProperty("Accept-Encoding", "identity");
                gate.setAbortAction(() -> ABORTS.execute(() -> closeConnection(connection)));
                checkCanceled(canceled);
                int code = connection.getResponseCode();
                if (code == HttpURLConnection.HTTP_OK) {
                    returnConnection = true;
                    return connection;
                }
                // Follow only expected redirects, reapplying the host/TLS allowlist at every hop.
                if (code != 301 && code != 302 && code != 303 && code != 307 && code != 308) {
                    throw new Failure(Problem.NETWORK);
                }
                String location = connection.getHeaderField("Location");
                if (location == null || location.length() > 8192) throw new Failure(Problem.NETWORK);
                url = new URL(url, location);
            } finally {
                if (!returnConnection) {
                    gate.clearAbortAction();
                    closeConnection(connection);
                }
            }
        }
        throw new Failure(Problem.NETWORK);
    }

    private static void closeConnection(HttpsURLConnection connection) {
        if (connection == null) return;
        try {
            connection.disconnect();
        } catch (RuntimeException ignored) {
            // Best-effort transport cleanup must not prevent releasing the file lease.
        }
    }

    private static long parseContentLength(String header) throws Failure {
        if (header == null) return -1;
        try {
            long length = Long.parseLong(header);
            if (length < 0 || length > ModelSpec.MAX_BYTES) throw new Failure(Problem.INTEGRITY);
            return length;
        } catch (NumberFormatException e) {
            throw new Failure(Problem.INTEGRITY);
        }
    }

    private void deleteParts() throws Failure {
        File[] files = directory.listFiles((dir, name) -> name.startsWith(TEMP_PREFIX) && name.endsWith(".part"));
        if (files == null) {
            if (directory.exists()) throw new Failure(Problem.STORAGE);
            return;
        }
        for (File file : files) {
            if (!file.delete()) throw new Failure(Problem.STORAGE);
        }
    }

    private static void checkCanceled(BooleanSupplier canceled) throws Failure {
        if (Thread.currentThread().isInterrupted() || canceled.getAsBoolean()) throw new Failure(Problem.CANCELED);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static byte[] hex(String value) {
        if ((value.length() & 1) != 0) throw new IllegalArgumentException("Invalid digest");
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) {
            int high = Character.digit(value.charAt(i * 2), 16);
            int low = Character.digit(value.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) throw new IllegalArgumentException("Invalid digest");
            result[i] = (byte) ((high << 4) + low);
        }
        return result;
    }

    private record Verified(ModelSpec spec, Stamp stamp) {}

    private static final class Stamp {
        private final File file;
        private final boolean present;
        private final long modified;
        private final long length;

        private Stamp(File file, boolean present, long modified, long length) {
            this.file = file;
            this.present = present;
            this.modified = modified;
            this.length = length;
        }

        static Stamp of(File file) {
            return new Stamp(file, file.exists(), file.lastModified(), file.length());
        }

        boolean matches(Stamp other) {
            return file.equals(other.file) && present == other.present && modified == other.modified && length == other.length;
        }
    }
}

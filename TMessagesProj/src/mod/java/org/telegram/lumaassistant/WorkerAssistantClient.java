package org.telegram.lumaassistant;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Transport for the opt-in manual assistant. It must not be used for Telegram chat imports. */
public final class WorkerAssistantClient {
    public static final String ENDPOINT = "https://orange-art-bcb2.kkorneevic67.workers.dev/";
    public static final int TIMEOUT_MILLIS = 28_000;
    public static final int NETWORK_ERROR = -1;
    public static final int TIMEOUT = -2;
    public static final int CANCELED = -3;
    public static final int INVALID_RESPONSE = -4;

    private static final int MAX_MESSAGES = 6;
    private static final int MAX_TOKENS = 512;
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;
    private static final int MAX_ERROR_CODE_POINTS = 512;
    private static final int FINISHED = 1;
    private static final Pattern OWNER_TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern THINK_TAG = Pattern.compile("<(/?)think\\s*>", Pattern.CASE_INSENSITIVE);
    private static final ScheduledThreadPoolExecutor DEADLINES = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "LumaWorkerDeadline");
        thread.setDaemon(true);
        return thread;
    });
    private static final Executor ABORTS = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "LumaWorkerAbort");
        thread.setDaemon(true);
        return thread;
    });

    private WorkerAssistantClient() {}

    public record Message(String role, String content) {}

    /** Reply is nonempty only on HTTP 200; error contains plain display text or is null. */
    public record Result(int status, String reply, String error) {}

    // Only this locally constructed message may use the system role. Neither history
    // nor user input can promote a message to a privileged instruction.
    private static final Message SETTINGS_SYSTEM =
            new Message("system", AssistantSettingsProposal.SYSTEM_PROMPT);

    static List<Message> settingsRequest(String prompt) {
        return java.util.Arrays.asList(SETTINGS_SYSTEM, new Message("user", prompt));
    }

    public static Call newCall(long userId, List<Message> messages) {
        return newCall(userId, messages, null);
    }

    static Call newCall(long userId, List<Message> messages, BearerSource bearer) {
        return new Call(userId, messages, () -> (HttpURLConnection) new URL(ENDPOINT).openConnection(),
                TIMEOUT_MILLIS, bearer);
    }

    @FunctionalInterface
    interface BearerSource {
        String load();
    }

    @FunctionalInterface
    interface ConnectionFactory {
        HttpURLConnection open() throws IOException;
    }

    public static final class Call {
        private final long userId;
        private final List<Message> messages;
        private final ConnectionFactory factory;
        private final int timeoutMillis;
        private final BearerSource bearer;
        private final AtomicBoolean started = new AtomicBoolean();
        private final AtomicInteger state = new AtomicInteger();
        private volatile HttpURLConnection connection;

        Call(long userId, List<Message> messages, ConnectionFactory factory, int timeoutMillis) {
            this(userId, messages, factory, timeoutMillis, null);
        }

        Call(long userId, List<Message> messages, ConnectionFactory factory, int timeoutMillis,
                BearerSource bearer) {
            this.userId = userId;
            this.messages = latestMessages(messages);
            this.factory = factory;
            this.timeoutMillis = timeoutMillis;
            this.bearer = bearer;
        }

        /** Blocks the calling thread: use a background executor. A call may execute only once. */
        public Result execute() {
            if (!started.compareAndSet(false, true)) return result(CANCELED);
            if (state.get() != 0) return result(state.get());
            long start = System.nanoTime();
            ScheduledFuture<?> watchdog = DEADLINES.schedule(() -> stop(TIMEOUT), timeoutMillis, TimeUnit.MILLISECONDS);
            Result answer;
            try {
                answer = request(start);
            } catch (SocketTimeoutException e) {
                answer = result(TIMEOUT);
            } catch (IOException | RuntimeException e) {
                // In particular, never return exception messages containing URLs, input or device details.
                answer = result(NETWORK_ERROR);
            } finally {
                watchdog.cancel(false);
                DEADLINES.purge();
                HttpURLConnection active = connection;
                connection = null;
                close(active);
            }
            if (expired(start)) state.compareAndSet(0, TIMEOUT);
            return state.compareAndSet(0, FINISHED) ? answer : result(state.get());
        }

        /** Safe on the UI thread, including when a request has not opened its connection yet. */
        public void cancel() {
            stop(CANCELED);
        }

        private void stop(int reason) {
            if (!state.compareAndSet(0, reason)) return;
            HttpURLConnection active = connection;
            if (active != null) ABORTS.execute(() -> close(active));
        }

        private boolean expired(long start) {
            return System.nanoTime() - start >= TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        }

        private int remaining(long start) throws IOException {
            if (state.get() == CANCELED) throw new IOException("Canceled");
            if (state.get() == TIMEOUT || expired(start)) throw new SocketTimeoutException();
            return Math.max(1, timeoutMillis - (int) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        }

        private Result request(long start) throws IOException {
            byte[] body = encode(userId, messages).getBytes(StandardCharsets.UTF_8);
            HttpURLConnection active = factory.open();
            connection = active;
            active.setInstanceFollowRedirects(false);
            active.setUseCaches(false);
            active.setConnectTimeout(remaining(start));
            active.setReadTimeout(remaining(start));
            active.setRequestMethod("POST");
            active.setRequestProperty("Content-Type", "application/json");
            active.setRequestProperty("Accept", "application/json");
            active.setRequestProperty("User-Agent", "LumaAssistant/1");
            active.setRequestProperty("Cache-Control", "no-store");
            if (userId > 0 && bearer != null && active.getURL() != null
                    && ENDPOINT.equals(active.getURL().toExternalForm())) {
                String token = bearer.load();
                if (token != null && OWNER_TOKEN.matcher(token).matches()) {
                    remaining(start);
                    active.setRequestProperty("Authorization", "Bearer " + token);
                }
            }
            active.setDoOutput(true);
            active.setFixedLengthStreamingMode(body.length);
            try (OutputStream output = active.getOutputStream()) {
                output.write(body);
            }
            active.setReadTimeout(remaining(start));
            int status = active.getResponseCode();
            if (status != 200 && status != 400 && status != 429 && status != 500 && status != 502 && status != 503) {
                return result(status);
            }
            long declared = active.getContentLength();
            if (declared > MAX_RESPONSE_BYTES || exceedsMaxBytes(active.getHeaderField("Content-Length"))) {
                return result(status == 200 ? INVALID_RESPONSE : status);
            }
            try (InputStream input = status == 200 ? active.getInputStream() : active.getErrorStream()) {
                if (input == null) return result(status == 200 ? INVALID_RESPONSE : status);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (;;) {
                    remaining(start);
                    int count = input.read(buffer);
                    if (count < 0) break;
                    if (bytes.size() + count > MAX_RESPONSE_BYTES) return result(status == 200 ? INVALID_RESPONSE : status);
                    bytes.write(buffer, 0, count);
                }
                return decode(status, bytes.toString(StandardCharsets.UTF_8.name()));
            }
        }
    }

    private static void close(HttpURLConnection connection) {
        if (connection == null) return;
        try {
            connection.disconnect();
        } catch (RuntimeException ignored) {
            // Best-effort transport cleanup must not replace the request outcome.
        }
    }

    static String encode(long userId, List<Message> messages) {
        JsonObject request = new JsonObject();
        request.addProperty("user_id", userId > 0 ? Long.toString(userId) : "");
        request.addProperty("max_tokens", MAX_TOKENS);
        JsonArray history = new JsonArray();
        for (Message message : latestMessages(messages)) {
            JsonObject entry = new JsonObject();
            entry.addProperty("role", message.role());
            entry.addProperty("content", message.content());
            history.add(entry);
        }
        request.add("messages", history);
        return request.toString();
    }

    private static List<Message> latestMessages(List<Message> messages) {
        ArrayList<Message> result = new ArrayList<>(MAX_MESSAGES);
        if (messages != null) {
            for (int i = messages.size() - 1; i >= 0 && result.size() < MAX_MESSAGES; i--) {
                Message m = messages.get(i);
                if (m != null && (m == SETTINGS_SYSTEM || "user".equals(m.role()) || "assistant".equals(m.role())) && m.content() != null) {
                    result.add(m);
                }
            }
        }
        Collections.reverse(result);
        return result;
    }

    private static boolean exceedsMaxBytes(String header) {
        if (header == null) return false;
        String trimmed = header.trim();
        if (trimmed.isEmpty()) return false;
        try {
            return Long.parseLong(trimmed) > MAX_RESPONSE_BYTES;
        } catch (NumberFormatException ignored) {
            for (int i = 0; i < trimmed.length(); i++) {
                char c = trimmed.charAt(i);
                if (c < '0' || c > '9') return false;
            }
            return true;
        }
    }

    static Result decode(int status, String text) {
        if (text == null || text.isEmpty()) return result(status == 200 ? INVALID_RESPONSE : status);
        JsonObject root;
        try {
            root = object(JsonParser.parseString(text));
        } catch (JsonParseException | IllegalStateException e) {
            root = null;
        }
        if (root == null) return result(status == 200 ? INVALID_RESPONSE : status);
        if (status != 200) {
            String error = clean(string(root.get("error")));
            if (error == null) return result(status);
            if (error.codePointCount(0, error.length()) > MAX_ERROR_CODE_POINTS) {
                error = trimTrailingWhitespace(error.substring(0, error.offsetByCodePoints(0, MAX_ERROR_CODE_POINTS)));
            }
            return new Result(status, null, error);
        }
        String reply = clean(string(root.get("reply")));
        if (reply == null) {
            JsonElement choices = root.get("choices");
            if (choices != null && choices.isJsonArray() && choices.getAsJsonArray().size() > 0) {
                JsonObject choice = object(choices.getAsJsonArray().get(0));
                JsonObject message = choice == null ? null : object(choice.get("message"));
                reply = message == null ? null : clean(string(message.get("content")));
            }
        }
        return reply == null ? result(INVALID_RESPONSE) : new Result(200, reply, null);
    }

    private static Result result(int status) {
        return new Result(status, null, null);
    }

    private static JsonObject object(JsonElement value) {
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return null;
        return value.getAsString();
    }

    static String clean(String value) {
        if (value == null) return null;
        Matcher tags = THINK_TAG.matcher(value);
        StringBuilder visible = new StringBuilder(value.length());
        int offset = 0;
        int depth = 0;
        while (tags.find()) {
            if (depth == 0) visible.append(value, offset, tags.start());
            if (tags.group(1).isEmpty()) depth++;
            else if (depth > 0) depth--;
            offset = tags.end();
        }
        // An unterminated block often means token truncation. Never render its content.
        if (depth == 0) visible.append(value, offset, value.length());
        int first = 0;
        int last = visible.length();
        while (first < last) {
            int cp = Character.codePointAt(visible, first);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            first += Character.charCount(cp);
        }
        while (last > first) {
            int cp = Character.codePointBefore(visible, last);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            last -= Character.charCount(cp);
        }
        return first == last ? null : visible.substring(first, last);
    }

    private static String trimTrailingWhitespace(String value) {
        int last = value.length();
        while (last > 0) {
            int cp = Character.codePointBefore(value, last);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            last -= Character.charCount(cp);
        }
        return last == value.length() ? value : value.substring(0, last);
    }
}

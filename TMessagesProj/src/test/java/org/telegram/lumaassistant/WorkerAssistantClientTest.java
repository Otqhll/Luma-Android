package org.telegram.lumaassistant;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class WorkerAssistantClientTest {
    @Test public void settingsCallSendsOnlyTrustedSystemCatalogAndCurrentRequest() throws Exception {
        FakeConnection mock = fake(200, "{\"reply\":\"{}\"}");
        String text = "Сделай настройки прозрачными";
        WorkerAssistantClient.Call call = new WorkerAssistantClient.Call(42,
                WorkerAssistantClient.settingsRequest(text), () -> mock, 28_000);
        assertEquals(200, call.execute().status());
        JsonArray messages = JsonParser.parseString(mock.output.toString("UTF-8"))
                .getAsJsonObject().getAsJsonArray("messages");
        assertEquals(2, messages.size());
        JsonObject instruction = messages.get(0).getAsJsonObject();
        assertEquals("system", instruction.get("role").getAsString());
        assertEquals(AssistantSettingsProposal.SYSTEM_PROMPT, instruction.get("content").getAsString());
        assertEquals("user", messages.get(1).getAsJsonObject().get("role").getAsString());
        assertEquals(text, messages.get(1).getAsJsonObject().get("content").getAsString());
    }

    @Test public void ownerBearerStaysInHeaderAndRedirectIsNeverFollowed() throws Exception {
        String token = "A".repeat(43);
        FakeConnection worker = new FakeConnection(new URL(WorkerAssistantClient.ENDPOINT), 302, "");
        WorkerAssistantClient.Call call = new WorkerAssistantClient.Call(42, List.of(), () -> worker, 28_000, () -> token);
        assertEquals(302, call.execute().status());
        assertEquals("Bearer " + token, worker.getRequestProperty("Authorization"));
        assertFalse(worker.getInstanceFollowRedirects());
        assertFalse(worker.output.toString("UTF-8").contains(token));
    }

    @Test public void ownerBearerNeverReachesAnotherUrlOrAnAnonymousRequest() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        WorkerAssistantClient.BearerSource source = () -> {
            loads.incrementAndGet();
            return "A".repeat(43);
        };
        FakeConnection anotherPath = new FakeConnection(new URL(WorkerAssistantClient.ENDPOINT + "other"), 200, "{\"reply\":\"ok\"}");
        new WorkerAssistantClient.Call(42, List.of(), () -> anotherPath, 28_000, source).execute();
        assertNull(anotherPath.getRequestProperty("Authorization"));
        FakeConnection anonymous = new FakeConnection(new URL(WorkerAssistantClient.ENDPOINT), 200, "{\"reply\":\"ok\"}");
        new WorkerAssistantClient.Call(0, List.of(), () -> anonymous, 28_000, source).execute();
        assertNull(anonymous.getRequestProperty("Authorization"));
        assertEquals(0, loads.get());
    }

    @Test public void missingOrMalformedOwnerBearerLeavesRegularRequestIntact() throws Exception {
        for (String token : new String[]{null, "wrong", "A".repeat(42) + "+"}) {
            FakeConnection worker = new FakeConnection(new URL(WorkerAssistantClient.ENDPOINT), 200, "{\"reply\":\"ok\"}");
            WorkerAssistantClient.Call call = new WorkerAssistantClient.Call(42, List.of(), () -> worker, 28_000, () -> token);
            assertEquals(200, call.execute().status());
            assertNull(worker.getRequestProperty("Authorization"));
        }
    }

    @Test
    public void postsCurrentIdAndLatestSixMessagesUsingJson() throws Exception {
        List<WorkerAssistantClient.Message> history = new ArrayList<>();
        String prompt = "Кавычки \"тест\"\nновая строка 😀";
        for (int i = 0; i < 7; i++) {
            history.add(new WorkerAssistantClient.Message(i % 2 == 0 ? "user" : "assistant",
                    i == 6 ? prompt : "Message " + i));
        }
        FakeConnection mock = fake(200, "{\"reply\":\"ответ\"}");
        WorkerAssistantClient.Call call = new WorkerAssistantClient.Call(9_000_000_123L, history, () -> mock, 28_000);
        history.clear(); // The call took its own bounded snapshot.
        WorkerAssistantClient.Result result = call.execute();
        assertEquals(200, result.status());
        assertEquals("ответ", result.reply());
        JsonObject payload = JsonParser.parseString(mock.output.toString("UTF-8")).getAsJsonObject();
        assertTrue(payload.get("user_id").getAsJsonPrimitive().isString());
        assertEquals("9000000123", payload.get("user_id").getAsString());
        assertEquals(512, payload.get("max_tokens").getAsInt());
        JsonArray messages = payload.getAsJsonArray("messages");
        assertEquals(6, messages.size());
        assertEquals("assistant", messages.get(0).getAsJsonObject().get("role").getAsString());
        assertEquals("Message 1", messages.get(0).getAsJsonObject().get("content").getAsString());
        assertEquals(prompt, messages.get(5).getAsJsonObject().get("content").getAsString());
        assertEquals("POST", mock.getRequestMethod());
        assertEquals("application/json", mock.getRequestProperty("Content-Type"));
        assertFalse(mock.getInstanceFollowRedirects());
        assertTrue(mock.getConnectTimeout() > 0 && mock.getConnectTimeout() <= 28_000);
        assertTrue(mock.getReadTimeout() > 0 && mock.getReadTimeout() <= 28_000);
        assertTrue(mock.disconnected);
    }

    @Test
    public void unavailableIdSerializesAsEmptyStringAndInvalidRolesAreOmitted() {
        String body = WorkerAssistantClient.encode(0, List.of(
                new WorkerAssistantClient.Message("system", "omitted"),
                new WorkerAssistantClient.Message("user", "kept")));
        JsonObject request = JsonParser.parseString(body).getAsJsonObject();
        assertEquals("", request.get("user_id").getAsString());
        assertEquals(1, request.getAsJsonArray("messages").size());
    }

    @Test
    public void prefersVisibleReplyAndFallsBackOnlyWhenMissingOrEmpty() {
        String choices = "\"choices\":[{\"message\":{\"content\":\" <THINK>internal</think> запасной \"}}]";
        assertEquals("первый", WorkerAssistantClient.decode(200,
                "{\"reply\":\"первый\"," + choices + "}").reply());
        assertEquals("запасной", WorkerAssistantClient.decode(200, "{" + choices + "}").reply());
        assertEquals("запасной", WorkerAssistantClient.decode(200,
                "{\"reply\":\" <think>private</think> \"," + choices + "}").reply());
    }

    @Test
    public void stripsMultilineMixedCaseNestedAndUnterminatedThinkBlocks() {
        String raw = "  До <think>старт\n<THINK>вложено</think>ещё</THINK >После <Think>обрезано";
        assertEquals("До После", WorkerAssistantClient.clean(raw));
        assertNull(WorkerAssistantClient.clean("\u00a0<THINK>hidden\n more</think>\u2003"));
    }

    @Test
    public void malformedOrEmptySuccessIsNeverShown() {
        int invalid = WorkerAssistantClient.INVALID_RESPONSE;
        assertEquals(invalid, WorkerAssistantClient.decode(200, "<html>oops</html>").status());
        assertEquals(invalid, WorkerAssistantClient.decode(200, "{\"reply\":42}").status());
        assertEquals(invalid, WorkerAssistantClient.decode(200, "{\"choices\":[false]}").status());
        assertEquals(invalid, WorkerAssistantClient.decode(200, "{\"reply\":\"  \"}").status());
    }

    @Test
    public void readsPlainServerErrorAndHandlesUnknownOrMalformedStatuses() throws Exception {
        for (int status : new int[]{400, 429, 500, 502}) {
            WorkerAssistantClient.Result result = call(fake(status, "{\"error\":\"  Лимит исчерпан  \"}")).execute();
            assertEquals(status, result.status());
            assertEquals("Лимит исчерпан", result.error());
            assertNull(result.reply());
        }
        assertNull(call(fake(502, "not json")).execute().error());
        FakeConnection redirect = fake(302, "{\"reply\":\"must not read\"}");
        assertEquals(302, call(redirect).execute().status());
        assertFalse(redirect.getInstanceFollowRedirects());
    }

    @Test
    public void boundsUndeclaredResponseSize() throws Exception {
        assertEquals(WorkerAssistantClient.INVALID_RESPONSE, call(fake(200, "x".repeat(65_537))).execute().status());
        assertEquals(429, call(fake(429, "x".repeat(65_537))).execute().status());
        assertNull(call(fake(429, "x".repeat(65_537))).execute().error());
    }

    @Test
    public void connectionFailureAndSocketTimeoutHaveDistinctStatuses() throws Exception {
        FakeConnection network = fake(200, "");
        network.failure = new IOException("private connection detail");
        assertEquals(WorkerAssistantClient.NETWORK_ERROR, call(network).execute().status());
        FakeConnection timeout = fake(200, "");
        timeout.failure = new SocketTimeoutException("private timeout detail");
        WorkerAssistantClient.Result result = call(timeout).execute();
        assertEquals(WorkerAssistantClient.TIMEOUT, result.status());
        assertNull(result.error());
    }

    @Test
    public void cancellationBeforeExecutionNeverOpensConnection() {
        AtomicInteger opens = new AtomicInteger();
        WorkerAssistantClient.Call call = new WorkerAssistantClient.Call(10, List.of(), () -> {
            opens.incrementAndGet();
            throw new IOException("unexpected");
        }, 28_000);
        call.cancel();
        assertEquals(WorkerAssistantClient.CANCELED, call.execute().status());
        assertEquals(0, opens.get());
    }

    @Test
    public void wholeCallDeadlineDisconnectsBlockedTransport() throws Exception {
        FakeConnection mock = fake(200, "{\"reply\":\"too late\"}");
        mock.block = new CountDownLatch(1);
        WorkerAssistantClient.Call call = new WorkerAssistantClient.Call(10, List.of(), () -> mock, 60);
        assertEquals(WorkerAssistantClient.TIMEOUT, call.execute().status());
        assertTrue(mock.disconnected);
    }

    @Test
    public void decodeHandlesNullAndEmptyBodiesWithoutThrowing() {
        assertEquals(WorkerAssistantClient.INVALID_RESPONSE, WorkerAssistantClient.decode(200, null).status());
        assertEquals(WorkerAssistantClient.INVALID_RESPONSE, WorkerAssistantClient.decode(200, "").status());
        WorkerAssistantClient.Result serverErr = WorkerAssistantClient.decode(500, null);
        assertEquals(500, serverErr.status());
        assertNull(serverErr.error());
        WorkerAssistantClient.Result rateLimit = WorkerAssistantClient.decode(429, "");
        assertEquals(429, rateLimit.status());
        assertNull(rateLimit.error());
    }

    @Test
    public void errorMessageTruncatesAtCodePointBoundaryWithoutTrailingWhitespace() {
        String boundaryEmoji = "a".repeat(511) + "😀extra";
        String truncatedEmoji = WorkerAssistantClient.decode(429, "{\"error\":\"" + boundaryEmoji + "\"}").error();
        assertEquals("a".repeat(511) + "😀", truncatedEmoji);

        String trailingSpace = "a".repeat(511) + " 😀";
        String trimmedError = WorkerAssistantClient.decode(429, "{\"error\":\"" + trailingSpace + "\"}").error();
        assertEquals("a".repeat(511), trimmedError);
    }

    @Test
    public void rejectsOversizedDeclaredContentLengthHeaderBeyondIntRange() throws Exception {
        FakeConnection oversized200 = new FakeConnection(new URL("https://example.invalid/"), 200, "{\"reply\":\"ok\"}") {
            @Override public int getContentLength() { return -1; }
            @Override public String getHeaderField(String name) {
                return "Content-Length".equalsIgnoreCase(name) ? "3000000000" : null;
            }
            @Override public InputStream getInputStream() {
                throw new AssertionError("Should not open stream when Content-Length exceeds limit");
            }
        };
        assertEquals(WorkerAssistantClient.INVALID_RESPONSE, call(oversized200).execute().status());

        FakeConnection oversized429 = new FakeConnection(new URL("https://example.invalid/"), 429, "{\"error\":\"slow\"}") {
            @Override public int getContentLength() { return -1; }
            @Override public String getHeaderField(String name) {
                return "Content-Length".equalsIgnoreCase(name) ? "999999999999999999999" : null;
            }
            @Override public InputStream getErrorStream() {
                throw new AssertionError("Should not open error stream when Content-Length exceeds limit");
            }
        };
        WorkerAssistantClient.Result errResult = call(oversized429).execute();
        assertEquals(429, errResult.status());
        assertNull(errResult.error());

        String prefix = "{\"reply\":\"";
        String exactBody = prefix + "a".repeat(65_536 - prefix.length() - 2) + "\"}";
        assertEquals(65_536, exactBody.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(200, call(fake(200, exactBody)).execute().status());
    }

    @Test
    public void nullConnectionUrlNeverAttachesBearerAndCancelDuringOpenClosesConnection() throws Exception {
        FakeConnection nullUrl = new FakeConnection(null, 200, "{\"reply\":\"ok\"}");
        assertEquals(200, new WorkerAssistantClient.Call(42, List.of(), () -> nullUrl, 28_000, () -> "A".repeat(43)).execute().status());
        assertNull(nullUrl.getRequestProperty("Authorization"));

        FakeConnection opened = new FakeConnection(new URL("https://example.invalid/"), 200, "{\"reply\":\"ok\"}") {
            @Override public OutputStream getOutputStream() {
                throw new AssertionError("Should not write after cancel");
            }
            @Override public int getResponseCode() {
                throw new AssertionError("Should not read after cancel");
            }
        };
        WorkerAssistantClient.Call[] holder = new WorkerAssistantClient.Call[1];
        WorkerAssistantClient.Call canceled = new WorkerAssistantClient.Call(42, List.of(), () -> {
            holder[0].cancel();
            return opened;
        }, 28_000);
        holder[0] = canceled;
        assertEquals(WorkerAssistantClient.CANCELED, canceled.execute().status());
        assertTrue(opened.disconnected);
    }

    private static WorkerAssistantClient.Call call(FakeConnection mock) {
        return new WorkerAssistantClient.Call(10, List.of(), () -> mock, 28_000);
    }

    private static FakeConnection fake(int status, String body) throws Exception {
        return new FakeConnection(new URL("https://example.invalid/"), status, body);
    }

    private static class FakeConnection extends HttpURLConnection {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final byte[] body;
        final int status;
        volatile boolean disconnected;
        IOException failure;
        CountDownLatch block;

        FakeConnection(URL url, int status, String body) {
            super(url);
            this.status = status;
            this.body = body.getBytes(StandardCharsets.UTF_8);
        }

        @Override public OutputStream getOutputStream() { return output; }

        @Override public int getResponseCode() throws IOException {
            if (failure != null) throw failure;
            if (block != null) {
                try {
                    if (!block.await(2, TimeUnit.SECONDS)) throw new IOException("test abort not delivered");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException(interrupted);
                }
            }
            return status;
        }

        @Override public InputStream getInputStream() { return new ByteArrayInputStream(body); }
        @Override public InputStream getErrorStream() { return new ByteArrayInputStream(body); }

        @Override public void disconnect() {
            disconnected = true;
            if (block != null) block.countDown();
        }

        @Override public boolean usingProxy() { return false; }
        @Override public void connect() {}
    }
}

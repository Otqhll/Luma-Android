package org.telegram.lumaassistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ModelStoreTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void restrictsRedirectsToKnownHttpsModelHosts() throws Exception {
        for (ModelSpec spec : ModelSpec.values()) assertTrue(ModelStore.allowedSource(new URL(spec.url)));
        assertTrue(ModelStore.allowedSource(new URL("https://us.aws.cdn.hf.co/model")));
        assertTrue(ModelStore.allowedSource(new URL("https://cas-bridge.xethub.hf.co/path")));
        assertFalse(ModelStore.allowedSource(new URL("http://huggingface.co/model")));
        assertFalse(ModelStore.allowedSource(new URL("https://huggingface.co.example.net/model")));
        assertFalse(ModelStore.allowedSource(new URL("https://allowed@huggingface.co/model")));
        assertFalse(ModelStore.allowedSource(new URL("https://huggingface.co:8443/model")));
        assertFalse(ModelStore.allowedSource(new URL("https://hf.co/model")));
    }

    @Test public void acceptsOnlyPinnedSizeAndSha256AndCanCancel() throws Exception {
        byte[] source = "public model fixture".getBytes(StandardCharsets.UTF_8);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(source);
        ArrayList<Integer> progress = new ArrayList<>();
        File temp = temporary.newFile();
        ModelStore.copyVerified(new ByteArrayInputStream(source), temp, source.length, digest,
                () -> false, progress::add, System.nanoTime());
        assertArrayEquals(source, Files.readAllBytes(temp.toPath()));
        assertEquals(99, (int) progress.get(progress.size() - 1));

        byte[] wrong = digest.clone();
        wrong[0] ^= 0x10;
        expectFailure(ModelStore.Problem.INTEGRITY, source, source.length, wrong, false);
        expectFailure(ModelStore.Problem.INTEGRITY, source, source.length - 1, digest, false);
        expectFailure(ModelStore.Problem.INTEGRITY, Arrays.copyOf(source, source.length - 1), source.length, digest, false);
        expectFailure(ModelStore.Problem.INTEGRITY, source, ModelSpec.MAX_BYTES + 1, digest, false);
        expectFailure(ModelStore.Problem.CANCELED, source, source.length, digest, true);
    }

    @Test public void deletionOnlyRemovesModelFilesAndColdOpenRejectsAnUnverifiedFile() throws Exception {
        File root = temporary.newFolder();
        ModelStore store = new ModelStore(root);
        File model = store.modelFile();
        assertTrue(model.getParentFile().mkdir());
        Files.write(model.toPath(), new byte[] {1, 2, 3});
        File partial = new File(model.getParent(), ".model-canceled.part");
        Files.write(partial.toPath(), new byte[] {4});
        File unrelated = new File(model.getParent(), "unrelated");
        Files.write(unrelated.toPath(), new byte[] {5});
        try (ModelStore.ModelUse ignored = store.openVerifiedModel(ModelSpec.LITE, () -> false)) {
            fail("Invalid-size fixture must never be loaded");
        } catch (ModelStore.Failure error) {
            assertEquals(ModelStore.Problem.INTEGRITY, error.problem);
        }
        store.delete(store.snapshotForReplacement());
        assertFalse(model.exists());
        assertFalse(partial.exists());
        assertTrue(unrelated.isFile());
    }

    @Test public void noReplacementWithoutConsentOrWithChangedSlot() throws Exception {
        File root = temporary.newFolder();
        ModelStore store = new ModelStore(root);
        File file = store.modelFile();
        assertTrue(file.getParentFile().mkdir());
        ModelStore.Replacement fresh = store.snapshotForReplacement();
        Files.write(file.toPath(), new byte[] {1, 2, 3});
        ModelStore.Replacement present = store.snapshotForReplacement();
        assertTrue(present.hasFile());
        try {
            store.download(ModelSpec.FLAGSHIP, fresh, true, new ModelDownloadGate(), ignored -> {});
            fail("Stale consent must not start a download");
        } catch (ModelStore.Failure error) {
            assertEquals(ModelStore.Problem.REPLACEMENT_CHANGED, error.problem);
        }
        try {
            store.download(ModelSpec.FLAGSHIP, present, false, new ModelDownloadGate(), ignored -> {});
            fail("Existing files cannot be replaced without affirmative consent");
        } catch (ModelStore.Failure error) {
            assertEquals(ModelStore.Problem.REPLACEMENT_CHANGED, error.problem);
        }
        ModelDownloadGate canceled = new ModelDownloadGate();
        assertTrue(canceled.cancel());
        try {
            store.download(ModelSpec.FLAGSHIP, present, true, canceled, ignored -> {});
            fail("Canceled replacement must preserve installed slot");
        } catch (ModelStore.Failure error) {
            assertEquals(ModelStore.Problem.CANCELED, error.problem);
        }
        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(file.toPath()));
        try {
            store.delete(fresh);
            fail("Stale removal must preserve installed slot");
        } catch (ModelStore.Failure error) {
            assertEquals(ModelStore.Problem.REPLACEMENT_CHANGED, error.problem);
        }
        assertTrue(file.isFile());
    }

    @Test public void catalogUsesUniqueBoundedSizesAndKnownProfiles() {
        for (ModelSpec spec : ModelSpec.values()) {
            assertTrue(spec.bytes > 0 && spec.bytes <= ModelSpec.MAX_BYTES);
            assertEquals(32, ModelStore.hex(spec.sha256).length);
            assertEquals(spec, ModelSpec.candidateForBytes(spec.bytes));
            assertTrue(spec.contextTokens > spec.promptTokens);
            assertTrue(spec.promptChars <= ModelSpec.MAX_PROMPT_CHARS);
        }
        assertNull(ModelSpec.candidateForBytes(0));
        assertEquals(546_660_344L, ModelSpec.LITE.bytes);
        assertEquals(1280, ModelSpec.FLAGSHIP.contextTokens);
        assertEquals(4096, ModelSpec.ULTRA.contextTokens);
        assertEquals(90, ModelSpec.LITE.watchdogSeconds);
        assertEquals(120, ModelSpec.FLAGSHIP.watchdogSeconds);
        assertEquals(180, ModelSpec.ULTRA.watchdogSeconds);
    }

    private void expectFailure(ModelStore.Problem wanted, byte[] input, long size, byte[] sha, boolean canceled) throws Exception {
        try {
            ModelStore.copyVerified(new ByteArrayInputStream(input), temporary.newFile(), size, sha,
                    () -> canceled, progress -> {}, System.nanoTime());
            fail("Expected " + wanted);
        } catch (ModelStore.Failure error) {
            assertEquals(wanted, error.problem);
        }
    }
}

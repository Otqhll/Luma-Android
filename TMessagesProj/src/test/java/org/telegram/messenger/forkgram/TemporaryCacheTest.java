package org.telegram.messenger.forkgram;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

public class TemporaryCacheTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void countsUniqueRootsAndPreservesDrafts() throws Exception {
        File internal = temp.newFolder("internal");
        File external = temp.newFolder("external");
        Path media = Files.write(internal.toPath().resolve("frame.tmp"), new byte[11]);
        Path nested = Files.createDirectory(external.toPath().resolve("nested"));
        Path image = Files.write(nested.resolve("cached.jpg"), new byte[21]);
        Path marker = Files.createFile(nested.resolve(".nomedia"));
        Path drafts = Files.createDirectory(nested.resolve("drafts"));
        Path draft = Files.write(drafts.resolve("unsent.jpg"), new byte[37]);

        TemporaryCache cache = new TemporaryCache(internal, external, null, internal, new File(""));
        assertEquals(32, cache.size());
        assertTrue(Files.exists(media));
        assertEquals(32, cache.clear());
        assertFalse(Files.exists(media));
        assertFalse(Files.exists(image));
        assertTrue(Files.exists(marker));
        assertEquals(37, Files.size(draft));
        assertEquals(0, cache.size());
        assertEquals(0, cache.clear());
    }

    @Test
    public void doesNotFollowLinkedRootsFilesOrDirectories() throws Exception {
        File internal = temp.newFolder("cache");
        File outside = temp.newFolder("private");
        Path file = Files.write(outside.toPath().resolve("private.txt"), new byte[55]);
        Path link = Files.createSymbolicLink(internal.toPath().resolve("outside"), outside.toPath());
        Files.createSymbolicLink(internal.toPath().resolve("other"), file);
        Files.createSymbolicLink(internal.toPath().resolve("loop"), internal.toPath());

        TemporaryCache cache = new TemporaryCache(internal, link.toFile());
        assertEquals(0, cache.size());
        assertEquals(0, cache.clear());
        assertEquals(55, Files.size(file));
        assertTrue(Files.isSymbolicLink(link));
    }

    @Test
    public void nullCandidatesAndNestedRootsAreSafeWithoutDoubleCounting() throws Exception {
        TemporaryCache empty = new TemporaryCache((File[]) null);
        assertEquals(0, empty.size());
        assertEquals(0, empty.clear());

        File parent = temp.newFolder("root");
        File sibling = temp.newFolder("root2");
        File child = Files.createDirectory(parent.toPath().resolve("nested")).toFile();
        Files.write(parent.toPath().resolve("a.tmp"), new byte[10]);
        Files.write(child.toPath().resolve("b.tmp"), new byte[20]);
        Files.write(sibling.toPath().resolve("c.tmp"), new byte[30]);

        TemporaryCache parentFirst = new TemporaryCache(parent, child, sibling);
        assertEquals(60, parentFirst.size());

        TemporaryCache childFirst = new TemporaryCache(child, parent, sibling);
        assertEquals(60, childFirst.size());
        assertEquals(60, childFirst.clear());
        assertEquals(0, parentFirst.size());
    }
}

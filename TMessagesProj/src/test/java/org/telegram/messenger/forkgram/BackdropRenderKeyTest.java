package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.*;

public class BackdropRenderKeyTest {
    @Test public void everythingThatChangesThePixelsInvalidatesTheKey() {
        BackdropRenderKey k = new BackdropRenderKey(2, 17, 3, 5, true, 384, 768);
        assertTrue(BackdropRenderKey.matches(k, 2, 17, 3, 5, true, 384, 768));
        assertFalse(BackdropRenderKey.matches(null, 2, 17, 3, 5, true, 384, 768));
        assertFalse(BackdropRenderKey.matches(k, 1, 17, 3, 5, true, 384, 768));
        assertFalse(BackdropRenderKey.matches(k, 2, 18, 3, 5, true, 384, 768));
        assertFalse(BackdropRenderKey.matches(k, 2, 17, 2, 5, true, 384, 768));
        assertFalse(BackdropRenderKey.matches(k, 2, 17, 3, 4, true, 384, 768));
        assertFalse(BackdropRenderKey.matches(k, 2, 17, 3, 5, false, 384, 768));
        assertFalse(BackdropRenderKey.matches(k, 2, 17, 3, 5, true, 385, 768));
        assertFalse(BackdropRenderKey.matches(k, 2, 17, 3, 5, true, 384, 766));
    }

    @Test public void sameInputsStillIdentifyDifferentWorkerJobs() {
        BackdropRenderKey firstA = new BackdropRenderKey(2, 17, 3, 5, true, 384, 768);
        BackdropRenderKey laterA = new BackdropRenderKey(2, 17, 3, 5, true, 384, 768);
        assertNotSame(firstA, laterA);
        assertTrue(BackdropRenderKey.matches(laterA, 2, 17, 3, 5, true, 384, 768));
    }

    @Test public void transitionCanBorrowResizedFramesButNeverTheOldMaterial() {
        BackdropRenderKey old = new BackdropRenderKey(2, 17, 3, 5, true, 384, 768);
        assertTrue(BackdropRenderKey.sameAppearance(old, 2, 17, 3, 5, true));
        assertFalse(BackdropRenderKey.matches(old, 2, 17, 3, 5, true, 400, 800));
        assertFalse(BackdropRenderKey.sameAppearance(old, 2, 17, 3, 0, true));
        assertFalse(BackdropRenderKey.sameAppearance(old, 2, 17, 0, 5, true));
        assertFalse(BackdropRenderKey.sameAppearance(old, 1, 17, 3, 5, true));
        assertFalse(BackdropRenderKey.sameAppearance(old, 2, 18, 3, 5, true));
    }
}

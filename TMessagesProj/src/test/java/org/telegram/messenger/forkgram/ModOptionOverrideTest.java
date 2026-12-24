package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.*;

public class ModOptionOverrideTest {
    private static final class Memory implements ModOptionOverride.Store {
        Boolean value;
        public Boolean read() { return value; }
        public void write(Boolean next) { value = next; }
    }

    @Test public void absentOptionsAreNotPresented() {
        assertNull(new ModOptionOverride(new Memory()).saved());
    }
    @Test public void resetOnlyTheReviewedValueIncludingExplicitFalse() {
        for (boolean old : new boolean[]{true, false}) {
            Memory mem = new Memory(); ModOptionOverride opt = new ModOptionOverride(mem);
            opt.set(old);
            ModOptionOverride.Saved reviewed = opt.saved();
            assertEquals(old, reviewed.value);
            ModOptionOverride.Undo undo = reviewed.reset();
            assertNull(mem.value);
            assertNull(opt.saved());
            assertNull(reviewed.reset());
            assertTrue(undo.restore());
            assertEquals(Boolean.valueOf(old), mem.value);
            assertFalse(undo.restore());
        }
    }
    @Test public void staleSameValueAfterOffOnCannotReset() {
        Memory mem = new Memory(); ModOptionOverride opt = new ModOptionOverride(mem);
        opt.set(true);
        ModOptionOverride.Saved saved = opt.saved();
        opt.set(false);opt.set(true);
        assertNull(saved.reset());
        assertTrue(mem.value);
    }
    @Test public void undoCannotOverwriteNewerChoiceOrCategoryReset() {
        Memory mem = new Memory(); ModOptionOverride opt = new ModOptionOverride(mem);
        opt.set(false);ModOptionOverride.Undo first = opt.saved().reset();
        opt.set(true);assertFalse(first.restore());assertTrue(mem.value);
        ModOptionOverride.Undo second = opt.saved().reset();
        opt.invalidate();assertFalse(second.restore());assertNull(mem.value);
    }
    @Test public void undoDoesNotReplaceNewUnrecognizedData() {
        final boolean[] unknown = {false};
        ModOptionOverride opt = new ModOptionOverride(new ModOptionOverride.Store() {
            Boolean value = true;
            public Boolean read() { return value; }
            public boolean hasValue() { return unknown[0] || value != null; }
            public void write(Boolean v) { value = v; }
        });
        ModOptionOverride.Undo undo = opt.saved().reset();
        unknown[0] = true;
        assertFalse(undo.restore());
    }
    @Test public void directChangesAreNotOverwritten() {
        Memory mem = new Memory(); ModOptionOverride opt = new ModOptionOverride(mem);
        opt.set(true);ModOptionOverride.Saved saved = opt.saved();
        mem.value = false;assertNull(saved.reset());
        ModOptionOverride.Undo undo = opt.saved().reset();mem.value = true;assertFalse(undo.restore());
        assertTrue(mem.value);
    }

    @Test public void invalidateBlocksPendingSavedResetAndConcurrentSecondSavedFails() {
        Memory mem = new Memory();
        ModOptionOverride opt = new ModOptionOverride(mem);
        opt.set(true);
        ModOptionOverride.Saved pending = opt.saved();
        opt.invalidate();
        assertNull(pending.reset());
        assertEquals(Boolean.TRUE, mem.value);

        ModOptionOverride.Saved first = opt.saved();
        ModOptionOverride.Saved second = opt.saved();
        ModOptionOverride.Undo undo = first.reset();
        assertNotNull(undo);
        assertNull(second.reset());
        assertTrue(undo.restore());
        assertNull(second.reset());
        assertEquals(Boolean.TRUE, mem.value);
    }

    @Test(expected = NullPointerException.class)
    public void nullStoreIsRejectedImmediately() {
        new ModOptionOverride(null);
    }
}

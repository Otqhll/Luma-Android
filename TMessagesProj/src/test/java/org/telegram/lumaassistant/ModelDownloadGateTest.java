package org.telegram.lumaassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class ModelDownloadGateTest {
    @Test public void stopBeforeCommitPreventsInstall() {
        ModelDownloadGate gate = new ModelDownloadGate();
        assertTrue(gate.isActive());
        assertTrue(gate.cancel());
        assertTrue(gate.isCanceled());
        assertFalse(gate.isCommitting());
        assertFalse(gate.beginCommit());
        assertFalse(gate.cancel());
    }

    @Test public void committedInstallCannotBeReportedAsCanceled() {
        ModelDownloadGate gate = new ModelDownloadGate();
        assertTrue(gate.beginCommit());
        assertTrue(gate.isCommitting());
        assertFalse(gate.cancel());
        assertFalse(gate.isCanceled());
        assertFalse(gate.beginCommit());
    }
    @Test public void cancelAbortsTheActiveTransportOnce() {
        ModelDownloadGate gate = new ModelDownloadGate();
        AtomicInteger disconnects = new AtomicInteger();
        gate.setAbortAction(disconnects::incrementAndGet);
        assertTrue(gate.cancel());
        assertFalse(gate.cancel());
        assertEquals(1, disconnects.get());
    }

    @Test public void lateTransportRegistrationStillAbortsAfterCancellation() {
        ModelDownloadGate gate = new ModelDownloadGate();
        AtomicInteger disconnects = new AtomicInteger();
        assertTrue(gate.cancel());
        gate.setAbortAction(disconnects::incrementAndGet);
        assertEquals(1, disconnects.get());
    }

    @Test public void committedAndClearedTransportsAreNotAborted() {
        AtomicInteger disconnects = new AtomicInteger();
        ModelDownloadGate committed = new ModelDownloadGate();
        committed.setAbortAction(disconnects::incrementAndGet);
        assertTrue(committed.beginCommit());
        assertFalse(committed.cancel());
        ModelDownloadGate cleared = new ModelDownloadGate();
        cleared.setAbortAction(disconnects::incrementAndGet);
        cleared.clearAbortAction();
        assertTrue(cleared.cancel());
        assertEquals(0, disconnects.get());
    }
}

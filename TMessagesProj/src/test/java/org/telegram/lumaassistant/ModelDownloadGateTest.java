package org.telegram.lumaassistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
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
}

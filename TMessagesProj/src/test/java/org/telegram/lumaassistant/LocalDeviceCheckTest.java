package org.telegram.lumaassistant;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class LocalDeviceCheckTest {
    private static final long MIB = 1024L * 1024;
    private static final long TOTAL = 5 * 1024 * MIB;
    private static final long FREE = 1800 * MIB;

    @Test public void initialCheckIsNotABackgroundMemoryTest() {
        assertEquals(LocalDeviceCheck.Memory.UNKNOWN, LocalDeviceCheck.memory(false, 0, false, 0, false, ModelSpec.LITE));
        assertEquals(LocalDeviceCheck.Memory.TOTAL, LocalDeviceCheck.memory(true, TOTAL - 1, false, FREE, false, ModelSpec.LITE));
        assertEquals(LocalDeviceCheck.Memory.READY, LocalDeviceCheck.memory(true, TOTAL, true, 0, false, ModelSpec.LITE));
    }

    @Test public void eachProfileRequiresItsOwnFreeAndPhysicalRam() {
        long sevenGib = 7L * 1024 * MIB;
        long tallFree = 3200L * MIB;
        assertEquals(LocalDeviceCheck.Memory.TOTAL, LocalDeviceCheck.memory(true, sevenGib, false, tallFree, true, ModelSpec.ULTRA));
        assertEquals(LocalDeviceCheck.Memory.READY, LocalDeviceCheck.memory(true, sevenGib, false, 2800L * MIB, true, ModelSpec.FLAGSHIP));
        assertEquals(LocalDeviceCheck.Memory.AVAILABLE, LocalDeviceCheck.memory(true, sevenGib, false, 2800L * MIB - 1, true, ModelSpec.FLAGSHIP));
        assertEquals(LocalDeviceCheck.Memory.READY, LocalDeviceCheck.memory(true, 8L * 1024 * MIB, false, tallFree, true, ModelSpec.ULTRA));
    }

    @Test public void startingDistinguishesThresholdFromAndroidPressure() {
        assertEquals(LocalDeviceCheck.Memory.READY, LocalDeviceCheck.memory(true, TOTAL, false, FREE, true, ModelSpec.LITE));
        assertEquals(LocalDeviceCheck.Memory.AVAILABLE, LocalDeviceCheck.memory(true, TOTAL, false, FREE - 1, true, ModelSpec.LITE));
        assertEquals(LocalDeviceCheck.Memory.AVAILABLE, LocalDeviceCheck.memory(true, TOTAL, true, FREE, true, ModelSpec.LITE));
    }
}

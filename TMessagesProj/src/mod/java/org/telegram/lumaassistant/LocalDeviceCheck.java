package org.telegram.lumaassistant;

/** Stable, deterministic classification. No system identifiers or live process data retained. */
final class LocalDeviceCheck {
    enum Memory { UNKNOWN, TOTAL, AVAILABLE, READY }

    static Memory memory(boolean hasInfo, long total, boolean low, long available, boolean starting, ModelSpec spec) {
        if (!hasInfo) return Memory.UNKNOWN;
        if (total < spec.minTotalRam) return Memory.TOTAL;
        if (starting && (low || available < spec.minFreeRam)) return Memory.AVAILABLE;
        return Memory.READY;
    }

    private LocalDeviceCheck() {}
}

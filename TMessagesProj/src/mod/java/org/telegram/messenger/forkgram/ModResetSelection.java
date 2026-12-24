package org.telegram.messenger.forkgram;

import java.util.BitSet;
import java.util.EnumSet;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** "Select all settings" deliberately excludes saved styles and local identity masking. */
public final class ModResetSelection {
    static final String SLOT = "fork_ui_user_slot_";
    static final String NAME = "fork_ui_slot_name_";
    public static final int SLOT_COUNT = 3;

    public final EnumSet<ModResetGroup> groups = EnumSet.noneOf(ModResetGroup.class);
    public boolean dock, masking;
    private final BitSet slots = new BitSet(SLOT_COUNT);

    /** The review screen must apply only the entries it actually displayed. */
    public ModResetSelection snapshot() {
        ModResetSelection copy = new ModResetSelection();
        copy.groups.addAll(groups);
        copy.slots.or(slots);
        copy.dock = dock;
        copy.masking = masking;
        return copy;
    }

    public boolean isEmpty() {
        return groups.isEmpty() && !dock && !masking && slots.isEmpty();
    }

    public boolean allSettings(EnumSet<ModResetGroup> available, boolean hasDock) {
        return (available == null || groups.containsAll(available)) && (!hasDock || dock);
    }

    public void selectSettings(EnumSet<ModResetGroup> available, boolean hasDock, boolean selected) {
        groups.clear();
        if (selected && available != null) groups.addAll(available);
        dock = selected && hasDock;
    }

    public boolean slot(int index) {
        return index >= 0 && index < SLOT_COUNT && slots.get(index);
    }

    public void toggleSlot(int index) {
        if (index >= 0 && index < SLOT_COUNT) slots.flip(index);
    }

    static boolean hasSlot(int index, Predicate<String> contains) {
        return contains != null && index >= 0 && index < SLOT_COUNT
                && (contains.test(SLOT + index) || contains.test(NAME + index));
    }

    void removeSlots(Consumer<String> remove) {
        if (remove == null) return;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (slot(i)) {
                remove.accept(SLOT + i);
                remove.accept(NAME + i);
            }
        }
    }
}

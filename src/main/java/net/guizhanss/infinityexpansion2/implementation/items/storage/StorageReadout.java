package net.guizhanss.infinityexpansion2.implementation.items.storage;

import org.bukkit.inventory.ItemStack;

/**
 * Read-only, on-demand view. Only the reserve belongs to stored_amount. The output
 * already left that reserve and the input still belongs to the depositor.
 * Never use these figures for persistence, transfer limits or break drops.
 */
public record StorageReadout(long reserve, long capacity, int output, int separateOutput, boolean voidExcess) {
    public static StorageReadout read(StorageCache cache, ItemStack physicalOutput) {
        if (cache.hasBlockedTransfer() || cache.hasUnassignedItems()) return null;

        long reserve = cache.getAmountLong();
        int ready = physicalOutput == null || physicalOutput.getType().isAir()
            ? 0 : Math.max(0, physicalOutput.getAmount());
        // A drained cache can remember a stale template, or have none after reload.
        // Never merge two owners' stacks just because they have the same material.
        boolean separate = ready > 0 && reserve > 0 && !cache.matches(physicalOutput);
        return new StorageReadout(reserve, cache.getLimitLong(), separate ? 0 : ready,
            separate ? ready : 0, cache.getVoidExcess());
    }

    public long total() {
        return reserve + output;
    }

    /** Group nonnegative quantities without allocating a Formatter on every viewed tick. */
    public static String number(long value) {
        String digits = Long.toString(value);
        if (digits.length() <= 3) return digits;
        var text = new StringBuilder(digits.length() + 3);
        for (int i = 0; i < digits.length(); i++) {
            if (i != 0 && (digits.length() - i) % 3 == 0) text.append(',');
            text.append(digits.charAt(i));
        }
        return text.toString();
    }
}

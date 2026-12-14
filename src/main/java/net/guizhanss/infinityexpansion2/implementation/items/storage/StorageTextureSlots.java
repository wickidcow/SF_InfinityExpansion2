package net.guizhanss.infinityexpansion2.implementation.items.storage;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.UnaryOperator;

/** Exact, bounded publication of an owner-prepared metadata-only slot group. */
final class StorageTextureSlots {
    private StorageTextureSlots() {}

    static <T> void commit(
            Map<Integer, T> before, Map<Integer, T> after,
            IntFunction<T> reader, BiConsumer<Integer, T> writer, UnaryOperator<T> copy,
            BooleanSupplier ownsSource, BooleanSupplier authorized, Runnable markDirty) {
        if (before.isEmpty() || before.size() > 3 || !before.keySet().equals(after.keySet())) {
            throw new IllegalArgumentException("Expected the same bounded storage slot selection");
        }
        Map<Integer, T> originals = snapshot(before, copy);
        Map<Integer, T> replacements = snapshot(after, copy);
        Map<Integer, T> expected = new LinkedHashMap<>(originals);
        LinkedHashMap<Integer, T> attempted = new LinkedHashMap<>();
        verify(expected, reader, ownsSource, authorized);
        try {
            for (var entry : replacements.entrySet()) {
                int slot = entry.getKey();
                T next = entry.getValue();
                if (Objects.equals(originals.get(slot), next)) continue;
                verify(expected, reader, ownsSource, authorized);
                // Copy hooks can change an owner or slot. Recheck after detachment.
                T detachedNext = detached(next, copy);
                verify(expected, reader, ownsSource, authorized);
                // Record before dispatch: a setter may commit and then throw.
                attempted.put(slot, next);
                writer.accept(slot, detachedNext);
                expected.put(slot, next);
                verify(expected, reader, ownsSource, authorized);
            }
            if (!attempted.isEmpty()) {
                verify(expected, reader, ownsSource, authorized);
                markDirty.run();
                verify(replacements, reader, ownsSource, authorized);
            }
        } catch (RuntimeException | LinkageError failure) {
            // Revoking authorization prevents further writes, not conditional
            // undo of our own attempted writes on an unchanged owner.
            try {
                boolean restored = true;
                for (var entry : attempted.reversed().entrySet()) {
                    int slot = entry.getKey();
                    if (!ownsSource.getAsBoolean()) {
                        restored = false;
                        break;
                    }
                    T current = reader.apply(slot);
                    if (!ownsSource.getAsBoolean()) {
                        restored = false;
                        break;
                    }
                    T original = originals.get(slot);
                    if (Objects.equals(current, original)) continue;
                    if (!Objects.equals(current, entry.getValue())) {
                        restored = false;
                        continue; // Never overwrite an unrelated replacement.
                    }
                    // Rollback copy hooks can also change owner or insert a foreign value.
                    T detachedOriginal = detached(original, copy);
                    if (!ownsSource.getAsBoolean()) {
                        restored = false;
                        break;
                    }
                    if (!Objects.equals(entry.getValue(), reader.apply(slot))) {
                        restored = false;
                        continue;
                    }
                    if (!ownsSource.getAsBoolean()) {
                        restored = false;
                        break;
                    }
                    writer.accept(slot, detachedOriginal);
                    if (!ownsSource.getAsBoolean()) {
                        restored = false;
                        break;
                    }
                    if (!Objects.equals(original, reader.apply(slot))) restored = false;
                    if (!ownsSource.getAsBoolean()) {
                        restored = false;
                        break;
                    }
                }
                if (!attempted.isEmpty() && ownsSource.getAsBoolean()) {
                    markDirty.run();
                    if (!ownsSource.getAsBoolean()) restored = false;
                }
                if (!restored) throw new IllegalStateException("Storage texture rollback was not verified");
                verify(originals, reader, ownsSource, () -> true);
            } catch (RuntimeException | LinkageError rollback) {
                // A callback can throw the exact same Throwable again; do not
                // replace the primary failure with an illegal self-suppression.
                if (rollback != failure) failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }

    private static <T> Map<Integer, T> snapshot(Map<Integer, T> values, UnaryOperator<T> copy) {
        Map<Integer, T> result = new LinkedHashMap<>();
        values.forEach((slot, value) -> result.put(slot, detached(value, copy)));
        return result;
    }

    private static <T> T detached(T value, UnaryOperator<T> copy) {
        if (value == null) return null;
        T result = copy.apply(value);
        if (!Objects.equals(value, result)) {
            throw new IllegalStateException("Storage texture snapshot changed slot identity");
        }
        return result;
    }

    private static <T> void verify(Map<Integer, T> expected, IntFunction<T> reader,
            BooleanSupplier ownsSource, BooleanSupplier authorized) {
        if (!ownsSource.getAsBoolean() || !authorized.getAsBoolean()) {
            throw new IllegalStateException("Storage texture owner or authorization changed");
        }
        for (var entry : expected.entrySet()) {
            if (!Objects.equals(entry.getValue(), reader.apply(entry.getKey()))) {
                throw new IllegalStateException("Storage texture slot changed: " + entry.getKey());
            }
        }
        // Readbacks themselves can revoke authority while returning matching values.
        if (!ownsSource.getAsBoolean() || !authorized.getAsBoolean()) {
            throw new IllegalStateException("Storage texture owner or authorization changed during readback");
        }
    }
}

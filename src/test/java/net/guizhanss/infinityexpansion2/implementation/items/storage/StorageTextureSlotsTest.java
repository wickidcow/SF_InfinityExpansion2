package net.guizhanss.infinityexpansion2.implementation.items.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Pure slot-transaction failure injection; the native owner pair is a separate required gate. */
class StorageTextureSlotsTest {
    private static Map<Integer, String> slots(String template, String input, String output) {
        var result = new LinkedHashMap<Integer, String>();
        result.put(13, template);
        result.put(10, input);
        result.put(16, output);
        return result;
    }

    @Test
    void occupiedGroupPublishesOnceAndRestoresEveryAttemptedWriteOnFailure() {
        var before = slots("old-template", "old-input", "old-output");
        var after = slots("new-template", "new-input", "new-output");
        for (int fail = 0; fail <= 3; fail++) {
            var live = new LinkedHashMap<>(before);
            var writes = new AtomicInteger();
            var dirty = new AtomicInteger();
            int failAt = fail;
            Runnable run = () -> StorageTextureSlots.commit(before, after, live::get, (slot, value) -> {
                live.put(slot, value);
                if (writes.incrementAndGet() == failAt) throw new IllegalStateException("After write");
            }, value -> value, () -> true, () -> true, dirty::incrementAndGet);
            if (fail == 0) {
                run.run();
                assertEquals(after, live);
                assertEquals(3, writes.get());
            } else {
                assertThrows(IllegalStateException.class, run::run);
                assertEquals(before, live);
                assertEquals(2 * fail, writes.get());
            }
            assertEquals(1, dirty.get());
        }
    }

    @Test
    void neverOverwritesForeignSlotOnRollbackOrInitialConflict() {
        var before = slots("old-template", "old-input", "old-output");
        var after = slots("new-template", "new-input", "new-output");
        var live = new LinkedHashMap<>(before);
        var writes = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                live.put(slot, value);
                if (writes.incrementAndGet() == 2) {
                    live.put(16, "foreign");
                    throw new IllegalStateException("Foreign");
                }
            }, value -> value, () -> true, () -> true, () -> {}));
        assertEquals("old-template", live.get(13));
        assertEquals("old-input", live.get(10));
        assertEquals("foreign", live.get(16));
        int prior = writes.get();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
            }, value -> value, () -> true, () -> true, () -> {}));
        assertEquals(prior, writes.get());
    }

    @Test
    void partialTextureOnlyRestartAndIdempotenceKeepEmptySlotsAndCounts() {
        var live = slots("new-template", null, "old-output");
        var after = slots("new-template", null, "new-output");
        var dirty = new AtomicInteger();
        StorageTextureSlots.commit(new LinkedHashMap<>(live), after, live::get, live::put,
            value -> value, () -> true, () -> true, dirty::incrementAndGet);
        assertEquals(after, live);
        assertEquals(1, dirty.get());
        StorageTextureSlots.commit(after, after, live::get, live::put,
            value -> value, () -> true, () -> true, dirty::incrementAndGet);
        assertEquals(1, dirty.get());
    }

    @Test
    void dirtyCallbackFailureRestoresOriginalGroup() {
        var before = slots("old-template", "old-input", "old-output");
        var after = slots("new-template", "new-input", "new-output");
        var live = new LinkedHashMap<>(before);
        var dirty = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, live::put, value -> value, () -> true, () -> true, () -> {
                if (dirty.incrementAndGet() == 1) throw new IllegalStateException("Dirty");
            }));
        assertEquals(before, live);
        assertEquals(2, dirty.get());
    }

    @Test
    void authorizationWithdrawalDuringSlotWriteRollsBackStillOwnedGroup() {
        var before = slots("old-template", "input", "old-output");
        var after = slots("new-template", "input", "new-output");
        var live = new LinkedHashMap<>(before);
        var active = new AtomicBoolean(true);
        var writes = new AtomicInteger();
        var failure = assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                live.put(slot, value);
                if (writes.incrementAndGet() == 1) active.set(false);
            }, value -> value, () -> true, active::get, () -> {}));
        assertEquals(before, live);
        assertEquals(2, writes.get());
        assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    void authorizationWithdrawalDuringDirtyCallbackRollsBackStillOwnedGroup() {
        var before = slots("old-template", "input", "old-output");
        var after = slots("new-template", "input", "new-output");
        var live = new LinkedHashMap<>(before);
        var active = new AtomicBoolean(true);
        var dirty = new AtomicInteger();
        var failure = assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, live::put, value -> value, () -> true, active::get, () -> {
                if (dirty.incrementAndGet() == 1) active.set(false);
            }));
        assertEquals(before, live);
        assertEquals(2, dirty.get());
        assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    void forwardCopyCallbackCannotOverwriteForeignSlotAfterValidation() {
        var before = slots("old-template", "input", "output");
        var after = slots("new-template", "input", "output");
        var live = new LinkedHashMap<>(before);
        var copies = new AtomicInteger();
        var writes = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
            }, value -> {
                if (copies.incrementAndGet() == 7) live.put(13, "foreign");
                return value;
            }, () -> true, () -> true, () -> {}));
        assertEquals(0, writes.get());
        assertEquals("foreign", live.get(13));
    }

    @Test
    void forwardCopyCallbackRevokingOwnerMustRefuseBeforeSlotWrite() {
        var before = slots("old-template", "input", "output");
        var after = slots("new-template", "input", "output");
        var live = new LinkedHashMap<>(before);
        var owns = new AtomicBoolean(true);
        var copies = new AtomicInteger();
        var writes = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
            }, value -> {
                if (copies.incrementAndGet() == 7) owns.set(false);
                return value;
            }, owns::get, () -> true, () -> {}));
        assertEquals(0, writes.get());
        assertEquals(before, live);
    }

    @Test
    void finalReadbackRevocationCannotReportCommittedGroup() {
        var before = slots("old-template", "input", "output");
        var after = slots("new-template", "input", "output");
        var live = new LinkedHashMap<>(before);
        var owns = new AtomicBoolean(true);
        var dirty = new AtomicBoolean(false);
        var writes = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, slot -> {
                String value = live.get(slot);
                if (dirty.get() && slot == 13) owns.set(false);
                return value;
            }, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
            }, value -> value, owns::get, () -> true, () -> dirty.set(true)));
        assertEquals(1, writes.get());
        // The write is ambiguous after owner revocation: never overwrite it blindly.
        assertEquals("new-template", live.get(13));
    }

    @Test
    void rollbackCopyCallbackCannotOverwriteForeignReplacement() {
        var before = slots("old-template", "input", "output");
        var after = slots("new-template", "input", "output");
        var live = new LinkedHashMap<>(before);
        var copies = new AtomicInteger();
        var writes = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
                if ("new-template".equals(value)) throw new IllegalStateException("after write");
            }, value -> {
                if (copies.incrementAndGet() == 8) live.put(13, "foreign");
                return value;
            }, () -> true, () -> true, () -> {}));
        assertEquals(1, writes.get());
        assertEquals("foreign", live.get(13));
    }

    @Test
    void rollbackRepeatingPrimaryThrowableNeverMasksItWithSelfSuppression() {
        var before = slots("old-template", "input", "output");
        var after = slots("new-template", "input", "output");
        var live = new LinkedHashMap<>(before);
        var same = new IllegalStateException("same instance");
        var writes = new AtomicInteger();
        var observed = assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, live::get, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
                throw same;
            }, value -> value, () -> true, () -> true, () -> {}));
        assertSame(same, observed);
        assertEquals(2, writes.get());
        assertEquals(before, live);
    }

    @Test
    void rollbackReaderRevokingOwnerMustNotWriteAStaleSlot() {
        var before = slots("old-template", "input", "output");
        var after = slots("new-template", "input", "output");
        var live = new LinkedHashMap<>(before);
        var owns = new AtomicBoolean(true);
        var writes = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> StorageTextureSlots.commit(
            before, after, slot -> {
                String value = live.get(slot);
                if ("new-template".equals(value)) owns.set(false);
                return value;
            }, (slot, value) -> {
                writes.incrementAndGet();
                live.put(slot, value);
                if ("new-template".equals(value)) throw new IllegalStateException("after write");
            }, value -> value, owns::get, () -> true, () -> {}));
        assertEquals(1, writes.get());
        assertEquals("new-template", live.get(13));
    }
}

package net.guizhanss.infinityexpansion2.implementation.items.storage

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Zero ledger is not an ownership grant for another transfer or a balance credit. */
class ZeroReserveNumericRefreshGuardTest {
    @Test
    fun emptyCacheHoldsExclusiveOwnerWithoutInventingIdentityOrStock() {
        val cache = StorageCache(null, 0, 64, true)
        assertTrue(cache.beginZeroReserveNumericRefresh())
        try {
            assertTrue(cache.ownsNumericRefresh())
            assertTrue(cache.hasBlockedTransfer())
            assertFalse(cache.beginZeroReserveNumericRefresh())
            assertFalse(cache.beginInputReceipt())
            assertFalse(cache.beginWithdrawal())
            assertEquals(3, cache.increaseAmount(3))
            assertEquals(0, cache.amount)
            assertNull(cache.itemStack)
            assertTrue(cache.voidExcess)
            assertEquals(64, cache.limit)
        } finally {
            cache.finishNumericRefresh()
        }
        assertFalse(cache.ownsNumericRefresh())
        assertFalse(cache.hasBlockedTransfer())
        assertTrue(cache.beginZeroReserveNumericRefresh())
        cache.finishNumericRefresh()
    }

    @Test
    fun positiveNegativeAndInvalidCapacityCannotEnterZeroLane() {
        for (cache in listOf(StorageCache(null, 1, 64, false),
            StorageCache(null, -1, 64, false), StorageCache(null, 0, 0, false))) {
            val before = cache.amount
            assertFalse(cache.beginZeroReserveNumericRefresh())
            assertEquals(before, cache.amount)
            assertFalse(cache.ownsNumericRefresh())
        }
    }

    @Test
    fun activeInputWithdrawalAndUnverifiedIncidentsRemainProtected() {
        val cache = StorageCache(null, 0, 64, false)
        assertTrue(cache.beginInputReceipt())
        assertFalse(cache.beginZeroReserveNumericRefresh())
        cache.finishInputReceipt()
        assertTrue(cache.beginWithdrawal())
        assertFalse(cache.beginZeroReserveNumericRefresh())
        cache.finishWithdrawal()
        cache.blockUnverifiedTransfer()
        assertFalse(cache.beginZeroReserveNumericRefresh())
        assertTrue(cache.hasBlockedTransfer())
        assertEquals(0, cache.amount)
        assertNull(cache.itemStack)
    }
}

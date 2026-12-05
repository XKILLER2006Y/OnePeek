package io.github.sheikhmehraann.onepeek

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountHintTest {
    @After
    fun tearDown() {
        AccountHint.resetForTest()
    }

    @Test
    fun sanitizesAndMasksAccountEmails() {
        assertEquals("alice@gmail.com", AccountHint.sanitizeAccount("  alice@gmail.com  "))
        assertNull(AccountHint.sanitizeAccount(""))
        assertNull(AccountHint.sanitizeAccount("not-an-email"))
        assertNull(AccountHint.sanitizeAccount("@gmail.com"))
        assertNull(AccountHint.sanitizeAccount("alice@"))
        assertNull(AccountHint.sanitizeAccount("alice smith@gmail.com"))

        assertEquals("a***@gmail.com", AccountHint.mask("alice@gmail.com"))
        assertEquals("***", AccountHint.mask("invalid"))
    }

    @Test
    fun prefersManualSelectionOverObservedGoogleOneAccount() {
        assertNull(AccountHint.effectiveAccount)
        assertTrue(AccountHint.recordObserved("first@gmail.com"))
        assertFalse(AccountHint.recordObserved("first@gmail.com"))
        assertEquals("first@gmail.com", AccountHint.observedAccount)
        assertEquals("first@gmail.com", AccountHint.effectiveAccount)

        AccountHint.setSelectedForTest("second@gmail.com")
        assertEquals("second@gmail.com", AccountHint.selectedAccount)
        assertEquals("second@gmail.com", AccountHint.effectiveAccount)

        AccountHint.setSelectedForTest(null)
        assertNull(AccountHint.selectedAccount)
        assertEquals("first@gmail.com", AccountHint.effectiveAccount)
    }

    @Test
    fun identifiesModuleBillingVersionWritesOnly() {
        assertTrue(AccountHint.isModuleBillingVersionWrite("playBillingLibraryVersion", "9.1.0"))
        assertFalse(AccountHint.isModuleBillingVersionWrite("playBillingLibraryVersion", "9.2.1"))
        assertFalse(AccountHint.isModuleBillingVersionWrite("otherKey", "9.1.0"))
    }
}

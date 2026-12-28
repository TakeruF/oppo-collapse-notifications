package local.shadefold

import org.junit.Assert.*
import org.junit.Test

class StatusTest {
    @Test fun invalidRepliesAreIgnored() {
        assertNull(Status.reply(null))
        assertNull(Status.reply(intArrayOf(1, 1, 1)))
        assertNull(Status.reply(intArrayOf(2, 1, 0, 4, 8)))
    }
    @Test fun aPastSuccessIsNotAConfirmationForThisOpening() {
        assertEquals(Status.Active(2, 1, 0), Status.reply(intArrayOf(2, 1, 0, 99)))
    }
    @Test fun firstUseAndAnEmptyShadeAreDifferent() {
        assertNotEquals(Status.reply(intArrayOf(-1, 0, 0, 0)), Status.reply(intArrayOf(0, 0, 0, 0)))
        assertEquals(Status.Active(3, 2, 1), Status.reply(intArrayOf(3, 2, 1, 9)))
    }
}

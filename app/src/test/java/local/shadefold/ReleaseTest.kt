package local.shadefold

import java.io.ByteArrayOutputStream
import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private val valid = Release("1.0.1", 3, "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")

    @Test fun compareWholeNumbers() {
        assertTrue(Release.newer("1.10.0", "1.9.9"))
        assertTrue(Release.newer("2.0.0", "1.12.9"))
        for (tag in listOf("1.0.0", "0.9.9", "1.1", "2.0.0-rc1", "../2.0.0", "01.2.0",
            "v2.0.0", "2.0.0.1", "2.0.2147483648", "2.0.-1")) {
            assertFalse(tag, Release.newer(tag, "1.0.0"))
        }
    }

    @Test fun downloadOnlyFromReleaseHosts() {
        assertEquals("https://github.com/TakeruF/oppo-collapse-notifications/releases/download/v1.0.1/oppo-collapse-notifications-1.0.1.apk", valid.url)
        assertTrue(Release.allowed(URI(valid.url)))
        assertTrue(Release.allowed(URI("https://release-assets.githubusercontent.com/a")))
        for (url in listOf("http://github.com", "https://github.com.invalid", "file:///tmp/x",
            "https://x@github.com", "https://github.com:444/x", "https://github.com@invalid.org")) {
            assertFalse(url, Release.allowed(URI(url)))
        }
    }

    @Test fun checkIntegrityAndBounds() {
        assertTrue(valid.verify("abc".byteInputStream()))
        assertFalse(valid.verify("abd".byteInputStream()))
        assertFalse(valid.verify("ab".byteInputStream()))
        assertThrows(IllegalArgumentException::class.java) {
            copyLimited("abcd".byteInputStream(), ByteArrayOutputStream(), 3)
        }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(size = MAX_APK + 1) }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(digest = "") }
    }

    @Test fun requireSameIdentityAndNewerCode() {
        fun matches(id: String = "app", version: String = "1.0.1", code: Long = 13,
                    signers: Set<String> = setOf("A")) =
            valid.accepts(id, "app", version, code, 12, signers, setOf("A"))
        assertTrue(matches())
        assertFalse(matches(id = "other"))
        assertFalse(matches(version = "1.0.2"))
        assertFalse(matches(code = 12))
        assertFalse(matches(code = 11))
        assertFalse(matches(signers = setOf("B")))
        assertFalse(matches(signers = emptySet()))
        assertFalse(matches(signers = setOf("A", "B")))
    }
}

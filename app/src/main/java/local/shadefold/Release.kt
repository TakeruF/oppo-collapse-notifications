package local.shadefold

import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest

internal const val REPO = "TakeruF/oppo-collapse-notifications"
internal const val RELEASES = "https://github.com/$REPO/releases"
internal const val MAX_APK = 64L * 1024 * 1024

internal data class Release(val version: String, val size: Long, val digest: String) {
    init {
        require(parts(version) != null)
        require(size in 1..MAX_APK)
        require(digest.matches(Regex("sha256:[a-f0-9]{64}")))
    }
    val url get() = "$RELEASES/download/v$version/${filename(version)}"
    companion object {
        fun filename(version: String) = "oppo-collapse-notifications-$version.apk"
        private fun parts(value: String): List<Int>? {
            val fields = value.split('.')
            if (fields.size != 3) return null
            return fields.map { n ->
                val v = n.toIntOrNull() ?: return null
                if (v < 0 || v.toString() != n) return null
                v
            }
        }
        fun newer(candidate: String, current: String): Boolean {
            val a = parts(candidate) ?: return false
            val b = parts(current) ?: return false
            for (i in a.indices) if (a[i] != b[i]) return a[i] > b[i]
            return false
        }
        fun allowed(uri: URI) = uri.scheme == "https" && uri.userInfo == null &&
            uri.port in listOf(-1, 443) && uri.host in setOf(
                "api.github.com", "github.com", "release-assets.githubusercontent.com",
                "objects.githubusercontent.com", "github-releases.githubusercontent.com"
            )
    }

    fun accepts(packageId: String?, expectedId: String, name: String?, code: Long,
                currentCode: Long, signers: Set<String>, expectedSigners: Set<String>) =
        packageId == expectedId && name == version && code > currentCode &&
            signers.isNotEmpty() && signers == expectedSigners
}

internal fun copyLimited(input: InputStream, output: OutputStream, limit: Long,
                         onChunk: (Long) -> Unit = {}): Long {
    val buffer = ByteArray(32768)
    var size = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        size += n
        require(size <= limit)
        onChunk(size)
        output.write(buffer, 0, n)
    }
    return size
}

internal fun Release.verify(input: InputStream): Boolean {
    val md = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(32768)
    var count = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        count += n
        if (count > size) return false
        md.update(buffer, 0, n)
    }
    return count == size && "sha256:" + md.digest().joinToString("") { "%02x".format(it) } == digest
}

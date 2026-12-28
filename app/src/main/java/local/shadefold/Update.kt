package local.shadefold

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection

class UpdateProvider : FileProvider()

private fun <T> request(address: String, read: (InputStream) -> T): T {
    var uri = URI(address)
    repeat(5) {
        require(Release.allowed(uri))
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.setRequestProperty("User-Agent", "oppo-collapse-notifications")
            when (connection.responseCode) {
                200 -> return connection.inputStream.use(read)
                301, 302, 303, 307, 308 -> uri = uri.resolve(requireNotNull(connection.getHeaderField("Location")))
                else -> error("HTTP ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Redirect limit")
}

internal suspend fun lookup(current: String): Release? = withContext(Dispatchers.IO) {
    val job = currentCoroutineContext()
    val json = request("https://api.github.com/repos/$REPO/releases/latest") { input ->
        val data = ByteArrayOutputStream()
        copyLimited(input, data, 1024 * 1024) { job.ensureActive() }
        JSONObject(data.toString("UTF-8"))
    }
    require(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
    val tag = json.getString("tag_name")
    require(tag.startsWith('v'))
    val version = tag.drop(1)
    if (!Release.newer(version, current)) return@withContext null
    val assets = json.getJSONArray("assets")
    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.single {
        it.getString("name") == Release.filename(version) && it.getString("state") == "uploaded"
    }
    val result = Release(version, apk.getLong("size"), apk.getString("digest"))
    require(result.url == apk.getString("browser_download_url"))
    result
}

private val signatures = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
private fun PackageInfo.certificates() = signingInfo?.apkContentsSigners
    ?.map { it.toCharsString() }?.toSet().orEmpty()

internal class InvalidUpdate : Exception()

private fun Context.matches(file: File, release: Release): Boolean {
    if (!file.isFile || file.length() != release.size || !file.inputStream().use(release::verify)) return false
    val installed = packageManager.getPackageInfo(packageName, signatures)
    val apk = packageManager.getPackageArchiveInfo(file.absolutePath, signatures) ?: return false
    return release.accepts(apk.packageName, packageName, apk.versionName, apk.longVersionCode,
        installed.longVersionCode, apk.certificates(), installed.certificates())
}

internal suspend fun Context.download(release: Release): File = withContext(Dispatchers.IO) {
    val directory = File(cacheDir, "updates").apply { mkdirs() }
    val job = currentCoroutineContext()
    val part = File.createTempFile("download-", ".apk", directory)
    try {
        request(release.url) { input ->
            part.outputStream().use { out ->
                copyLimited(input, out, release.size) { job.ensureActive() }
            }
        }
        job.ensureActive()
        if (!matches(part, release)) throw InvalidUpdate()
        val ready = File(directory, "update.apk")
        check(part.renameTo(ready))
        ready
    } finally {
        part.delete()
    }
}

internal suspend fun Context.installIntent(release: Release, file: File): Intent {
    if (!packageManager.canRequestPackageInstalls()) {
        return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
    }
    if (!withContext(Dispatchers.IO) { matches(file, release) }) throw InvalidUpdate()
    val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

package local.shadefold

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import java.io.File

private enum class Step { Closed, Check, Current, Available, Download, Ready, Install, Failed }

@Composable
internal fun UpdateEntry() {
    val context = LocalContext.current
    val current = remember(context) {
        context.packageManager.getPackageInfo(context.packageName,
            PackageManager.PackageInfoFlags.of(0)).versionName.orEmpty()
    }
    var step by remember { mutableStateOf(Step.Closed) }
    var latest by remember { mutableStateOf<Release?>(null) }
    var ready by remember { mutableStateOf<File?>(null) }
    var problem by remember { mutableIntStateOf(R.string.update_error) }
    val close = { step = Step.Closed }
    val title = stringResource(R.string.updates)
    Entry(title, current) {
        latest = null
        ready = null
        step = Step.Check
    }
    if (step == Step.Closed) return

    LaunchedEffect(step) {
        try {
            when (step) {
                Step.Check -> {
                    latest = lookup(current)
                    step = if (latest == null) Step.Current else Step.Available
                }
                Step.Download -> {
                    ready = context.download(requireNotNull(latest))
                    step = Step.Ready
                }
                Step.Install -> {
                    val intent = context.installIntent(requireNotNull(latest), requireNotNull(ready))
                    context.startActivity(intent)
                    step = Step.Ready
                }
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = when {
                e is InvalidUpdate -> R.string.invalid_apk
                step == Step.Install -> R.string.fail
                else -> R.string.update_error
            }
            step = Step.Failed
        }
    }

    Sheet(title, close) {
        val busy = step == Step.Check || step == Step.Download || step == Step.Install
        when (step) {
            Step.Check, Step.Install -> Label(stringResource(R.string.checking))
            Step.Current -> Label(stringResource(R.string.no_update))
            Step.Available, Step.Ready -> {
                Label(stringResource(R.string.available, requireNotNull(latest).version))
                if (step == Step.Available) {
                    Action(stringResource(R.string.download)) { step = Step.Download }
                } else {
                    if (!context.packageManager.canRequestPackageInstalls())
                        Label(stringResource(R.string.allow_install))
                    Action(stringResource(R.string.install)) { step = Step.Install }
                }
            }
            Step.Download -> Label(stringResource(R.string.downloading))
            Step.Failed -> Label(stringResource(problem))
            Step.Closed -> Unit
        }
        if (!busy) {
            Action(stringResource(R.string.releases), primary = false) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$RELEASES/latest")))
                } catch (_: Exception) {
                    Toast.makeText(context, R.string.fail, Toast.LENGTH_SHORT).show()
                }
            }
        }
        Action(stringResource(if (busy) R.string.cancel else R.string.done),
            primary = busy || step == Step.Current || step == Step.Failed, onClick = close)
    }
}

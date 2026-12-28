package local.shadefold

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

class MainActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var foreground = false
    private var request = 0
    private var status by mutableStateOf<Status>(Status.Checking)
    private var inRecents by mutableStateOf(false)
    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        inRecents = prefs.getBoolean("show", false)
        setContent {
            SettingsPage(
                status, inRecents,
                onBack = { finish() },
                openService = { launchSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                openApp = {
                    launchSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null)))
                },
                changeRecents = { show ->
                    if (showTask(show)) {
                        inRecents = show
                        prefs.edit().putBoolean("show", show).apply()
                    } else Toast.makeText(this, R.string.task_fail, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    private fun launchSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.fail, Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.fail, Toast.LENGTH_LONG).show()
        }
    }

    private fun showTask(show: Boolean): Boolean {
        return try {
            val task = getSystemService(ActivityManager::class.java)?.appTasks
                ?.firstOrNull { it.taskInfo?.taskId == taskId } ?: return false
            task.setExcludeFromRecents(!show)
            true
        } catch (_: RuntimeException) { false }
    }

    private fun selected(): Boolean = try {
        val me = ComponentName(this, FoldService::class.java)
        Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == me } == true
    } catch (_: SecurityException) { false }

    private fun refresh() {
        if (!foreground) return
        val token = ++request
        var replied = false
        val receiver = object : ResultReceiver(handler) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                if (!foreground || token != request || code != 1 || replied) return
                val next = Status.reply(data?.getIntArray("stats")) ?: return
                replied = true
                status = next
            }
        }
        ServiceProbe.ask(this, receiver)
        handler.postDelayed({
            if (foreground && token == request && !replied) ServiceProbe.ask(this, receiver)
        }, 450)
        handler.postDelayed({
            if (foreground && token == request && !replied)
                status = if (selected()) Status.Unresponsive else Status.Disabled
        }, 1400)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        showTask(inRecents)
        status = Status.Checking
        refresh()
    }

    override fun onPause() {
        foreground = false
        request++
        handler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refresh()
    }
}

@Composable
internal fun SettingsPage(
    status: Status, inRecents: Boolean, onBack: () -> Unit,
    openService: () -> Unit, openApp: () -> Unit, changeRecents: (Boolean) -> Unit
) {
    var sheet by rememberSaveable { mutableStateOf("") }
    val dismiss = { sheet = "" }
    val context = LocalContext.current
    fun text(id: Int) = context.getString(id)
    val stateLabel = when (status) {
        Status.Checking -> R.string.checking
        Status.Disabled -> R.string.off
        Status.Unresponsive -> R.string.waiting
        is Status.Active -> R.string.on
    }
    val help = when (status) {
        Status.Disabled -> text(R.string.help)
        Status.Unresponsive -> text(R.string.reconnect)
        else -> null
    }
    Screen(text(R.string.app_name), onBack) {
        Group {
            Identity(text(R.string.title))
            Divider()
            Entry(text(R.string.settings), text(stateLabel), help, openService)
            if (status is Status.Active) {
                val result = when {
                    status.rows < 0 -> R.string.ready
                    status.rows == 0 -> R.string.none
                    status.verified > 0 -> R.string.folded
                    status.candidates == 0 -> R.string.no_expanded
                    else -> R.string.unconfirmed
                }
                Divider()
                Entry(text(R.string.last), text(result)) { sheet = "last" }
            }
        }
        Group(text(R.string.cleanup)) {
            Recents(text(R.string.show_task), inRecents, changeRecents)
            Divider()
            Entry(text(R.string.info), onClick = openApp)
        }
        Group {
            Entry(text(R.string.guide)) { sheet = "guide" }
            Divider()
            Entry(text(R.string.privacy)) { sheet = "privacy" }
            Divider()
            UpdateEntry()
        }
    }
    if (sheet.isNotEmpty()) {
        val title = when (sheet) {
            "guide" -> R.string.guide
            "last" -> R.string.last
            else -> R.string.privacy
        }
        Sheet(text(title), dismiss) {
            when (sheet) {
                "guide" -> {
                    Label(text(R.string.sub))
                    Label(text(R.string.task_help))
                    Label(text(R.string.background))
                }
                "last" -> when {
                    status !is Status.Active -> Label(text(stateLabel))
                    status.rows < 0 -> Label(text(R.string.test))
                    else -> Label(stringResource(R.string.counts,
                        status.rows, status.candidates, status.verified))
                }
                else -> {
                    Label(text(R.string.disclosure))
                    Label(text(R.string.privacy_stop))
                }
            }
            Action(text(R.string.done), onClick = dismiss)
        }
    }
}

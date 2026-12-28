package local.shadefold

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val dark @Composable get() = isSystemInDarkTheme()
private val paper @Composable get() = if (dark) Color(0xff1a1a1a) else Color.White
private val ink @Composable get() = if (dark) Color(0xffeaeaea) else Color(0xff191919)
private val muted @Composable get() = if (dark) Color(0xffa5a5a5) else Color(0xff737373)
private val accent @Composable get() = if (dark) Color(0xff368bfb) else Color(0xff0677e8)

@Composable
internal fun Label(value: String, modifier: Modifier = Modifier, size: Int = 16,
                   color: Color = ink, weight: FontWeight = FontWeight.Normal) {
    BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp,
        fontWeight = weight, lineHeight = (size + 6).sp))
}

@Composable
private fun Modifier.tap(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return then(pressBackground(source)).clickable(source, null, role = Role.Button, onClick = onClick)
}

@Composable
internal fun Screen(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val page = if (dark) Color.Black else Color(0xfff0f1f2)
    Column(Modifier.fillMaxSize().background(page).windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val description = stringResource(R.string.back)
            val tint = ink
            val source = remember { MutableInteractionSource() }
            Box(Modifier.size(48.dp).semantics { contentDescription = description }
                .clickable(source, null, role = Role.Button, onClick = back), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(40.dp).clip(CircleShape).background(paper)
                    .then(pressBackground(source))) {
                    fun line(x: Float, y: Float) = drawLine(tint, Offset(11.dp.toPx(), center.y),
                        Offset(x.dp.toPx(), y.dp.toPx()), 1.7.dp.toPx(), StrokeCap.Round)
                    line(29f, 20f)
                    line(18f, 13f)
                    line(18f, 27f)
                }
            }
            Label(title, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() },
                20, weight = FontWeight.SemiBold)
        }
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}

@Composable
internal fun Group(heading: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column {
        if (heading != null) Label(heading, Modifier.padding(start = 16.dp, bottom = 7.dp)
            .semantics { heading() }, 13, muted)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(paper), content = content)
    }
}

@Composable
internal fun Divider() {
    val line = ink.copy(alpha = .12f)
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp)) {
        drawLine(line, Offset(0f, .5f), Offset(size.width, .5f), 1f)
    }
}

@Composable
internal fun Identity(text: String) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.fold), null,
            Modifier.size(44.dp).background(Color(0xff006857), RoundedCornerShape(13.dp)))
        Label(text, Modifier.padding(start = 12.dp))
    }
}

@Composable
internal fun Entry(title: String, value: String? = null, help: String? = null,
                   onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 49.dp).tap(onClick)
        .padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title)
            if (help != null) Label(help, Modifier.padding(top = 3.dp), 13, muted)
        }
        if (value != null) Label(value, Modifier.widthIn(max = 120.dp).padding(start = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, 14, muted)
        val color = muted.copy(alpha = .65f)
        Canvas(Modifier.padding(start = 10.dp).size(8.dp, 14.dp)) {
            val point = Offset(size.width - 1.dp.toPx(), center.y)
            for (end in listOf(1.dp.toPx(), size.height - 1.dp.toPx()))
                drawLine(color, point, Offset(1.dp.toPx(), end), 1.5.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun Recents(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val offset by animateDpAsState(if (checked) 20.dp else 0.dp, label = "thumb")
    val fill by animateColorAsState(if (checked) accent else if (dark) Color(0xff555555)
        else Color(0xffd5d5d5), label = "track")
    Row(Modifier.fillMaxWidth().heightIn(min = 49.dp).then(pressBackground(source))
        .toggleable(checked, source, null, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, Modifier.weight(1f).padding(end = 14.dp))
        Box(Modifier.size(44.dp, 24.dp).background(fill, CircleShape).padding(3.dp)) {
            Box(Modifier.offset(x = offset).size(18.dp).background(Color.White, CircleShape))
        }
    }
}

@Composable
internal fun Action(text: String, primary: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape)
        .background(if (primary) accent else ink.copy(alpha = .08f)).tap(onClick)
        .padding(12.dp), contentAlignment = Alignment.Center) {
        Label(text, color = if (primary) Color.White else ink, weight = FontWeight.Medium)
    }
}

@Composable
internal fun Sheet(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null,
            onClick = dismiss), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(paper)
                .clickable(remember { MutableInteractionSource() }, null, onClick = {})
                .verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Label(title, Modifier.semantics { heading() }, 20, weight = FontWeight.SemiBold)
                content()
            }
        }
    }
}

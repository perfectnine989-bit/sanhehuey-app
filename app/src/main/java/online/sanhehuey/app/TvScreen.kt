package online.sanhehuey.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Gold = Color(0xFFEAC77D)
private val Bg = Color(0xFF151419)
private val Panel = Color(0xFF292730)
private val White = Color(0xFFF9F5ED)

@Composable
private fun TvText(value: String, size: Int, color: Color = White, bold: Boolean = false) {
    BasicText(value, style = TextStyle(color = color, fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center))
}

@Composable
private fun TvButton(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(modifier
        .onFocusChanged { focused = it.isFocused }
        .background(if (focused) Gold else Panel, shape)
        .border(3.dp, if (focused) White else Gold, shape)
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 38.dp, vertical = 17.dp), contentAlignment = Alignment.Center) {
        TvText(label, 23, if (focused) Bg else White, true)
    }
}

@Composable
fun TvRoot(model: AppModel) {
    val fieldFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var nick by remember { mutableStateOf("") }
    var fieldFocused by remember { mutableStateOf(false) }
    val first = model.screen != Screen.Main
    val shape = RoundedCornerShape(14.dp)
    LaunchedEffect(first) {
        if (first) fieldFocus.requestFocus() else buttonFocus.requestFocus()
    }
    Column(
        Modifier.fillMaxSize().background(Bg).padding(horizontal = 36.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        TvText("SANHEHUEY  TV", 29, Gold, true)
        Spacer(Modifier.height(14.dp))
        if (first) {
            TvText("Введите никнейм", 24)
            Spacer(Modifier.height(12.dp))
            BasicTextField(
                value = nick,
                onValueChange = { nick = it.take(48) },
                singleLine = true,
                enabled = !model.loginWaiting,
                textStyle = TextStyle(color = White, fontSize = 24.sp),
                cursorBrush = SolidColor(Gold),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    focusManager.clearFocus()
                    model.registerTv(nick)
                }),
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()
                    .focusRequester(fieldFocus)
                    .onFocusChanged { fieldFocused = it.isFocused }
                    .background(Panel, shape)
                    .border(3.dp, if (fieldFocused) Gold else Color.DarkGray, shape)
                    .padding(15.dp)
            )
            Spacer(Modifier.height(12.dp))
            TvButton(if (model.loginWaiting) "Создаём ключ…" else "Создать ключ",
                !model.loginWaiting && nick.isNotBlank()) { model.registerTv(nick) }
            model.loginError?.let { Spacer(Modifier.height(10.dp)); TvText(it, 15, Color(0xFFFF9999)) }
        } else {
            TvText("Привет, " + model.tvName, 19)
            Spacer(Modifier.height(12.dp))
            val status = when (model.status) {
                VpnStatus.On -> "VPN подключён"
                VpnStatus.Off -> "VPN отключён"
                VpnStatus.Connecting -> "Подключение…"
                VpnStatus.Disconnecting -> "Отключение…"
            }
            TvText(status, 24, if (model.status == VpnStatus.On) Color(0xFF8EE6AE) else White, true)
            Spacer(Modifier.height(14.dp))
            TvButton(if (model.status == VpnStatus.On) "Отключить VPN" else "Подключить VPN",
                model.status == VpnStatus.On || model.status == VpnStatus.Off,
                Modifier.focusRequester(buttonFocus)) { model.toggle() }
            Spacer(Modifier.height(12.dp))
            TvText("Весь трафик через VPN", 16, Gold)
            model.error?.let { Spacer(Modifier.height(8.dp)); TvText(it, 15, Color(0xFFFF9999)) }
        }
    }
}

package online.sanhehuey.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
fun AppRoot(model: AppModel, version: String) {
    val time = rememberSeconds()
    val target = Palette.of(model.status)
    val main by animateColorAsState(target.main, tween(800), label = "main")
    val light by animateColorAsState(target.light, tween(800), label = "light")
    val glow by animateColorAsState(target.glow, tween(800), label = "glow")
    val palette = Palette(main, light, glow)
    var profileTab by remember { mutableStateOf(false) }
    BackHandler(enabled = model.appsPage || profileTab) {
        if (model.appsPage) model.closeApps() else profileTab = false
    }

    Box(Modifier.fillMaxSize()) {
        SceneBackground(palette, model.status == VpnStatus.On, time)

        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
            Header(palette, Modifier.padding(horizontal = 20.dp).padding(top = 8.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (model.screen) {
                    Screen.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Spinner(Th.goldLight, 28.dp)
                    }
                    Screen.Login -> LoginScreen(model)
                    Screen.Gate, Screen.Keys -> LoginScreen(model)
                    Screen.Main ->
                        if (model.appsPage) AppsScreen(model, palette)
                        else if (profileTab) ProfileScreen(model, palette, version)
                        else HomeScreen(model, palette, time)
                }
            }

            if (model.screen == Screen.Main) {
                GlassSegmented(
                    items = listOf(false, true),
                    selected = profileTab,
                    onSelect = {
                        if (model.appsPage) model.closeApps()
                        profileTab = it
                    },
                    tint = palette.main.copy(alpha = 0.14f),
                    height = 44.dp,
                    corner = 26.dp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 440.dp).padding(bottom = 4.dp)
                ) { isProfile, isSelected ->
                    val color = if (isSelected) palette.light else Th.muted
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TabIcon(home = !isProfile, color = color)
                        Spacer(Modifier.height(3.dp))
                        T(if (isProfile) "Профиль" else "Главная", 12, font = Th.title, color = color, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ---------- Главная ----------

private fun clock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return String.format("%02d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
}

@Composable
private fun HomeScreen(model: AppModel, palette: Palette, time: State<Float>) {
    val status = model.status
    val statusText = when (status) {
        VpnStatus.On -> "ПОДКЛЮЧЕНО"
        VpnStatus.Connecting -> "ПОДКЛЮЧЕНИЕ"
        VpnStatus.Disconnecting -> "ОТКЛЮЧЕНИЕ"
        VpnStatus.Off -> "ОТКЛЮЧЕНО"
    }
    val statusColor = when (status) {
        VpnStatus.On -> Th.jade
        VpnStatus.Off -> Th.text
        else -> Color(0xFFFFC25A)
    }

    val powerFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { powerFocus.requestFocus() }
    Row(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            val fit = minOf(1.45f, maxHeight / 320.dp, maxWidth / 320.dp)
            Box(
                Modifier.requiredSize(300.dp).graphicsLayer {
                    scaleX = fit
                    scaleY = fit
                }
            ) {
                PowerButton(status, palette, time, Modifier.focusRequester(powerFocus)) { model.toggle() }
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            T(statusText, 21, font = Th.title, color = statusColor, tracking = 4f, shadow = statusShadow, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            NeonBanner(palette.glow, if (status == VpnStatus.On) model.connectedAt else 0L, time)
            Spacer(Modifier.height(6.dp))
            if (status == VpnStatus.On && model.connectedAt > 0L) {
                val now by produceState(System.currentTimeMillis()) {
                    while (true) { delay(1000); value = System.currentTimeMillis() }
                }
                T(clock(now - model.connectedAt), 18, color = Th.goldLight, shadow = statusShadow)
            } else {
                T("Нажми на кнопку, чтобы подключиться", 14, color = Th.muted, shadow = statusShadow, align = TextAlign.Center)
            }
            model.error?.let { T(it, 13, color = Th.crimson, align = TextAlign.Center, maxLines = 3) }
            Spacer(Modifier.height(16.dp))
            SectionTitle("РЕЖИМ РАБОТЫ")
            Spacer(Modifier.height(10.dp))
            GlassSegmented(
                items = listOf(Mode.Smart, Mode.Global),
                selected = model.mode,
                onSelect = { model.selectMode(it) },
                tint = palette.main.copy(alpha = 0.14f),
                height = 54.dp, corner = 22.dp
            ) { mode, isSelected ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(mode.title, 14, font = Th.title, color = if (isSelected) Color.White else Th.text, maxLines = 1)
                    T(mode.caption, 11, color = if (isSelected) Color.White.copy(alpha = 0.85f) else Th.muted, maxLines = 1)
                }
            }
            TrafficStrip(model, palette, Modifier.padding(top = 12.dp, bottom = 8.dp))
        }
    }
}

// ---------- Вход ----------

@Composable
private fun LoginScreen(model: AppModel) {
    var nick by remember { mutableStateOf("") }
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fieldFocus.requestFocus() }
    Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .glass(RoundedCornerShape(30.dp))
                .padding(vertical = 22.dp, horizontal = 24.dp)
        ) {
            Column(Modifier.weight(0.7f), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(Th.goldLight)
                Spacer(Modifier.height(12.dp))
                T("BossTriad", 28, font = Th.hero, brush = Th.goldBrush, maxLines = 1)
                T("Семейный доступ", 15, color = Th.muted, align = TextAlign.Center)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                T("Введи свой никнейм", 19, font = Th.title, align = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                T("Ключ создастся автоматически. Telegram не нужен.", 13, color = Th.muted, align = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                val shape = RoundedCornerShape(22.dp)
                Box(Modifier.fillMaxWidth().glass(shape).tvFocusRing(shape).padding(14.dp)) {
                    if (nick.isEmpty()) T("Никнейм", 17, color = Th.muted)
                    BasicTextField(
                        value = nick,
                        onValueChange = { nick = it.take(48) },
                        singleLine = true,
                        textStyle = TextStyle(color = Th.text, fontSize = 17.sp, fontFamily = Th.body),
                        cursorBrush = SolidColor(Th.goldLight),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { model.registerTv(nick) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus)
                    )
                }
                Spacer(Modifier.height(12.dp))
                GlassButton(
                    if (model.loginWaiting) "Создаём ключ…" else "Создать ключ",
                    tint = Th.gold.copy(alpha = 0.22f),
                    loading = model.loginWaiting,
                    enabled = nick.isNotBlank()
                ) { model.registerTv(nick) }
                model.loginError?.let {
                    Spacer(Modifier.height(8.dp))
                    T(it, 13, color = Th.crimson, align = TextAlign.Center)
                }
            }
        }
    }
}

// ---------- Профиль ----------

@Composable
private fun Avatar(glow: Color) {
    Image(
        painter = painterResource(R.drawable.avatar_default),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(108.dp)
            .clip(CircleShape)
            .border(2.5.dp, Th.goldBrush, CircleShape)
    )
}

@Composable
private fun ProfileScreen(model: AppModel, palette: Palette, version: String) {
    val profileFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { profileFocus.requestFocus() }
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(0.8f)
                .glass(RoundedCornerShape(30.dp))
                .padding(vertical = 22.dp, horizontal = 12.dp)
        ) {
            Avatar(palette.glow)
            Spacer(Modifier.height(14.dp))
            T(model.tvName, 26, font = Th.hero, brush = Th.goldBrush, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            T("Семейный доступ", 15, color = Th.goldLight)
            T("Бессрочно", 14, color = Th.muted)
        }
        Column(
            Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val statusText = when (model.status) {
                VpnStatus.On -> "Подключено"
                VpnStatus.Connecting -> "Подключение"
                VpnStatus.Disconnecting -> "Отключение"
                VpnStatus.Off -> "Отключено"
            }
            InfoCard("СОЕДИНЕНИЕ", listOf("Протокол" to "VLESS · CDN", "Режим" to model.mode.title, "Статус" to statusText))
            InfoCard("УМНЫЙ РЕЖИМ", listOf("Напрямую (приложения)" to (if (model.directApps.isEmpty()) "нет" else model.directApps.size.toString())))
            GlassButton("Приложения напрямую", tint = palette.main.copy(alpha = 0.30f), modifier = Modifier.focusRequester(profileFocus)) { model.appsPage = true }
            InfoCard("ПРИЛОЖЕНИЕ", listOf("Версия" to version))
        }
    }
}

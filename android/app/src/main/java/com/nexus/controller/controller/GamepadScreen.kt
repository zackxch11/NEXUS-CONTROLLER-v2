package com.nexus.controller.controller

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.controller.haptics.HapticControlEvent
import com.nexus.controller.haptics.NexusHapticEngine
import com.nexus.controller.networking.ConnectionStatus
import com.nexus.controller.networking.ConnectionTelemetry
import com.nexus.controller.profiles.ControllerProfile
import com.nexus.controller.themes.NexusPalette

@Composable
fun GamepadScreen(
    profile: ControllerProfile,
    style: ControllerStyle,
    palette: NexusPalette,
    telemetry: ConnectionTelemetry,
    btConnected: Boolean,
    batteryPercent: Int,
    isCharging: Boolean,
    hapticEngine: NexusHapticEngine,
    onStateChanged: (GamepadState) -> Unit,
    onOpenMenu: (String) -> Unit
) {
    var pressedMask by remember { mutableIntStateOf(0) }
    var lx by remember { mutableFloatStateOf(0f) }
    var ly by remember { mutableFloatStateOf(0f) }
    var rx by remember { mutableFloatStateOf(0f) }
    var ry by remember { mutableFloatStateOf(0f) }
    var lt by remember { mutableFloatStateOf(0f) }
    var rt by remember { mutableFloatStateOf(0f) }
    var showQuickMenu by remember { mutableStateOf(false) }

    fun emitState() = onStateChanged(GamepadState(pressedMask, lx, ly, rx, ry, lt, rt))

    fun setButton(rawMask: Int, down: Boolean, haptic: HapticControlEvent) {
        val mapped = profile.mapping.resolveMask(rawMask)
        val next = if (down) (pressedMask or mapped) else (pressedMask and mapped.inv())
        if (next != pressedMask) {
            pressedMask = next
            if (down) hapticEngine.trigger(haptic, profile.haptics)
            emitState()
        }
    }

    val bgBrush = when (style) {
        ControllerStyle.ELITE_3D -> Brush.radialGradient(listOf(palette.surface, palette.background))
        ControllerStyle.NEON_CYBER -> Brush.verticalGradient(listOf(palette.background, palette.surface, palette.background))
        ControllerStyle.MINIMAL_PRO -> Brush.verticalGradient(listOf(palette.background, palette.background))
        ControllerStyle.RACING_PRO -> Brush.horizontalGradient(listOf(palette.surface, palette.background, palette.surface))
    }

    val leftStickDp = when (style) {
        ControllerStyle.RACING_PRO -> 166.dp
        ControllerStyle.MINIMAL_PRO -> 136.dp
        else -> 144.dp
    } * profile.landscapeLayout.joystickScale

    val rightStickDp = when (style) {
        ControllerStyle.MINIMAL_PRO -> 152.dp
        ControllerStyle.RACING_PRO -> 114.dp
        else -> 132.dp
    } * profile.landscapeLayout.joystickScale

    val faceBtnDp = (54f * profile.landscapeLayout.buttonScale).dp
    val controlAlpha = profile.landscapeLayout.globalAlpha.coerceIn(0.25f, 1.0f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(10.dp)
    ) {
        // Top Shoulder Row (LB/LT — Center NEXUS HUD — RT/RB)
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).alpha(controlAlpha),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TactilePillButton("LB", palette, style, (pressedMask and XboxButtonMask.LB) != 0) {
                    setButton(XboxButtonMask.LB, it, HapticControlEvent.BUMPER)
                }
                AnalogTriggerSlider(
                    label = if (style == ControllerStyle.RACING_PRO) "BRAKE LT" else "LT",
                    width = if (style == ControllerStyle.RACING_PRO) 128.dp else 90.dp,
                    palette = palette,
                    style = style,
                    value = lt
                ) { raw ->
                    val processed = AnalogMathEngine.processTrigger(raw, profile.leftTrigger)
                    if (lt == 0f && processed > 0.1f) hapticEngine.trigger(HapticControlEvent.TRIGGER, profile.haptics)
                    lt = processed
                    emitState()
                }
            }

            // Center NEXUS Glassmorphic HUD
            Row(
                modifier = Modifier
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.glassSurface)
                    .border(1.2.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("NEXUS", color = palette.accent, fontWeight = FontWeight.Black, fontSize = 14.sp)
                val statusLabel = when {
                    btConnected -> "BT LIVE"
                    telemetry.status == ConnectionStatus.CONNECTED -> "WIFI ${telemetry.latencyMs.toInt()}ms"
                    else -> telemetry.status.name
                }
                val isLive = btConnected || telemetry.status == ConnectionStatus.CONNECTED
                Text(statusLabel, color = if (isLive) Color(0xFF00E676) else palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("${batteryPercent}%${if (isCharging) "+" else ""}", color = if (batteryPercent <= 15) Color(0xFFFF5252) else palette.textPrimary, fontSize = 11.sp)
                TextButton(onClick = { onOpenMenu("connect") }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Connect", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { showQuickMenu = !showQuickMenu }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Customize ▾", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnalogTriggerSlider(
                    label = if (style == ControllerStyle.RACING_PRO) "GAS RT" else "RT",
                    width = if (style == ControllerStyle.RACING_PRO) 128.dp else 90.dp,
                    palette = palette,
                    style = style,
                    value = rt
                ) { raw ->
                    val processed = AnalogMathEngine.processTrigger(raw, profile.rightTrigger)
                    if (rt == 0f && processed > 0.1f) hapticEngine.trigger(HapticControlEvent.TRIGGER, profile.haptics)
                    rt = processed
                    emitState()
                }
                TactilePillButton("RB", palette, style, (pressedMask and XboxButtonMask.RB) != 0) {
                    setButton(XboxButtonMask.RB, it, HapticControlEvent.BUMPER)
                }
            }
        }

        // Left Analog Stick + L3 / View
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 14.dp).alpha(controlAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnalogThumbstick(leftStickDp, palette, style, profile.leftStick) { x, y -> lx = x; ly = y; emitState() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TactileRoundButton("L3", 40.dp, palette, style, (pressedMask and XboxButtonMask.L3) != 0) {
                    setButton(XboxButtonMask.L3, it, HapticControlEvent.STICK_CLICK)
                }
                TactileRoundButton("VIEW", 46.dp, palette, style, (pressedMask and XboxButtonMask.BACK) != 0) {
                    setButton(XboxButtonMask.BACK, it, HapticControlEvent.MENU_INTERACTION)
                }
            }
        }

        // D-Pad Cluster
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 192.dp, bottom = 14.dp).alpha(controlAlpha),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TactileRoundButton("▲", 42.dp, palette, style, (pressedMask and XboxButtonMask.DPAD_UP) != 0) {
                setButton(XboxButtonMask.DPAD_UP, it, HapticControlEvent.DPAD)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                TactileRoundButton("◀", 42.dp, palette, style, (pressedMask and XboxButtonMask.DPAD_LEFT) != 0) {
                    setButton(XboxButtonMask.DPAD_LEFT, it, HapticControlEvent.DPAD)
                }
                TactileRoundButton("▶", 42.dp, palette, style, (pressedMask and XboxButtonMask.DPAD_RIGHT) != 0) {
                    setButton(XboxButtonMask.DPAD_RIGHT, it, HapticControlEvent.DPAD)
                }
            }
            TactileRoundButton("▼", 42.dp, palette, style, (pressedMask and XboxButtonMask.DPAD_DOWN) != 0) {
                setButton(XboxButtonMask.DPAD_DOWN, it, HapticControlEvent.DPAD)
            }
        }

        // Right Stick + Menu / R3
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 192.dp, bottom = 14.dp).alpha(controlAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnalogThumbstick(rightStickDp, palette, style, profile.rightStick) { x, y -> rx = x; ry = y; emitState() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TactileRoundButton("MENU", 46.dp, palette, style, (pressedMask and XboxButtonMask.START) != 0) {
                    setButton(XboxButtonMask.START, it, HapticControlEvent.MENU_INTERACTION)
                }
                TactileRoundButton("R3", 40.dp, palette, style, (pressedMask and XboxButtonMask.R3) != 0) {
                    setButton(XboxButtonMask.R3, it, HapticControlEvent.STICK_CLICK)
                }
            }
        }

        // A / B / X / Y Face Buttons
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 22.dp).alpha(controlAlpha),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TactileRoundButton("Y", faceBtnDp, palette, style, (pressedMask and XboxButtonMask.Y) != 0, Color(0xFFFFC107)) {
                setButton(XboxButtonMask.Y, it, HapticControlEvent.BUTTON_Y)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(38.dp)) {
                TactileRoundButton("X", faceBtnDp, palette, style, (pressedMask and XboxButtonMask.X) != 0, Color(0xFF2196F3)) {
                    setButton(XboxButtonMask.X, it, HapticControlEvent.BUTTON_X)
                }
                TactileRoundButton("B", faceBtnDp, palette, style, (pressedMask and XboxButtonMask.B) != 0, Color(0xFFF44336)) {
                    setButton(XboxButtonMask.B, it, HapticControlEvent.BUTTON_B)
                }
            }
            TactileRoundButton("A", faceBtnDp, palette, style, (pressedMask and XboxButtonMask.A) != 0, Color(0xFF4CAF50)) {
                setButton(XboxButtonMask.A, it, HapticControlEvent.BUTTON_A)
            }
        }

        // Quick Customization Overlay Hub (All 8 Screens Accessible in 1 Tap)
        if (showQuickMenu) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .shadow(16.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .border(1.5.dp, palette.accent, RoundedCornerShape(16.dp))
                    .padding(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "layout" to "3D Layouts",
                        "themes" to "Themes",
                        "calibration" to "Sticks",
                        "mapping" to "Buttons",
                        "haptics" to "Haptics",
                        "profiles" to "Profiles",
                        "settings" to "Settings"
                    ).forEach { (route, title) ->
                        FilledTonalButton(
                            onClick = { showQuickMenu = false; onOpenMenu(route) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) { Text(title, fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun AnalogThumbstick(
    size: Dp,
    palette: NexusPalette,
    style: ControllerStyle = ControllerStyle.ELITE_3D,
    stickConfig: StickConfig,
    onStickChange: (Float, Float) -> Unit
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier = Modifier
            .size(size)
            .pointerInput(stickConfig) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val radius = (this.size.width / 2f) * 0.8f

                    fun update(pos: Offset) {
                        val dx = ((pos.x - center.x) / radius).coerceIn(-1f, 1f)
                        val dy = (-(pos.y - center.y) / radius).coerceIn(-1f, 1f)
                        val (px, py) = AnalogMathEngine.processStick(dx, dy, knobX, knobY, true, stickConfig)
                        knobX = px; knobY = py
                        onStickChange(px, py)
                    }

                    update(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        update(change.position)
                    }
                    knobX = 0f; knobY = 0f
                    onStickChange(0f, 0f)
                }
            }
    ) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension / 2f

        // Outer metallic well
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF070A10), palette.surface, palette.border),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
        drawCircle(
            color = if (style == ControllerStyle.NEON_CYBER) palette.accent else palette.border,
            radius = r - 2f,
            center = c,
            style = Stroke(if (style == ControllerStyle.NEON_CYBER) 4f else 3f)
        )

        // 3D Concave Thumbstick Cap
        val knobCenter = Offset(c.x + knobX * r * 0.62f, c.y - knobY * r * 0.62f)
        val knobR = r * 0.40f
        if (style == ControllerStyle.ELITE_3D) {
            drawCircle(color = Color.Black.copy(alpha = 0.55f), radius = knobR * 1.05f, center = Offset(knobCenter.x, knobCenter.y + 6f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF34435A), Color(0xFF141C29), Color(0xFF0A0E16)),
                    center = Offset(knobCenter.x - knobR * 0.25f, knobCenter.y - knobR * 0.25f),
                    radius = knobR * 1.3f
                ),
                radius = knobR,
                center = knobCenter
            )
            drawCircle(color = palette.accent, radius = knobR, center = knobCenter, style = Stroke(3f))
            drawCircle(color = palette.accent.copy(alpha = 0.35f), radius = knobR * 0.55f, center = knobCenter, style = Stroke(2f))
        } else {
            drawCircle(color = palette.accent.copy(alpha = 0.85f), radius = knobR, center = knobCenter)
        }
    }
}

@Composable
fun AnalogTriggerSlider(label: String, width: Dp, palette: NexusPalette, style: ControllerStyle, value: Float, onRawChange: (Float) -> Unit) {
    val brush = Brush.horizontalGradient(
        listOf(
            if (value > 0.05f) palette.accent.copy(alpha = 0.35f + value * 0.55f) else palette.surface,
            palette.glassSurface
        )
    )
    Box(
        modifier = Modifier
            .width(width).height(42.dp)
            .shadow(if (style == ControllerStyle.ELITE_3D) 6.dp else 0.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(brush)
            .border(1.5.dp, if (value > 0.05f) palette.accent else palette.border, RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onRawChange((down.position.x / size.width).coerceIn(0f, 1f))
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        onRawChange((ch.position.x / size.width).coerceIn(0f, 1f))
                    }
                    onRawChange(0f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("$label ${(value * 100).toInt()}%", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
fun TactilePillButton(label: String, palette: NexusPalette, style: ControllerStyle, pressed: Boolean, onPressChanged: (Boolean) -> Unit) {
    val bg = if (pressed) {
        Brush.verticalGradient(listOf(palette.accent, palette.secondaryAccent))
    } else {
        Brush.verticalGradient(listOf(palette.surface, palette.background))
    }
    Box(
        modifier = Modifier
            .width(68.dp).height(42.dp)
            .shadow(if (style == ControllerStyle.ELITE_3D && !pressed) 6.dp else 0.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.5.dp, if (pressed) palette.accent else palette.border, RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onPressChanged(true)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                    }
                    onPressChanged(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (pressed) Color.Black else palette.textPrimary, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TactileRoundButton(
    label: String,
    size: Dp,
    palette: NexusPalette,
    style: ControllerStyle,
    pressed: Boolean,
    accentOverride: Color? = null,
    onPressChanged: (Boolean) -> Unit
) {
    val activeColor = accentOverride ?: palette.accent
    val domeBrush = if (pressed) {
        Brush.radialGradient(listOf(activeColor, activeColor.copy(alpha = 0.7f)))
    } else if (style == ControllerStyle.ELITE_3D) {
        Brush.radialGradient(listOf(Color(0xFF2B384F), palette.surface, Color(0xFF0A0F18)))
    } else {
        Brush.radialGradient(listOf(palette.glassSurface, palette.surface))
    }

    Box(
        modifier = Modifier
            .size(size)
            .shadow(if (style == ControllerStyle.ELITE_3D && !pressed) 8.dp else 0.dp, CircleShape)
            .clip(CircleShape)
            .background(domeBrush)
            .border(if (pressed) 2.5.dp else 1.5.dp, if (pressed) activeColor else activeColor.copy(alpha = 0.55f), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onPressChanged(true)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                    }
                    onPressChanged(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (pressed) Color.Black else (accentOverride ?: palette.textPrimary),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp
        )
    }
}

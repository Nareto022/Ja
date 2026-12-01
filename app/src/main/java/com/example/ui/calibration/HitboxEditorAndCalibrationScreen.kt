package com.example.ui.calibration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.audio.HapticFeedbackHelper
import com.example.engine.audio.SynthAudioEngine
import com.example.engine.model.LaneColorPalette
import com.example.engine.settings.*
import com.example.ui.gameplay.rhythmMultitouch
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HitboxEditorAndCalibrationScreen(
    initialKeyCount: Int,
    config: GameplayConfig,
    isCurrentlyLandscape: Boolean,
    loadProfile: (keyCount: Int, isLandscape: Boolean) -> kotlinx.coroutines.flow.Flow<HitboxProfile>,
    onSaveProfile: (HitboxProfile) -> Unit,
    onResetProfile: (keyCount: Int, isLandscape: Boolean) -> Unit,
    onUpdateConfig: ((GameplayConfig) -> GameplayConfig) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Hitbox Editor, 1 = Calibration

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).testTag("calib_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Hitbox & Calibración", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(
                    "Editor táctil 1K–18K · Latencia Audio/Toque",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // Tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = DeepSpace,
            contentColor = NeonCyan
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.heightIn(min = 48.dp).testTag("tab_hitbox_editor"),
                text = { Text("Editor Hitbox") },
                icon = { Icon(Icons.Default.TouchApp, contentDescription = null) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.heightIn(min = 48.dp).testTag("tab_calibration"),
                text = { Text("Calibrar Offset") },
                icon = { Icon(Icons.Default.GraphicEq, contentDescription = null) }
            )
        }

        if (selectedTab == 0) {
            HitboxEditorTab(
                initialKeyCount = initialKeyCount,
                config = config,
                isCurrentlyLandscape = isCurrentlyLandscape,
                loadProfile = loadProfile,
                onSaveProfile = onSaveProfile,
                onResetProfile = onResetProfile,
                onUpdateConfig = onUpdateConfig
            )
        } else {
            AudioTouchCalibrationTab(
                config = config,
                onUpdateConfig = onUpdateConfig
            )
        }
    }
}

@Composable
private fun HitboxEditorTab(
    initialKeyCount: Int,
    config: GameplayConfig,
    isCurrentlyLandscape: Boolean,
    loadProfile: (keyCount: Int, isLandscape: Boolean) -> kotlinx.coroutines.flow.Flow<HitboxProfile>,
    onSaveProfile: (HitboxProfile) -> Unit,
    onResetProfile: (keyCount: Int, isLandscape: Boolean) -> Unit,
    onUpdateConfig: ((GameplayConfig) -> GameplayConfig) -> Unit
) {
    var editKeyCount by remember { mutableIntStateOf(initialKeyCount) }
    var testMultitouchMode by remember { mutableStateOf(false) }

    val savedProfile by remember(editKeyCount, isCurrentlyLandscape, config.hitboxScale) {
        loadProfile(editKeyCount, isCurrentlyLandscape)
    }.collectAsState(
        initial = HitboxLayoutGenerator.generateDefault(editKeyCount, isCurrentlyLandscape, config.hitboxScale)
    )

    var editableProfile by remember(savedProfile) { mutableStateOf(savedProfile) }
    var selectedLane by remember(editKeyCount) { mutableIntStateOf(0) }
    var activeTestLanes by remember { mutableStateOf(setOf<Int>()) }
    var activeFingerDots by remember { mutableStateOf<Map<PointerId, Offset>>(emptyMap()) }
    var maxSimultaneousFingers by remember { mutableIntStateOf(0) }

    val density = LocalDensity.current
    val edgeGuardPx = with(density) { config.edgeGuardDp.dp.toPx() }
    val textMeasurer = rememberTextMeasurer()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mode & KeyCount Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !testMultitouchMode,
                onClick = { testMultitouchMode = false },
                label = { Text("Arrastrar Zonas") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            FilterChip(
                selected = testMultitouchMode,
                onClick = { testMultitouchMode = true; maxSimultaneousFingers = 0 },
                label = { Text("Test 10+ Dedos") },
                leadingIcon = { Icon(Icons.Default.Fingerprint, contentDescription = null) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("hitbox_test_multitouch_chip")
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = {
                    onResetProfile(editKeyCount, isCurrentlyLandscape)
                    editableProfile = HitboxLayoutGenerator.generateDefault(
                        editKeyCount,
                        isCurrentlyLandscape,
                        config.hitboxScale
                    )
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = "Restablecer diseño", tint = SolarGold)
            }
        }

        // Key Count Slider 1K-18K
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceCard)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Teclas: ${editKeyCount}K", style = MaterialTheme.typography.titleMedium, color = NeonCyan)
                Text(
                    text = if (editKeyCount >= 10) "Split automático 2 filas" else "Fila única inferior",
                    style = MaterialTheme.typography.labelSmall,
                    color = SolarGold
                )
            }
            Slider(
                value = editKeyCount.toFloat(),
                onValueChange = { editKeyCount = it.roundToInt().coerceIn(1, 18) },
                valueRange = 1f..18f,
                steps = 16
            )
        }

        // Interactive Preview Canvas (Drag to reposition or Test 10+ finger multitouch!)
        var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCurrentlyLandscape) 220.dp else 320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(DeepSpace)
                .border(1.5.dp, if (testMultitouchMode) ElectricLime else BorderSubtle, RoundedCornerShape(18.dp))
                .onSizeChanged { canvasSize = it }
                .then(
                    if (testMultitouchMode) {
                        Modifier.rhythmMultitouch(
                            hitboxProfile = editableProfile,
                            slideTouchEnabled = config.slideTouchEnabled,
                            edgeGuardPx = edgeGuardPx,
                            onLaneDown = { lane -> activeTestLanes = activeTestLanes + lane },
                            onLaneUp = { lane -> activeTestLanes = activeTestLanes - lane },
                            onActivePointersChanged = { map ->
                                activeFingerDots = map
                                if (map.size > maxSimultaneousFingers) {
                                    maxSimultaneousFingers = map.size
                                }
                            }
                        )
                    } else {
                        Modifier.pointerInput(editableProfile, canvasSize) {
                            var draggingLane: Int? = null
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val nx = offset.x / canvasSize.width.coerceAtLeast(1)
                                    val ny = offset.y / canvasSize.height.coerceAtLeast(1)
                                    draggingLane = editableProfile.lanes.minByOrNull { rect ->
                                        kotlin.math.hypot(nx - rect.centerX, ny - rect.centerY)
                                    }?.lane
                                    draggingLane?.let { selectedLane = it }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val laneIdx = draggingLane ?: return@detectDragGestures
                                    val dx = dragAmount.x / canvasSize.width.coerceAtLeast(1)
                                    val dy = dragAmount.y / canvasSize.height.coerceAtLeast(1)
                                    val updated = editableProfile.lanes.map { rect ->
                                        if (rect.lane == laneIdx) {
                                            rect.copy(
                                                centerX = (rect.centerX + dx).coerceIn(0.05f, 0.95f),
                                                centerY = (rect.centerY + dy).coerceIn(0.12f, 0.94f)
                                            )
                                        } else rect
                                    }
                                    editableProfile = editableProfile.copy(lanes = updated)
                                },
                                onDragEnd = {
                                    onSaveProfile(editableProfile)
                                    draggingLane = null
                                }
                            )
                        }
                    }
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                for (rect in editableProfile.lanes) {
                    val color = LaneColorPalette.colorForLane(rect.lane, editableProfile.keyCount)
                    val isLit = if (testMultitouchMode) rect.lane in activeTestLanes else rect.lane == selectedLane
                    val bw = rect.width * w
                    val bh = rect.height * h
                    val left = rect.centerX * w - bw / 2f
                    val top = rect.centerY * h - bh / 2f
                    val alpha = if (isLit) 0.65f else config.hitboxOpacity.coerceAtLeast(0.22f)

                    when (config.hitboxShape) {
                        HitboxShape.ROUNDED_PAD -> {
                            drawRoundRect(
                                color = color.copy(alpha = alpha * 0.65f),
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(12.dp.toPx())
                            )
                            drawRoundRect(
                                color = if (isLit) Color.White else color,
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(12.dp.toPx()),
                                style = Stroke(width = if (isLit) 2.5.dp.toPx() else 1.2.dp.toPx())
                            )
                        }
                        HitboxShape.CIRCLE -> {
                            val r = min(bw, bh) * 0.48f
                            val c = Offset(rect.centerX * w, rect.centerY * h)
                            drawCircle(color.copy(alpha = alpha * 0.65f), r, c)
                            drawCircle(if (isLit) Color.White else color, r, c, style = Stroke(2.dp.toPx()))
                        }
                        HitboxShape.PILL_KEY -> {
                            val r = min(bw, bh) * 0.45f
                            drawRoundRect(
                                color = color.copy(alpha = alpha * 0.65f),
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(r)
                            )
                            drawRoundRect(
                                color = if (isLit) Color.White else color,
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(r),
                                style = Stroke(2.dp.toPx())
                            )
                        }
                    }

                    val measured = textMeasurer.measure(
                        "${rect.lane + 1}",
                        TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    )
                    drawText(
                        measured,
                        topLeft = Offset(
                            rect.centerX * w - measured.size.width / 2f,
                            rect.centerY * h - measured.size.height / 2f
                        )
                    )
                }

                // Draw live finger indicators in multitouch test mode
                activeFingerDots.values.forEach { pos ->
                    drawCircle(
                        color = ElectricLime.copy(alpha = 0.45f),
                        radius = 24.dp.toPx(),
                        center = pos
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 8.dp.toPx(),
                        center = pos
                    )
                }
            }

            // Status banner overlay inside preview
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(VoidBlack.copy(alpha = 0.78f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (testMultitouchMode) {
                        "Dedos activos: ${activeFingerDots.size} (Máx: $maxSimultaneousFingers)"
                    } else {
                        "Arrastra cualquier zona · Carril ${selectedLane + 1} seleccionado"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (testMultitouchMode) ElectricLime else NeonCyan
                )
            }
        }

        // Appearance & Behavior Sliders
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceCard)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Forma de Hitbox", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HitboxShape.entries.forEach { shape ->
                    FilterChip(
                        selected = config.hitboxShape == shape,
                        onClick = { onUpdateConfig { it.copy(hitboxShape = shape) } },
                        label = { Text(shape.label) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Text(
                "Opacidad: ${(config.hitboxOpacity * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Slider(
                value = config.hitboxOpacity,
                onValueChange = { v -> onUpdateConfig { it.copy(hitboxOpacity = v) } },
                valueRange = 0.05f..0.85f
            )

            Text(
                "Tamaño Global: ${String.format(Locale.US, "%.2fx", config.hitboxScale)}",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Slider(
                value = config.hitboxScale,
                onValueChange = { v ->
                    onUpdateConfig { it.copy(hitboxScale = v) }
                    val regenerated = HitboxLayoutGenerator.generateDefault(editKeyCount, isCurrentlyLandscape, v)
                    editableProfile = regenerated
                    onSaveProfile(regenerated)
                },
                valueRange = 0.70f..1.40f
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Toque deslizante", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        "Desliza entre teclas sin levantar el dedo",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = config.slideTouchEnabled,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(slideTouchEnabled = checked) } }
                )
            }
        }
    }
}

@Composable
private fun AudioTouchCalibrationTab(
    config: GameplayConfig,
    onUpdateConfig: ((GameplayConfig) -> GameplayConfig) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val audioEngine = remember { SynthAudioEngine() }
    val haptic = remember(context) { HapticFeedbackHelper(context) }

    var isRunning by remember { mutableStateOf(false) }
    var beatFlash by remember { mutableStateOf(false) }
    val measuredOffsets = remember { mutableStateListOf<Double>() }
    var measuredSuggestionMs by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(Unit) {
        onDispose { audioEngine.stop() }
    }

    LaunchedEffect(isRunning) {
        if (isRunning) {
            audioEngine.startCalibrationMetronome(config.hitsoundVolume.coerceAtLeast(0.7f))
            while (true) {
                withFrameNanos {
                    val ms = audioEngine.getPlaybackTimeMs()
                    val phase = ((ms % 500.0) + 500.0) % 500.0
                    beatFlash = phase < 90.0
                }
            }
        } else {
            audioEngine.stop()
            beatFlash = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Toca el pad al ritmo del metrónomo (120 BPM) para medir tu latencia combinada de audio y pantalla táctil.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary
        )

        // Start/Stop Metronome
        Button(
            onClick = {
                if (!isRunning) {
                    measuredOffsets.clear()
                    measuredSuggestionMs = null
                }
                isRunning = !isRunning
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("calib_toggle_metronome"),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) CrimsonAlert else NeonCyan,
                contentColor = if (isRunning) TextPrimary else VoidBlack
            )
        ) {
            Text(
                if (isRunning) "Detener Metrónomo" else "Iniciar Metrónomo 120 BPM",
                fontWeight = FontWeight.Bold
            )
        }

        // Big Calibration Tap Pad
        Box(
            modifier = Modifier
                .size(190.dp)
                .clip(CircleShape)
                .background(if (beatFlash) NeonCyan.copy(alpha = 0.45f) else SurfaceCard)
                .border(3.dp, if (beatFlash) Color.White else HotMagenta, CircleShape)
                .pointerInput(isRunning) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            for (c in ev.changes) {
                                if (c.pressed && !c.previousPressed && isRunning) {
                                    val ms = audioEngine.getPlaybackTimeMs()
                                    val mod = ((ms % 500.0) + 500.0) % 500.0
                                    val signed = if (mod > 250.0) mod - 500.0 else mod
                                    measuredOffsets.add(signed)
                                    if (measuredOffsets.size > 16) measuredOffsets.removeAt(0)
                                    measuredSuggestionMs = measuredOffsets.average().roundToInt()
                                    haptic.pulseNoteHit(config.hapticStrength)
                                    c.consume()
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isRunning) "TOCA AQUÍ" else "LISTO",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "${measuredOffsets.size} toques",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan
                )
            }
        }

        val suggested = measuredSuggestionMs
        if (suggested != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Offset medido", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Text("${if (suggested >= 0) "+" else ""}$suggested ms", style = MaterialTheme.typography.headlineMedium, color = ElectricLime)
                    }
                    Button(
                        onClick = { onUpdateConfig { it.copy(audioOffsetMs = suggested.coerceIn(-250, 250)) } },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Aplicar")
                    }
                }
            }
        }

        // Manual Audio & Touch Offset Steppers
        OffsetControlCard(
            title = "Offset de Audio",
            subtitle = "Compensa latencia Bluetooth / altavoz",
            valueMs = config.audioOffsetMs,
            range = -250..250,
            onChange = { next -> onUpdateConfig { it.copy(audioOffsetMs = next) } }
        )

        OffsetControlCard(
            title = "Offset Táctil",
            subtitle = "Compensa latencia de digitalizador de pantalla",
            valueMs = config.touchOffsetMs,
            range = -150..150,
            onChange = { next -> onUpdateConfig { it.copy(touchOffsetMs = next) } }
        )
    }
}

@Composable
private fun OffsetControlCard(
    title: String,
    subtitle: String,
    valueMs: Int,
    range: IntRange,
    onChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Text(
                text = "${if (valueMs >= 0) "+" else ""}$valueMs ms",
                style = MaterialTheme.typography.titleLarge,
                color = NeonCyan
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onChange((valueMs - 5).coerceIn(range)) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text("-5 ms") }
            OutlinedButton(
                onClick = { onChange(0) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text("0 ms") }
            OutlinedButton(
                onClick = { onChange((valueMs + 5).coerceIn(range)) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text("+5 ms") }
        }
    }
}

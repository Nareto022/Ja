package com.example.ui.gameplay

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.audio.HapticFeedbackHelper
import com.example.engine.audio.SynthAudioEngine
import com.example.engine.gameplay.GameplayEngine
import com.example.engine.model.RunResult
import com.example.engine.model.SongChart
import com.example.engine.settings.GameplayConfig
import com.example.engine.settings.HitboxProfile
import com.example.engine.timing.TimingEngine
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun GameplayScreen(
    chart: SongChart,
    config: GameplayConfig,
    hitboxProfile: HitboxProfile,
    onOpenCalibration: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val edgeGuardPx = with(density) { config.edgeGuardDp.dp.toPx() }

    val audioEngine = remember { SynthAudioEngine() }
    val hapticHelper = remember(context) { HapticFeedbackHelper(context) }

    var restartSeed by remember { mutableIntStateOf(0) }
    val timingEngine = remember(chart) {
        TimingEngine(chart.bpmSegments, chart.svSegments, chart.stops)
    }
    val gameplayEngine = remember(chart, config.autoplayEnabled, config.noFailPractice, restartSeed) {
        GameplayEngine(
            chart = chart,
            autoplayEnabled = config.autoplayEnabled,
            noFailPractice = config.noFailPractice
        )
    }

    var isPaused by remember { mutableStateOf(false) }
    var runResult by remember { mutableStateOf<RunResult?>(null) }
    var songTimeMs by remember { mutableDoubleStateOf(-1800.0) }
    var frameTick by remember { mutableLongStateOf(0L) }
    var activeFingerCount by remember { mutableIntStateOf(0) }

    val focusRequester = remember { FocusRequester() }

    BackHandler {
        if (runResult != null) {
            onExit()
        } else {
            isPaused = !isPaused
            if (isPaused) audioEngine.pause() else audioEngine.resume()
        }
    }

    // Start low-latency AudioTrack for this chart
    DisposableEffect(chart, restartSeed) {
        runResult = null
        isPaused = false
        audioEngine.startChartAudio(
            chart = chart,
            timingEngine = timingEngine,
            initialMusicVolume = config.musicVolume,
            initialHitsoundVolume = config.hitsoundVolume
        )
        onDispose {
            audioEngine.stop()
        }
    }

    // Sync live volume tweaks
    LaunchedEffect(config.musicVolume, config.hitsoundVolume) {
        audioEngine.musicVolume = config.musicVolume
        audioEngine.hitsoundVolume = config.hitsoundVolume
    }

    // Frame loop synchronized with hardware AudioTrack clock
    LaunchedEffect(chart, restartSeed, isPaused, runResult != null) {
        if (!isPaused && runResult == null) {
            focusRequester.requestFocus()
            while (true) {
                withFrameNanos {
                    val rawAudioMs = audioEngine.getPlaybackTimeMs()
                    val adjustedMs = rawAudioMs - config.audioOffsetMs
                    songTimeMs = adjustedMs
                    gameplayEngine.step(adjustedMs)

                    // Trigger hitsounds + haptics for newly registered hits
                    val events = gameplayEngine.drainFeedbackEvents()
                    for (ev in events) {
                        when (ev) {
                            is GameplayEngine.FeedbackEvent.NoteHit -> {
                                audioEngine.triggerHitSound(SynthAudioEngine.HitSfxType.TAP)
                                hapticHelper.pulseNoteHit(config.hapticStrength)
                            }
                            is GameplayEngine.FeedbackEvent.HoldTick -> {
                                audioEngine.triggerHitSound(SynthAudioEngine.HitSfxType.HOLD_TICK)
                            }
                            is GameplayEngine.FeedbackEvent.MineExploded -> {
                                audioEngine.triggerHitSound(SynthAudioEngine.HitSfxType.MINE_HIT)
                                hapticHelper.pulseMine(config.hapticStrength)
                            }
                        }
                    }

                    frameTick++

                    if (gameplayEngine.failed || gameplayEngine.songFinished) {
                        audioEngine.stop()
                        runResult = gameplayEngine.buildRunResult()
                    }
                }
            }
        }
    }

    // Optional physical keyboard lane bindings for PC / external keyboards (up to 18K)
    val keyMap = remember(chart.keyCount) { defaultKeyboardMapping(chart.keyCount) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(VoidBlack, DeepSpace, VoidBlack))
            )
            .then(if (config.lockSystemGestures) Modifier.systemGestureExclusion() else Modifier)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val lane = keyMap[keyEvent.nativeKeyEvent.keyCode] ?: return@onPreviewKeyEvent false
                if (isPaused || runResult != null) return@onPreviewKeyEvent false
                val inputMs = songTimeMs - config.touchOffsetMs
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                    gameplayEngine.onLaneDown(lane, inputMs)
                    true
                } else if (keyEvent.type == KeyEventType.KeyUp) {
                    gameplayEngine.onLaneUp(lane, inputMs)
                    true
                } else false
            }
            .rhythmMultitouch(
                hitboxProfile = hitboxProfile,
                slideTouchEnabled = config.slideTouchEnabled,
                edgeGuardPx = edgeGuardPx,
                onLaneDown = { lane ->
                    if (!isPaused && runResult == null) {
                        val inputMs = songTimeMs - config.touchOffsetMs
                        gameplayEngine.onLaneDown(lane, inputMs)
                    }
                },
                onLaneUp = { lane ->
                    if (!isPaused && runResult == null) {
                        val inputMs = songTimeMs - config.touchOffsetMs
                        gameplayEngine.onLaneUp(lane, inputMs)
                    }
                },
                onActivePointersChanged = { pointers: Map<PointerId, Offset> ->
                    activeFingerCount = pointers.size
                }
            )
    ) {
        // Playfield Canvas
        PlayfieldCanvas(
            engine = gameplayEngine,
            timingEngine = timingEngine,
            config = config,
            hitboxProfile = hitboxProfile,
            songTimeMs = songTimeMs,
            frameTick = frameTick
        )

        // Top StepMania-style HUD
        TopGameplayHud(
            chart = chart,
            timingEngine = timingEngine,
            gameplayEngine = gameplayEngine,
            songTimeMs = songTimeMs,
            activeFingerCount = activeFingerCount,
            onPauseClick = {
                isPaused = true
                audioEngine.pause()
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        // Center Combo & Judgment Popup (Stealth Autoplay: NEVER displays Autoplay/Botplay text!)
        CenterJudgmentHud(
            engine = gameplayEngine,
            modifier = Modifier.align(Alignment.Center)
        )

        // Pause Overlay
        AnimatedVisibility(
            visible = isPaused && runResult == null,
            enter = fadeIn(spring()),
            exit = fadeOut(spring())
        ) {
            PauseOverlay(
                chartTitle = chart.title,
                onResume = {
                    isPaused = false
                    audioEngine.resume()
                },
                onRestart = {
                    isPaused = false
                    restartSeed++
                },
                onOpenCalibration = {
                    audioEngine.stop()
                    onOpenCalibration()
                },
                onExit = {
                    audioEngine.stop()
                    onExit()
                }
            )
        }

        // End-of-song Results Overlay
        val finalResult = runResult
        if (finalResult != null) {
            ResultsOverlay(
                result = finalResult,
                onRetry = { restartSeed++ },
                onExit = onExit
            )
        }
    }
}

@Composable
private fun TopGameplayHud(
    chart: SongChart,
    timingEngine: TimingEngine,
    gameplayEngine: GameplayEngine,
    songTimeMs: Double,
    activeFingerCount: Int,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timingState = timingEngine.stateAtTimeMs(songTimeMs)
    val progress = (songTimeMs / chart.durationMs).toFloat().coerceIn(0f, 1f)
    val healthColor = when {
        gameplayEngine.health > 0.65f -> ElectricLime
        gameplayEngine.health > 0.30f -> NeonCyan
        else -> CrimsonAlert
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Song Progress Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(NeonCyan, HotMagenta)))
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // StepMania Life Bar + Meta
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(gameplayEngine.health)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(listOf(healthColor.copy(alpha = 0.7f), healthColor))
                            )
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${chart.keyCount}K · ${timingState.bpm.toInt()} BPM",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (timingState.isStopped) SolarGold else TextSecondary
                    )
                    if (timingState.isStopped) {
                        Text(
                            text = "STOP",
                            style = MaterialTheme.typography.labelSmall,
                            color = VoidBlack,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SolarGold)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    if (activeFingerCount > 0) {
                        Text(
                            text = "${activeFingerCount}T",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan
                        )
                    }
                }
            }

            // Score & Accuracy
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = String.format(Locale.US, "%07d", gameplayEngine.score),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Text(
                    text = String.format(Locale.US, "%.2f%%", gameplayEngine.accuracyPercent()),
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan
                )
            }

            // Pause button (>=48dp touch target)
            IconButton(
                onClick = onPauseClick,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceCard.copy(alpha = 0.85f))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .testTag("gameplay_pause_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Pause,
                    contentDescription = "Pausar partida",
                    tint = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun CenterJudgmentHud(
    engine: GameplayEngine,
    modifier: Modifier = Modifier
) {
    val popup = engine.latestPopup ?: return
    Column(
        modifier = modifier.padding(bottom = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (engine.combo >= 2) {
            Text(
                text = engine.combo.toString(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White
            )
            Text(
                text = "COMBO",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Spacer(Modifier.height(6.dp))
        }

        Text(
            text = popup.judgment.displayName,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            ),
            color = popup.judgment.color
        )

        val ms = popup.offsetMs
        if (ms != null) {
            val tag = if (ms < 0) "EARLY" else "LATE"
            Text(
                text = String.format(Locale.US, "%+.0f ms %s", ms, tag),
                style = MaterialTheme.typography.labelSmall,
                color = if (ms < 0) NeonCyan else HotMagenta
            )
        }
    }
}

@Composable
private fun PauseOverlay(
    chartTitle: String,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onOpenCalibration: () -> Unit,
    onExit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack.copy(alpha = 0.86f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceCard)
                .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PAUSA", style = MaterialTheme.typography.headlineMedium, color = NeonCyan)
            Text(chartTitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Spacer(Modifier.height(4.dp))

            Button(
                onClick = onResume,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("pause_resume_button"),
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = VoidBlack)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Reanudar", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onRestart,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("pause_restart_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Reiniciar")
            }

            OutlinedButton(
                onClick = onOpenCalibration,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("pause_hitbox_button")
            ) {
                Icon(Icons.Default.Tune, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Hitbox y Calibración")
            }

            TextButton(
                onClick = onExit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pause_exit_button")
            ) {
                Text("Salir al Hub", color = CrimsonAlert)
            }
        }
    }
}

private fun defaultKeyboardMapping(keyCount: Int): Map<Int, Int> {
    val keys4 = intArrayOf(KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_K)
    if (keyCount == 4) return keys4.withIndex().associate { (lane, code) -> code to lane }
    val keys18 = intArrayOf(
        KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_R,
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_F,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_SEMICOLON,
        KeyEvent.KEYCODE_U, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_P,
        KeyEvent.KEYCODE_SLASH
    )
    return (0 until keyCount.coerceAtMost(18)).associate { lane -> keys18[lane] to lane }
}

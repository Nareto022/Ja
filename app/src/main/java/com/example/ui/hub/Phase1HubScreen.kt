package com.example.ui.hub

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.model.SongChart
import com.example.engine.settings.GameplayConfig
import com.example.engine.settings.HapticStrength
import com.example.engine.settings.PlayOrientation
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun Phase1HubScreen(
    charts: List<SongChart>,
    sandboxKeyCount: Int,
    config: GameplayConfig,
    onSandboxKeyCountChange: (Int) -> Unit,
    onPlayChart: (SongChart) -> Unit,
    onPlaySandbox: () -> Unit,
    onOpenCalibration: (Int) -> Unit,
    onUpdateConfig: ((GameplayConfig) -> GameplayConfig) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val isWide = maxWidth >= 720.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Banner
            HeroHeaderCard(
                onOpenCalibration = { onOpenCalibration(sandboxKeyCount) }
            )

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1.2f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChartSelectionSection(
                            charts = charts,
                            sandboxKeyCount = sandboxKeyCount,
                            onSandboxKeyCountChange = onSandboxKeyCountChange,
                            onPlayChart = onPlayChart,
                            onPlaySandbox = onPlaySandbox
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickModifiersPanel(config = config, onUpdateConfig = onUpdateConfig)
                    }
                }
            } else {
                ChartSelectionSection(
                    charts = charts,
                    sandboxKeyCount = sandboxKeyCount,
                    onSandboxKeyCountChange = onSandboxKeyCountChange,
                    onPlayChart = onPlayChart,
                    onPlaySandbox = onPlaySandbox
                )
                QuickModifiersPanel(config = config, onUpdateConfig = onUpdateConfig)
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HeroHeaderCard(
    onOpenCalibration: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hero_banner),
            contentDescription = "Escenario arcade de PulseStep",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            VoidBlack.copy(alpha = 0.92f),
                            VoidBlack.copy(alpha = 0.65f),
                            VoidBlack.copy(alpha = 0.35f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.phase_one_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = VoidBlack,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NeonCyan)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )

                FilledTonalButton(
                    onClick = onOpenCalibration,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("hub_hitbox_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = SurfaceElevated.copy(alpha = 0.92f),
                        contentColor = NeonCyan
                    )
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Hitbox & Offset", fontWeight = FontWeight.Bold)
                }
            }

            Column {
                Text(
                    text = stringResource(R.string.playtest_hub_title),
                    style = MaterialTheme.typography.displayLarge,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.playtest_hub_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ChartSelectionSection(
    charts: List<SongChart>,
    sandboxKeyCount: Int,
    onSandboxKeyCountChange: (Int) -> Unit,
    onPlayChart: (SongChart) -> Unit,
    onPlaySandbox: () -> Unit
) {
    Text(
        text = "PISTAS DE PRUEBA (4K – 18K)",
        style = MaterialTheme.typography.labelLarge,
        color = NeonCyan
    )

    charts.forEach { chart ->
        ChartPlayCard(
            chart = chart,
            onPlay = { onPlayChart(chart) }
        )
    }

    // Custom 1K-18K Sandbox Generator Card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, NeonCyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Sandbox Dinámico ${sandboxKeyCount}K",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = if (sandboxKeyCount >= 10) {
                        "Split automático 2 filas · 10+ dedos"
                    } else {
                        "Ajuste automático de carriles y notas"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Button(
                onClick = onPlaySandbox,
                modifier = Modifier.heightIn(min = 48.dp).testTag("play_sandbox_button"),
                colors = ButtonDefaults.buttonColors(containerColor = HotMagenta, contentColor = TextPrimary)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Probar Sandbox")
                Spacer(Modifier.width(4.dp))
                Text("PROBAR", fontWeight = FontWeight.Bold)
            }
        }

        Slider(
            value = sandboxKeyCount.toFloat(),
            onValueChange = { onSandboxKeyCountChange(it.roundToInt()) },
            valueRange = 1f..18f,
            steps = 16
        )
    }
}

@Composable
private fun ChartPlayCard(
    chart: SongChart,
    onPlay: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 58.dp, height = 54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(chart.accentColor.copy(alpha = 0.16f))
                .border(1.5.dp, chart.accentColor, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${chart.keyCount}K",
                style = MaterialTheme.typography.titleLarge,
                color = chart.accentColor
            )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = chart.title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = chart.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${chart.baseBpm.toInt()} BPM · Nv.${chart.difficultyLevel} · ${chart.notes.size} notas",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }

        Button(
            onClick = onPlay,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("play_chart_${chart.id}"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = chart.accentColor,
                contentColor = if (chart.accentColor == ElectricViolet || chart.accentColor == HotMagenta) TextPrimary else VoidBlack
            )
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Jugar ${chart.title}")
            Spacer(Modifier.width(4.dp))
            Text("JUGAR", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun QuickModifiersPanel(
    config: GameplayConfig,
    onUpdateConfig: ((GameplayConfig) -> GameplayConfig) -> Unit
) {
    Text(
        text = "AJUSTES DE GAMEPLAY Y TÁCTIL",
        style = MaterialTheme.typography.labelLarge,
        color = HotMagenta
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Scroll Speed
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Velocidad de Scroll", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                text = String.format(Locale.US, "%.2fx", config.scrollSpeed),
                style = MaterialTheme.typography.labelLarge,
                color = NeonCyan
            )
        }
        Slider(
            value = config.scrollSpeed,
            onValueChange = { v -> onUpdateConfig { it.copy(scrollSpeed = (v * 20).roundToInt() / 20f) } },
            valueRange = 1.0f..3.8f
        )

        // Orientation selector
        Text("Orientación en Tiempo Real", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayOrientation.entries.forEach { orient ->
                FilterChip(
                    selected = config.orientation == orient,
                    onClick = { onUpdateConfig { it.copy(orientation = orient) } },
                    label = { Text(orient.label) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        // Scroll Direction & Middlescroll
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = config.downscroll,
                onClick = { onUpdateConfig { it.copy(downscroll = true) } },
                label = { Text("Downscroll") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            FilterChip(
                selected = !config.downscroll,
                onClick = { onUpdateConfig { it.copy(downscroll = false) } },
                label = { Text("Upscroll") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            FilterChip(
                selected = config.middlescroll,
                onClick = { onUpdateConfig { it.copy(middlescroll = !it.middlescroll) } },
                label = { Text("Middlescroll") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }

        // Haptic strength
        Text("Vibración Háptica", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HapticStrength.entries.forEach { h ->
                FilterChip(
                    selected = config.hapticStrength == h,
                    onClick = { onUpdateConfig { it.copy(hapticStrength = h) } },
                    label = { Text(h.label) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        // Toggles
        ToggleRow(
            title = "Toque deslizante",
            subtitle = "Cambiar de carril deslizando el dedo",
            checked = config.slideTouchEnabled,
            onCheckedChange = { c -> onUpdateConfig { it.copy(slideTouchEnabled = c) } }
        )
        ToggleRow(
            title = "Modo Práctica (No-Fail)",
            subtitle = "La barra de vida no termina la partida",
            checked = config.noFailPractice,
            onCheckedChange = { c -> onUpdateConfig { it.copy(noFailPractice = c) } }
        )
        ToggleRow(
            title = "Autoplay (Modo Sigiloso)",
            subtitle = "Oculta la etiqueta Botplay/Autoplay en partida",
            checked = config.autoplayEnabled,
            onCheckedChange = { c -> onUpdateConfig { it.copy(autoplayEnabled = c) } }
        )
        ToggleRow(
            title = "Bloquear gestos del sistema",
            subtitle = "Evita salidas accidentales por bordes",
            checked = config.lockSystemGestures,
            onCheckedChange = { c -> onUpdateConfig { it.copy(lockSystemGestures = c) } }
        )

        // Separate Volumes
        Text(
            "Volumen Música: ${(config.musicVolume * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        Slider(
            value = config.musicVolume,
            onValueChange = { v -> onUpdateConfig { it.copy(musicVolume = v) } },
            valueRange = 0f..1f
        )

        Text(
            "Volumen Hitsounds: ${(config.hitsoundVolume * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        Slider(
            value = config.hitsoundVolume,
            onValueChange = { v -> onUpdateConfig { it.copy(hitsoundVolume = v) } },
            valueRange = 0f..1f
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

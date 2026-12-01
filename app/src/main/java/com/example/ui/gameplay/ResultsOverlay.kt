package com.example.ui.gameplay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.HitTimingSample
import com.example.engine.model.Judgment
import com.example.engine.model.RunResult
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun ResultsOverlay(
    result: RunResult,
    onRetry: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack.copy(alpha = 0.92f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceCard)
                .border(1.dp, BorderSubtle, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header: Grade + Title + Accuracy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (result.failed) "TRACK FAILED" else "STAGE CLEAR",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (result.failed) CrimsonAlert else NeonCyan
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = result.chartTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "${result.keyCount}K · Combo Máx ${result.maxCombo}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(result.grade.color.copy(alpha = 0.35f), DeepSpace)
                            )
                        )
                        .border(2.5.dp, result.grade.color, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = result.grade.label,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = if (result.grade.label.length >= 3) 24.sp else 34.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = result.grade.color
                    )
                }
            }

            // Score & Accuracy summary cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricBox(
                    label = "PRECISIÓN",
                    value = String.format(Locale.US, "%.2f%%", result.accuracyPercent),
                    accent = NeonCyan,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "PUNTAJE",
                    value = String.format(Locale.US, "%,d", result.score),
                    accent = SolarGold,
                    modifier = Modifier.weight(1f)
                )
            }

            // Judgment Breakdown
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSpace)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "DESGLOSE DE JUICIOS",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                val totalHits = (result.marvelousCount + result.perfectCount + result.greatCount +
                    result.goodCount + result.booCount + result.missCount).coerceAtLeast(1)

                JudgmentBarRow("MARVELOUS", result.marvelousCount, totalHits, JudgeMarvelous)
                JudgmentBarRow("PERFECT", result.perfectCount, totalHits, JudgePerfect)
                JudgmentBarRow("GREAT", result.greatCount, totalHits, JudgeGreat)
                JudgmentBarRow("GOOD", result.goodCount, totalHits, JudgeGood)
                JudgmentBarRow("BOO", result.booCount, totalHits, JudgeBoo)
                JudgmentBarRow("MISS", result.missCount, totalHits, JudgeMiss)
                if (result.minesHit > 0) {
                    Text(
                        text = "Minas detonadas: ${result.minesHit}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CrimsonAlert
                    )
                }
            }

            // Timing Scatter Graph
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSpace)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "GRÁFICA DE TIMING (-180ms / +180ms)",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    val meanMs = if (result.timingSamples.isNotEmpty()) {
                        result.timingSamples.map { it.offsetMs }.average()
                    } else 0.0
                    Text(
                        text = String.format(Locale.US, "Prom: %+.1f ms", meanMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = NeonCyan
                    )
                }

                TimingScatterCanvas(
                    samples = result.timingSamples,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )
            }

            // Action Buttons (min 48dp touch height)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onExit,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("results_exit_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    Spacer(Modifier.width(8.dp))
                    Text("Volver")
                }

                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("results_retry_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = VoidBlack)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reintentar")
                    Spacer(Modifier.width(8.dp))
                    Text("Reintentar", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(DeepSpace)
            .padding(12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.headlineMedium, color = accent)
    }
}

@Composable
private fun JudgmentBarRow(label: String, count: Int, total: Int, color: Color) {
    val ratio = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.width(82.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio)
                    .fillMaxHeight()
                    .background(color)
            )
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = TextPrimary,
            modifier = Modifier.width(36.dp)
        )
    }
}

@Composable
private fun TimingScatterCanvas(
    samples: List<HitTimingSample>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        // Center 0ms line
        drawLine(
            color = TextSecondary.copy(alpha = 0.5f),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 2f
        )
        // ±45ms Perfect guide lines
        val perfectOffsetPx = (45f / 180f) * (h / 2f)
        drawLine(
            color = JudgePerfect.copy(alpha = 0.28f),
            start = Offset(0f, midY - perfectOffsetPx),
            end = Offset(w, midY - perfectOffsetPx),
            strokeWidth = 1f
        )
        drawLine(
            color = JudgePerfect.copy(alpha = 0.28f),
            start = Offset(0f, midY + perfectOffsetPx),
            end = Offset(w, midY + perfectOffsetPx),
            strokeWidth = 1f
        )

        if (samples.isEmpty()) return@Canvas
        val minT = samples.minOf { it.songTimeMs }
        val maxT = (samples.maxOf { it.songTimeMs } - minT).coerceAtLeast(1.0)

        for (sample in samples) {
            val x = (((sample.songTimeMs - minT) / maxT) * w).toFloat().coerceIn(2f, w - 2f)
            val normOffset = (sample.offsetMs / 180.0).toFloat().coerceIn(-1f, 1f)
            val y = midY + normOffset * (h * 0.45f)
            drawCircle(
                color = sample.judgment.color,
                radius = 3.2.dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}

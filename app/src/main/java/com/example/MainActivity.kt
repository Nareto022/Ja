package com.example

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.settings.HitboxLayoutGenerator
import com.example.engine.settings.PlayOrientation
import com.example.ui.calibration.HitboxEditorAndCalibrationScreen
import com.example.ui.gameplay.GameplayScreen
import com.example.ui.hub.Phase1HubScreen
import com.example.ui.theme.PulseStepTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PulseStepTheme {
                PulseStepRoot()
            }
        }
    }
}
@Composable
fun PulseStepRoot(vm: MainViewModel = viewModel()) {
    val config by vm.config.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    val sandboxKeyCount by vm.sandboxKeyCount.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context as? Activity
    val configuration = LocalConfiguration.current
    val isCurrentlyLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    LaunchedEffect(config.orientation, screen, config.lockSystemGestures) {
        if (activity != null) {
            activity.requestedOrientation = when (config.orientation) {
                PlayOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                PlayOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                PlayOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }

            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            if (screen is AppScreen.Playing && config.lockSystemGestures) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    when (val current = screen) {
        is AppScreen.Hub -> {
            val imported by vm.importedCharts.collectAsStateWithLifecycle()
            val status by vm.importStatus.collectAsStateWithLifecycle()
            val picker = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) vm.importFile(uri) }

            Box {
                Phase1HubScreen(
                    charts = vm.builtInCharts + imported,
                    sandboxKeyCount = sandboxKeyCount,
                    config = config,
                    onSandboxKeyCountChange = vm::setSandboxKeyCount,
                    onPlayChart = vm::startChart,
                    onPlaySandbox = vm::startSandboxChart,
                    onOpenCalibration = { kc -> vm.openCalibration(kc, null) },
                    onUpdateConfig = vm::updateConfig
                )
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                ) { Text(status ?: "Importar .osz / .sm") }
            }
        }

        is AppScreen.Playing -> {
            val profile by remember(current.chart.keyCount, isCurrentlyLandscape, config.hitboxScale) {
                vm.hitboxProfileFlow(current.chart.keyCount, isCurrentlyLandscape)
            }.collectAsStateWithLifecycle(
                initialValue = HitboxLayoutGenerator.generateDefault(
                    current.chart.keyCount,
                    isCurrentlyLandscape,
                    config.hitboxScale
                )
            )

            GameplayScreen(
                chart = current.chart,
                config = config,
                hitboxProfile = profile,
                onOpenCalibration = {
                    vm.openCalibration(current.chart.keyCount, current.chart)
                },
                onExit = vm::exitToHub
            )
        }

        is AppScreen.HitboxCalibration -> {
            HitboxEditorAndCalibrationScreen(
                initialKeyCount = current.keyCount,
                config = config,
                isCurrentlyLandscape = isCurrentlyLandscape,
                loadProfile = vm::hitboxProfileFlow,
                onSaveProfile = vm::saveHitboxProfile,
                onResetProfile = vm::resetHitboxProfile,
                onUpdateConfig = vm::updateConfig,
                onBack = vm::navigateBackFromCalibration
            )
        }
    }
}

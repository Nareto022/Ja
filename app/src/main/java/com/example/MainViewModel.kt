package com.example

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.importer.SongLibrary
import com.example.engine.model.SongChart
import com.example.engine.settings.GameplayConfig
import com.example.engine.settings.HitboxProfile
import com.example.engine.settings.SettingsRepository
import com.example.engine.timing.SampleCharts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AppScreen {
    data object Hub : AppScreen
    data class Playing(val chart: SongChart) : AppScreen
    data class HitboxCalibration(val keyCount: Int, val returnToChart: SongChart? = null) : AppScreen
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SettingsRepository(application.applicationContext)

    val builtInCharts: List<SongChart> = SampleCharts.getBuiltInCharts()

    private val library = SongLibrary(application.applicationContext)
    private val _importedCharts = MutableStateFlow<List<SongChart>>(emptyList())
    val importedCharts: StateFlow<List<SongChart>> = _importedCharts.asStateFlow()
    private val _importStatus = MutableStateFlow<String?>(null)
    val importStatus: StateFlow<String?> = _importStatus.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) { _importedCharts.value = library.loadAll() }
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch {
            _importStatus.value = "Importando..."
            val added = withContext(Dispatchers.IO) {
                runCatching { library.importUri(uri) }.getOrDefault(0)
            }
            _importedCharts.value = withContext(Dispatchers.IO) { library.loadAll() }
            _importStatus.value =
                if (added > 0) "Se añadieron $added charts" else "No se encontraron charts compatibles"
        }
    }

    val config: StateFlow<GameplayConfig> = repository.configFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GameplayConfig()
        )

    private val _screen = MutableStateFlow<AppScreen>(AppScreen.Hub)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _sandboxKeyCount = MutableStateFlow(7)
    val sandboxKeyCount: StateFlow<Int> = _sandboxKeyCount.asStateFlow()

    fun setSandboxKeyCount(count: Int) {
        _sandboxKeyCount.value = count.coerceIn(1, 18)
    }

    fun startChart(chart: SongChart) {
        _screen.value = AppScreen.Playing(chart)
    }

    fun startSandboxChart() {
        val chart = SampleCharts.buildCustomSandboxChart(_sandboxKeyCount.value)
        _screen.value = AppScreen.Playing(chart)
    }
    fun openCalibration(keyCount: Int, returnToChart: SongChart? = null) {
        _screen.value = AppScreen.HitboxCalibration(keyCount, returnToChart)
    }

    fun navigateBackFromCalibration() {
        val current = _screen.value
        if (current is AppScreen.HitboxCalibration && current.returnToChart != null) {
            _screen.value = AppScreen.Playing(current.returnToChart)
        } else {
            _screen.value = AppScreen.Hub
        }
    }

    fun exitToHub() {
        _screen.value = AppScreen.Hub
    }

    fun updateConfig(transform: (GameplayConfig) -> GameplayConfig) {
        viewModelScope.launch {
            repository.updateConfig(transform)
        }
    }

    fun hitboxProfileFlow(keyCount: Int, isLandscape: Boolean): Flow<HitboxProfile> {
        return repository.hitboxProfileFlow(keyCount, isLandscape, config.value.hitboxScale)
    }

    fun saveHitboxProfile(profile: HitboxProfile) {
        viewModelScope.launch {
            repository.saveHitboxProfile(profile)
        }
    }

    fun resetHitboxProfile(keyCount: Int, isLandscape: Boolean) {
        viewModelScope.launch {
            repository.resetHitboxProfile(keyCount, isLandscape)
        }
    }
}

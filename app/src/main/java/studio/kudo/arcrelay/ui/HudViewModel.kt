package studio.kudo.arcrelay.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import studio.kudo.arcrelay.data.HighScores
import studio.kudo.arcrelay.data.ScoreRepository

internal class HudViewModel(private val records: ScoreRepository) : ViewModel() {
    val best get() = records.best
    private val current = MutableStateFlow(HudUiState(record = best))
    val state = current.asStateFlow()

    fun receive(event: HudEvent) = when (event) {
        is HudEvent.Frame -> current.value = event.state
        is HudEvent.Record -> records.submit(event.score)
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { HudViewModel(HighScores(context)) }
        }
    }
}

package app.circlet.ui.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.Healthspan
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.ui.design.words
import app.circlet.ui.state.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Circlet Age, worked out once when the screen opens. It reads six months of history, so it is not observed live. */
class HealthspanViewModel(private val metrics: MetricsRepository) : ViewModel() {
    private val mutable = MutableStateFlow<Loadable<Healthspan>>(Loadable.Loading)
    val state: StateFlow<Loadable<Healthspan>> = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            mutable.value = when (val result = metrics.healthspan()) {
                is Outcome.Ok -> Loadable.Ready(result.value)
                is Outcome.Err -> Loadable.Failed(result.error.words())
            }
        }
    }
}

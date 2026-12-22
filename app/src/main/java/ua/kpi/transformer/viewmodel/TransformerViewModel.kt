package ua.kpi.transformer.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import ua.kpi.transformer.data.*
import ua.kpi.transformer.domain.*

data class Filter(val query: String = "", val alertsOnly: Boolean = false, val sort: String = "date")
data class Operation(val busy: Boolean = false, val message: String = "", val error: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
class TransformerViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = TransformerRepository(TransformerDatabase.get(app))
    private val _filter = MutableStateFlow(Filter())
    val filter = _filter.asStateFlow()
    val rows = filter.flatMapLatest { repository.rows(it.query, if (it.alertsOnly) 1.0 else 0.0, it.sort) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    // Повний список використовується для деталей незалежно від активних фільтрів.
    val allRows = repository.rows("", 0.0, "date").stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val summary = repository.summary().stateIn(viewModelScope, SharingStarted.Eagerly, Summary(0, 0.0, 0.0))
    private val _form = MutableStateFlow(MeasurementForm())
    val form = _form.asStateFlow()
    private val _operation = MutableStateFlow(Operation())
    val operation = _operation.asStateFlow()
    private val _presets = MutableStateFlow<List<SensorPreset>>(emptyList())
    val presets = _presets.asStateFlow()
    private val _user = MutableStateFlow("Гість")
    val user = _user.asStateFlow()
    val demoAccounts = mutableMapOf<String, String>()
    private var editingId: Long? = null
    fun filter(value: Filter) { _filter.value = value }
    fun change(value: MeasurementForm) { _form.value = value }
    fun start(row: MeasurementRow? = null) {
        editingId = row?.id
        _form.value = row?.let { MeasurementForm(it.transformer, it.email, it.ratedKva.toString(),
            it.actualKva.toString(), it.temperature.toString(), it.date) } ?: MeasurementForm()
        _operation.value = Operation()
    }
    private fun runOperation(block: suspend () -> String) {
        if (_operation.value.busy) return
        _operation.value = Operation(busy = true)
        viewModelScope.launch {
            try { _operation.value = Operation(message = block()) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _operation.value = Operation(message = e.message ?: "Помилка обробки", error = true) }
        }
    }
    // UI передає події, а ViewModel запускає корутини та публікує стан.
    fun save() = runOperation {
        val input = MeasurementRules.parse(form.value)
        val id = repository.save(input, editingId)
        editingId = id
        "Збережено вимірювання №$id"
    }
    fun delete(id: Long) = runOperation { repository.delete(id); "Видалено вимірювання №$id" }
    fun loadPresets(offline: Boolean) = runOperation {
        val result = repository.presets(offline); _presets.value = result.values; result.message
    }
    fun setUser(email: String) { _user.value = email }
}

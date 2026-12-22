package ua.kpi.transformer.data

import ua.kpi.transformer.domain.MeasurementInput
import kotlinx.coroutines.delay
import java.io.IOException

// Друге джерело: імітація довідника температурних вимірювань, без реального API.
class DemoSensorSource {
    suspend fun fetch(offline: Boolean): List<SensorPreset> {
        delay(500)
        if (offline) throw IOException("Демо-джерело недоступне")
        return listOf(SensorPreset("Нормальний режим", 55.0), SensorPreset("Підвищена температура", 75.0), SensorPreset("Попередження", 90.0))
    }
}
data class PresetResult(val values: List<SensorPreset>, val message: String)

// Repository delegates all Room access to the local data source.
class TransformerRepository(db: TransformerDatabase, private val source: DemoSensorSource = DemoSensorSource()) {
    private val local = LocalMeasurementDataSource(db)
    fun rows(query: String, alerts: Double, sort: String) = local.rows(query, alerts, sort)
    fun summary() = local.summary()
    suspend fun save(input: MeasurementInput, id: Long?) = local.save(input, id)
    suspend fun delete(id: Long) = local.delete(id)
    // Кеш зберігається у Room. Помилка мережі імітується для демонстрації fallback.
    suspend fun presets(offline: Boolean): PresetResult = try {
        val values = source.fetch(offline)
        local.cache(values)
        PresetResult(values, "Демо-джерело: кеш оновлено")
    } catch (e: IOException) {
        val cached = local.cached()
        if (cached.isEmpty()) throw IOException("Кеш порожній. Спочатку завантажте довідник.")
        PresetResult(cached, "Демо-джерело недоступне: дані з кешу Room")
    }
}

package ua.kpi.transformer.data

import androidx.room.withTransaction
import ua.kpi.transformer.domain.MeasurementInput
import java.util.Locale

class LocalMeasurementDataSource(private val db: TransformerDatabase) {
    private val dao = db.dao()
    fun rows(query: String, alerts: Double, sort: String) = dao.observeRows(query.trim().lowercase(Locale.ROOT), alerts, sort)
    fun summary() = dao.observeSummary()
    // Запис трансформатора та вимірювання атомарний; при помилці транзакція скасовується.
    suspend fun save(input: MeasurementInput, id: Long?): Long = db.withTransaction {
        val existing = dao.transformerByKey(input.transformerKey)
        require(existing == null || existing.email == input.email) { "Цей трансформатор вже має іншого оператора. Вкажіть його email або іншу назву." }
        val transformerId = existing?.id ?: dao.insertTransformer(Transformer(transformerKey = input.transformerKey, name = input.transformer, email = input.email))
        val measurement = Measurement(id = id ?: 0, transformerId = transformerId, ratedKva = input.ratedKva,
            actualKva = input.actualKva, temperature = input.temperature, date = input.date)
        if (id == null) dao.insertMeasurement(measurement) else {
            check(dao.updateMeasurement(measurement) == 1) { "Запис не знайдено" }; id
        }
    }
    suspend fun delete(id: Long) { check(dao.deleteMeasurement(id) == 1) { "Запис не знайдено" } }
    suspend fun cache(values: List<SensorPreset>) = dao.cachePresets(values)
    suspend fun cached() = dao.cachedPresets()
}

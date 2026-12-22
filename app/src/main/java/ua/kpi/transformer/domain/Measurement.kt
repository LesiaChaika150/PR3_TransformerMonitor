package ua.kpi.transformer.domain

import java.time.LocalDate
import java.util.Locale

data class MeasurementForm(
    val transformer: String = "", val email: String = "", val ratedKva: String = "",
    val actualKva: String = "", val temperature: String = "", val date: String = LocalDate.now().toString()
)

data class MeasurementInput(val transformer: String, val email: String, val ratedKva: Int,
    val actualKva: Double, val temperature: Double, val date: String) {
    val loadPercent: Double get() = MeasurementRules.load(ratedKva, actualKva)
    val transformerKey: String get() = transformer.lowercase(Locale.ROOT)
}

object MeasurementRules {
    fun number(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    fun emailValid(s: String) = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(s.trim())
    fun passwordValid(s: String) = s.length >= 8 && s.any { it.isUpperCase() } && s.any { it.isLowerCase() } && s.any { it.isDigit() }
    // Навчальна оцінка завантаження; пороги не є нормативами.
    fun load(ratedKva: Int, actualKva: Double) = actualKva / ratedKva * 100.0
    fun alert(load: Double, temperature: Double) = load > 100.0 || temperature >= 85.0
    fun errors(f: MeasurementForm): Map<String, String> = buildMap {
        if (f.transformer.trim().length !in 2..80) put("transformer", "Назва: від 2 до 80 символів")
        if (!emailValid(f.email)) put("email", "Введіть коректний email")
        if (f.ratedKva.toIntOrNull()?.let { it in 1..100000 } != true) put("ratedKva", "Номінал: від 1 до 100000 кВА")
        if (number(f.actualKva)?.let { it in 0.0..200000.0 } != true) put("actualKva", "Фактична потужність: 0–200000 кВА")
        if (number(f.temperature)?.let { it in -50.0..150.0 } != true) put("temperature", "Температура від -50 до 150 °C")
        if (runCatching { LocalDate.parse(f.date.trim()) }.isFailure) put("date", "Дата у форматі РРРР-ММ-ДД")
    }
    fun parse(f: MeasurementForm): MeasurementInput {
        require(errors(f).isEmpty()) { "Виправте помилки форми" }
        return MeasurementInput(f.transformer.trim(), f.email.trim().lowercase(Locale.ROOT),
            f.ratedKva.toInt(), number(f.actualKva)!!, number(f.temperature)!!, LocalDate.parse(f.date.trim()).toString())
    }
}

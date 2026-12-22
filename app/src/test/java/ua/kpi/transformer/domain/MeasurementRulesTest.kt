package ua.kpi.transformer.domain
import org.junit.Test
import org.junit.Assert.*
class MeasurementRulesTest {
    private val valid = MeasurementForm("ТР-01", "operator@example.com", "1000", "750", "65", "2026-12-16")
    @Test fun calculation() { assertTrue(MeasurementRules.errors(valid).isEmpty()); assertEquals(75.0, MeasurementRules.parse(valid).loadPercent, 0.0001) }
    @Test fun invalid() { assertEquals(setOf("transformer", "email", "ratedKva", "actualKva", "temperature", "date"), MeasurementRules.errors(MeasurementForm("", "x", "0", "NaN", "160", "2026-02-30")).keys) }
    @Test fun alerts() { assertFalse(MeasurementRules.alert(100.0, 84.9)); assertTrue(MeasurementRules.alert(100.1, 65.0)); assertTrue(MeasurementRules.alert(75.0, 85.0)) }
    @Test fun comma() { assertEquals(75.05, MeasurementRules.parse(valid.copy(actualKva = "750,5")).loadPercent, 0.0001) }
}

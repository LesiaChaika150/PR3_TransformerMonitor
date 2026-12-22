import ua.kpi.transformer.domain.*
fun main() {
 val f = MeasurementForm("ТР-01", "operator@example.com", "1000", "750", "65", "2026-12-16")
 check(MeasurementRules.errors(f).isEmpty()); check(MeasurementRules.parse(f).loadPercent == 75.0)
 check(!MeasurementRules.alert(75.0,65.0)); check(MeasurementRules.alert(110.0,65.0)); check(MeasurementRules.alert(75.0,85.0))
 check(MeasurementRules.errors(f.copy(ratedKva="0",temperature="160")).keys == setOf("ratedKva","temperature"))
 check(kotlin.math.abs(MeasurementRules.parse(f.copy(actualKva="750,5")).loadPercent-75.05)<0.0001)
 println("PASS: calculation, alert boundaries, invalid input, decimal comma")
}

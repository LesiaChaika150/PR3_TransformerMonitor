package ua.kpi.transformer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import ua.kpi.transformer.data.*
import ua.kpi.transformer.domain.*
import ua.kpi.transformer.viewmodel.*
import java.security.MessageDigest
import java.util.Locale

private fun percent(n: Double) = String.format(Locale.US, "%.2f %%", n)

// Навігаційний граф, спільна ViewModel та маршрут з числовим аргументом.
@Composable
fun TransformerApp(vm: TransformerViewModel, network: NetworkViewModel) {
    val nav = rememberNavController()
    val user by vm.user.collectAsStateWithLifecycle()
    val operation by vm.operation.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val allRows by vm.allRows.collectAsStateWithLifecycle()
    // Демонстраційна реєстрація лише у пам'яті; не є системою безпечної автентифікації.
    val accounts = vm.demoAccounts
    Scaffold { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(user, summary, operation,
                    onNew = { vm.start(); nav.navigate("form") },
                    onList = { nav.navigate("history") },
                    onLogin = { nav.navigate("login") }, onLogout = { vm.setUser("Гість") },
                    onNetwork = { nav.navigate("network") })
            }
            composable("network") { NetworkScreen(network) { nav.popBackStack() } }
            composable("form") { FormScreen(vm) { nav.popBackStack() } }
            composable("history") {
                HistoryScreen(vm, onBack = { nav.popBackStack() },
                    onDetails = { nav.navigate("details/$it") })
            }
            composable("details/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                val row = allRows.firstOrNull { it.id == id }
                DetailScreen(row, operation, onBack = { nav.popBackStack() }, onEdit = {
                    vm.start(it); nav.navigate("form")
                }, onDelete = { vm.delete(id) })
            }
            composable("login") {
                AuthScreen(false, accounts, onDone = { vm.setUser(it); nav.popBackStack() },
                    onOther = { nav.navigate("register") }, onBack = { nav.popBackStack() })
            }
            composable("register") {
                AuthScreen(true, accounts, onDone = {
                    vm.setUser(it); nav.popBackStack("home", false)
                }, onOther = { nav.popBackStack() }, onBack = { nav.popBackStack() })
            }
        }
    }
}

// Спільний адаптивний контейнер: прокручування та обмеження ширини на планшеті.
@Composable
private fun Page(title: String, back: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (back != null) TextButton(onClick = back) { Text("‹ Назад") }
            Text(title, style = MaterialTheme.typography.headlineMedium)
            content()
        }
    }
}

// Повторно використовувана кнопка меню.
@Composable
private fun MenuButton(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(title) }
}

// Повідомлення та індикатор операції використовуються на різних екранах.
@Composable
private fun OperationStatus(state: Operation) {
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (state.message.isNotBlank()) Text(state.message,
        color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
}

// Головне меню реагує на зміну користувача та даних Room.
@Composable
private fun HomeScreen(user: String, summary: Summary, operation: Operation,
    onNew: () -> Unit, onList: () -> Unit, onLogin: () -> Unit, onLogout: () -> Unit, onNetwork: () -> Unit) {
    Page("Моніторинг трансформаторів") {
        Text("Система моніторингу трансформаторів · варіант 22", style = MaterialTheme.typography.titleMedium)
        Text("Користувач: $user")
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Вимірювань: ${summary.count}")
                Text("Середнє завантаження: ${percent(summary.average)}")
                Text("Максимальне: ${percent(summary.maximum)}")
            }
        }
        MenuButton("Мережевий моніторинг (ПР3)", true, onNetwork)
        MenuButton("Нове вимірювання", !operation.busy, onNew)
        MenuButton("Історія вимірювань", !operation.busy, onList)
        if (user == "Гість") MenuButton("Локальний профіль (ПР2)", true, onLogin)
        else OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Вийти з профілю") }
        Text("Завантаження = Sфакт / Sном × 100%. Демо-пороги: понад 100% або від 85 °C. Не для реальної діагностики.")
    }
}

// Універсальне текстове поле з підказкою, помилкою та налаштуванням клавіатури.
@Composable
private fun Field(label: String, value: String, change: (String) -> Unit, hint: String,
    error: String? = null, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(),
    type: KeyboardType = KeyboardType.Text, secret: Boolean = false) {
    OutlinedTextField(value = value, onValueChange = change, modifier = modifier, enabled = enabled,
        label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = { Text(error ?: hint) }, keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}

// Форма вимірювання: валідація, адаптивні поля, довідник, розрахунок, запис у Room.
@Composable
private fun FormScreen(vm: TransformerViewModel, onBack: () -> Unit) {
    val f by vm.form.collectAsStateWithLifecycle()
    val op by vm.operation.collectAsStateWithLifecycle()
    val presets by vm.presets.collectAsStateWithLifecycle()
    var attempted by rememberSaveable { mutableStateOf(false) }
    var offline by rememberSaveable { mutableStateOf(false) }
    val errors = MeasurementRules.errors(f)
    val enabled = !op.busy
    fun err(key: String) = errors[key]?.takeIf { attempted }
    Page("Параметри вимірювання", back = { if (enabled) onBack() }) {
        Field("Назва трансформатора", f.transformer, { vm.change(f.copy(transformer = it)) }, "Наприклад, ТР-01", err("transformer"), enabled)
        Field("Email оператора", f.email, { vm.change(f.copy(email = it)) }, "operator@example.com", err("email"), enabled, type = KeyboardType.Email)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 500.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Номінальна потужність, кВА", f.ratedKva, { vm.change(f.copy(ratedKva = it)) }, "1–100000", err("ratedKva"), enabled, Modifier.weight(1f), KeyboardType.Number)
                Field("Фактична потужність, кВА", f.actualKva, { vm.change(f.copy(actualKva = it)) }, "0–200000", err("actualKva"), enabled, Modifier.weight(1f), KeyboardType.Decimal)
            } else Column {
                Field("Номінальна потужність, кВА", f.ratedKva, { vm.change(f.copy(ratedKva = it)) }, "1–100000", err("ratedKva"), enabled, type = KeyboardType.Number)
                Field("Фактична потужність, кВА", f.actualKva, { vm.change(f.copy(actualKva = it)) }, "0–200000", err("actualKva"), enabled, type = KeyboardType.Decimal)
            }
        }
        Field("Температура, °C", f.temperature, { vm.change(f.copy(temperature = it)) }, "-50–150; наприклад, 65", err("temperature"), enabled, type = KeyboardType.Decimal)
        Field("Дата", f.date, { vm.change(f.copy(date = it)) }, "РРРР-ММ-ДД", err("date"), enabled)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(offline, { offline = it }, enabled = enabled)
            Text("Імітувати недоступність довідника")
        }
        OutlinedButton(onClick = { vm.loadPresets(offline) }, enabled = enabled) { Text("Завантажити демо-температури") }
        presets.forEach { preset ->
            TextButton(onClick = { vm.change(f.copy(temperature = preset.temperature.toString())) }, enabled = enabled) {
                Text("${preset.name}: ${preset.temperature}")
            }
        }
        if (errors.isEmpty()) {
            val input = MeasurementRules.parse(f)
            Text("Завантаження: ${percent(input.loadPercent)}", style = MaterialTheme.typography.titleLarge)
            StatusText(input.loadPercent, input.temperature)
        }
        OperationStatus(op)
        MenuButton("Розрахувати та зберегти", enabled) {
            attempted = true
            if (errors.isEmpty()) vm.save()
        }
        if (attempted && errors.isNotEmpty()) Text("Виправте позначені поля", color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = onBack, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Повернутися") }
    }
}

// Список реактивно змінюється при пошуку, фільтрації, сортуванні та CRUD.
@Composable
private fun HistoryScreen(vm: TransformerViewModel, onBack: () -> Unit, onDetails: (Long) -> Unit) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val op by vm.operation.collectAsStateWithLifecycle()
    Page("Історія вимірювань", onBack) {
        Field("Пошук", filter.query, { vm.filter(filter.copy(query = it)) }, "Назва, email або дата")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(filter.alertsOnly, { vm.filter(filter.copy(alertsOnly = it)) })
            Text("Лише попередження")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter.sort == "date", { vm.filter(filter.copy(sort = "date")) }, label = { Text("За датою") })
            FilterChip(filter.sort == "load", { vm.filter(filter.copy(sort = "load")) }, label = { Text("За завантаженням") })
        }
        OperationStatus(op)
        Text("Знайдено: ${rows.size}")
        if (rows.isEmpty()) Text("Немає записів за вибраними умовами.")
        rows.forEach { MeasurementCard(it, onDetails) }
    }
}

// Картка вимірювання передає ID у маршрут деталей.
@Composable
private fun MeasurementCard(row: MeasurementRow, onDetails: (Long) -> Unit) {
    ElevatedCard(onClick = { onDetails(row.id) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(row.transformer, style = MaterialTheme.typography.titleMedium)
            Text("${row.date} · ${row.temperature} °C")
            Text(percent(row.loadPercent), color = MaterialTheme.colorScheme.primary)
            StatusText(row.loadPercent, row.temperature)
            Text("Відкрити деталі ›")
        }
    }
}

// Деталі запису, перехід до редагування та підтвердження видалення.
@Composable
private fun DetailScreen(row: MeasurementRow?, op: Operation, onBack: () -> Unit,
    onEdit: (MeasurementRow) -> Unit, onDelete: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Page("Деталі вимірювання", onBack) {
        OperationStatus(op)
        if (row == null) Text("Запис відсутній або видалений.") else {
            Text(row.transformer, style = MaterialTheme.typography.titleLarge)
            Text("Оператор: ${row.email}")
            Text("Дата: ${row.date}")
            Text("Номінал: ${row.ratedKva} кВА; факт: ${row.actualKva} кВА")
            Text("Температура: ${row.temperature} °C")
            Text("Завантаження: ${percent(row.loadPercent)}", style = MaterialTheme.typography.headlineSmall)
            StatusText(row.loadPercent, row.temperature)
            MenuButton("Редагувати", !op.busy) { onEdit(row) }
            OutlinedButton(onClick = { confirm = true }, enabled = !op.busy) { Text("Видалити") }
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Видалення") },
            text = { Text("Видалити це вимірювання із Room?") },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("Видалити") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Скасувати") } })
    }
}

private fun demoHash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

// Додаткове ДЗ заняття 5: локальна демонстрація форм входу й реєстрації.
@Composable
private fun AuthScreen(register: Boolean, accounts: MutableMap<String, String>, onDone: (String) -> Unit,
    onOther: () -> Unit, onBack: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    val emailError = if (attempted && !MeasurementRules.emailValid(email)) "Некоректний email" else null
    val passError = if (attempted && !MeasurementRules.passwordValid(password)) "Від 8 символів, велика й мала літери, цифра" else null
    Page(if (register) "Реєстрація" else "Авторизація", onBack) {
        Text("Демо-профіль: використовуйте вигадані дані. Облікові записи не зберігаються після перезапуску.")
        Field("Email", email, { email = it; message = "" }, "student@example.com", emailError, type = KeyboardType.Email)
        Field("Пароль", password, { password = it; message = "" }, "Наприклад, Demo2026", passError, type = KeyboardType.Password, secret = true)
        MenuButton(if (register) "Створити профіль" else "Увійти") {
            attempted = true
            val key = email.trim().lowercase(Locale.ROOT)
            if (MeasurementRules.emailValid(key) && MeasurementRules.passwordValid(password)) {
                if (register) {
                    if (accounts.containsKey(key)) message = "Email вже зареєстровано"
                    else { accounts[key] = demoHash(password); onDone(key) }
                } else if (accounts[key] == demoHash(password)) onDone(key)
                else message = "Невірний email або пароль"
            }
        }
        if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onOther) { Text(if (register) "Вже є профіль? Увійти" else "Створити профіль") }
    }
}

// Відображення навчального попередження за двома параметрами.
@Composable
private fun StatusText(load: Double, temperature: Double) {
    val alert = MeasurementRules.alert(load, temperature)
    Text(if (alert) "Попередження" else "Норма", color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
}

// The PR3 screen uses a separate state holder; PR2 local CRUD stays available in the main menu.
@Composable
private fun NetworkScreen(vm: NetworkViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var user by rememberSaveable { mutableStateOf("operator") }
    var password by remember { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("normal") }
    var query by rememberSaveable { mutableStateOf("") }
    var alertsOnly by rememberSaveable { mutableStateOf(false) }
    var sorted by rememberSaveable { mutableStateOf(false) }
    val modes = listOf("normal" to "Норма", "flaky" to "503 один раз (retry)", "503" to "503 постійно",
        "404" to "404", "badjson" to "Некоректний JSON", "timeout" to "Timeout")
    val enabled = !state.busy
    val all = state.snapshot?.rows.orEmpty()
    val filtered = all.filter { it.name.contains(query, true) && (!alertsOnly || it.alert) }
        .let { if (sorted) it.sortedByDescending { row -> row.load } else it }
    Page("Мережевий моніторинг · ПР3", onBack) {
        Text("REST API • Retrofit • Gson", style = MaterialTheme.typography.titleMedium)
        Text("Джерело: ${state.source} | Спроб: ${state.attempts}")
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.message.isNotBlank()) Text(state.message, color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Записів: ${all.size}; попереджень: ${state.snapshot?.alerts ?: 0}")
                Text("Середнє завантаження: ${percent(state.snapshot?.average ?: 0.0)}")
                Text("Максимальне: ${percent(state.snapshot?.maximum ?: 0.0)}")
                state.snapshot?.let { Text("Кеш від: ${java.time.Instant.ofEpochMilli(it.savedAt)}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        Text("Режим запиту", style = MaterialTheme.typography.titleMedium)
        modes.chunked(2).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { (value, label) ->
                    FilterChip(selected = mode == value, onClick = { mode = value }, enabled = enabled,
                        label = { Text(label) }, modifier = Modifier.weight(1f))
                }
            }
        }
        MenuButton("Завантажити з API", enabled) { vm.refresh(mode) }
        Field("Пошук трансформатора", query, { query = it }, "ТР-01 або ТР-02")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = alertsOnly, onCheckedChange = { alertsOnly = it }); Text("Лише попередження")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = sorted, onCheckedChange = { sorted = it }); Text("За завантаженням ↓")
        }
        Text("Знайдено: ${filtered.size}")
        filtered.forEach { r ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${r.name} — ${r.location}", style = MaterialTheme.typography.titleMedium)
                    Text("${r.actual} / ${r.rated} кВА · ${r.temperature} °C")
                    Text("${r.date} · ${percent(r.load)}")
                    Text(if (r.alert) "Попередження" else "Норма", color = if (r.alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            }
        }
        HorizontalDivider()
        Text("API-автентифікація", style = MaterialTheme.typography.titleLarge)
        Text("Роль: ${state.session?.role ?: "Гість"}")
        if (state.session == null) {
            Field("Логін", user, { user = it }, "operator або admin", enabled = enabled)
            Field("Пароль", password, { password = it }, "Тестовий пароль", enabled = enabled, secret = true)
            MenuButton("Увійти через API", enabled) { vm.login(user, password); password = "" }
        } else {
            MenuButton("Вийти з API", enabled) { vm.logout() }
            OutlinedButton(onClick = { vm.invalidate() }, enabled = enabled) { Text("Пошкодити тестовий токен") }
            OutlinedButton(onClick = { vm.expire() }, enabled = enabled) { Text("Прострочити тестовий токен") }
        }
        MenuButton("Захищений профіль", enabled) { vm.fetchProtected() }
        if (state.session?.role == "admin") MenuButton("Адміністративний звіт", enabled) { vm.fetchProtected(true) }
        else if (state.session?.role == "operator") OutlinedButton(onClick = { vm.fetchProtected(true) }, enabled = enabled) { Text("Перевірити заборону доступу (403)") }
        // The button above is a negative-test control, not an administrative feature.
        if (state.message.isNotBlank()) Text(state.message, color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        HorizontalDivider()
        MenuButton("Журнал мережевих помилок", enabled) { vm.journal() }
        if (state.journal.isNotBlank()) Text(state.journal, style = MaterialTheme.typography.bodySmall)
    }
    state.dialog?.let { message ->
        AlertDialog(onDismissRequest = vm::dismiss, title = { Text("Помилка запиту") },
            text = { Text(message) }, confirmButton = { TextButton(onClick = vm::dismiss) { Text("OK") } })
    }
}

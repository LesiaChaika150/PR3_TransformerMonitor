package ua.kpi.transformer.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import ua.kpi.transformer.data.network.*

data class NetworkState(val busy: Boolean = false, val snapshot: Snapshot? = null,
    val source: String = "Ще не завантажено", val attempts: Int = 0, val message: String = "",
    val error: Boolean = false, val dialog: String? = null, val session: Session? = null,
    val journal: String = "")

class NetworkViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = NetworkRepository(app)
    private val initial = repo.tokens.get()?.takeIf { it.valid() }
    private val _state = MutableStateFlow(NetworkState(session = initial))
    val state = _state.asStateFlow()
    init {
        if (initial == null) repo.tokens.clear()
        viewModelScope.launch {
            val cached = runCatching { repo.cached() }.getOrNull()
            if (!_state.value.busy && _state.value.snapshot == null && cached != null)
                _state.value = _state.value.copy(snapshot = cached, source = "Локальний кеш")
        }
    }
    // All network actions publish a single observable UI state and never block the main thread.
    private fun run(label: String, action: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, message = "", error = false, dialog = null)
        viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is HttpException && e.code() == 401) repo.tokens.clear()
                repo.errors.log(label, e)
                val msg = repo.errors.message(e)
                _state.value = _state.value.copy(message = msg, error = true, dialog = msg,
                    session = repo.tokens.get()?.takeIf { it.valid() })
            } finally { _state.value = _state.value.copy(busy = false) }
        }
    }
    fun refresh(mode: String) = run("Оновлення") {
        val r = repo.refresh(mode)
        _state.value = _state.value.copy(snapshot = r.data, source = r.source, attempts = r.attempts,
            message = if (r.warning.isBlank()) "Дані отримано успішно" else r.warning + ". Показано кеш.",
            error = r.warning.isNotBlank(), dialog = r.warning.takeIf { it.isNotBlank() })
    }
    fun login(user: String, password: String) = run("Вхід") {
        val session = repo.login(user, password)
        _state.value = _state.value.copy(session = session, message = "Вхід успішний: ${session.role}")
    }
    fun fetchProtected(admin: Boolean = false) = run("Захищений ресурс") {
        val message = repo.fetchProtected(admin)
        _state.value = _state.value.copy(message = message)
    }
    fun logout() { if (!_state.value.busy) { repo.tokens.clear(); _state.value = _state.value.copy(session = null, message = "Вихід виконано", error = false) } }
    fun invalidate() { if (!_state.value.busy) { repo.tokens.get()?.let { repo.tokens.save(it.copy(token = "invalid-demo-token")) }; _state.value = _state.value.copy(message = "Тестовий токен пошкоджено") } }
    fun expire() { if (!_state.value.busy) { repo.tokens.get()?.let { repo.tokens.save(it.copy(expiresAt = 0)) }; _state.value = _state.value.copy(message = "Тестовий токен прострочено") } }
    fun journal() = run("Журнал") { _state.value = _state.value.copy(journal = repo.errors.journal()) }
    fun dismiss() { _state.value = _state.value.copy(dialog = null) }
}

package ua.kpi.transformer.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.*
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID
import ua.kpi.transformer.domain.MeasurementRules

data class RemoteReading(val id: Long, val name: String, val location: String, val rated: Int,
    val actual: Double, val temperature: Double, val date: String) {
    val load get() = MeasurementRules.load(rated, actual)
    val alert get() = MeasurementRules.alert(load, temperature)
}
data class Snapshot(val rows: List<RemoteReading>, val savedAt: Long) {
    val average get() = if (rows.isEmpty()) 0.0 else rows.map { it.load }.average()
    val maximum get() = rows.maxOfOrNull { it.load } ?: 0.0
    val alerts get() = rows.count { it.alert }
}
data class RefreshResult(val data: Snapshot, val source: String, val attempts: Int, val warning: String = "")
class OfflineException : IOException("Мережа недоступна")

// Public demo telemetry only; cache is independent from the protected session.
class LocalCacheDataSource(context: Context) {
    private val prefs = context.getSharedPreferences("pr3_cache", Context.MODE_PRIVATE)
    private val gson = Gson()
    fun read(): Snapshot? = prefs.getString("snapshot", null)?.let { gson.fromJson(it, Snapshot::class.java) }
    fun write(value: Snapshot) { prefs.edit().putString("snapshot", gson.toJson(value)).apply() }
}
class NetworkErrors(private val context: Context) {
    fun message(e: Exception): String = when (e) {
        is OfflineException -> "Немає мережевого підключення"
        is HttpException -> when (e.code()) {
            400 -> "HTTP 400: некоректний запит"
            401 -> "HTTP 401: увійдіть повторно або перевірте логін і пароль"
            403 -> "HTTP 403: недостатньо прав"
            404 -> "HTTP 404: ресурс не знайдено"
            503 -> "HTTP 503: сервер тимчасово недоступний"
            else -> "HTTP ${e.code()}: помилка сервера"
        }
        is SocketTimeoutException -> "Перевищено час очікування"
        is JsonParseException, is IllegalStateException, is IllegalArgumentException -> "Некоректні дані або JSON: ${e.message.orEmpty().take(100)}"
        is IOException -> "Не вдалося з'єднатися із сервером"
        else -> "Помилка запиту: ${e.javaClass.simpleName}"
    }
    fun retryable(e: Exception) = when (e) {
        is OfflineException, is JsonParseException -> false
        is HttpException -> e.code() in setOf(500, 502, 503, 504)
        is IOException -> true
        else -> false
    }
    suspend fun log(label: String, e: Exception) = withContext(Dispatchers.IO) {
        val line = "${java.time.Instant.now()} | $label | ${message(e).replace('\n',' ')}"
        Log.w("TransformerNetwork", line)
        // Do not log passwords, request bodies or Authorization headers.
        runCatching { context.filesDir.resolve("network_errors.log").appendText(line + "\n") }
        Unit
    }
    suspend fun journal() = withContext(Dispatchers.IO) {
        context.filesDir.resolve("network_errors.log").takeIf { it.exists() }?.readLines()?.takeLast(30)?.joinToString("\n") ?: "Журнал порожній"
    }
}

class NetworkRepository(context: Context) {
    private val app = context.applicationContext
    val tokens = TokenStore(app)
    private val remote = RemoteDataSource(tokens)
    private val local = LocalCacheDataSource(app)
    val errors = NetworkErrors(app)
    private fun checkNetwork() {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        // Local emulator API does not require public internet validation.
        if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) throw OfflineException()
    }
    suspend fun cached() = withContext(Dispatchers.IO) { local.read() }
    private fun combine(stations: StationResponse, readings: ReadingResponse): List<RemoteReading> {
        val byId = requireNotNull(stations.items).associateBy { requireNotNull(it.id) }
        return requireNotNull(readings.items).map { r ->
            val station = requireNotNull(byId[r.transformerId])
            val rated = requireNotNull(r.ratedKva); val actual = requireNotNull(r.actualKva)
            val temperature = requireNotNull(r.temperature)
            val date = requireNotNull(r.date); java.time.LocalDate.parse(date)
            require(rated in 1..100000 && actual in 0.0..200000.0 && temperature in -50.0..150.0)
            RemoteReading(requireNotNull(r.id), requireNotNull(station.name), requireNotNull(station.location), rated, actual, temperature, date)
        }
    }
    // Both REST resources are fetched concurrently; cache is replaced only after both validate.
    suspend fun refresh(mode: String): RefreshResult {
        val requestId = UUID.randomUUID().toString()
        for (attempt in 1..3) {
            try {
                checkNetwork()
                val rows = coroutineScope {
                    val stations = async { remote.stations() }; val readings = async { remote.readings(mode, requestId) }
                    combine(stations.await(), readings.await())
                }
                val data = Snapshot(rows, System.currentTimeMillis())
                withContext(Dispatchers.IO) { local.write(data) }
                return RefreshResult(data, "REST API", attempt)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                errors.log("GET readings, спроба $attempt", e)
                if (attempt < 3 && errors.retryable(e)) { delay(400L * attempt); continue }
                val data = cached() ?: throw e
                return RefreshResult(data, "Локальний кеш", attempt, errors.message(e))
            }
        }
        error("Unreachable")
    }
    suspend fun login(username: String, password: String): Session {
        require(username.isNotBlank() && password.isNotBlank()) { "Введіть логін і пароль" }
        checkNetwork()
        val s = remote.login(username.trim(), password)
        require(s.valid() && s.role in setOf("admin", "operator") && s.token.startsWith(s.role + "."))
        tokens.save(s); return s
    }
    suspend fun fetchProtected(admin: Boolean): String {
        checkNetwork()
        return requireNotNull((if (admin) remote.admin() else remote.profile()).message)
    }
}

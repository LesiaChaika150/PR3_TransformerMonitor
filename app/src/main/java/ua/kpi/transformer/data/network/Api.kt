package ua.kpi.transformer.data.network

import android.content.Context
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

// Nullable DTOs: validate the server response before using it in the domain layer.
data class StationDto(val id: Long?, val name: String?, val location: String?)
data class ReadingDto(val id: Long?, val transformerId: Long?, val ratedKva: Int?,
    val actualKva: Double?, val temperature: Double?, val date: String?)
data class StationResponse(val items: List<StationDto>?)
data class ReadingResponse(val items: List<ReadingDto>?)
data class LoginRequest(val username: String, val password: String)
data class Session(val token: String, val role: String, val expiresAt: Long) {
    fun valid() = token.isNotBlank() && expiresAt > System.currentTimeMillis() / 1000
}
data class MessageDto(val message: String?)

interface TransformerApi {
    @GET("transformers") suspend fun stations(): StationResponse
    @GET("readings") suspend fun readings(@Query("mode") mode: String,
        @Query("requestId") requestId: String): ReadingResponse
    @POST("auth/login") suspend fun login(@Body request: LoginRequest): Session
    @GET("secure/profile") suspend fun profile(): MessageDto
    @GET("secure/admin") suspend fun admin(): MessageDto
}

// Only demo tokens are stored here; production systems need protected storage and HTTPS.
class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("pr3_session", Context.MODE_PRIVATE)
    fun get(): Session? = prefs.getString("token", null)?.let {
        Session(it, prefs.getString("role", "") ?: "", prefs.getLong("expiry", 0))
    }
    fun save(s: Session) { prefs.edit().putString("token", s.token).putString("role", s.role)
        .putLong("expiry", s.expiresAt).apply() }
    fun clear() { prefs.edit().clear().apply() }
}
class BearerInterceptor(private val store: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val request = chain.request()
        val token = store.get()?.takeIf { it.valid() }?.token
        val outgoing = if (token != null && request.url.encodedPath.startsWith("/secure/"))
            request.newBuilder().header("Authorization", "Bearer $token").build() else request
        return chain.proceed(outgoing)
    }
}

class RemoteDataSource(store: TokenStore) {
    private val api = Retrofit.Builder().baseUrl("http://10.0.2.2:8765/")
        .client(OkHttpClient.Builder().addInterceptor(BearerInterceptor(store))
            .connectTimeout(2, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true).build())
        .addConverterFactory(GsonConverterFactory.create()).build().create(TransformerApi::class.java)
    suspend fun stations() = api.stations()
    suspend fun readings(mode: String, id: String) = api.readings(mode, id)
    suspend fun login(user: String, password: String) = api.login(LoginRequest(user, password))
    suspend fun profile() = api.profile()
    suspend fun admin() = api.admin()
}

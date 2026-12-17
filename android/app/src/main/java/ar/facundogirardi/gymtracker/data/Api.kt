package ar.facundogirardi.gymtracker.data

import android.content.Context
import androidx.core.content.edit
import ar.facundogirardi.gymtracker.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Error HTTP de la API, con el mensaje que manda el backend. code 0 = sin conexión. */
class ApiException(val code: Int, message: String) : Exception(message)

val AppJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true // el backend espera todos los campos
}

/**
 * Cliente de la API. La sesión es la misma cookie HttpOnly que usa la web; se guarda en las
 * preferencias privadas de la app (allowBackup=false: no sale del teléfono). También se guarda
 * el usuario, para poder abrir la app sin conexión.
 */
class Api(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val json = AppJson

    var server: String
        get() = prefs.getString("server", null) ?: BuildConfig.DEFAULT_SERVER
        set(value) = prefs.edit { putString("server", value.trim().trimEnd('/')) }

    /** Último usuario que ingresó (para arrancar sin conexión). */
    var savedUser: User?
        get() = prefs.getString("user", null)?.let { runCatching { json.decodeFromString(User.serializer(), it) }.getOrNull() }
        set(value) = prefs.edit { if (value == null) remove("user") else putString("user", json.encodeToString(User.serializer(), value)) }

    var savedMeta: Meta
        get() = prefs.getString("meta", null)?.let { runCatching { json.decodeFromString(Meta.serializer(), it) }.getOrNull() } ?: Meta()
        set(value) = prefs.edit { putString("meta", json.encodeToString(Meta.serializer(), value)) }

    private val cookies = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            prefs.edit {
                for (c in cookies) {
                    if (c.expiresAt < System.currentTimeMillis() || c.value.isEmpty()) remove("cookie_${c.name}")
                    else putString("cookie_${c.name}", c.toString())
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            prefs.all.filterKeys { it.startsWith("cookie_") }.values
                .mapNotNull { (it as? String)?.let { s -> Cookie.parse(url, s) } }
                .filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) }
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(cookies)
        .addInterceptor { chain ->
            // El backend rechaza escrituras sin este encabezado (protección CSRF).
            chain.proceed(chain.request().newBuilder().header("X-Requested-With", "gym-tracker").build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val hasSession: Boolean get() = prefs.all.keys.any { it.startsWith("cookie_") }

    fun clearSession() = prefs.edit { prefs.all.keys.filter { it.startsWith("cookie_") }.forEach { remove(it) } }

    private fun url(path: String) = (server + path).toHttpUrl()

    private suspend fun send(req: Request): String = withContext(Dispatchers.IO) {
        try {
            client.newCall(req).execute().use { r ->
                val body = r.body.string()
                if (!r.isSuccessful) throw ApiException(r.code, errorMessage(r.code, body))
                body
            }
        } catch (e: IOException) {
            throw ApiException(0, "Sin conexión con el servidor.")
        }
    }

    private fun errorMessage(code: Int, body: String): String =
        runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
            ?: when (code) {
                401 -> "Tu sesión venció: ingresá de nuevo."
                429 -> "Demasiados intentos: esperá unos minutos."
                else -> "Error del servidor ($code)."
            }

    private fun post(path: String, body: String) = Request.Builder().url(url(path)).post(body.toRequestBody(JSON)).build()

    // En el teléfono la sesión se recuerda (remember), igual que con "Recordarme" en la web.
    suspend fun login(username: String, password: String): User {
        val body = buildJsonObject {
            put("username", JsonPrimitive(username))
            put("password", JsonPrimitive(password))
            put("remember", JsonPrimitive(true))
        }.toString()
        return json.decodeFromString(User.serializer(), send(post("/api/auth/login", body))).also { savedUser = it }
    }

    suspend fun me(): User = json.decodeFromString(User.serializer(), send(Request.Builder().url(url("/api/auth/me")).build())).also { savedUser = it }

    suspend fun logout() {
        runCatching { send(post("/api/auth/logout", "{}")) }
        clearSession()
        savedUser = null
    }

    suspend fun changePassword(current: String, new: String): User {
        val body = buildJsonObject {
            put("current", JsonPrimitive(current))
            put("new", JsonPrimitive(new))
        }.toString()
        return json.decodeFromString(User.serializer(), send(post("/api/auth/password", body))).also { savedUser = it }
    }

    suspend fun meta(): Meta = json.decodeFromString(Meta.serializer(), send(Request.Builder().url(url("/api/meta")).build())).also { savedMeta = it }

    suspend fun catalog(): List<CatalogExercise> =
        json.decodeFromString(ListSerializer(CatalogExercise.serializer()), send(Request.Builder().url(url("/api/catalog")).build()))

    suspend fun sync(req: SyncRequest): SyncResponse =
        json.decodeFromString(SyncResponse.serializer(), send(post("/api/sync", json.encodeToString(SyncRequest.serializer(), req))))

    companion object {
        private val JSON = "application/json".toMediaType()
    }
}

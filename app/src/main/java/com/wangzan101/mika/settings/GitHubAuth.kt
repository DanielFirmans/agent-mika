package com.wangzan101.mika.settings

import androidx.compose.runtime.MutableStateFlow
import androidx.compose.runtime.asStateFlow
import androidx.compose.runtime.mutableStateFlowOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromString
import java.io.File
import java.io.IOException

/** Masuk ke GitHub dengan device code (seperti `gh auth login --web`), tanpa klien OAuth rahasia. */
object GitHubAuth {
    /** GitHub CLI's public client id: token untuk gh, tidak disimpan selamanya di sini selain di store. */
    private const val CLIENT_ID = "178c6fc778ccc68e1d6a"
    private const val SCOPES = "repo read:org gist workflow"
    private const val POLL_URL = "https://github.com/login/oauth/access_token"
    private const val DEVICE_URL = "https://github.com/login/device/code"
    private const val USER_URL = "https://api.github.com/user"

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val _state = mutableStateFlowOf<State>(State.Idle)
    val state: kotlinx.coroutines.flow.StateFlow<State> = _state.asStateFlow()

    private var storeDir: File? = null

    fun bind(dir: File) { storeDir = dir }

    sealed interface State {
        data object Idle : State
        data class Code(val userCode: String, val url: String, val expiresIn: Long) : State
        data class Working(val step: String) : State
        data object Done : State
        data class Failed(val message: String) : State
    }

    fun cancel() { _state.value = State.Idle }

    /** Mulai alur login device code. Panggilan berikutnya menimpa yang sebelumnya. */
    suspend fun signIn() = withContext(Dispatchers.IO) {
        try {
            val dir = storeDir ?: throw IOException("GitHub store belum siap")
            val dc = post(DEVICE_URL, mapOf("client_id" to CLIENT_ID, "scope" to SCOPES))
                ?: throw IOException("GitHub tidak memberikan kode perangkat")
            val deviceCode = dc.deviceCode ?: throw IOException(dc.errorDescription ?: "Kode perangkat kosong")
            _state.value = State.Code(dc.userCode, dc.url, dc.expiresIn)
            var interval = dc.interval.coerceAtLeast(2)
            val deadline = System.currentTimeMillis() + dc.expiresIn * 1000L
            while (System.currentTimeMillis() < deadline) {
                if (_state.value !is State.Code) return@withContext
                val tr = postToken(POLL_URL, mapOf(
                    "client_id" to CLIENT_ID,
                    "device_code" to deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                )) ?: throw IOException("GitHub tidak menanggapi pemeriksaan token")
                when {
                    tr.accessToken != null -> {
                        val user = getUser(tr.accessToken) ?: throw IOException("Profil GitHub tidak terbaca")
                        GitHubStore(dir).save(GitHubAccount(
                            token = tr.accessToken,
                            login = user.login ?: throw IOException("Login kosong"),
                            name = user.name,
                            email = user.email,
                            avatarUrl = user.avatarUrl,
                            signedInAtMs = System.currentTimeMillis(),
                        ))
                        _state.value = State.Done
                        return@withContext
                    }
                    tr.error == "authorization_pending" -> delay(interval * 1000L)
                    tr.error == "slow_down" -> { interval += 5; delay(interval * 1000L) }
                    else -> { _state.value = State.Failed(tr.errorDescription ?: "GitHub gagal memberikan token"); return@withContext }
                }
            }
            _state.value = State.Failed("Kode kadaluarsa sebelum login diselesaikan di browser")
        } catch (e: Exception) {
            _state.value = State.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun post(url: String, form: Map<String, String>): okhttp3.Response? = try {
        val body = FormBody.Builder().run { for ((k, v) in form) add(k, v); build() }
        val request = Request.Builder().url(url).post(body).header("Accept", "application/json").build()
        http.newCall(request).execute()
    } catch (_: Exception) { null }

    private fun postJson(url: String, form: Map<String, String>): Any? {
        val response = post(url, form) ?: return null
        return runCatching { response.use { json.decodeFromString(it.body!!.string()) } }.getOrNull()
    }

    private fun post(url: String, form: Map<String, String>): DeviceCodeResponse? =
        postJson(url, form) as? DeviceCodeResponse

    private fun postToken(url: String, form: Map<String, String>): TokenResponse? =
        postJson(url, form) as? TokenResponse

    @Serializable
    private data class DeviceCodeResponse(
        val device_code: String? = null,
        val user_code: String? = null,
        val verification_uri: String? = null,
        val expires_in: Long = 0,
        val interval: Int = 5,
        val error: String? = null,
        val error_description: String? = null,
    )

    @Serializable
    private data class TokenResponse(
        val access_token: String? = null,
        val token_type: String? = null,
        val scope: String? = null,
        val error: String? = null,
        val error_description: String? = null,
    )

    @Serializable
    private data class GitHubUser(
        val login: String? = null,
        val name: String? = null,
        val email: String? = null,
        val avatar_url: String? = null,
    )

    private fun getUser(token: String): GitHubUser? = try {
        val request = Request.Builder().url(USER_URL).header("Authorization", "Bearer $token").header("Accept", "application/json").get().build()
        http.newCall(request).execute().use { response ->
            runCatching { json.decodeFromString<GitHubUser>(response.body!!.string()) }.getOrNull()
        }
    } catch (_: Exception) { null }
}

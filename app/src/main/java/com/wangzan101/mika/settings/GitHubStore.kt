package com.wangzan101.mika.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromString
import java.io.File

@Serializable
data class GitHubAccount(
    val token: String,
    val login: String,
    val name: String?,
    val email: String?,
    val avatarUrl: String? = null,
    val signedInAtMs: Long = 0,
)

/** Akun GitHub yang login di aplikasi: token tersimpan berkas pribadi aplikasi. */
class GitHubStore(private val dirVal: File) {
    val dir: File = dirVal
    private val file = File(dirVal, "github-account.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private var cached: GitHubAccount? = null

    val account: GitHubAccount?
        get() {
            if (cached == null) {
                cached = runCatching { json.decodeFromString<GitHubAccount>(file.readText()) }.getOrNull()
            }
            return cached
        }

    suspend fun save(account: GitHubAccount) {
        dir.mkdirs()
        file.writeText(json.encodeToString(account))
        cached = account
    }

    fun clear() {
        runCatching { file.delete() }
        cached = null
    }
}

package com.wangzan101.mika.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class GitHubAccount(
    val token: String,
    val login: String,
    val name: String?,
    val email: String?,
    val avatarUrl: String? = null,
    val signedInAtMs: Long = 0,
    /** GitHub 数字 id:没有公开邮箱时拼 noreply 地址用(`<id>+<login>@users.noreply.github.com`)。旧存档里没有。 */
    val id: Long? = null,
) {
    /** git 提交用的名字:资料里的名字,没填时用登录名。 */
    val commitName: String get() = name?.takeIf { it.isNotBlank() } ?: login

    /** git 提交用的邮箱:账号上公开的邮箱,没有时用 GitHub 的 noreply 地址。 */
    val commitEmail: String
        get() = email?.takeIf { it.isNotBlank() }
            ?: id?.let { "$it+$login@users.noreply.github.com" }
            ?: "$login@users.noreply.github.com"
}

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

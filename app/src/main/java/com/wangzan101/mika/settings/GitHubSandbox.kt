package com.wangzan101.mika.settings

import com.wangzan101.mika.cap.sandbox.SandboxDirs
import java.io.File
import java.security.MessageDigest

/**
 * 把登录的 GitHub 账号放进 Linux 环境:家目录的 `.gitconfig` 写上提交身份、默认分支和 https 凭据
 * (令牌只从进程环境变量 `GITHUB_TOKEN` 取,不写进磁盘),再按 gh 的格式放一份 `.config/gh/hosts.yml`。
 * 这样沙箱里的 git 能直接 clone / push 私有仓库,`gh` 若以后装进运行环境也认这份登录。
 *
 * 只在账号、令牌或文件变了才重写(家目录里存一份签名);家目录还没建好(运行环境没装)时什么都不做。
 * 调用方在 IO 线程里调([SandboxDirs.home] 的读写都在这里做完,不抛错、不挡命令)。
 */
object GitHubSandbox {
    private const val MARK = "# mika-github"
    private const val GITCONFIG = ".gitconfig"
    private const val HOSTS = ".config/gh/hosts.yml"
    private const val SIG = ".config/mika-github.sig"

    /** 按 [account] 改写沙箱家目录里的 GitHub 配置;退出登录(为 null)时清掉我们写的那几份。 */
    fun sync(dirs: SandboxDirs, account: GitHubAccount?) {
        runCatching {
            val home = dirs.home
            if (!home.isDirectory) return
            val gitFile = File(home, GITCONFIG)
            val hostsFile = File(home, HOSTS)
            val sigFile = File(home, SIG)
            val have = runCatching { sigFile.readText() }.getOrNull()
            if (account == null) {
                if (have == null) return
                runCatching { hostsFile.delete() }
                // 只删我们写的 .gitconfig(开头带标记);用户或任务在环境里改过的原样留着
                if (runCatching { gitFile.readText().startsWith(MARK) }.getOrDefault(false)) runCatching { gitFile.delete() }
                runCatching { sigFile.delete() }
                return
            }
            val want = signature(account)
            if (want == have && gitFile.isFile && hostsFile.isFile) return
            gitFile.writeText(gitConfig(account))
            hostsFile.parentFile?.mkdirs()
            hostsFile.writeText(hostsYml(account))
            sigFile.parentFile?.mkdirs()
            sigFile.writeText(want)
        }
    }

    /** 账号、令牌的摘要:只用来判断要不要重写,令牌本身不进这份签名。 */
    private fun signature(a: GitHubAccount): String =
        MessageDigest.getInstance("SHA-256").digest(
            listOf(a.login, a.id?.toString().orEmpty(), a.name.orEmpty(), a.email.orEmpty(), a.token).joinToString("\n").toByteArray()
        ).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /** git 配置文件里的值:去掉换行、转义反斜杠和引号,再用双引号包住。 */
    private fun gitValue(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ") + "\""

    private fun gitConfig(a: GitHubAccount): String = buildString {
        appendLine(MARK)
        appendLine("[user]")
        appendLine("\tname = ${gitValue(a.commitName)}")
        appendLine("\temail = ${gitValue(a.commitEmail)}")
        appendLine("[init]")
        appendLine("\tdefaultBranch = main")
        appendLine("[pull]")
        appendLine("\trebase = false")
        // 先清空继承来的凭据助手,再让 github.com / gist 用环境里的令牌:令牌只经环境进 shell,不进 argv、不落盘
        for (host in listOf("https://github.com", "https://gist.github.com")) {
            appendLine("[credential \"$host\"]")
            appendLine("\thelper =")
            appendLine("\thelper = !f() { echo username=x-access-token; echo \"password=\$GITHUB_TOKEN\"; }; f")
        }
    }

    private fun hostsYml(a: GitHubAccount): String = buildString {
        appendLine("github.com:")
        appendLine("    users:")
        appendLine("        ${a.login}:")
        appendLine("            oauth_token: ${a.token}")
        appendLine("    git_protocol: https")
        appendLine("    oauth_token: ${a.token}")
        appendLine("    user: ${a.login}")
    }
}

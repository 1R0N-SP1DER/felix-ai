package com.felix.faze

import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** GitHub's device login: the app shows a short code, the person types it on github.com and presses Authorize. No server and no password in the app. */
object GitHubAuth {
    class Code(val deviceCode: String, val userCode: String, val uri: String, val intervalSec: Int, val expiresSec: Int)
    sealed class Poll {
        object Waiting : Poll()
        object SlowDown : Poll()
        class Done(val token: String) : Poll()
        class Failed(val why: String) : Poll()
    }

    private val accept = mapOf("Accept" to "application/json", "User-Agent" to "FAZE")
    private fun form(vararg kv: Pair<String, String>) = kv.joinToString("&") { URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8") }.toByteArray()

    fun start(t: Transport, clientId: String): Code {
        val r = t.post("https://github.com/login/device/code", accept, form("client_id" to clientId, "scope" to "repo read:user"), "application/x-www-form-urlencoded")
        val o = try { JSONObject(r.body) } catch (e: Exception) { throw ToolFailure("GitHub did not answer properly (${r.status})") }
        if (o.has("error")) throw ToolFailure(describe(o.optString("error"), o.optString("error_description")))
        return Code(o.getString("device_code"), o.getString("user_code"), o.optString("verification_uri", "https://github.com/login/device"), o.optInt("interval", 5).coerceAtLeast(1), o.optInt("expires_in", 900))
    }

    fun poll(t: Transport, clientId: String, deviceCode: String): Poll {
        val r = t.post("https://github.com/login/oauth/access_token", accept,
            form("client_id" to clientId, "device_code" to deviceCode, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"), "application/x-www-form-urlencoded")
        val o = try { JSONObject(r.body) } catch (e: Exception) { return Poll.Failed("GitHub did not answer properly (${r.status})") }
        o.optString("access_token").takeIf { it.isNotEmpty() }?.let { return Poll.Done(it) }
        return when (val e = o.optString("error")) {
            "authorization_pending" -> Poll.Waiting
            "slow_down" -> Poll.SlowDown
            else -> Poll.Failed(describe(e, o.optString("error_description")))
        }
    }

    fun describe(error: String, detail: String) = when (error) {
        "expired_token", "token_expired" -> "The code ran out of time. Tap Connect again."
        "access_denied" -> "You pressed Cancel on GitHub, so nothing was connected."
        "device_flow_disabled" -> "Device login is switched off for this GitHub app. Turn on \"Enable Device Flow\" in its settings."
        "incorrect_client_credentials", "invalid_client" -> "GitHub does not know that Client ID. Check it in Connections."
        else -> detail.ifEmpty { error.ifEmpty { "GitHub refused the login" } }
    }
}

/** Reads GitHub for the AI: repos, a repo's shape, files, commits and issues. Read-only, and the answers are trimmed to what fits in a chat. */
class GitHubApi(private val transport: Transport, private val token: () -> String) {
    fun connected() = token().isNotBlank()

    private fun get(path: String): HttpResult {
        val t = token().ifBlank { throw ToolFailure("GitHub is not connected. Open Connections from the menu and tap Connect GitHub.") }
        val r = transport.get("https://api.github.com$path", mapOf("Authorization" to "Bearer $t", "Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28", "User-Agent" to "FAZE"), 20000)
        when (r.status) {
            200 -> return r
            401 -> throw ToolFailure("GitHub says the connection has expired. Open Connections and connect again.")
            403 -> throw ToolFailure(if (r.headers.entries.any { it.key.equals("x-ratelimit-remaining", true) && it.value == "0" }) "GitHub's request limit is used up for now. Try again in a few minutes." else "GitHub did not allow that. The connection may not include this repo.")
            404 -> throw ToolFailure("Not found on GitHub, or this connection has no access to it.")
            else -> throw ToolFailure("GitHub answered ${r.status}")
        }
    }

    private fun repoName(raw: String): String {
        val n = raw.trim().removePrefix("https://github.com/").removeSuffix(".git").trim('/').split('/').take(2).joinToString("/")
        if (!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(n)) throw ToolFailure("say the repo as owner/name, for example 1R0N-SP1DER/felix-ai")
        return n
    }

    fun user(): String = JSONObject(get("/user").body).optString("login")

    fun repos(): String {
        val a = JSONArray(get("/user/repos?sort=pushed&per_page=30&affiliation=owner,collaborator,organization_member").body)
        if (a.length() == 0) return "No repos found on this GitHub connection."
        return (0 until a.length()).joinToString("\n") {
            val o = a.getJSONObject(it)
            listOf(o.optString("full_name"), if (o.optBoolean("private")) "private" else "public", o.optString("language").takeIf { l -> l != "null" && l.isNotEmpty() },
                o.optString("description").takeIf { d -> d != "null" && d.isNotEmpty() }?.take(100), "pushed " + o.optString("pushed_at").take(10)).filterNotNull().joinToString(" · ")
        }
    }

    /** What a repo is: description, languages, the file tree, README start, recent activity counts. */
    fun repo(raw: String): String {
        val name = repoName(raw)
        val o = JSONObject(get("/repos/$name").body)
        val branch = o.optString("default_branch", "main")
        val sb = StringBuilder()
        sb.append(name).append(if (o.optBoolean("private")) " (private)" else " (public)").append("\n")
        o.optString("description").takeIf { it.isNotEmpty() && it != "null" }?.let { sb.append(it).append("\n") }
        sb.append("Default branch: $branch · stars ${o.optInt("stargazers_count")} · open issues and PRs ${o.optInt("open_issues_count")} · last push ${o.optString("pushed_at").take(10)}")
        if (o.optBoolean("archived")) sb.append(" · ARCHIVED")
        sb.append("\n")
        try {
            val langs = JSONObject(get("/repos/$name/languages").body)
            val total = langs.keys().asSequence().sumOf { langs.getLong(it) }.coerceAtLeast(1)
            sb.append("Languages: ").append(langs.keys().asSequence().sortedByDescending { langs.getLong(it) }.take(6).joinToString(", ") { "$it ${langs.getLong(it) * 100 / total}%" }).append("\n")
        } catch (_: ToolFailure) { }
        try {
            val tree = JSONObject(get("/repos/$name/git/trees/$branch?recursive=1").body)
            sb.append("Files:\n").append(treeLines(tree.optJSONArray("tree") ?: JSONArray(), 160)).append("\n")
            if (tree.optBoolean("truncated")) sb.append("(the tree is too large to list in full)\n")
        } catch (_: ToolFailure) { }
        try {
            val readme = JSONObject(get("/repos/$name/readme").body)
            sb.append("README (start):\n").append(decode(readme.optString("content")).take(1800))
        } catch (_: ToolFailure) { sb.append("No README.") }
        return sb.toString()
    }

    /** One file (decoded and trimmed) or a folder's listing. */
    fun file(raw: String, path: String): String {
        val name = repoName(raw)
        val clean = path.trim().trim('/')
        if (clean.contains("..")) throw ToolFailure("that path is not allowed")
        val body = get("/repos/$name/contents/" + clean.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }).body
        if (body.trimStart().startsWith("[")) {
            val a = JSONArray(body)
            return "Folder $clean:\n" + (0 until a.length()).joinToString("\n") { val o = a.getJSONObject(it); (if (o.optString("type") == "dir") "dir  " else "file ") + o.optString("path") + if (o.optString("type") == "dir") "" else "  (${o.optLong("size")} bytes)" }
        }
        val o = JSONObject(body)
        if (o.optLong("size") > 400_000) return "$clean is ${o.optLong("size") / 1000} KB, too large to read here."
        val text = decode(o.optString("content"))
        if (text.contains('\u0000')) return "$clean looks like a binary file."
        return if (text.length > 12000) text.take(12000) + "\n[trimmed: ${text.length} characters in all]" else text
    }

    fun commits(raw: String): String {
        val a = JSONArray(get("/repos/${repoName(raw)}/commits?per_page=12").body)
        return (0 until a.length()).joinToString("\n") {
            val o = a.getJSONObject(it); val c = o.getJSONObject("commit")
            o.optString("sha").take(7) + " " + c.getJSONObject("author").optString("date").take(10) + " " + c.optString("message").lineSequence().first().take(90)
        }.ifEmpty { "No commits." }
    }

    fun issues(raw: String): String {
        val a = JSONArray(get("/repos/${repoName(raw)}/issues?state=open&per_page=20").body)
        val lines = (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.has("pull_request") }.map { "#${it.optInt("number")} ${it.optString("title").take(100)}" }
        return if (lines.isEmpty()) "No open issues." else lines.joinToString("\n")
    }

    companion object {
        private val skip = Regex("(^|/)(node_modules|\\.git|build|dist|vendor|\\.gradle|\\.idea|__pycache__)(/|$)")

        fun decode(b64: String): String = try { String(android.util.Base64.decode(b64.replace("\\n", "").replace("\n", ""), android.util.Base64.DEFAULT), Charsets.UTF_8) } catch (e: Throwable) { try { String(java.util.Base64.getMimeDecoder().decode(b64), Charsets.UTF_8) } catch (e2: Exception) { "" } }

        /** Files first-level by folder, noise like node_modules left out, capped so a big repo stays readable. */
        fun treeLines(tree: JSONArray, max: Int): String {
            val paths = (0 until tree.length()).map { tree.getJSONObject(it) }.filter { it.optString("type") == "blob" && !skip.containsMatchIn(it.optString("path")) }.map { it.optString("path") }
            val shown = paths.take(max).joinToString("\n")
            return if (paths.size > max) "$shown\n… and ${paths.size - max} more files" else shown
        }
    }
}

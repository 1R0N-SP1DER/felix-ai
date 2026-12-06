package com.felix.faze

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubTest {
    private val t = FakeTransport()
    private fun api(token: String = "tok") = GitHubApi(t) { token }
    private fun json(s: String, status: Int = 200) = HttpResult(status, emptyMap(), s)
    private fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray())

    @Test fun deviceLoginShowsACodeThenWaitsForAuthorize() {
        t.onPost = { url, body ->
            if (url.endsWith("/login/device/code")) { assertTrue(body.contains("client_id=abc")); json("""{"device_code":"dc","user_code":"WDJB-MJHT","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}""") }
            else json("""{"error":"authorization_pending"}""")
        }
        val code = GitHubAuth.start(t, "abc")
        assertEquals("WDJB-MJHT", code.userCode)
        assertTrue(GitHubAuth.poll(t, "abc", "dc") is GitHubAuth.Poll.Waiting)
        t.onPost = { _, _ -> json("""{"error":"slow_down"}""") }
        assertTrue(GitHubAuth.poll(t, "abc", "dc") is GitHubAuth.Poll.SlowDown)
        t.onPost = { _, _ -> json("""{"error":"access_denied"}""") }
        assertTrue((GitHubAuth.poll(t, "abc", "dc") as GitHubAuth.Poll.Failed).why.contains("Cancel"))
        t.onPost = { _, _ -> json("""{"access_token":"gho_x","token_type":"bearer"}""") }
        assertEquals("gho_x", (GitHubAuth.poll(t, "abc", "dc") as GitHubAuth.Poll.Done).token)
        assertTrue(t.calls.last().body.contains("device_code=dc") && t.calls.last().body.contains("grant_type=urn"))
    }

    @Test fun aWrongClientIdIsExplained() {
        t.onPost = { _, _ -> json("""{"error":"incorrect_client_credentials"}""") }
        val e = try { GitHubAuth.start(t, "bad"); "" } catch (e: ToolFailure) { e.message!! }
        assertTrue(e, e.contains("Client ID"))
    }

    @Test fun reposAreListedNewestFirstWithPrivacyAndLanguage() {
        t.onGet = { json("""[{"full_name":"me/a","private":true,"language":"Kotlin","description":"The app","pushed_at":"2026-12-05T10:00:00Z"},{"full_name":"me/b","private":false,"language":null,"description":null,"pushed_at":"2026-11-01T10:00:00Z"}]""") }
        val out = api().repos()
        assertEquals("me/a · private · Kotlin · The app · pushed 2026-12-05\nme/b · public · pushed 2026-11-01", out)
        val c = t.calls.single()
        assertEquals("Bearer tok", c.headers["Authorization"])
        assertTrue(c.url.startsWith("https://api.github.com/user/repos?sort=pushed"))
    }

    @Test fun aRepoSummaryHasTheShapeLanguagesTreeAndReadme() {
        t.onGet = { url ->
            when {
                url.endsWith("/repos/me/a") -> json("""{"default_branch":"main","private":false,"description":"Demo","stargazers_count":3,"open_issues_count":2,"pushed_at":"2026-12-01T00:00:00Z"}""")
                url.endsWith("/languages") -> json("""{"Kotlin":900,"Python":100}""")
                url.contains("/git/trees/main") -> json("""{"tree":[{"type":"blob","path":"README.md"},{"type":"blob","path":"node_modules/x/index.js"},{"type":"tree","path":"src"},{"type":"blob","path":"src/Main.kt"}]}""")
                url.endsWith("/readme") -> json("""{"content":"${b64("# Demo\nHello")}"}""")
                else -> json("", 404)
            }
        }
        val out = api().repo("https://github.com/me/a")
        assertTrue(out, out.startsWith("me/a (public)\nDemo\nDefault branch: main"))
        assertTrue(out, out.contains("Languages: Kotlin 90%, Python 10%"))
        assertTrue(out, out.contains("README.md\nsrc/Main.kt") && !out.contains("node_modules"))
        assertTrue(out, out.contains("# Demo\nHello"))
    }

    @Test fun aFileIsDecodedAFolderIsListedAndBinaryIsRefused() {
        t.onGet = { url ->
            when {
                url.endsWith("/contents/src/Main.kt") -> json("""{"size":20,"content":"${b64("fun main() {}")}"}""")
                url.endsWith("/contents/src") -> json("""[{"type":"file","path":"src/Main.kt","size":14},{"type":"dir","path":"src/ui"}]""")
                url.endsWith("/contents/a.bin") -> json("""{"size":4,"content":"${b64("ab\u0000c")}"}""")
                else -> json("", 404)
            }
        }
        assertEquals("fun main() {}", api().file("me/a", "src/Main.kt"))
        assertEquals("Folder src:\nfile src/Main.kt  (14 bytes)\ndir  src/ui", api().file("me/a", "/src/"))
        assertTrue(api().file("me/a", "a.bin").contains("binary"))
        assertTrue(try { api().file("me/a", "../x"); false } catch (e: ToolFailure) { true })
    }

    @Test fun badRepoNamesAndMissingAccessAreExplained() {
        assertTrue(try { api().repo("nonsense"); false } catch (e: ToolFailure) { e.message!!.contains("owner/name") })
        t.onGet = { json("", 404) }
        assertTrue(try { api().repo("me/gone"); false } catch (e: ToolFailure) { e.message!!.contains("no access") })
        t.onGet = { json("", 401) }
        assertTrue(try { api().repos(); false } catch (e: ToolFailure) { e.message!!.contains("expired") })
        assertTrue(try { api("").repos(); false } catch (e: ToolFailure) { e.message!!.contains("not connected") })
    }

    @Test fun issuesSkipPullRequestsAndCommitsAreOneLine() {
        t.onGet = { url ->
            if (url.contains("/issues")) json("""[{"number":4,"title":"Crash on stop"},{"number":5,"title":"A PR","pull_request":{}}]""")
            else json("""[{"sha":"abcdef123","commit":{"message":"Fix it\n\nlong body","author":{"date":"2026-12-02T09:00:00Z"}}}]""")
        }
        assertEquals("#4 Crash on stop", api().issues("me/a"))
        assertEquals("abcdef1 2026-12-02 Fix it", api().commits("me/a"))
    }

    @Test fun theGithubToolsAppearOnlyWhenConnected() {
        fun names(g: GitHubApi?): List<String> { val s = Tools(FakeDevice(), t, FakeSettings(), github = g).schema(); return (0 until s.length()).map { s.getJSONObject(it).getJSONObject("function").getString("name") } }
        assertFalse(names(null).any { it.startsWith("github_") })
        assertFalse(names(api("")).any { it.startsWith("github_") })
        assertEquals(listOf("github_repos", "github_repo", "github_read_file", "github_commits", "github_issues"), names(api()).filter { it.startsWith("github_") })
        assertEquals(Tier.SAFE, PermissionPolicy.tier("github_read_file"))
        t.onGet = { json("""[{"full_name":"me/a","private":false,"pushed_at":"2026-12-05T10:00:00Z"}]""") }
        val r = Tools(FakeDevice(), t, FakeSettings(), github = api()).execute("github_repos", JSONObject())
        assertTrue(r.text, r.ok && r.text.startsWith("me/a"))
    }
}

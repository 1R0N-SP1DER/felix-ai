package com.felix.faze

/** Direct Google Play links, so installing an app is one jump to its page instead of opening Play, searching, and tapping through results. */
object AppStore {
    private val package_ = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+$")

    /** Apps people ask for by name. An unlisted app is found with search_web, which gives its package id. */
    val known: Map<String, String> = mapOf(
        "firefox" to "org.mozilla.firefox", "firefox focus" to "org.mozilla.focus", "chrome" to "com.android.chrome", "brave" to "com.brave.browser",
        "duckduckgo" to "com.duckduckgo.mobile.android", "tor browser" to "org.torproject.torbrowser", "edge" to "com.microsoft.emmx", "opera" to "com.opera.browser",
        "whatsapp" to "com.whatsapp", "telegram" to "org.telegram.messenger", "signal" to "org.thoughtcrime.securesms", "discord" to "com.discord",
        "instagram" to "com.instagram.android", "facebook" to "com.facebook.katana", "messenger" to "com.facebook.orca", "x" to "com.twitter.android", "twitter" to "com.twitter.android",
        "tiktok" to "com.zhiliaoapp.musically", "snapchat" to "com.snapchat.android", "reddit" to "com.reddit.frontpage", "youtube" to "com.google.android.youtube",
        "spotify" to "com.spotify.music", "netflix" to "com.netflix.mediaclient", "vlc" to "org.videolan.vlc", "gmail" to "com.google.android.gm",
        "google maps" to "com.google.android.apps.maps", "maps" to "com.google.android.apps.maps", "google drive" to "com.google.android.apps.docs", "drive" to "com.google.android.apps.docs",
        "google photos" to "com.google.android.apps.photos", "photos" to "com.google.android.apps.photos", "google translate" to "com.google.android.apps.translate",
        "zoom" to "us.zoom.videomeetings", "teams" to "com.microsoft.teams", "outlook" to "com.microsoft.office.outlook", "word" to "com.microsoft.office.word",
        "excel" to "com.microsoft.office.excel", "termux" to "com.termux", "bitwarden" to "com.x8bit.bitwarden", "proton vpn" to "ch.protonvpn.android",
        "uber" to "com.ubercab", "bolt" to "ee.mtakso.client", "paystack" to "co.paystack.android", "shazam" to "com.shazam.android", "truecaller" to "com.truecaller",
    )

    private val schemes = listOf("https://", "http://", "tel:", "sms:", "smsto:", "mailto:", "geo:")

    /** Links open_url may open. Opening a dialer, message or mail draft never sends or calls by itself. */
    fun openable(url: String): Boolean = schemes.any { url.trim().startsWith(it, ignoreCase = true) }

    fun isPackage(s: String): Boolean = package_.matches(s.trim())

    /** The Play page for an app name or package id. A name that is not known opens Play's own search, which is the slower way. */
    fun link(app: String): String {
        val a = app.trim()
        if (a.isEmpty()) throw ToolFailure("which app?")
        if (isPackage(a)) return "https://play.google.com/store/apps/details?id=$a"
        val id = known[a.lowercase()]
        if (id != null) return "https://play.google.com/store/apps/details?id=$id"
        return "https://play.google.com/store/search?q=" + java.net.URLEncoder.encode(a, "UTF-8") + "&c=apps"
    }

    /** True when [link] lands on the app's own page, not a search. */
    fun direct(app: String): Boolean = isPackage(app) || known.containsKey(app.trim().lowercase())
}

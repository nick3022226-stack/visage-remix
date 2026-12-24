package com.nixpix.visage.apps

import java.util.Locale

data class AppEntry(
    val label: String,
    val packageName: String,
    val activityName: String
)

/**
 * Pure matching logic for the "open [app]" command. Kept free of Android imports so it can
 * be unit-tested on the JVM. The launcher supplies the list of installed launcher apps.
 */
object AppMatcher {

    private data class Alias(val keys: List<String>, val labels: List<String>, val packages: List<String>)

    private val aliases = listOf(
        Alias(
            listOf("youtube", "yt"),
            listOf("YouTube"),
            listOf("com.google.android.youtube", "com.android.youtube", "com.google.android.apps.youtube.music")
        ),
        Alias(
            listOf("youtube music", "yt music", "music"),
            listOf("YouTube Music", "Music", "Apple Music"),
            listOf("com.google.android.apps.youtube.music", "com.spotify.music", "com.apple.android.music", "com.google.android.music")
        ),
        Alias(
            listOf("chrome", "google chrome", "browser"),
            listOf("Chrome", "Browser", "Google Chrome"),
            listOf("com.android.chrome", "com.chrome.beta", "org.chromium.chrome", "com.sec.android.app.sbrowser", "com.android.browser")
        ),
        Alias(
            listOf("camera", "cam"),
            listOf("Camera"),
            listOf("com.android.camera", "com.android.camera2", "com.google.android.GoogleCamera", "com.samsung.android.camera", "com.oneplus.camera", "com.oplus.camera", "com.xiaomi.camera")
        ),
        Alias(
            listOf("settings", "setting", "system settings"),
            listOf("Settings"),
            listOf("com.android.settings", "com.samsung.android.settings")
        ),
        Alias(
            listOf("maps", "google maps", "map"),
            listOf("Maps", "Google Maps"),
            listOf("com.google.android.apps.maps", "com.samsung.android.maps")
        ),
        Alias(
            listOf("gmail", "mail", "email", "e-mail"),
            listOf("Gmail", "Mail", "Email"),
            listOf("com.google.android.gm", "com.android.email", "com.samsung.android.email.provider", "com.microsoft.office.outlook")
        ),
        Alias(
            listOf("messages", "message", "sms", "text", "texts", "messaging"),
            listOf("Messages", "Messaging", "SMS"),
            listOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging", "com.textra")
        ),
        Alias(
            listOf("phone", "dialer", "call", "calls"),
            listOf("Phone", "Dialer"),
            listOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer", "com.android.contacts")
        ),
        Alias(
            listOf("clock", "alarm", "timer", "stopwatch"),
            listOf("Clock", "Alarm", "Clock & Alarm"),
            listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage", "com.coloros.alarmclock")
        ),
        Alias(
            listOf("calculator", "calc"),
            listOf("Calculator"),
            listOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator", "com.coloros.calculator", "com.oneplus.calculator")
        ),
        Alias(
            listOf("calendar", "google calendar"),
            listOf("Calendar", "Google Calendar"),
            listOf("com.google.android.calendar", "com.android.calendar", "com.samsung.android.calendar")
        ),
        Alias(
            listOf("gallery", "photos", "photo", "google photos", "pictures"),
            listOf("Gallery", "Photos", "Google Photos", "Gallery Go"),
            listOf("com.google.android.apps.photos", "com.android.gallery3d", "com.sec.android.gallery3d", "com.coloros.gallery3d", "com.oneplus.gallery", "com.miui.gallery")
        ),
        Alias(
            listOf("play store", "playstore", "google play", "play", "app store"),
            listOf("Play Store", "Google Play", "Google Play Store"),
            listOf("com.android.vending")
        ),
        Alias(
            listOf("spotify"),
            listOf("Spotify"),
            listOf("com.spotify.music")
        ),
        Alias(
            listOf("whatsapp", "whats app"),
            listOf("WhatsApp", "WhatsApp Business"),
            listOf("com.whatsapp", "com.whatsapp.w4b")
        ),
        Alias(
            listOf("instagram", "insta", "ig"),
            listOf("Instagram"),
            listOf("com.instagram.android")
        ),
        Alias(
            listOf("facebook", "fb"),
            listOf("Facebook"),
            listOf("com.facebook.katana", "com.facebook.lite")
        ),
        Alias(
            listOf("tiktok", "tik tok"),
            listOf("TikTok"),
            listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
        ),
        Alias(
            listOf("snapchat", "snap"),
            listOf("Snapchat"),
            listOf("com.snapchat.android")
        ),
        Alias(
            listOf("telegram"),
            listOf("Telegram"),
            listOf("org.telegram.messenger", "org.telegram.messenger.web")
        ),
        Alias(
            listOf("discord"),
            listOf("Discord"),
            listOf("com.discord")
        ),
        Alias(
            listOf("netflix"),
            listOf("Netflix"),
            listOf("com.netflix.mediaclient")
        ),
        Alias(
            listOf("x", "twitter"),
            listOf("X", "Twitter"),
            listOf("com.twitter.android", "com.x.android")
        ),
        Alias(
            listOf("files", "file manager", "my files", "file explorer"),
            listOf("Files", "File Manager", "My Files", "Files by Google"),
            listOf("com.google.android.apps.nbu.files", "com.android.documentsui", "com.sec.android.app.myfiles", "com.coloros.filemanager", "com.oneplus.filemanager")
        ),
        Alias(
            listOf("notes", "keep", "google keep", "note"),
            listOf("Keep Notes", "Notes", "Samsung Notes", "Google Keep"),
            listOf("com.google.android.keep", "com.samsung.android.app.notes", "com.android.notes", "com.coloros.note")
        ),
        Alias(
            listOf("weather", "weather app"),
            listOf("Weather"),
            listOf("com.google.android.apps.weather", "com.sec.android.daemonapp", "com.coloros.weather2", "com.oneplus.weather")
        ),
        Alias(
            listOf("reddit"),
            listOf("Reddit"),
            listOf("com.reddit.frontpage")
        ),
        Alias(
            listOf("uber", "lyft"),
            listOf("Uber", "Lyft"),
            listOf("com.ubercab", "me.lyft.android")
        ),
        Alias(
            listOf("amazon", "amazon shopping"),
            listOf("Amazon", "Amazon Shopping"),
            listOf("com.amazon.mShop.android.shopping", "in.amazon.mShop.android.shopping")
        ),
        Alias(
            listOf("chatgpt", "chat gpt"),
            listOf("ChatGPT"),
            listOf("com.openai.chatgpt")
        ),
        Alias(
            listOf("drive", "google drive"),
            listOf("Drive", "Google Drive"),
            listOf("com.google.android.apps.docs")
        ),
        Alias(
            listOf("meet", "google meet"),
            listOf("Meet", "Google Meet"),
            listOf("com.google.android.apps.meetings", "com.google.android.apps.tachyon")
        ),
        Alias(
            listOf("zoom"),
            listOf("Zoom"),
            listOf("us.zoom.videomeetings")
        ),
        Alias(
            listOf("shazam"),
            listOf("Shazam"),
            listOf("com.shazam.android")
        ),
        Alias(
            listOf("translate", "google translate"),
            listOf("Translate", "Google Translate"),
            listOf("com.google.android.apps.translate")
        ),
        Alias(
            listOf("podcasts", "podcast"),
            listOf("Podcasts", "Google Podcasts", "YouTube Music"),
            listOf("com.google.android.apps.podcasts", "com.google.android.apps.youtube.music")
        ),
        Alias(
            listOf("phonepe", "phone pe", "paytm", "google pay", "gpay", "wallet"),
            listOf("Google Pay", "GPay", "PhonePe", "Paytm", "Wallet"),
            listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm")
        )
    )

    fun normalize(input: String): String {
        var t = input.lowercase(Locale.ROOT)
        t = t.replace(Regex("[^a-z0-9+ ]"), " ")
        t = t.replace(Regex("\\s+"), " ").trim()
        t = t.removeSuffix(" app").trim()
        t = t.removeSuffix(" application").trim()
        return t
    }

    /**
     * Finds the best installed app for a spoken/typed name. Exact label and alias matches win,
     * followed by prefix and substring matches on labels, aliases and package names.
     */
    fun match(query: String, installed: List<AppEntry>): AppEntry? {
        val q = normalize(query)
        if (q.isEmpty() || installed.isEmpty()) return null

        // 1. Exact label match ("YouTube Music" before alias "music" grabs something else).
        installed.firstOrNull { normalize(it.label) == q }?.let { return it }

        // 2. Exact alias match, resolved by package first, then by alias label.
        val exactAlias = aliases.firstOrNull { a ->
            a.keys.any { normalize(it) == q } || a.labels.any { normalize(it) == q }
        }
        if (exactAlias != null) {
            resolveAlias(exactAlias, installed)?.let { return it }
        }

        // 3. Label prefix either way ("calc" -> Calculator, "google maps" -> Maps? handled by alias).
        installed.firstOrNull { normalize(it.label).startsWith(q) || q.startsWith(normalize(it.label)) }?.let { return it }

        // 4. Label contains query ("tube" -> YouTube).
        installed.firstOrNull { normalize(it.label).contains(q) }?.let { return it }

        // 5. Alias contains query or query contains alias key ("open the youtube app" style leftovers).
        val fuzzyAlias = aliases.firstOrNull { a ->
            a.keys.any { k ->
                val nk = normalize(k)
                nk.length >= 3 && (nk.contains(q) || q.contains(nk))
            }
        }
        if (fuzzyAlias != null) {
            resolveAlias(fuzzyAlias, installed)?.let { return it }
        }

        // 6. Package name contains query ("open vending" -> com.android.vending).
        val compact = q.replace(" ", "")
        if (compact.length >= 3) {
            installed.firstOrNull { it.packageName.lowercase(Locale.ROOT).contains(compact) }?.let { return it }
        }
        return null
    }

    private fun resolveAlias(alias: Alias, installed: List<AppEntry>): AppEntry? {
        for (pkg in alias.packages) {
            installed.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.let { return it }
        }
        for (pkg in alias.packages) {
            installed.firstOrNull { it.packageName.startsWith("$pkg.", ignoreCase = true) }?.let { return it }
        }
        for (label in alias.labels) {
            val nl = normalize(label)
            installed.firstOrNull { normalize(it.label) == nl }?.let { return it }
        }
        return null
    }
}

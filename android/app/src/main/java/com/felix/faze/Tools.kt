package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject

data class ToolResult(val ok: Boolean, val text: String)

/** An expected, explainable failure: the message goes back to the model as the tool's result. */
class ToolFailure(message: String) : Exception(message)

interface ToolRunner {
    fun schema(): JSONArray
    fun execute(name: String, args: JSONObject): ToolResult

    /** Checked before the person is asked to approve: a reason to refuse right away (so no approval is wasted), or null. */
    fun precheck(name: String, args: JSONObject): String? = null
}

interface ToolSettings {
    fun tavilyKey(): String
    fun weatherLocation(): String
}

/** Everything that needs a real phone. The tools above it are plain logic, tested without one. */
interface DeviceApi {
    fun now(): String
    fun battery(): String
    fun wifi(): String
    fun setVolume(level: Int): String
    fun openApp(name: String): String
    fun listApps(search: String): String
    fun openUrl(url: String): String
    /** Sets a real alarm in the clock app. days is a list of Calendar day numbers (1 = Sunday); empty means once. */
    fun setAlarm(hour: Int, minute: Int, label: String, days: List<Int>): String
    fun setTimer(seconds: Int, label: String): String
    /** Opens the calendar with the event filled in, ready to save. */
    fun addEvent(title: String, startMillis: Long, endMillis: Long, location: String, notes: String, allDay: Boolean): String
    /** Opens turn-by-turn navigation (mode: driving, walking, bicycling, transit) or just shows the place when show is true. */
    fun navigate(destination: String, mode: String, show: Boolean): String
    /** Events from now over the next [days] days (asks for the Calendar permission the first time). */
    fun readCalendar(days: Int): String
    /** Phone numbers of the contacts whose name contains [name] (asks for the Contacts permission the first time). */
    fun findContact(name: String): String
    /** Where the phone is now, as a place name and coordinates (asks for the Location permission the first time). */
    fun location(): String
    /** Recent calls (asks for the Call log permission the first time). */
    fun readCallLog(count: Int): String
    /** Recent text messages, optionally only from one sender name or number (asks for the SMS permission the first time). */
    fun readSms(count: Int, from: String): String
    /** play_pause, next, previous or stop for whatever music or video is playing. */
    fun mediaControl(action: String): String
    /** Recent notifications from any app (needs Notification access, which opens its Settings page the first time). */
    fun readNotifications(count: Int): String
    fun setFlashlight(on: Boolean): String
    /** off, priority, alarms or silent (needs Do Not Disturb access, which opens its Settings page the first time). */
    fun setDnd(mode: String): String
    /** 0 to 100 percent, or -1 for automatic (needs Modify system settings, which opens its Settings page the first time). */
    fun setBrightness(percent: Int): String
    /** Starts a phone call to [number] right away (asks for the Phone permission the first time). */
    fun callNumber(number: String): String
    /** Sends a text message (asks for the SMS permission the first time). */
    fun sendSms(to: String, message: String): String
    /** Stops (dismiss) or snoozes the alarm that is ringing now, or the next one coming. */
    fun stopAlarm(snooze: Boolean): String
    /** Stops the timer that is ringing or running. */
    fun stopTimer(): String
    /** Opens a song-recognition app so the person can let it hear the music or sing and hum; the result is then read off the screen. */
    fun identifySong(): String
    fun readClipboard(): String
    fun writeClipboard(text: String): String
    fun vibrate(): String

    /** What is on the screen right now, as text (needs root). Throws with a readable reason. */
    fun readScreen(): String
}

object WhenParse {
    /** "07:30", "7:30", "7" or "19:05" to hour and minute, or null. */
    fun clock(text: String): Pair<Int, Int>? {
        val m = Regex("^(\\d{1,2})(?::(\\d{2}))?$").matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toInt(); val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        return if (h in 0..23 && min in 0..59) Pair(h, min) else null
    }

    /** "2026-12-05 14:30" in the phone's time zone to epoch millis, or null. */
    fun dateTime(text: String): Long? = try {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        f.isLenient = false
        f.parse(text.trim().replace('T', ' '))?.time
    } catch (e: Exception) { null }

    /** "2026-12-05" as midnight UTC, which is how the calendar stores a whole-day event, or null. */
    fun day(text: String): Long? = try {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        f.isLenient = false
        f.parse(text.trim().take(10))?.time
    } catch (e: Exception) { null }

    private val names = mapOf("sun" to 1, "mon" to 2, "tue" to 3, "wed" to 4, "thu" to 5, "fri" to 6, "sat" to 7)

    /** "mon,wed,fri", "weekdays", "daily" to Calendar day numbers. */
    fun days(text: String): List<Int> {
        val t = text.trim().lowercase()
        return when {
            t.isEmpty() || t == "once" -> emptyList()
            t == "daily" || t == "every day" -> (1..7).toList()
            t == "weekdays" -> listOf(2, 3, 4, 5, 6)
            t == "weekends" -> listOf(1, 7)
            else -> t.split(Regex("[ ,]+")).mapNotNull { names[it.take(3)] }.distinct()
        }
    }
}

object AppMatch {
    /** Best launcher app for what the user said: exact name, then name starts with it, then contains it. Apps are (label, package). */
    fun find(query: String, apps: List<Pair<String, String>>): Pair<String, String>? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        apps.firstOrNull { it.first.lowercase() == q }?.let { return it }
        apps.filter { it.first.lowercase().startsWith(q) }.minByOrNull { it.first.length }?.let { return it }
        apps.filter { it.first.lowercase().contains(q) }.minByOrNull { it.first.length }?.let { return it }
        return apps.filter { q.contains(it.first.lowercase()) && it.first.length >= 3 }.maxByOrNull { it.first.length }
    }
}

private class Param(val name: String, val type: String, val description: String)

/** The paired computers, for handing them a task. */
interface Computers {
    fun available(): Boolean

    /** Does the task on the computer. Returns (worked, what it said). */
    fun ask(task: String): Pair<Boolean, String>
}

class Tools(
    private val device: DeviceApi,
    private val transport: Transport,
    private val settings: ToolSettings,
    private val memory: MemoryStore? = null,
    private val userTools: UserTools? = null,
    private val eyes: Eyes? = null,
    private val hands: Hands? = null,
    private val scheduler: SchedulerApi? = null,
    private val switches: Switches? = null,
    private val liveControl: LiveControl? = null,
    private val images: ImageMaker? = null,
    private val finder: ImageFinder? = null,
    private val computers: Computers? = null,
    private val delegate: ((String, String) -> String)? = null,
    private val planner: ((String) -> String)? = null,
    private val github: GitHubApi? = null,
) : ToolRunner {

    private fun tool(name: String, description: String, vararg params: Param): JSONObject {
        val props = JSONObject()
        val required = JSONArray()
        for (p in params) {
            props.put(p.name, JSONObject().put("type", p.type).put("description", p.description))
            required.put(p.name)
        }
        val parameters = JSONObject().put("type", "object").put("properties", props).put("required", required)
        return JSONObject().put("type", "function").put("function", JSONObject().put("name", name).put("description", description).put("parameters", parameters))
    }

    override fun schema(): JSONArray {
        val out = JSONArray()
        out.put(tool("get_current_datetime", "Call this whenever the user asks for date or time. Returns current date and time. No arguments."))
        out.put(tool("get_battery_status", "Call this whenever the user asks about battery, charge level, or power status. Returns battery percentage. No arguments."))
        out.put(tool("set_volume", "Call this whenever the user asks to change, raise, lower, mute, or set phone volume. Sets media volume.",
            Param("level", "integer", "volume level, an integer from 0 to 15")))
        out.put(tool("get_wifi_status", "Call this whenever the user asks about WiFi connection or network status. Returns WiFi state. No arguments."))
        out.put(tool("read_clipboard", "Call this whenever the user asks about clipboard contents. Returns clipboard text. No arguments."))
        out.put(tool("write_clipboard", "Call this whenever the user asks to copy, save, or put text into clipboard. Saves text.",
            Param("text", "string", "the exact text to copy to the clipboard")))
        if (memory != null) out.put(tool("remember", "Save ONE short fact about the user for future chats (a lasting preference, name, plan or habit). Call it only when the user asks you to remember something or clearly states something lasting about themselves. Never save secrets, passwords, keys or numbers.", Param("fact", "string", "The fact, as one short sentence"), Param("category", "string", "Where it belongs, such as me, work/faze or people/sister. Use me for facts about the user. A new name creates a new category.")))
        if (memory != null) out.put(tool("recall", "Read the saved notes of one memory category (and its sub-categories), or list the categories with 'index'. Call it before answering questions about a category you were not shown.", Param("category", "string", "A category path such as work/faze, or index")))
        if (userTools != null) {
            out.put(tool("create_tool", "Make a new reusable tool when the user asks for something none of your tools can do and a short JavaScript function could (for example: fetch data from a public web API and reshape it). The code must define function run(args) returning a string or value. Plain JavaScript only (no libraries, no async), plus http_get(url) (https, only the sites you list in domains), now() and log(). For more, declare powers: network (http_get to any https site, and http_post(url, body, contentType)), shell (shell(command) runs sh and returns the output), root (root(command) runs su), files (read_file(path), write_file(path, text), list_dir(path)), screenshot (screenshot() saves a PNG and returns its path), intent (start_intent(json) starts an Android intent: action, data, type, package, class, extras). sleep(ms) works with any power. A tool can only call the functions of the powers it declared. The user reads the code and the powers and approves them once; after that the tool runs without asking.",
                Param("name", "string", "lower_case_name, 3 to 31 characters"), Param("description", "string", "what the tool does, one sentence"),
                Param("parameters", "string", "comma separated, like city:string, days:number (may be empty)"), Param("code", "string", "the JavaScript, defining function run(args)"),
                Param("domains", "string", "comma separated sites http_get may reach, like api.open-meteo.com (empty if none, or if you declare the network power)"),
                Param("powers", "string", "comma separated powers from: network, shell, root, files, screenshot, intent (empty if the tool needs none)")))
            for (s in userTools.schemas()) out.put(s)
        }
        out.put(tool("vibrate", "Call this whenever the user asks to vibrate the phone or get attention physically. No arguments."))
        out.put(tool("search_web", "Call this for current, real-world information like news or live facts. Performs a web search. Never answer from memory.",
            Param("query", "string", "what to search for")))
        out.put(tool("open_url", "Call this when the user asks to open a link or website. Opens a link on the device: https:// pages (also app pages, such as a Google Play or Google Maps link), tel:+234... (opens the dialer), sms:+234... (opens a message), mailto:a@b.com (opens a new email) and geo:0,0?q=place (opens maps).",
            Param("url", "string", "the full link, such as https://example.com or tel:+2348012345678")))
        out.put(tool("set_alarm", "Call this for 'wake me at 7', 'set an alarm'. Sets a real alarm in the clock app, no screens to tap. time is 24 hour HH:mm. repeat is empty for once, or daily, weekdays, weekends, or days such as mon,wed.",
            Param("time", "string", "24 hour time such as 07:30"), Param("label", "string", "what the alarm is for, or an empty string"), Param("repeat", "string", "empty, daily, weekdays, weekends or mon,wed,fri")))
        out.put(tool("set_timer", "Call this for 'timer for 10 minutes'. Starts a real countdown timer in the clock app.",
            Param("minutes", "number", "length in minutes, decimals allowed"), Param("label", "string", "what the timer is for, or an empty string")))
        out.put(tool("add_calendar_event", "Call this for 'add X to my calendar', meetings, appointments, and 'remind me on <date>' reminders. Opens the calendar with the event filled in; the user taps Save. start and end are yyyy-MM-dd HH:mm in the phone's local time: work out the date from get_current_datetime first. Leave end empty for one hour. For things that last the whole day (release dates, birthdays, holidays, deadlines without a time) set all_day to true and give just the date, yyyy-MM-dd, for start (and end for the last day, or leave it empty for one day).",
            Param("title", "string", "event title"), Param("start", "string", "yyyy-MM-dd HH:mm"), Param("end", "string", "yyyy-MM-dd HH:mm or empty"), Param("location", "string", "place or empty"), Param("notes", "string", "details or empty"), Param("all_day", "boolean", "true for a whole-day event, then start is just yyyy-MM-dd")))
        out.put(tool("navigate", "Call this for directions, 'take me to', 'how do I get to', or 'show X on the map'. Opens Google Maps with turn-by-turn navigation to the place (or just the map when show is true). Pass the place name or address as the user said it.",
            Param("destination", "string", "place name or address"), Param("mode", "string", "driving, walking, bicycling or transit"), Param("show", "boolean", "true to only show it on the map instead of starting navigation")))
        out.put(tool("read_calendar", "Call this for 'what is on my calendar', 'am I free tomorrow', 'when is my next meeting'. Lists the user's calendar events starting now. If the phone has not allowed it yet, this asks the user on screen.",
            Param("days", "integer", "how many days ahead to look, 1 to 60")))
        out.put(tool("find_contact", "Call this for 'what is Tunde's number', 'call Mum', 'text Ada'. Looks up contacts by name and returns their phone numbers; then use open_url with tel: or sms: to call or message. If the phone has not allowed it yet, this asks the user on screen.",
            Param("name", "string", "part of the contact's name")))
        out.put(tool("get_location", "Call this for 'where am I', 'near me', 'nearest', 'weather here', 'how far is X'. Returns the phone's current place and coordinates; then use search_web or navigate with the town. If the phone has not allowed it yet, this asks the user on screen."))
        out.put(tool("read_call_log", "Call this for 'who called me', 'missed calls', 'did Ada call'. Lists recent calls with name or number, type and time. If the phone has not allowed it yet, this asks the user on screen.",
            Param("count", "integer", "how many recent calls, 1 to 30")))
        out.put(tool("read_sms", "Call this for 'read my texts', 'what did the bank text me', 'any code from X'. Lists recent text messages (newest first). Leave from empty for all senders, or give part of a name or number. If the phone has not allowed it yet, this asks the user on screen.",
            Param("count", "integer", "how many messages, 1 to 20"), Param("from", "string", "part of the sender's name or number, or an empty string")))
        out.put(tool("media_control", "Call this for 'pause the music', 'next song', 'previous track', 'stop playing'. Controls whatever is playing (Spotify, YouTube Music, a video). action is play_pause, next, previous or stop.",
            Param("action", "string", "play_pause, next, previous or stop")))
        out.put(tool("read_notifications", "Call this for 'what notifications do I have', 'did anyone message me on WhatsApp', 'what did that notification say'. Lists the most recent notifications from all apps. The first time, the user must switch on Notification access for Faze: this opens that page for them.",
            Param("count", "integer", "how many, 1 to 30")))
        out.put(tool("set_flashlight", "Call this for 'turn on the flashlight', 'torch on/off'. Switches the phone's flashlight.",
            Param("enabled", "boolean", "true for on, false for off")))
        out.put(tool("set_dnd", "Call this for 'do not disturb', 'silence notifications', 'turn DND off'. mode is off, priority (only important), alarms (alarms only) or silent (total silence). The first time the user must switch on Do Not Disturb access for Faze: this opens that page for them.",
            Param("mode", "string", "off, priority, alarms or silent")))
        out.put(tool("set_brightness", "Call this for 'make the screen brighter/dimmer', 'brightness to 30%', 'auto brightness'. The first time the user must switch on Modify system settings for Faze: this opens that page for them.",
            Param("percent", "integer", "0 to 100, or -1 for automatic brightness")))
        out.put(tool("call_phone", "Call this for 'call Mum', 'ring Tunde'. Starts a phone call right away to a phone number: find the number with find_contact first if the user gave a name. The user is asked to confirm before it dials.",
            Param("number", "string", "the phone number, e.g. +2348012345678"), Param("name", "string", "who it is, for the confirmation, or an empty string")))
        out.put(tool("send_sms", "Call this for 'text Ada that I'm late'. Sends a text message right away to a phone number: find the number with find_contact first if the user gave a name. The user is asked to confirm the exact message before it is sent.",
            Param("number", "string", "the phone number"), Param("message", "string", "the text to send"), Param("name", "string", "who it is, for the confirmation, or an empty string")))
        out.put(tool("stop_alarm", "Call this for 'stop the alarm', 'turn off that alarm', 'snooze'. Silences the alarm that is ringing right now (or snoozes it when snooze is true). If it is still ringing afterwards, use read_screen and tap Dismiss or Stop.",
            Param("snooze", "boolean", "true to snooze instead of dismiss")))
        out.put(tool("stop_timer", "Call this for 'stop the timer', 'the timer is ringing', 'cancel my timer'. Stops the timer that is ringing or counting down. If it is still ringing afterwards, use read_screen and tap Stop."))
        out.put(tool("identify_song", "Call this for 'what song is this', 'what is playing', 'name that tune', 'I want to hum a song'. Opens Shazam (or the Google app's Search a song) ready to listen: it hears music playing nearby, or the user can sing or hum. Then wait about 10 seconds, read_screen, and tell the user the song and artist it found."))
        if (github != null && github.connected()) {
            out.put(tool("github_repos", "Call this for 'my repos', 'what repos do I have', 'my projects on GitHub'. Lists the user's GitHub repositories (most recently pushed first)."))
            out.put(tool("github_repo", "Call this to understand or audit a GitHub repository: description, languages, file tree, README and activity. Then read the important files with github_read_file.",
                Param("repo", "string", "owner/name, for example 1R0N-SP1DER/felix-ai")))
            out.put(tool("github_read_file", "Call this to read one file (or list one folder) of a GitHub repository, for example a manifest, entry point, CI workflow or config. Use it after github_repo.",
                Param("repo", "string", "owner/name"), Param("path", "string", "path inside the repo, such as README.md or src/main.py; a folder path lists it")))
            out.put(tool("github_commits", "Call this for recent activity on a GitHub repository: the latest commits.", Param("repo", "string", "owner/name")))
            out.put(tool("github_issues", "Call this for the open issues of a GitHub repository.", Param("repo", "string", "owner/name")))
        }
        out.put(tool("open_app", "Call this when the user asks to open, launch or start an app (YouTube, Spotify, Chrome, Settings...). Launches it by name.",
            Param("app", "string", "the app's name, for example YouTube or Spotify")))
        out.put(tool("install_app", "Call this to install or update an app. It opens the app's Google Play page directly, which is much faster than opening Play and searching. Pass the package id (like org.mozilla.firefox) or the app's name; if the name is not a well-known app, find its package id with search_web first. Then read_screen and tap Install.",
            Param("app", "string", "the package id (best) or the app's name")))
        if (delegate != null) out.put(tool("delegate", "Hand side jobs to helper models that work at the same time while you wait (each can search the web). Use it when a question has several independent parts: compare options, look several things up, read or summarise long material. One self-contained job per line, up to 4. Their answers come back together and you write the final answer.",
            Param("tasks", "string", "one self-contained job per line"), Param("kind", "string", "research (default, web lookups) or quick (short answers)")))
        if (planner != null) out.put(tool("plan_route", "Call this first for any task that takes several steps on the phone (install an app, set something up, send something, change a setting, book). A second model works out the shortest route using your tools and returns numbered steps; follow them. Skip it for one-step requests.",
            Param("goal", "string", "the whole task, in one sentence, with every detail the user gave")))
        out.put(tool("list_apps", "Call this to see which apps are installed on the phone, optionally filtered by name. Use it when open_app cannot find an app.",
            Param("search", "string", "part of an app's name to filter by, or a single space for every app")))
        out.put(tool("get_weather", "Call this for the current weather or today's temperature, rain chance and conditions in a place. Fast and reliable; prefer it over search_web for weather. Pass an empty city for the user's default place.",
            Param("city", "string", "the place to get the weather for, for example Lagos; an empty string means the user's default place")))
        out.put(tool("read_screen", "Call this to see what is on the phone's screen right now: which app is in front and its visible text, buttons and fields, each with the point to tap. Use it when the user asks what is on the screen, asks you to read something in another app, or before you try to do something in an app. No arguments."))
        if (eyes != null) out.put(tool("look_at_screen", "Call this to LOOK at the phone's screen with a vision model and answer a question about it: pictures, games, video, charts, or an app whose text read_screen cannot see. Slower than read_screen, so try read_screen first for plain text and buttons. The screenshot is sent to a cloud model.",
            Param("question", "string", "what to find out, for example: what is in this picture, or which button looks like Send")))
        if (switches != null) {
            out.put(tool("set_mobile_data", "Call this when the user asks to turn mobile data (cellular data) on or off right now. Works with the screen locked.", Param("enabled", "boolean", "true to turn it on, false to turn it off")))
            out.put(tool("set_wifi", "Call this when the user asks to turn Wi-Fi on or off right now. Works with the screen locked.", Param("enabled", "boolean", "true to turn it on, false to turn it off")))
            out.put(tool("set_bluetooth", "Call this when the user asks to turn Bluetooth on or off right now. Works with the screen locked.", Param("enabled", "boolean", "true to turn it on, false to turn it off")))
        }
        if (scheduler != null && switches != null) {
            out.put(tool("schedule_action", "Flip a switch at a set time, even with the phone locked and with no conversation: use for 'turn off my mobile data at 11pm', 'turn Wi-Fi on at 7am', 'turn Bluetooth off in an hour'. action is set_mobile_data, set_wifi or set_bluetooth. Give EITHER in_minutes OR at (HH:mm 24 hour clock, the next time it is that time); put 0 in in_minutes or an empty string in at for the one you do not use.",
                Param("action", "string", "set_mobile_data, set_wifi or set_bluetooth"),
                Param("enabled", "boolean", "true to turn it on, false to turn it off"),
                Param("in_minutes", "integer", "Minutes from now, or 0 when using at"),
                Param("at", "string", "Clock time HH:mm on a 24 hour clock, or empty when using in_minutes"),
                Param("repeat_minutes", "integer", "0 to do it once, otherwise how often: 1440 daily. At least 15")))
        }
        if (scheduler != null) {
            out.put(tool("schedule_task", "Run something later or on repeat. Use when the user says things like 'remind me in 20 minutes', 'every morning at 7 tell me the weather', 'check my battery every hour'. Give EITHER in_minutes OR at (HH:mm 24 hour clock, the next time it is that time); put 0 in in_minutes or an empty string in at for the one you do not use. The task is then run as if the user had typed it, at that time. Write the task as the instruction to follow later.",
                Param("task", "string", "What to do at that time, as a short instruction"),
                Param("in_minutes", "integer", "Minutes from now, or 0 when using at"),
                Param("at", "string", "Clock time HH:mm on a 24 hour clock, or empty when using in_minutes"),
                Param("repeat_minutes", "integer", "0 to run once, otherwise how often to repeat: 60 hourly, 1440 daily. At least 15")))
            out.put(tool("list_scheduled", "Call this when the user asks what is scheduled or what reminders they have. No arguments."))
            out.put(tool("cancel_scheduled", "Cancel a scheduled task. Use list_scheduled first if you do not know its id.", Param("id", "string", "The task id, like t1")))
        }
        if (images != null) out.put(tool("generate_image", "Call this when the user asks you to make, draw, design or generate a picture or image (an illustration, a logo idea, a poster, a photo-like scene). Describe the picture in detail in English: subject, style, colours, mood. The picture appears in the chat by itself.",
            Param("prompt", "string", "a detailed description of the picture"), Param("shape", "string", "square, portrait or landscape")))
        if (finder != null) out.put(tool("find_images", "Call this when the user asks to see, find or show a picture or photo of something that already exists, or asks what something looks like (a place, an animal, a product, a person's work, a plant). The pictures from the web appear in the chat by themselves. To make a NEW picture, use generate_image instead.",
            Param("query", "string", "what to find pictures of, as a short search phrase"), Param("count", "integer", "how many pictures, 1 to 4")))
        if (computers?.available() == true) out.put(tool("ask_computer", "Call this when the user asks you to do something on their computer (open a program, find or read a file, run a command, anything the computer can do that this phone cannot). The computer does it as its own chat and returns what happened.", Param("task", "string", "what the computer should do, in plain words")))
        if (liveControl != null) out.put(tool("end_live", "Call this when the user asks to end, stop or leave live mode or the voice chat (for example: end live, stop the call, bye). Say a short goodbye in the same reply; the conversation closes after you finish speaking. No arguments."))
        if (hands != null) {
            out.put(tool("tap", "Call this to tap the screen at a point. Read the screen first (read_screen) to get the point of the button or field. Then read it again to check what happened.",
                Param("x", "integer", "pixels from the left edge"), Param("y", "integer", "pixels from the top edge")))
            out.put(tool("long_press", "Call this to press and hold a point on the screen (opens menus, selects text). Same points as tap.",
                Param("x", "integer", "pixels from the left edge"), Param("y", "integer", "pixels from the top edge")))
            out.put(tool("swipe", "Call this to swipe or scroll: drag from one point to another. To scroll a list down, swipe from a lower point up to a higher one.",
                Param("x1", "integer", "start, pixels from the left"), Param("y1", "integer", "start, pixels from the top"),
                Param("x2", "integer", "end, pixels from the left"), Param("y2", "integer", "end, pixels from the top")))
            out.put(tool("type_text", "Call this to type text into the field that is focused (tap the field first). Up to ${InputCommands.MAX_TEXT} characters.",
                Param("text", "string", "the text to type")))
            out.put(tool("press_key", "Call this to press a key. Keys: ${InputCommands.KEYS.keys.joinToString(", ")}.",
                Param("key", "string", "one of the keys listed")))
        }
        return out
    }

    fun names(): List<String> {
        val s = schema()
        return (0 until s.length()).map { s.getJSONObject(it).getJSONObject("function").getString("name") }
    }

    override fun precheck(name: String, args: JSONObject): String? = when {
        name != "create_tool" -> null
        userTools == null -> "tools can't be made here"
        else -> userTools.precheck(args)
    }

    override fun execute(name: String, args: JSONObject): ToolResult {
        return try {
            when (name) {
                "remember" -> {
                    val r = memory?.add(args.optString("fact", ""), args.optString("category", "")) ?: MemoryResult(false, "memory is not available")
                    if (r.ok) ok(r.message) else fail(r.message)
                }
                "recall" -> if (memory == null) fail("memory is not available") else ok(memory.recall(args.optString("category", "")))
                "create_tool" -> userTools?.create(args) ?: fail("tools can't be made here")
                "get_current_datetime" -> ok(device.now())
                "get_battery_status" -> ok(device.battery())
                "get_wifi_status" -> ok(device.wifi())
                "read_clipboard" -> ok(device.readClipboard())
                "vibrate" -> ok(device.vibrate())
                "write_clipboard" -> {
                    val text = args.optString("text", "")
                    if (text.isEmpty()) fail("there is nothing to copy") else ok(device.writeClipboard(text))
                }
                "set_volume" -> {
                    if (!args.has("level")) fail("level is required, an integer from 0 to 15")
                    else ok(device.setVolume(args.optInt("level", 0).coerceIn(0, 15)))
                }
                "open_url" -> {
                    val url = args.optString("url", "").trim()
                    if (!AppStore.openable(url)) fail("the link must start with https://, http://, tel:, sms:, mailto: or geo:")
                    else ok(device.openUrl(url))
                }
                "open_app" -> {
                    val app = args.optString("app", "").trim()
                    if (app.isEmpty()) fail("which app?") else ok(device.openApp(app))
                }
                "set_alarm" -> {
                    val t = WhenParse.clock(args.optString("time", ""))
                    if (t == null) fail("time must be HH:mm on a 24 hour clock") else
                        ok(device.setAlarm(t.first, t.second, args.optString("label", "").trim(), WhenParse.days(args.optString("repeat", ""))))
                }
                "set_timer" -> {
                    val secs = Math.round(args.optDouble("minutes", 0.0) * 60).toInt()
                    if (secs <= 0 || secs > 86400) fail("minutes must be between a fraction of a minute and 1440") else ok(device.setTimer(secs, args.optString("label", "").trim()))
                }
                "add_calendar_event" -> {
                    val title = args.optString("title", "").trim()
                    val allDay = args.optBoolean("all_day", false)
                    val endText = args.optString("end", "").trim()
                    val start = if (allDay) WhenParse.day(args.optString("start", "")) else WhenParse.dateTime(args.optString("start", ""))
                    val end = if (allDay) (if (endText.isEmpty()) start?.plus(86_400_000L) else WhenParse.day(endText)?.plus(86_400_000L))
                        else if (endText.isEmpty()) start?.plus(3_600_000L) else WhenParse.dateTime(endText)
                    if (title.isEmpty()) fail("what is the event called?")
                    else if (start == null || end == null) fail(if (allDay) "for an all-day event the dates must look like 2026-12-05" else "start and end must look like 2026-12-05 14:30")
                    else if (end <= start) fail("the end must be after the start")
                    else ok(device.addEvent(title, start, end, args.optString("location", "").trim(), args.optString("notes", "").trim(), allDay))
                }
                "navigate" -> {
                    val place = args.optString("destination", "").trim()
                    if (place.isEmpty()) fail("where to?") else ok(device.navigate(place, args.optString("mode", "driving").trim().lowercase(), args.optBoolean("show", false)))
                }
                "read_calendar" -> ok(device.readCalendar(if (args.has("days")) args.optInt("days", 7).coerceIn(1, 60) else 7))
                "find_contact" -> {
                    val n = args.optString("name", "").trim()
                    if (n.isEmpty()) fail("whose number?") else ok(device.findContact(n))
                }
                "get_location" -> ok(device.location())
                "read_call_log" -> ok(device.readCallLog(if (args.has("count")) args.optInt("count", 10).coerceIn(1, 30) else 10))
                "read_sms" -> ok(device.readSms(if (args.has("count")) args.optInt("count", 5).coerceIn(1, 20) else 5, args.optString("from", "").trim()))
                "media_control" -> {
                    val a = args.optString("action", "").trim().lowercase()
                    if (a !in setOf("play_pause", "next", "previous", "stop")) fail("action must be play_pause, next, previous or stop") else ok(device.mediaControl(a))
                }
                "read_notifications" -> ok(device.readNotifications(if (args.has("count")) args.optInt("count", 10).coerceIn(1, 30) else 10))
                "set_flashlight" -> ok(device.setFlashlight(flag(args)))
                "set_dnd" -> {
                    val m = args.optString("mode", "").trim().lowercase()
                    if (m !in setOf("off", "priority", "alarms", "silent")) fail("mode must be off, priority, alarms or silent") else ok(device.setDnd(m))
                }
                "set_brightness" -> {
                    val p = args.optInt("percent", Int.MIN_VALUE)
                    if (p != -1 && p !in 0..100) fail("percent must be 0 to 100, or -1 for automatic") else ok(device.setBrightness(p))
                }
                "call_phone" -> {
                    val n = args.optString("number", "").trim()
                    if (!Regex("^\\+?[0-9 ()-]{3,20}$").matches(n)) fail("that is not a phone number") else ok(device.callNumber(n.replace(Regex("[ ()-]"), "")))
                }
                "send_sms" -> {
                    val n = args.optString("number", "").trim()
                    val m = args.optString("message", "").trim()
                    if (!Regex("^\\+?[0-9 ()-]{3,20}$").matches(n)) fail("that is not a phone number")
                    else if (m.isEmpty()) fail("what should the message say?")
                    else ok(device.sendSms(n.replace(Regex("[ ()-]"), ""), m))
                }
                "stop_alarm" -> ok(device.stopAlarm(args.optBoolean("snooze", false)))
                "stop_timer" -> ok(device.stopTimer())
                "identify_song" -> ok(device.identifySong())
                "install_app" -> {
                    val app = args.optString("app", "").trim()
                    val url = AppStore.link(app)
                    val said = device.openUrl(url)
                    ok(if (AppStore.direct(app)) "$said This is the app's own Play page: read_screen, then tap Install." else "$said That is Play's search for '$app', not the app's page: read_screen and open the right result, or find the package id with search_web and call install_app again.")
                }
                "delegate" -> delegate?.let { ok(it(args.optString("kind", "research"), args.optString("tasks", ""))) } ?: fail("helpers are not available")
                "plan_route" -> planner?.let { ok(it(args.optString("goal", ""))) } ?: fail("the planner is not available")
                "list_apps" -> ok(device.listApps(args.optString("search", "")))
                "read_screen" -> ok(device.readScreen())
                "find_images" -> finder?.let { ok(it.find(args.optString("query", ""), if (args.has("count")) args.optInt("count", 3) else 3)) } ?: fail("finding pictures is not available")
                "generate_image" -> images?.let { ok(it.make(args.optString("prompt", ""), args.optString("shape", "square"))) } ?: fail("image making is not available")
                "set_mobile_data" -> switches?.let { ok(it.mobileData(flag(args))) } ?: fail("not available")
                "set_wifi" -> switches?.let { ok(it.wifi(flag(args))) } ?: fail("not available")
                "set_bluetooth" -> switches?.let { ok(it.bluetooth(flag(args))) } ?: fail("not available")
                "schedule_action" -> if (scheduler == null || switches == null) fail("scheduling is not available") else {
                    val tool = args.optString("action", "").trim()
                    if (tool !in ScheduledActions.ALLOWED) throw ToolFailure("action must be one of: ${ScheduledActions.ALLOWED.joinToString(", ")}")
                    val enabled = flag(args)
                    val inMin = args.optInt("in_minutes", 0).takeIf { it > 0 }
                    val whenAt = ScheduleTime.resolve(inMin, args.optString("at", "").ifBlank { null }, scheduler.now(), scheduler.zone())
                    val every = ScheduleTime.repeat(args.optInt("repeat_minutes", 0))
                    val label = ScheduledActions.label(tool, enabled)
                    val task = scheduler.add(label, whenAt, every, ScheduledAction(tool, enabled))
                    ok("Scheduled ${task.id}: $label at ${ScheduleTime.describe(task.nextAt, scheduler.now(), scheduler.zone())}, ${ScheduleTime.everyText(every)}. It runs by itself, even with the phone locked.")
                }
                "schedule_task" -> scheduler?.let { s ->
                    val inMin = args.optInt("in_minutes", 0).takeIf { it > 0 }
                    val at = args.optString("at", "").ifBlank { null }
                    val whenAt = ScheduleTime.resolve(inMin, at, s.now(), s.zone())
                    val every = ScheduleTime.repeat(args.optInt("repeat_minutes", 0))
                    val task = s.add(args.optString("task", ""), whenAt, every)
                    ok("Scheduled ${task.id}: \"${task.prompt}\" at ${ScheduleTime.describe(task.nextAt, s.now(), s.zone())}, ${ScheduleTime.everyText(task.everyMinutes)}.")
                } ?: fail("scheduling is not available")
                "list_scheduled" -> scheduler?.let { s ->
                    val items = s.list()
                    if (items.isEmpty()) ok("Nothing is scheduled.")
                    else ok(items.joinToString("\n") { "${it.id}: \"${it.prompt}\" next at ${ScheduleTime.describe(it.nextAt, s.now(), s.zone())}, ${ScheduleTime.everyText(it.everyMinutes)}" })
                } ?: fail("scheduling is not available")
                "cancel_scheduled" -> scheduler?.let { s ->
                    val id = args.optString("id", "")
                    if (s.cancel(id)) ok("Cancelled $id.") else fail("there is no scheduled task $id")
                } ?: fail("scheduling is not available")
                "ask_computer" -> computers?.let { c -> args.optString("task", "").trim().let { t -> if (t.isEmpty()) fail("no task given") else c.ask(t).let { r -> if (r.first) ok(r.second) else fail(r.second) } } } ?: fail("no computer is linked")
                "end_live" -> liveControl?.let { if (it.active()) { it.endAfterSpeech(); ok("Ending after the goodbye.") } else fail("there is no live or voice chat running") } ?: fail("not available")
                "tap" -> hands?.let { ok(it.tap(int(args, "x"), int(args, "y"))) } ?: fail("controlling the screen is not available")
                "long_press" -> hands?.let { ok(it.longPress(int(args, "x"), int(args, "y"))) } ?: fail("controlling the screen is not available")
                "swipe" -> hands?.let { ok(it.swipe(int(args, "x1"), int(args, "y1"), int(args, "x2"), int(args, "y2"))) } ?: fail("controlling the screen is not available")
                "type_text" -> hands?.let { ok(it.typeText(args.optString("text", ""))) } ?: fail("controlling the screen is not available")
                "press_key" -> hands?.let { ok(it.pressKey(args.optString("key", ""))) } ?: fail("controlling the screen is not available")
                "look_at_screen" -> if (eyes == null) fail("looking at the screen is not available") else ok(eyes.look(args.optString("question", "")))
                "get_weather" -> {
                    val city = args.optString("city", "").trim().ifEmpty { settings.weatherLocation().trim() }
                    ok(Weather.get(transport, city))
                }
                "github_repos" -> ok(github!!.repos())
                "github_repo" -> ok(github!!.repo(args.optString("repo")))
                "github_read_file" -> ok(github!!.file(args.optString("repo"), args.optString("path")))
                "github_commits" -> ok(github!!.commits(args.optString("repo")))
                "github_issues" -> ok(github!!.issues(args.optString("repo")))
                "search_web" -> {
                    val query = args.optString("query", "").trim()
                    if (query.isEmpty()) fail("what should I search for?") else {
                        val level = Effort.active
                        val found = Search.tavily(transport, settings.tavilyKey(), query, Effort.searchResults(level))
                        // From Medium up the answer is backed with pictures too (they appear in the chat; the AI is told so).
                        val pics = if (Effort.enriches(level) && finder != null) try { "\n" + finder.find(query, 3) } catch (e: ToolFailure) { "" } else ""
                        ok(found + pics)
                    }
                }
                else -> if (userTools != null && userTools.has(name)) userTools.run(name, args) else fail("unknown tool: $name")
            }
        } catch (e: ToolFailure) {
            fail(e.message ?: "$name failed")
        } catch (e: Exception) {
            fail("$name failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun int(args: JSONObject, name: String): Int {
        if (!args.has(name) || args.isNull(name)) throw ToolFailure("$name is required (a whole number of pixels)")
        return args.optInt(name, Int.MIN_VALUE).also { if (it == Int.MIN_VALUE) throw ToolFailure("$name must be a whole number") }
    }

    private fun flag(args: JSONObject): Boolean {
        if (!args.has("enabled") || args.isNull("enabled")) throw ToolFailure("enabled is required (true or false)")
        return args.optBoolean("enabled")
    }

    private fun ok(text: String) = ToolResult(true, text)

    private fun fail(text: String) = ToolResult(false, text)
}

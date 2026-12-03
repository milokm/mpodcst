package com.meupodcast.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Xml
import android.widget.Toast
import androidx.core.text.HtmlCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class Podcast(
    val id: String,
    val feedUrl: String,
    val title: String,
    val author: String,
    val artwork: String,
)

data class Episode(
    val id: String,
    val podcastId: String,
    val podcastTitle: String,
    val title: String,
    val description: String,
    val pubDate: Long,
    val audioUrl: String,
    val image: String,
    val duration: String,
)

fun md5(s: String): String =
    MessageDigest.getInstance("MD5").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }.take(16)

object Repo {
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val subscriptions = MutableStateFlow<List<Podcast>>(emptyList())

    /** episodeId -> caminho do arquivo baixado */
    val downloads = MutableStateFlow<Map<String, String>>(emptyMap())

    /** episodeId -> progresso 0..1 dos downloads em andamento */
    val progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    val podcasts = ConcurrentHashMap<String, Podcast>()
    val episodeIndex = ConcurrentHashMap<String, Episode>()
    val feedCache = ConcurrentHashMap<String, List<Episode>>()

    var lastQuery: String = ""
    var lastResults: List<Podcast> = emptyList()

    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit().putFloat("speed", v).apply()

    fun init(ctx: Context) {
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("podcast", Context.MODE_PRIVATE)

        val subs = JSONArray(prefs.getString("subs", "[]"))
        subscriptions.value = (0 until subs.length()).map { podcastFromJson(subs.getJSONObject(it)) }
        subscriptions.value.forEach { podcasts[it.id] = it }

        val dl = JSONObject(prefs.getString("dl", "{}"))
        val map = HashMap<String, String>()
        dl.keys().forEach { k ->
            val o = dl.getJSONObject(k)
            val path = o.getString("path")
            if (File(path).exists()) {
                map[k] = path
                episodeIndex[k] = episodeFromJson(o.getJSONObject("ep"))
            }
        }
        downloads.value = map
    }

    // ---------- inscrições ----------

    fun subscribe(p: Podcast) {
        if (subscriptions.value.any { it.id == p.id }) return
        subscriptions.value = subscriptions.value + p
        saveSubs()
    }

    fun unsubscribe(p: Podcast) {
        subscriptions.value = subscriptions.value.filter { it.id != p.id }
        saveSubs()
    }

    private fun saveSubs() {
        val arr = JSONArray()
        subscriptions.value.forEach { arr.put(podcastToJson(it)) }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    // ---------- posição de reprodução ----------

    fun getPos(id: String): Long = prefs.getLong("pos_$id", 0L)
    fun setPos(id: String, pos: Long) = prefs.edit().putLong("pos_$id", pos).apply()

    // ---------- rede ----------

    private fun newCall(url: String) =
        client.newCall(Request.Builder().url(url).header("User-Agent", "MeuPodcast/1.0").build())

    /** Busca podcasts pela API pública do iTunes (sem chave). */
    suspend fun search(term: String): List<Podcast> = withContext(Dispatchers.IO) {
        val url = "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=40&term=" +
            URLEncoder.encode(term, "UTF-8")
        val body = newCall(url).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body!!.string()
        }
        val arr = JSONObject(body).getJSONArray("results")
        val list = (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val feed = o.optString("feedUrl")
            if (feed.isBlank()) null
            else Podcast(
                id = md5(feed),
                feedUrl = feed,
                title = o.optString("collectionName"),
                author = o.optString("artistName"),
                artwork = o.optString("artworkUrl600"),
            ).also { podcasts[it.id] = it }
        }
        lastQuery = term
        lastResults = list
        list
    }

    suspend fun loadEpisodes(p: Podcast): List<Episode> = withContext(Dispatchers.IO) {
        newCall(p.feedUrl).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val list = parseFeed(p, r.body!!.byteStream())
            feedCache[p.id] = list
            list.forEach { episodeIndex[it.id] = it }
            list
        }
    }

    // ---------- downloads ----------

    fun startDownload(e: Episode) {
        if (progress.value.containsKey(e.id) || downloads.value.containsKey(e.id)) return
        progress.update { it + (e.id to 0f) }
        scope.launch {
            val dir = File(app.filesDir, "episodes").apply { mkdirs() }
            var ext = e.audioUrl.substringBefore('?').substringAfterLast('.', "mp3").take(4)
            if (ext.isEmpty() || !ext.all { it.isLetterOrDigit() }) ext = "mp3"
            val target = File(dir, "${e.id}.$ext")
            val tmp = File(dir, "${e.id}.part")
            try {
                newCall(e.audioUrl).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    val body = r.body!!
                    val total = body.contentLength()
                    var done = 0L
                    var lastPct = -1
                    body.byteStream().use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (total > 0) {
                                    val pct = (done * 100 / total).toInt()
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        progress.update { it + (e.id to pct / 100f) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (!tmp.renameTo(target)) throw IOException("Falha ao salvar o arquivo")
                episodeIndex[e.id] = e
                downloads.update { it + (e.id to target.absolutePath) }
                saveDownloads()
                toast("Download concluído")
            } catch (ex: Exception) {
                tmp.delete()
                toast("Falha no download: ${ex.message}")
            } finally {
                progress.update { it - e.id }
            }
        }
    }

    fun deleteDownload(e: Episode) {
        downloads.value[e.id]?.let { File(it).delete() }
        downloads.update { it - e.id }
        saveDownloads()
    }

    private fun saveDownloads() {
        val o = JSONObject()
        downloads.value.forEach { (id, path) ->
            val ep = episodeIndex[id] ?: return@forEach
            o.put(id, JSONObject().put("path", path).put("ep", episodeToJson(ep)))
        }
        prefs.edit().putString("dl", o.toString()).apply()
    }

    fun toast(msg: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show() }
    }

    // ---------- JSON ----------

    private fun podcastToJson(p: Podcast) = JSONObject()
        .put("id", p.id).put("feed", p.feedUrl).put("title", p.title)
        .put("author", p.author).put("art", p.artwork)

    private fun podcastFromJson(o: JSONObject) = Podcast(
        o.getString("id"), o.getString("feed"), o.optString("title"),
        o.optString("author"), o.optString("art"),
    )

    private fun episodeToJson(e: Episode) = JSONObject()
        .put("id", e.id).put("pid", e.podcastId).put("ptitle", e.podcastTitle)
        .put("title", e.title).put("desc", e.description).put("date", e.pubDate)
        .put("url", e.audioUrl).put("img", e.image).put("dur", e.duration)

    private fun episodeFromJson(o: JSONObject) = Episode(
        o.getString("id"), o.optString("pid"), o.optString("ptitle"),
        o.optString("title"), o.optString("desc"), o.optLong("date"),
        o.optString("url"), o.optString("img"), o.optString("dur"),
    )

    // ---------- RSS ----------

    private val dateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss z",
        "EEE, dd MMM yyyy HH:mm Z",
        "dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
    )

    private fun parseDate(s: String): Long {
        val t = s.trim()
        for (f in dateFormats) {
            try {
                return SimpleDateFormat(f, Locale.US).parse(t)!!.time
            } catch (e: Exception) {
                // tenta o próximo formato
            }
        }
        return 0L
    }

    private fun htmlToText(s: String): String =
        HtmlCompat.fromHtml(s, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()

    private fun parseFeed(p: Podcast, input: InputStream): List<Episode> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        var inItem = false
        var inImage = false
        var chTitle = ""
        var chImg = ""

        var title = ""
        var desc = ""
        var content = ""
        var date = 0L
        var url = ""
        var img = ""
        var guid = ""
        var dur = ""

        val raw = ArrayList<Episode>()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val n = parser.name
                if (n == "item") {
                    inItem = true
                    title = ""; desc = ""; content = ""; date = 0L
                    url = ""; img = ""; guid = ""; dur = ""
                } else if (inItem) {
                    when (n) {
                        "title" -> title = parser.nextText()
                        "description", "itunes:summary" -> {
                            val s = parser.nextText()
                            if (desc.isBlank()) desc = s
                        }
                        "content:encoded" -> content = parser.nextText()
                        "pubDate" -> date = parseDate(parser.nextText())
                        "enclosure" -> url = parser.getAttributeValue(null, "url") ?: ""
                        "itunes:image" -> img = parser.getAttributeValue(null, "href") ?: ""
                        "guid" -> guid = parser.nextText()
                        "itunes:duration" -> dur = parser.nextText()
                    }
                } else {
                    when (n) {
                        "image" -> inImage = true
                        "title" -> if (!inImage && chTitle.isEmpty()) chTitle = parser.nextText()
                        "itunes:image" -> if (chImg.isEmpty()) chImg = parser.getAttributeValue(null, "href") ?: ""
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                when (parser.name) {
                    "image" -> inImage = false
                    "item" -> {
                        inItem = false
                        if (url.isNotBlank()) {
                            val body = if (content.isNotBlank()) content else desc
                            raw.add(
                                Episode(
                                    id = md5(guid.ifBlank { url }),
                                    podcastId = p.id,
                                    podcastTitle = p.title,
                                    title = title.trim(),
                                    description = htmlToText(body),
                                    pubDate = date,
                                    audioUrl = url.trim(),
                                    image = img,
                                    duration = dur.trim(),
                                )
                            )
                        }
                    }
                }
            }
            ev = parser.next()
        }

        val fallbackArt = p.artwork.ifBlank { chImg }
        return raw
            .distinctBy { it.id }
            .map {
                it.copy(
                    image = it.image.ifBlank { fallbackArt },
                    podcastTitle = p.title.ifBlank { chTitle },
                )
            }
    }
}

package com.getmovies.updates

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** An update the user saved, marked as posted, or asked to be reminded about. */
data class Kept(
    val item: Item,
    val saved: Boolean = false,
    val posted: Boolean = false,
    val remind: Boolean = false,
    val reminded: Int = 0,
    val changed: Long = 0,
    val summary: String = "",
    val summaryLabel: String = "",
    val summarized: Long = 0
)

object Store {
    private const val DAY = 86_400_000L
    private lateinit var dir: File
    private val items = LinkedHashMap<String, Item>()
    private val kept = LinkedHashMap<String, Kept>()
    private val seen = HashMap<String, Long>()
    private var loaded = false

    @Synchronized
    fun init(c: Context) {
        if (loaded) return
        dir = c.applicationContext.filesDir
        readArray("items.json") { val i = Item.fromJson(it); items[i.id] = i }
        readArray("kept.json") {
            val i = Item.fromJson(it.getJSONObject("item"))
            kept[i.id] = Kept(i, it.optBoolean("saved"), it.optBoolean("posted"),
                it.optBoolean("remind"), it.optInt("reminded"), it.optLong("changed"),
                it.optString("summary"), it.optString("sumLabel"), it.optLong("sumTime"))
        }
        readArray("seen.json") { seen[it.getString("id")] = it.getLong("t") }
        loaded = true
    }

    private fun readArray(name: String, each: (JSONObject) -> Unit) {
        val f = File(dir, name)
        if (!f.exists()) return
        try {
            val a = JSONArray(f.readText())
            for (i in 0 until a.length()) each(a.getJSONObject(i))
        } catch (_: Exception) {
            // A damaged file is ignored; fresh data replaces it.
        }
    }

    private fun write(name: String, a: JSONArray) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(File(dir, name))
    }

    private fun saveFeed() {
        write("items.json", JSONArray().also { a -> items.values.forEach { a.put(it.toJson()) } })
        write("seen.json", JSONArray().also { a ->
            seen.forEach { (id, t) -> a.put(JSONObject().put("id", id).put("t", t)) }
        })
    }

    private fun saveKept() {
        write("kept.json", JSONArray().also { a ->
            kept.values.forEach {
                a.put(JSONObject().put("item", it.item.toJson()).put("saved", it.saved)
                    .put("posted", it.posted).put("remind", it.remind)
                    .put("reminded", it.reminded).put("changed", it.changed)
                    .put("summary", it.summary).put("sumLabel", it.summaryLabel)
                    .put("sumTime", it.summarized))
            }
        })
    }

    @Synchronized
    fun all(): List<Item> = items.values.sortedByDescending { it.time }

    @Synchronized
    fun find(id: String): Item? = items[id] ?: kept[id]?.item

    @Synchronized
    fun kept(id: String): Kept? = kept[id]

    @Synchronized
    fun keptList(): List<Kept> = kept.values.sortedByDescending { it.changed }

    @Synchronized
    fun summaries(): List<Kept> = kept.values.filter { it.summary.isNotEmpty() }.sortedByDescending { it.summarized }

    @Synchronized
    fun isPosted(id: String) = kept[id]?.posted == true

    @Synchronized
    fun change(item: Item, edit: (Kept) -> Kept) {
        val now = edit(kept[item.id] ?: Kept(item)).copy(changed = System.currentTimeMillis())
        if (now.saved || now.posted || now.remind || now.summary.isNotEmpty()) kept[item.id] = now else kept.remove(item.id)
        saveKept()
    }

    @Synchronized
    fun setReminded(id: String, value: Int) {
        val k = kept[id] ?: return
        kept[id] = k.copy(reminded = value)
        saveKept()
    }

    @Synchronized
    fun setImage(id: String, image: String) {
        val i = items[id] ?: return
        items[id] = i.copy(image = image)
        saveFeed()
    }

    /** Adds news from one source and returns the updates never shown before. */
    @Synchronized
    fun addNews(list: List<Item>): List<Item> {
        val fresh = ArrayList<Item>()
        val recent = items.values.filter { !it.isTmdb }
            .map { it.time to Classifier.keywords(it.title) }.toMutableList()
        for (n in list) {
            val old = items[n.id]
            if (old != null) {
                items[n.id] = n.copy(firstSeen = old.firstSeen, time = old.time,
                    image = n.image.ifEmpty { old.image })
                continue
            }
            val words = Classifier.keywords(n.title)
            val repeat = recent.any { Math.abs(it.first - n.time) < 3 * DAY && Classifier.sameStory(it.second, words) }
            val known = n.id in seen
            if (!known) seen[n.id] = n.firstSeen
            if (repeat) continue
            items[n.id] = n.copy(firstSeen = seen[n.id] ?: n.firstSeen)
            recent.add(n.time to words)
            if (!known) fresh.add(n)
        }
        return fresh
    }

    /** Replaces one TMDB group (trending or upcoming) with its latest contents. */
    @Synchronized
    fun replaceTmdb(group: String, list: List<Item>): List<Item> {
        val fresh = ArrayList<Item>()
        val groupTags = if (group == "trending") setOf(Tag.TRENDING)
        else setOf(Tag.UPCOMING, Tag.ANNOUNCEMENT)
        val incoming = list.map { it.id }.toSet()
        for (old in items.values.filter { it.isTmdb && it.id !in incoming }.toList()) {
            val left = old.tags - groupTags
            if (left.any { it in Tag.KINDS }) {
                items[old.id] = old.copy(tags = left, rank = if (group == "trending") 0 else old.rank)
            } else {
                items.remove(old.id)
            }
        }
        for (n in list) {
            // "Seen" is tracked per group, so a known title that starts trending is still news.
            val mark = "$group:${n.id}"
            val isNew = mark !in seen
            if (isNew) seen[mark] = n.firstSeen
            val old = items[n.id]
            val others = (old?.tags ?: emptySet()) - groupTags
            val first = if (isNew) n.firstSeen else (seen[mark] ?: n.firstSeen)
            val rank = if (group == "trending") n.rank else (old?.rank ?: 0)
            items[n.id] = n.copy(tags = n.tags + others, firstSeen = first, time = first, rank = rank)
            if (isNew) fresh.add(items.getValue(n.id))
        }
        return fresh
    }

    /** Removes old news so the app stays small. */
    @Synchronized
    fun finishRefresh() {
        val now = System.currentTimeMillis()
        items.values.removeAll { !it.isTmdb && now - it.time > 14 * DAY }
        val news = items.values.filter { !it.isTmdb }.sortedByDescending { it.time }
        if (news.size > 400) news.drop(400).forEach { items.remove(it.id) }
        seen.entries.removeAll { now - it.value > 120 * DAY && it.key.substringAfter(':') !in items }
        saveFeed()
    }
}

package com.handytools.app.tools.accident

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The report as it stands, kept on the phone after each change: a call, the camera or the phone closing Tenzy at the roadside loses
 * nothing (the iPhone's AccidentDraft). Starting a new one keeps the one before until the next new one.
 */
class AccidentDraft(private val folder: File) {
    constructor(ctx: Context) : this(File(ctx.filesDir, "accident"))
    private val previous get() = File(folder.parentFile, folder.name + "-before")
    private fun list(d: File) = File(d, "report.json")

    /** [names] goes with the photos: one is written once, under its own name. */
    @Synchronized fun save(r: AccidentKit.Report, names: List<String>) {
        folder.mkdirs()
        r.photos.zip(names).forEach { (p, n) -> val f = File(folder, n); if (!f.exists()) runCatching { f.outputStream().use { p.compress(Bitmap.CompressFormat.JPEG, 85, it) } }.onFailure { f.delete() } }
        val o = JSONObject().put("when", r.whenMillis).put("place", r.place).put("mine", driverJson(r.mine)).put("other", driverJson(r.other)).put("witness", r.witness).put("notes", r.notes).put("injuries", r.injuries).put("police", r.police).put("photos", JSONArray(names))
        if (r.others.isNotEmpty()) o.put("others", JSONArray().apply { r.others.forEach { put(driverJson(it)) } })
        val drawing = File(folder, "sketch.png")
        val sk = r.sketch
        if (sk != null) { o.put("sketch", true); runCatching { drawing.outputStream().use { sk.compress(Bitmap.CompressFormat.PNG, 100, it) } } } else drawing.delete()
        val t = File(folder, "report.tmp"); t.writeText(o.toString()); t.renameTo(list(folder))
        folder.listFiles()?.filter { it.name.endsWith(".jpg") && it.name !in names }?.forEach { it.delete() }
    }

    @Synchronized fun load(): Pair<AccidentKit.Report, List<String>>? = runCatching {
        val o = JSONObject(list(folder).readText())
        val a = o.getJSONArray("photos"); val seen = (0 until a.length()).map { a.getString(it) }.mapNotNull { n -> BitmapFactory.decodeFile(File(folder, n).path)?.let { n to it } }
        val others = o.optJSONArray("others")?.let { x -> (0 until x.length()).map { driverOf(x.getJSONObject(it)) } } ?: emptyList()
        val sketch = if (o.optBoolean("sketch")) BitmapFactory.decodeFile(File(folder, "sketch.png").path) else null
        AccidentKit.Report(o.getLong("when"), o.optString("place"), driverOf(o.getJSONObject("mine")), driverOf(o.getJSONObject("other")), o.optString("witness"), o.optString("notes"), o.optBoolean("injuries"), o.optString("police"), seen.map { it.second }, others, sketch) to seen.map { it.first }
    }.getOrNull()

    companion object {
        fun driverJson(d: AccidentKit.Driver): JSONObject = JSONObject().put("name", d.name).put("licence", d.licence).put("state", d.state).put("address", d.address).put("birth", d.birth).put("phone", d.phone).put("insurer", d.insurer).put("policy", d.policy).put("plate", d.plate).put("car", d.car)
            .apply { d.damage?.let { put("damage", JSONArray(it.map { s -> s.name })) } }
        fun driverOf(d: JSONObject) = AccidentKit.Driver(d.optString("name"), d.optString("licence"), d.optString("state"), d.optString("address"), d.optString("birth"), d.optString("phone"), d.optString("insurer"), d.optString("policy"), d.optString("plate"), d.optString("car"),
            d.optJSONArray("damage")?.let { x -> (0 until x.length()).mapNotNull { i -> AccidentKit.Spot.values().firstOrNull { it.name == x.getString(i) } }.toSet() })

        /** Your own details, typed once and there at the next report; kept in the app's private folder. The damage belongs to one accident. */
        fun myDetails(folder: File, d: AccidentKit.Driver? = null): AccidentKit.Driver? {
            val f = File(folder, "my-car.json")
            if (d != null) { val mine = d.copy(damage = null); folder.mkdirs(); runCatching { f.writeText(driverJson(mine).toString()) }; return mine }
            return runCatching { driverOf(JSONObject(f.readText())) }.getOrNull()
        }
    }

    @Synchronized fun startOver() { if (!list(folder).exists()) return; previous.deleteRecursively(); folder.renameTo(previous) }
    val canBringBack: Boolean get() = list(previous).exists()
    @Synchronized fun bringBack() { if (!canBringBack) return; folder.deleteRecursively(); previous.renameTo(folder) }
}

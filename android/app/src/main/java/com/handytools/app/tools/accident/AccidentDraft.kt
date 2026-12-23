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
        fun driver(d: AccidentKit.Driver) = JSONObject().put("name", d.name).put("licence", d.licence).put("state", d.state).put("address", d.address).put("birth", d.birth).put("phone", d.phone).put("insurer", d.insurer).put("policy", d.policy).put("plate", d.plate).put("car", d.car)
        val o = JSONObject().put("when", r.whenMillis).put("place", r.place).put("mine", driver(r.mine)).put("other", driver(r.other)).put("witness", r.witness).put("notes", r.notes).put("injuries", r.injuries).put("police", r.police).put("photos", JSONArray(names))
        val t = File(folder, "report.tmp"); t.writeText(o.toString()); t.renameTo(list(folder))
        folder.listFiles()?.filter { it.name.endsWith(".jpg") && it.name !in names }?.forEach { it.delete() }
    }

    @Synchronized fun load(): Pair<AccidentKit.Report, List<String>>? = runCatching {
        val o = JSONObject(list(folder).readText())
        fun driver(d: JSONObject) = AccidentKit.Driver(d.optString("name"), d.optString("licence"), d.optString("state"), d.optString("address"), d.optString("birth"), d.optString("phone"), d.optString("insurer"), d.optString("policy"), d.optString("plate"), d.optString("car"))
        val a = o.getJSONArray("photos"); val seen = (0 until a.length()).map { a.getString(it) }.mapNotNull { n -> BitmapFactory.decodeFile(File(folder, n).path)?.let { n to it } }
        AccidentKit.Report(o.getLong("when"), o.optString("place"), driver(o.getJSONObject("mine")), driver(o.getJSONObject("other")), o.optString("witness"), o.optString("notes"), o.optBoolean("injuries"), o.optString("police"), seen.map { it.second }) to seen.map { it.first }
    }.getOrNull()

    @Synchronized fun startOver() { if (!list(folder).exists()) return; previous.deleteRecursively(); folder.renameTo(previous) }
    val canBringBack: Boolean get() = list(previous).exists()
    @Synchronized fun bringBack() { if (!canBringBack) return; folder.deleteRecursively(); previous.renameTo(folder) }
}

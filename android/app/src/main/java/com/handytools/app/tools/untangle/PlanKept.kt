package com.handytools.app.tools.untangle

import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject

/** Today's plan as text, so it's still there after the app has been closed. A plan from another day is not brought back, only what was typed. */
object PlanKept {
    fun write(input: String, p: DayPlan.Plan?): String = JSONObject().apply {
        put("input", input)
        if (p != null) put("plan", JSONObject().apply {
            put("detail", p.detail.name); put("energy", p.energy.name); put("startAt", p.startAt.toString()); put("cheer", p.encouragement); p.careNote?.let { put("care", it) }
            p.situation.let { s -> put("sit", JSONArray(listOf(s.unwell, s.lowEnergy, s.stuckInBed, s.shortOnTime))) }
            put("steps", JSONArray().apply { p.steps.forEach { s -> put(JSONObject().apply {
                put("id", s.id); put("title", s.title); put("kind", s.kind.name); put("min", s.minutes); put("trip", s.tripMinutes); put("why", s.why); put("feel", s.feel)
                put("sub", JSONArray(s.substeps)); put("items", JSONArray(s.items)); put("rest", s.isRest); s.fixedAt?.let { put("fixed", it.toString()) }; put("start", s.start.toString()); put("status", s.status.name)
            }) } })
        })
    }.toString()

    fun read(text: String, today: LocalDate = LocalDate.now()): Pair<String, DayPlan.Plan?> = runCatching {
        val o = JSONObject(text); val input = o.optString("input")
        input to runCatching { o.optJSONObject("plan")?.let { p ->
            fun words(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
            val sit = p.getJSONArray("sit"); val a = p.getJSONArray("steps")
            DayPlan.Plan((0 until a.length()).map { i -> a.getJSONObject(i).let { s -> DayPlan.Step(s.getString("id"), s.getString("title"), DayPlan.Kind.valueOf(s.getString("kind")), s.getInt("min"), s.getInt("trip"), s.getString("why"), s.getString("feel"),
                words(s.getJSONArray("sub")), words(s.getJSONArray("items")), s.getBoolean("rest"), s.optString("fixed").takeIf { it.isNotEmpty() }?.let { LocalDateTime.parse(it) }, LocalDateTime.parse(s.getString("start")), DayPlan.Status.valueOf(s.getString("status"))) } },
                DayPlan.Situation(sit.getBoolean(0), sit.getBoolean(1), sit.getBoolean(2), sit.getBoolean(3)), DayPlan.Detail.valueOf(p.getString("detail")), DayPlan.Energy.valueOf(p.getString("energy")), LocalDateTime.parse(p.getString("startAt")),
                p.optString("cheer"), p.optString("care").takeIf { it.isNotEmpty() })
        } }.getOrNull()?.takeIf { !it.startAt.toLocalDate().isBefore(today) || !it.finishAt.toLocalDate().isBefore(today) }
    }.getOrDefault("" to null)
}

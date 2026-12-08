package com.example.callercard

import org.json.JSONArray
import org.json.JSONObject

/** The card as a small JSON string, so it can travel in an Intent extra to the overlay service. */
fun CallerCardModel.toJson(): String = JSONObject().apply {
    put("initials", initials)
    put("title", title)
    put("subtitle", subtitle)
    put("chips", JSONArray(chips))
    put("rows", JSONArray(rows.map { JSONObject().put("label", it.label).put("text", it.text).put("tone", it.tone.name) }))
    primary?.let { put("primary", it.name) }
    put("spoken", spoken)
}.toString()

/** Reads [toJson] output back; null when [json] is not a valid card. */
fun callerCardFromJson(json: String): CallerCardModel? = runCatching {
    val o = JSONObject(json)
    val chips = o.getJSONArray("chips").let { a -> List(a.length()) { a.getString(it) } }
    val rows = o.getJSONArray("rows").let { a ->
        List(a.length()) {
            val r = a.getJSONObject(it)
            CardRow(r.getString("label"), r.getString("text"), CardRowTone.valueOf(r.getString("tone")))
        }
    }
    CallerCardModel(
        initials = o.getString("initials"),
        title = o.getString("title"),
        subtitle = o.getString("subtitle"),
        chips = chips,
        rows = rows,
        primary = o.optString("primary").takeIf { it.isNotEmpty() }?.let { CardAction.valueOf(it) },
        spoken = o.getString("spoken")
    )
}.getOrNull()

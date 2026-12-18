package com.handytools.app.tools.power

import java.net.URI
import java.net.URLDecoder

/**
 * "Where this link really goes" — the twin of iOS `LinkCleaner`. Unwraps the common redirect wrappers
 * (l.facebook.com, google.com/url, Outlook SafeLinks, …) and strips tracking junk (utm_*, fbclid, gclid,
 * Amazon ref tags, …), so a scanned or pasted link shows its true destination before you open it, and what
 * you copy is the page, not the surveillance. Pure and deterministic — a JVM test holds it to iOS's output.
 */
object LinkCleaner {
    val junkParams: Set<String> = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "msclkid", "mc_cid", "mc_eid", "igshid", "yclid", "twclid",
        "ttclid", "_hsenc", "_hsmi", "hsctatracking", "mkt_tok", "ref", "ref_", "ref_src", "ref_url", "spm",
        "si", "feature", "trk", "trkCampaign", "_ga", "_gl", "vero_id", "wickedid", "oly_anon_id", "oly_enc_id",
        "s_kwcid", "ncid", "cmpid", "rb_clickid", "sc_cid", "soc_src", "soc_trk", "linkId", "ascsubtag",
    )
    val junkPrefixes = listOf("utm_", "pk_", "piwik_", "matomo_", "mtm_", "ga_", "hsa_", "_bta_", "oly_", "vero_", "at_", "ito")

    /** Hosts whose only job is to wrap the real URL in a query parameter. */
    val wrappers: List<Pair<String, String>> = listOf(
        "l.facebook.com" to "u", "lm.facebook.com" to "u", "l.instagram.com" to "u", "www.google.com" to "url",
        "google.com" to "url", "out.reddit.com" to "url", "href.li" to "", "t.umblr.com" to "z", "exit.sc" to "url",
        "www.youtube.com" to "q", "youtube.com" to "q", "l.messenger.com" to "u", "safelinks.protection.outlook.com" to "url",
        "urldefense.com" to "",
    )

    fun isUrl(s: String): Boolean {
        val t = s.trim()
        return !t.contains(' ') && !t.contains('\n') && (t.startsWith("http://") || t.startsWith("https://")) && hostOf(t) != null
    }

    private fun hostOf(s: String): String? = try { URI(s.trim()).host } catch (_: Throwable) { null }

    /** The real destination host of [s] after unwrapping redirectors (null if it isn't a URL). */
    fun host(s: String): String? = hostOf(clean(s))

    private fun query(raw: String?): List<Pair<String, String>> =
        raw?.split('&')?.filter { it.isNotEmpty() }?.map { val i = it.indexOf('='); if (i < 0) it to "" else it.substring(0, i) to it.substring(i + 1) } ?: emptyList()

    private fun rebuild(scheme: String?, host: String?, port: Int, path: String?, q: String?, frag: String?): String {
        val sb = StringBuilder()
        sb.append(scheme ?: "https").append("://").append(host ?: "")
        if (port >= 0) sb.append(":").append(port)
        sb.append(path ?: "")
        if (!q.isNullOrEmpty()) sb.append("?").append(q)
        if (!frag.isNullOrEmpty()) sb.append("#").append(frag)
        return sb.toString()
    }

    fun clean(raw: String): String {
        val t = raw.trim()
        if (!isUrl(t)) return raw
        val uri = try { URI(t) } catch (_: Throwable) { return raw }
        val h = uri.host?.lowercase() ?: return raw

        // Unwrap a redirector that carries the real URL in a query parameter.
        val w = wrappers.firstOrNull { h == it.first || h.endsWith("." + it.first) }
        if (w != null && w.second.isNotEmpty()) {
            val inner = query(uri.rawQuery).firstOrNull { it.first == w.second }?.second
            if (inner != null) {
                val dec = try { URLDecoder.decode(inner, "UTF-8") } catch (_: Throwable) { inner }
                if (hostOf(dec) != null) return clean(dec)
            }
        }
        // Amazon: keep only the /dp/ASIN path.
        if (h.contains("amazon.")) {
            val m = Regex("/(dp|gp/product)/([A-Z0-9]{10})").find(uri.rawPath ?: "")
            if (m != null) {
                val asin = m.value.split("/").last()
                return rebuild(uri.scheme, uri.host, uri.port, "/dp/$asin", null, null)
            }
        }
        val kept = query(uri.rawQuery).filter { (n, _) ->
            val ln = n.lowercase()
            !(junkParams.contains(n) || junkParams.contains(ln) || junkPrefixes.any { ln.startsWith(it) })
        }
        val frag = uri.rawFragment?.let { if (it.startsWith("xtor=") || it.startsWith("Echobox") || it.startsWith(":~:")) null else it }
        val q = if (kept.isEmpty()) null else kept.joinToString("&") { if (it.second.isEmpty()) it.first else "${it.first}=${it.second}" }
        return rebuild(uri.scheme, uri.host, uri.port, uri.rawPath, q, frag)
    }
}

package com.beautylock.app

import android.text.Html
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CommonsPhoto(
    val title: String,
    val thumbnail: String,
    val original: String,
    val page: String,
    val author: String,
    val license: String
)

object CommonsImages {
    private const val API = "https://commons.wikimedia.org/w/api.php"

    fun search(query: String): List<CommonsPhoto> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = "$API?action=query&generator=search&gsrsearch=$encoded%20filetype%3Abitmap&gsrnamespace=6&gsrlimit=20&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=1000&format=json&origin=*"
        val c = URL(endpoint).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "BeautyLockAndroid/1.1 (https://github.com/sunguoyun2-pixel/BeautyLock)")
        try {
            val root = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
            val result = mutableListOf<CommonsPhoto>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val p = pages.optJSONObject(keys.next()) ?: continue
                val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val meta = info.optJSONObject("extmetadata") ?: JSONObject()
                val license = clean(meta.optJSONObject("LicenseShortName")?.optString("value", "") ?: "")
                val terms = clean(meta.optJSONObject("UsageTerms")?.optString("value", "") ?: "")
                val upper = license.uppercase()
                val plainBy = upper.contains("CC BY") &&
                    !upper.contains("CC BY-SA") &&
                    !upper.contains("CC BY-NC") &&
                    !upper.contains("CC BY-ND")
                val allowed = license.contains("CC0", true) ||
                    license.contains("Public domain", true) ||
                    plainBy || terms.contains("public domain", true)
                if (!allowed) continue
                val original = info.optString("url", "")
                val thumb = info.optString("thumburl", original)
                if (!original.startsWith("https://") || !thumb.startsWith("https://")) continue
                val author = clean(meta.optJSONObject("Artist")?.optString("value", "") ?: "Unknown")
                val page = info.optString("descriptionurl", "https://commons.wikimedia.org/wiki/" + URLEncoder.encode(p.optString("title"), "UTF-8"))
                result.add(CommonsPhoto(p.optString("title"), thumb, original, page, author.ifBlank { "Unknown" }, license.ifBlank { terms.ifBlank { "请查看来源页许可" } }))
            }
            return result.distinctBy { it.original }
        } finally {
            c.disconnect()
        }
    }

    private fun clean(s: String): String =
        Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
}
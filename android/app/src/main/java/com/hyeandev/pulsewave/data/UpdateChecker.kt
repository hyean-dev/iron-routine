package com.hyeandev.pulsewave.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 깃허브 릴리스의 최신 APK 확인 */
object UpdateChecker {
    private const val API = "https://api.github.com/repos/hyean-dev/iron-routine/releases/latest"

    data class Release(val code: Int, val name: String, val apkUrl: String?, val pageUrl: String)

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 8000
            c.readTimeout = 8000
            try {
                if (c.responseCode != 200) return@runCatching null
                val o = JSONObject(c.inputStream.bufferedReader().readText())
                val tag = o.getString("tag_name")
                val code = tag.substringAfterLast('.').toIntOrNull() ?: return@runCatching null
                val assets = o.optJSONArray("assets")
                var apk: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.getString("name").endsWith(".apk") && a.getString("name").startsWith("PulseWave")) apk = a.getString("browser_download_url")
                    }
                }
                Release(code, tag, apk, o.getString("html_url"))
            } finally {
                c.disconnect()
            }
        }.getOrNull()
    }
}

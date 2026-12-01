package il.deni.tracker.update

import il.deni.tracker.data.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class UpdateSettings(
    val autoCheck: Boolean = true,
    /** GitHub "latest release" API URL, or any URL returning {"versionName","notes","apk"} */
    val source: String = "https://api.github.com/repos/elinadavbeck2012-cpu/Deni-Stats/releases/latest",
    /** only needed if the repository is private */
    val token: String = "",
)

data class UpdateInfo(
    val versionName: String,
    val notes: String,
    /** public download URL */
    val apkUrl: String,
    /** GitHub API asset URL (works with a token for private repos) */
    val apiAssetUrl: String? = null,
    val apkSizeBytes: Long = 0,
)

object Versions {
    /** "v1.10" > "1.9" ; missing parts count as 0 ; anything non-numeric is ignored */
    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    fun isNewer(candidate: String, installed: String) = compare(candidate, installed) > 0
}

object UpdateParser {
    /** Understands GitHub's releases/latest JSON and the simple manifest format; null = nothing usable. */
    fun parse(text: String): UpdateInfo? {
        val root: JsonElement = try { il.deni.tracker.data.parse(text) } catch (e: Exception) { return null }
        // simple manifest
        root["apk"].str()?.let { apk ->
            return UpdateInfo(root["versionName"].str() ?: return null, root["notes"].str() ?: "", apk)
        }
        // GitHub release
        val tag = root["tag_name"].str() ?: return null
        val asset = root["assets"].arr().firstOrNull { (it["name"].str() ?: "").endsWith(".apk", true) } ?: return null
        return UpdateInfo(
            versionName = tag.removePrefix("v").removePrefix("V"),
            notes = root["body"].str() ?: "",
            apkUrl = asset["browser_download_url"].str() ?: return null,
            apiAssetUrl = asset["url"].str(),
            apkSizeBytes = asset["size"].str()?.toLongOrNull() ?: 0,
        )
    }
}

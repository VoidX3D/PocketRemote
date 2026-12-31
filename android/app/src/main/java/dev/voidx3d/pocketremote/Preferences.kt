package dev.voidx3d.pocketremote

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A saved PocketRemote host. Profiles are local-only and never synced. */
data class ServerProfile(val id: String, val name: String, val url: String)

/** User-selectable appearance settings stored on-device. */
data class AppearanceSettings(
    val mode: String = MODE_SYSTEM,
    val palette: String = "aurora",
    val dynamicColor: Boolean = false,
    val pureBlack: Boolean = false,
) {
    companion object {
        const val MODE_SYSTEM = "system"
        const val MODE_DARK = "dark"
        const val MODE_LIGHT = "light"
    }
}

object AppPrefs {
    const val FILE = "pocketremote"
    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

fun loadAppearance(prefs: SharedPreferences): AppearanceSettings = AppearanceSettings(
    mode = prefs.getString("appearance_mode", AppearanceSettings.MODE_SYSTEM)
        ?.takeIf { it in setOf(AppearanceSettings.MODE_SYSTEM, AppearanceSettings.MODE_DARK, AppearanceSettings.MODE_LIGHT) }
        ?: AppearanceSettings.MODE_SYSTEM,
    palette = prefs.getString("appearance_palette", "aurora") ?: "aurora",
    dynamicColor = prefs.getBoolean("appearance_dynamic", false),
    pureBlack = prefs.getBoolean("appearance_pure_black", false),
)

fun saveAppearance(prefs: SharedPreferences, appearance: AppearanceSettings) {
    prefs.edit()
        .putString("appearance_mode", appearance.mode)
        .putString("appearance_palette", appearance.palette)
        .putBoolean("appearance_dynamic", appearance.dynamicColor)
        .putBoolean("appearance_pure_black", appearance.pureBlack)
        .apply()
}

fun isSetupComplete(prefs: SharedPreferences): Boolean =
    prefs.getBoolean("setup_complete", prefs.contains("server_profiles") || prefs.contains("server_url"))

fun markSetupComplete(prefs: SharedPreferences, complete: Boolean = true) {
    prefs.edit().putBoolean("setup_complete", complete).apply()
}

fun loadSelectedId(prefs: SharedPreferences): String =
    prefs.getString("selected_profile", "") ?: ""

fun saveSelectedId(prefs: SharedPreferences, id: String) {
    prefs.edit().putString("selected_profile", id).apply()
}

/** Accepts full http(s) URLs and friendly host:port entries such as 192.168.1.20:8765. */
fun normalizeHostUrl(input: String): String? {
    var clean = input.trim().trimEnd('/')
    if (clean.isEmpty() || clean.any { it.isWhitespace() }) return null
    if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
        val looksLikeHost = clean.contains('.') || clean.contains(':') || clean.equals("localhost", ignoreCase = true)
        if (!looksLikeHost) return null
        clean = "http://$clean"
    }
    val uri = Uri.parse(clean)
    val host = uri.host
    if (host.isNullOrBlank()) return null
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
    return clean
}

fun loadProfiles(prefs: SharedPreferences): List<ServerProfile> {
    val raw = prefs.getString("server_profiles", null)
    if (raw != null) {
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { index ->
                val item = json.optJSONObject(index) ?: return@mapNotNull null
                val url = normalizeHostUrl(item.optString("url"))
                    ?: return@mapNotNull null
                ServerProfile(
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = item.optString("name").ifBlank { Uri.parse(url).host ?: "Remote host" },
                    url = url,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
    val legacy = prefs.getString("server_url", null)?.let(::normalizeHostUrl)
        ?: return emptyList()
    val migrated = ServerProfile("legacy", Uri.parse(legacy).host ?: "Saved host", legacy)
    saveProfiles(prefs, listOf(migrated))
    saveSelectedId(prefs, migrated.id)
    return listOf(migrated)
}

/** Persists profiles and repairs the selected profile id if it no longer exists. */
fun saveProfiles(prefs: SharedPreferences, profiles: List<ServerProfile>): String {
    val array = JSONArray()
    profiles.forEach { profile ->
        array.put(JSONObject().put("id", profile.id).put("name", profile.name).put("url", profile.url))
    }
    val selected = prefs.getString("selected_profile", "") ?: ""
    val repaired = if (profiles.any { it.id == selected }) selected else profiles.firstOrNull()?.id ?: ""
    prefs.edit()
        .putString("server_profiles", array.toString())
        .putString("selected_profile", repaired)
        .apply()
    return repaired
}

package online.sanhehuey.app
import android.content.Context
import android.provider.Settings
object Store {
    private const val PREF = "sanhehuey"
    private const val KEY_TOKEN = "token"
    fun tvName(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("tv_name", "").orEmpty()
    fun saveTvName(ctx: Context, name: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("tv_name", name).apply()
    }
    fun tvDeviceId(ctx: Context): String {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val old = p.getString("tv_device", "").orEmpty()
        if (old.isNotBlank()) return old
        val hw = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        val id = if (hw.isNotBlank() && hw != "9774d56d682e549c") hw.take(32)
            else java.util.UUID.randomUUID().toString().replace("-", "")
        p.edit().putString("tv_device", id).apply()
        return id
    }
    fun token(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_TOKEN, "") ?: ""
    fun saveToken(ctx: Context, token: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_TOKEN, token).apply()
    }
    fun deviceId(ctx: Context): String {
        val hw = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        if (hw.isNotBlank() && hw != "9774d56d682e549c") return hw.take(32)
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        var id = p.getString("device", "") ?: ""
        if (id.isBlank()) {
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(32)
            p.edit().putString("device", id).apply()
        }
        return id
    }
    fun mode(ctx: Context): Mode =
        if (ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("mode", "global") == "global")
            Mode.Global else Mode.Smart
    fun saveMode(ctx: Context, mode: Mode) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString("mode", if (mode == Mode.Global) "global" else "smart").apply()
    }
    fun directApps(ctx: Context): Set<String> =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getStringSet("direct_apps", emptySet())?.toSet() ?: emptySet()
    fun saveDirectApps(ctx: Context, apps: Set<String>) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putStringSet("direct_apps", apps.toSet()).apply()
    }
    fun keyId(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("key_id", "") ?: ""
    fun saveKeyId(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString("key_id", id).apply()
    }
    fun cdnNodes(ctx: Context): List<String> =
        (ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("cdn_nodes", "") ?: "")
            .split(",").filter { it.isNotBlank() }
    fun saveCdnNodes(ctx: Context, nodes: List<String>) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString("cdn_nodes", nodes.joinToString(",")).apply()
    }
    fun clearToken(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().remove(KEY_TOKEN).remove("key_id").apply()
    }
    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }
}

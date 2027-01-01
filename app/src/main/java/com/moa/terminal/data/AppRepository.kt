package com.moa.terminal.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * All local persistence: hosts (password encrypted with Keystore), snippets, settings,
 * and trust-on-first-use SSH host key pins.
 */
class AppRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val pinLock = Any()

    // ---------------------------------------------------------------- hosts

    fun loadHosts(): List<HostConfig> {
        val raw = prefs.getString(KEY_HOSTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        HostConfig(
                            id = o.getString("id"),
                            name = o.optString("name"),
                            address = o.optString("address"),
                            port = o.optInt("port", 22),
                            username = o.optString("username"),
                            password = SecretBox.decrypt(o.optString("password"))
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Saves hosts. When [updatedHostId] is provided, existing ciphertexts for all other hosts are
     * preserved as-is so a transient Keystore failure never wipes unrelated saved passwords and
     * unchanged hosts are not re-encrypted on the main thread. Returns false if any newly encrypted
     * password failed to encrypt and had to be saved blank.
     */
    fun saveHosts(hosts: List<HostConfig>, updatedHostId: String? = null): Boolean {
        val existingCipherById = HashMap<String, String>()
        val raw = prefs.getString(KEY_HOSTS, null)
        if (!raw.isNullOrEmpty()) {
            runCatching {
                val prev = JSONArray(raw)
                for (i in 0 until prev.length()) {
                    val o = prev.getJSONObject(i)
                    val id = o.optString("id")
                    if (id.isNotEmpty()) existingCipherById[id] = o.optString("password")
                }
            }
        }
        var hadEncryptionFailure = false
        val array = JSONArray()
        hosts.forEach { h ->
            val cipherText = if (updatedHostId != null && h.id != updatedHostId && existingCipherById.containsKey(h.id)) {
                existingCipherById[h.id] ?: ""
            } else {
                val encrypted = SecretBox.encryptOrNull(h.password)
                if (encrypted == null) {
                    hadEncryptionFailure = true
                    ""
                } else {
                    encrypted
                }
            }
            array.put(
                JSONObject()
                    .put("id", h.id)
                    .put("name", h.name)
                    .put("address", h.address)
                    .put("port", h.port)
                    .put("username", h.username)
                    .put("password", cipherText)
            )
        }
        prefs.edit().putString(KEY_HOSTS, array.toString()).apply()
        return !hadEncryptionFailure
    }

    // ------------------------------------------------------------- snippets

    fun loadSnippets(): List<Snippet> {
        val raw = prefs.getString(KEY_SNIPPETS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val itemsArray = o.optJSONArray("items") ?: JSONArray()
                    val items = buildList {
                        for (j in 0 until itemsArray.length()) {
                            val it = itemsArray.getJSONObject(j)
                            add(
                                SnippetItem(
                                    hostId = it.optString("hostId"),
                                    title = it.optString("title"),
                                    command = it.optString("command")
                                )
                            )
                        }
                    }
                    add(Snippet(id = o.getString("id"), name = o.optString("name"), items = items))
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveSnippets(snippets: List<Snippet>) {
        val array = JSONArray()
        snippets.forEach { s ->
            val itemsArray = JSONArray()
            s.items.forEach { item ->
                itemsArray.put(
                    JSONObject()
                        .put("hostId", item.hostId)
                        .put("title", item.title)
                        .put("command", item.command)
                )
            }
            array.put(JSONObject().put("id", s.id).put("name", s.name).put("items", itemsArray))
        }
        prefs.edit().putString(KEY_SNIPPETS, array.toString()).apply()
    }

    // -------------------------------------------------------------- settings

    fun loadSettings(): AppSettings = AppSettings(
        fontSizeSp = prefs.getInt(KEY_FONT_SIZE, TerminalDefaults.FONT_SIZE_SP)
            .coerceIn(TerminalDefaults.MIN_FONT_SIZE_SP, TerminalDefaults.MAX_FONT_SIZE_SP),
        unlimitedWakeLock = prefs.getBoolean(KEY_UNLIMITED_WAKELOCK, false),
        languageCode = prefs.getString(KEY_LANGUAGE, "") ?: "",
        tmuxNotificationBridgeEnabled = prefs.getBoolean(KEY_TMUX_NOTIFY_BRIDGE, false)
    )

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putInt(
                KEY_FONT_SIZE,
                settings.fontSizeSp.coerceIn(
                    TerminalDefaults.MIN_FONT_SIZE_SP,
                    TerminalDefaults.MAX_FONT_SIZE_SP
                )
            )
            .putBoolean(KEY_UNLIMITED_WAKELOCK, settings.unlimitedWakeLock)
            .putString(KEY_LANGUAGE, settings.languageCode)
            .putBoolean(KEY_TMUX_NOTIFY_BRIDGE, settings.tmuxNotificationBridgeEnabled)
            .apply()
    }

    // ------------------------------------------------------- SSH host key pins

    enum class PinResult { MATCH, NEWLY_PINNED, CHANGED }

    fun checkAndPinHostKey(hostId: String, fingerprint: String): PinResult = synchronized(pinLock) {
        val map = loadPins()
        val existing = map.optString(hostId, "")
        when {
            existing.isEmpty() -> {
                map.put(hostId, fingerprint)
                prefs.edit().putString(KEY_HOST_PINS, map.toString()).commit()
                PinResult.NEWLY_PINNED
            }
            existing == fingerprint -> PinResult.MATCH
            else -> PinResult.CHANGED
        }
    }

    fun clearHostKeyPin(hostId: String) = synchronized(pinLock) {
        val map = loadPins()
        if (map.has(hostId)) {
            map.remove(hostId)
            prefs.edit().putString(KEY_HOST_PINS, map.toString()).apply()
        }
    }

    fun hasHostKeyPin(hostId: String): Boolean = synchronized(pinLock) {
        loadPins().optString(hostId, "").isNotEmpty()
    }

    private fun loadPins(): JSONObject {
        val raw = prefs.getString(KEY_HOST_PINS, null) ?: return JSONObject()
        return try {
            JSONObject(raw)
        } catch (_: Throwable) {
            JSONObject()
        }
    }

    companion object {
        private const val PREFS_NAME = "moa_terminal_prefs"
        private const val KEY_HOSTS = "hosts_v1"
        private const val KEY_SNIPPETS = "snippets_v1"
        private const val KEY_FONT_SIZE = "font_size_sp"
        private const val KEY_UNLIMITED_WAKELOCK = "unlimited_wakelock"
        private const val KEY_LANGUAGE = "language_code"
        private const val KEY_TMUX_NOTIFY_BRIDGE = "tmux_notify_bridge_enabled"
        private const val KEY_HOST_PINS = "host_key_pins_v1"
    }
}

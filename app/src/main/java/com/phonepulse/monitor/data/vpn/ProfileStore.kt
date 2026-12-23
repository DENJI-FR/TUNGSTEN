package com.phonepulse.monitor.data.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Multi-profile WireGuard storage backed by Android Keystore AES-256-GCM encryption.
 * Zero hardcoded/fake servers; stores only user-imported configurations.
 */
class ProfileStore(
    private val storageFile: File,
    private val crypto: TextEncryptor
) {
    constructor(context: Context) : this(
        storageFile = File(context.noBackupFilesDir, FILE_NAME),
        crypto = AndroidKeystoreCrypto()
    )

    data class Snapshot(
        val profiles: List<TungstenVpnProfile> = emptyList(),
        val activeProfileId: String? = null
    ) {
        val activeProfile: TungstenVpnProfile?
            get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
    }

    @Synchronized
    fun load(): Snapshot {
        if (!storageFile.exists()) return Snapshot()
        return runCatching {
            val cipherText = storageFile.readText(Charsets.UTF_8).trim()
            if (cipherText.isEmpty()) return@runCatching Snapshot()
            val json = crypto.decrypt(cipherText)
            deserialize(json)
        }.getOrDefault(Snapshot())
    }

    @Synchronized
    fun save(snapshot: Snapshot) {
        val json = serialize(snapshot)
        val encrypted = crypto.encrypt(json)
        storageFile.parentFile?.mkdirs()
        storageFile.writeText(encrypted, Charsets.UTF_8)
    }

    @Synchronized
    fun upsertProfile(profile: TungstenVpnProfile, selectAsActive: Boolean = true): Snapshot {
        val current = load()
        val updatedList = current.profiles.filterNot { it.id == profile.id } + profile
        val next = Snapshot(
            profiles = updatedList,
            activeProfileId = if (selectAsActive) profile.id else (current.activeProfileId ?: profile.id)
        )
        save(next)
        return next
    }

    @Synchronized
    fun deleteProfile(profileId: String): Snapshot {
        val current = load()
        val remaining = current.profiles.filterNot { it.id == profileId }
        val nextActive = if (current.activeProfileId == profileId) {
            remaining.firstOrNull()?.id
        } else {
            current.activeProfileId
        }
        val next = Snapshot(profiles = remaining, activeProfileId = nextActive)
        save(next)
        return next
    }

    @Synchronized
    fun setActiveProfile(profileId: String): Snapshot {
        val current = load()
        if (current.profiles.none { it.id == profileId }) return current
        val next = current.copy(activeProfileId = profileId)
        save(next)
        return next
    }

    @Synchronized
    fun toggleFailover(profileId: String): Snapshot {
        val current = load()
        val updated = current.profiles.map { p ->
            if (p.id == profileId && !p.failoverEndpoint.isNullOrBlank()) {
                p.copy(usingFailover = !p.usingFailover)
            } else {
                p
            }
        }
        val next = current.copy(profiles = updated)
        save(next)
        return next
    }

    companion object {
        private const val FILE_NAME = "tungsten_profiles.enc"

        internal fun serialize(snapshot: Snapshot): String {
            val root = JSONObject()
            root.put("activeProfileId", snapshot.activeProfileId ?: JSONObject.NULL)
            val arr = JSONArray()
            snapshot.profiles.forEach { p ->
                val obj = JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("privateKey", p.privateKey)
                    put("addresses", JSONArray(p.addresses))
                    put("dnsServers", JSONArray(p.dnsServers))
                    put("mtu", p.mtu ?: JSONObject.NULL)
                    put("peerPublicKey", p.peerPublicKey)
                    put("presharedKey", p.presharedKey ?: JSONObject.NULL)
                    put("endpoint", p.endpoint)
                    put("failoverEndpoint", p.failoverEndpoint ?: JSONObject.NULL)
                    put("usingFailover", p.usingFailover)
                    put("allowedIps", JSONArray(p.allowedIps))
                    put("persistentKeepalive", p.persistentKeepalive ?: JSONObject.NULL)
                    put("amneziaJc", p.amneziaJc ?: JSONObject.NULL)
                    put("amneziaJmin", p.amneziaJmin ?: JSONObject.NULL)
                    put("amneziaJmax", p.amneziaJmax ?: JSONObject.NULL)
                    put("amneziaS1", p.amneziaS1 ?: JSONObject.NULL)
                    put("amneziaS2", p.amneziaS2 ?: JSONObject.NULL)
                    put("amneziaH1", p.amneziaH1 ?: JSONObject.NULL)
                    put("amneziaH2", p.amneziaH2 ?: JSONObject.NULL)
                    put("amneziaH3", p.amneziaH3 ?: JSONObject.NULL)
                    put("amneziaH4", p.amneziaH4 ?: JSONObject.NULL)
                    put("socks5Host", p.socks5Host ?: JSONObject.NULL)
                    put("socks5Port", p.socks5Port ?: JSONObject.NULL)
                    put("chainViaOrbot", p.chainViaOrbot)
                    put("createdAtMillis", p.createdAtMillis)
                }
                arr.put(obj)
            }
            root.put("profiles", arr)
            return root.toString()
        }

        internal fun deserialize(json: String): Snapshot {
            val root = JSONObject(json)
            val activeId = root.optString("activeProfileId").takeIf { it.isNotEmpty() && it != "null" }
            val arr = root.optJSONArray("profiles") ?: JSONArray()
            val list = ArrayList<TungstenVpnProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list += TungstenVpnProfile(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    privateKey = obj.getString("privateKey"),
                    addresses = obj.optJSONArray("addresses").toStringList(),
                    dnsServers = obj.optJSONArray("dnsServers").toStringList(),
                    mtu = obj.optIntOrNull("mtu"),
                    peerPublicKey = obj.getString("peerPublicKey"),
                    presharedKey = obj.optStringOrNull("presharedKey"),
                    endpoint = obj.getString("endpoint"),
                    failoverEndpoint = obj.optStringOrNull("failoverEndpoint"),
                    usingFailover = obj.optBoolean("usingFailover", false),
                    allowedIps = obj.optJSONArray("allowedIps").toStringList().ifEmpty { listOf("0.0.0.0/0", "::/0") },
                    persistentKeepalive = obj.optIntOrNull("persistentKeepalive"),
                    amneziaJc = obj.optIntOrNull("amneziaJc"),
                    amneziaJmin = obj.optIntOrNull("amneziaJmin"),
                    amneziaJmax = obj.optIntOrNull("amneziaJmax"),
                    amneziaS1 = obj.optIntOrNull("amneziaS1"),
                    amneziaS2 = obj.optIntOrNull("amneziaS2"),
                    amneziaH1 = obj.optLongOrNull("amneziaH1"),
                    amneziaH2 = obj.optLongOrNull("amneziaH2"),
                    amneziaH3 = obj.optLongOrNull("amneziaH3"),
                    amneziaH4 = obj.optLongOrNull("amneziaH4"),
                    socks5Host = obj.optStringOrNull("socks5Host"),
                    socks5Port = obj.optIntOrNull("socks5Port"),
                    chainViaOrbot = obj.optBoolean("chainViaOrbot", false),
                    createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                )
            }
            return Snapshot(profiles = list, activeProfileId = activeId)
        }

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            return List(length()) { optString(it) }.filter { it.isNotBlank() }
        }

        private fun JSONObject.optStringOrNull(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

        private fun JSONObject.optIntOrNull(key: String): Int? =
            if (isNull(key)) null else optInt(key)

        private fun JSONObject.optLongOrNull(key: String): Long? =
            if (isNull(key)) null else optLong(key)
    }
}

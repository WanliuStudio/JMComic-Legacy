package com.jmcomic3.legacy.core

import com.jmcomic3.legacy.compat.CryptoBox
import com.jmcomic3.legacy.compat.HttpTransport
import com.jmcomic3.legacy.model.ServerEntry
import com.jmcomic3.legacy.model.SettingData
import org.json.JSONObject

/**
 * Discovers a working API line.
 *
 * <p>The public bootstrap files only contain an encrypted list of hostnames.
 * Once a host is known we probe it with the {@code setting} endpoint: that
 * both validates the host and yields the image CDN ({@code img_host}), the
 * image shunt list and the current app version.</p>
 */
object HostResolver {
    private const val DOMAIN_SECRET = "diosfjckwpqpdfjkvnqQjsik"
    private const val APP_SECRET = "185Hcomic3PAPP7R"

    private val DOMAIN_SERVERS = listOf(
        "https://rup4a04-c01.tos-ap-southeast-1.bytepluses.com/newsvr-2025.txt",
        "https://rup4a04-c02.tos-cn-hongkong.bytepluses.com/newsvr-2025.txt",
        "https://rup4a04-c03.tos-cn-beijing.bytepluses.com.cn/newsvr-2025.txt"
    )

    private val BUILTIN_HOSTS = listOf(
        ServerEntry("www.cdnbtd.net", "線路1"),
        ServerEntry("www.cdnutc.cc", "線路2"),
        ServerEntry("www.cdngwc.net", "線路3"),
        ServerEntry("www.cdngwc.club", "線路4"),
        ServerEntry("www.cdnbtd.me", "線路5"),
        ServerEntry("www.cdnutc.club", "線路6"),
        ServerEntry("www.cdnutc.me", "線路7")
    )

    /** Short timeouts so dead lines fail fast while the user is choosing one. */
    private val probeTransport = HttpTransport(4, 8)

    data class BootstrapResult(
        val host: String,
        val setting: SettingData,
        val servers: List<ServerEntry>
    )

    fun builtinHosts(): List<ServerEntry> = BUILTIN_HOSTS

    /**
     * Builds the ordered, de-duplicated candidate list: manual host (optional),
     * the currently selected line, hosts from the encrypted bootstrap file and
     * finally the built-in fallbacks.
     */
    fun collectCandidates(manualHost: String? = null): List<ServerEntry> {
        val discovered = fetchServers()
        val labelByHost = HashMap<String, String>()
        for (entry in discovered) {
            val host = Session.normalizeHost(entry.host)
            if (!entry.label.isNullOrEmpty()) labelByHost[host] = entry.label
        }
        for (builtin in BUILTIN_HOSTS) {
            val host = Session.normalizeHost(builtin.host)
            if (!labelByHost.containsKey(host) && !builtin.label.isNullOrEmpty()) {
                labelByHost[host] = builtin.label
            }
        }
        val raw = ArrayList<ServerEntry>()
        if (!manualHost.isNullOrEmpty()) {
            val host = Session.normalizeHost(manualHost)
            raw.add(ServerEntry(host, "手動線路"))
        }
        if (Session.host.isNotEmpty()) {
            val host = Session.normalizeHost(Session.host)
            raw.add(ServerEntry(host, labelByHost[host] ?: "當前線路"))
        }
        raw.addAll(discovered)
        raw.addAll(BUILTIN_HOSTS)
        val dedup = LinkedHashMap<String, ServerEntry>()
        for (entry in raw) {
            val host = Session.normalizeHost(entry.host)
            if (host.isNotEmpty() && !dedup.containsKey(host)) {
                dedup[host] = ServerEntry(host, entry.label ?: labelByHost[host])
            }
        }
        return dedup.values.toList()
    }

    fun fetchServers(): List<ServerEntry> {
        val transport = probeTransport
        for (url in DOMAIN_SERVERS) {
            try {
                val res = transport.get(url, emptyMap())
                if (res.status != 200) continue
                val jsonText = CryptoBox.aesEcbDecrypt(res.body, CryptoBox.md5Hex(DOMAIN_SECRET))
                val obj = JSONObject(jsonText)
                val labels = HashMap<String, String>()
                val jm3 = obj.optJSONArray("jm3_Server")
                if (jm3 != null) {
                    for (i in 0 until jm3.length()) {
                        val pair = jm3.optJSONArray(i) ?: continue
                        val host = pair.optString(0)
                        val label = pair.optString(1)
                        if (host.isNotEmpty()) labels[host] = label
                    }
                }
                val list = ArrayList<ServerEntry>()
                val serverArr = obj.optJSONArray("Server") ?: obj.optJSONArray("Setting")
                if (serverArr != null) {
                    for (i in 0 until serverArr.length()) {
                        val h = serverArr.optString(i)
                        if (h.isNotEmpty()) list.add(ServerEntry(h, labels[h]))
                    }
                }
                for ((h, label) in labels) {
                    if (list.none { it.host == h }) list.add(ServerEntry(h, label))
                }
                if (list.isNotEmpty()) return list
            } catch (e: Exception) {
                // Try the next bootstrap URL.
            }
        }
        return emptyList()
    }

    fun probe(host: String, shuntKey: String): SettingData? = probe(host, shuntKey, probeTransport)

    /**
     * Probes a single host with the setting endpoint. Returns null when the
     * host is unreachable or answers with an unexpected payload.
     */
    fun probe(host: String, shuntKey: String, transport: HttpTransport): SettingData? {
        val base = Session.normalizeHost(host)
        if (base.isEmpty()) return null
        return try {
            val timestamp = System.currentTimeMillis() / 1000L
            val headers = ApiClient.buildHeaders(timestamp)
            val res = transport.getWithQuery(
                "$base/setting",
                mapOf(
                    "app_img_shunt" to shuntKey,
                    "t" to timestamp.toString(),
                    "express" to ""
                ),
                headers
            )
            if (res.status != 200) return null
            val json = JSONObject(res.body)
            if (json.optInt("code", -1) != 200) return null
            val raw = json.opt("data")
            if (raw !is String || raw.isEmpty()) return null
            val text = CryptoBox.aesEcbDecrypt(
                raw,
                CryptoBox.md5Hex(timestamp.toString() + APP_SECRET)
            )
            val data = JSONObject(text)
            val setting = SettingData.parse(data, data.toString())
            if (setting.version.isNotEmpty()) ApiClient.appVersion = setting.version
            setting
        } catch (e: Exception) {
            null
        }
    }

    fun bootstrap(
        shuntKey: String,
        manualHost: String? = null,
        onProgress: (String) -> Unit = {}
    ): BootstrapResult {
        onProgress("resolve")
        val servers = collectCandidates(manualHost)
        for (entry in servers) {
            val base = Session.normalizeHost(entry.host)
            if (base.isEmpty()) continue
            onProgress(base)
            val setting = probe(base, shuntKey)
            if (setting != null) {
                Session.updateServers(servers)
                Session.updateHost(base)
                Session.updateSetting(setting)
                return BootstrapResult(base, setting, servers)
            }
        }
        throw ApiException(-1, "無法連接任何可用線路")
    }
}

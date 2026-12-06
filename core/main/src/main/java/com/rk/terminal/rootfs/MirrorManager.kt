package com.rk.terminal.rootfs

import java.net.HttpURLConnection
import java.net.URL

data class MirrorOption(val label: String, val baseUrl: String, val probeUrl: String)

/** Known package mirrors. Auto-selection is based on a real HTTPS/HTTP probe from the device. */
object MirrorManager {
    fun options(distro: Distro): List<MirrorOption> = when (distro) {
        Distro.ARCH -> listOf(
            MirrorOption("Arch Linux ARM GeoIP (automatic)", "http://mirror.archlinuxarm.org/$" + "{arch}/$" + "{repo}", "http://mirror.archlinuxarm.org/aarch64/core/core.db"),
            MirrorOption("United States · California", "http://ca.us.mirror.archlinuxarm.org/$" + "{arch}/$" + "{repo}", "http://ca.us.mirror.archlinuxarm.org/aarch64/core/core.db"),
            MirrorOption("Taiwan", "http://tw.mirror.archlinuxarm.org/$" + "{arch}/$" + "{repo}", "http://tw.mirror.archlinuxarm.org/aarch64/core/core.db"),
            MirrorOption("Germany", "http://de.mirror.archlinuxarm.org/$" + "{arch}/$" + "{repo}", "http://de.mirror.archlinuxarm.org/aarch64/core/core.db")
        )
        Distro.DEBIAN -> listOf(
            MirrorOption("Debian CDN (automatic)", "https://deb.debian.org/debian", "https://deb.debian.org/debian/dists/stable/InRelease"),
            MirrorOption("United States", "https://ftp.us.debian.org/debian", "https://ftp.us.debian.org/debian/dists/stable/InRelease")
        )
        Distro.ALPINE -> listOf(
            MirrorOption("Alpine CDN (automatic)", "https://dl-cdn.alpinelinux.org/alpine", "https://dl-cdn.alpinelinux.org/alpine/latest-stable/main/aarch64/APKINDEX.tar.gz"),
            MirrorOption("Kernel.org mirror", "https://mirrors.edge.kernel.org/alpine", "https://mirrors.edge.kernel.org/alpine/latest-stable/main/aarch64/APKINDEX.tar.gz")
        )
        Distro.VOID -> listOf(
            MirrorOption("Void default repository", "https://repo-default.voidlinux.org/current", "https://repo-default.voidlinux.org/current/aarch64-repodata"),
            MirrorOption("Void mirror · Germany", "https://mirrors.servercentral.com/voidlinux/current", "https://mirrors.servercentral.com/voidlinux/current/aarch64-repodata")
        )
        Distro.WOLFI -> listOf(
            MirrorOption("Wolfi official packages", "https://packages.wolfi.dev/os", "https://packages.wolfi.dev/os/aarch64/APKINDEX.tar.gz")
        )
    }

    /** Returns approximate transfer throughput in KiB/s, or null when unreachable. */
    fun measure(option: MirrorOption): Long? {
        val start = System.nanoTime()
        val connection = (URL(option.probeUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 7000
            setRequestProperty("User-Agent", "WolfiTerminal-MirrorProbe")
            instanceFollowRedirects = true
        }
        return try {
            if (connection.responseCode !in 200..299) return null
            var received = 0L
            connection.inputStream.use { input ->
                val buffer = ByteArray(32 * 1024)
                while (received < 256 * 1024) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), 256 * 1024 - received).toInt())
                    if (count < 0) break
                    received += count
                }
            }
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            if (received == 0L) null else received * 1000L / elapsedMs / 1024L
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    fun fastest(distro: Distro): Pair<MirrorOption, Long>? =
        options(distro).mapNotNull { option -> measure(option)?.let { option to it } }
            .minByOrNull { it.second }
}

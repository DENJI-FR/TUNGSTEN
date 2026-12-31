package com.phonepulse.monitor.storage

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Shizuku UserService running with shell/ADB privilege to trim app caches system-wide
 * via Android's real `pm trim-caches` package manager command without root.
 */
class ShizukuCacheTrimService : ICacheTrimService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun trimAllCaches(targetFreeBytes: Long): String {
        val sanitizedTarget = targetFreeBytes.coerceAtLeast(1_000_000_000L)
        return try {
            val process = ProcessBuilder("pm", "trim-caches", sanitizedTarget.toString())
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                reader.readText().trim()
            }
            val finished = process.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                "ERROR: pm trim-caches timed out"
            } else {
                val exitCode = process.exitValue()
                if (exitCode == 0) {
                    if (output.isBlank()) "OK" else "OK: $output"
                } else {
                    "ERROR($exitCode): ${output.ifBlank { "pm trim-caches failed" }}"
                }
            }
        } catch (t: Throwable) {
            "ERROR: ${t.message ?: t.javaClass.simpleName}"
        }
    }
}

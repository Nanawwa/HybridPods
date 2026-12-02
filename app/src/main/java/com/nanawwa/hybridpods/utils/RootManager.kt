package com.nanawwa.hybridpods.utils

import com.nanawwa.hybridpods.hook.Log

/**
 * Root-backed helpers.
 *
 * HyperDrop had dropped the com.heytap.headset ("Melody") image scanner as an upstream
 * leftover, but importing the official HeyMelody artwork is an OPPO feature HybridPods
 * keeps, so the two root helpers that importer needs are back alongside the
 * scope-restart helper.
 */
object RootManager {
    private const val TAG = "HybridPods-Root"
    private val packageNameRegex = Regex("^[A-Za-z0-9_.]+$")

    fun restartPackages(packages: Collection<String>): Boolean {
        val targets = packages.distinct().filter { it.matches(packageNameRegex) }
        if (targets.isEmpty()) return false

        return runCatching {
            val command = targets.joinToString("; ") { "am force-stop $it" }
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            process.waitFor() == 0
        }.getOrDefault(false)
    }

    fun hasRootAccess(): Boolean {
        return runRootText("echo yes")?.trim() == "yes"
    }

    internal fun runRootText(command: String): String? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode == 0) output else null
        }.onFailure { Log.e(TAG) { "root text failed command=$command" } }.getOrNull()
    }
}

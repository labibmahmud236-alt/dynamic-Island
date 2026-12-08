package com.island.dynamic.system.statusbar

import androidx.annotation.Keep
import com.island.dynamic.shizuku.IShellGrantService

/**
 * Executed in a privileged Shizuku process (ADB shell UID 2000 or root UID 0)
 * when the user triggers one-tap Advanced Status Bar permission grant via Shizuku.
 */
@Keep
class ShizukuShellUserService : IShellGrantService.Stub() {

    override fun destroy() {
        System.exit(0)
    }

    override fun grantWriteSecureSettings(targetPackage: String): Boolean {
        return runPmCommand("grant", targetPackage)
    }

    override fun revokeWriteSecureSettings(targetPackage: String): Boolean {
        return runPmCommand("revoke", targetPackage)
    }

    private fun runPmCommand(op: String, targetPackage: String): Boolean {
        return try {
            val process = ProcessBuilder(
                "pm",
                op,
                targetPackage,
                "android.permission.WRITE_SECURE_SETTINGS"
            ).redirectErrorStream(true).start()
            process.waitFor() == 0
        } catch (_: Throwable) {
            false
        }
    }
}

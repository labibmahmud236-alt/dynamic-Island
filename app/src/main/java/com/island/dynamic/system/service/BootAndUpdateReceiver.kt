package com.island.dynamic.system.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class BootAndUpdateReceiver : BroadcastReceiver() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var crashLogger: CrashLogger

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val settings = settingsRepository.getCurrent()
                if (settings.serviceEnabled &&
                    (settings.startOnBoot || action == Intent.ACTION_MY_PACKAGE_REPLACED)
                ) {
                    IslandForegroundService.start(context)
                }
            } catch (t: Throwable) {
                crashLogger.logError("BootReceiver", "Failed to auto-start on $action", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

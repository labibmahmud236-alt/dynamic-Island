package com.island.dynamic.system.api

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.island.dynamic.api.ILiveActivityService
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.LiveActivityItem
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class LiveActivityAidlService : Service() {

    @Inject lateinit var coordinator: IslandStateCoordinator

    private val binder = object : ILiveActivityService.Stub() {
        override fun upsertLiveActivity(
            id: String,
            sourcePackage: String,
            title: String,
            subtitle: String,
            progressFraction: Float,
            badgeText: String,
            accentColorArgb: Long,
            ttlMillis: Long,
            pendingActionUri: String
        ) {
            val expires = if (ttlMillis > 0L) System.currentTimeMillis() + ttlMillis else 0L
            coordinator.upsertLiveActivity(
                LiveActivityItem.ExternalLiveActivity(
                    id = "ext_${sourcePackage}_$id",
                    sourcePackage = sourcePackage,
                    title = title,
                    subtitle = subtitle,
                    progressFraction = progressFraction.coerceIn(-1f, 1f),
                    badgeText = badgeText,
                    accentColorArgb = if (accentColorArgb != 0L) accentColorArgb else 0xFF5EEAD4,
                    expiresAtMs = expires,
                    pendingActionUri = pendingActionUri
                )
            )
        }

        override fun dismissLiveActivity(id: String) {
            coordinator.removeLiveActivity(id)
        }

        override fun isIslandActive(): Boolean {
            return coordinator.uiState.value.settings.serviceEnabled &&
                coordinator.uiState.value.isOverlayServiceRunning
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder
}

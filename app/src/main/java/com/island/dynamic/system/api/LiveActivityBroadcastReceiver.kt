package com.island.dynamic.system.api

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.LiveActivityItem
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class LiveActivityBroadcastReceiver : BroadcastReceiver() {

    @Inject lateinit var coordinator: IslandStateCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_UPSERT_LIVE_ACTIVITY -> {
                val id = intent.getStringExtra(EXTRA_ID)?.takeIf { it.isNotBlank() } ?: return
                val pkg = intent.getStringExtra(EXTRA_SOURCE_PACKAGE).orEmpty()
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                val progress = intent.getFloatExtra(EXTRA_PROGRESS, -1f).coerceIn(-1f, 1f)
                val badge = intent.getStringExtra(EXTRA_BADGE).orEmpty()
                val accent = intent.getLongExtra(EXTRA_ACCENT_ARGB, 0xFF5EEAD4)
                val ttl = intent.getLongExtra(EXTRA_TTL_MS, 0L)
                val uri = intent.getStringExtra(EXTRA_ACTION_URI).orEmpty()
                val expires = if (ttl > 0L) System.currentTimeMillis() + ttl else 0L

                coordinator.upsertLiveActivity(
                    LiveActivityItem.ExternalLiveActivity(
                        id = "ext_${pkg}_$id",
                        sourcePackage = pkg,
                        title = title,
                        subtitle = subtitle,
                        progressFraction = progress,
                        badgeText = badge,
                        accentColorArgb = accent,
                        expiresAtMs = expires,
                        pendingActionUri = uri
                    )
                )
            }

            ACTION_DISMISS_LIVE_ACTIVITY -> {
                val id = intent.getStringExtra(EXTRA_ID)?.takeIf { it.isNotBlank() } ?: return
                val pkg = intent.getStringExtra(EXTRA_SOURCE_PACKAGE).orEmpty()
                val normalized = if (pkg.isNotBlank()) "ext_${pkg}_$id" else id
                coordinator.removeLiveActivity(normalized)
            }
        }
    }

    companion object {
        const val ACTION_UPSERT_LIVE_ACTIVITY = "com.island.dynamic.ACTION_UPSERT_LIVE_ACTIVITY"
        const val ACTION_DISMISS_LIVE_ACTIVITY = "com.island.dynamic.ACTION_DISMISS_LIVE_ACTIVITY"
        const val EXTRA_ID = "id"
        const val EXTRA_SOURCE_PACKAGE = "source_package"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SUBTITLE = "subtitle"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_BADGE = "badge"
        const val EXTRA_ACCENT_ARGB = "accent_argb"
        const val EXTRA_TTL_MS = "ttl_ms"
        const val EXTRA_ACTION_URI = "action_uri"
    }
}

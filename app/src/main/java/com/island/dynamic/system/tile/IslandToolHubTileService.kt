package com.island.dynamic.system.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.IslandPresentationMode
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Android Quick Settings Tile allowing instant opening/collapsing of the Dynamic Island Tool-Hub.
 */
@AndroidEntryPoint
class IslandToolHubTileService : TileService() {

    @Inject lateinit var coordinator: IslandStateCoordinator

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val isOpen = coordinator.uiState.value.presentationMode == IslandPresentationMode.EXPANDED_HUB
        if (isOpen) {
            coordinator.collapseToCompactOrIdle()
        } else {
            coordinator.openHub()
        }
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val isOpen = coordinator.uiState.value.presentationMode == IslandPresentationMode.EXPANDED_HUB
        tile.state = if (isOpen) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}

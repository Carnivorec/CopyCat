package app.copycat

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PauseTile : TileService() {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        scope.launch { show(runCatching { paused() }.getOrNull()) }
    }

    override fun onClick() {
        scope.launch {
            val now = runCatching { paused() }.getOrNull() ?: return@launch show(null)
            runCatching { DaemonClient.request("setPaused", "paused" to !now) }
            show(runCatching { paused() }.getOrNull())
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun paused(): Boolean? {
        if (DaemonClient.ensure(this) !is DaemonClient.Ensure.Ok) return null
        return DaemonClient.overview().paused
    }

    private fun show(paused: Boolean?) {
        val t = qsTile ?: return
        t.state = when (paused) {
            null -> Tile.STATE_UNAVAILABLE
            true -> Tile.STATE_ACTIVE
            false -> Tile.STATE_INACTIVE
        }
        t.label = Language.resources.getString(R.string.pause_sync)
        t.subtitle = when (paused) {
            null -> Language.resources.getString(R.string.stopped)
            true -> Language.resources.getString(R.string.tile_paused)
            false -> Language.resources.getString(R.string.syncing)
        }
        t.updateTile()
    }
}

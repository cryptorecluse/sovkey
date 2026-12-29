package dev.sovkey.app.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.ui.AppStrings

class VaultKeyTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = if (VaultSessionHolder.isUnlocked()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "SovKey"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                AppStrings.init(applicationContext)
                val s = AppStrings.resolve(VaultRepository(this).loadSettings().language)
                tile.subtitle = if (VaultSessionHolder.isUnlocked()) s.tileSubUnlocked else s.tileSubLocked
            }
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, QuickCopyActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                9001,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

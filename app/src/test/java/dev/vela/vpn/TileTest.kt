package dev.vela.vpn

import android.content.Context
import android.service.quicksettings.TileService
import android.service.quicksettings.Tile
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowVpnService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [TestSystemTile::class])
class TileTest {
    @Test fun followsServiceConfirmationAndDispatchesCommands() {
        val controller = Robolectric.buildService(VelaTile::class.java).create()
        val tile = controller.get()
        tile.onStartListening()
        assertEquals("Import a profile", tile.qsTile.subtitle)
        tile.getSharedPreferences("vela", Context.MODE_PRIVATE).edit().putString("profile", "fixture").commit()
        tile.onStartListening()
        assertEquals("Allow VPN", tile.qsTile.subtitle)
        ShadowVpnService.setPrepareResult(null)
        tile.onClick()
        assertEquals(TunnelService.START, shadowOf(tile.application).nextStartedService.action)
        assertEquals(Tile.STATE_INACTIVE, tile.qsTile.state)
        Connection.publish(tile, Status(Phase.STARTING))
        tile.onStartListening()
        assertEquals(Tile.STATE_UNAVAILABLE, tile.qsTile.state)
        Connection.publish(tile, Status(Phase.ON))
        tile.onStartListening()
        assertEquals(Tile.STATE_ACTIVE, tile.qsTile.state)
        tile.onClick()
        assertEquals(TunnelService.STOP, shadowOf(tile.application).nextStartedService.action)
        Connection.publish(tile, Status())
        tile.onStopListening()
        controller.destroy()
    }
}

// The stock 4.15 tile shadow does not extend ShadowService, which prevents
// ServiceController from attaching a service on API 35. Supply system tile storage.
@org.robolectric.annotation.Implements(TileService::class)
class TestSystemTile : org.robolectric.shadows.ShadowService() {
    private val current = org.robolectric.shadow.api.Shadow.newInstanceOf(Tile::class.java)
    @org.robolectric.annotation.Implementation
    protected fun getQsTile() = current
}

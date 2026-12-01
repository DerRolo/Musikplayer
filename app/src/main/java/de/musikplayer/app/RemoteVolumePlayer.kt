package de.musikplayer.app

import android.content.Context
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Spielt die Musik am PC, sagt die Mediensitzung Android „Wiedergabe auf einem anderen Gerät“ – dann steuern die
 * Lautstärketasten am Handy die Lautstärke am PC, auch bei gesperrtem Bildschirm und wenn die App im Hintergrund ist
 * (wie bei Spotify Connect). Sonst verhält sich alles wie der normale Player.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RemoteVolumePlayer(private val ctx: Context, player: Player) : ForwardingPlayer(player) {
    private val listeners = CopyOnWriteArrayList<Player.Listener>()
    private val remote get() = Devices.outTarget != null
    @Suppress("DEPRECATION")
    private val remoteInfo = DeviceInfo(DeviceInfo.PLAYBACK_TYPE_REMOTE, 0, Devices.PC_VOL_STEPS)

    init { Devices.onRemoteChanged = { notifyRemote() } }

    override fun addListener(listener: Player.Listener) { listeners += listener; super.addListener(listener) }
    override fun removeListener(listener: Player.Listener) { listeners -= listener; super.removeListener(listener) }

    /** Ausgabe gewechselt oder PC-Lautstärke geändert: Sitzung (und damit die Lautstärketasten) aktualisieren. */
    fun notifyRemote() {
        val info = deviceInfo; val vol = deviceVolume; val cmds = availableCommands
        for (l in listeners) {
            l.onDeviceInfoChanged(info)
            l.onDeviceVolumeChanged(vol, false)
            l.onAvailableCommandsChanged(cmds)
        }
    }

    override fun getDeviceInfo(): DeviceInfo = if (remote) remoteInfo else super.getDeviceInfo()

    override fun getDeviceVolume(): Int = if (remote) Math.round(Store.pcVolume.toDouble() * Devices.PC_VOL_STEPS).toInt() else super.getDeviceVolume()

    override fun isDeviceMuted(): Boolean = if (remote) Store.pcVolume <= 0f else super.isDeviceMuted()

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        if (!remote) return base
        return base.buildUpon().addAll(
            Player.COMMAND_GET_DEVICE_VOLUME, Player.COMMAND_SET_DEVICE_VOLUME, Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
            Player.COMMAND_ADJUST_DEVICE_VOLUME, Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS
        ).build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    @Deprecated("Deprecated in Java")
    override fun setDeviceVolume(volume: Int) { if (remote) Devices.setPcVolumeSteps(ctx, volume) else @Suppress("DEPRECATION") super.setDeviceVolume(volume) }
    override fun setDeviceVolume(volume: Int, flags: Int) { if (remote) Devices.setPcVolumeSteps(ctx, volume) else super.setDeviceVolume(volume, flags) }

    @Deprecated("Deprecated in Java")
    override fun increaseDeviceVolume() { if (remote) Devices.setPcVolumeSteps(ctx, deviceVolume + 1) else @Suppress("DEPRECATION") super.increaseDeviceVolume() }
    override fun increaseDeviceVolume(flags: Int) { if (remote) Devices.setPcVolumeSteps(ctx, deviceVolume + 1) else super.increaseDeviceVolume(flags) }

    @Deprecated("Deprecated in Java")
    override fun decreaseDeviceVolume() { if (remote) Devices.setPcVolumeSteps(ctx, deviceVolume - 1) else @Suppress("DEPRECATION") super.decreaseDeviceVolume() }
    override fun decreaseDeviceVolume(flags: Int) { if (remote) Devices.setPcVolumeSteps(ctx, deviceVolume - 1) else super.decreaseDeviceVolume(flags) }
}

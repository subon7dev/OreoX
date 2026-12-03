package com.oreox.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat

/**
 * Built-in Android VpnService for OreoX providing an unfiltered privacy DNS tunnel.
 */
class OreoXVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_CONNECT, null -> {
                startVpn()
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startVpn() {
        createNotificationChannel()
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification)

        if (vpnInterface != null) return

        val builder = Builder()
            .setSession("OreoX Privacy Shield")
            .setMtu(1500)
            .addAddress("10.8.0.2", 32)
            .addDnsServer("1.1.1.1")
            .addDnsServer("9.9.9.9")
            .addRoute("1.1.1.1", 32)
            .addRoute("9.9.9.9", 32)

        runCatching {
            builder.addDisallowedApplication(packageName)
        }

        vpnInterface = builder.establish()
        isRunning = vpnInterface != null
    }

    private fun stopVpn() {
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "OreoX VPN Shield",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "OreoX unfiltered privacy DNS VPN status"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OreoXVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn)
            .setContentTitle("OreoX VPN Shield Active")
            .setContentText("Unfiltered DNS (1.1.1.1 / 9.9.9.9) • No Ads")
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", stopIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_CONNECT = "com.oreox.browser.VPN_CONNECT"
        const val ACTION_DISCONNECT = "com.oreox.browser.VPN_DISCONNECT"
        private const val CHANNEL_ID = "oreox_vpn_channel"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}

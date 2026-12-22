package oz.n2kdran

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager

/**
 * Service de premier plan : garde le moteur (réception, calculs, historiques)
 * actif quand l'écran n'est pas affiché. Type « connectedDevice » (pas de limite
 * de durée, contrairement à « dataSync »). Notification permanente avec un
 * bouton « Arrêter » pour couper réellement n2kdran.
 *
 * Un service de premier plan n'empêche pas le processeur de s'endormir écran éteint :
 * un wake lock, tenu du début à la fin du service, garde la réception et les alarmes AIS
 * actives. Coût : la batterie, tant que n2kdran n'est pas arrêté. Le verrou Wi-Fi n'aide
 * que sous Android 13. En veille prolongée (Doze : débranché, immobile, écran éteint),
 * Android peut ignorer le wake lock et couper le réseau, sauf batterie « Sans restriction ».
 */
class N2kService : Service() {

    private lateinit var cpuLock: PowerManager.WakeLock
    private lateinit var wifiLock: WifiManager.WifiLock

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "n2kdran actif", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Réception des instruments en arrière-plan"
            })
        acquireLocks()
        Engine.start(this)
    }

    /** Sans délai : une veille AIS n'a pas de durée connue ; rendus dans onDestroy(). */
    @android.annotation.SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        cpuLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "n2kdran:reception")
            .apply { setReferenceCounted(false); acquire() }
        // HIGH_PERF : pas d'économie d'énergie du Wi-Fi écran éteint, sous Android 13 seulement.
        // Depuis Android 14, traité comme LOW_LATENCY : sans effet écran éteint ou en arrière-plan.
        wifiLock = applicationContext.getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "n2kdran-reception")
            .apply { setReferenceCounted(false); acquire() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // À CHAQUE démarrage, pas seulement dans onCreate : chaque startForegroundService()
        // (écran principal recréé, service déjà actif) attend un startForeground(), sinon
        // Android fait planter l'appli quand le service s'arrête (« Arrêter »).
        startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (intent?.action == ACTION_STOP) {
            Engine.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (Engine.running) Engine.stop()
        if (wifiLock.isHeld) wifiLock.release()
        if (cpuLock.isHeld) cpuLock.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, N2kService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("n2kdran actif")
            .setContentText("Réception des instruments et historiques en cours")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Arrêter", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "n2kdran"
        private const val NOTIF_ID = 1
        const val ACTION_STOP = "oz.n2kdran.STOP"
    }
}

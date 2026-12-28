package br.painelcentral

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Só existe durante a rota: é o que deixa a localização ligada com outro app na frente. Quem a lê é o [Gps]. */
class ServicoGps : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL, "Rota do GPS", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, TelaPainel::class.java), PendingIntent.FLAG_IMMUTABLE)
        val aviso = Notification.Builder(this, CANAL).setContentTitle("GPS em rota").setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentIntent(abrir).setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NUMERO, aviso, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(NUMERO, aviso)
        } catch (_: RuntimeException) {
            // Sem a permissão ou fora da vista, o Android recusa: a rota segue enquanto o painel estiver à mostra.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CANAL = "gps"
        private const val NUMERO = 2

        fun iniciar(contexto: Context) {
            try {
                contexto.startForegroundService(Intent(contexto, ServicoGps::class.java))
            } catch (_: RuntimeException) {
                // O mesmo caso de cima.
            }
        }

        fun parar(contexto: Context) {
            contexto.stopService(Intent(contexto, ServicoGps::class.java))
        }
    }
}

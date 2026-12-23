package io.github.philouelchapo.nabplus

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Arrete la radio a l'heure prevue, meme si l'appli est fermee. */
class ArretRadio : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Stockage.ouvrir(context)
        val fin = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(9_000) { Terrier.arreterRadio() }
            } finally {
                fin.finish()
            }
        }
    }

    companion object {
        private fun intention(c: Context) = PendingIntent.getBroadcast(
            c, 1, Intent(c, ArretRadio::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun dans(c: Context, minutes: Int) {
            val a = c.getSystemService(AlarmManager::class.java)
            a.cancel(intention(c))
            if (minutes > 0) a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes * 60_000L, intention(c))
        }
    }
}

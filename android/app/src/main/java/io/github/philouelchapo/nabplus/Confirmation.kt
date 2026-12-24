package io.github.philouelchapo.nabplus

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** « Oui ou non ? » avant un ordre sensible : fenetre si l'appli est ouverte, notification sinon. Sans reponse, c'est non. */
object Confirmation {
    class Demande(val id: Long, val quoi: String, val reponse: CompletableDeferred<Boolean>)

    val attente = MutableStateFlow<Demande?>(null)
    /** Vrai quand l'appli est a l'ecran. */
    @Volatile var visible = false
    private const val CANAL = "confirmation"
    private const val NOTE = 41
    private val tour = Mutex()

    fun permise(c: Context): Boolean = c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** Android ne pose plus la question apres deux refus (et jamais avant Android 13) : il faut alors passer par les parametres. */
    fun autoriser(c: Context, poser: (String) -> Unit) {
        val encorePossible = Build.VERSION.SDK_INT >= 33 &&
            (Stockage.notifDemandes == 0 || (c as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true)
        if (encorePossible) {
            Stockage.notifDemandes++
            poser(Manifest.permission.POST_NOTIFICATIONS)
        } else c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
    }

    /** A l'ouverture de l'appli : la question d'Android, deux ouvertures au plus, puis on n'insiste pas. */
    fun proposer(c: Context, poser: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 33 || permise(c) || Stockage.notifDemandes >= 2) return
        Stockage.notifDemandes++
        poser(Manifest.permission.POST_NOTIFICATIONS)
    }

    suspend fun demander(c: Context, quoi: String, delai: Long = 60_000): Boolean = tour.withLock {
        val d = Demande(System.nanoTime(), quoi, CompletableDeferred())
        val nm = c.getSystemService(NotificationManager::class.java)
        attente.value = d
        try {
            if (!visible) {
                if (!permise(c)) {
                    Stockage.noter("${quoi.replace("\n", ", ")} : confirmation impossible, notifications refusées", false)
                    return@withLock false
                }
                nm.createNotificationChannel(NotificationChannel(CANAL, "Confirmations", NotificationManager.IMPORTANCE_HIGH))
                nm.notify(NOTE, note(c, d, delai))
            }
            (withTimeoutOrNull(delai) { d.reponse.await() } ?: false).also { if (!it) Stockage.noter("${quoi.replace("\n", ", ")} : non confirmé", false) }
        } finally {
            attente.value = null
            nm.cancel(NOTE)
        }
    }

    fun repondre(id: Long, oui: Boolean) {
        attente.value?.takeIf { it.id == id }?.reponse?.complete(oui)
    }

    private fun note(c: Context, d: Demande, delai: Long): Notification {
        fun bouton(nom: String, oui: Boolean): Notification.Action {
            val i = Intent(c, ReponseConfirmation::class.java).putExtra("id", d.id).putExtra("oui", oui)
            val pi = PendingIntent.getBroadcast(c, if (oui) 1 else 2, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val b = Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_lapin_blanc), nom, pi)
            if (oui && Build.VERSION.SDK_INT >= 31) b.setAuthenticationRequired(true)        // telephone verrouille : il faut le deverrouiller pour dire oui
            return b.build()
        }
        val ouvrir = PendingIntent.getActivity(c, 3, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(c, CANAL).setSmallIcon(R.drawable.ic_maison).setContentTitle("Le lapin demande : tu confirmes ?").setContentText(d.quoi.replace("\n", ", ")).setStyle(Notification.BigTextStyle().bigText(d.quoi))
            .setContentIntent(ouvrir).setTimeoutAfter(delai).setAutoCancel(false).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(bouton("Oui", true)).addAction(bouton("Non", false)).build()
    }
}

class ReponseConfirmation : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        Confirmation.repondre(intent.getLongExtra("id", 0), intent.getBooleanExtra("oui", false))
}

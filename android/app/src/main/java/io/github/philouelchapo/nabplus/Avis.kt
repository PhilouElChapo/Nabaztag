package io.github.philouelchapo.nabplus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Les categories de notifications : Android laisse regler le son de chacune, a condition qu'elles existent deja. */
enum class Avis(val canal: String, val titre: String, val aide: String, val importance: Int, val exemple: String) {
    CONFIRMATION("confirmation", "Confirmations", "Le lapin attend ton oui ou ton non.", NotificationManager.IMPORTANCE_HIGH, "Lampe du salon : allumer"),
    LIAISON("liaison", "Lapin déconnecté", "Il a perdu sa connexion, ou il l'a retrouvée.", NotificationManager.IMPORTANCE_DEFAULT, "Ton lapin ne répond plus."),
    MESSAGE("messages", "Messages du lapin", "Ce qu'on lui dicte après « envoyer message ».", NotificationManager.IMPORTANCE_HIGH, "Je rentre à 19 heures.");

    /** L'utilisateur a pu couper cette categorie, ou toutes. */
    fun coupe(c: Context): Boolean = gerant(c).let { !it.areNotificationsEnabled() || it.getNotificationChannel(canal)?.importance == NotificationManager.IMPORTANCE_NONE }

    /** Faux si Android ne la montrera pas. */
    fun montrer(c: Context, titre: String, texte: String, numero: Int): Boolean {
        creer(c)
        val ouvrir = PendingIntent.getActivity(c, 3, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        gerant(c).notify(
            canal, numero,
            Notification.Builder(c, canal).setSmallIcon(R.drawable.ic_lapin_blanc).setContentTitle(titre).setContentText(texte)
                .setStyle(Notification.BigTextStyle().bigText(texte)).setContentIntent(ouvrir).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build()
        )
        return !coupe(c)
    }

    /** La page d'Android ou l'on choisit le son de cette categorie. */
    fun choisirSon(c: Context) {
        creer(c)
        c.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, canal))
    }

    companion object {
        private fun gerant(c: Context) = c.getSystemService(NotificationManager::class.java)

        /** Des l'ouverture de l'appli. Sans effet sur un son deja choisi. */
        fun creer(c: Context) = entries.forEach { a ->
            gerant(c).createNotificationChannel(NotificationChannel(a.canal, a.titre, a.importance).apply { description = a.aide })
        }

        fun retirer(c: Context, a: Avis, numero: Int) = gerant(c).cancel(a.canal, numero)
    }
}

// ------------------------------------------------------------------ « envoyer message »

private val MESSAGE = Regex(
    "^(?:s'il te pla[iî]t[, ]+)?(?:(?:est-ce que )?(?:tu peux|peux-tu|peux tu|pourrais-tu|je veux|je voudrais)\\s+)?(?:envoie[sr]?|envoy(?:er|ez|é|ée|és))(?:-moi| moi)?\\s+" +
        "(?:(?:un|le|ce|mon)\\s+)?(?:petit\\s+)?messages?(?=$|[\\s:,.!?])[\\s:,.!?]*(.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)
private val LIAISON = Regex("^(?:(?:au|sur le|sur mon|sur son) téléphone|qui dit que|qui dit|pour dire que|pour dire|disant que|disant)(?=$|[\\s:,.])[\\s:,.]*", RegexOption.IGNORE_CASE)

/** « Envoyer message, je rentre tard » donne « Je rentre tard ». Vide : le message reste a dicter. null : ce n'est pas un message. */
fun lireMessage(entendu: String): String? {
    var m = MESSAGE.find(entendu.trim())?.groupValues?.get(1)?.trim() ?: return null
    while (true) m = LIAISON.find(m)?.let { m.substring(it.range.last + 1).trim() } ?: break
    return m.replaceFirstChar { it.uppercase() }
}

fun annuleMessage(s: String): Boolean = Regex("^(?:non|annule|annuler|laisse tomber|rien|non rien)[\\s.!]*$", RegexOption.IGNORE_CASE).matches(s.trim())

object Messages {
    /** Affiche le message sur ce telephone, et rend ce que le lapin doit dire. */
    fun transmettre(c: Context, message: String): String {
        val vu = Avis.MESSAGE.montrer(c, "Message de " + Stockage.nomLapin.ifEmpty { "ton lapin" }, message, 1000 + (System.currentTimeMillis() % 1_000_000).toInt())
        Stockage.noter(if (vu) "Message reçu : $message" else "Message reçu, mais les notifications sont coupées : $message", vu)
        return if (vu) "C'est envoyé." else "Le téléphone refuse les notifications."
    }
}

// ------------------------------------------------------------------ le lapin est-il toujours relie ?

/** prevenu : l'absence a deja ete annoncee. */
data class Suivi(val echecs: Int = 0, val prevenu: Boolean = false)

enum class Nouvelle { ABSENT, REVENU }

/** enLigne null : on n'a pas pu savoir (telephone sans reseau, Terrier en panne), donc on ne conclut rien. */
fun suivre(s: Suivi, enLigne: Boolean?): Pair<Suivi, Nouvelle?> = when {
    enLigne == null -> s to null
    enLigne -> Suivi() to (if (s.prevenu) Nouvelle.REVENU else null)
    s.prevenu -> s to null
    s.echecs + 1 >= 2 -> Suivi(2, true) to Nouvelle.ABSENT
    else -> Suivi(s.echecs + 1) to null
}

/** Verifie le lapin tous les quarts d'heure, le plus souvent qu'Android permette. */
class Veille : JobService() {
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tache: Job? = null

    override fun onStartJob(p: JobParameters): Boolean {
        Stockage.ouvrir(this)
        tache = portee.launch { try { verifier(this@Veille) } finally { jobFinished(p, false) } }
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean { tache?.cancel(); return false }

    companion object {
        private const val NUMERO = 8

        fun regler(c: Context) {
            val j = c.getSystemService(JobScheduler::class.java)
            if (!Stockage.veille || Stockage.jeton.isEmpty() || Stockage.mac.isEmpty()) { j.cancel(NUMERO); return }
            if (j.getPendingJob(NUMERO) != null) return
            val ok = j.schedule(
                JobInfo.Builder(NUMERO, ComponentName(c, Veille::class.java)).setPeriodic(15 * 60_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()
            ) == JobScheduler.RESULT_SUCCESS
            if (!ok) Stockage.noter("Android a refusé la surveillance du lapin", false)
        }

        suspend fun verifier(c: Context) {
            val (r, l) = Terrier.lapins()
            val (s, n) = suivre(Stockage.suivi, if (r.ok) l.firstOrNull { it.mac == Stockage.mac }?.enLigne else null)
            Stockage.suivi = s
            val nom = Stockage.nomLapin.ifEmpty { "Ton lapin" }
            when (n) {
                Nouvelle.ABSENT -> { Stockage.noter("Lapin déconnecté", false); Avis.LIAISON.montrer(c, "$nom est déconnecté", "Le Terrier ne le voit plus. Vérifie sa prise et le Wi-Fi.", 1) }
                Nouvelle.REVENU -> { Stockage.noter("Lapin reconnecté", true); Avis.LIAISON.montrer(c, "$nom est revenu", "Il est de nouveau connecté.", 1) }
                null -> {}
            }
        }
    }
}

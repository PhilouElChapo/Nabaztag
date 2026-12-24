package io.github.philouelchapo.nabplus

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ce que fait le lapin juste avant d'ecouter, pour qu'on sache quand parler. */
enum class Signal(val texte: String) { VOIX("Il dit « Je t'écoute »"), LUMIERE("Lumière bleue"), AUCUN("Rien") }

/** Un echange complet : signal, ecoute, reponse de l'IA choisie, puis le lapin la dit. */
object Conversation {
    suspend fun tour(): String {
        val s = signaler()
        if (s != null && !s.ok) return if (s.code == -1) s.corps else s.erreur
        val r = Terrier.ecouter(Stockage.secondesEcoute)
        if (Stockage.signal == Signal.LUMIERE) Terrier.eteindreVentre()
        val compte = lireEcoute(r)
        val o = if (r.ok) try { JSONObject(r.corps) } catch (e: Exception) { null } else null
        val entendu = o?.optString("heard").orEmpty()
        if (entendu.isEmpty() || o?.optString("answer").orEmpty().isNotEmpty()) return compte
        if (Stockage.clefIa(Stockage.ia).isEmpty()) return "$compte\nPour qu'il réponde, saisis une clef Claude ou Gemini dans l'onglet Lapin."
        val meteo = if (Stockage.lieuChoisi) chercherMeteo(0) else null
        val jour = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.FRANCE).format(Date())
        val a = Redacteur.demander(consigneReponse(entendu, Stockage.prenom, jour, meteo, Stockage.lieu.nom, Stockage.maxMots))
        if (!a.ok) return "$compte\n${a.corps}"
        val d = Terrier.dire(a.corps)
        return "$compte\nRéponse : ${a.corps}" + if (d.ok) "" else "\nPas dite : ${d.erreur}"
    }

    private suspend fun signaler(): Reponse? = when (Stockage.signal) {
        Signal.AUCUN -> null
        Signal.LUMIERE -> Terrier.lumieres(listOf("top", "left", "middle", "right", "bottom").associateWith { "#0040ff" }, Stockage.secondesEcoute + 5)
        Signal.VOIX -> Terrier.dire("Je t'écoute.").also { if (it.ok) Terrier.attendreSilence() }
    }
}

fun consigneReponse(entendu: String, prenom: String, jour: String, meteo: Meteo?, lieu: String, max: Int): String = buildString {
    append("Tu es un lapin connecté Nabaztag, chaleureux et un peu espiègle. ")
    append(if (prenom.isEmpty()) "Quelqu'un te parle.\n" else "$prenom te parle.\n")
    append("Nous sommes le $jour.\n")
    if (meteo != null) append("Météo du jour à $lieu : ${meteo.ciel}, ${meteo.mini} à ${meteo.maxi} degrés, pluie ${meteo.pluie} %.\n")
    append("Il t'a dit : « $entendu »\n")
    append("Réponds en français, en trois phrases au plus, chacune de $max mots au plus, sans emoji, sans liste, sans guillemets. ")
    append("Si tu ne sais pas, dis-le simplement. N'affirme jamais avoir fait une action : tu ne peux que parler.")
}

/** Porte d'entree pour Tasker et AutoRemote : n'obeit qu'avec la clef affichee dans l'appli. */
class Declencheur : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        Stockage.ouvrir(context)
        if (intent.getStringExtra("clef") != Stockage.clefTasker) {
            Stockage.noter("Appel de Tasker refusé : clef absente ou fausse", false)
            return
        }
        val j = JobInfo.Builder(7, ComponentName(context, EcouteEnFond::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        if (Build.VERSION.SDK_INT >= 31) j.setExpedited(true) else j.setOverrideDeadline(0)
        val ok = context.getSystemService(JobScheduler::class.java).schedule(j.build()) == JobScheduler.RESULT_SUCCESS
        Stockage.noter(if (ok) "Appel de Tasker : le lapin va écouter" else "Appel de Tasker : Android a refusé de démarrer l'écoute", ok)
    }

    companion object {
        const val ACTION = "io.github.philouelchapo.nabplus.ECOUTER"
    }
}

class EcouteEnFond : JobService() {
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(p: JobParameters): Boolean {
        Stockage.ouvrir(this)
        portee.launch {
            try {
                val r = Conversation.tour()
                Stockage.noter(r.replace("\n", " · "), r.startsWith("Entendu"))
                if (r.startsWith("Le lapin n'a rien entendu")) Terrier.dire("Je n'ai rien entendu.")
            } finally {
                jobFinished(p, false)
            }
        }
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean {
        portee.cancel()
        return false
    }
}

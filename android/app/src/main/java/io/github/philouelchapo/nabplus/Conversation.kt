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
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Ce que fait le lapin juste avant d'ecouter, pour qu'on sache quand parler. */
enum class Signal(val texte: String) { VOIX("Il dit « Je t'écoute »"), LUMIERE("Lumière bleue"), AUCUN("Rien") }

/** Un echange complet : signal, ecoute, reponse de l'IA choisie, puis le lapin la dit. */
object Conversation {
    suspend fun tour(c: Context): String {
        val s = signaler()
        if (s != null && !s.ok) return if (s.code == -1) s.corps else s.erreur
        val r = Terrier.ecouter(Stockage.secondesEcoute)
        if (Stockage.signal == Signal.LUMIERE) Terrier.eteindreVentre()
        val compte = lireEcoute(r)
        val o = if (r.ok) try { JSONObject(r.corps) } catch (e: Exception) { null } else null
        val entendu = o?.optString("heard").orEmpty()
        if (entendu.isEmpty() || o?.optString("answer").orEmpty().isNotEmpty()) return compte
        return "$compte\n" + repondre(c, entendu)
    }

    /** Comprend une demande entendue ou ecrite, agit s'il le faut, et fait repondre le lapin. */
    suspend fun repondre(c: Context, demande: String): String {
        if (Stockage.clefIa(Stockage.ia).isEmpty()) return "Pour qu'il réponde, saisis une clef Claude ou Gemini dans l'onglet Lapin."
        val meteo = if (Stockage.lieuChoisi) chercherMeteo(0) else null
        val jour = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.FRANCE).format(Date())
        val cat = Executeur.catalogue()
        if (cat.capteurs.isNotEmpty() && Regex("temp|degr|chaud|froid|humid|fait-il|consomm|watt|fuite|pile|ouvert", RegexOption.IGNORE_CASE).containsMatchIn(demande))
            Capteurs.lire(cat.capteurs)
        val a = Redacteur.demander(consigneReponse(demande, Stockage.prenom, jour, meteo, Stockage.lieu.nom, Stockage.maxMots) + "\n" + consignePlan(cat, Capteurs.valeurs.value))
        return if (a.ok) Executeur.jouer(c, lirePlan(a.corps, cat), cat) else a.corps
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
    append("Si tu ne sais pas, dis-le simplement.")
}

/** Porte d'entree pour Tasker et AutoRemote : n'obeit qu'avec la clef affichee dans l'appli. */
class Declencheur : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION && intent.action != ORDRE) return
        Stockage.ouvrir(context)
        if (!Extension.TASKER.active || intent.getStringExtra("clef") != Stockage.clefTasker) {
            Stockage.noter("Appel de Tasker refusé : extension éteinte, clef absente ou fausse", false)
            return
        }
        val faire = if (intent.action == ORDRE) intent.getStringExtra("faire").orEmpty().ifBlank { "?" } else ""
        val b = PersistableBundle().apply { putString("faire", faire); putString("valeur", intent.getStringExtra("valeur").orEmpty().take(1000)) }
        val numero = if (faire.isEmpty()) 7 else 100 + (System.currentTimeMillis() % 100_000).toInt()      // plusieurs ordres peuvent se suivre
        val j = JobInfo.Builder(numero, ComponentName(context, EcouteEnFond::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExtras(b)
        if (Build.VERSION.SDK_INT >= 31) j.setExpedited(true) else j.setOverrideDeadline(0)
        val ok = context.getSystemService(JobScheduler::class.java).schedule(j.build()) == JobScheduler.RESULT_SUCCESS
        val quoi = if (faire.isEmpty()) "le lapin va écouter" else "ordre « $faire »"
        Stockage.noter(if (ok) "Appel de Tasker : $quoi" else "Appel de Tasker : Android a refusé de démarrer ($quoi)", ok)
    }

    companion object {
        const val ACTION = "io.github.philouelchapo.nabplus.ECOUTER"
        const val ORDRE = "io.github.philouelchapo.nabplus.ORDRE"
    }
}

class EcouteEnFond : JobService() {
    private val taches = ConcurrentHashMap<Int, Job>()
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(p: JobParameters): Boolean {
        Stockage.ouvrir(this)
        taches[p.jobId] = portee.launch {
            try {
                val faire = p.extras.getString("faire").orEmpty()
                if (faire.isEmpty()) ecouter() else obeir(faire, p.extras.getString("valeur").orEmpty())
            } finally {
                taches.remove(p.jobId)
                jobFinished(p, false)
            }
        }
        return true
    }

    private suspend fun ecouter() {
        val r = Conversation.tour(this)
        Stockage.noter(r.replace("\n", " · "), r.startsWith("Entendu"))
        if (r.startsWith("Le lapin n'a rien entendu")) Terrier.dire("Je n'ai rien entendu.")
    }

    private suspend fun obeir(faire: String, valeur: String) {
        when (faire.trim().lowercase()) {
            "dire" -> Terrier.dire(valeur)
            "demande" -> Stockage.noter("Demande : " + Conversation.repondre(this, valeur).replace("\n", " · "), true)
            else -> {
                val cat = Executeur.catalogue()
                val a = Executeur.lireTasker(faire, valeur, cat)
                if (a == null) Stockage.noter("Ordre de Tasker inconnu : $faire $valeur", false) else Executeur.executer(this, a, cat)
            }
        }
    }

    override fun onStopJob(p: JobParameters): Boolean {
        taches.remove(p.jobId)?.cancel()
        return false
    }
}

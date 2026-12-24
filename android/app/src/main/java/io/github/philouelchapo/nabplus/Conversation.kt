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
enum class Signal(val texte: String) { VOIX("« Je t'écoute », puis lumière bleue"), LUMIERE("Lumière bleue seule"), AUCUN("Rien") }

/** Un echange complet : signal, ecoute, reponse de l'IA choisie, puis le lapin la dit, et reecoute s'il a pose une question. */
object Conversation {
    private const val REPONSES = 4                       // au plus, pour ne jamais tourner sans fin
    private const val MEMOIRE = 180_000L
    private class Echange(val quand: Long, val lui: String, val lapin: String)
    private val recents = ArrayDeque<Echange>()

    suspend fun tour(c: Context): String {
        val compte = mutableListOf<String>()
        var avant: String? = "Je t'écoute."
        var relance = false
        var reponses = 0
        while (true) {
            signaler(avant)?.let { if (!it.ok) return (compte + if (it.code == -1) it.corps else it.erreur).joinToString("\n") }
            val r = Terrier.ecouter(Stockage.secondesEcoute)
            if (Stockage.signal != Signal.AUCUN) Terrier.eteindreVentre()
            val o = if (r.ok) try { JSONObject(r.corps) } catch (e: Exception) { null } else null
            val entendu = o?.optString("heard").orEmpty()
            if (entendu.isEmpty()) {
                if (o?.optString("reason") == "silence" && !relance && reponses == 0) {
                    relance = true
                    avant = "Je n'ai pas entendu, répète."
                    continue
                }
                return (if (compte.isEmpty()) listOf(lireEcoute(r)) else compte + "Pas de réponse à sa question : fin de la conversation.").joinToString("\n")
            }
            compte += lireEcoute(r)
            if (o?.optString("answer").orEmpty().isNotEmpty()) return compte.joinToString("\n")
            val (dit, attend) = echanger(c, entendu)
            compte += dit
            if (!attend || ++reponses >= REPONSES) return compte.joinToString("\n")
            avant = null
        }
    }

    /** Comprend une demande entendue ou ecrite, agit s'il le faut, et fait repondre le lapin. */
    suspend fun repondre(c: Context, demande: String): String = echanger(c, demande).first

    /** Ce qui s'est passe, et si le lapin attend une reponse. */
    private suspend fun echanger(c: Context, demande: String): Pair<String, Boolean> {
        if (Stockage.clefIa(Stockage.ia).isEmpty()) return "Pour qu'il réponde, saisis une clef Claude ou Gemini dans l'onglet Lapin." to false
        val meteo = if (Stockage.lieuChoisi) chercherMeteo(0) else null
        val jour = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.FRANCE).format(Date())
        val cat = Executeur.catalogue()
        if (cat.capteurs.isNotEmpty() && Regex("temp|degr|chaud|froid|humid|fait-il|consomm|watt|fuite|pile|ouvert", RegexOption.IGNORE_CASE).containsMatchIn(demande))
            Capteurs.lire(cat.capteurs)
        val t = System.currentTimeMillis()
        val avant = synchronized(recents) { recents.filter { t - it.quand < MEMOIRE }.map { it.lui to it.lapin } }
        val a = Redacteur.demander(consigneReponse(demande, Stockage.prenom, jour, meteo, Stockage.lieu.nom, Stockage.maxMots, avant) + "\n" + consignePlan(cat, Capteurs.valeurs.value))
        if (!a.ok) return a.corps to false
        val plan = lirePlan(a.corps, cat)
        synchronized(recents) { recents.addLast(Echange(t, demande, plan.dire)); while (recents.size > REPONSES) recents.removeFirst() }
        return Executeur.jouer(c, plan, cat) to (plan.attend && plan.actions.isEmpty() && plan.refuses == 0)
    }

    /** La lumiere s'allume a l'instant ou le micro va s'ouvrir : c'est elle qui dit quand parler. */
    private suspend fun signaler(phrase: String?): Reponse? {
        if (phrase == null) Terrier.attendreSilence()                       // il vient de poser sa question
        else if (Stockage.signal == Signal.VOIX || phrase.startsWith("Je n'ai pas")) {
            val r = Terrier.dire(phrase)
            if (!r.ok) return r
            Terrier.attendreSilence()
        }
        return if (Stockage.signal == Signal.AUCUN) null
        else Terrier.lumieres(listOf("top", "left", "middle", "right", "bottom").associateWith { "#0040ff" }, Stockage.secondesEcoute + 5)
    }
}

fun consigneReponse(
    entendu: String, prenom: String, jour: String, meteo: Meteo?, lieu: String, max: Int, avant: List<Pair<String, String>> = emptyList()
): String = buildString {
    append("Tu es un lapin connecté Nabaztag, chaleureux et un peu espiègle. ")
    append(if (prenom.isEmpty()) "Quelqu'un te parle.\n" else "$prenom te parle.\n")
    append("Nous sommes le $jour.\n")
    if (meteo != null) append("Météo du jour à $lieu : ${meteo.ciel}, ${meteo.mini} à ${meteo.maxi} degrés, pluie ${meteo.pluie} %.\n")
    if (avant.isNotEmpty()) append("Juste avant, dans la même conversation :\n" + avant.joinToString("") { "- Il t'a dit : « ${it.first} ». Tu as répondu : « ${it.second} ».\n" })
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
        taches.remove(p.jobId)?.let { it.cancel(); Stockage.noter("Android a interrompu l'écoute en fond", false) }
        return false
    }
}

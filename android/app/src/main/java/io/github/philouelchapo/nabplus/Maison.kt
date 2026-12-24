package io.github.philouelchapo.nabplus

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** Ce qui ne sert pas a tout le monde : eteint au depart, chacun active ce qui le concerne. */
enum class Extension(val texte: String, val aide: String) {
    TELLDUS("Maison Telldus", "Commander à la voix les lampes et volets d'un compte Telldus Live"),
    TASKER("Tasker et AutoRemote", "Lancer la conversation depuis une autre appli"),
    LIBRE("Requête libre", "Envoyer n'importe quelle commande au Terrier, pour les curieux");

    var active: Boolean
        get() = Stockage.extension(this)
        set(v) = Stockage.activerExtension(this, v)
}

/** Un appareil Telldus ; voix : l'utilisateur accepte que l'IA le commande. */
data class Appareil(val id: String, val nom: String, val methodes: Int, val voix: Boolean = false) {
    /** Ordres que l'appareil accepte, dans l'ordre d'affichage. */
    val ordres: List<Ordre> get() = Ordre.entries.filter { methodes and it.bit != 0 }
}

enum class Ordre(val cle: String, val texte: String, val bit: Int, val fonction: String) {
    ALLUMER("on", "Allumer", 1, "turnOn"), ETEINDRE("off", "Eteindre", 2, "turnOff"), VARIER("dim", "Varier", 16, "dim"),
    MONTER("up", "Monter", 128, "up"), DESCENDRE("down", "Descendre", 256, "down"), ARRETER("stop", "Arrêter", 512, "stop")
}

/** API de Telldus Live, avec le jeton personnel de l'utilisateur (live.telldus.com, Profil, API tokens). */
object Telldus {
    private const val BASE = "https://pa-api.telldus.com/oauth2/"

    private suspend fun appel(fonction: String): Reponse = withContext(Dispatchers.IO) {
        val jeton = Stockage.jetonTelldus
        if (jeton.isEmpty()) return@withContext Reponse(-1, "Saisis ton jeton Telldus dans l'onglet Lapin")
        val r = http(BASE + fonction, mapOf("Authorization" to "Bearer $jeton", "Accept" to "application/json"))
        if (r.ok) erreurTelldus(r.corps)?.let { Reponse(-1, "Telldus : $it") } ?: r
        else Reponse(-1, when (r.code) {
            0 -> "Pas de réponse de Telldus : vérifie Internet"
            401, 403 -> "Jeton Telldus refusé : vérifie-le, et ses droits"
            429 -> "Trop de demandes à Telldus : attends une minute"
            else -> "Telldus : erreur ${r.code}"
        })
    }

    /** Quatre listes par minute au plus chez Telldus : elle est donc gardee dans le telephone. */
    suspend fun lister(): Reponse {
        val r = appel("devices/list?supportedMethods=" + Ordre.entries.sumOf { it.bit })
        if (r.ok) {
            val permis = Stockage.appareils.filter { it.voix }.map { it.id }.toSet()
            Stockage.appareils = lireAppareils(r.corps).map { it.copy(voix = it.id in permis) }
        }
        return r
    }

    /** niveau : 0 a 100, seulement pour VARIER. */
    suspend fun commander(a: Appareil, o: Ordre, niveau: Int = 100): Reponse {
        val quoi = "${o.texte} : ${a.nom}" + if (o == Ordre.VARIER) " à $niveau %" else ""
        Terrier.etape.value = quoi
        val r = try {
            appel("device/${o.fonction}?id=" + URLEncoder.encode(a.id, "UTF-8") + if (o == Ordre.VARIER) "&level=${niveau.coerceIn(0, 100) * 255 / 100}" else "")
        } finally {
            Terrier.etape.value = null
        }
        Stockage.noter(if (r.ok) quoi else "$quoi : ${r.corps}", r.ok)
        return r
    }
}

/** Telldus repond parfois 200 avec {"error": …} : c'est un echec. */
fun erreurTelldus(s: String): String? = try {
    JSONObject(s).optString("error").ifEmpty { null }
} catch (e: Exception) {
    "réponse illisible"
}

fun lireAppareils(s: String): List<Appareil> {
    val a = try { JSONObject(s).optJSONArray("device") } catch (e: Exception) { null } ?: return emptyList()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
        .map { Appareil(it.optString("id"), it.optString("name").trim().ifEmpty { "Sans nom" }, it.optInt("methods"), it.optBoolean("voix")) }
        .filter { it.id.isNotEmpty() && it.ordres.isNotEmpty() }
        .sortedBy { it.nom.lowercase() }
}

fun ecrireAppareils(l: List<Appareil>): String = JSONObject().put("device", JSONArray().apply {
    l.forEach { put(JSONObject().put("id", it.id).put("name", it.nom).put("methods", it.methodes).put("voix", it.voix)) }
}).toString()

// ---- ce que l'IA a le droit de demander

data class Action(val type: String, val cible: String = "", val valeur: Int = -1, val ordre: Ordre? = null)

data class Plan(val dire: String, val actions: List<Action>, val refuses: Int)

/** Code d'une radio pour l'IA : sa clef du Terrier, ou son nom si elle est reglee par adresse. */
val Station.code: String get() = cle.ifEmpty { nom }

data class Catalogue(val radios: List<Station>, val danses: List<String>, val appareils: List<Appareil>)

private val INFOS = mapOf(
    "weather" to "météo", "joke" to "blague", "story" to "histoire", "news" to "actualités", "horoscope" to "horoscope",
    "time" to "heure", "compliment" to "compliment", "nameday" to "fête du jour"
)

fun consignePlan(c: Catalogue): String = buildString {
    append("Tu peux aussi agir, uniquement avec ces actions :\n")
    append("""{"type":"volume","valeur":0 à 100}, {"type":"dodo"}, {"type":"reveil"}, {"type":"radio_stop"}, {"type":"eteindre_lumieres"},""")
    append("""{"type":"lumieres","cible":"#rrggbb"} pour les lumières du lapin lui-même,""")
    append("""{"type":"veilleuse","cible":"${COULEURS_VENTRE.joinToString("|") { it.first }}|off"},""")
    append("""{"type":"info","cible":"${INFOS.entries.joinToString("|") { it.key }}"} (${INFOS.values.joinToString()}),""")
    append("""{"type":"danse","cible":"${c.danses.joinToString("|")}"}""")
    if (c.radios.isNotEmpty()) append(""", {"type":"radio","cible":"code"}. Codes des radios : ${c.radios.joinToString { it.code + "=" + it.nom }}""")
    append("\n")
    if (c.appareils.isNotEmpty()) {
        append("""Appareils de la maison : {"type":"appareil","cible":"numéro","ordre":"…","valeur":0 à 100 seulement pour dim}. """)
        append(c.appareils.joinToString("; ") { "${it.id}=${it.nom} [${it.ordres.joinToString("|") { o -> o.cle }}]" } + "\n")
    } else append("Aucun appareil de la maison n'est autorisé : dis-le si on t'en demande un.\n")
    append("Si plusieurs appareils peuvent convenir, n'agis pas et demande lequel. N'agis que si on te le demande clairement. ")
    append("""Réponds uniquement par ce JSON : {"dire":"ce que le lapin dit","actions":[…]}. """)
    append("Si une action échoue, l'appli le dira elle-même : écris « dire » comme si elle réussissait, en une phrase courte.")
}

/** Ne garde que les actions du catalogue : l'IA ne peut rien inventer. Une reponse sans JSON est seulement dite. */
fun lirePlan(s: String, c: Catalogue): Plan {
    val o = try { JSONObject(s.substring(s.indexOf('{'), s.lastIndexOf('}') + 1)) } catch (e: Exception) { return Plan(s.trim(), emptyList(), 0) }
    val a = o.optJSONArray("actions") ?: JSONArray()
    val lues = (0 until a.length()).map { a.optJSONObject(it)?.let { x -> lireAction(x, c) } }
    val bonnes = lues.filterNotNull().take(6)
    return Plan(o.optString("dire").trim(), bonnes, lues.size - bonnes.size)
}

private fun lireAction(x: JSONObject, c: Catalogue): Action? {
    val type = x.optString("type")
    val cible = x.optString("cible")
    val valeur = x.optInt("valeur", -1)
    val ok = when (type) {
        "volume" -> valeur in 0..100
        "dodo", "reveil", "radio_stop", "eteindre_lumieres" -> true
        "lumieres" -> Regex("#[0-9a-fA-F]{6}").matches(cible)
        "veilleuse" -> cible == "off" || COULEURS_VENTRE.any { it.first == cible }
        "info" -> cible in INFOS
        "danse" -> cible in c.danses
        "radio" -> c.radios.any { it.code == cible }
        "appareil" -> {
            val ordre = Ordre.entries.firstOrNull { it.cle == x.optString("ordre") } ?: return null
            val ap = c.appareils.firstOrNull { it.id == cible } ?: return null
            if (ordre !in ap.ordres || (ordre == Ordre.VARIER && valeur !in 0..100)) return null
            return Action(type, cible, valeur, ordre)
        }
        else -> false
    }
    return if (ok) Action(type, cible, valeur) else null
}

/** Execute une demande : la maison d'abord, puis le lapin parle, puis ce qui le ferait taire (radio, danse, dodo). */
object Executeur {
    private val APRES = setOf("radio", "danse", "dodo", "info")

    fun catalogue() = Catalogue(
        (Stockage.favoris + Stockage.toutesRadios).distinctBy { it.code }.take(150),
        DANSES.map { it.nom }, if (Extension.TELLDUS.active) Stockage.appareils.filter { it.voix } else emptyList()
    )

    /** Rend ce qui s'est passe, en clair. */
    suspend fun jouer(c: Context, plan: Plan, cat: Catalogue): String {
        val rates = mutableListOf<String>()
        suspend fun une(a: Action) {
            val r = executer(c, a, cat)
            if (!r.ok) rates += if (r.code == -1) r.corps else r.erreur
        }
        val (apres, avant) = plan.actions.partition { it.type in APRES }
        avant.forEach { une(it) }
        val phrase = when {
            rates.isNotEmpty() -> "Je n'ai pas réussi. " + rates.first()
            plan.refuses > 0 && plan.actions.isEmpty() -> "Je n'ai pas le droit de faire ça."
            else -> plan.dire
        }
        var compte = if (phrase.isEmpty()) "" else "Réponse : $phrase"
        if (phrase.isNotEmpty()) {
            val d = Terrier.dire(phrase)
            if (!d.ok) compte += "\nPas dite : " + if (d.code == -1) d.corps else d.erreur
            else if (apres.isNotEmpty()) Terrier.attendreSilence()
        }
        val dejaRates = rates.size
        apres.forEach { une(it) }
        if (rates.size > dejaRates) compte += "\nEchec : " + rates.drop(dejaRates).joinToString()
        val faites = plan.actions.size - rates.size
        return (compte + if (plan.actions.isEmpty()) "" else "\nActions réussies : $faites sur ${plan.actions.size}").trim()
    }

    private suspend fun executer(c: Context, a: Action, cat: Catalogue): Reponse = when (a.type) {
        "volume" -> Terrier.volume(a.valeur)
        "dodo" -> Terrier.dormir(true)
        "reveil" -> Terrier.dormir(false)
        "radio_stop" -> { ArretRadio.dans(c, 0); Terrier.arreterRadio() }
        "eteindre_lumieres" -> Terrier.eteindreVentre()
        "lumieres" -> Terrier.lumieres(listOf("top", "left", "middle", "right", "bottom").associateWith { a.cible }, 600)
        "veilleuse" -> Terrier.veilleuse(a.cible != "off", a.cible, 3)
        "info" -> Terrier.maintenant(a.cible, INFOS.getValue(a.cible))
        "danse" -> Terrier.danser(DANSES.first { it.nom == a.cible })
        "radio" -> cat.radios.first { it.code == a.cible }.let { s -> Terrier.radio(s).also { if (it.ok) ArretRadio.dans(c, Stockage.dureeRadio) } }
        "appareil" -> Telldus.commander(cat.appareils.first { it.id == a.cible }, a.ordre!!, a.valeur)
        else -> Reponse(-1, "Action inconnue")
    }
}

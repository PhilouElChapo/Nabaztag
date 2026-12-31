package io.github.philouelchapo.nabplus

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.pow
import kotlin.math.roundToInt

/** Ce qui ne sert pas a tout le monde : eteint au depart, chacun active ce qui le concerne. */
enum class Extension(val texte: String, val aide: String) {
    ARRIVEES("Arrivées", "Le lapin te salue quand ton téléphone arrive dans un de tes deux lieux"),
    AUTRE("Autre", "Commander un appareil par son adresse web"),
    HOME("Home Assistant", "Appareils et capteurs de ton Home Assistant"),
    TELLDUS("Maison Telldus", "Lampes, volets et capteurs d'un compte Telldus Live"),
    TUYA("Maison Tuya", "Prises, radiateurs et capteurs de l'appli Tuya ou Smart Life"),
    OPTIMUS("Optimus pour Alexa", "Partager tes appareils avec ta skill Alexa personnelle"),
    TASKER("Tasker et AutoRemote", "Lancer la conversation ou donner un ordre depuis une autre appli"),
    LIBRE("Requête libre", "Envoyer n'importe quelle commande au Terrier, pour les curieux");

    var active: Boolean
        get() = Stockage.extension(this)
        set(v) = Stockage.activerExtension(this, v)
}

enum class Source(val texte: String, val extension: Extension) {
    TELLDUS("Telldus", Extension.TELLDUS), TUYA("Tuya", Extension.TUYA), HOME("Home Assistant", Extension.HOME), AUTRE("Autre", Extension.AUTRE)
}

/** bit : valeur de l'ordre dans l'API de Telldus. */
enum class Ordre(val cle: String, val texte: String, val bit: Int = 0, val fonction: String = "") {
    ALLUMER("on", "Allumer", 1, "turnOn"), ETEINDRE("off", "Eteindre", 2, "turnOff"), VARIER("dim", "Varier", 16, "dim"),
    MONTER("up", "Ouvrir", 128, "up"), DESCENDRE("down", "Fermer", 256, "down"), ARRETER("stop", "Arrêter", 512, "stop"),
    MODE("mode", "Mode"), TEMPERATURE("temp", "Température")
}

/** Une valeur lisible : code chez le fournisseur, nom affiche, diviseur (10^echelle) et unite. */
data class Mesurable(val code: String, val nom: String, val echelle: Int = 0, val unite: String = "")

/**
 * Un appareil et ce que l'utilisateur a decide. Tant qu'il n'est pas enregistre, ou si « dire » est vide, l'IA ne le voit pas.
 * codes : reglage Tuya a changer pour chaque ordre. bornes : mini, maxi et echelle de VARIER et TEMPERATURE.
 */
data class Fiche(
    val source: Source, val id: String, val nom: String, val ordres: List<Ordre> = emptyList(), val codes: Map<Ordre, String> = emptyMap(),
    val modes: List<String> = emptyList(), val bornes: Map<Ordre, Triple<Int, Int, Int>> = emptyMap(), val mesures: List<Mesurable> = emptyList(),
    val dire: String = "", val enregistree: Boolean = false, val confirmer: Boolean = false, val inverse: Boolean = false, val temperature: Boolean = false
) {
    val cle: String get() = "${source.name}:$id"
    val capteur: Boolean get() = ordres.isEmpty()
    val volet: Boolean get() = Regex("volet|store|rideau", RegexOption.IGNORE_CASE).containsMatchIn(nom) && Ordre.ALLUMER in ordres && source != Source.HOME
    val entendue: Boolean get() = enregistree && dire.isNotBlank()

    /** « allume séjour » contient deja l'ordre : l'appareil est alors un simple bouton. */
    val bouton: Boolean get() = Ordre.ALLUMER in ordres && Regex("^(allume|éteins|eteins|ouvre|ferme|lance|active|coupe)\\b", RegexOption.IGNORE_CASE).containsMatchIn(dire.trim())
    val ordresVoix: List<Ordre> get() = if (bouton) listOf(Ordre.ALLUMER) else ordres.filter { it != Ordre.TEMPERATURE || temperature }
}

/** Fil pilote : cold y veut dire hors gel. Ailleurs (climatisation), cold veut dire froid. */
fun nomMode(m: String, modes: List<String>): String = (if ("comfortable1" in modes) mapOf(
    "hot" to "confort", "eco" to "éco", "cold" to "hors gel", "comfortable1" to "confort -1", "comfortable2" to "confort -2", "auto" to "programme"
) else mapOf(
    "hot" to "chaud", "eco" to "éco", "cold" to "froid", "auto" to "automatique", "manual" to "manuel", "wet" to "déshumidification", "wind" to "ventilation"
))[m] ?: nomModeHome(m) ?: m

private val SENSIBLE = Regex("portail|garage|porte|serrure|alarme", RegexOption.IGNORE_CASE)

/** Ce qu'on dirait naturellement ; vide pour ce qu'on ne commande pas (alarmes, detecteurs, noms ranges expres en fin de liste). */
fun proposer(nom: String, capteur: Boolean): String {
    val n = nom.replace(Regex("[._]+"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
    if (Regex("^(z+|x+) ").containsMatchIn(n) || Regex("alarme|d[ée]tecteur|sir[èe]ne|virtual|condition|domotique").containsMatchIn(n)) return ""
    if (capteur) return if ("temp" in n) n else "température $n"
    return when {
        n.endsWith(" on") -> "allume " + n.removeSuffix(" on")
        n.endsWith(" off") -> "éteins " + n.removeSuffix(" off")
        else -> n
    }
}

private fun nouvelle(f: Fiche) = f.copy(
    // chez Home Assistant, chaque mesure est un capteur a part : son nom dit deja de quoi il s'agit
    dire = proposer(f.nom, f.capteur && (f.source != Source.HOME || f.mesures.any { it.nom == "Température" })),
    confirmer = f.confirmer || (!f.capteur && SENSIBLE.containsMatchIn(f.nom))
)

/** Garde les choix deja faits quand la liste est relue. */
fun fusionner(anciennes: List<Fiche>, lues: List<Fiche>): List<Fiche> {
    val avant = anciennes.associateBy { it.cle }
    return lues.map { n ->
        avant[n.cle]?.let { n.copy(dire = it.dire, enregistree = it.enregistree, confirmer = it.confirmer, inverse = it.inverse, temperature = it.temperature) } ?: nouvelle(n)
    }
}

object Maison {
    val active: Boolean get() = Source.entries.any { it.extension.active }

    /** Relit la liste d'un fournisseur ; les fiches des autres ne bougent pas. */
    suspend fun relire(s: Source): Reponse {
        val (r, lues) = when (s) { Source.TELLDUS -> Telldus.lister(); Source.TUYA -> Tuya.lister(); Source.HOME -> HomeAssistant.lister(); Source.AUTRE -> Autres.lister() }
        if (r.ok) Stockage.fiches = (Stockage.fiches.filter { it.source != s } + fusionner(Stockage.fiches.filter { it.source == s }, lues))
            .sortedWith(compareBy({ it.source }, { it.nom.lowercase() }))
        return r
    }

    /** valeur : 0 a 100 pour VARIER, degres pour TEMPERATURE. */
    suspend fun commander(f: Fiche, o: Ordre, valeur: Int = -1, mode: String = ""): Reponse {
        val quoi = when (o) {
            Ordre.MODE -> "${f.nom} : ${nomMode(mode, f.modes)}"
            Ordre.VARIER -> "${f.nom} : $valeur %"
            Ordre.TEMPERATURE -> "${f.nom} : $valeur degrés"
            else -> "${f.nom} : ${o.texte.lowercase()}"
        }
        Terrier.etape.value = quoi
        val r = try {
            when (f.source) {
                Source.TELLDUS -> Telldus.commander(f, o, valeur)
                Source.TUYA -> Tuya.commander(f, o, valeur, mode)
                Source.HOME -> HomeAssistant.commander(f, o, valeur, mode)
                Source.AUTRE -> Autres.commander(f, o)
            }
        } finally {
            Terrier.etape.value = null
        }
        Stockage.noter(if (r.ok) quoi else "$quoi : ${r.corps}", r.ok)
        return r
    }
}

/** Envoie le tableau « Je dis » a la skill Alexa de l'utilisateur, seulement quand il touche le bouton. Aucun jeton n'est envoye. */
object Optimus {
    internal var essai: ((String, JSONObject) -> Reponse)? = null

    fun adresseValable(a: String) = Regex("https://[^/\\s]+/[A-Za-z0-9]{16,}/?").matches(a.trim())

    /** Optimus tourne sur Internet et ne connait que ces deux services ; les autres restent propres au lapin. */
    fun partage(f: Fiche) = (f.source == Source.TELLDUS || f.source == Source.TUYA) && f.source.extension.active && f.entendue

    /** Ce qui partirait maintenant : seulement les fiches enregistrees. */
    fun contenu(): String = ecrireFiches(Stockage.fiches.filter { partage(it) })

    val aJour: Boolean get() = Stockage.optimusEnvoye == contenu().hashCode().toString()

    suspend fun envoyer(): Reponse = withContext(Dispatchers.IO) {
        val a = Stockage.adresseOptimus.trim().trimEnd('/')
        if (a.isEmpty()) return@withContext Reponse(-1, "Saisis l'adresse d'Optimus dans l'onglet Lapin")
        val t = contenu()
        val corps = JSONObject().put("fiches", JSONArray(t))
        val r = essai?.invoke("$a/tableau", corps) ?: http("$a/tableau", corps = corps)
        val o = try { JSONObject(r.corps) } catch (e: Exception) { JSONObject() }
        val s = when {
            r.ok && o.has("recus") -> {
                Stockage.optimusEnvoye = t.hashCode().toString()
                val exclus = o.optJSONArray("exclus")?.length() ?: 0
                Reponse(200, "Optimus a reçu ${o.optInt("recus")} fiches, dont ${o.optInt("commandables")} appareils à commander" + if (exclus > 0) ". Pas encore commandés, par sécurité : $exclus" else "")
            }
            r.code == 0 -> Reponse(-1, "Pas de réponse d'Optimus : vérifie Internet et l'adresse")
            r.code == 403 -> Reponse(-1, "Optimus refuse : le code de l'adresse est faux")
            r.code == 405 || (r.ok && !o.has("recus")) -> Reponse(-1, "Optimus est trop ancien : mets son code à jour")
            else -> Reponse(-1, o.optString("erreur").ifEmpty { "Optimus : erreur ${r.code}" })
        }
        Stockage.noter(s.corps, s.ok)
        s
    }
}

/** API de Telldus Live, avec le jeton personnel de l'utilisateur (live.telldus.com, Profil, API tokens). */
object Telldus {
    private const val BASE = "https://pa-api.telldus.com/oauth2/"

    private suspend fun appel(fonction: String): Reponse = withContext(Dispatchers.IO) {
        val jeton = Stockage.jetonMaison(Source.TELLDUS)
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

    suspend fun lister(): Pair<Reponse, List<Fiche>> {
        val a = appel("devices/list?supportedMethods=" + Ordre.entries.sumOf { it.bit })
        if (!a.ok) return a to emptyList()
        val c = appel("sensors/list?includeValues=1&includeScale=1")
        return c to lireTelldus(a.corps) + if (c.ok) lireCapteursTelldus(c.corps).map { it.first } else emptyList()
    }

    suspend fun mesures(): Map<String, Map<String, String>>? =
        appel("sensors/list?includeValues=1&includeScale=1").let { r -> if (r.ok) lireCapteursTelldus(r.corps).associate { it.first.cle to it.second } else null }

    suspend fun commander(f: Fiche, o: Ordre, valeur: Int): Reponse =
        appel("device/${o.fonction}?id=" + URLEncoder.encode(f.id, "UTF-8") + if (o == Ordre.VARIER) "&level=${valeur.coerceIn(0, 100) * 255 / 100}" else "")
}

/** Telldus repond parfois 200 avec {"error": …} : c'est un echec. */
fun erreurTelldus(s: String): String? = try {
    JSONObject(s).optString("error").ifEmpty { null }
} catch (e: Exception) {
    "réponse illisible"
}

private fun objets(s: String, champ: String): List<JSONObject> {
    val a = try { JSONObject(s).optJSONArray(champ) } catch (e: Exception) { null } ?: return emptyList()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}

fun lireTelldus(s: String): List<Fiche> = objets(s, "device").map { o ->
    val m = o.optInt("methods")
    Fiche(Source.TELLDUS, o.optString("id"), o.optString("name").trim().ifEmpty { "Sans nom" }, Ordre.entries.filter { it.bit != 0 && m and it.bit != 0 })
}.filter { it.id.isNotEmpty() && it.ordres.isNotEmpty() }

/** Chaque capteur avec ses valeurs, deja en clair. */
fun lireCapteursTelldus(s: String): List<Pair<Fiche, Map<String, String>>> = objets(s, "sensor").mapNotNull { o ->
    val v = linkedMapOf<String, String>()
    val d = o.optJSONArray("data") ?: JSONArray()
    for (i in 0 until d.length()) {
        val x = d.getJSONObject(i)
        val n = x.optString("value").toDoubleOrNull() ?: continue
        when (x.optString("name")) { "temp" -> v["Température"] = nombre(n) + " °C"; "humidity" -> v["Humidité"] = nombre(n) + " %" }
    }
    if (v.isEmpty()) null
    else Fiche(Source.TELLDUS, "capteur-" + o.optString("id"), o.optString("name").trim().ifEmpty { "Sans nom" }, mesures = v.keys.map { Mesurable(it, it) }) to v
}

fun nombre(n: Double): String = "%.1f".format(java.util.Locale.FRANCE, n).removeSuffix(",0")

/** API de Tuya pour les particuliers (clef creee sur tuya.ai). Les deux lettres apres « sk- » donnent la region du compte. */
object Tuya {
    /** Faux Tuya des essais automatiques ; toujours null dans l'appli. */
    internal var essai: ((String) -> Reponse)? = null
    private const val PATIENCE = 6

    /** Appareils que la derniere lecture n'a pas pu lire : dits a l'utilisateur, jamais oublies en silence. */
    var illisibles: List<String> = emptyList()
        private set

    private val REGIONS = mapOf(
        "AY" to "openapi.tuyacn.com", "AZ" to "openapi.tuyaus.com", "EU" to "openapi.tuyaeu.com", "IN" to "openapi.tuyain.com",
        "UE" to "openapi-ueaz.tuyaus.com", "WE" to "openapi-weaz.tuyaeu.com"
    )

    /** Tuya refuse les demandes trop rapprochees : on attend un peu et on recommence. */
    private suspend fun appel(chemin: String, corps: JSONObject? = null): Reponse {
        var r = unAppel(chemin, corps)
        for (i in 1 until PATIENCE) {
            if (r.ok || r.corps != TROP_VITE) return r
            delay(if (essai == null) 400L * i else 1L)
            r = unAppel(chemin, corps)
        }
        return r
    }

    private suspend fun unAppel(chemin: String, corps: JSONObject?): Reponse = withContext(Dispatchers.IO) {
        essai?.let { f -> return@withContext f(chemin).let { r -> if (r.ok) erreurTuya(r.corps)?.let { Reponse(-1, it) } ?: r else r } }
        val clef = Stockage.jetonMaison(Source.TUYA)
        if (clef.isEmpty()) return@withContext Reponse(-1, "Saisis ta clef Tuya dans l'onglet Lapin")
        val hote = REGIONS[clef.removePrefix("sk-").take(2)] ?: return@withContext Reponse(-1, "Clef Tuya non reconnue : elle commence par sk-")
        val r = http("https://$hote/v1.0/end-user/$chemin", mapOf("Authorization" to "Bearer $clef"), corps)
        when {
            r.ok -> erreurTuya(r.corps)?.let { Reponse(-1, it) } ?: r
            r.code == 0 -> Reponse(-1, "Pas de réponse de Tuya : vérifie Internet")
            r.code == 401 || r.code == 403 -> Reponse(-1, "Clef Tuya refusée")
            r.code == 429 -> Reponse(-1, TROP_VITE)
            else -> Reponse(-1, "Tuya : erreur ${r.code}")
        }
    }

    suspend fun lister(): Pair<Reponse, List<Fiche>> {
        illisibles = emptyList()
        var r = appel("devices/all")
        var a = JSONArray()
        for (i in 1..3) {                                                 // Tuya annonce le total : une liste incomplete se voit
            if (!r.ok) return r to emptyList()
            val x = JSONObject(r.corps).optJSONObject("result")
            x?.optJSONArray("devices")?.let { if (it.length() > a.length()) a = it }
            if (a.length() >= (x?.optInt("total") ?: 0) || i == 3) break
            delay(if (essai == null) 1000L else 1L)
            r = appel("devices/all")
        }
        val fiches = mutableListOf<Fiche>()
        val rates = mutableListOf<String>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            Terrier.etape.value = "Tuya : appareil ${i + 1} sur ${a.length()}"
            val m = appel("devices/${o.optString("device_id")}/model")
            if (m.ok) fiches += lireTuya(o.optString("device_id"), o.optString("name").trim().ifEmpty { "Sans nom" }, m.corps)
            else {                                                        // illisible cette fois : sa fiche deja connue est gardee
                rates += o.optString("name").trim()
                fiches += Stockage.fiches.filter { it.source == Source.TUYA && it.id.substringBefore('#') == o.optString("device_id") }
            }
        }
        illisibles = rates
        Terrier.etape.value = null
        return r to fiches
    }

    /** Etat d'un appareil : en ligne ou non, et ses reglages. */
    private suspend fun etat(f: Fiche): Pair<Reponse, JSONObject?> =
        appel("devices/${f.id.substringBefore('#')}/detail").let { it to if (it.ok) JSONObject(it.corps).optJSONObject("result") else null }

    suspend fun mesures(f: Fiche): Map<String, String>? {
        val e = etat(f).second ?: return null
        if (!e.optBoolean("online", true)) return mapOf("Etat" to "hors ligne")
        return lireMesures(f, e.optJSONObject("properties") ?: JSONObject())
    }

    /** Tuya dit « recu », pas « fait » : l'etat est relu avant d'annoncer une reussite. */
    suspend fun commander(f: Fiche, o: Ordre, valeur: Int, mode: String): Reponse {
        val (r0, e) = etat(f)
        if (e == null) return if (r0.ok) Reponse(-1, "appareil introuvable chez Tuya") else r0
        if (!e.optBoolean("online", true)) return Reponse(-1, "${f.nom} est hors ligne")
        val p = proprietes(f, o, valeur, mode) ?: return Reponse(-1, "ordre impossible pour ${f.nom}")
        val r = appel("devices/${f.id.substringBefore('#')}/shadow/properties/issue", JSONObject().put("properties", p.toString()))
        if (!r.ok) return r
        repeat(3) {
            delay(1500)
            val x = etat(f).second?.optJSONObject("properties") ?: return@repeat
            if (p.keys().asSequence().all { k -> !x.has(k) || x.get(k).toString() == p.get(k).toString() }) return r
        }
        return Reponse(-1, "ordre envoyé à ${f.nom}, mais il ne le confirme pas")
    }
}

const val TROP_VITE = "Trop de demandes à Tuya : attends un peu"

fun erreurTuya(s: String): String? = try {
    val o = JSONObject(s)
    if (o.optBoolean("success", true)) null
    else when (o.optInt("code")) { 1010 -> "Clef Tuya refusée ou expirée"; 1199 -> TROP_VITE; else -> "Tuya : ${o.optString("msg").ifEmpty { "erreur " + o.optInt("code") }}" }
} catch (e: Exception) {
    "Tuya : réponse illisible"
}

/** Reglages a envoyer. Choisir un mode allume aussi l'appareil : eteint, il l'ignorerait. */
fun proprietes(f: Fiche, o: Ordre, valeur: Int, mode: String): JSONObject? {
    val j = JSONObject()
    val b = f.bornes[o]
    when (o) {
        Ordre.ALLUMER, Ordre.ETEINDRE -> j.put(f.codes[Ordre.ALLUMER] ?: return null, o == Ordre.ALLUMER)
        Ordre.MODE -> { if (mode !in f.modes) return null; f.codes[Ordre.ALLUMER]?.let { j.put(it, true) }; j.put(f.codes[o] ?: return null, mode) }
        Ordre.VARIER -> { b ?: return null; f.codes[Ordre.ALLUMER]?.let { j.put(it, true) }; j.put(f.codes[o] ?: return null, b.first + (b.second - b.first) * valeur.coerceIn(0, 100) / 100) }
        Ordre.TEMPERATURE -> { b ?: return null; val v = (valeur * 10.0.pow(b.third)).roundToInt(); if (v !in b.first..b.second) return null; j.put(f.codes[o] ?: return null, v) }
        Ordre.MONTER -> j.put(f.codes[o] ?: return null, "open")
        Ordre.DESCENDRE -> j.put(f.codes[o] ?: return null, "close")
        Ordre.ARRETER -> j.put(f.codes[o] ?: return null, "stop")
    }
    return j
}

/** Le « modele » Tuya d'un appareil devient une fiche, ou plusieurs s'il a plusieurs interrupteurs, ou aucune s'il n'offre rien d'utile. */
fun lireTuya(id: String, nom: String, s: String): List<Fiche> {
    val props = try {
        val r = JSONObject(s).let { it.optJSONObject("result") ?: it }
        val m = r.optString("model").let { if (it.startsWith("{")) JSONObject(it) else r }
        val sv = m.optJSONArray("services") ?: JSONArray()
        (0 until sv.length()).flatMap { i -> sv.getJSONObject(i).optJSONArray("properties").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) } } }
    } catch (e: Exception) {
        return emptyList()
    }.associateBy { it.optString("code") }
    fun type(c: String) = props[c]?.optJSONObject("typeSpec")
    fun reglable(c: String) = props[c]?.optString("accessMode")?.contains("w") == true
    fun borne(c: String) = type(c)!!.let { Triple(it.optInt("min"), it.optInt("max", 100), it.optInt("scale")) }

    val mesures = listOf(
        Triple("temp_current", "Température", " °C"), Triple("va_temperature", "Température", " °C"), Triple("humidity_value", "Humidité", " %"), Triple("va_humidity", "Humidité", " %"),
        Triple("cur_power", "Puissance", " W"), Triple("watersensor_state", "Eau", ""), Triple("doorcontact_state", "Ouverture", ""), Triple("battery_percentage", "Pile", " %"), Triple("battery_state", "Pile", "")
    ).filter { it.first in props }.distinctBy { it.second }.map { Mesurable(it.first, it.second, type(it.first)?.optInt("scale") ?: 0, it.third) }

    val inters = props.keys.filter { Regex("switch|switch_led|switch_\\d+").matches(it) && reglable(it) && type(it)?.optString("type") == "bool" }.sorted()
    if (inters.size > 1) return inters.map { c ->
        Fiche(Source.TUYA, "$id#$c", "$nom ${c.substringAfterLast('_')}", listOf(Ordre.ALLUMER, Ordre.ETEINDRE), mapOf(Ordre.ALLUMER to c))
    }
    val ordres = mutableListOf<Ordre>()
    val codes = mutableMapOf<Ordre, String>()
    val bornes = mutableMapOf<Ordre, Triple<Int, Int, Int>>()
    var modes = emptyList<String>()
    inters.firstOrNull()?.let { ordres += listOf(Ordre.ALLUMER, Ordre.ETEINDRE); codes[Ordre.ALLUMER] = it }
    listOf("bright_value_v2", "bright_value").firstOrNull { reglable(it) }?.let { ordres += Ordre.VARIER; codes[Ordre.VARIER] = it; bornes[Ordre.VARIER] = borne(it) }
    if (reglable("temp_set")) {
        val r = type("mode")?.optJSONArray("range")
        if (r != null && reglable("mode")) { modes = (0 until r.length()).map { r.getString(it) }; ordres += Ordre.MODE; codes[Ordre.MODE] = "mode" }
        ordres += Ordre.TEMPERATURE; codes[Ordre.TEMPERATURE] = "temp_set"; bornes[Ordre.TEMPERATURE] = borne("temp_set")
    }
    if (reglable("control") && type("control")?.optJSONArray("range")?.toString()?.contains("open") == true)
        for (o in listOf(Ordre.MONTER, Ordre.DESCENDRE, Ordre.ARRETER)) { ordres += o; codes[o] = "control" }
    return if (ordres.isEmpty() && mesures.none { it.nom != "Pile" }) emptyList() else listOf(Fiche(Source.TUYA, id, nom, ordres, codes, modes, bornes, mesures))
}

private val ETATS = mapOf("high" to "bonne", "middle" to "moyenne", "low" to "faible", "alarm" to "fuite détectée", "normal" to "rien à signaler", "true" to "ouvert", "false" to "fermé")

fun lireMesures(f: Fiche, p: JSONObject): Map<String, String> = f.mesures.filter { p.has(it.code) }.associate { m ->
    val n = p.optDouble(m.code)
    m.nom to if (n.isNaN()) (ETATS[p.optString(m.code)] ?: p.optString(m.code)) else nombre(n / 10.0.pow(m.echelle)) + m.unite
}

/** Dernieres valeurs lues, par fiche. */
object Capteurs {
    val valeurs = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())
    var quand = 0L
        private set

    /** Lit les capteurs demandes ; une lecture de moins d'une minute est reutilisee, sauf si l'utilisateur insiste. Rend l'erreur, ou null. */
    suspend fun lire(fiches: List<Fiche>, insister: Boolean = false): String? {
        if (!insister && System.currentTimeMillis() - quand < 60_000 && fiches.all { it.cle in valeurs.value }) return null
        val lues = mutableMapOf<String, Map<String, String>>()
        var erreur: String? = null
        if (fiches.any { it.source == Source.TELLDUS }) Telldus.mesures()?.let { lues += it } ?: run { erreur = "Capteurs Telldus illisibles pour l'instant" }
        fiches.filter { it.source == Source.HOME }.let { l -> if (l.isNotEmpty()) HomeAssistant.mesures(l)?.let { lues += it } ?: run { erreur = "Capteurs Home Assistant illisibles pour l'instant" } }
        for (f in fiches.filter { it.source == Source.TUYA }) Tuya.mesures(f)?.let { lues[f.cle] = it } ?: run { erreur = "Certains capteurs Tuya sont illisibles pour l'instant" }
        valeurs.value = valeurs.value - fiches.map { it.cle }.toSet() + lues
        if (lues.isNotEmpty()) quand = System.currentTimeMillis()
        return erreur
    }
}

// ---- garder les fiches dans le telephone

fun ecrireFiches(l: List<Fiche>): String = JSONArray().apply {
    l.forEach { f ->
        put(JSONObject().put("source", f.source.name).put("id", f.id).put("nom", f.nom).put("ordres", JSONArray(f.ordres.map { it.name }))
            .put("codes", JSONObject().apply { f.codes.forEach { (o, c) -> put(o.name, c) } }).put("modes", JSONArray(f.modes))
            .put("bornes", JSONObject().apply { f.bornes.forEach { (o, b) -> put(o.name, JSONArray(listOf(b.first, b.second, b.third))) } })
            .put("mesures", JSONArray().apply { f.mesures.forEach { put(JSONArray(listOf(it.code, it.nom, it.echelle, it.unite))) } })
            .put("dire", f.dire).put("enregistree", f.enregistree).put("confirmer", f.confirmer).put("inverse", f.inverse).put("temperature", f.temperature))
    }
}.toString()

fun lireFiches(s: String): List<Fiche> = try {
    val a = JSONArray(s)
    fun textes(x: JSONArray) = (0 until x.length()).map { x.getString(it) }
    (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
        val codes = o.getJSONObject("codes")
        val bornes = o.getJSONObject("bornes")
        val mes = o.getJSONArray("mesures")
        Fiche(Source.valueOf(o.getString("source")), o.getString("id"), o.getString("nom"), textes(o.getJSONArray("ordres")).map { Ordre.valueOf(it) },
            codes.keys().asSequence().associate { Ordre.valueOf(it) to codes.getString(it) }, textes(o.getJSONArray("modes")),
            bornes.keys().asSequence().associate { k -> bornes.getJSONArray(k).let { Ordre.valueOf(k) to Triple(it.getInt(0), it.getInt(1), it.getInt(2)) } },
            (0 until mes.length()).map { i -> mes.getJSONArray(i).let { Mesurable(it.getString(0), it.getString(1), it.getInt(2), it.getString(3)) } },
            o.getString("dire"), o.getBoolean("enregistree"), o.getBoolean("confirmer"), o.getBoolean("inverse"), o.getBoolean("temperature"))
    }
} catch (e: Exception) {
    emptyList()
}

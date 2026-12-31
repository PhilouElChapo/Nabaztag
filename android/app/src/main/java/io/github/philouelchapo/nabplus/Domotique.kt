package io.github.philouelchapo.nabplus

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import kotlin.math.ceil
import kotlin.math.floor

/** Une adresse web complete ; http simple est accepte (reseau de la maison), avec un avertissement a l'ecran. */
fun adresseWeb(a: String): Boolean = Regex("https?://[^\\s/@]+(/\\S*)?", RegexOption.IGNORE_CASE).matches(a.trim()) && try { URL(a.trim()).host.isNotEmpty() } catch (e: Exception) { false }

/** « https://maison.exemple.fr/api/ » et « https://maison.exemple.fr » designent le meme Home Assistant. */
fun racineHome(a: String): String = a.trim().trimEnd('/').removeSuffix("/api").trimEnd('/')

/** null si tout va bien, sinon ce que l'utilisateur doit savoir avant d'enregistrer. */
fun avertirAdresse(a: String): String? {
    if (!a.trim().startsWith("http:", true)) return null
    val hote = try { URL(a.trim()).host } catch (e: Exception) { return null }
    val local = hote.endsWith(".local", true) || '.' !in hote || Regex("(10|127|192\\.168|172\\.(1[6-9]|2\\d|3[01]))\\..*").matches(hote)
    return if (local) "Adresse locale non chiffrée : elle ne marche que sur le Wi-Fi de la maison."
    else "Adresse non chiffrée : ton jeton et tes ordres passent en clair sur Internet. Préfère https si tu peux."
}

// ------------------------------------------------------------------ Home Assistant

/** API REST de Home Assistant, chez l'utilisateur, avec un jeton longue duree cree dans son profil. */
object HomeAssistant {
    /** Faux Home Assistant des essais automatiques (chemin, corps) ; toujours null dans l'appli. */
    internal var essai: ((String, JSONObject?) -> Reponse)? = null
    private val ENTITE = Regex("[a-z0-9_]+\\.[a-z0-9_]+")

    private suspend fun appel(chemin: String, corps: JSONObject? = null): Reponse = withContext(Dispatchers.IO) {
        val base = racineHome(Stockage.adresseHome)
        val jeton = Stockage.jetonMaison(Source.HOME)
        if (base.isEmpty() || jeton.isEmpty()) return@withContext Reponse(-1, "Saisis l'adresse et le jeton de Home Assistant dans l'onglet Lapin")
        val r = essai?.invoke(chemin, corps) ?: http("$base/api/$chemin", mapOf("Authorization" to "Bearer $jeton", "Accept" to "application/json"), corps, suivre = false)
        if (r.ok) r else Reponse(-1, when (r.code) {
            0 -> "Pas de réponse de Home Assistant : vérifie l'adresse, et que tu es sur le bon réseau" + if (r.corps.startsWith("SSL")) " (certificat refusé)" else ""
            401, 403 -> "Jeton Home Assistant refusé"
            404 -> "Home Assistant ne connaît pas cette demande : vérifie l'adresse"
            in 300..399 -> "Home Assistant renvoie vers une autre adresse : saisis l'adresse finale"
            else -> "Home Assistant : erreur ${r.code}"
        })
    }

    suspend fun lister(): Pair<Reponse, List<Fiche>> {
        val r = appel("states")
        if (!r.ok) return r to emptyList()
        if (!r.corps.trimStart().startsWith("[")) return Reponse(-1, "Cette adresse ne répond pas comme un Home Assistant") to emptyList()
        return r to lireHome(r.corps)
    }

    /** Une seule demande pour tous les capteurs. */
    suspend fun mesures(fiches: List<Fiche>): Map<String, Map<String, String>>? {
        val r = appel("states")
        if (!r.ok) return null
        val etats = entites(r.corps).associateBy { it.optString("entity_id") }
        return fiches.mapNotNull { f -> etats[f.id]?.let { f.cle to mesureHome(f, it) } }.toMap()
    }

    suspend fun commander(f: Fiche, o: Ordre, valeur: Int, mode: String): Reponse {
        if (!ENTITE.matches(f.id)) return Reponse(-1, "appareil inconnu")
        val (service, corps) = serviceHome(f, o, valeur, mode) ?: return Reponse(-1, "ordre impossible pour ${f.nom}")
        val avant = appel("states/${f.id}")
        if (!avant.ok) return avant
        if (etat(avant) == "unavailable") return Reponse(-1, "${f.nom} est hors ligne")
        val r = appel("services/$service", corps)
        if (!r.ok) return r
        // Home Assistant dit « recu » : pour un simple allumage, l'etat est relu avant d'annoncer une reussite
        val attendu = when (o) { Ordre.ALLUMER -> "on"; Ordre.ETEINDRE -> "off"; else -> return r }
        if (f.id.substringBefore('.') !in setOf("light", "switch", "input_boolean", "fan", "humidifier")) return r
        repeat(4) {
            delay(if (essai == null) 700L else 1L)
            if (etat(appel("states/${f.id}")) == attendu) return r
        }
        return Reponse(-1, "ordre envoyé à ${f.nom}, mais il ne le confirme pas")
    }

    private fun etat(r: Reponse) = try { JSONObject(r.corps).optString("state") } catch (e: Exception) { "" }
}

private fun entites(s: String): List<JSONObject> = try { JSONArray(s).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } } catch (e: Exception) { emptyList() }
private fun liste(o: JSONObject, champ: String): List<String> = o.optJSONArray(champ)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()

private const val PRESET = "preset:"
private val MESURES_HOME = mapOf(
    "temperature" to "Température", "humidity" to "Humidité", "carbon_dioxide" to "CO2", "power" to "Puissance",
    "door" to "Ouverture", "window" to "Ouverture", "garage_door" to "Ouverture", "opening" to "Ouverture", "moisture" to "Eau"
)

/** Les entites utiles deviennent des fiches. Les alarmes demandent un code : elles sont laissees de cote, comme ce qui n'est ni un appareil ni un capteur connu. */
fun lireHome(s: String): List<Fiche> = entites(s).mapNotNull { e ->
    val id = e.optString("entity_id")
    val a = e.optJSONObject("attributes") ?: JSONObject()
    val nom = a.optString("friendly_name").trim().ifEmpty { id.substringAfter('.').replace('_', ' ') }
    val options = a.optInt("supported_features")
    fun fiche(vararg o: Ordre) = Fiche(Source.HOME, id, nom, o.toList())
    when (id.substringBefore('.')) {
        "light" -> if (liste(a, "supported_color_modes").any { it != "onoff" && it != "unknown" }) fiche(Ordre.ALLUMER, Ordre.ETEINDRE, Ordre.VARIER) else fiche(Ordre.ALLUMER, Ordre.ETEINDRE)
        "switch", "input_boolean", "fan", "humidifier" -> fiche(Ordre.ALLUMER, Ordre.ETEINDRE)
        "scene", "script", "button", "input_button" -> fiche(Ordre.ALLUMER)
        "lock" -> fiche(Ordre.MONTER, Ordre.DESCENDRE).copy(confirmer = true)
        "cover", "valve" -> listOfNotNull(Ordre.MONTER.takeIf { options and 1 != 0 }, Ordre.DESCENDRE.takeIf { options and 2 != 0 }, Ordre.ARRETER.takeIf { options and 8 != 0 })
            .let { if (it.isEmpty()) null else fiche(*it.toTypedArray()) }
        "climate" -> {
            val hvac = liste(a, "hvac_modes")
            val modes = hvac.filter { it != "off" } + liste(a, "preset_modes").filter { it != "none" }.map { PRESET + it }
            val mini = a.optDouble("min_temp")
            val maxi = a.optDouble("max_temp")
            val regle = options and 1 != 0 && !mini.isNaN() && !maxi.isNaN()
            val ordres = (if ("off" in hvac && hvac.size > 1) listOf(Ordre.ALLUMER, Ordre.ETEINDRE) else emptyList()) +
                (if (modes.isNotEmpty()) listOf(Ordre.MODE) else emptyList()) + if (regle) listOf(Ordre.TEMPERATURE) else emptyList()
            if (ordres.isEmpty()) null else Fiche(
                Source.HOME, id, nom, ordres, if (regle) mapOf(Ordre.TEMPERATURE to "temperature") else emptyMap(), modes,
                if (regle) mapOf(Ordre.TEMPERATURE to Triple(ceil(mini).toInt(), floor(maxi).toInt(), 0)) else emptyMap(), temperature = regle
            )
        }
        "sensor", "binary_sensor" -> MESURES_HOME[a.optString("device_class")]?.let { m ->
            Fiche(Source.HOME, id, nom, mesures = listOf(Mesurable("state", m, 0, a.optString("unit_of_measurement").let { if (it.isEmpty()) "" else " $it" })))
        }
        else -> null
    }
}

fun mesureHome(f: Fiche, e: JSONObject): Map<String, String> {
    val m = f.mesures.firstOrNull() ?: return emptyMap()
    val v = e.optString("state")
    return when {
        v == "unavailable" || v == "unknown" -> mapOf("Etat" to "hors ligne")
        m.nom == "Eau" -> mapOf(m.nom to if (v == "on") "fuite détectée" else "rien à signaler")
        m.nom == "Ouverture" -> mapOf(m.nom to if (v == "on") "ouvert" else "fermé")
        else -> mapOf(m.nom to (v.toDoubleOrNull()?.let { nombre(it) } ?: v) + m.unite)
    }
}

/** Le service a appeler et son contenu ; null si l'ordre n'a pas de sens pour cet appareil. */
fun serviceHome(f: Fiche, o: Ordre, valeur: Int, mode: String): Pair<String, JSONObject>? {
    if (o !in f.ordres) return null
    val d = f.id.substringBefore('.')
    val c = JSONObject().put("entity_id", f.id)
    return when (o) {
        Ordre.ALLUMER -> (if (d == "button" || d == "input_button") "$d/press" else "$d/turn_on") to c
        Ordre.ETEINDRE -> "$d/turn_off" to c
        Ordre.VARIER -> "light/turn_on" to c.put("brightness_pct", valeur.coerceIn(0, 100))
        Ordre.MONTER -> (when (d) { "lock" -> "lock/unlock"; "valve" -> "valve/open_valve"; else -> "cover/open_cover" }) to c
        Ordre.DESCENDRE -> (when (d) { "lock" -> "lock/lock"; "valve" -> "valve/close_valve"; else -> "cover/close_cover" }) to c
        Ordre.ARRETER -> (if (d == "valve") "valve/stop_valve" else "cover/stop_cover") to c
        Ordre.MODE -> when {
            mode !in f.modes -> null
            mode.startsWith(PRESET) -> "climate/set_preset_mode" to c.put("preset_mode", mode.removePrefix(PRESET))
            else -> "climate/set_hvac_mode" to c.put("hvac_mode", mode)
        }
        Ordre.TEMPERATURE -> f.bornes[o]?.let { b -> if (valeur in b.first..b.second) "climate/set_temperature" to c.put("temperature", valeur) else null }
    }
}

private val MODES_HOME = mapOf(
    "heat" to "chauffage", "cool" to "froid", "heat_cool" to "chaud et froid", "auto" to "automatique", "dry" to "déshumidification", "fan_only" to "ventilation",
    "eco" to "éco", "comfort" to "confort", "away" to "absent", "home" to "présent", "sleep" to "nuit", "boost" to "boost", "activity" to "activité", "frost_protection" to "hors gel", "frost" to "hors gel"
)

fun nomModeHome(m: String): String? = if (m.startsWith(PRESET)) m.removePrefix(PRESET).let { MODES_HOME[it] ?: it.replace('_', ' ') } else MODES_HOME[m]

// ------------------------------------------------------------------ Autre : n'importe quel appareil qui obeit a une adresse web

/** allumer, eteindre : adresses complètes ; eteindre vide pour un simple bouton. jeton : facultatif, envoye a ces deux adresses seulement. */
data class Autre(val id: String, val nom: String, val allumer: String, val eteindre: String = "", val jeton: String = "", val post: Boolean = false)

fun ecrireAutres(l: List<Autre>): String = JSONArray().apply {
    l.forEach { put(JSONObject().put("id", it.id).put("nom", it.nom).put("on", it.allumer).put("off", it.eteindre).put("jeton", it.jeton).put("post", it.post)) }
}.toString()

fun lireAutres(s: String): List<Autre> = entites(s).filter { it.optString("id").isNotEmpty() }.map {
    Autre(it.optString("id"), it.optString("nom"), it.optString("on"), it.optString("off"), it.optString("jeton"), it.optBoolean("post"))
}

object Autres {
    internal var essai: ((String, Map<String, String>, Boolean) -> Reponse)? = null

    fun lister(): Pair<Reponse, List<Fiche>> = Reponse(200, "") to Stockage.autres.map { a ->
        Fiche(Source.AUTRE, a.id, a.nom, if (a.eteindre.isEmpty()) listOf(Ordre.ALLUMER) else listOf(Ordre.ALLUMER, Ordre.ETEINDRE))
    }

    suspend fun commander(f: Fiche, o: Ordre): Reponse = withContext(Dispatchers.IO) {
        val a = Stockage.autres.firstOrNull { it.id == f.id } ?: return@withContext Reponse(-1, "adresse introuvable")
        val u = when (o) { Ordre.ALLUMER -> a.allumer; Ordre.ETEINDRE -> a.eteindre; else -> "" }
        if (!adresseWeb(u)) return@withContext Reponse(-1, "ordre impossible pour ${f.nom}")
        val entetes = if (a.jeton.isEmpty()) emptyMap() else mapOf("Authorization" to "Bearer ${a.jeton}")
        val r = essai?.invoke(u, entetes, a.post) ?: http(u, entetes, if (a.post) JSONObject() else null, suivre = false)
        if (r.ok) r else Reponse(-1, when (r.code) {
            0 -> "${f.nom} ne répond pas : vérifie l'adresse, et que tu es sur le bon réseau"
            401, 403 -> "${f.nom} refuse le jeton"
            in 300..399 -> "${f.nom} renvoie vers une autre adresse : saisis l'adresse finale"
            else -> "${f.nom} : erreur ${r.code}"
        })
    }
}

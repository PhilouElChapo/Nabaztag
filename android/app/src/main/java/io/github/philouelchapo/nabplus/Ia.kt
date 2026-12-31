package io.github.philouelchapo.nabplus

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

enum class Ia(val texte: String, val modele: String, val aide: String) {
    CLAUDE("Claude", "claude-haiku-5-5", "Clef à créer sur console.anthropic.com"),
    GEMINI("Gemini", "gemini-flash-latest", "Clef à créer sur aistudio.google.com")
}

enum class Moment(val texte: String, val consigne: String, val simple: String) {
    ARRIVEE("Arrivée", "%s vient d'arriver à la maison : accueille-le", "%s est arrivé ! Bienvenue à la maison."),
    MATIN("Matin", "c'est le matin, dis bonjour à %s", "Bonjour %s !"),
    SOIR("Soir", "c'est l'heure de dormir, souhaite bonne nuit à %s et parle de la météo de demain", "Bonne nuit %s."),
    LIBRE("Libre", "fais une courte annonce pour %s", "%s, une petite annonce.")
}

data class Meteo(val ciel: String, val mini: Int, val maxi: Int, val pluie: Int, val conseil: String)

internal fun http(url: String, entetes: Map<String, String> = emptyMap(), corps: JSONObject? = null, suivre: Boolean = true): Reponse {
    var c: HttpURLConnection? = null
    return try {
        c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = suivre                 // faux : un jeton ne suit jamais un detour vers une autre adresse
        entetes.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (corps != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(corps.toString().toByteArray()) }
        }
        val code = c.responseCode
        Reponse(code, (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty())
    } catch (e: Exception) {
        Reponse(0, e.javaClass.simpleName)
    } finally {
        c?.disconnect()
    }
}

/** Demande un texte a l'IA choisie, avec la clef saisie par l'utilisateur. */
object Redacteur {
    /** Fausse IA des essais automatiques ; toujours null dans l'appli. */
    internal var essai: ((String) -> Reponse)? = null

    suspend fun demander(consigne: String, ia: Ia = Stockage.ia, clef: String = Stockage.clefIa(ia), modele: String = Stockage.modeleIa(ia)): Reponse =
        withContext(Dispatchers.IO) {
            essai?.let { return@withContext it(consigne) }
            if (clef.isEmpty()) return@withContext Reponse(-1, "Saisis ta clef ${ia.texte} dans l'onglet Lapin")
            Terrier.etape.value = "${ia.texte} écrit…"
            try {
                val r = when (ia) {
                    Ia.CLAUDE -> http(
                        "https://api.anthropic.com/v1/messages", mapOf("x-api-key" to clef, "anthropic-version" to "2023-06-01"),
                        JSONObject().put("model", modele).put("max_tokens", 1500)
                            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", consigne)))
                    )
                    Ia.GEMINI -> http(
                        "https://generativelanguage.googleapis.com/v1beta/models/" + URLEncoder.encode(modele, "UTF-8") + ":generateContent",
                        mapOf("x-goog-api-key" to clef),
                        JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", consigne)))))
                    )
                }
                if (!r.ok) Reponse(-1, erreurIa(ia, r))
                else lireTexteIa(ia, r.corps).let { if (it.isEmpty()) Reponse(-1, "${ia.texte} n'a rien écrit, réessaie") else Reponse(200, it) }
            } finally {
                Terrier.etape.value = null
            }
        }
}

fun erreurIa(ia: Ia, r: Reponse): String = when (r.code) {
    0 -> "Pas de réponse de ${ia.texte} : vérifie Internet"
    401, 403 -> "Clef ${ia.texte} refusée"
    404 -> "Modèle ${ia.texte} inconnu : vérifie son nom"
    429 -> "Limite ${ia.texte} atteinte, réessaie plus tard"
    else -> "${ia.texte} : erreur ${r.code} " + (try { JSONObject(r.corps).getJSONObject("error").getString("message") } catch (e: Exception) { "" }).take(140)
}

fun lireTexteIa(ia: Ia, s: String): String = try {
    val o = JSONObject(s)
    val blocs = if (ia == Ia.CLAUDE) o.getJSONArray("content")
    else o.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
    (0 until blocs.length()).map { blocs.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }.trim()
} catch (e: Exception) {
    ""
}

/** Previsions d'Open-Meteo, pour le lieu choisi dans l'appli. jour : 0 aujourd'hui, 1 demain. */
suspend fun chercherMeteo(jour: Int): Meteo? = withContext(Dispatchers.IO) {
    val l = Stockage.lieu
    val r = http(
        "https://api.open-meteo.com/v1/forecast?latitude=${l.lat}&longitude=${l.lon}" +
            "&daily=temperature_2m_min,temperature_2m_max,precipitation_probability_max,weather_code&timezone=auto&forecast_days=2"
    )
    if (r.ok) lireMeteo(r.corps, jour) else null
}

data class Lieu(val nom: String, val lat: Double, val lon: Double, val region: String = "")

suspend fun chercherLieux(nom: String): Pair<Reponse, List<Lieu>> = withContext(Dispatchers.IO) {
    val r = http("https://geocoding-api.open-meteo.com/v1/search?count=6&language=fr&name=" + URLEncoder.encode(nom.trim(), "UTF-8"))
    r to if (r.ok) lireLieux(r.corps) else emptyList()
}

fun lireLieux(s: String): List<Lieu> {
    val a = JSONObject(s).optJSONArray("results") ?: return emptyList()
    return (0 until a.length()).map { a.getJSONObject(it) }.map {
        Lieu(it.getString("name"), it.getDouble("latitude"), it.getDouble("longitude"),
            listOf(it.optString("admin2").ifEmpty { it.optString("admin1") }, it.optString("country")).filter { x -> x.isNotEmpty() }.joinToString(", "))
    }
}

fun lireMeteo(s: String, jour: Int): Meteo? = try {
    val d = JSONObject(s).getJSONObject("daily")
    val mini = d.getJSONArray("temperature_2m_min").getDouble(jour).roundToInt()
    val maxi = d.getJSONArray("temperature_2m_max").getDouble(jour).roundToInt()
    val pluie = d.getJSONArray("precipitation_probability_max").optInt(jour)
    val code = d.getJSONArray("weather_code").getInt(jour)
    Meteo(ciel(code), mini, maxi, pluie, conseil(code, mini, maxi, pluie))
} catch (e: Exception) {
    null
}

fun conseil(code: Int, mini: Int, maxi: Int, pluie: Int) = when {
    pluie > 50 -> "Prépare ton parapluie."
    maxi > 25 && code <= 2 -> "Ne te couvre pas trop."
    mini < 8 -> "Couvre-toi bien."
    else -> ""
}

fun ciel(code: Int) = when (code) {
    0 -> "ciel dégagé"
    1 -> "ciel plutôt dégagé"
    2 -> "quelques nuages"
    3 -> "ciel couvert"
    45, 48 -> "brouillard"
    in 51..57 -> "bruine"
    in 61..67 -> "pluie"
    in 71..77 -> "neige"
    in 80..82 -> "averses"
    85, 86 -> "averses de neige"
    in 95..99 -> "orage"
    else -> "temps variable"
}

private fun quand(m: Moment) = if (m == Moment.SOIR) "Demain" else "Aujourd'hui"

/** L'annonce sans IA : une formule et la meteo. */
fun annonceSimple(m: Moment, prenom: String, meteo: Meteo?, lieu: String): String = listOf(
    if (prenom.isEmpty()) m.simple.replace("%s, ", "").replace(" %s", "").replace("%s est arrivé ! ", "").replaceFirstChar { it.uppercase() } else m.simple.format(prenom),
    meteo?.let { "${quand(m)} à $lieu, ${it.ciel}, de ${it.mini} à ${it.maxi} degrés. ${it.conseil}".trim() }.orEmpty()
).filter { it.isNotEmpty() }.joinToString(" ")

fun consigneAnnonce(m: Moment, prenom: String, meteo: Meteo?, lieu: String, plus: String, max: Int): String = buildString {
    append("Tu es la voix d'un lapin connecté Nabaztag. Consigne : ${m.consigne.format(prenom.ifEmpty { "la famille" })}. Ton : chaleureux et un peu espiègle.\n")
    if (plus.isNotBlank()) append("Consigne en plus : ${plus.trim()}\n")
    if (meteo != null) append(
        "Météo (${quand(m).lowercase()}, $lieu) : ${meteo.ciel}, ${meteo.mini} à ${meteo.maxi} degrés, pluie ${meteo.pluie} %. " +
            "Conseil à donner tel quel s'il existe : ${meteo.conseil.ifEmpty { "aucun" }}\n"
    )
    append("N'invente aucun fait. Ecris uniquement le texte à prononcer, en français, trois phrases au plus, chacune de $max mots au plus, sans emoji, sans liste, sans guillemets.")
}

suspend fun rediger(m: Moment, avecMeteo: Boolean, plus: String, ia: Boolean): Reponse {
    if (avecMeteo && !Stockage.lieuChoisi) return Reponse(-1, "Choisis d'abord le lieu de la météo dans l'onglet Lapin")
    val meteo = if (avecMeteo) chercherMeteo(if (m == Moment.SOIR) 1 else 0) ?: return Reponse(-1, "Météo indisponible, réessaie") else null
    val lieu = Stockage.lieu.nom
    return if (ia) Redacteur.demander(consigneAnnonce(m, Stockage.prenom, meteo, lieu, plus, Stockage.maxMots))
    else Reponse(200, annonceSimple(m, Stockage.prenom, meteo, lieu))
}

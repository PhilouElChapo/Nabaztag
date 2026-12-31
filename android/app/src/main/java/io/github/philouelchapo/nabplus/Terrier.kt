package io.github.philouelchapo.nabplus

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Reponse du Terrier. code 0 : aucune reponse (reseau). */
data class Reponse(val code: Int, val corps: String) {
    val ok get() = code in 200..299
    val erreur: String
        get() = when (code) {
            0 -> "Pas de réponse : vérifie Internet"
            401, 403 -> "Jeton refusé : il faut un jeton avec droit d'écriture"
            409 -> "Le lapin dort : réveille-le d'abord"
            404 -> "Lapin inconnu sur ce compte"
            429 -> "Trop de demandes, réessaie dans un instant"
            503 -> "Lapin hors ligne"
            else -> "Erreur $code ${corps.take(120)}"
        }
}

data class Lapin(val mac: String, val nom: String, val enLigne: Boolean)

data class EtatLapin(val enLigne: Boolean, val endormi: Boolean, val volume: Int?, val erreur: String? = null)

/** Client de l'API du Terrier (https://terrier.cyberloutre.fr/api/docs), le serveur de Clara Vanacker. */
object Terrier {
    private const val BASE = "https://terrier.cyberloutre.fr/api"

    /** Etape en cours, montree par la barre d'info en bas de l'ecran. */
    val etape = MutableStateFlow<String?>(null)

    /** Faux Terrier des essais automatiques (methode, chemin, corps) ; toujours null dans l'appli. */
    internal var essai: ((String, String, JSONObject?) -> Reponse)? = null

    suspend fun appel(methode: String, chemin: String, corps: JSONObject? = null, attente: Int = 20_000): Reponse =
        withContext(Dispatchers.IO) {
            essai?.let { return@withContext it(methode, chemin, corps) }
            var c: HttpURLConnection? = null
            try {
                c = URL(BASE + chemin).openConnection() as HttpURLConnection
                c.requestMethod = methode
                c.connectTimeout = 10_000
                c.readTimeout = attente
                c.setRequestProperty("Authorization", "Bearer " + Stockage.jeton)
                c.setRequestProperty("Accept", "application/json")
                c.setRequestProperty("User-Agent", "NabaztagPlus/" + BuildConfig.VERSION_NAME)
                if (methode == "POST") {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write((corps ?: JSONObject()).toString().toByteArray()) }
                }
                val code = c.responseCode
                val flux = if (code < 400) c.inputStream else c.errorStream
                Reponse(code, flux?.bufferedReader()?.use { it.readText() }.orEmpty())
            } catch (e: Exception) {
                Reponse(0, e.toString())
            } finally {
                c?.disconnect()
            }
        }

    private fun lapin(suite: String) = "/rabbits/${Stockage.mac}$suite"

    /** Envoie une commande au lapin et la note au journal. */
    suspend fun commande(quoi: String, suite: String, corps: JSONObject = JSONObject(), attente: Int = 20_000): Reponse {
        etape.value = quoi
        val r = try { appel("POST", lapin(suite), corps, attente) } finally { etape.value = null }
        Stockage.noter(if (r.ok) quoi else "$quoi : ${r.erreur}", r.ok)
        return r
    }

    suspend fun lapins(): Pair<Reponse, List<Lapin>> {
        val r = appel("GET", "/rabbits")
        return r to if (r.ok) lireLapins(r.corps) else emptyList()
    }

    suspend fun etat(): EtatLapin {
        val r = appel("GET", lapin("/state"))
        if (!r.ok) return EtatLapin(false, false, null, r.erreur)
        val fiche = appel("GET", lapin(""))
        val endormi = if (fiche.ok) chercher(fiche.corps, "asleep") as? Boolean else null
        return EtatLapin(true, endormi ?: lireEndormi(r.corps), if (fiche.ok) (chercher(fiche.corps, "volume") as? Number)?.toInt() else null)
    }

    suspend fun dire(texte: String): Reponse {
        var r = Reponse(0, "")
        val phrases = decouper(texte, Stockage.maxMots)
        phrases.forEachIndexed { i, ph ->
            r = commande("Dit : $ph", "/speak", JSONObject().put("text", ph))
            if (!r.ok) return r
            if (i < phrases.lastIndex) {
                etape.value = "Le lapin parle (phrase ${i + 1} sur ${phrases.size})"
                try { delay((1500L + ph.length * 70L).coerceAtMost(12_000L)) } finally { etape.value = null }
            }
        }
        return r
    }

    /**
     * Rend la main des que le lapin se tait, quinze secondes au plus. Mesure sur un vrai lapin : il est « streaming » tant qu'il parle.
     * S'il n'a pas encore commence, on lui laisse deux secondes pour le faire.
     */
    suspend fun attendreSilence() {
        val depart = System.currentTimeMillis()
        var parle = false
        var echecs = 0
        while (System.currentTimeMillis() - depart < 15_000) {
            val r = appel("GET", lapin("/state"), attente = 5_000)
            if (!r.ok) { if (++echecs >= 3) return }                      // il repond parfois mal pendant qu'il parle : ce n'est pas un silence
            else if (chercher(r.corps, "resource") != "idle") parle = true
            else if (parle || System.currentTimeMillis() - depart > 2_000) return
            delay(150)
        }
    }

    suspend fun maintenant(quoi: String, nom: String) = commande(nom, "/now", JSONObject().put("what", quoi))
    suspend fun dormir(oui: Boolean) = commande(if (oui) "Dodo" else "Réveil", "/sleep", JSONObject().put("asleep", oui))
    suspend fun volume(v: Int) = commande("Volume $v %", "/volume", JSONObject().put("percent", v))

    suspend fun radio(s: Station) = commande(
        "Radio ${s.nom}", "/radio",
        if (s.cle.isNotEmpty()) JSONObject().put("station", s.cle) else JSONObject().put("url", s.url)
    )

    suspend fun arreterRadio() = commande("Arrêt de la radio", "/radio", JSONObject().put("stop", true))

    suspend fun stations(): List<Station> = appel("GET", "/radios").let { if (it.ok) lireStations(it.corps) else emptyList() }

    suspend fun jingles(): List<String> = appel("GET", "/jingles").let { if (it.ok) lireJingles(it.corps) else emptyList() }

    suspend fun jingle(cle: String) = commande("Musique : ${nomJingle(cle)}", "/jingle", JSONObject().put("name", cle))

    /** Une oreille declaree en panne garde la position connue du Terrier : aucun ordre ne la fait tourner. */
    suspend fun oreilles(gauche: Int, droite: Int): Reponse {
        var g = gauche
        var d = droite
        val pg = Stockage.oreilleGauche == EtatOreille.PANNE
        val pd = Stockage.oreilleDroite == EtatOreille.PANNE
        if (pg && pd) return refus("Les deux oreilles sont déclarées en panne")
        if (pg || pd) {
            val pos = appel("GET", lapin("")).let { if (it.ok) chercher(it.corps, "ears_pos") as? JSONObject else null }
                ?: return refus("Position de l'oreille en panne inconnue : mouvement annulé pour la protéger")
            if (pg) g = pos.optInt("left", -1)
            if (pd) d = pos.optInt("right", -1)
            if (g < 0 || d < 0) return refus("Position de l'oreille en panne inconnue : mouvement annulé pour la protéger")
        }
        return commande("Oreilles $g / $d", "/ears", JSONObject().put("left", g).put("right", d))
    }

    suspend fun taichi(): Reponse =
        if (Stockage.oreilleGauche == EtatOreille.PANNE || Stockage.oreilleDroite == EtatOreille.PANNE)
            refus("Tai-chi bloqué : il fait tourner l'oreille en panne")
        else commande("Tai-chi", "/taichi")

    suspend fun arreterTaichi() = commande("Arrêt du tai-chi", "/taichi", JSONObject().put("stop", true))

    private fun refus(pourquoi: String): Reponse {
        Stockage.noter(pourquoi, false)
        return Reponse(-1, pourquoi)
    }

    /** Couleur « #rrggbb » de chaque lumiere, par son nom dans l'API (top = le nez). */
    suspend fun lumieres(couleurs: Map<String, String>, secondes: Int) =
        commande("Lumières", "/leds", JSONObject().put("leds", JSONObject(couleurs)).put("seconds", secondes))

    /** Le meme ordre plusieurs fois de suite : autant d'eclats sur un lapin dont la respiration recouvre les lumieres. */
    suspend fun serie(couleurs: Map<String, String>, secondes: Int, fois: Int): Reponse {
        var r = Reponse(0, "")
        for (i in 1..fois) {
            r = lumieres(couleurs, secondes)
            if (!r.ok) return r
            if (i < fois) delay(400)
        }
        return r
    }

    /** Horaires au format « 22:15 ». */
    suspend fun nuit(active: Boolean, de: String = "", a: String = ""): Reponse {
        val j = JSONObject().put("night_enabled", active)
        if (active) j.put("night_from", de).put("night_to", a).put("night_mode", "sleep")
        return commande(if (active) "Nuit de $de à $a" else "Nuit désactivée", "/config", j)
    }

    suspend fun lieuMeteo(l: Lieu) = commande(
        "Météo du lapin : ${l.nom}", "/config",
        JSONObject().put("weather_place", l.nom).put("weather_lat", l.lat).put("weather_lon", l.lon)
    )

    /** Lit les horaires de nuit deja regles sur le Terrier. */
    suspend fun lireNuit(): Nuit? = appel("GET", lapin("")).let { if (it.ok) lireNuit(it.corps) else null }

    /** Requete libre : le chemin part de /rabbits/{mac} s'il ne commence pas par /api. */
    suspend fun libre(methode: String, chemin: String, corps: JSONObject?): Reponse {
        val c = "/" + chemin.trim().trimStart('/')
        etape.value = "$methode $c"
        val r = try { appel(methode, if (c.startsWith("/api/")) c.removePrefix("/api") else lapin(c), corps, 60_000) } finally { etape.value = null }
        Stockage.noter("$methode $c : ${r.code}", r.ok)
        return r
    }

    suspend fun respiration(couleur: String) = commande("Respiration : $couleur", "/breath", JSONObject().put("colour", couleur))
        .also { if (it.ok) Stockage.respiration = couleur }

    suspend fun danses(): Pair<Reponse, List<Danse>> =
        appel("GET", lapin("/choreographies")).let { it to if (it.ok) lireDanses(it.corps) else emptyList() }

    /** Une oreille declaree en panne est retiree des pas ; sans connaitre les pas, la danse est refusee. */
    suspend fun danser(d: Danse): Reponse {
        val pannes = setOfNotNull(
            "left".takeIf { Stockage.oreilleGauche == EtatOreille.PANNE },
            "right".takeIf { Stockage.oreilleDroite == EtatOreille.PANNE }
        )
        val corps = when {
            d.pas != null -> JSONObject().put("tempo_ms", d.tempo).put("steps", JSONArray(sansOreilles(d.pas, pannes)))
            pannes.isEmpty() -> JSONObject().put("name", d.nom)
            else -> return refus("« ${d.nom} » bloquée : elle peut faire tourner l'oreille en panne")
        }
        return commande("Danse ${d.nom}", "/choreography", corps)
    }

    suspend fun eteindreVentre() = commande("Lumières éteintes", "/belly/clear")

    suspend fun gestes(): Map<String, Geste>? = appel("GET", lapin("/button")).let { if (it.ok) lireGestes(it.corps) else null }

    /** type vide : le geste ne fait plus rien. */
    suspend fun reglerGeste(geste: String, g: Geste): Reponse {
        val nom = "${GESTES[geste]} : ${nomGeste(g)}"
        if (g.type.isEmpty()) return appel("DELETE", lapin("/button/$geste")).also { Stockage.noter(if (it.ok) nom else "$nom : ${it.erreur}", it.ok) }
        val j = JSONObject().put("gesture", geste).put("type", g.type)
        if (g.station.isNotEmpty()) j.put("station", g.station)
        return commande(nom, "/button", j)
    }

    /** L'IA reglee sur le Terrier repond-elle quand on parle au lapin ? null : inconnu. */
    suspend fun iaTerrier(): Boolean? = appel("GET", lapin("")).let { r ->
        if (r.ok) try { JSONObject(r.corps).optJSONObject("config")?.opt("llm_enabled") as? Boolean } catch (e: Exception) { null } else null
    }

    suspend fun reglerIaTerrier(oui: Boolean) =
        commande(if (oui) "IA du Terrier activée" else "IA du Terrier désactivée", "/config", JSONObject().put("llm_enabled", oui))

    /** Fait ecouter le lapin par son micro. La reponse brute sert a savoir si le Terrier rend la phrase entendue. */
    suspend fun ecouter(secondes: Int) = commande("Parle maintenant : le lapin écoute", "/listen", JSONObject().put("seconds", secondes), 60_000)
}

data class Geste(val type: String, val station: String = "")

/** Gestes sur la tete du lapin, dans l'ordre d'affichage. */
val GESTES = linkedMapOf(
    "click" to "Un appui", "double_click" to "Deux appuis", "long_click" to "Appui long", "double_long_click" to "Deux appuis longs"
)

/** Actions proposees ; les autres types du Terrier restent affiches tels quels s'ils y sont deja regles. */
val ACTIONS_TETE = linkedMapOf(
    "listen" to "M'écouter et répondre", "weather" to "Météo", "joke" to "Blague", "story" to "Histoire", "briefing" to "Point du jour",
    "agenda" to "Agenda", "ephemeris" to "Fête du jour", "transport" to "Transports", "home_summary" to "Résumé de la maison"
)

fun nomGeste(g: Geste?): String = when (g?.type) {
    null, "" -> "rien"
    "radio" -> "Radio " + (Stockage.toutesRadios.firstOrNull { it.cle == g.station }?.nom ?: g.station)
    "webhook" -> "Adresse web (webhook)"
    "say" -> "Dire une phrase"
    else -> ACTIONS_TETE[g.type] ?: g.type
}

fun lireGestes(s: String): Map<String, Geste> {
    val o = chercher(s, "button_actions") as? JSONObject ?: return emptyMap()
    return o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { k to Geste(it.optString("type"), it.optString("station")) } }.toMap()
}

/** Une choregraphie : ses pas en JSON (at, led + colour ou ear + position), null s'ils sont inconnus. */
data class Danse(val nom: String, val pas: String?, val tempo: Int = 100)

fun sansOreilles(pas: String, pannes: Set<String>): String {
    val a = JSONArray(pas)
    return JSONArray((0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("ear") !in pannes }).toString()
}

data class Nuit(val active: Boolean, val de: String, val a: String)

fun lireNuit(s: String): Nuit? {
    val o = try { JSONObject(s).optJSONObject("config") } catch (e: Exception) { null } ?: return null
    if (!o.has("night_enabled")) return null
    return Nuit(o.optBoolean("night_enabled"), heure(o.optString("night_from")) ?: "22:00", heure(o.optString("night_to")) ?: "07:00")
}

/** « 7:5 », « 07h05 » ou « 07:05:00 » deviennent « 07:05 » ; null si ce n'est pas une heure. */
fun heure(s: String): String? {
    val m = Regex("^(\\d{1,2})[:h](\\d{1,2})").find(s.trim()) ?: return null
    val (h, mn) = m.destructured
    return if (h.toInt() < 24 && mn.toInt() < 60) "%02d:%02d".format(h.toInt(), mn.toInt()) else null
}

/** Danses fournies avec l'appli. */
val DANSES: List<Danse> by lazy {
    val arc = listOf("#ff1a1a", "#ff7f00", "#ffd400", "#00c853", "#2979ff", "#7b3fe4")
    val lampes = listOf("bottom", "left", "middle", "right", "top")
    fun led(at: Int, l: String, c: String) = JSONObject().put("at", at).put("led", l).put("colour", c)
    fun oreille(at: Int, o: String, pos: Int) = JSONObject().put("at", at).put("ear", o).put("position", pos)
    fun danse(nom: String, tempo: Int, pas: List<JSONObject>) = Danse(nom, JSONArray(pas).toString(), tempo)
    val fin = { at: Int -> lampes.map { led(at, it, "#000000") } }
    val tour = (0 until 12).flatMap { t -> lampes.mapIndexed { i, l -> led(t * 3, l, arc[(t + i) % 6]) } }
    listOf(
        danse("Arc-en-ciel", 120, tour + fin(38)),
        danse("Bienvenue", 120, tour + listOf(
            oreille(0, "left", 10), oreille(0, "right", 10), oreille(8, "left", 0), oreille(8, "right", 0),
            oreille(16, "left", 10), oreille(22, "left", 0), oreille(22, "right", 10), oreille(30, "right", 0)
        ) + fin(38)),
        danse("Vague", 100, (0 until 8).flatMap { t ->
            listOf("left", "middle", "right").flatMapIndexed { i, l -> listOf(led(t * 6 + i * 2, l, "#00b8d4"), led(t * 6 + i * 2 + 2, l, "#000000")) }
        }),
    )
}

// ---- lecture des reponses (fonctions pures, testees dans TestsLecture) ----

fun lireLapins(s: String): List<Lapin> = objets(s, "rabbits").mapNotNull { o ->
    val m = o.optString("mac").ifEmpty { o.optString("serial") }
    if (m.isEmpty()) null else Lapin(m, o.optString("name").ifEmpty { m }, o.optBoolean("online"))
}

fun lireStations(s: String): List<Station> = objets(s, "radios").mapNotNull { o ->
    val k = o.optString("key").ifEmpty { o.optString("id") }
    if (k.isEmpty()) null else Station(o.optString("name").ifEmpty { k }, cle = k)
}.let(::classer)

/** Le Terrier rend {choreographies: […], steps: {nom: […]}} ; les noms seuls ou en objets sont acceptes. */
/** Liste de noms ; les caracteres inattendus sont ecartes. */
fun lireJingles(s: String): List<String> = try {
    JSONArray(s).let { a -> (0 until a.length()).map { a.optString(it) } }.filter { Regex("[A-Za-z0-9_]{1,40}").matches(it) }
} catch (e: Exception) {
    emptyList()
}

fun lireDanses(s: String): List<Danse> {
    val o = try { JSONObject(s) } catch (e: Exception) { return emptyList() }
    val pas = o.optJSONObject("steps")
    val l = o.optJSONArray("choreographies") ?: JSONArray()
    return (0 until l.length()).mapNotNull { i ->
        val x = l.optJSONObject(i)
        val nom = x?.optString("name") ?: l.optString(i)
        if (nom.isEmpty()) null else Danse(nom, (x?.optJSONArray("steps") ?: pas?.optJSONArray(nom))?.toString())
    }.sortedBy { it.nom.lowercase() }
}

/** Ce que le lapin a entendu et repondu, en clair. */
fun lireEcoute(r: Reponse): String {
    if (!r.ok) return when {
        r.corps.contains("api key", true) ->
            "Le Terrier a bien enregistré ta voix, mais sa clef de reconnaissance vocale est refusée. Elle se corrige sur le site du Terrier, dans les réglages d'écoute du lapin, pas dans cette appli."
        r.code == -1 -> r.corps
        else -> r.erreur
    }
    val o = try { JSONObject(r.corps) } catch (e: Exception) { return r.corps }
    val entendu = o.optString("heard")
    if (entendu.isEmpty()) return if (o.optString("reason") == "silence") "Le lapin n'a rien entendu : parle plus près, juste après les éclats rouges." else r.corps
    return "Entendu : $entendu" + o.optString("answer").let { if (it.isEmpty()) "" else "\nRéponse : $it" }
}

/** Les seules couleurs du ventre et de la respiration (nom de l'API, nom affiche, teinte). */
val COULEURS_VENTRE = listOf(
    Triple("red", "Rouge", 0xFFFF1A1A), Triple("yellow", "Jaune", 0xFFFFD400), Triple("green", "Vert", 0xFF00C853),
    Triple("cyan", "Cyan", 0xFF00B8D4), Triple("blue", "Bleu", 0xFF2979FF), Triple("violet", "Violet", 0xFF7B3FE4), Triple("white", "Blanc", 0xFFFFFFFF)
)

private fun objets(s: String, cle: String): List<JSONObject> = try {
    val t = s.trim()
    val a: JSONArray? = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).let { it.optJSONArray(cle) ?: it.optJSONArray("result") }
    if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
} catch (e: Exception) {
    emptyList()
}

fun lireEndormi(s: String): Boolean = chercher(s, "gSleepState")?.toString().let { it != null && it != "0" && it != "false" }

/** Cherche une valeur par son nom, a n'importe quelle profondeur. */
fun chercher(s: String, cle: String): Any? {
    fun va(o: Any?): Any? {
        when (o) {
            is JSONObject -> {
                if (o.has(cle) && !o.isNull(cle)) return o.get(cle)
                for (k in o.keys()) va(o.opt(k))?.let { return it }
            }
            is JSONArray -> for (i in 0 until o.length()) va(o.opt(i))?.let { return it }
        }
        return null
    }
    return try {
        va(if (s.trim().startsWith("[")) JSONArray(s) else JSONObject(s))
    } catch (e: Exception) {
        null
    }
}

/** Phrases courtes : les textes longs se coupaient pendant la lecture. */
fun decouper(texte: String, max: Int = 25): List<String> =
    texte.trim().replace(Regex("\\s+"), " ").split(Regex("(?<=[.!?…])\\s+"))
        .flatMap { it.split(" ").chunked(max).map { m -> m.joinToString(" ") } }
        .filter { it.isNotBlank() }

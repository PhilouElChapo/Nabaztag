package io.github.philouelchapo.nabplus

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Ce que l'IA a le droit de demander. cible : numero d'un appareil dans le catalogue, code d'une radio, couleur… */
data class Action(val type: String, val cible: String = "", val valeur: Int = -1, val ordre: Ordre? = null, val mode: String = "")

/** attend : le lapin a pose une question et doit reecouter. */
data class Plan(val dire: String, val actions: List<Action>, val refuses: Int, val attend: Boolean = false)

/** Code d'une radio pour l'IA : sa clef du Terrier, ou son nom si elle est reglee par adresse. */
val Station.code: String get() = cle.ifEmpty { nom }

data class Catalogue(val radios: List<Station>, val danses: List<String>, val appareils: List<Fiche>, val capteurs: List<Fiche> = emptyList())

private val INFOS = mapOf(
    "weather" to "météo", "joke" to "blague", "story" to "histoire", "news" to "actualités", "horoscope" to "horoscope",
    "time" to "heure", "compliment" to "compliment", "nameday" to "fête du jour"
)

private fun ligne(i: Int, f: Fiche): String {
    val ordres = f.ordresVoix.joinToString("|") { o ->
        if (f.volet && !f.bouton && o == Ordre.ALLUMER) if (f.inverse) "on=fermer" else "on=ouvrir"
        else if (f.volet && !f.bouton && o == Ordre.ETEINDRE) if (f.inverse) "off=ouvrir" else "off=fermer"
        else if (o == Ordre.MODE) "mode parmi " + f.modes.joinToString(",") { "$it=${nomMode(it, f.modes)}" }
        else if (o == Ordre.TEMPERATURE) f.bornes[o]!!.let { b -> var d = 1; repeat(b.third) { d *= 10 }; "temp de ${b.first / d} à ${b.second / d}" }
        else o.cle
    }
    return "$i = « ${f.dire} » [$ordres]"
}

fun consignePlan(c: Catalogue, mesures: Map<String, Map<String, String>> = emptyMap()): String = buildString {
    val couleurs = COULEURS_VENTRE.joinToString("|") { it.first }
    append("Tu peux aussi agir, uniquement avec ces actions :\n")
    append("""{"type":"volume","valeur":0 à 100}, {"type":"dodo"}, {"type":"reveil"}, {"type":"radio_stop"}, {"type":"eteindre_lumieres"},""")
    append("""{"type":"lumieres","cible":"#rrggbb"} pour les lumières du lapin lui-même,""")
    append("""{"type":"veilleuse","cible":"$couleurs|off"}, {"type":"respiration","cible":"$couleurs"} pour sa lumière au repos,""")
    append("""{"type":"info","cible":"${INFOS.entries.joinToString("|") { it.key }}"} (${INFOS.values.joinToString()}),""")
    append("""{"type":"danse","cible":"${c.danses.joinToString("|")}"}""")
    if (c.radios.isNotEmpty()) append(""", {"type":"radio","cible":"code"}. Codes des radios : ${c.radios.joinToString { it.code + "=" + it.nom }}""")
    append("\n")
    if (c.appareils.isNotEmpty()) {
        append("""Appareils de la maison : {"type":"appareil","cible":"numéro","ordre":"on|off|dim|up|down|stop|mode|temp","valeur":nombre pour dim (0 à 100) et temp,"mode":"code pour mode"}.""")
        append("\nEntre « », ce que la personne dit pour chacun ; elle peut le dire autrement (« lumière salon », « la lampe du salon »).\n")
        append(c.appareils.mapIndexed { i, f -> ligne(i + 1, f) }.joinToString("\n") + "\n")
        append("Quand le nom dit correspond exactement à un appareil, prends celui-là seul, même si d'autres noms commencent pareil. ")
        append("Pour « tous les… », fais une action par appareil concerné. Choisir un mode allume aussi l'appareil : n'ajoute pas « on ». ")
        append("Si le nom contient déjà un verbe, comme « allume séjour », utilise « on » pour obtenir ce qu'il dit.\n")
    } else append("Aucun appareil de la maison n'est réglé : dis-le si on t'en demande un.\n")
    if (c.capteurs.isNotEmpty()) append("Capteurs, lus à l'instant : " + c.capteurs.joinToString("; ") { f ->
        "« ${f.dire} » " + (mesures[f.cle]?.entries?.joinToString(", ") { it.key.lowercase() + " " + it.value } ?: "valeur non lue")
    } + "\n")
    append("Si plusieurs appareils peuvent convenir, n'agis pas et demande lequel. N'agis que si on te le demande clairement. Une réponse courte à ta question précédente, comme « RTL », est une demande claire. N'annonce jamais une action sans la mettre dans « actions ». ")
    append("""Réponds uniquement par ce JSON : {"dire":"ce que le lapin dit","attend":true ou false,"actions":[…]}. """)
    append("« attend » vaut true seulement si tu poses une question dont il te faut la réponse : le lapin réécoutera aussitôt. Sinon false, et ne finis pas par une question de politesse. ")
    append("Si une action échoue, l'appli le dira elle-même : écris « dire » comme si elle réussissait, en une phrase courte.")
}

/** Ne garde que les actions du catalogue : l'IA ne peut rien inventer. Une reponse sans JSON est seulement dite. */
fun lirePlan(s: String, c: Catalogue): Plan {
    val o = try { JSONObject(s.substring(s.indexOf('{'), s.lastIndexOf('}') + 1)) } catch (e: Exception) { return Plan(s.trim(), emptyList(), 0) }
    val a = o.optJSONArray("actions") ?: JSONArray()
    val lues = (0 until a.length()).map { a.optJSONObject(it)?.let { x -> lireAction(x, c) } }
    val bonnes = lues.filterNotNull().take(30)
    val dire = o.optString("dire").trim()
    return Plan(dire, bonnes, lues.size - bonnes.size, o.optBoolean("attend", dire.endsWith("?")))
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
        "respiration" -> COULEURS_VENTRE.any { it.first == cible }
        "info" -> cible in INFOS
        "danse" -> cible in c.danses
        "radio" -> c.radios.any { it.code == cible }
        "appareil" -> {
            val ordre = Ordre.entries.firstOrNull { it.cle == x.optString("ordre") } ?: return null
            val f = c.appareils.getOrNull((cible.toIntOrNull() ?: return null) - 1) ?: return null
            val mode = x.optString("mode")
            val juste = ordre in f.ordresVoix && when (ordre) {
                Ordre.VARIER -> valeur in 0..100
                Ordre.MODE -> mode in f.modes
                Ordre.TEMPERATURE -> proprietes(f, ordre, valeur, "") != null
                else -> true
            }
            return if (juste) Action(type, cible, valeur, ordre, if (ordre == Ordre.MODE) mode else "") else null
        }
        else -> false
    }
    return if (ok) Action(type, cible, valeur) else null
}

/** Execute une demande : la maison d'abord, puis le lapin parle, puis ce qui le ferait taire (radio, danse, dodo). */
object Executeur {
    private val APRES = setOf("radio", "danse", "dodo", "info")
    private const val ANNULE = "Ordre annulé"

    fun catalogue(): Catalogue {
        val f = Stockage.fiches.filter { it.source.extension.active && it.entendue }
        return Catalogue(
            (Stockage.favoris + Stockage.toutesRadios).distinctBy { it.code }.take(150), DANSES.map { it.nom },
            f.filter { it.ordresVoix.isNotEmpty() }, f.filter { it.mesures.isNotEmpty() }
        )
    }

    /** Rend ce qui s'est passe, en clair. */
    suspend fun jouer(c: Context, plan: Plan, cat: Catalogue): String {
        val rates = mutableListOf<String>()
        var confirme = false
        suspend fun une(a: Action) {
            val r = executer(c, a, cat, confirme)
            if (!r.ok) rates += if (r.code == -1) r.corps else r.erreur
        }
        val (apres, avant) = plan.actions.partition { it.type in APRES }
        // une seule question pour toute la demande : « tous les radiateurs » n'en pose pas douze
        val sensibles = avant.filter { aConfirmer(it, cat) }
        if (sensibles.isNotEmpty()) {
            Terrier.dire("Confirme sur ton téléphone.")
            confirme = Confirmation.demander(c, sensibles.joinToString("\n") { intitule(it, cat) })
        }
        avant.forEach { une(it) }
        val phrase = when {
            rates.isNotEmpty() && rates.all { it == ANNULE } -> "D'accord, je ne fais rien."
            rates.isNotEmpty() -> "Je n'ai pas réussi. " + rates.first { it != ANNULE }
            plan.refuses > 0 && plan.actions.isEmpty() -> "Je ne peux pas faire ça."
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
        if (rates.size > dejaRates) {
            compte += "\nEchec : " + rates.drop(dejaRates).joinToString()
            Terrier.dire("Finalement, ça n'a pas marché. " + rates[dejaRates])
        }
        val faites = plan.actions.size - rates.size
        return (compte + if (plan.actions.isEmpty()) "" else "\nActions réussies : $faites sur ${plan.actions.size}").trim()
    }

    private fun fiche(a: Action, cat: Catalogue) = cat.appareils[a.cible.toInt() - 1]

    fun aConfirmer(a: Action, cat: Catalogue) = a.type == "appareil" && (Stockage.toujoursConfirmer || fiche(a, cat).confirmer)

    private fun intitule(a: Action, cat: Catalogue): String = fiche(a, cat).let { f ->
        f.nom + " : " + when (a.ordre) {
            Ordre.MODE -> nomMode(a.mode, f.modes)
            Ordre.VARIER -> "${a.valeur} %"
            Ordre.TEMPERATURE -> "${a.valeur} degrés"
            else -> {
                val ferme = (a.ordre == Ordre.ETEINDRE) != f.inverse
                if (f.volet && !f.bouton) (if (ferme) "fermer" else "ouvrir") else if (f.bouton) f.dire else a.ordre!!.texte.lowercase()
            }
        }
    }

    /** confirme : l'utilisateur vient de dire oui. Sans cela, un ordre a confirmer ne part jamais, d'ou qu'il vienne. */
    suspend fun executer(c: Context, a: Action, cat: Catalogue, confirme: Boolean = false): Reponse = when (a.type) {
        "volume" -> Terrier.volume(a.valeur)
        "dodo" -> Terrier.dormir(true)
        "reveil" -> Terrier.dormir(false)
        "radio_stop" -> { ArretRadio.dans(c, 0); Terrier.arreterRadio() }
        "eteindre_lumieres" -> Terrier.eteindreVentre()
        "lumieres" -> Terrier.lumieres(listOf("top", "left", "middle", "right", "bottom").associateWith { a.cible }, 600)
        "veilleuse" -> Terrier.veilleuse(a.cible != "off", a.cible, 3)
        "respiration" -> Terrier.respiration(a.cible)
        "info" -> Terrier.maintenant(a.cible, INFOS.getValue(a.cible))
        "danse" -> Terrier.danser(DANSES.first { it.nom == a.cible })
        "radio" -> cat.radios.first { it.code == a.cible }.let { s -> Terrier.radio(s).also { if (it.ok) ArretRadio.dans(c, Stockage.dureeRadio) } }
        "appareil" -> if (aConfirmer(a, cat) && !confirme) Reponse(-1, ANNULE) else Maison.commander(fiche(a, cat), a.ordre!!, a.valeur, a.mode)
        else -> Reponse(-1, "Action inconnue")
    }

    /** Ordres de Tasker : « faire » et « valeur ». null si l'ordre n'existe pas. */
    fun lireTasker(faire: String, valeur: String, cat: Catalogue): Action? {
        val v = valeur.trim()
        val couleur = COULEURS_VENTRE.firstOrNull { it.first.equals(v, true) || it.second.equals(v, true) }
        return when (faire.trim().lowercase()) {
            "respiration" -> couleur?.let { Action("respiration", it.first) }
            "veilleuse" -> if (v.lowercase() in setOf("non", "off", "")) Action("veilleuse", "off") else couleur?.let { Action("veilleuse", it.first) }
            "lumieres" -> if (v.lowercase() in setOf("non", "off", "")) Action("eteindre_lumieres") else
                (couleur?.let { "#%06x".format(it.third and 0xFFFFFF) } ?: v.takeIf { Regex("#[0-9a-fA-F]{6}").matches(it) })?.let { Action("lumieres", it) }
            "volume" -> v.toIntOrNull()?.takeIf { it in 0..100 }?.let { Action("volume", valeur = it) }
            "dodo" -> Action("dodo")
            "reveil" -> Action("reveil")
            "radio" -> if (v.lowercase() in setOf("non", "off", "stop", "")) Action("radio_stop") else cat.radios.firstOrNull { it.nom.equals(v, true) || it.code.equals(v, true) }?.let { Action("radio", it.code) }
            "danse" -> cat.danses.firstOrNull { it.equals(v, true) }?.let { Action("danse", it) }
            else -> null
        }
    }
}

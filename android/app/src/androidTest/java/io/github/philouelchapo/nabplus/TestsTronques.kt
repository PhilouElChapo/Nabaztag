package io.github.philouelchapo.nabplus

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regle PhilFactory « rien de coupe », reprise de PhilPDF : chaque ecran sur un petit telephone (320 x 600 dp, police
 * +30 %) puis a l'horizontale (650 x 320 dp). Signale un texte coupe, un mot coupe en deux, des points de suspension, un
 * bouton hors de l'ecran, sous la barre d'Android, trop petit pour le doigt (moins de 48 dp) ou qui en chevauche un autre.
 */
@RunWith(AndroidJUnit4::class)
class TestsTronques {
    @get:Rule val regle = createEmptyComposeRule()

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val problemes = linkedMapOf<String, MutableList<String>>()
    private var verifies = 0

    private class Cadre(val nom: String, val px: String, val police: String)
    private val cadres = listOf(Cadre("petit téléphone, police +30 %", "640x1200", "1.3"), Cadre("paysage", "1300x640", "1.0"))

    private var ecran by mutableStateOf<(@Composable () -> Unit)?>(null)
    private var version by mutableIntStateOf(0)
    private var activite: android.app.Activity? = null

    private fun shell(cmd: String) {
        instr.uiAutomation.executeShellCommand(cmd).use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }

    @After fun remettre() { shell("wm size reset"); shell("wm density reset"); shell("settings put system font_scale 1.0") }

    private fun racine(n: SemanticsNode): SemanticsNode { var r = n; while (r.parent != null) r = r.parent!!; return r }

    private fun defile(n: SemanticsNode): Boolean {
        var p: SemanticsNode? = n
        while (p != null) {
            if (p.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null || p.config.getOrNull(SemanticsProperties.CollectionInfo) != null) return true
            p = p.parent
        }
        return false
    }

    private fun etiquette(n: SemanticsNode): String {
        val t = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        val d = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        return (t?.takeIf { it.isNotBlank() } ?: d ?: "").trim()
    }

    private fun dedans(a: SemanticsNode, b: SemanticsNode): Boolean {
        var p = b.parent
        while (p != null) { if (p.id == a.id) return true; p = p.parent }
        return false
    }

    private fun verifier(nom: String) {
        val out = mutableListOf<String>()
        val textes = regle.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        if (textes.isEmpty()) out += "rien d'affiché"
        for (n in textes) {
            if (n.config.getOrNull(SemanticsProperties.EditableText) != null) continue
            val l = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(l)
            val r = l.firstOrNull() ?: continue
            val t = r.layoutInput.text.text
            val w = n.size.width
            val h = n.size.height
            if (t.isBlank() || w == 0 || h == 0) continue
            verifies++
            val court = t.replace('\n', ' ').take(60)
            var large = 0f
            for (i in 0 until r.lineCount) large = maxOf(large, r.getLineRight(i) - r.getLineLeft(i))
            if (large > w + 2) out += "« $court » coupé à droite : ${large.toInt()} px pour $w px"
            if (r.getLineBottom(r.lineCount - 1) > h + 2) out += "« $court » coupé en bas"
            for (i in 0 until r.lineCount - 1) {
                val e = r.getLineEnd(i)
                if (e in 1 until t.length && t[e - 1].isLetterOrDigit() && t[e].isLetterOrDigit()) { out += "mot coupé en deux dans « $court »"; break }
            }
            if (r.isLineEllipsized(r.lineCount - 1)) out += "« $court » se termine par des points de suspension"
        }
        var basUtile = Float.MAX_VALUE
        var dp = 2f
        instr.runOnMainSync {
            val v = activite?.window?.decorView
            val ins = v?.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.navigationBars())
            if (v != null && ins != null && v.height > 0) basUtile = (v.height - ins.bottom).toFloat()
            dp = activite?.resources?.displayMetrics?.density ?: 2f
        }
        val boutons = regle.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes(atLeastOneRootRequired = false)
        for (n in boutons) {
            val fen: Rect = racine(n).boundsInWindow
            val b = n.boundsInWindow
            if (b.width <= 0f || fen.width <= 0f) continue
            val e = etiquette(n).take(50)
            if (b.right > fen.right + 2 || b.left < fen.left - 2) out += "bouton « $e » hors de l'écran sur le côté"
            if (!defile(n)) {
                if (b.bottom > fen.bottom + 2 || b.top < fen.top - 2) out += "bouton « $e » hors de l'écran sans défilement"
                else if (b.bottom > basUtile + 2) out += "bouton « $e » sous la barre d'Android"
            }
            val doigt = n.touchBoundsInRoot
            val visible = b.height >= n.size.height - 1 && b.width >= n.size.width - 1
            if (visible && (doigt.width < 48 * dp - 2 || doigt.height < 48 * dp - 2))
                out += "bouton « $e » trop petit : ${(doigt.width / dp).toInt()} × ${(doigt.height / dp).toInt()} dp"
            if (e.isEmpty() && n.config.getOrNull(SemanticsProperties.EditableText) == null &&
                n.children.none { etiquette(it).isNotEmpty() } && n.config.getOrNull(SemanticsProperties.ToggleableState) == null) out += "bouton sans nom"
        }
        for (i in boutons.indices) for (j in i + 1 until boutons.size) {
            val a = boutons[i]
            val b = boutons[j]
            if (racine(a).id != racine(b).id || dedans(a, b) || dedans(b, a) || defile(a) != defile(b)) continue
            val c = a.boundsInRoot.intersect(b.boundsInRoot)
            if (c.width > 2 && c.height > 2) out += "« ${etiquette(a).take(30)} » et « ${etiquette(b).take(30)} » se chevauchent"
        }
        if (out.isNotEmpty()) problemes.getOrPut(nom) { mutableListOf() } += out.distinct()
    }

    private fun attendre() = repeat(4) { Thread.sleep(150); regle.mainClock.advanceTimeBy(400); regle.waitForIdle() }

    private fun montrer(nom: String, contenu: @Composable () -> Unit) {
        ecran = contenu; version++
        attendre()
        verifier(nom)
        // quelques ecrans gardes en image : un essai vert ne dit pas si c'est beau
        val image = listOf("Maison", "Fiche d'un radiateur", "Fiche d'un volet", "Confirmation", "Notifications", "Arrivées", "Musique", "Home Assistant", "Autre", "Appareil par adresse", "Carte du lieu").indexOfFirst { nom.startsWith("$it (") }
        val cadre = if ("paysage" in nom) "p" else "t"
        val teinte = if ("sombre" in nom) "s" else "c"
        if (image == 10) Thread.sleep(6000)           // le temps de recevoir le fond de carte
        if (image >= 0) shell("screencap -p /sdcard/nab_$image$cadre$teinte.png")
        // le bas des ecrans qui defilent
        val d = regle.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).fetchSemanticsNodes(atLeastOneRootRequired = false)
        if (d.isNotEmpty()) repeat(3) {
            instr.runOnMainSync { d.first().config[SemanticsActions.ScrollBy].action?.invoke(0f, 900f) }
            attendre(); verifier("$nom, plus bas")
        }
    }

    @Composable
    private fun Avec(etat: EtatLapin?, maj: Boolean = false, contenu: @Composable (Pilote) -> Unit) {
        val portee = rememberCoroutineScope()
        val p = remember {
            Pilote(portee, SnackbarHostState()).apply {
                this.etat = etat
                if (maj) nouvelle = NouvelleVersion("12.10.15", "", 1, "- Une première nouveauté expliquée en une phrase assez longue.\n- Une autre.")
                journal = List(12) { Entree(1_700_000_000_000 + it, "Radio France Musique : lapin hors ligne, essai numéro $it", it % 2 == 0) }
            }
        }
        contenu(p)
    }

    @Test fun rienDeCoupe() {
        Stockage.ouvrir(instr.targetContext)
        val stations = List(30) { Station("Une station de radio au nom plutôt long $it", "s$it") }
        Stockage.notifDemandes = 2               // sinon la question d'Android recouvre les ecrans a mesurer
        Extension.entries.forEach { it.active = true }
        val radiateur = Fiche(Source.TUYA, "1", "Radiateur chambre bleue", listOf(Ordre.ALLUMER, Ordre.ETEINDRE, Ordre.MODE, Ordre.TEMPERATURE), modes = listOf("hot", "eco", "cold", "comfortable1", "comfortable2", "auto"), dire = "radiateur chambre bleue")
        val volet = Fiche(Source.TELLDUS, "2", "Volet séjour", listOf(Ordre.ALLUMER, Ordre.ETEINDRE), dire = "volet séjour", enregistree = true, confirmer = true)
        val capteur = Fiche(Source.TUYA, "3", "Maison de campagne extérieur", mesures = listOf(Mesurable("temp_current", "Température", 1, " °C"), Mesurable("humidity_value", "Humidité", 0, " %")), dire = "température extérieur")
        Stockage.fiches = listOf(radiateur, volet, capteur, Fiche(Source.TELLDUS, "4", "Z Alarme désactivée condition", listOf(Ordre.ALLUMER)))
        Capteurs.valeurs.value = mapOf(capteur.cle to mapOf("Température" to "10,7 °C", "Humidité" to "63 %", "Pile" to "bonne"))
        Stockage.endroits = ENDROITS.map { it.copy(position = Stockage.chiffrerPosition(48.85, 2.35), precision = 12, actif = true, jingle = "interf_nomessavant") }
        Stockage.adresseHome = "http://maison.exemple.fr:8123"
        Stockage.autres = listOf(Autre("a1", "Fontaine du jardin", "http://192.168.1.20/on", "https://exemple.fr/off", "jeton"))
        Stockage.adresseOptimus = "https://service.exemple.dev/abcdefghijklmnop1234"
        Stockage.toutesRadios = stations          // la liste est mesuree dans sa page, comme dans l'appli
        val rien: (Apparence) -> Unit = {}
        val ecrans = listOf<Pair<String, @Composable () -> Unit>>(
            "Accueil, éveillé, mise à jour" to { Avec(EtatLapin(true, false, 100), true) { EcranAccueil(it) } },
            "Accueil, endormi" to { Avec(EtatLapin(true, true, 5)) { EcranAccueil(it) } },
            "Accueil, erreur" to { Avec(EtatLapin(false, false, null, "Jeton refusé : il faut un jeton avec droit d'écriture")) { EcranAccueil(it) } },
            "Radio" to { Avec(EtatLapin(true, false, 75)) { EcranRadio(it) } },
            "Ajouter un flux" to { AjoutStation({}) {} },
            "Fenêtre de mise à jour" to { Avec(null, true) { p -> FenetreMaj(p, p.nouvelle!!) {} } },
            "Fenêtre de mise à jour, téléchargement" to { Avec(null, true) { p -> p.progres = .42f; p.messageMaj = "Mise à jour impossible : téléchargement incomplet"; FenetreMaj(p, p.nouvelle!!) {} } },
            "Maison" to { Avec(null) { EcranMaison(it) } },
            "Fiche d'un radiateur" to { Avec(null) { FicheOuverte(it, radiateur, listOf(radiateur, volet.copy(dire = radiateur.dire)), {}) {} } },
            "Fiche d'un volet" to { Avec(null) { FicheOuverte(it, volet, listOf(volet), {}) {} } },
            "Confirmation" to { FenetreConfirmation((1..12).joinToString("\n") { "Radiateur chambre $it : hors gel" }) {} },
            "Choix d'un geste" to { ChoixGeste("Deux appuis longs", Geste("webhook"), stations.take(3), {}) {} },
            "Carte du lieu" to { PageCarte("Maison", 48.8584 to 2.2945, 200, {}, { _, _ -> }) },
            "Home Assistant" to { Avec(null) { p -> Page { ReglagesHome(p) } } },
            "Autre" to { Avec(null) { p -> Page { ReglagesAutre(p) } } },
            "Appareil par adresse" to { FicheAutre(Stockage.autres[0], true, {}, {}) {} },
            "Notifications" to { Avec(null) { p -> Page { ReglagesAvis(p) } } },
            "Arrivées" to { Avec(null) { p -> Page { ReglagesArrivees(p) } } },
            "Musique" to { ChoixMusique(listOf("Chimes1", "Glock4", "Vibra7", "1noteA4", "3notesE5A5C6", "interf_nomessavant", "end_interactive"), "Glock4", false, {}, {}) {} },
            "Corps" to { Avec(null) { EcranCorps(it) } },
            "Lapin" to { Avec(null, true) { EcranLapin(it, Apparence.AUTO, rien) } },
            "Barre d'info" to { Avec(null) { p -> p.progres = .42f; BarreInfo(p) } },
        )
        for (cadre in cadres) {
            shell("wm size ${cadre.px}"); shell("wm density 320"); shell("settings put system font_scale ${cadre.police}")
            Thread.sleep(1500)
            for (panne in listOf(false, true)) {
                Stockage.oreilleDroite = if (panne) EtatOreille.PANNE else EtatOreille.OK
                Stockage.oreilleGauche = Stockage.oreilleDroite
                ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
                    sc.onActivity { a ->
                        activite = a
                        a.setContent { ThemeNab(panne) { Surface { Box(Modifier.safeDrawingPadding()) { key(version) { ecran?.invoke() } } } } }
                    }
                    regle.mainClock.autoAdvance = false
                    val s = cadre.nom + if (panne) ", oreilles en panne, sombre" else ", clair"
                    for ((nom, c) in ecrans) montrer("$nom ($s)", c)
                    // l'appli entiere, avec sa barre du bas
                    montrer("Appli ($s)") { Appli(Apparence.AUTO) {} }
                    for (o in listOf("Accueil", "Radio", "Corps", "Maison", "Lapin")) {
                        val n = regle.onAllNodes(SemanticsMatcher("onglet $o") { etiquette(it) == o && it.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Tab })
                        n[0].performClick(); attendre(); verifier("Appli, onglet $o ($s)")
                    }
                    ecran = null; version++; attendre(); activite = null
                }
            }
        }
        for ((k, v) in problemes) v.forEach { Log.e("NabTronque", "$k : $it") }
        Log.i("NabTronque", "$verifies textes mesurés, ${problemes.size} écran(s) avec un défaut")
        assertTrue("trop peu de textes mesurés ($verifies) : l'essai ne vérifie rien", verifies > 300)
        assertTrue(problemes.entries.joinToString("\n") { (k, v) -> "$k : ${v.take(8)}" }, problemes.isEmpty())
    }
}

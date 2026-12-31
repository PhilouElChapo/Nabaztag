package io.github.philouelchapo.nabplus

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Rejoue une conversation entiere avec un faux lapin et une fausse IA. */
class TestsConversation {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val appels = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val oreille = ArrayDeque<String>()                    // ce que le lapin entendra ; vide = silence
    private var radioMarche = true

    @Before fun preparer() {
        Stockage.ouvrir(c)
        Stockage.garderClefIa(Stockage.ia, "essai")
        Stockage.secondesEcoute = 5
        Stockage.signal = Signal.VOIX
        Stockage.toutesRadios = emptyList()
        Terrier.essai = { m, chemin, corps ->
            val quoi = chemin.substringAfterLast('/')
            if (quoi != "state") appels += "$quoi ${corps ?: ""}".trim()
            when {
                quoi == "state" -> Reponse(200, """{"ok":true,"resource":"idle"}""")
                quoi == "radios" -> Reponse(200, """{"radios":[{"key":"rtl","name":"RTL"},{"key":"rtl2","name":"RTL2"}]}""")
                quoi == "listen" -> oreille.removeFirstOrNull().orEmpty().let { Reponse(200, JSONObject().put("answer", "").put("heard", it).put("reason", if (it.isEmpty()) "silence" else "no model configured").toString()) }
                quoi == "radio" && !radioMarche -> Reponse(503, "{}")
                else -> Reponse(200, """{"ok":true}""")
            }
        }
        Redacteur.essai = { consigne ->
            Reponse(200, if ("Il t'a dit : « RTL »\n" in consigne) {
                assertTrue("la question precedente doit etre rappelee", "Laquelle" in consigne)
                assertTrue("RTL doit etre dans la liste", "rtl=RTL" in consigne)
                """{"dire":"Voilà RTL.","attend":false,"actions":[{"type":"radio","cible":"rtl"}]}"""
            } else """{"dire":"Laquelle, RTL ou FIP ?","attend":true,"actions":[]}""")
        }
    }

    @After fun ranger() {
        Terrier.essai = null
        Redacteur.essai = null
        Stockage.garderClefIa(Stockage.ia, "")
        Stockage.secondesEcoute = 8
    }

    @Test fun radioPuisReponse() = runBlocking {
        oreille += listOf("Mets la radio", "", "RTL")             // la reponse n'est pas entendue du premier coup
        val r = Conversation.tour(c)
        val a = appels.toList()
        assertTrue("$r\n$a", a.count { it.startsWith("listen") } == 3)
        assertTrue("$a", a.any { it.startsWith("radio ") && "\"rtl\"" in it })
        assertTrue("$a", a.any { "répète" in it })
        for (i in a.indices.filter { a[it].startsWith("listen") }) assertTrue("trois éclats rouges avant le micro : $a", i >= 3 && (1..3).all { a[i - it].startsWith("leds") && "#ff0000" in a[i - it] })
        assertTrue("rien ne coupe la respiration : $a", a.none { it.startsWith("nightlight") || it.startsWith("clear") })
        assertTrue("$a", a.indexOfFirst { "Voilà RTL" in it } < a.indexOfFirst { it.startsWith("radio ") })
        assertTrue(r, "Actions réussies : 1 sur 1" in r)
    }

    /** Les deux dernieres phrases dites : un message long est decoupe. */
    private fun finDite() = appels.filter { it.startsWith("speak") }.takeLast(2).joinToString()

    @Test fun messageEnNotification() = runBlocking {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(c.packageName, "android.permission.POST_NOTIFICATIONS")
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        nm.cancelAll()
        Avis.creer(c)
        assertTrue("les categories existent sans attendre", Avis.entries.all { nm.getNotificationChannel(it.canal) != null })
        Redacteur.essai = { throw AssertionError("un message ne passe pas par l'IA") }
        fun recus(): List<String> { Thread.sleep(700); return nm.activeNotifications.map { it.notification.extras.getCharSequence("android.text").toString() } }
        oreille += "Envoyer un message, je rentre à 19 heures"
        Conversation.tour(c)
        assertTrue("${recus()}", recus() == listOf("Je rentre à 19 heures"))
        assertTrue("$appels", finDite().contains("envoyé"))
        nm.cancelAll(); appels.clear(); oreille += listOf("Envoie message", "Pense au pain")
        Conversation.tour(c)
        assertTrue("${recus()}", recus() == listOf("Pense au pain"))
        assertTrue("$appels", appels.any { "Quel est ton message" in it })
        nm.cancelAll(); oreille += listOf("Envoie message", "Annule")
        Conversation.tour(c)
        assertTrue("annulé : rien ne part", recus().isEmpty())
    }

    @Test fun deconnexion() = runBlocking {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(c.packageName, "android.permission.POST_NOTIFICATIONS")
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        nm.cancelAll()
        Stockage.mac = "0a0b0c0d0e0f"; Stockage.nomLapin = "Pompon"
        var enLigne = false
        Terrier.essai = { _, _, _ -> Reponse(200, """{"rabbits":[{"mac":"0a0b0c0d0e0f","name":"Pompon","online":$enLigne}]}""") }
        fun titre(): String? { Thread.sleep(700); return nm.activeNotifications.firstOrNull()?.notification?.extras?.getCharSequence("android.title")?.toString() }
        Veille.verifier(c); assertTrue("un seul échec ne suffit pas", titre() == null)
        Veille.verifier(c); assertTrue("${titre()}", titre() == "Pompon est déconnecté")
        enLigne = true; Veille.verifier(c); assertTrue("${titre()}", titre() == "Pompon est revenu")
        nm.cancelAll(); Stockage.mac = ""; Stockage.nomLapin = ""
    }

    @Test fun arrivee() = runBlocking {
        val e = ENDROITS[0].copy(jingle = "Chimes3")
        Stockage.saluer(1, 0)
        assertTrue(Arrivees.jouer(e).ok)
        val a = appels.filter { it.startsWith("leds") || it.startsWith("speak") || it.startsWith("jingle") }
        assertTrue("$a", a.size == 12 && a.take(10).all { "left" in it && "middle" in it && "right" in it && "top" !in it && "bottom" !in it } && "Bienvenue" in a[10] && "Chimes3" in a[11])
        appels.clear()
        assertTrue("pas deux fois en une demi-heure", !Arrivees.jouer(e).ok && appels.none { it.startsWith("speak") })
        assertTrue("l'essai passe toujours", Arrivees.jouer(e, essai = true).ok)
        appels.clear(); Stockage.saluer(1, 0)
        Terrier.essai = { _, chemin, _ -> appels += chemin; Reponse(200, """{"asleep":true}""") }
        assertTrue("le lapin dort", !Arrivees.jouer(e).ok && appels.none { "speak" in it || "leds" in it })
        assertTrue("position chiffrée", Stockage.chiffrerPosition(48.85, 2.35).let { x -> Stockage.position(e.copy(position = x)) == 48.85 to 2.35 })
        Stockage.saluer(1, 0)
    }

    @Test fun jamaisMuet() = runBlocking {
        oreille += listOf("Mets la radio", "", "")
        Conversation.tour(c)
        assertTrue("$appels", finDite().contains("rien entendu"))
        appels.clear(); radioMarche = false; oreille += listOf("Mets la radio", "RTL")
        Conversation.tour(c)
        assertTrue("$appels", finDite().contains("pas marché"))
        appels.clear(); oreille += "Bonjour"; Redacteur.essai = { Reponse(-1, "Pas de réponse de Claude") }
        Conversation.tour(c)
        assertTrue("$appels", finDite().contains("Réessaie"))
    }
}

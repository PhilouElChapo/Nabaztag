package io.github.philouelchapo.nabplus

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Un Tuya qui refuse quand on va trop vite, et l'envoi du tableau a Optimus. */
class TestsOptimus {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val modele = """{"success":true,"result":{"model":"{\"services\":[{\"properties\":[{\"code\":\"switch\",\"accessMode\":\"rw\",\"typeSpec\":{\"type\":\"bool\"}}]}]}"}}"""
    private val vite = """{"success":false,"code":1199,"msg":"your requests are too frequent"}"""
    private fun liste(n: Int, total: Int) = """{"success":true,"result":{"total":$total,"devices":[${(1..n).joinToString { """{"device_id":"d$it","name":"Prise $it"}""" }}]}}"""

    @Before fun preparer() {
        Stockage.ouvrir(c)
        Stockage.fiches = emptyList()
        Extension.TUYA.active = true
    }

    @Test fun homeAssistant() = runBlocking {
        val vus = mutableListOf<String>()
        var etat = "off"
        Stockage.adresseHome = "http://192.168.1.10:8123/api/"
        Stockage.garderJetonMaison(Source.HOME, "secret")
        HomeAssistant.essai = { ch, corps ->
            vus += ch + (corps ?: "")
            if (ch == "services/light/turn_on") etat = "on"
            Reponse(200, if (ch == "states") """[{"entity_id":"light.salon","state":"$etat","attributes":{"friendly_name":"Salon"}},{"entity_id":"sensor.t","state":"19.55","attributes":{"friendly_name":"Bureau","device_class":"temperature","unit_of_measurement":"°C"}}]"""
                else if (ch.startsWith("states/")) """{"state":"$etat"}""" else "[]")
        }
        assertTrue(Maison.relire(Source.HOME).ok)
        val salon = Stockage.fiches.single { it.id == "light.salon" }
        assertTrue("proposé, pas enregistré", !salon.enregistree && salon.dire == "salon")
        val cat = Catalogue(emptyList(), emptyList(), listOf(salon))
        assertTrue("sans oui, rien ne part", !Executeur.executer(c, Action("appareil", "1", -1, Ordre.ALLUMER), cat).ok && vus.none { it.startsWith("services") })
        assertTrue(Maison.commander(salon, Ordre.ALLUMER).ok)
        assertTrue("$vus", vus.any { it.startsWith("services/light/turn_on") && "light.salon" in it })
        assertTrue("éteindre n'est pas confirmé", "confirme" in Maison.commander(salon, Ordre.ETEINDRE).corps)
        etat = "unavailable"; assertTrue("hors ligne" in Maison.commander(salon, Ordre.ALLUMER).corps)
        val t = Stockage.fiches.single { it.id == "sensor.t" }
        assertEquals(null, Capteurs.lire(listOf(t), insister = true))
        assertTrue("${Capteurs.valeurs.value}", Capteurs.valeurs.value[t.cle]!!["Température"]!!.endsWith(" °C"))
        Stockage.fiches = Stockage.fiches.map { it.copy(enregistree = true) }
        assertEquals("Optimus ne reçoit pas Home Assistant", "[]", Optimus.contenu())
        HomeAssistant.essai = { _, _ -> Reponse(401, "") }
        assertTrue("refusé" in Maison.relire(Source.HOME).corps)
        assertTrue("la liste est gardée en cas d'échec", Stockage.fiches.isNotEmpty())
        HomeAssistant.essai = null; Stockage.garderJetonMaison(Source.HOME, ""); Stockage.adresseHome = ""
        assertTrue("Saisis" in Maison.relire(Source.HOME).corps)
    }

    @Test fun autreAdresse() = runBlocking {
        // un vrai petit serveur dans le telephone : prouve que http simple passe, et que le jeton ne suit pas un detour
        val srv = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        val recu = java.util.Collections.synchronizedList(mutableListOf<String>())
        val fil = Thread {
            try {
                while (true) srv.accept().use { s ->
                    val l = generateSequence(s.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
                    recu += l.joinToString("|")
                    s.getOutputStream().write((if ("/detour" in l[0]) "HTTP/1.1 302 Found\r\nLocation: /ailleurs\r\n" else "HTTP/1.1 200 OK\r\n").plus("Content-Length: 0\r\nConnection: close\r\n\r\n").toByteArray())
                }
            } catch (_: Exception) {}
        }.apply { start() }
        val base = "http://127.0.0.1:${srv.localPort}"
        Stockage.autres = listOf(Autre("a", "Fontaine", "$base/on", "", "clef-fontaine"), Autre("b", "Portail", "$base/detour", "$base/off", post = true))
        assertTrue(Maison.relire(Source.AUTRE).ok)
        val (f, g) = Stockage.fiches.filter { it.source == Source.AUTRE }.sortedBy { it.id }
        assertEquals(listOf(Ordre.ALLUMER), f.ordres)
        assertTrue("un portail demande toujours confirmation", g.confirmer)
        assertTrue("les adresses ne sont pas dans les fiches", "127.0.0.1" !in ecrireFiches(Stockage.fiches) && "clef-fontaine" !in ecrireFiches(Stockage.fiches))
        val r = Maison.commander(f, Ordre.ALLUMER)
        assertTrue(r.corps, r.ok && recu[0].startsWith("GET /on ") && "Bearer clef-fontaine" in recu[0])
        assertTrue("éteindre est impossible", !Maison.commander(f, Ordre.ETEINDRE).ok && recu.size == 1)
        assertTrue("autre adresse" in Maison.commander(g, Ordre.ALLUMER).corps && recu.none { "/ailleurs" in it })
        assertTrue(Maison.commander(g, Ordre.ETEINDRE).ok && recu.last().startsWith("POST /off "))
        srv.close(); fil.join(1000)
        assertTrue("ne répond pas" in Maison.commander(f, Ordre.ALLUMER).corps)
        Stockage.autres = emptyList()
    }

    @After fun ranger() { Tuya.essai = null; Optimus.essai = null; Stockage.fiches = emptyList(); Stockage.adresseOptimus = "" }

    @Test fun aucunAppareilOublie() = runBlocking {
        var n = 0
        var listes = 0
        Tuya.essai = { ch -> n++; Reponse(200, if (n % 3 != 0) vite else if (ch.endsWith("all")) { listes++; liste(if (listes == 1) 7 else 10, 10) } else modele) }
        assertTrue(Maison.relire(Source.TUYA).ok)
        assertEquals(10, Stockage.fiches.size)
        assertTrue(Tuya.illisibles.toString(), Tuya.illisibles.isEmpty())
        // un appareil toujours refuse est signale, et sa fiche deja reglee est gardee
        Stockage.fiches = Stockage.fiches.map { if (it.id == "d4") it.copy(dire = "ma prise", enregistree = true) else it }
        Tuya.essai = { ch -> Reponse(200, if (ch.endsWith("all")) liste(10, 10) else if ("d4/" in ch) vite else modele) }
        assertTrue(Maison.relire(Source.TUYA).ok)
        assertEquals(listOf("Prise 4"), Tuya.illisibles)
        assertEquals("ma prise", Stockage.fiches.single { it.id == "d4" }.dire)
        assertEquals(10, Stockage.fiches.size)
    }

    @Test fun envoiDuTableau() = runBlocking {
        assertTrue(Optimus.adresseValable("https://a.b.dev/abcdefghijklmnop1234"))
        for (a in listOf("https://a.b.dev", "https://a.b.dev/court", "http://a.b.dev/abcdefghijklmnop1234", "https://a.b.dev/abcdefghijklmnop 1234")) assertTrue(a, !Optimus.adresseValable(a))
        val prete = Fiche(Source.TUYA, "1", "Lampe", listOf(Ordre.ALLUMER, Ordre.ETEINDRE), mapOf(Ordre.ALLUMER to "switch"), dire = "lampe", enregistree = true)
        Stockage.fiches = listOf(prete, prete.copy(id = "2", enregistree = false), prete.copy(id = "3", dire = ""))
        assertTrue(Optimus.envoyer().corps, "adresse" in Optimus.envoyer().corps)
        Stockage.adresseOptimus = "https://a.b.dev/abcdefghijklmnop1234/"
        Stockage.garderJetonMaison(Source.TUYA, "jeton-secret")
        var vu = ""
        Optimus.essai = { url, corps -> vu = "$url $corps"; Reponse(200, """{"recus":1,"commandables":1,"exclus":[]}""") }
        assertTrue(!Optimus.aJour)
        assertTrue(Optimus.envoyer().ok)
        assertTrue(Optimus.aJour)
        assertTrue(vu, vu.startsWith("https://a.b.dev/abcdefghijklmnop1234/tableau ") && "jeton-secret" !in vu)
        assertEquals(1, JSONObject(vu.substringAfter(' ')).getJSONArray("fiches").length())
        Stockage.fiches = Stockage.fiches.map { it.copy(dire = "autre") }
        assertTrue("un changement se voit", !Optimus.aJour)
        Optimus.essai = { _, _ -> Reponse(403, "Refusé") }
        assertTrue("faux" in Optimus.envoyer().corps)
        Stockage.garderJetonMaison(Source.TUYA, "")
    }
}

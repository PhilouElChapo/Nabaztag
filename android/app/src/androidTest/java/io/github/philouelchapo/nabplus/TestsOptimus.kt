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
    private val modele = """{"success":true,"result":{"model":"{\\"services\\":[{\\"properties\\":[{\\"code\\":\\"switch\\",\\"accessMode\\":\\"rw\\",\\"typeSpec\\":{\\"type\\":\\"bool\\"}}]}]}"}}"""
    private val vite = """{"success":false,"code":1199,"msg":"your requests are too frequent"}"""
    private fun liste(n: Int, total: Int) = """{"success":true,"result":{"total":$total,"devices":[${(1..n).joinToString { """{"device_id":"d$it","name":"Prise $it"}""" }}]}}"""

    @Before fun preparer() {
        Stockage.ouvrir(c)
        Stockage.fiches = emptyList()
        Extension.TUYA.active = true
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

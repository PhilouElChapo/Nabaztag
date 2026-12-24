package io.github.philouelchapo.nabplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TestsLecture {
    @Test fun versions() {
        assertTrue(plusRecente("0.1.10", "0.1.9"))
        assertTrue(plusRecente("1.0", "0.9.9"))
        assertFalse(plusRecente("0.1.0", "0.1.0"))
    }

    @Test fun choixDeLaMiseAJour() {
        fun r(tag: String, nom: String = "NabaztagPlus.apk") =
            """{"tag_name":"$tag","assets":[{"name":"$nom","browser_download_url":"https://x/$tag","size":5}]}"""
        val j = "[" + listOf(r("android-v0.1.2"), r("android-v0.1.10"), r("v9.0"), r("android-v0.3.0", "autre.apk")).joinToString() + "]"
        assertEquals("0.1.10", choisir(j, "0.1.0", "NabaztagPlus.apk")?.version)
        assertNull(choisir(j, "0.1.10", "NabaztagPlus.apk"))
    }

    @Test fun phrases() {
        assertEquals(listOf("Bonjour !", "Il fait beau."), decouper(" Bonjour !  Il fait beau. "))
        assertTrue(decouper((1..60).joinToString(" ")).all { it.split(" ").size <= 25 })
        assertTrue(decouper("   ").isEmpty())
    }

    @Test fun iaMeteoEtNuit() {
        assertEquals("Bonjour.", lireTexteIa(Ia.CLAUDE, """{"content":[{"type":"text","text":" Bonjour. "}]}"""))
        assertEquals("Bonjour.", lireTexteIa(Ia.GEMINI, """{"candidates":[{"content":{"parts":[{"text":"je pense","thought":true},{"text":"Bonjour."}]}}]}"""))
        assertEquals("", lireTexteIa(Ia.GEMINI, """{"candidates":[]}"""))
        val m = lireMeteo("""{"daily":{"temperature_2m_min":[7.6,12],"temperature_2m_max":[14.4,20],"precipitation_probability_max":[10,80],"weather_code":[3,61]}}""", 1)
        assertEquals(Meteo("pluie", 12, 20, 80, "Prépare ton parapluie."), m)
        assertEquals("Bonne nuit Léa. Demain à Cannes, pluie, de 12 à 20 degrés. Prépare ton parapluie.", annonceSimple(Moment.SOIR, "Léa", m, "Cannes"))
        for (x in Moment.entries) assertTrue(annonceSimple(x, "", null, ""), '%' !in annonceSimple(x, "", null, ""))
        assertEquals("Ne te couvre pas trop.", conseil(0, 18, 29, 0))
        assertEquals("Couvre-toi bien.", conseil(0, 3, 12, 0))
        assertEquals("07:05", heure("7h05"))
        assertEquals(null, heure("25:00"))
        assertEquals(Nuit(true, "22:15", "06:00"), lireNuit("""{"config":{"night_enabled":true,"night_from":"22:15","night_to":"06:00"}}"""))
        assertEquals("Cannes", lireLieux("""{"results":[{"name":"Cannes","latitude":43.55,"longitude":7.01,"admin2":"Alpes-Maritimes","country":"France"}]}""").single().nom)
    }

    @Test fun conversation() {
        val r = Reponse(200, """{"answer":"","heard":"Comment vas-tu ?","ok":true,"reason":"no model configured"}""")
        assertEquals("Entendu : Comment vas-tu ?", lireEcoute(r))
        val c = consigneReponse("Comment vas-tu ?", "Léa", "jeudi", Meteo("pluie", 5, 9, 80, ""), "Cannes", 20)
        for (x in listOf("Comment vas-tu ?", "Léa", "Cannes", "20 mots")) assertTrue(x, x in c)
    }

    @Test fun maisonEtOrdres() {
        val l = lireAppareils("""{"device":[{"id":"12","name":"Salon","methods":19},{"id":"7","name":"Bouton","methods":0},{"id":"9","name":"Portail","methods":1}]}""")
        assertEquals(listOf("Portail", "Salon"), l.map { it.nom })
        assertEquals(listOf(Ordre.ALLUMER, Ordre.ETEINDRE, Ordre.VARIER), l[1].ordres)
        assertEquals(l, lireAppareils(ecrireAppareils(l)))
        assertEquals("Device not found", erreurTelldus("""{"error":"Device not found"}"""))
        assertEquals(null, erreurTelldus("""{"status":"success"}"""))

        val c = Catalogue(listOf(Station("FIP", "fip"), Station("Ma radio", url = "https://exemple.fr/a.mp3")), listOf("Vague"), listOf(l[1]))       // le portail n'est pas autorise
        val bon = lirePlan("```json\n{\"dire\":\"C'est allumé.\",\"actions\":[{\"type\":\"appareil\",\"cible\":\"12\",\"ordre\":\"on\"},{\"type\":\"radio\",\"cible\":\"fip\"}]}\n```", c)
        assertEquals("C'est allumé.", bon.dire)
        assertEquals(listOf(Action("appareil", "12", -1, Ordre.ALLUMER), Action("radio", "fip")), bon.actions)
        assertEquals("Ma radio", lirePlan("""{"dire":"","actions":[{"type":"radio","cible":"Ma radio"}]}""", c).actions.single().cible)
        for (x in listOf("""{"type":"appareil","cible":"9","ordre":"on"}""", """{"type":"appareil","cible":"12","ordre":"up"}""", """{"type":"appareil","cible":"12","ordre":"dim"}""",
            """{"type":"volume","valeur":300}""", """{"type":"radio","cible":"inconnue"}""", """{"type":"effacer"}""", """{"type":"lumieres","cible":"rouge"}""")) {
            val p = lirePlan("""{"dire":"ok","actions":[$x]}""", c)
            assertTrue(x, p.actions.isEmpty() && p.refuses == 1)
        }
        assertEquals(Plan("Bonjour toi !", emptyList(), 0), lirePlan(" Bonjour toi ! ", c))
        assertTrue("12=Salon [on|off|dim]" in consignePlan(c) && "Portail" !in consignePlan(c))
    }

    @Test fun gestesDeLaTete() {
        val g = lireGestes("""{"button_actions":{"click":{"type":"radio","station":"rtl2"},"long_click":{"type":"webhook","url":"https://exemple.fr"}},"gestures":["click"]}""")
        assertEquals(Geste("radio", "rtl2"), g["click"])
        assertEquals("Adresse web (webhook)", nomGeste(g["long_click"]))
        assertEquals("rien", nomGeste(g["double_click"]))
        assertEquals("M'écouter et répondre", nomGeste(Geste("listen")))
    }

    @Test fun dansesEtRespiration() {
        val a = lireDanses("""{"choreographies":["Vague",{"name":"Arc"}],"steps":{"Vague":[{"at":2,"ear":"left","position":3}]}}""")
        assertEquals(listOf("Arc", "Vague"), a.map { it.nom })
        assertEquals(null, a[0].pas)
        assertTrue("left" in a[1].pas!!)
        assertTrue(lireDanses("""{"choreographies":[],"steps":{}}""").isEmpty())
        for (d in DANSES) {
            val pas = org.json.JSONArray(sansOreilles(d.pas!!, setOf("left", "right")))
            assertTrue(d.nom, pas.length() in 1..200)
            assertTrue(d.nom, (0 until pas.length()).none { pas.getJSONObject(it).has("ear") })
        }
        assertTrue("clef" in lireEcoute(Reponse(502, """{"error":"Invalid API key"}""")))
        assertTrue("rien entendu" in lireEcoute(Reponse(200, """{"answer":"","heard":"","ok":true,"reason":"silence"}""")))
        assertEquals("Entendu : quelle heure est-il\nRéponse : midi", lireEcoute(Reponse(200, """{"heard":"quelle heure est-il","answer":"midi","ok":true}""")))
    }

    @Test fun reponsesDuTerrier() {
        val l = lireLapins("""[{"name":"Phil","mac":"0019db01e6dd","online":true}]""")
        assertEquals(Lapin("0019db01e6dd", "Phil", true), l.single())
        assertFalse(lireEndormi("""{"ok":true,"state":{"gSleepState":"0"}}"""))
        assertTrue(lireEndormi("""{"ok":true,"state":{"gSleepState":"1"}}"""))
        assertEquals(75, (chercher("""{"config":{"ears_pos":{"left":5},"volume":75}}""", "volume") as Number).toInt())
        assertEquals("rtl2", lireStations("""{"radios":[{"key":"rtl2","name":"RTL2"}]}""").single().cle)
        assertTrue(lireLapins("pas du json").isEmpty())
    }
}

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
        assertEquals(listOf("violet", "blue"), lireRespirations("""{"breath":["violet","blue"]}"""))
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

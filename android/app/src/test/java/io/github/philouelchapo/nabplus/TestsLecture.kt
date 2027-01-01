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

    @Test fun messages() {
        for ((s, m) in listOf(
            "envoyer message je rentre tard" to "Je rentre tard", "Envoie un message : je rentre tard." to "Je rentre tard.", "envoyez message je suis là" to "Je suis là",
            "Peux-tu envoyer un message sur mon téléphone pour dire que le colis est arrivé" to "Le colis est arrivé", "envoyer un message" to "", "Envoie message." to "",
            "envoyé message pense au pain" to "Pense au pain", "Est-ce que tu peux envoyer un petit message, à tout de suite" to "A tout de suite".replace("A ", "\u00c0 ")
        )) assertEquals(s, m, lireMessage(s))
        for (s in listOf("Mets la radio", "As-tu reçu un message ?", "Raconte-moi une histoire de messager", "Lis mes messages", "Envoie la musique")) assertNull(s, lireMessage(s))
        assertTrue(annuleMessage("Annule.")); assertFalse(annuleMessage("Rien ne presse"))
    }

    @Test fun surveillance() {
        var s = Suivi()
        val vus = listOf(true, false, null, true, false, false, false, null, true, true).map { x -> suivre(s, x).let { s = it.first; it.second } }
        assertEquals(listOf(null, null, null, null, null, Nouvelle.ABSENT, null, null, Nouvelle.REVENU, null), vus)
    }

    @Test fun lieuxEtMusiques() {
        val l = listOf(ENDROITS[0].copy(nom = "Bureau", rayon = 500, actif = true, position = "xyz", jingle = "Chimes3"), ENDROITS[1])
        assertEquals(l, lireEndroits(ecrireEndroits(l)))
        assertEquals(ENDROITS, lireEndroits("abîmé"))
        assertEquals(listOf("Carillon 3", "Glockenspiel 7", "1 note (Bb4)", "3 notes (E5 A5 C6)", "Signal end record"), listOf("Chimes3", "Glock7", "1noteBb4", "3notesE5A5C6", "end_record").map { nomJingle(it) })
        assertEquals(listOf("Chimes1", "ack"), lireJingles("""["Chimes1","ack","<b>"]"""))
        assertTrue(lireJingles("{}").isEmpty())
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

    private val fil = """{"success":true,"result":{"model":"{\"services\":[{\"properties\":[{\"code\":\"switch\",\"accessMode\":\"rw\",\"typeSpec\":{\"type\":\"bool\"}},{\"code\":\"mode\",\"accessMode\":\"rw\",\"typeSpec\":{\"type\":\"enum\",\"range\":[\"hot\",\"eco\",\"cold\",\"comfortable1\"]}},{\"code\":\"temp_set\",\"accessMode\":\"rw\",\"typeSpec\":{\"type\":\"value\",\"min\":0,\"max\":40,\"scale\":0}}]}]}"}}"""

    @Test fun fichesTuya() {
        val r = lireTuya("abc", "Radiateur Salon", fil).single()
        assertEquals(listOf(Ordre.ALLUMER, Ordre.ETEINDRE, Ordre.MODE, Ordre.TEMPERATURE), r.ordres)
        assertEquals("hors gel", nomMode("cold", r.modes))
        assertEquals("froid", nomMode("cold", listOf("cold", "hot")))
        assertEquals("""{"mode":"cold","switch":true}""", proprietes(r, Ordre.MODE, -1, "cold").toString().let { org.json.JSONObject(it) }.let { o -> org.json.JSONObject().put("mode", o.get("mode")).put("switch", o.get("switch")).let { """{"mode":"${it.get("mode")}","switch":${it.get("switch")}}""" } })
        assertEquals(null, proprietes(r, Ordre.MODE, -1, "inconnu"))
        assertEquals(null, proprietes(r, Ordre.TEMPERATURE, 60, ""))
        assertTrue("température masquée tant qu'elle n'est pas activée", Ordre.TEMPERATURE !in r.ordresVoix)
        val c = """{"result":{"model":"{\"services\":[{\"properties\":[{\"code\":\"temp_current\",\"accessMode\":\"ro\",\"typeSpec\":{\"type\":\"value\",\"scale\":1}},{\"code\":\"battery_state\",\"accessMode\":\"ro\",\"typeSpec\":{\"type\":\"enum\"}}]}]}"}}"""
        val k = lireTuya("d", "Bureau", c).single()
        assertTrue(k.capteur)
        assertEquals(mapOf("Température" to "8,5 °C", "Pile" to "bonne"), lireMesures(k, org.json.JSONObject("""{"temp_current":85,"battery_state":"high"}""")))
        assertTrue(lireTuya("e", "Infrarouge", """{"result":{"model":"{\"services\":[{\"properties\":[{\"code\":\"ir_send\",\"accessMode\":\"rw\",\"typeSpec\":{\"type\":\"string\"}}]}]}"}}""").isEmpty())
        assertEquals(null, erreurTuya("""{"success":true,"result":{}}"""))
        assertEquals("Clef Tuya refusée ou expirée", erreurTuya("""{"success":false,"code":1010,"msg":"token invalid"}"""))
    }

    @Test fun fichesHome() {
        fun e(id: String, a: String) = """{"entity_id":"$id","state":"off","attributes":{$a}}"""
        val l = fusionner(emptyList(), lireHome("[" + listOf(
            e("light.salon", """"friendly_name":"Lampe salon","supported_color_modes":["brightness"]"""), e("light.cave", """"supported_color_modes":["onoff"]"""),
            e("cover.volet", """"friendly_name":"Volet chambre","supported_features":11"""), e("lock.entree", """"friendly_name":"Entrée""""), e("scene.soir", """"friendly_name":"Volets du soir""""),
            e("climate.bureau", """"friendly_name":"Bureau","hvac_modes":["off","heat"],"preset_modes":["none","eco","frost_protection"],"min_temp":7.5,"max_temp":28,"supported_features":17"""),
            e("sensor.t", """"friendly_name":"Cuisine","device_class":"temperature","unit_of_measurement":"°C""""), e("sensor.h", """"friendly_name":"Cuisine humidité","device_class":"humidity","unit_of_measurement":"%""""),
            e("binary_sensor.f", """"friendly_name":"Fenêtre","device_class":"window""""), e("alarm_control_panel.a", ""), e("sun.sun", ""), e("sensor.version", ""), e("cover.fixe", """"supported_features":0""")
        ).joinToString() + "]")).associateBy { it.id }
        assertEquals(setOf("light.salon", "light.cave", "cover.volet", "lock.entree", "scene.soir", "climate.bureau", "sensor.t", "sensor.h", "binary_sensor.f"), l.keys)
        assertTrue(Ordre.VARIER in l["light.salon"]!!.ordres && Ordre.VARIER !in l["light.cave"]!!.ordres && l["light.cave"]!!.nom == "cave")
        assertEquals(listOf(Ordre.MONTER, Ordre.DESCENDRE, Ordre.ARRETER), l["cover.volet"]!!.ordres)
        assertTrue("une serrure demande toujours confirmation", l["lock.entree"]!!.confirmer)
        assertFalse("une scène n'est pas un volet", l["scene.soir"]!!.volet)
        assertEquals(listOf("température cuisine", "cuisine humidité", "fenêtre"), listOf("sensor.t", "sensor.h", "binary_sensor.f").map { l[it]!!.dire })
        val b = l["climate.bureau"]!!
        assertEquals(listOf("chauffage", "éco", "hors gel"), b.modes.map { nomMode(it, b.modes) })
        fun s(id: String, o: Ordre, v: Int = -1, m: String = "") = serviceHome(l[id]!!, o, v, m)?.let { it.first + " " + it.second.keys().asSequence().filter { k -> k != "entity_id" }.joinToString { k -> k + "=" + it.second.get(k) } }?.trim()
        assertEquals("climate/set_preset_mode preset_mode=frost_protection", s("climate.bureau", Ordre.MODE, m = "preset:frost_protection"))
        assertEquals("climate/set_temperature temperature=20", s("climate.bureau", Ordre.TEMPERATURE, 20))
        assertNull(s("climate.bureau", Ordre.TEMPERATURE, 40)); assertNull(s("climate.bureau", Ordre.MODE, m = "inconnu")); assertNull(s("scene.soir", Ordre.ETEINDRE))
        assertEquals("light/turn_on brightness_pct=30", s("light.salon", Ordre.VARIER, 30))
        assertEquals("lock/unlock", s("lock.entree", Ordre.MONTER)); assertEquals("cover/close_cover", s("cover.volet", Ordre.DESCENDRE))
        val c = Catalogue(emptyList(), emptyList(), listOf(b))
        assertEquals(1, lirePlan("""{"dire":"ok","actions":[{"type":"appareil","cible":"1","ordre":"temp","valeur":20}]}""", c).actions.size)
        assertEquals(mapOf("Ouverture" to "ouvert"), mesureHome(l["binary_sensor.f"]!!, org.json.JSONObject("""{"state":"on"}""")))
        assertEquals(mapOf("Etat" to "hors ligne"), mesureHome(l["sensor.t"]!!, org.json.JSONObject("""{"state":"unavailable"}""")))
        assertEquals(l.values.toList(), lireFiches(ecrireFiches(l.values.toList())))
        assertTrue(lireHome("<html>").isEmpty())
    }

    @Test fun projectionDeLaCarte() {
        for ((la, lo) in listOf(48.8584 to 2.2945, -33.86 to 151.2, 0.0 to -0.1, 64.1 to -21.9)) {
            assertEquals(la, enLatitude(enY(la)), 1e-9); assertEquals(lo, enLongitude(enX(lo)), 1e-9)
        }
        // la tour Eiffel, d'apres la documentation d'OpenStreetMap : 16/33185/22545
        val (x, y) = enX(2.2945) to enY(48.8584)
        assertEquals(33185 to 22545, (x * 65536).toInt() to (y * 65536).toInt())
        val l = tuilesVisibles(x, y, 16, 256.0, 1000, 700)
        assertTrue(Tuile(16, 33185, 22545) in l && l.size in 12..24)
        assertTrue("jamais au-dela des poles", tuilesVisibles(0.5, 0.0, 3, 256.0, 500, 2000).all { it.y in 0..7 })
        assertTrue(tuilesVisibles(x, y, 16, 256.0, 0, 0).size == 1)
    }

    @Test fun adressesWeb() {
        for (a in listOf("http://192.168.1.10:8123", "https://maison.exemple.fr", "http://homeassistant.local:8123/api/")) assertTrue(a, adresseWeb(a))
        for (a in listOf("", "maison.fr", "ftp://a.fr", "http://", "https://a b.fr", "javascript:x", "https://moi:mdp@a.fr")) assertFalse(a, adresseWeb(a))
        assertEquals("http://homeassistant.local:8123", racineHome(" http://homeassistant.local:8123/api/ "))
        assertNull(avertirAdresse("https://a.fr"))
        assertTrue("locale" in avertirAdresse("http://192.168.0.5")!! && "locale" in avertirAdresse("http://172.20.0.2:1")!! && "en clair" in avertirAdresse("http://172.40.0.2")!! && "en clair" in avertirAdresse("http://maison.exemple.fr:8123")!!)
        val l = listOf(Autre("1", "Fontaine", "http://a.fr/on", "", "x", true))
        assertEquals(l, lireAutres(ecrireAutres(l)))
    }

    @Test fun propositions() {
        assertEquals("allume séjour", proposer("Séjour ON", false))
        assertEquals("éteins meuble", proposer("Meuble OFF", false))
        assertEquals("radiateur salon", proposer("Radiateur Salon", false))
        assertEquals("température bureau", proposer("Bureau", true))
        for (x in listOf("Z Clim", "ZZ Clim", "Alarme", "Détecteur Fumée", "Virtual Device 2")) assertEquals(x, "", proposer(x, false))
        val portail = fusionner(emptyList(), listOf(Fiche(Source.TELLDUS, "1", "Portail", listOf(Ordre.ALLUMER)))).single()
        assertTrue(portail.confirmer && !portail.enregistree)
        val garde = fusionner(listOf(portail.copy(dire = "grille", enregistree = true)), listOf(portail.copy(nom = "Portail 2", dire = ""))).single()
        assertEquals("grille", garde.dire)
        assertTrue(garde.enregistree)
    }

    @Test fun maisonEtOrdres() {
        val l = lireTelldus("""{"device":[{"id":"12","name":"Salon","methods":19},{"id":"7","name":"Bouton","methods":0},{"id":"9","name":"Volet","methods":3}]}""")
        assertEquals(listOf("Salon", "Volet"), l.map { it.nom })
        assertEquals("Device not found", erreurTelldus("""{"error":"Device not found"}"""))
        assertEquals(null, erreurTelldus("""{"status":"success"}"""))
        val (capteur, v) = lireCapteursTelldus("""{"sensor":[{"id":"5","name":"Chambre","data":[{"name":"temp","value":"23.8"}]}]}""").single()
        assertEquals("23,8 °C", v["Température"])

        val salon = l[0].copy(dire = "lumière salon", enregistree = true)
        val radiateur = lireTuya("abc", "Radiateur Salon", fil).single().copy(dire = "radiateur salon", enregistree = true)
        assertEquals(listOf(salon, radiateur, capteur), lireFiches(ecrireFiches(listOf(salon, radiateur, capteur))))
        val c = Catalogue(listOf(Station("FIP", "fip"), Station("Ma radio", url = "https://exemple.fr/a.mp3")), listOf("Vague"), listOf(salon, radiateur, l[1].copy(dire = "volet", inverse = true)), listOf(capteur.copy(dire = "température chambre")))
        val bon = lirePlan("```json\n{\"dire\":\"C'est fait.\",\"actions\":[{\"type\":\"appareil\",\"cible\":\"1\",\"ordre\":\"on\"},{\"type\":\"appareil\",\"cible\":2,\"ordre\":\"mode\",\"mode\":\"cold\"},{\"type\":\"radio\",\"cible\":\"fip\"}]}\n```", c)
        assertEquals("C'est fait.", bon.dire)
        assertEquals(listOf(Action("appareil", "1", -1, Ordre.ALLUMER), Action("appareil", "2", -1, Ordre.MODE, "cold"), Action("radio", "fip")), bon.actions)
        assertEquals("Ma radio", lirePlan("""{"dire":"","actions":[{"type":"radio","cible":"Ma radio"}]}""", c).actions.single().cible)
        for (x in listOf("""{"type":"appareil","cible":"9","ordre":"on"}""", """{"type":"appareil","cible":"0","ordre":"on"}""", """{"type":"appareil","cible":"1","ordre":"up"}""", """{"type":"appareil","cible":"1","ordre":"dim"}""",
            """{"type":"appareil","cible":"2","ordre":"mode","mode":"froid"}""", """{"type":"appareil","cible":"2","ordre":"temp","valeur":20}""",
            """{"type":"volume","valeur":300}""", """{"type":"radio","cible":"inconnue"}""", """{"type":"effacer"}""", """{"type":"lumieres","cible":"rouge"}""")) {
            val p = lirePlan("""{"dire":"ok","actions":[$x]}""", c)
            assertTrue(x, p.actions.isEmpty() && p.refuses == 1)
        }
        assertEquals(Plan("Bonjour toi !", emptyList(), 0), lirePlan(" Bonjour toi ! ", c))
        val t = consignePlan(c, mapOf(capteur.cle to v))
        for (x in listOf("1 = « lumière salon » [on|off|dim]", "cold=hors gel", "3 = « volet » [on=fermer|off=ouvrir]", "« température chambre » température 23,8 °C")) assertTrue(x + "\n" + t, x in t)

        assertEquals(Action("respiration", "blue"), Executeur.lireTasker("respiration", "Bleu", c))
        assertEquals(Action("radio", "fip"), Executeur.lireTasker("radio", "FIP", c))
        assertEquals(null, Executeur.lireTasker("respiration", "marron", c))
    }

    @Test fun questionEtMemoire() {
        val c = Catalogue(emptyList(), emptyList(), emptyList())
        assertTrue(lirePlan("""{"dire":"Laquelle ?","attend":true,"actions":[]}""", c).attend)
        assertTrue("une question sans « attend » compte quand même", lirePlan("""{"dire":"Laquelle ?","actions":[]}""", c).attend)
        assertTrue(!lirePlan("""{"dire":"Tu sais quoi ? Bonne nuit.","attend":false,"actions":[]}""", c).attend)
        assertTrue("plusRecente : 0.2.0 après 0.1.9", plusRecente("0.2.0", "0.1.9"))
        val t = consigneReponse("celle de gauche", "", "vendredi", null, "", 20, listOf("allume la chambre" to "Laquelle ?"))
        assertTrue(t, "allume la chambre" in t && "Laquelle ?" in t && t.indexOf("Laquelle") < t.indexOf("celle de gauche"))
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

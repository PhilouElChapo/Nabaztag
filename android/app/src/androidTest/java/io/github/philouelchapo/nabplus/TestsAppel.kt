package io.github.philouelchapo.nabplus

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import org.junit.Assert.assertTrue
import org.junit.Test

/** L'appel de Tasker : refuse sans la bonne clef, demarre l'ecoute en fond avec elle. */
class TestsAppel {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext

    private fun appeler(clef: String?): List<String> {
        Stockage.viderJournal()
        c.sendBroadcast(Intent(Declencheur.ACTION).setClassName(c.packageName, Declencheur::class.java.name).putExtra("clef", clef))
        Thread.sleep(6000)
        return Stockage.journal().map { it.quoi }
    }

    @Test fun clefExigee() {
        Stockage.ouvrir(c)
        Extension.TASKER.active = false
        assertTrue("extension éteinte : l'appel doit être refusé", appeler(Stockage.clefTasker).single().contains("refusé"))
        Extension.TASKER.active = true
        assertTrue(appeler(null).toString(), appeler(null).single().contains("refusé"))
        assertTrue(appeler("fausse").single().contains("refusé"))
        val bon = appeler(Stockage.clefTasker)
        assertTrue(bon.toString(), bon.any { "va écouter" in it })
        assertTrue("l'écoute en fond n'a pas tourné : $bon", bon.size > 1)      // sans jeton ici : elle echoue, mais elle a tourne
    }

    @Test fun ordresDeTasker() {
        Stockage.ouvrir(c)
        Extension.TASKER.active = true
        Stockage.viderJournal()
        for (f in listOf("respiration" to "bleu", "nimporte" to "x"))
            c.sendBroadcast(Intent(Declencheur.ORDRE).setClassName(c.packageName, Declencheur::class.java.name)
                .putExtra("clef", Stockage.clefTasker).putExtra("faire", f.first).putExtra("valeur", f.second))
        Thread.sleep(8000)
        val j = Stockage.journal().map { it.quoi }
        assertTrue(j.toString(), j.any { "Respiration" in it } && j.any { "inconnu" in it })
    }

    @Test fun confirmation() = kotlinx.coroutines.runBlocking {
        Stockage.ouvrir(c)
        Confirmation.visible = true
        assertTrue("sans réponse, c'est non", !Confirmation.demander(c, "Portail", 500))
        val oui = async(kotlinx.coroutines.Dispatchers.Default) { Confirmation.demander(c, "Portail", 5000) }
        while (Confirmation.attente.value == null) kotlinx.coroutines.delay(20)
        Confirmation.repondre(1, true)                                  // une vieille reponse ne compte pas
        Confirmation.repondre(Confirmation.attente.value!!.id, true)
        assertTrue(oui.await())
        Confirmation.visible = false
    }

    /** Rien ne part vers la maison sans un oui, et une demande groupee ne pose qu'une question. */
    @Test fun rienSansOui() = kotlinx.coroutines.runBlocking {
        Stockage.ouvrir(c)
        Stockage.toujoursConfirmer = true
        val f = Fiche(Source.TELLDUS, "1", "Lampe", listOf(Ordre.ALLUMER, Ordre.ETEINDRE), dire = "lampe", enregistree = true)
        val cat = Catalogue(emptyList(), emptyList(), listOf(f, f.copy(id = "2", nom = "Volet")))
        val a = Action("appareil", "1", -1, Ordre.ALLUMER)
        assertTrue(Executeur.executer(c, a, cat).corps.contains("annulé"))
        Confirmation.visible = true
        Stockage.viderJournal()
        val r = async(kotlinx.coroutines.Dispatchers.Default) { Executeur.jouer(c, Plan("C'est fait", listOf(a, a.copy(cible = "2")), 0), cat) }
        while (Confirmation.attente.value == null) kotlinx.coroutines.delay(20)
        val q = Confirmation.attente.value!!
        assertTrue(q.quoi, q.quoi == "Lampe : allumer\nVolet : ouvrir")
        Confirmation.repondre(q.id, false)
        assertTrue(r.await(), "je ne fais rien" in r.await())
        val j = Stockage.journal().map { it.quoi }
        assertTrue("un ordre est parti sans accord : $j", j.none { it.startsWith("Lampe : allumer") && "non confirmé" !in it })
        Stockage.toujoursConfirmer = false
        assertTrue("fiche sans confirmation : l'ordre part", !Executeur.executer(c, a, cat).corps.contains("annulé"))
        assertTrue("fiche avec confirmation : il est retenu", Executeur.executer(c, a, cat.copy(appareils = listOf(f.copy(confirmer = true)))).corps.contains("annulé"))
        Stockage.toujoursConfirmer = true
        Confirmation.visible = false
    }

    /** Appli fermee : une vraie notification, et ses deux boutons repondent. */
    @Test fun notificationOuiNon() = kotlinx.coroutines.runBlocking {
        Stockage.ouvrir(c)
        if (android.os.Build.VERSION.SDK_INT >= 33)
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(c.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        Confirmation.visible = false
        for ((bouton, attendu) in listOf("Oui" to true, "Non" to false)) {
            val r = async(kotlinx.coroutines.Dispatchers.Default) { Confirmation.demander(c, "Lampe : allumer", 20_000) }
            var n: android.app.Notification? = null
            repeat(50) { if (n == null) { kotlinx.coroutines.delay(100); n = nm.activeNotifications.firstOrNull()?.notification } }
            val note = n ?: throw AssertionError("aucune notification")
            assertTrue("Lampe : allumer" in note.extras.getCharSequence("android.text").toString())
            note.actions.first { it.title == bouton }.actionIntent.send()
            assertTrue("$bouton devait rendre $attendu", r.await() == attendu)
            kotlinx.coroutines.delay(500)
            assertTrue("la notification reste affichée", nm.activeNotifications.isEmpty())
        }
    }
}

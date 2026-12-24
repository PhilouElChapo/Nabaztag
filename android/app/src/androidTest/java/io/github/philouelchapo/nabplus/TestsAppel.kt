package io.github.philouelchapo.nabplus

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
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
}

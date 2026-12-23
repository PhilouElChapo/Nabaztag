package io.github.philouelchapo.nabplus

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class NouvelleVersion(val version: String, val lien: String, val taille: Long, val notes: String = "")

/** Mises a jour cherchees seules, montrees avec leurs nouveautes, installees seulement si l'utilisateur le demande.
 *  Depuis les publications du depot GitHub (voie « github » seulement). */
object MiseAJour {
    private const val DEPOT = "PhilouElChapo/Nabaztag"
    private const val APK = "NabaztagPlus.apk"

    suspend fun chercher(): NouvelleVersion? = withContext(Dispatchers.IO) {
        if (BuildConfig.PLAY_STORE) return@withContext null
        try {
            val c = URL("https://api.github.com/repos/$DEPOT/releases?per_page=30").openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            choisir(c.inputStream.bufferedReader().use { it.readText() }, BuildConfig.VERSION_NAME, APK)
        } catch (e: Exception) {
            Stockage.noter("Mise à jour : vérification impossible", false)
            null
        }
    }

    fun autorisee(c: Context) = c.packageManager.canRequestPackageInstalls()

    fun demanderAutorisation(c: Context) = c.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    /** Telecharge puis confie l'APK a Android, qui refuse toute signature differente de celle installee. */
    suspend fun installer(c: Context, v: NouvelleVersion, progres: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
        val pi = c.packageManager.packageInstaller
        var id = -1
        try {
            val par = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            par.setAppPackageName(c.packageName)
            if (Build.VERSION.SDK_INT >= 31) par.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            id = pi.createSession(par)
            pi.openSession(id).use { s ->
                val con = URL(v.lien).openConnection() as HttpURLConnection
                con.connectTimeout = 15_000
                con.readTimeout = 30_000
                s.openWrite("apk", 0, -1).use { sortie ->
                    con.inputStream.use { entree ->
                        val b = ByteArray(64 * 1024)
                        var lu = 0L
                        while (true) {
                            val n = entree.read(b)
                            if (n < 0) break
                            sortie.write(b, 0, n)
                            lu += n
                            if (v.taille > 0) progres((lu.toFloat() / v.taille).coerceAtMost(1f))
                        }
                        if (v.taille > 0 && lu != v.taille) error("téléchargement incomplet")
                    }
                    s.fsync(sortie)
                }
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val suivi = PendingIntent.getBroadcast(
                    c, 2, Intent(c, SuiviInstallation::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable
                )
                s.commit(suivi.intentSender)
            }
            null
        } catch (e: Exception) {
            if (id >= 0) runCatching { pi.abandonSession(id) }
            Stockage.noter("Mise à jour ${v.version} : ${e.message}", false)
            "Mise à jour impossible : ${e.message}"
        }
    }
}

class SuiviInstallation : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Stockage.ouvrir(context)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val i = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Stockage.noter("Mise à jour installée", true)
            else -> Stockage.noter(
                "Mise à jour refusée : " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty(), false
            )
        }
    }
}

private fun numeros(v: String) = v.split(".").map { p -> p.filter { it.isDigit() }.toIntOrNull() ?: 0 }

fun plusRecente(a: String, b: String): Boolean {
    val x = numeros(a)
    val y = numeros(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
        if (d != 0) return d > 0
    }
    return false
}

/** Le descriptif de la publication, sans la partie « Installation ». */
fun nouveautes(corps: String) = corps.replace("\r", "").substringBefore("\n## Installation").trim().take(1500)

/** La plus recente publication « android-vX.Y.Z » qui contient l'APK, si elle depasse la version installee. */
fun choisir(json: String, actuelle: String, apk: String): NouvelleVersion? {
    val l = JSONArray(json)
    var m: NouvelleVersion? = null
    for (i in 0 until l.length()) {
        val r = l.getJSONObject(i)
        val t = r.optString("tag_name")
        if (r.optBoolean("draft") || !t.startsWith("android-v")) continue
        val v = t.removePrefix("android-v")
        val a = r.optJSONArray("assets") ?: continue
        val f = (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("name") == apk } ?: continue
        if (plusRecente(v, m?.version ?: actuelle)) m = NouvelleVersion(v, f.getString("browser_download_url"), f.optLong("size"), nouveautes(r.optString("body")))
    }
    return m
}

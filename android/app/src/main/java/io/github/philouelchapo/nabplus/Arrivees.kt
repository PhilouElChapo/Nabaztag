package io.github.philouelchapo.nabplus

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

/** Un des deux lieux. position : latitude et longitude, chiffrees ; vide tant que l'emplacement n'est pas enregistre. */
data class Endroit(
    val numero: Int, val nom: String, val phrase: String, val couleur: String, val actif: Boolean = false, val rayon: Int = 200,
    val jingle: String = "", val position: String = "", val precision: Int = 0
)

val ENDROITS = listOf(
    Endroit(1, "Maison", "Bienvenue à la maison !", "green"),
    Endroit(2, "Autre lieu", "Je suis bien arrivé !", "blue")
)

fun ecrireEndroits(l: List<Endroit>): String = JSONArray().apply {
    l.forEach {
        put(JSONObject().put("n", it.numero).put("nom", it.nom).put("phrase", it.phrase).put("couleur", it.couleur).put("actif", it.actif)
            .put("rayon", it.rayon).put("jingle", it.jingle).put("position", it.position).put("precision", it.precision))
    }
}.toString()

/** Toujours les deux lieux, meme si l'enregistrement est absent ou abime. */
fun lireEndroits(s: String): List<Endroit> {
    val a = try { JSONArray(s) } catch (e: Exception) { JSONArray() }
    val lus = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    return ENDROITS.map { d ->
        val o = lus.firstOrNull { it.optInt("n") == d.numero } ?: return@map d
        Endroit(
            d.numero, o.optString("nom", d.nom), o.optString("phrase", d.phrase), o.optString("couleur").takeIf { c -> COULEURS_VENTRE.any { it.first == c } } ?: d.couleur,
            o.optBoolean("actif"), o.optInt("rayon", 200).coerceIn(100, 1000), o.optString("jingle"), o.optString("position"), o.optInt("precision")
        )
    }
}

/** Les sons d'origine du lapin, tries par famille, avec un nom lisible. */
fun nomJingle(cle: String): String {
    Regex("^(\\d)notes?(.+)$").find(cle)?.let { m ->
        val notes = Regex("[A-G]b?\\d").findAll(m.groupValues[2]).joinToString(" ") { it.value }
        return (if (m.groupValues[1] == "1") "1 note" else m.groupValues[1] + " notes") + " ($notes)"
    }
    Regex("^(Chimes|Glock|Vibra)(\\d+)$").find(cle)?.let { m ->
        return mapOf("Chimes" to "Carillon", "Glock" to "Glockenspiel", "Vibra" to "Vibraphone").getValue(m.groupValues[1]) + " " + m.groupValues[2]
    }
    return "Signal " + cle.replace('_', ' ')
}

fun familleJingle(cle: String): String = when {
    cle.startsWith("Chimes") -> "Carillons"
    cle.startsWith("Glock") -> "Glockenspiel"
    cle.startsWith("Vibra") -> "Vibraphone"
    cle.firstOrNull()?.isDigit() == true -> "Notes"
    else -> "Signaux du lapin"
}

private suspend fun <T> Task<T>.attendre(): Result<T> = suspendCancellableCoroutine { s ->
    addOnCompleteListener { t -> if (s.isActive) s.resume(if (t.isSuccessful) Result.success(t.result) else Result.failure(t.exception ?: Exception("annulé"))) }
}

object Arrivees {
    const val FOIS = 10
    /** Pour ne pas saluer deux fois quand la position hesite au bord du cercle. */
    private const val REPOS = 30 * 60_000L

    private fun permis(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun precise(c: Context) = permis(c, Manifest.permission.ACCESS_FINE_LOCATION)
    /** « Toujours autoriser » : indispensable quand l'appli est fermee. */
    fun toujours(c: Context) = precise(c) && (Build.VERSION.SDK_INT < 29 || permis(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    /** Ou est le telephone, maintenant. null : introuvable. */
    @SuppressLint("MissingPermission")
    suspend fun ici(c: Context): Location? {
        if (!precise(c)) return null
        return withTimeoutOrNull(25_000) { LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).attendre().getOrNull() }
    }

    private fun passage(c: Context) = PendingIntent.getBroadcast(
        c, 5, Intent(c, PassageLieu::class.java), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    )

    /** Remet a Android la liste des lieux a surveiller. Rend le probleme, en clair, ou null. */
    @SuppressLint("MissingPermission")
    suspend fun regler(c: Context): String? {
        val g = LocationServices.getGeofencingClient(c)
        val l = if (Extension.ARRIVEES.active) Stockage.endroits.mapNotNull { e -> if (e.actif) Stockage.position(e)?.let { e to it } else null } else emptyList()
        withTimeoutOrNull(10_000) { g.removeGeofences(passage(c)).attendre() }
        if (l.isEmpty()) return null
        if (!toujours(c)) return "Android n'autorise pas la position en permanence"
        val r = GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(l.map { (e, p) ->
            Geofence.Builder().setRequestId(e.numero.toString()).setCircularRegion(p.first, p.second, e.rayon.toFloat())
                .setExpirationDuration(Geofence.NEVER_EXPIRE).setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build()
        }).build()
        val x = withTimeoutOrNull(10_000) { g.addGeofences(r, passage(c)).attendre() }
        return if (x?.isSuccess == true) null else "Android n'a pas pris en compte les lieux : vérifie que la localisation du téléphone est allumée"
    }

    /** Lumieres, phrase, puis musique. essai : a la demande, sans attendre le repos. */
    suspend fun jouer(e: Endroit, essai: Boolean = false): Reponse {
        val maintenant = System.currentTimeMillis()
        if (!essai && maintenant - Stockage.derniereArrivee(e.numero) < REPOS) return non(e, "déjà salué il y a moins d'une demi-heure")
        var etat = Terrier.etat()
        // en arrivant, le telephone passe souvent de la 4G au Wi-Fi
        if (!essai) repeat(2) { if (!etat.enLigne) { delay(10_000); etat = Terrier.etat() } }
        if (!etat.enLigne) return non(e, etat.erreur ?: "lapin injoignable")
        if (etat.endormi) return non(e, "le lapin dort, il ne dit rien")
        Stockage.noter("Arrivée : ${e.nom}", true)
        val teinte = "#%06x".format(COULEURS_VENTRE.first { it.first == e.couleur }.third and 0xFFFFFF)
        var r = Terrier.serie(listOf("left", "middle", "right").associateWith { teinte }, 1, FOIS)
        if (r.ok && !essai) Stockage.saluer(e.numero, maintenant)
        if (e.phrase.isNotBlank()) { val d = Terrier.dire(e.phrase); if (!d.ok) return d; r = d }
        if (e.jingle.isNotEmpty()) {
            if (e.phrase.isNotBlank()) Terrier.attendreSilence()
            r = Terrier.jingle(e.jingle)
        }
        return r
    }

    private fun non(e: Endroit, pourquoi: String): Reponse {
        Stockage.noter("Arrivée ${e.nom} : $pourquoi", false)
        return Reponse(-1, pourquoi.replaceFirstChar { it.uppercase() })
    }
}

/** Android signale l'entree dans un des cercles. */
class PassageLieu : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Stockage.ouvrir(context)
        val v = GeofencingEvent.fromIntent(intent) ?: return
        if (v.hasError()) { Stockage.noter("Lieux : " + GeofenceStatusCodes.getStatusCodeString(v.errorCode), false); return }
        if (v.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        v.triggeringGeofences.orEmpty().forEach { g ->
            if (!lancerEnFond(context, "arrivee", g.requestId)) Stockage.noter("Arrivée : Android a refusé de démarrer", false)
        }
    }
}

/** Android oublie les lieux au redemarrage du telephone et a la mise a jour de l'appli. */
class Redemarrage : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Stockage.ouvrir(context)
        Veille.regler(context)
        if (!Extension.ARRIVEES.active) return
        val fin = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { withTimeoutOrNull(9_000) { Arrivees.regler(context) }?.let { Stockage.noter(it, false) } } finally { fin.finish() }
        }
    }
}

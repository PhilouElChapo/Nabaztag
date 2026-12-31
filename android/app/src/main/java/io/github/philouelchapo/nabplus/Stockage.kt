package io.github.philouelchapo.nabplus

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Chiffre les clefs saisies dans l'appli avec une clef qui ne quitte pas le coffre d'Android. */
private object Coffre {
    private const val ALIAS = "nabplus"

    private fun clef(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return g.generateKey()
    }

    fun chiffrer(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, clef()) }
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }

    fun lire(s: String): String = try {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, clef(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12))
    } catch (e: Exception) {
        ""
    }
}

data class Station(val nom: String, val cle: String = "", val url: String = "")

/** Ordre alphabetique, accents et majuscules ignores. */
fun classer(l: List<Station>): List<Station> {
    val c = java.text.Collator.getInstance(Locale.FRANCE).apply { strength = java.text.Collator.PRIMARY }
    return l.sortedWith { a, b -> c.compare(a.nom, b.nom) }
}

data class Entree(val quand: Long, val quoi: String, val ok: Boolean) {
    val heure: String get() = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(Date(quand))
}

enum class Apparence(val texte: String) { AUTO("Automatique"), CLAIR("Clair"), SOMBRE("Sombre") }

enum class EtatOreille(val texte: String) { OK("OK"), PANNE("En panne") }

/** Reglages, radios favorites et journal, gardes sur le telephone. */
object Stockage {
    private lateinit var p: SharedPreferences

    fun ouvrir(c: Context) {
        if (!::p.isInitialized) p = c.applicationContext.getSharedPreferences("nabplus", Context.MODE_PRIVATE)
    }

    var jeton: String
        get() = p.getString("jeton", "").orEmpty().let { if (it.isEmpty()) "" else Coffre.lire(it) }
        set(v) = p.edit().putString("jeton", if (v.isBlank()) "" else Coffre.chiffrer(v.trim())).apply()

    var ia: Ia
        get() = Ia.entries.firstOrNull { it.name == p.getString("ia", "") } ?: Ia.CLAUDE
        set(v) = p.edit().putString("ia", v.name).apply()

    fun clefIa(i: Ia): String = p.getString("clef_${i.name}", "").orEmpty().let { if (it.isEmpty()) "" else Coffre.lire(it) }

    fun garderClefIa(i: Ia, v: String) = p.edit().putString("clef_${i.name}", if (v.isBlank()) "" else Coffre.chiffrer(v.trim())).apply()

    fun modeleIa(i: Ia): String = p.getString("modele_${i.name}", "").orEmpty().ifEmpty { i.modele }

    fun garderModeleIa(i: Ia, v: String) = p.edit().putString("modele_${i.name}", v.trim()).apply()

    /** Deja reglee avant l'arrivee des extensions : elle reste active. */
    fun extension(e: Extension): Boolean = p.getBoolean("ext_${e.name}", when (e) {
        Extension.TELLDUS -> p.contains("telldus")
        Extension.TASKER -> p.contains("clef_tasker")
        Extension.ARRIVEES, Extension.AUTRE, Extension.HOME, Extension.TUYA, Extension.OPTIMUS, Extension.LIBRE -> false
    })

    fun activerExtension(e: Extension, v: Boolean) = p.edit().putBoolean("ext_${e.name}", v).apply()

    fun jetonMaison(s: Source): String = p.getString(s.name.lowercase(), "").orEmpty().let { if (it.isEmpty()) "" else Coffre.lire(it) }

    fun garderJetonMaison(s: Source, v: String) = p.edit().putString(s.name.lowercase(), if (v.isBlank()) "" else Coffre.chiffrer(v.trim())).apply()

    var adresseHome: String
        get() = p.getString("adresse_home", "").orEmpty().let { if (it.isEmpty()) "" else Coffre.lire(it) }
        set(v) = p.edit().putString("adresse_home", if (v.isBlank()) "" else Coffre.chiffrer(v.trim())).apply()

    /** Adresses et jetons de l'extension « Autre », chiffres ensemble. */
    var autres: List<Autre>
        get() = p.getString("autres", "").orEmpty().let { if (it.isEmpty()) emptyList() else lireAutres(Coffre.lire(it)) }
        set(v) = p.edit().putString("autres", if (v.isEmpty()) "" else Coffre.chiffrer(ecrireAutres(v))).apply()

    /** Adresse complete, code compris : elle vaut un mot de passe. */
    var adresseOptimus: String
        get() = p.getString("optimus", "").orEmpty().let { if (it.isEmpty()) "" else Coffre.lire(it) }
        set(v) = p.edit().putString("optimus", if (v.isBlank()) "" else Coffre.chiffrer(v.trim())).remove("optimus_envoye").apply()

    /** Empreinte du dernier tableau envoye a Optimus. */
    var optimusEnvoye: String
        get() = p.getString("optimus_envoye", "").orEmpty()
        set(v) = p.edit().putString("optimus_envoye", v).apply()

    var fiches: List<Fiche>
        get() = lireFiches(p.getString("fiches", "[]").orEmpty())
        set(v) = p.edit().putString("fiches", ecrireFiches(v)).remove("appareils").apply()

    /** Vrai au depart : aucun appareil de la maison ne bouge sans un « oui » sur le telephone. */
    var toujoursConfirmer: Boolean
        get() = p.getBoolean("toujours_confirmer", true)
        set(v) = p.edit().putBoolean("toujours_confirmer", v).apply()

    var endroits: List<Endroit>
        get() = lireEndroits(p.getString("endroits", "[]").orEmpty())
        set(v) = p.edit().putString("endroits", ecrireEndroits(v)).apply()

    fun chiffrerPosition(latitude: Double, longitude: Double): String = Coffre.chiffrer("$latitude;$longitude")

    fun position(e: Endroit): Pair<Double, Double>? =
        (if (e.position.isEmpty()) "" else Coffre.lire(e.position)).split(";").mapNotNull { it.toDoubleOrNull() }.let { if (it.size == 2) it[0] to it[1] else null }

    fun derniereArrivee(n: Int): Long = p.getLong("arrivee_$n", 0)
    fun saluer(n: Int, quand: Long) = p.edit().putLong("arrivee_$n", quand).apply()

    /** Combien de fois « Toujours autoriser » a ete demande : Android ne repose plus la question apres deux refus. */
    var positionDemandes: Int
        get() = p.getInt("position_demandes", 0)
        set(v) = p.edit().putInt("position_demandes", v).apply()

    /** Sons d'origine du lapin, gardes pour les avoir sans attendre. */
    var jingles: List<String>
        get() = lireJingles(p.getString("jingles", "[]").orEmpty())
        set(v) = p.edit().putString("jingles", JSONArray(v).toString()).apply()

    /** Prevenir quand le lapin est deconnecte. */
    var veille: Boolean
        get() = p.getBoolean("veille", true)
        set(v) = p.edit().putBoolean("veille", v).remove("veille_echecs").remove("veille_prevenu").apply()

    var suivi: Suivi
        get() = Suivi(p.getInt("veille_echecs", 0), p.getBoolean("veille_prevenu", false))
        set(v) = p.edit().putInt("veille_echecs", v.echecs).putBoolean("veille_prevenu", v.prevenu).apply()

    /** Combien de fois l'autorisation des notifications a ete demandee. */
    var notifDemandes: Int
        get() = p.getInt("notif_demandes", 0)
        set(v) = p.edit().putInt("notif_demandes", v).apply()

    /** Derniere couleur de respiration choisie ici, pour la montrer. */
    var respiration: String
        get() = p.getString("respiration", "").orEmpty()
        set(v) = p.edit().putString("respiration", v).apply()

    var signal: Signal
        get() = Signal.entries.firstOrNull { it.name == p.getString("signal", "") } ?: Signal.VOIX
        set(v) = p.edit().putString("signal", v.name).apply()

    var secondesEcoute: Int
        get() = p.getInt("ecoute", 8)
        set(v) = p.edit().putInt("ecoute", v).apply()

    /** Tiree au hasard a la premiere lecture ; sans elle, aucune autre appli ne peut faire ecouter le lapin. */
    val clefTasker: String
        get() = p.getString("clef_tasker", null) ?: java.util.UUID.randomUUID().toString().replace("-", "").take(16)
            .also { p.edit().putString("clef_tasker", it).apply() }

    var prenom: String
        get() = p.getString("prenom", "").orEmpty()
        set(v) = p.edit().putString("prenom", v.trim()).apply()

    var maxMots: Int
        get() = p.getInt("mots", 25)
        set(v) = p.edit().putInt("mots", v).apply()

    var lieu: Lieu
        get() = Lieu(p.getString("lieu", "Paris").orEmpty(), p.getString("lat", null)?.toDoubleOrNull() ?: 48.8566, p.getString("lon", null)?.toDoubleOrNull() ?: 2.3522)
        set(v) = p.edit().putString("lieu", v.nom).putString("lat", v.lat.toString()).putString("lon", v.lon.toString()).apply()

    val lieuChoisi: Boolean get() = p.contains("lieu")

    var mac: String
        get() = p.getString("mac", "").orEmpty()
        set(v) = p.edit().putString("mac", v.lowercase().filter { it in "0123456789abcdef" }).remove("veille_echecs").remove("veille_prevenu").apply()

    var nomLapin: String
        get() = p.getString("nom", "").orEmpty()
        set(v) = p.edit().putString("nom", v).apply()

    var oreilleGauche: EtatOreille
        get() = etat("og")
        set(v) = p.edit().putString("og", v.name).apply()

    var oreilleDroite: EtatOreille
        get() = etat("od")
        set(v) = p.edit().putString("od", v.name).apply()

    private fun etat(k: String) = if (p.getString(k, "") == EtatOreille.PANNE.name) EtatOreille.PANNE else EtatOreille.OK

    var apparence: Apparence
        get() = Apparence.entries.firstOrNull { it.name == p.getString("apparence", "") } ?: Apparence.AUTO
        set(v) = p.edit().putString("apparence", v.name).apply()

    var dureeRadio: Int
        get() = p.getInt("duree", 10)
        set(v) = p.edit().putInt("duree", v).apply()

    /** Derniere radio ecoutee : c'est elle que propose l'Accueil. */
    var derniereRadio: String
        get() = p.getString("derniere", "").orEmpty()
        set(v) = p.edit().putString("derniere", v).apply()

    /** Liste des radios du Terrier, gardee pour l'avoir sans attendre. */
    var toutesRadios: List<Station>
        get() = lireStations(p.getString("radios", "[]").orEmpty())
        set(v) = p.edit().putString("radios", JSONArray().apply { v.forEach { put(JSONObject().put("key", it.cle).put("name", it.nom)) } }.toString()).apply()

    var favoris: List<Station>
        get() {
            val s = p.getString("favoris", null) ?: return classer(listOf(
                Station("France Musique", url = "https://icecast.radiofrance.fr/francemusique-midfi.mp3"),
                Station("RTL2", cle = "rtl2"),
                Station("franceinfo", url = "https://icecast.radiofrance.fr/franceinfo-midfi.mp3"),
                Station("FIP", url = "https://icecast.radiofrance.fr/fip-midfi.mp3"),
            ))
            val a = JSONArray(s)
            return classer((0 until a.length()).map { a.getJSONObject(it) }
                .map { Station(it.getString("n"), it.optString("c"), it.optString("u")) })
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("n", it.nom).put("c", it.cle).put("u", it.url)) }
            p.edit().putString("favoris", a.toString()).apply()
        }

    @Synchronized
    fun noter(quoi: String, ok: Boolean) {
        val a = JSONArray()
        a.put(JSONObject().put("t", System.currentTimeMillis()).put("q", quoi.take(300)).put("o", ok))
        journal().take(199).forEach { a.put(JSONObject().put("t", it.quand).put("q", it.quoi).put("o", it.ok)) }
        p.edit().putString("journal", a.toString()).apply()
    }

    fun journal(): List<Entree> {
        val a = JSONArray(p.getString("journal", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Entree(it.getLong("t"), it.getString("q"), it.getBoolean("o")) }
    }

    fun viderJournal() = p.edit().remove("journal").apply()
}

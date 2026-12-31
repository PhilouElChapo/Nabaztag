package io.github.philouelchapo.nabplus

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Stockage.ouvrir(this)
        Avis.creer(this)                                   // les categories existent des la premiere ouverture : leur son se regle dans Android
        Veille.regler(this)
        setContent {
            var apparence by remember { mutableStateOf(Stockage.apparence) }
            val sombre = when (apparence) {
                Apparence.AUTO -> isSystemInDarkTheme()
                Apparence.CLAIR -> false
                Apparence.SOMBRE -> true
            }
            // icones de l'heure et de la batterie lisibles, meme si le choix differe de celui du telephone
            LaunchedEffect(sombre) {
                val vide = android.graphics.Color.TRANSPARENT
                val style = if (sombre) SystemBarStyle.dark(vide) else SystemBarStyle.light(vide, vide)
                enableEdgeToEdge(style, style)
            }
            ThemeNab(sombre) { Appli(apparence) { apparence = it; Stockage.apparence = it } }
        }
    }

    override fun onStart() { super.onStart(); Confirmation.visible = true }
    override fun onStop() { Confirmation.visible = false; super.onStop() }

    override fun onResume() {
        super.onResume()
        reprises++
    }
}

/** Compte les retours dans l'appli : a chacun, on relit l'etat du lapin et les mises a jour. */
internal var reprises by mutableIntStateOf(0)

/** Couleurs du fond d'ecran (Android 12 et plus), sinon le violet du logo. */
@Composable
fun ThemeNab(sombre: Boolean, contenu: @Composable () -> Unit) {
    val c = LocalContext.current
    val couleurs = when {
        Build.VERSION.SDK_INT >= 31 -> if (sombre) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
        sombre -> darkColorScheme(primary = Color(0xFFCBB6FF), secondary = Color(0xFFFFB77A))
        else -> lightColorScheme(primary = Color(0xFF6D3FE0), secondary = Color(0xFF9A4A00), background = Color(0xFFF6F3FF), surface = Color(0xFFF6F3FF))
    }
    MaterialTheme(colorScheme = couleurs, content = contenu)
}

/** Ce que les ecrans partagent : etat du lapin, messages, commandes en cours. */
class Pilote(private val portee: CoroutineScope, val messages: SnackbarHostState) {
    var etat by mutableStateOf<EtatLapin?>(null)
    var occupe by mutableStateOf(false)
    var nouvelle by mutableStateOf<NouvelleVersion?>(null)
    var progres by mutableStateOf<Float?>(null)
    /** Fenetre de mise a jour ouverte, et ce qu'elle doit dire (autorisation, echec). */
    var montrerMaj by mutableStateOf(false)
    /** Une extension « maison » est active : son onglet se montre. */
    var maison by mutableStateOf(Maison.active)
    var messageMaj by mutableStateOf<String?>(null)
    var attendAutorisation = false
    private var remise = ""
    private var derniereRecherche = 0L

    /** A l'ouverture et a chaque retour, au plus toutes les 10 minutes. « Plus tard » vaut jusqu'au prochain demarrage. */
    suspend fun chercherMaj() {
        val t = System.currentTimeMillis()
        if (progres != null || t - derniereRecherche < 600_000) return
        derniereRecherche = t
        nouvelle = MiseAJour.chercher() ?: nouvelle
        nouvelle?.let { if (it.version != remise) montrerMaj = true }
    }

    fun plusTard() {
        remise = nouvelle?.version.orEmpty()
        montrerMaj = false
        messageMaj = null
    }
    var journal by mutableStateOf(Stockage.journal())

    val pret get() = Stockage.jeton.isNotEmpty() && Stockage.mac.isNotEmpty()

    fun lancer(succes: String? = null, relire: Boolean = false, action: suspend () -> Reponse) {
        if (occupe) return
        portee.launch {
            if (!pret) {
                messages.showSnackbar("Saisis d'abord ton jeton dans l'onglet Lapin")
                return@launch
            }
            occupe = true
            val r = try { action() } finally { occupe = false }
            journal = Stockage.journal()
            if (r.ok && relire) actualiser()
            val m = if (!r.ok) (if (r.code == -1) r.corps else r.erreur) else succes
            if (m != null) messages.showSnackbar(m)
        }
    }

    fun faire(action: suspend () -> Unit) = portee.launch { action() }

    suspend fun actualiser() {
        etat = if (pret) Terrier.etat() else null
    }
}

@Composable
internal fun Appli(apparence: Apparence, choisirApparence: (Apparence) -> Unit) {
    val portee = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    val p = remember { Pilote(portee, messages) }
    var onglet by rememberSaveable { mutableIntStateOf(if (Stockage.jeton.isEmpty()) 3 else 0) }

    val c = LocalContext.current
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) p.faire { p.messages.showSnackbar("Sans notifications, le lapin ne pourra pas te demander confirmation quand l'appli est fermée") }
    }
    LaunchedEffect(Unit) { Confirmation.proposer(c) { notifications.launch(it) } }
    LaunchedEffect(reprises) { p.actualiser() }
    LaunchedEffect(reprises) {
        val v = p.nouvelle
        if (p.attendAutorisation && v != null && MiseAJour.autorisee(c)) p.faire { mettreAJour(c, p, v) } else p.chercherMaj()
    }
    if (p.montrerMaj) p.nouvelle?.let { v -> FenetreMaj(p, v) { p.faire { mettreAJour(c, p, v) } } }

    val onglets = listOf(
        "Accueil" to Icons.Filled.Home, "Radio" to Icons.Filled.PlayArrow,
        "Corps" to null, "Lapin" to Icons.Filled.Settings, "Maison" to null
    )
    val ordre = if (p.maison) listOf(0, 1, 2, 4, 3) else listOf(0, 1, 2, 3)
    if (onglet !in ordre) onglet = 3
    val question by Confirmation.attente.collectAsState()
    question?.let { q -> FenetreConfirmation(q.quoi) { Confirmation.repondre(q.id, it) } }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(messages) },
        bottomBar = {
            Column {
            BarreInfo(p)
            NavigationBar {
                ordre.forEach { i ->
                    val (nom, icone) = onglets[i]
                    NavigationBarItem(
                        selected = onglet == i, onClick = { onglet = i },
                        icon = {
                            if (icone != null) Icon(icone, null)
                            else if (i == 4) Icon(painterResource(R.drawable.ic_maison), null)
                            else Icon(painterResource(R.drawable.ic_lapin_blanc), null, Modifier.size(24.dp), tint = Color.Unspecified)
                        }, label = { Text(nom, maxLines = 1, softWrap = false) }
                    )
                }
            }
            }
        }
    ) { marges ->
        Column(Modifier.padding(marges).imePadding()) {
            when (onglet) {
                0 -> EcranAccueil(p)
                1 -> EcranRadio(p)
                2 -> EcranCorps(p)
                4 -> EcranMaison(p)
                else -> EcranLapin(p, apparence, choisirApparence)
            }
        }
    }
}

suspend fun mettreAJour(c: android.content.Context, p: Pilote, v: NouvelleVersion) {
    if (p.progres != null) return
    p.montrerMaj = true
    p.attendAutorisation = false
    p.messageMaj = null
    if (!MiseAJour.autorisee(c)) {
        p.messageMaj = "Autorise Nabaztag+ à installer des applis, puis reviens ici : la mise à jour reprendra seule."
        p.attendAutorisation = true
        MiseAJour.demanderAutorisation(c)
        return
    }
    p.progres = 0f
    val e = MiseAJour.installer(c, v) { p.progres = it }
    p.progres = null
    p.journal = Stockage.journal()
    p.messageMaj = e ?: "Téléchargée. Réponds à la demande d'installation d'Android."
}

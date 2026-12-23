package io.github.philouelchapo.nabplus

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
}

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

    LaunchedEffect(Unit) { p.actualiser() }
    LaunchedEffect(Unit) {
        p.nouvelle = MiseAJour.chercher()
    }

    val onglets = listOf(
        "Accueil" to Icons.Filled.Home, "Radio" to Icons.Filled.PlayArrow,
        "Corps" to null, "Lapin" to Icons.Filled.Settings
    )
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(messages) },
        bottomBar = {
            Column {
            BarreInfo(p)
            NavigationBar {
                onglets.forEachIndexed { i, (nom, icone) ->
                    NavigationBarItem(
                        selected = onglet == i, onClick = { onglet = i },
                        icon = {
                            if (icone != null) Icon(icone, null)
                            else Icon(painterResource(R.drawable.ic_lapin_blanc), null, Modifier.size(28.dp), tint = Color.Unspecified)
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
                else -> EcranLapin(p, apparence, choisirApparence)
            }
        }
    }
}

suspend fun mettreAJour(c: android.content.Context, p: Pilote, v: NouvelleVersion) {
    if (p.progres != null) return
    if (!MiseAJour.autorisee(c)) {
        p.messages.showSnackbar("Autorise l'installation, puis reviens toucher « Mettre à jour »")
        MiseAJour.demanderAutorisation(c)
        return
    }
    p.progres = 0f
    val e = MiseAJour.installer(c, v) { p.progres = it }
    p.progres = null
    p.journal = Stockage.journal()
    if (e != null) p.messages.showSnackbar(e)
}

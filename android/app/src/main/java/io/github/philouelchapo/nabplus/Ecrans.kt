package io.github.philouelchapo.nabplus

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
private fun Page(contenu: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp), content = contenu
)

@Composable
private fun Carte(titre: String? = null, contenu: @Composable ColumnScope.() -> Unit) = Card(
    Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (titre != null) Text(titre, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        contenu()
    }
}

@Composable
private fun Alerte(texte: String) = Text(
    texte,
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
    color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium
)

private fun panne() = when {
    Stockage.oreilleGauche == EtatOreille.PANNE && Stockage.oreilleDroite == EtatOreille.PANNE -> "Les deux oreilles sont en panne : aucun mouvement, pas de tai-chi"
    Stockage.oreilleDroite == EtatOreille.PANNE -> "Oreille droite en panne : elle ne bouge plus, pas de tai-chi"
    Stockage.oreilleGauche == EtatOreille.PANNE -> "Oreille gauche en panne : elle ne bouge plus, pas de tai-chi"
    else -> null
}

/** Barre d'info : ce qui se passe et depuis combien de temps. */
@Composable
fun BarreInfo(p: Pilote) {
    val etape by Terrier.etape.collectAsState()
    val pr = p.progres
    val quoi = when {
        pr != null && pr >= 1f -> "Mise à jour téléchargée, Android prépare l'installation"
        pr != null -> "Téléchargement de la mise à jour : ${(pr * 100).roundToInt()} %"
        else -> etape
    }
    if (quoi == null && !p.occupe) return
    var secondes by remember { mutableIntStateOf(0) }
    LaunchedEffect(quoi) { secondes = 0; while (true) { delay(1000); secondes++ } }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer)) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            (quoi ?: "En cours") + if (secondes > 0) " ($secondes s)" else "",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

// ------------------------------------------------------------------ Accueil

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranAccueil(p: Pilote) = Page {
    val c = LocalContext.current
    p.nouvelle?.let { v ->
        Carte("Version ${v.version} disponible") {
            val pr = p.progres
            if (pr != null) LinearProgressIndicator(progress = { pr }, modifier = Modifier.fillMaxWidth())
            else {
                if (v.notes.isNotEmpty()) Text(v.notes, style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { p.faire { mettreAJour(c, p, v) } }) { Text("Mettre à jour") }
                    TextButton(onClick = { p.nouvelle = null }) { Text("Plus tard") }
                }
            }
        }
    }

    val e = p.etat
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.lapin), null, Modifier.size(80.dp).alpha(if (e?.enLigne == true && !e.endormi) 1f else .5f))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(Stockage.nomLapin.ifEmpty { "Mon lapin" }, style = MaterialTheme.typography.labelLarge)
                Text(
                    when {
                        e == null -> if (p.pret) "Je le cherche…" else "A configurer"
                        !e.enLigne -> "Injoignable"
                        e.endormi -> "Endormi"
                        else -> "Eveillé"
                    },
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
                )
                if (e?.erreur != null) Text(e.erreur, style = MaterialTheme.typography.bodySmall)
                else if (e?.volume != null) Text("Volume ${e.volume} %", style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(onClick = { p.faire { p.etat = null; p.actualiser() } }, Modifier.align(Alignment.End).padding(end = 8.dp, bottom = 4.dp)) {
            Icon(Icons.Filled.Refresh, null, Modifier.padding(end = 6.dp))
            Text("Actualiser")
        }
    }
    var texte by rememberSaveable { mutableStateOf("") }
    Carte("Faire parler") {
        OutlinedTextField(texte, { texte = it }, Modifier.fillMaxWidth(), placeholder = { Text("Le café est prêt !") }, minLines = 2)
        Button(onClick = { p.lancer { Terrier.dire(texte) } }, enabled = texte.isNotBlank() && !p.occupe) { Text("Dire") }
    }

    Carte("Actions rapides") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val dort = e?.endormi == true
            FilledTonalButton(onClick = { p.lancer(relire = true) { Terrier.dormir(!dort) } }) { Text(if (dort) "Réveiller" else "Dodo") }
            listOf("joke" to "Blague", "compliment" to "Compliment", "time" to "Heure", "horoscope" to "Horoscope", "news" to "Infos", "weather" to "Météo")
                .forEach { (k, n) -> FilledTonalButton(onClick = { p.lancer { Terrier.maintenant(k, n) } }) { Text(n) } }
            Stockage.favoris.let { f -> f.firstOrNull { it.nom == Stockage.derniereRadio } ?: f.firstOrNull() }?.let { s ->
                FilledTonalButton(onClick = { ecouterRadio(c, p, s, Stockage.dureeRadio) }) { Text("♪ ${s.nom}") }
            }
        }
    }
    panne()?.let { Alerte(it) }
}

private fun ecouterRadio(c: android.content.Context, p: Pilote, s: Station, minutes: Int) =
    p.lancer(if (minutes > 0) "${s.nom} : arrêt dans $minutes min" else s.nom) {
        Terrier.radio(s).also { if (it.ok) { ArretRadio.dans(c, minutes); Stockage.derniereRadio = s.nom } }
    }

// ------------------------------------------------------------------ Radio

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranRadio(p: Pilote) {
    val c = LocalContext.current
    var duree by remember { mutableIntStateOf(Stockage.dureeRadio) }
    var favoris by remember { mutableStateOf(Stockage.favoris) }
    var ajout by remember { mutableStateOf(false) }
    Page {
        Carte("Arrêt automatique") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 10, 30, 60, 0).forEach { d ->
                    FilterChip(duree == d, { duree = d; Stockage.dureeRadio = d }, { Text(if (d == 0) "Jamais" else "$d min") })
                }
            }
            Button(onClick = { ArretRadio.dans(c, 0); p.lancer("Radio arrêtée") { Terrier.arreterRadio() } }) { Text("Arrêter la radio") }
        }
        Carte("Radios favorites") {
            favoris.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.nom, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = { favoris = favoris - s; Stockage.favoris = favoris }) { Icon(Icons.Filled.Delete, "Retirer ${s.nom}") }
                    IconButton(onClick = { ecouterRadio(c, p, s, duree) }) { Icon(Icons.Filled.PlayArrow, "Ecouter ${s.nom} sur le lapin") }
                }
            }
            OutlinedButton(onClick = { ajout = true }) { Text("Ajouter une station ou un flux") }
        }
        var volume by remember(p.etat?.volume) { mutableFloatStateOf((p.etat?.volume ?: 70).toFloat()) }
        Carte("Volume : ${volume.roundToInt()} %") {
            Slider(volume, { volume = it }, valueRange = 0f..100f, onValueChangeFinished = { p.lancer(relire = true) { Terrier.volume(volume.roundToInt()) } })
            Text("La molette à l'arrière du lapin passe avant ce réglage.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (ajout) AjoutStation({ ajout = false }) { favoris = classer(favoris + it); Stockage.favoris = favoris; ajout = false }
}

@Composable
internal fun AjoutStation(fermer: () -> Unit, connues: List<Station>? = null, ajouter: (Station) -> Unit) {
    var nom by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var stations by remember { mutableStateOf(connues) }
    LaunchedEffect(Unit) { if (connues == null) stations = Terrier.stations() }
    AlertDialog(
        onDismissRequest = fermer,
        title = { Text("Ajouter une radio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nom, { nom = it }, label = { Text("Nom ou recherche") }, singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("Adresse du flux (facultatif)") }, singleLine = true)
                val l = stations
                when {
                    l == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    l.isEmpty() -> Text("Liste du Terrier indisponible : saisis un nom et une adresse.")
                    else -> LazyColumn(Modifier.weight(1f, false).heightIn(max = 260.dp)) {
                        items(l.filter { it.nom.contains(nom, true) }) { s ->
                            Text(s.nom, Modifier.fillMaxWidth().clickable { ajouter(s) }.padding(vertical = 14.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { ajouter(Station(nom.trim(), url = url.trim())) }, enabled = nom.isNotBlank() && url.startsWith("http")) { Text("Ajouter le flux") }
        },
        dismissButton = { TextButton(onClick = fermer) { Text("Annuler") } }
    )
}

// ------------------------------------------------------------------ Oreilles et lumieres

private val COULEURS = listOf(
    "Rouge" to 0xFFFF1A1A, "Orange" to 0xFFFF7F00, "Jaune" to 0xFFFFD400, "Vert" to 0xFF00C853,
    "Cyan" to 0xFF00B8D4, "Bleu" to 0xFF2979FF, "Violet" to 0xFF7B3FE4, "Rose" to 0xFFFF4FA0, "Blanc" to 0xFFFFFFFF
)

private fun hex(v: Long) = "#%06x".format(v and 0xFFFFFF)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Palette(choix: Long, choisir: (Long) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        COULEURS.forEach { (nom, v) ->
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(if (choix == v) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                    .clickable { choisir(v) }.semantics { contentDescription = nom },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(if (choix == v) 36.dp else 44.dp).clip(CircleShape).background(Color(v))) }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranCorps(p: Pilote) = Page {
    val okG = Stockage.oreilleGauche == EtatOreille.OK
    val okD = Stockage.oreilleDroite == EtatOreille.OK
    var g by rememberSaveable { mutableFloatStateOf(0f) }
    var d by rememberSaveable { mutableFloatStateOf(0f) }
    fun bouger(x: Int, y: Int) {
        g = x.toFloat(); d = y.toFloat()
        p.lancer { Terrier.oreilles(x, y) }
    }
    Carte("Oreilles") {
        Text("Gauche : ${if (okG) "${g.roundToInt()}" else "en panne"}")
        Slider(g, { g = it }, valueRange = 0f..16f, steps = 15, enabled = okG)
        Text("Droite : ${if (okD) "${d.roundToInt()}" else "en panne"}")
        Slider(d, { d = it }, valueRange = 0f..16f, steps = 15, enabled = okD)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { bouger(g.roundToInt(), d.roundToInt()) }, enabled = okG || okD) { Text("Envoyer") }
            FilledTonalButton(onClick = { bouger(0, 0) }, enabled = okG || okD) { Text("Dressées") }
            FilledTonalButton(onClick = { bouger(10, 10) }, enabled = okG || okD) { Text("Couchées") }
            FilledTonalButton(onClick = { p.lancer { Terrier.taichi() } }, enabled = okG && okD) { Text("Tai-chi") }
        }
        panne()?.let { Alerte(it) }
    }
    var couleur by rememberSaveable { mutableStateOf(0xFF7B3FE4) }
    var niveau by rememberSaveable { mutableFloatStateOf(40f) }
    Carte("Lumières") {
        Palette(couleur) { couleur = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { p.lancer { Terrier.lumieres(hex(couleur)) } }) { Text("Allumer") }
            FilledTonalButton(onClick = { p.lancer { Terrier.eteindreVentre() } }) { Text("Eteindre") }
        }
        Text("Veilleuse : ${niveau.roundToInt()} %")
        Slider(niveau, { niveau = it }, valueRange = 5f..100f)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { p.lancer { Terrier.veilleuse(true, hex(couleur), niveau.roundToInt()) } }) { Text("Allumer la veilleuse") }
            OutlinedButton(onClick = { p.lancer { Terrier.veilleuse(false, "", 0) } }) { Text("L'éteindre") }
        }
    }
}

// ------------------------------------------------------------------ Lapin, reglages, journal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranLapin(p: Pilote, apparence: Apparence, choisirApparence: (Apparence) -> Unit) = Page {
    val c = LocalContext.current
    val liens = LocalUriHandler.current
    var jeton by remember { mutableStateOf("") }
    var voir by remember { mutableStateOf(false) }
    var enregistre by remember { mutableStateOf(Stockage.jeton.isNotEmpty()) }
    var trouves by remember { mutableStateOf<List<Lapin>>(emptyList()) }
    fun choisir(l: Lapin) {
        Stockage.mac = l.mac
        Stockage.nomLapin = l.nom
        trouves = emptyList()
        p.faire { p.actualiser(); p.messages.showSnackbar("${l.nom} est relié") }
    }

    Carte("Connexion au Terrier") {
        OutlinedTextField(
            jeton, { jeton = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(if (enregistre) "Jeton enregistré (saisir pour remplacer)" else "Jeton du Terrier") },
            visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { voir = !voir }) {
                    Icon(painterResource(if (voir) R.drawable.oeil_barre else R.drawable.oeil), if (voir) "Masquer le jeton" else "Voir le jeton")
                }
            }
        )
        Text("Sur le site du Terrier : Paramètres, puis Intégrations. Il faut le droit d'écriture.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = jeton.isNotBlank() || enregistre, onClick = {
            p.faire {
                if (jeton.isNotBlank()) Stockage.jeton = jeton
                val (r, l) = Terrier.lapins()
                when {
                    !r.ok -> p.messages.showSnackbar(r.erreur)
                    l.isEmpty() -> p.messages.showSnackbar("Aucun lapin sur ce compte")
                    l.size == 1 -> choisir(l[0])
                    else -> trouves = l
                }
                if (r.ok) { jeton = ""; enregistre = true }
            }
        }) { Text("Relier mon lapin") }
        trouves.forEach { l -> OutlinedButton(onClick = { choisir(l) }, Modifier.fillMaxWidth()) { Text("${l.nom} (${if (l.enLigne) "en ligne" else "hors ligne"})") } }
    }

    Carte("Apparence") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Apparence.entries.forEach { a -> FilterChip(apparence == a, { choisirApparence(a) }, { Text(a.texte) }) }
        }
        if (apparence == Apparence.AUTO) Text("Suit le réglage du téléphone.", style = MaterialTheme.typography.bodySmall)
    }

    var og by remember { mutableStateOf(Stockage.oreilleGauche == EtatOreille.PANNE) }
    var od by remember { mutableStateOf(Stockage.oreilleDroite == EtatOreille.PANNE) }
    Carte("Pannes du lapin") {
        Interrupteur("Oreille gauche en panne", og) { og = it; Stockage.oreilleGauche = if (it) EtatOreille.PANNE else EtatOreille.OK }
        Interrupteur("Oreille droite en panne", od) { od = it; Stockage.oreilleDroite = if (it) EtatOreille.PANNE else EtatOreille.OK }
        Text(
            "L'appli n'envoie plus aucun mouvement à une oreille en panne et bloque le tai-chi. Le Terrier, lui, peut encore la bouger (réveil, sommeil).",
            style = MaterialTheme.typography.bodySmall
        )
    }

    var reponse by remember { mutableStateOf("") }
    Carte("Test du micro") {
        Text("Appuie, attends le signal du lapin, puis parle pendant 5 secondes.", style = MaterialTheme.typography.bodyMedium)
        Button(enabled = !p.occupe, onClick = { reponse = ""; p.lancer { Terrier.ecouter(5).also { reponse = "${it.code} ${it.corps}" } } }) { Text("Ecouter par le lapin") }
        if (reponse.isNotEmpty()) SelectionContainer { Text(reponse, style = MaterialTheme.typography.bodySmall) }
    }

    if (!BuildConfig.PLAY_STORE) {
        Carte("Mises à jour") {
            Text("Version ${BuildConfig.VERSION_NAME}")
            Text("Cherchées à chaque ouverture, installées seulement si tu le demandes.", style = MaterialTheme.typography.bodySmall)
            val v = p.nouvelle
            FilledTonalButton(enabled = p.progres == null, onClick = {
                p.faire {
                    if (v != null) mettreAJour(c, p, v)
                    else {
                        p.nouvelle = MiseAJour.chercher()
                        p.messages.showSnackbar(p.nouvelle?.let { "Version ${it.version} disponible" } ?: "Aucune version plus récente trouvée")
                    }
                }
            }) { Text(if (v != null) "Installer la ${v.version}" else "Chercher une mise à jour") }
            p.progres?.let { pr -> LinearProgressIndicator(progress = { pr }, modifier = Modifier.fillMaxWidth()) }
        }
    }

    Carte("Journal") {
        if (p.journal.isEmpty()) Text("Rien pour l'instant.")
        p.journal.take(30).forEach { j ->
            Row {
                Text(j.heure, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelMedium)
                Text(j.quoi, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = if (j.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
            }
        }
        if (p.journal.isNotEmpty()) TextButton(onClick = { Stockage.viderJournal(); p.journal = emptyList() }) { Text("Vider le journal") }
    }

    Carte("Merci") {
        Text("Merci à Clara Vanacker pour la rétro-ingénierie du Nabaztag et pour le serveur Le Terrier, sans lesquels cette appli n'existerait pas.")
        TextButton(onClick = { liens.openUri("https://terrier.cyberloutre.fr") }) { Text("Le Terrier") }
        TextButton(onClick = { liens.openUri("https://github.com/PhilouElChapo/Nabaztag") }) { Text("Code source (AGPL-3.0)") }
        Text("Projet indépendant, sans lien avec le titulaire de la marque Nabaztag.", style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.size(8.dp))
}

@Composable
private fun Interrupteur(texte: String, valeur: Boolean, changer: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(texte, Modifier.weight(1f).padding(end = 12.dp))
    Switch(valeur, changer)
}

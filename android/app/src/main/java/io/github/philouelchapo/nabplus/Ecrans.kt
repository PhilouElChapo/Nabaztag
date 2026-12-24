package io.github.philouelchapo.nabplus

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.selected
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
import androidx.compose.runtime.key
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
                    Button(onClick = { p.faire { mettreAJour(c, p, v) } }) { Text("Télécharger") }
                    TextButton(onClick = { p.plusTard(); p.nouvelle = null }) { Text("Plus tard") }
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
        val dictee = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { texte = (texte.trim() + " " + it).trim() }
        }
        OutlinedTextField(
            texte, { texte = it }, Modifier.fillMaxWidth(), placeholder = { Text("Le café est prêt !") }, minLines = 2,
            trailingIcon = {
                IconButton(onClick = {
                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Parle : le texte s'écrira tout seul")
                    try { dictee.launch(i) } catch (_: ActivityNotFoundException) {
                        p.faire { p.messages.showSnackbar("Ce téléphone n'a pas de reconnaissance vocale") }
                    }
                }) { Icon(painterResource(R.drawable.ic_micro), "Dicter au téléphone") }
            }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { p.lancer { Terrier.dire(texte) } }, enabled = texte.isNotBlank() && !p.occupe) { Text("Dire") }
            if (texte.isNotEmpty()) TextButton(onClick = { texte = "" }) { Text("Effacer") }
        }
    }

    ParlerAuLapin(p)

    Annonce(p) { texte = it }

    Carte("Actions rapides") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val dort = e?.endormi == true
            ActionIcone(if (dort) R.drawable.ic_reveil else R.drawable.ic_dodo, if (dort) "Réveiller" else "Dodo") { p.lancer(relire = true) { Terrier.dormir(!dort) } }
            listOf(
                Triple("joke", "Blague", R.drawable.ic_blague), Triple("compliment", "Compliment", R.drawable.ic_compliment),
                Triple("time", "Heure", R.drawable.ic_heure), Triple("horoscope", "Horoscope", R.drawable.ic_horoscope),
                Triple("news", "Infos", R.drawable.ic_infos), Triple("weather", "Météo", R.drawable.ic_meteo)
            ).forEach { (k, n, i) -> ActionIcone(i, n) { p.lancer { Terrier.maintenant(k, n) } } }
            Stockage.favoris.let { f -> f.firstOrNull { it.nom == Stockage.derniereRadio } ?: f.firstOrNull() }?.let { s ->
                ActionIcone(R.drawable.ic_radio, s.nom) { ecouterRadio(c, p, s, Stockage.dureeRadio) }
            }
        }
    }
    panne()?.let { Alerte(it) }
}

/** S'ouvre toute seule, quel que soit l'onglet, des qu'une nouvelle version est publiee. */
@Composable
internal fun FenetreMaj(p: Pilote, v: NouvelleVersion, telecharger: () -> Unit) {
    val pr = p.progres
    AlertDialog(
        onDismissRequest = { if (pr == null) p.plusTard() },
        title = { Text("Nouvelle version ${v.version}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tu as la ${BuildConfig.VERSION_NAME}.")
                if (pr != null) {
                    LinearProgressIndicator(progress = { pr }, modifier = Modifier.fillMaxWidth())
                    Text("Téléchargement : ${(pr * 100).roundToInt()} %")
                }
                p.messageMaj?.let { Text(it, fontWeight = FontWeight.Bold) }
                if (v.notes.isNotEmpty()) Text(v.notes, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { Button(onClick = telecharger, enabled = pr == null) { Text("Télécharger") } },
        dismissButton = { TextButton(onClick = { p.plusTard() }, enabled = pr == null) { Text("Plus tard") } }
    )
}

/** Le lapin ecoute par son micro, puis on montre ce qu'il a entendu et repondu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParlerAuLapin(p: Pilote) = Carte("Parler au lapin") {
    var reponse by rememberSaveable { mutableStateOf("") }
    var secondes by remember { mutableIntStateOf(Stockage.secondesEcoute) }
    var signal by remember { mutableStateOf(Stockage.signal) }
    Text("Touche « Ecoute-moi », attends le signal, puis parle près du lapin. ${Stockage.ia.texte} répond avec ta clef.", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 8, 12).forEach { s -> FilterChip(secondes == s, { secondes = s; Stockage.secondesEcoute = s }, { Text("$s s") }) }
    }
    Text("Avant d'écouter")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Signal.entries.forEach { s -> FilterChip(signal == s, { signal = s; Stockage.signal = s }, { Text(s.texte) }) }
    }
    val c = LocalContext.current
    var ecrit by rememberSaveable { mutableStateOf("") }
    fun demander(action: suspend () -> String) = p.faire {
        reponse = ""
        if (!p.pret) { reponse = "Saisis d'abord ton jeton dans l'onglet Lapin"; return@faire }
        p.occupe = true
        try { reponse = action() } finally { p.occupe = false }
        p.journal = Stockage.journal()
    }
    Button(enabled = !p.occupe, onClick = { demander { Conversation.tour(c) } }) {
        Icon(painterResource(R.drawable.ic_micro), null, Modifier.size(20.dp))
        Text("Ecoute-moi", Modifier.padding(start = 8.dp))
    }
    OutlinedTextField(ecrit, { ecrit = it }, Modifier.fillMaxWidth(), label = { Text("Ou écris ta demande") })
    FilledTonalButton(enabled = !p.occupe && ecrit.isNotBlank(), onClick = { demander { Conversation.repondre(c, ecrit.trim()) } }) { Text("Envoyer") }
    if (reponse.isNotEmpty()) SelectionContainer { Text(reponse, fontWeight = FontWeight.Bold) }
}

/** Annonce redigee : le texte arrive dans « Faire parler », ou il se relit avant d'etre dit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Annonce(p: Pilote, recevoir: (String) -> Unit) = Carte("Annonce") {
    var moment by rememberSaveable { mutableStateOf(Moment.ARRIVEE) }
    var meteo by rememberSaveable { mutableStateOf(Stockage.lieuChoisi) }
    var plus by rememberSaveable { mutableStateOf("") }
    val ia = Stockage.ia
    val clef = remember(ia) { Stockage.clefIa(ia).isNotEmpty() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Moment.entries.forEach { m -> FilterChip(moment == m, { moment = m }, { Text(m.texte) }) }
        FilterChip(meteo, { meteo = !meteo }, { Text("Avec la météo") })
    }
    if (clef) OutlinedTextField(plus, { plus = it }, Modifier.fillMaxWidth(), label = { Text("Consigne en plus") })
    fun ecrire(avecIa: Boolean) = p.faire {
        p.occupe = true
        val r = try { rediger(moment, meteo, plus, avecIa) } finally { p.occupe = false }
        if (r.ok) { recevoir(r.corps); p.messages.showSnackbar("Texte prêt dans « Faire parler » : relis, puis Dire") }
        else p.messages.showSnackbar(r.corps)
    }
    Button(onClick = { ecrire(clef) }, enabled = !p.occupe) { Text(if (clef) "Rédiger avec ${ia.texte}" else "Préparer sans IA") }
    if (!clef) Text("Avec une clef Claude ou Gemini (onglet Lapin), c'est l'IA qui écrit.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ActionIcone(icone: Int, nom: String, action: () -> Unit) = FilledTonalButton(onClick = action) {
    Icon(painterResource(icone), null, Modifier.size(20.dp))
    Text(nom, Modifier.padding(start = 8.dp))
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
            OutlinedButton(onClick = { ajout = true }) { Text("Ajouter un flux par son adresse") }
        }
        ToutesLesRadios(p, favoris, { ecouterRadio(c, p, it, duree) }) { favoris = classer(favoris + it); Stockage.favoris = favoris }
        var volume by remember(p.etat?.volume) { mutableFloatStateOf((p.etat?.volume ?: 70).toFloat()) }
        Carte("Volume : ${volume.roundToInt()} %") {
            Slider(volume, { volume = it }, valueRange = 0f..100f, onValueChangeFinished = { p.lancer(relire = true) { Terrier.volume(volume.roundToInt()) } })
            Text("La molette à l'arrière du lapin passe avant ce réglage.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (ajout) AjoutStation({ ajout = false }) { favoris = classer(favoris + it); Stockage.favoris = favoris; ajout = false }
}

/** Toutes les radios que le Terrier sait jouer : chercher, ecouter, garder en favori. */
@Composable
internal fun ToutesLesRadios(p: Pilote, favoris: List<Station>, ecouter: (Station) -> Unit, garder: (Station) -> Unit) {
    var liste by remember { mutableStateOf(Stockage.toutesRadios) }
    var cherche by rememberSaveable { mutableStateOf("") }
    var charge by remember { mutableStateOf(false) }
    Carte("Toutes les radios" + if (liste.isNotEmpty()) " (${liste.size})" else "") {
        FilledTonalButton(enabled = !charge, onClick = {
            charge = true
            p.faire {
                val l = Terrier.stations()
                charge = false
                if (l.isEmpty()) p.messages.showSnackbar("Liste indisponible : vérifie le jeton et Internet")
                else { liste = l; Stockage.toutesRadios = l }
            }
        }) { Text(if (charge) "Téléchargement…" else if (liste.isEmpty()) "Télécharger la liste" else "Mettre la liste à jour") }
        if (charge) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (liste.isNotEmpty()) {
            OutlinedTextField(cherche, { cherche = it }, Modifier.fillMaxWidth(), label = { Text("Chercher une radio") }, singleLine = true)
            val vues = liste.filter { it.nom.contains(cherche.trim(), true) }
            if (vues.isEmpty()) Text("Aucune radio de ce nom.")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(vues) { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.nom, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (favoris.none { it.cle == s.cle })
                            IconButton(onClick = { garder(s) }) { Icon(painterResource(R.drawable.ic_favori), "Ajouter ${s.nom} aux favoris") }
                        IconButton(onClick = { ecouter(s) }) { Icon(Icons.Filled.PlayArrow, "Ecouter ${s.nom} sur le lapin") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AjoutStation(fermer: () -> Unit, ajouter: (Station) -> Unit) {
    var nom by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = fermer,
        title = { Text("Ajouter un flux") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nom, { nom = it }, label = { Text("Nom") }, singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("Adresse (https://…)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { ajouter(Station(nom.trim(), url = url.trim())) }, enabled = nom.isNotBlank() && url.trim().startsWith("https://")) { Text("Ajouter") }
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
private fun Palette(choix: Long, couleurs: List<Pair<String, Long>> = COULEURS, choisir: (Long) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        couleurs.forEach { (nom, v) ->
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
        }
        panne()?.let { Alerte(it) }
    }
    Danses(p)
    Lumieres(p)
    Respiration(p)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Danses(p: Pilote) = Carte("Danses") {
    var danses by remember { mutableStateOf<List<Danse>?>(null) }
    val okG = Stockage.oreilleGauche == EtatOreille.OK
    val okD = Stockage.oreilleDroite == EtatOreille.OK
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { p.lancer { Terrier.taichi() } }, enabled = okG && okD) { Text("Tai-chi") }
        OutlinedButton(onClick = { p.lancer { Terrier.arreterTaichi() } }) { Text("Arrêter") }
    }
    val l = danses
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (DANSES + l.orEmpty()).forEach { d ->
            FilledTonalButton(onClick = { p.lancer { Terrier.danser(d) } }, enabled = (okG && okD) || d.pas != null) { Text(d.nom) }
        }
    }
    if (!okG || !okD) Text("Les danses se jouent sans l'oreille en panne ; le tai-chi reste bloqué.", style = MaterialTheme.typography.bodySmall)
    if (l != null && l.isEmpty()) Text("Aucune chorégraphie enregistrée sur la page du lapin.", style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = {
        p.faire {
            val (r, d) = Terrier.danses()
            if (r.ok) danses = d else p.messages.showSnackbar(r.erreur)
        }
    }) { Text(if (l == null) "Charger mes chorégraphies" else "Recharger") }
}

/** Les cinq lumieres, nommees comme dans l'API, a leur place sur le lapin (en fraction du dessin). */
private val LAMPES = listOf(
    Lampe("top", "Nez", .5f, .47f), Lampe("left", "Gauche", .27f, .68f), Lampe("middle", "Milieu", .5f, .68f),
    Lampe("right", "Droite", .73f, .68f), Lampe("bottom", "Bas", .5f, .88f)
)

private class Lampe(val cle: String, val nom: String, val x: Float, val y: Float)

private const val ETEINTE = 0xFF000000

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lumieres(p: Pilote) = Carte("Lumières") {
    var choix by rememberSaveable { mutableStateOf("top") }
    val teintes = remember { mutableStateMapOf<String, Long>().apply { LAMPES.forEach { put(it.cle, 0xFF7B3FE4) } } }
    Text("Touche une lumière sur le lapin, puis sa couleur.", style = MaterialTheme.typography.bodyMedium)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val l = minOf(maxWidth, 260.dp)
        val h = l * 1.25f
        Box(Modifier.size(l, h)) {
            val trait = MaterialTheme.colorScheme.outline
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val k = size.height
                val bord = Stroke(3.dp.toPx())
                fun forme(pa: Path) { drawPath(pa, Color(0xFFFDFCFF)); drawPath(pa, trait, style = bord) }
                for (cx in listOf(.36f, .64f)) forme(Path().apply { addOval(ComposeRect(w * (cx - .085f), k * .01f, w * (cx + .085f), k * .42f)) })
                forme(Path().apply {
                    moveTo(w * .5f, k * .28f)
                    cubicTo(w * .82f, k * .28f, w * .84f, k * .55f, w * .97f, k * .93f)
                    quadraticTo(w * .5f, k * 1.04f, w * .03f, k * .93f)
                    cubicTo(w * .16f, k * .55f, w * .18f, k * .28f, w * .5f, k * .28f)
                })
                for (cx in listOf(.39f, .61f)) drawCircle(Color(0xFF2F8FE8), w * .035f, Offset(w * cx, k * .39f))
            }
            LAMPES.forEach { a ->
                val t = teintes[a.cle] ?: ETEINTE
                Box(
                    Modifier.offset(l * a.x - 24.dp, h * a.y - 24.dp).size(48.dp).clip(CircleShape)
                        .clickable { choix = a.cle }.semantics { contentDescription = "Lumière ${a.nom}"; selected = choix == a.cle },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(if (choix == a.cle) 46.dp else 34.dp).clip(CircleShape).background(if (choix == a.cle) MaterialTheme.colorScheme.primary else trait))
                    Box(Modifier.size(if (choix == a.cle) 36.dp else 30.dp).clip(CircleShape).background(if (t == ETEINTE) Color(0xFF3A3A44) else Color(t)))
                }
            }
        }
    }
    Text("Lumière choisie : " + LAMPES.first { it.cle == choix }.nom, fontWeight = FontWeight.Bold)
    val actuelle = teintes[choix] ?: ETEINTE
    Palette(actuelle) { teintes[choix] = it }
    var duree by rememberSaveable { mutableIntStateOf(600) }
    Text("Garder allumé")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(10 to "10 s", 60 to "1 min", 600 to "10 min", 3600 to "1 h").forEach { (s, n) -> FilterChip(duree == s, { duree = s }, { Text(n) }) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { p.lancer { Terrier.lumieres(teintes.mapValues { hex(it.value) }, duree) } }) { Text("Envoyer au lapin") }
        FilledTonalButton(onClick = { teintes[choix] = ETEINTE }) { Text("Eteindre celle-ci") }
        FilledTonalButton(onClick = { LAMPES.forEach { teintes[it.cle] = actuelle } }) { Text("Même couleur partout") }
        OutlinedButton(onClick = { p.lancer { Terrier.eteindreVentre() } }) { Text("Tout éteindre") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Respiration(p: Pilote) = Carte("Veilleuse et repos") {
    var niveau by rememberSaveable { mutableFloatStateOf(3f) }
    var teinte by rememberSaveable { mutableStateOf(COULEURS_VENTRE[0].third) }
    val nom = COULEURS_VENTRE.first { it.third == teinte }
    Text("Le lapin connaît sept couleurs pour ces deux réglages.", style = MaterialTheme.typography.bodyMedium)
    Palette(teinte, COULEURS_VENTRE.map { it.second to it.third }) { teinte = it }
    Text("Couleur choisie : ${nom.second}", fontWeight = FontWeight.Bold)
    Text("Force de la veilleuse : ${niveau.roundToInt()} sur 5")
    Slider(niveau, { niveau = it }, valueRange = 1f..5f, steps = 3)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { p.lancer("Veilleuse allumée") { Terrier.veilleuse(true, nom.first, niveau.roundToInt()) } }) { Text("Allumer la veilleuse") }
        OutlinedButton(onClick = { p.lancer("Veilleuse éteinte") { Terrier.veilleuse(false, "", 0) } }) { Text("L'éteindre") }
        FilledTonalButton(onClick = { p.lancer("Le lapin respire en ${nom.second.lowercase()}") { Terrier.respiration(nom.first) } }) { Text("Respirer dans cette couleur") }
    }
    Text("La veilleuse reste allumée. La respiration est la petite lumière du lapin au repos.", style = MaterialTheme.typography.bodySmall)
}

// ------------------------------------------------------------------ Lapin, reglages, journal

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReglagesIa(p: Pilote) = Carte("Intelligence artificielle") {
    var ia by remember { mutableStateOf(Stockage.ia) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Ia.entries.forEach { i -> FilterChip(ia == i, { ia = i; Stockage.ia = i }, { Text(i.texte) }) }
    }
    key(ia) {
        var clef by remember { mutableStateOf("") }
        var voir by remember { mutableStateOf(false) }
        var garde by remember { mutableStateOf(Stockage.clefIa(ia).isNotEmpty()) }
        var modele by remember { mutableStateOf(Stockage.modeleIa(ia)) }
        OutlinedTextField(
            clef, { clef = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(if (garde) "Clef enregistrée" else "Clef ${ia.texte}") },
            visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { voir = !voir }) {
                    Icon(painterResource(if (voir) R.drawable.oeil_barre else R.drawable.oeil), if (voir) "Masquer la clef" else "Voir la clef")
                }
            }
        )
        Text(ia.aide + ". Elle reste chiffrée sur ce téléphone et n'est envoyée qu'à ${ia.texte}.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(modele, { modele = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Modèle") })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = (clef.isNotBlank() || garde) && !p.occupe, onClick = {
                if (clef.isNotBlank()) Stockage.garderClefIa(ia, clef)
                Stockage.garderModeleIa(ia, modele)
                modele = Stockage.modeleIa(ia)
                clef = ""; garde = true; voir = false
                p.faire {
                    p.occupe = true
                    val r = try { Redacteur.demander("Réponds seulement : ok", ia) } finally { p.occupe = false }
                    p.messages.showSnackbar(if (r.ok) "${ia.texte} répond : c'est bon" else r.corps)
                }
            }) { Text("Enregistrer et tester") }
            if (garde) TextButton(onClick = { Stockage.garderClefIa(ia, ""); garde = false }) { Text("Oublier la clef") }
        }
    }
}

/** Appareils Telldus : on choisit un par un ceux que la voix peut commander. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Maison(p: Pilote) = Carte("Maison (Telldus)") {
    var jeton by remember { mutableStateOf("") }
    var voir by remember { mutableStateOf(false) }
    var garde by remember { mutableStateOf(Stockage.jetonTelldus.isNotEmpty()) }
    var appareils by remember { mutableStateOf(Stockage.appareils) }
    OutlinedTextField(
        jeton, { jeton = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (garde) "Jeton enregistré" else "Jeton Telldus") },
        visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { voir = !voir }) {
                Icon(painterResource(if (voir) R.drawable.oeil_barre else R.drawable.oeil), if (voir) "Masquer le jeton Telldus" else "Voir le jeton Telldus")
            }
        }
    )
    Text("A créer sur live.telldus.com : Profil, puis API tokens. Il reste chiffré sur ce téléphone.", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = (jeton.isNotBlank() || garde) && !p.occupe, onClick = {
            if (jeton.isNotBlank()) Stockage.jetonTelldus = jeton
            jeton = ""; garde = true; voir = false
            p.faire {
                p.occupe = true
                val r = try { Telldus.lister() } finally { p.occupe = false }
                if (r.ok) appareils = Stockage.appareils
                p.messages.showSnackbar(if (r.ok) "${appareils.size} appareils trouvés" else r.corps)
            }
        }) { Text("Lire mes appareils") }
        if (garde) TextButton(onClick = { Stockage.jetonTelldus = ""; Stockage.appareils = emptyList(); garde = false; appareils = emptyList() }) { Text("Oublier") }
    }
    if (appareils.isNotEmpty()) {
        Text("Active ceux que la voix peut commander. Le lapin ne reconnaît pas qui parle : laisse désactivés un portail, une porte ou une alarme.", style = MaterialTheme.typography.bodyMedium)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
            items(appareils) { a ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.nom, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(a.voix, { v ->
                            appareils = appareils.map { if (it.id == a.id) it.copy(voix = v) else it }
                            Stockage.appareils = appareils
                        }, Modifier.padding(start = 8.dp).semantics { contentDescription = "Voix pour ${a.nom}" })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        a.ordres.filter { it != Ordre.VARIER }.forEach { o ->
                            TextButton(enabled = !p.occupe, onClick = {
                                p.faire {
                                    val r = Telldus.commander(a, o)
                                    p.journal = Stockage.journal()
                                    p.messages.showSnackbar(if (r.ok) "Envoyé : ${o.texte}, ${a.nom}" else r.corps)
                                }
                            }) { Text(o.texte) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReglagesAnnonces(p: Pilote) = Carte("Annonces et météo") {
    var prenom by remember { mutableStateOf(Stockage.prenom) }
    var mots by remember { mutableFloatStateOf(Stockage.maxMots.toFloat()) }
    var lieu by remember { mutableStateOf(Stockage.lieu) }
    var choisi by remember { mutableStateOf(Stockage.lieuChoisi) }
    var ville by remember { mutableStateOf("") }
    var trouves by remember { mutableStateOf<List<Lieu>>(emptyList()) }
    OutlinedTextField(prenom, { prenom = it; Stockage.prenom = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Prénom à saluer") })
    Text("Phrases de ${mots.roundToInt()} mots au plus")
    Slider(mots, { mots = it }, valueRange = 8f..40f, onValueChangeFinished = { Stockage.maxMots = mots.roundToInt() })
    Text("Lieu de la météo : " + if (choisi) lieu.nom else "à choisir")
    OutlinedTextField(ville, { ville = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Chercher une ville") })
    Button(enabled = ville.isNotBlank(), onClick = {
        p.faire {
            val (r, l) = chercherLieux(ville)
            trouves = l
            if (!r.ok) p.messages.showSnackbar("Recherche impossible : vérifie Internet") else if (l.isEmpty()) p.messages.showSnackbar("Aucune ville de ce nom")
        }
    }) { Text("Chercher") }
    Text("Prévisions : Open-Meteo.com", style = MaterialTheme.typography.bodySmall)
    trouves.forEach { l ->
        OutlinedButton(onClick = {
            Stockage.lieu = l
            lieu = l; choisi = true; trouves = emptyList(); ville = ""
            if (p.pret) p.lancer("Météo réglée sur ${l.nom}, ici et sur le lapin") { Terrier.lieuMeteo(l) }
        }, Modifier.fillMaxWidth()) { Text(l.nom + if (l.region.isEmpty()) "" else " (${l.region})") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReglagesNuit(p: Pilote) = Carte("Nuit du lapin") {
    var de by rememberSaveable { mutableStateOf("22:00") }
    var a by rememberSaveable { mutableStateOf("07:00") }
    var lu by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (lu.isEmpty() && p.pret) Terrier.lireNuit()?.let {
            de = it.de; a = it.a
            lu = if (it.active) "Réglée sur le Terrier : de ${it.de} à ${it.a}." else "Désactivée sur le Terrier."
        }
    }
    if (lu.isNotEmpty()) Text(lu, style = MaterialTheme.typography.bodyMedium)
    val c = LocalContext.current
    fun choisir(depart: String, suite: (String) -> Unit) {
        val (h, m) = depart.split(":").map { it.toInt() }
        android.app.TimePickerDialog(c, { _, hh, mm -> suite("%02d:%02d".format(hh, mm)) }, h, m, true).show()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { choisir(de) { de = it } }) { Text("S'endort à $de") }
        OutlinedButton(onClick = { choisir(a) { a = it } }) { Text("Se réveille à $a") }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { p.lancer("Nuit réglée") { Terrier.nuit(true, de, a).also { if (it.ok) lu = "Réglée sur le Terrier : de $de à $a." } } }) { Text("Activer") }
        OutlinedButton(onClick = { p.lancer("Nuit désactivée") { Terrier.nuit(false).also { if (it.ok) lu = "Désactivée sur le Terrier." } } }) { Text("Désactiver") }
    }
}

/** Ce que fait chaque appui sur la tete, regle directement sur le Terrier. */
@Composable
private fun BoutonsTete(p: Pilote) = Carte("Boutons de la tête") {
    var gestes by remember { mutableStateOf<Map<String, Geste>?>(null) }
    var ia by remember { mutableStateOf<Boolean?>(null) }
    var change by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (p.pret) { gestes = Terrier.gestes(); ia = Terrier.iaTerrier() } }
    GESTES.forEach { (k, nom) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(nom, fontWeight = FontWeight.Bold)
                Text(gestes?.let { nomGeste(it[k]) } ?: "non lu", style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { change = k }, enabled = gestes != null && !p.occupe) { Text("Changer") }
        }
    }
    if (gestes == null) TextButton(onClick = {
        p.faire { gestes = Terrier.gestes(); ia = Terrier.iaTerrier(); if (gestes == null) p.messages.showSnackbar("Lecture impossible : vérifie le jeton et Internet") }
    }) { Text("Lire les réglages") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("L'IA du Terrier répond", fontWeight = FontWeight.Bold)
            Text("Quand tu parles au lapin. Sa clef se règle sur le site du Terrier.", style = MaterialTheme.typography.bodySmall)
        }
        Switch(ia == true, { v -> p.lancer { Terrier.reglerIaTerrier(v).also { if (it.ok) ia = v } } },
            Modifier.padding(start = 8.dp).semantics { contentDescription = "L'IA du Terrier répond" }, enabled = ia != null && !p.occupe)
    }
    change?.let { k ->
        ChoixGeste(GESTES.getValue(k), gestes?.get(k), Stockage.favoris.filter { it.cle.isNotEmpty() }, { change = null }) { g ->
            change = null
            p.lancer("Réglé : ${nomGeste(g)}") { Terrier.reglerGeste(k, g).also { if (it.ok) gestes = gestes.orEmpty() + (k to g) } }
        }
    }
}

@Composable
internal fun ChoixGeste(titre: String, actuel: Geste?, radios: List<Station>, fermer: () -> Unit, choisir: (Geste) -> Unit) = AlertDialog(
    onDismissRequest = fermer,
    title = { Text(titre) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Aujourd'hui : ${nomGeste(actuel)}")
            if (actuel?.type == "webhook") Text("Garde une copie de son adresse : un autre choix l'effacera.", fontWeight = FontWeight.Bold)
            (ACTIONS_TETE.keys.map { Geste(it) } + radios.map { Geste("radio", it.cle) } + Geste("")).forEach { g ->
                TextButton(onClick = { choisir(g) }, Modifier.fillMaxWidth()) {
                    Text(if (g.type == "radio") "Radio " + radios.first { it.cle == g.station }.nom else if (g.type.isEmpty()) "Ne rien faire" else nomGeste(g), Modifier.fillMaxWidth())
                }
            }
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = fermer) { Text("Annuler") } }
)

/** Ce qu'il faut coller dans l'action « Envoyer une intention » de Tasker. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppelTasker(p: Pilote) = Carte("Appel depuis Tasker") {
    val c = LocalContext.current
    Text("Pour que l'appui long sur la tête, reçu par AutoRemote, lance la conversation. Dans Tasker : Système, puis Envoyer une intention, cible Broadcast Receiver.", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Action" to Declencheur.ACTION, "Extra" to "clef:" + Stockage.clefTasker, "Package" to c.packageName, "Class" to Declencheur::class.java.name).forEach { (n, v) ->
            OutlinedButton(onClick = {
                c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(n, v))
                p.faire { p.messages.showSnackbar("$n copié") }
            }) { Text("Copier $n") }
        }
    }
    Text("Colle chaque valeur dans le champ du même nom. L'extra contient une clef propre à ton téléphone : ne la partage pas.", style = MaterialTheme.typography.bodySmall)
}

/** Pour les curieux : n'importe quelle commande de l'API du Terrier. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequeteLibre(p: Pilote) = Carte("Requête libre") {
    var post by rememberSaveable { mutableStateOf(false) }
    var chemin by rememberSaveable { mutableStateOf("/state") }
    var corps by rememberSaveable { mutableStateOf("{}") }
    var retour by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!post, { post = false }, { Text("GET (lire)") })
        FilterChip(post, { post = true }, { Text("POST (agir)") })
    }
    OutlinedTextField(chemin, { chemin = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Commande du lapin") })
    if (post) OutlinedTextField(corps, { corps = it }, Modifier.fillMaxWidth(), label = { Text("Contenu JSON") }, minLines = 2)
    Button(enabled = p.pret && chemin.isNotBlank(), onClick = {
        val j = if (post) try { org.json.JSONObject(corps) } catch (e: Exception) { null } else null
        if (post && j == null) retour = "JSON invalide"
        else p.faire { retour = Terrier.libre(if (post) "POST" else "GET", chemin, j).let { "${it.code} ${it.corps.take(3000)}" }; p.journal = Stockage.journal() }
    }) { Text("Envoyer") }
    if (retour.isNotEmpty()) SelectionContainer { Text(retour, style = MaterialTheme.typography.bodySmall) }
}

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
    ReglagesIa(p)
    ReglagesAnnonces(p)
    ReglagesNuit(p)

    Carte("Pannes du lapin") {
        Interrupteur("Oreille gauche en panne", og) { og = it; Stockage.oreilleGauche = if (it) EtatOreille.PANNE else EtatOreille.OK }
        Interrupteur("Oreille droite en panne", od) { od = it; Stockage.oreilleDroite = if (it) EtatOreille.PANNE else EtatOreille.OK }
        Text(
            "L'appli n'envoie plus aucun mouvement à une oreille en panne et bloque le tai-chi. Le Terrier, lui, peut encore la bouger (réveil, sommeil).",
            style = MaterialTheme.typography.bodySmall
        )
    }

    BoutonsTete(p)

    var actives by remember { mutableStateOf(Extension.entries.filter { it.active }.toSet()) }
    Carte("Extensions") {
        Text("Rien n'est obligatoire : active seulement ce que tu utilises.", style = MaterialTheme.typography.bodyMedium)
        Extension.entries.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.texte, fontWeight = FontWeight.Bold)
                    Text(e.aide, style = MaterialTheme.typography.bodySmall)
                }
                Switch(e in actives, { v -> e.active = v; actives = if (v) actives + e else actives - e },
                    Modifier.padding(start = 8.dp).semantics { contentDescription = "Extension ${e.texte}" })
            }
        }
    }
    if (Extension.TELLDUS in actives) Maison(p)
    if (Extension.TASKER in actives) AppelTasker(p)
    if (Extension.LIBRE in actives) RequeteLibre(p)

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
                        if (p.nouvelle != null) p.montrerMaj = true else p.messages.showSnackbar("Aucune version plus récente trouvée")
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

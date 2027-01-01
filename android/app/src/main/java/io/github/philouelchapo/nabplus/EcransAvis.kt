package io.github.philouelchapo.nabplus

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Le son se choisit dans Android, categorie par categorie : chaque bouton ouvre la bonne page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReglagesAvis(p: Pilote) = Carte("Notifications") {
    val c = LocalContext.current
    var veille by remember { mutableStateOf(Stockage.veille) }
    var vu by remember { mutableIntStateOf(0) }
    val demander = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vu++ }
    val permises = key(vu, reprises) { Confirmation.permise(c) }
    if (!permises) {
        Text("Android bloque les notifications de l'appli.", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        Button(onClick = { Confirmation.autoriser(c) { demander.launch(it) } }) { Text("Les autoriser") }
    }
    Avis.entries.forEach { a ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(a.titre, fontWeight = FontWeight.Bold)
            Text(a.aide, style = MaterialTheme.typography.bodySmall)
            if (permises && key(vu, reprises) { a.coupe(c) }) Text("Coupée dans Android.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try { a.choisirSon(c) } catch (_: ActivityNotFoundException) { p.faire { p.messages.showSnackbar("Ce téléphone n'a pas de page de réglage pour les notifications") } }
                }) { Text("Choisir le son") }
                OutlinedButton(enabled = permises, onClick = {
                    if (!a.montrer(c, "Essai : ${a.titre}", a.exemple, 99)) p.faire { p.messages.showSnackbar("Cette catégorie est coupée dans Android : touche « Choisir le son » pour la rétablir") }
                }) { Text("Tester") }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Surveiller la connexion", fontWeight = FontWeight.Bold)
            Text("Vérifiée tous les quarts d'heure environ. Prévient après deux échecs de suite.", style = MaterialTheme.typography.bodySmall)
        }
        Switch(veille, { veille = it; Stockage.veille = it; Veille.regler(c) }, Modifier.padding(start = 8.dp).semantics { contentDescription = "Surveiller la connexion du lapin" })
    }
    Text("Pour recevoir un message, dis au lapin : « envoyer message », puis ton texte.", style = MaterialTheme.typography.bodySmall)
}

/** Les deux lieux ou le lapin salue l'arrivee du telephone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReglagesArrivees(p: Pilote) = Carte("Arrivées") {
    val c = LocalContext.current
    var numero by rememberSaveable { mutableIntStateOf(1) }
    var lieux by remember { mutableStateOf(Stockage.endroits) }
    var vu by remember { mutableIntStateOf(0) }
    var cherche by remember { mutableStateOf(false) }
    var choixMusique by remember { mutableStateOf(false) }
    var carte by remember { mutableStateOf(false) }
    var surPlace by remember { mutableStateOf(false) }          // l'autorisation est demandee pour enregistrer l'endroit ou l'on est
    val e = lieux.first { it.numero == numero }
    fun changer(f: (Endroit) -> Endroit) {
        lieux = lieux.map { if (it.numero == numero) f(it) else it }
        Stockage.endroits = lieux
    }
    fun appliquer() = p.faire { Arrivees.regler(c)?.let { p.messages.showSnackbar(it) } }
    fun reperer() = p.faire {
        cherche = true
        val l = try { Arrivees.ici(c) } finally { cherche = false }
        if (l == null) p.messages.showSnackbar("Position introuvable : allume la localisation du téléphone et approche-toi d'une fenêtre")
        else {
            changer { it.copy(position = Stockage.chiffrerPosition(l.latitude, l.longitude), precision = l.accuracy.toInt().coerceAtLeast(1), actif = true) }
            Arrivees.regler(c)
            p.messages.showSnackbar("Emplacement enregistré, à ${l.accuracy.toInt()} m près")
        }
    }
    val demanderPrecise = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        vu++
        if (r[Manifest.permission.ACCESS_FINE_LOCATION] == true) { if (surPlace) reperer() }
        else p.faire { p.messages.showSnackbar("Il faut la position exacte pour reconnaître un lieu") }
    }
    val demanderToujours = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> vu++; if (ok) appliquer() }
    val precise = key(vu, reprises) { Arrivees.precise(c) }
    val toujours = key(vu, reprises) { Arrivees.toujours(c) }
    LaunchedEffect(toujours) { if (toujours) Arrivees.regler(c) }

    Text("Quand ton téléphone arrive dans un de ces lieux : lumières, phrase, puis musique. Compte une à quelques minutes de délai.", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lieux.forEach { l -> FilterChip(numero == l.numero, { numero = l.numero }, { Text(l.nom.ifBlank { "Lieu ${l.numero}" }) }) }
    }
    key(numero) {
        OutlinedTextField(e.nom, { v -> changer { it.copy(nom = v.take(30)) } }, Modifier.fillMaxWidth(), label = { Text("Nom du lieu") })
        Text(
            when {
                cherche -> "Recherche de ta position, jusqu'à 25 secondes…"
                e.position.isEmpty() -> "Emplacement : pas encore enregistré. Choisis-le sur la carte, ou touche « Je suis ici » une fois sur place."
                e.precision == 0 -> "Emplacement choisi sur la carte."
                else -> "Emplacement enregistré, à ${e.precision} m près."
            }, fontWeight = FontWeight.Bold
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !cherche, onClick = {
                if (precise) reperer() else {
                    surPlace = true
                    demanderPrecise.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }) { Text("Je suis ici : enregistrer") }
            OutlinedButton(onClick = { carte = true }) { Text("Choisir sur la carte") }
            if (e.position.isNotEmpty()) TextButton(onClick = {
                Stockage.position(e)?.let { (la, lo) ->
                    val u = Uri.parse(String.format(Locale.US, "geo:%f,%f?q=%f,%f", la, lo, la, lo))
                    try { c.startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: ActivityNotFoundException) { p.faire { p.messages.showSnackbar("Aucune appli de cartes sur ce téléphone") } }
                }
            }) { Text("Ouvrir dans ton appli de cartes") }
        }
        if (e.position.isNotEmpty() && !toujours) {
            Text("Il manque une autorisation : accepte la position exacte, puis choisis « Toujours autoriser ». Sinon rien ne se passe quand l'appli est fermée.", color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                if (!precise && Stockage.positionDemandes < 2) {          // lieu choisi sur la carte : la position n'a encore jamais ete demandee
                    surPlace = false
                    Stockage.positionDemandes++
                    demanderPrecise.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    return@Button
                }
                val encore = Build.VERSION.SDK_INT >= 29 && precise && Stockage.positionDemandes < 3
                Stockage.positionDemandes++
                if (encore) demanderToujours.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)))
            }) { Text("Ouvrir l'autorisation") }
        }
        Text("Distance pour être arrivé")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(100, 200, 500).forEach { r -> FilterChip(e.rayon == r, { changer { it.copy(rayon = r) }; appliquer() }, { Text("$r m") }) }
        }
        OutlinedTextField(e.phrase, { v -> changer { it.copy(phrase = v) } }, Modifier.fillMaxWidth(), label = { Text("Ce que dit le lapin") })
        Text("Lumières : ${COULEURS_VENTRE.first { it.first == e.couleur }.second.lowercase()}, ${Arrivees.FOIS} éclats")
        Palette(COULEURS_VENTRE.first { it.first == e.couleur }.third, COULEURS_VENTRE.map { it.second to it.third }) { t -> changer { it.copy(couleur = COULEURS_VENTRE.first { v -> v.third == t }.first) } }
        Text("Musique : " + if (e.jingle.isEmpty()) "aucune" else nomJingle(e.jingle))
        OutlinedButton(onClick = { choixMusique = true }) { Text("Choisir la musique") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Saluer dans ce lieu", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Switch(e.actif, { v -> changer { it.copy(actif = v) }; appliquer() }, Modifier.padding(start = 8.dp).semantics { contentDescription = "Saluer dans ce lieu" }, enabled = e.position.isNotEmpty())
        }
        Button(enabled = !p.occupe, onClick = { p.lancer { Arrivees.jouer(e, essai = true) } }) { Text("Essayer maintenant") }
    }
    Text("Tes deux emplacements restent chiffrés sur ce téléphone. Le lapin ne dit rien quand il dort, ni deux fois en une demi-heure.", style = MaterialTheme.typography.bodySmall)
    if (carte) ChoixSurCarte(e.nom.ifBlank { "Lieu ${e.numero}" }, Stockage.position(e), e.rayon, { carte = false }) { la, lo ->
        carte = false
        changer { it.copy(position = Stockage.chiffrerPosition(la, lo), precision = 0, actif = true) }
        p.faire { p.messages.showSnackbar(Arrivees.regler(c) ?: "Emplacement enregistré") }
    }
    if (choixMusique) {
        var sons by remember { mutableStateOf(Stockage.jingles) }
        LaunchedEffect(Unit) { if (p.pret) Terrier.jingles().let { if (it.isNotEmpty()) { sons = it; Stockage.jingles = it } } }
        ChoixMusique(sons, e.jingle, p.occupe, { p.lancer { Terrier.jingle(it) } }, { choixMusique = false }) { j -> choixMusique = false; changer { it.copy(jingle = j) } }
    }
}

/** Le triangle fait jouer le son par le lapin ; toucher le nom le choisit. */
@Composable
internal fun ChoixMusique(sons: List<String>, actuel: String, occupe: Boolean, ecouter: (String) -> Unit, fermer: () -> Unit, choisir: (String) -> Unit) = AlertDialog(
    onDismissRequest = fermer,
    title = { Text("Musique du lapin") },
    text = {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            item { Son("Aucune", actuel.isEmpty(), null) { choisir("") } }
            if (sons.isEmpty()) item { Text("Liste vide : relie d'abord ton lapin et vérifie Internet.") }
            sons.groupBy { familleJingle(it) }.toSortedMap().forEach { (f, l) ->
                item(f) { Text(f, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                l.forEach { j -> item(j) { Son(nomJingle(j), j == actuel, if (occupe) null else ({ ecouter(j) })) { choisir(j) } } }
            }
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = fermer) { Text("Annuler") } }
)

@Composable
private fun Son(nom: String, choisi: Boolean, ecouter: (() -> Unit)?, choisir: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(
        nom, Modifier.weight(1f).clickable(onClick = choisir).padding(vertical = 14.dp),
        fontWeight = if (choisi) FontWeight.Bold else null, color = if (choisi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    )
    if (ecouter != null) IconButton(onClick = ecouter) { Icon(Icons.Filled.PlayArrow, "Ecouter $nom sur le lapin") }
}

package io.github.philouelchapo.nabplus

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

private enum class Tri(val texte: String) { TOUS("Tous"), PROPOSES("A enregistrer"), PRETS("Prêts"), IGNORES("Ignorés") }

private fun tri(f: Fiche) = when { f.dire.isBlank() -> Tri.IGNORES; f.enregistree -> Tri.PRETS; else -> Tri.PROPOSES }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranMaison(p: Pilote) = Page {
    val sources = Source.entries.filter { it.extension.active }
    var toutes by remember { mutableStateOf(Stockage.fiches) }
    val fiches = toutes.filter { it.source in sources }
    var ouverte by remember { mutableStateOf<Fiche?>(null) }
    var choix by rememberSaveable { mutableStateOf(Tri.TOUS) }
    fun garder(l: List<Fiche>) { toutes = l; Stockage.fiches = l }

    val c = LocalContext.current
    var toujours by remember { mutableStateOf(Stockage.toujoursConfirmer) }
    var permise by remember(reprises) { mutableStateOf(Confirmation.permise(c)) }
    val autoriser = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permise = it }
    Carte("Confirmation") {
        Choix("Toujours demander", if (toujours) "Aucun appareil ne bouge sans ton oui" else "Seulement pour les appareils où tu l'as choisi", toujours) { toujours = it; Stockage.toujoursConfirmer = it }
        if (!permise) {
            Text("Appli fermée, la question arrive par une notification. Sans autorisation, l'ordre est annulé.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { Confirmation.autoriser(c) { autoriser.launch(it) } }) { Text("Autoriser les notifications") }
        }
    }

    TableauCapteurs(p, fiches.filter { f -> f.mesures.any { it.nom != "Puissance" && it.nom != "Pile" } })

    Carte("Mes appareils") {
        Text("Ce que tu dis au lapin pour chaque appareil. Une proposition ne marche qu'une fois enregistrée ; une case vide est ignorée.", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val aGarder = fiches.count { tri(it) == Tri.PROPOSES }
            if (aGarder > 0) Button(onClick = { garder(toutes.map { if (it.source in sources && it.dire.isNotBlank()) it.copy(enregistree = true) else it }) }) {
                Text("Enregistrer les $aGarder propositions")
            }
            FilledTonalButton(enabled = !p.occupe, onClick = {
                p.faire {
                    p.occupe = true
                    val erreurs = try { sources.map { Maison.relire(it) }.filter { !it.ok }.map { it.corps } } finally { p.occupe = false }
                    toutes = Stockage.fiches
                    p.messages.showSnackbar(erreurs.firstOrNull() ?: erreurIllisibles() ?: "${toutes.count { it.source in sources }} appareils et capteurs lus")
                }
            }) { Text("Relire la liste") }
        }
        if (fiches.isEmpty()) Text("Rien pour l'instant : règle ton extension dans l'onglet Lapin, puis touche « Relire la liste ».")
        else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tri.entries.forEach { t ->
                    val n = if (t == Tri.TOUS) fiches.size else fiches.count { tri(it) == t }
                    FilterChip(choix == t, { choix = t }, { Text("${t.texte} ($n)") })
                }
            }
            Row { Titre("Appareil", Modifier.weight(1f)); Titre("Je dis", Modifier.weight(1f)) }
            fiches.filter { choix == Tri.TOUS || tri(it) == choix }.forEach { f ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { ouverte = f }.semantics { contentDescription = "Régler ${f.nom}" }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(f.nom, style = MaterialTheme.typography.bodyMedium)
                        Text(f.source.texte, style = MaterialTheme.typography.bodySmall)
                    }
                    Column(Modifier.weight(1f)) {
                        when (tri(f)) {
                            Tri.IGNORES -> Text("ignoré", style = MaterialTheme.typography.bodySmall)
                            Tri.PROPOSES -> { Text(f.dire, style = MaterialTheme.typography.bodyMedium); Text("proposé", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
                            else -> { Text(f.dire, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold); if (f.confirmer && !toujours) Text("avec confirmation", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
    if (Extension.OPTIMUS.active) EnvoiOptimus(p, toutes)
    ouverte?.let { f ->
        FicheOuverte(p, f, toutes, { ouverte = null }) { n -> garder(toutes.map { if (it.cle == n.cle) n else it }); ouverte = null }
    }
}

@Composable
private fun Titre(t: String, m: Modifier) = Text(t, m, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)

@Composable
private fun TableauCapteurs(p: Pilote, l: List<Fiche>) {
    if (l.isEmpty()) return
    val valeurs by Capteurs.valeurs.collectAsState()
    Carte("Capteurs") {
        l.forEach { f ->
            val v = valeurs[f.cle]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(f.nom, style = MaterialTheme.typography.bodyMedium)
                    Text(f.source.texte, style = MaterialTheme.typography.bodySmall)
                }
                Column(Modifier.weight(1f)) {
                    val t = v?.get("Température")
                    if (t != null) Text(t, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val reste = v?.filterKeys { it != "Température" && it != "Puissance" }?.entries?.joinToString(", ") { "${it.key.lowercase()} ${it.value}" }
                    if (v == null) Text("non lu", style = MaterialTheme.typography.bodySmall)
                    else if (!reste.isNullOrEmpty()) Text(reste, style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider()
        }
        FilledTonalButton(enabled = !p.occupe, onClick = {
            p.faire {
                p.occupe = true
                val e = try { Capteurs.lire(l, insister = true) } finally { p.occupe = false }
                p.messages.showSnackbar(e ?: "Capteurs lus")
            }
        }) { Text("Lire les valeurs") }
    }
}

@Composable
private fun Choix(nom: String, aide: String, valeur: Boolean, changer: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(nom, fontWeight = FontWeight.Bold)
        Text(aide, style = MaterialTheme.typography.bodySmall)
    }
    Switch(valeur, changer, Modifier.padding(start = 8.dp).semantics { contentDescription = nom })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FicheOuverte(p: Pilote, f: Fiche, toutes: List<Fiche>, fermer: () -> Unit, garder: (Fiche) -> Unit) {
    var n by remember { mutableStateOf(f) }
    var retour by remember { mutableStateOf("") }
    val c = LocalContext.current
    val demande = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) retour = "Sans les notifications, la confirmation ne marchera que si l'appli est ouverte."
    }
    val double = toutes.firstOrNull { it.cle != f.cle && it.dire.isNotBlank() && it.dire.trim().equals(n.dire.trim(), true) }
    fun essayer(o: Ordre, mode: String = "") = p.faire {
        retour = "Envoi…"
        retour = Maison.commander(f, o, mode = mode).let { if (it.ok) "Fait" else it.corps }
        p.journal = Stockage.journal()
    }
    AlertDialog(
        onDismissRequest = fermer,
        title = { Text(f.nom) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(n.dire, { n = n.copy(dire = it) }, Modifier.fillMaxWidth(), label = { Text("Je dis") })
                Text(if (n.dire.isBlank()) "Vide : cet appareil sera ignoré." else "Pas besoin du mot exact : l'IA comprend les tournures proches.", style = MaterialTheme.typography.bodySmall)
                if (double != null) Text("Déjà utilisé pour ${double.nom} : le lapin demandera lequel.", fontWeight = FontWeight.Bold)
                if (!f.capteur) {
                    Choix("Confirmation", if (Stockage.toujoursConfirmer) "Déjà demandée pour tous les appareils" else "Demander oui ou non sur le téléphone", n.confirmer) { v ->
                        n = n.copy(confirmer = v)
                        if (v && !Confirmation.permise(c)) Confirmation.autoriser(c) { demande.launch(it) }
                    }
                    if (f.volet) Choix("Sens inversé", "Allumer ferme, éteindre ouvre", n.inverse) { n = n.copy(inverse = it) }
                    if (Ordre.TEMPERATURE in f.ordres) Choix("Température réglable", "A activer si l'appareil l'accepte vraiment", n.temperature) { n = n.copy(temperature = it) }
                    Text("Essayer maintenant")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        f.ordres.filter { it != Ordre.VARIER && it != Ordre.MODE && it != Ordre.TEMPERATURE }.forEach { o ->
                            FilledTonalButton(onClick = { essayer(o) }) { Text(if (f.volet && o == Ordre.ALLUMER) (if (n.inverse) "Fermer" else "Ouvrir") else if (f.volet && o == Ordre.ETEINDRE) (if (n.inverse) "Ouvrir" else "Fermer") else o.texte) }
                        }
                        f.modes.forEach { m -> TextButton(onClick = { essayer(Ordre.MODE, m) }) { Text(nomMode(m, f.modes)) } }
                    }
                }
                if (retour.isNotEmpty()) Text(retour, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = { Button(onClick = { garder(n.copy(dire = n.dire.trim(), enregistree = true)) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = fermer) { Text("Annuler") } }
    )
}

private fun erreurIllisibles(s: Source = Source.TUYA): String? =
    Tuya.illisibles.takeIf { s == Source.TUYA && Extension.TUYA.active && it.isNotEmpty() }?.let { "Pas lus cette fois, relis la liste : " + it.joinToString() }

/** Rien ne part tout seul : l'utilisateur envoie son tableau quand il le veut. */
@Composable
private fun EnvoiOptimus(p: Pilote, fiches: List<Fiche>) = Carte("Optimus pour Alexa") {
    var envois by remember { mutableStateOf(0) }
    val pret = Stockage.adresseOptimus.isNotEmpty()
    val n = fiches.count { Optimus.partage(it) }
    val aJour = remember(envois, fiches) { Optimus.aJour }
    Text("Envoie ton tableau à Optimus, pour dire les mêmes noms à Alexa. Seules les fiches enregistrées partent, jamais tes jetons." + if (Extension.HOME.active || Extension.AUTRE.active) " Home Assistant et Autre restent propres au lapin." else "", style = MaterialTheme.typography.bodyMedium)
    Text(
        if (!pret) "Saisis d'abord son adresse dans l'onglet Lapin." else if (n == 0) "Aucune fiche enregistrée pour l'instant." else if (aJour) "Optimus a déjà ce tableau." else "Tableau modifié ou pas encore envoyé.",
        fontWeight = FontWeight.Bold
    )
    Button(enabled = pret && n > 0 && !p.occupe, onClick = {
        p.faire {
            p.occupe = true
            val r = try { Optimus.envoyer() } finally { p.occupe = false }
            envois++
            p.journal = Stockage.journal()
            p.messages.showSnackbar(r.corps)
        }
    }) { Text("Envoyer à Optimus ($n)") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdresseOptimus(p: Pilote) = Carte("Optimus pour Alexa") {
    var adresse by remember { mutableStateOf("") }
    var voir by remember { mutableStateOf(false) }
    var garde by remember { mutableStateOf(Stockage.adresseOptimus.isNotEmpty()) }
    val valable = Optimus.adresseValable(adresse)
    OutlinedTextField(
        adresse, { adresse = it }, Modifier.fillMaxWidth(), singleLine = !voir,
        label = { Text(if (garde) "Adresse enregistrée" else "Adresse d'Optimus") },
        visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { voir = !voir }) {
                Icon(painterResource(if (voir) R.drawable.oeil_barre else R.drawable.oeil), if (voir) "Masquer l'adresse d'Optimus" else "Voir l'adresse d'Optimus")
            }
        }
    )
    Text(
        if (adresse.isNotBlank() && !valable) "Il faut l'adresse complète : https://, puis le nom du service, une barre et le code."
        else "La même que dans la console Alexa, avec le code à la fin. Elle reste chiffrée sur ce téléphone.",
        style = MaterialTheme.typography.bodySmall
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = valable, onClick = {
            Stockage.adresseOptimus = adresse
            adresse = ""; garde = true; voir = false
            p.faire { p.messages.showSnackbar("Adresse enregistrée : envoie ton tableau depuis l'onglet Maison") }
        }) { Text("Enregistrer") }
        if (garde) TextButton(onClick = { Stockage.adresseOptimus = ""; garde = false }) { Text("Oublier l'adresse") }
    }
}

/** Fenetre « oui ou non », quel que soit l'onglet. */
@Composable
internal fun FenetreConfirmation(quoi: String, repondre: (Boolean) -> Unit) = AlertDialog(
    onDismissRequest = { repondre(false) },
    title = { Text("Tu confirmes ?") },
    text = { Column(Modifier.verticalScroll(rememberScrollState())) { quoi.split("\n").forEach { Text(it) } } },
    confirmButton = { Button(onClick = { repondre(true) }) { Text("Oui") } },
    dismissButton = { TextButton(onClick = { repondre(false) }) { Text("Non") } }
)

/** Jeton d'un fournisseur : saisi, chiffre, puis la liste est lue aussitot. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JetonMaison(p: Pilote, s: Source, aide: String) = Carte(s.extension.texte) {
    var jeton by remember { mutableStateOf("") }
    var voir by remember { mutableStateOf(false) }
    var garde by remember { mutableStateOf(Stockage.jetonMaison(s).isNotEmpty()) }
    OutlinedTextField(
        jeton, { jeton = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (garde) "Jeton enregistré" else "Jeton ${s.texte}") },
        visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { voir = !voir }) {
                Icon(painterResource(if (voir) R.drawable.oeil_barre else R.drawable.oeil), if (voir) "Masquer le jeton ${s.texte}" else "Voir le jeton ${s.texte}")
            }
        }
    )
    Text("$aide Il reste chiffré sur ce téléphone.", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = (jeton.isNotBlank() || garde) && !p.occupe, onClick = {
            if (jeton.isNotBlank()) Stockage.garderJetonMaison(s, jeton)
            jeton = ""; garde = true; voir = false
            p.faire {
                p.occupe = true
                val r = try { Maison.relire(s) } finally { p.occupe = false }
                p.messages.showSnackbar(if (r.ok) erreurIllisibles(s) ?: "${Stockage.fiches.count { it.source == s }} appareils lus : règle-les dans l'onglet Maison" else r.corps)
            }
        }) { Text("Enregistrer et lire") }
        if (garde) TextButton(onClick = { Stockage.garderJetonMaison(s, ""); garde = false }) { Text("Oublier le jeton") }
    }
}

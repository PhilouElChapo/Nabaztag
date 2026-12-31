package io.github.philouelchapo.nabplus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
private fun ChampJeton(valeur: String, nom: String, changer: (String) -> Unit) {
    var voir by remember { mutableStateOf(false) }
    OutlinedTextField(
        valeur, changer, Modifier.fillMaxWidth(), singleLine = !voir, label = { Text(nom) },
        visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { IconButton(onClick = { voir = !voir }) { Icon(painterResource(if (voir) R.drawable.oeil_barre else R.drawable.oeil), if (voir) "Masquer le jeton" else "Voir le jeton") } }
    )
}

@Composable
private fun Avertissement(adresse: String) {
    val a = adresse.trim()
    val t = if (a.isEmpty()) null else if (!adresseWeb(a)) "Adresse incomplète : elle commence par https:// ou http://" else avertirAdresse(a)
    if (t != null) Text(t, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

/** Une adresse et un jeton, rien d'autre. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReglagesHome(p: Pilote) = Carte("Home Assistant") {
    var adresse by remember { mutableStateOf(Stockage.adresseHome) }
    var jeton by remember { mutableStateOf("") }
    var garde by remember { mutableStateOf(Stockage.jetonMaison(Source.HOME).isNotEmpty()) }
    OutlinedTextField(adresse, { adresse = it }, Modifier.fillMaxWidth(), label = { Text("Adresse") }, placeholder = { Text("https://maison.exemple.fr") })
    Avertissement(adresse)
    ChampJeton(jeton, if (garde) "Jeton enregistré" else "Jeton") { jeton = it }
    Text("Dans Home Assistant : ton profil, Sécurité, puis Jetons d'accès longue durée. Il reste chiffré sur ce téléphone.", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = adresseWeb(adresse) && (jeton.isNotBlank() || garde) && !p.occupe, onClick = {
            // un jeton deja enregistre ne part jamais vers une nouvelle adresse sans etre ressaisi
            val change = racineHome(adresse) != racineHome(Stockage.adresseHome)
            if (change && jeton.isBlank() && garde) p.faire { p.messages.showSnackbar("L'adresse a changé : ressaisis aussi le jeton") }
            else {
                Stockage.adresseHome = racineHome(adresse)
                if (jeton.isNotBlank()) Stockage.garderJetonMaison(Source.HOME, jeton)
                adresse = Stockage.adresseHome; jeton = ""; garde = true
                p.faire {
                    p.occupe = true
                    val r = try { Maison.relire(Source.HOME) } finally { p.occupe = false }
                    p.messages.showSnackbar(if (r.ok) "${Stockage.fiches.count { it.source == Source.HOME }} appareils et capteurs lus : règle-les dans l'onglet Maison" else r.corps)
                }
            }
        }) { Text("Enregistrer et lire") }
        if (garde || adresse.isNotEmpty()) TextButton(onClick = { Stockage.garderJetonMaison(Source.HOME, ""); Stockage.adresseHome = ""; adresse = ""; jeton = ""; garde = false }) { Text("Oublier") }
    }
}

@Composable
internal fun ReglagesAutre(p: Pilote) = Carte("Autre") {
    var l by remember { mutableStateOf(Stockage.autres) }
    var ouvert by remember { mutableStateOf<Autre?>(null) }
    fun garder(n: List<Autre>) {
        l = n.sortedBy { it.nom.lowercase() }
        Stockage.autres = l
        p.faire { Maison.relire(Source.AUTRE) }
    }
    Text("Pour tout appareil qui obéit à une adresse web : une box, une prise, un service.", style = MaterialTheme.typography.bodyMedium)
    l.forEach { a -> OutlinedButton(onClick = { ouvert = a }, Modifier.fillMaxWidth()) { Text(a.nom) } }
    Button(onClick = { ouvert = Autre(java.util.UUID.randomUUID().toString(), "", "") }) { Text("Ajouter un appareil") }
    Text("Adresses et jetons restent chiffrés sur ce téléphone.", style = MaterialTheme.typography.bodySmall)
    ouvert?.let { a ->
        FicheAutre(a, l.any { it.id == a.id }, { ouvert = null }, { garder(l.filter { it.id != a.id }); ouvert = null }) { n ->
            garder(l.filter { it.id != n.id } + n)
            ouvert = null
            p.faire { p.messages.showSnackbar("Enregistré : dis comment tu l'appelles dans l'onglet Maison") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FicheAutre(a: Autre, existe: Boolean, fermer: () -> Unit, supprimer: () -> Unit, garder: (Autre) -> Unit) {
    var n by remember { mutableStateOf(a) }
    AlertDialog(
        onDismissRequest = fermer,
        title = { Text(if (existe) a.nom else "Nouvel appareil") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(n.nom, { n = n.copy(nom = it) }, Modifier.fillMaxWidth(), label = { Text("Nom") })
                OutlinedTextField(n.allumer, { n = n.copy(allumer = it) }, Modifier.fillMaxWidth(), label = { Text("Adresse pour allumer") })
                Avertissement(n.allumer)
                OutlinedTextField(n.eteindre, { n = n.copy(eteindre = it) }, Modifier.fillMaxWidth(), label = { Text("Pour éteindre (facultatif)") })
                Avertissement(n.eteindre)
                Text("Sans adresse pour éteindre, l'appareil est un simple bouton. Pour un volet, allumer veut dire ouvrir.", style = MaterialTheme.typography.bodySmall)
                ChampJeton(n.jeton, "Jeton (facultatif)") { n = n.copy(jeton = it) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!n.post, { n = n.copy(post = false) }, { Text("GET (le plus courant)") })
                    FilterChip(n.post, { n = n.copy(post = true) }, { Text("POST") })
                }
                if (existe) FilledTonalButton(onClick = supprimer) { Text("Supprimer cet appareil", fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = {
            Button(enabled = n.nom.isNotBlank() && adresseWeb(n.allumer) && (n.eteindre.isBlank() || adresseWeb(n.eteindre)), onClick = {
                garder(n.copy(nom = n.nom.trim(), allumer = n.allumer.trim(), eteindre = n.eteindre.trim(), jeton = n.jeton.trim()))
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = fermer) { Text("Annuler") } }
    )
}

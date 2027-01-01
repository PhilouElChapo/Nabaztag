package io.github.philouelchapo.nabplus

import android.content.Context
import android.graphics.BitmapFactory
import android.location.Geocoder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

// ---- projection de la carte : le monde entier tient dans un carre de 0 a 1

fun enX(longitude: Double): Double = (longitude + 180) / 360
fun enY(latitude: Double): Double = latitude.coerceIn(-85.0, 85.0).let { Math.toRadians(it) }.let { (1 - ln(tan(it) + 1 / cos(it)) / PI) / 2 }
fun enLongitude(x: Double): Double = x * 360 - 180
fun enLatitude(y: Double): Double = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))

data class Tuile(val z: Int, val x: Int, val y: Int)

/** Les carres d'image qui couvrent l'ecran. cote : taille d'une tuile a l'ecran, en pixels. */
fun tuilesVisibles(x: Double, y: Double, z: Int, cote: Double, largeur: Int, hauteur: Int): List<Tuile> {
    val n = 1 shl z
    val (cx, cy) = x * n to y * n
    val dx = largeur / 2.0 / cote
    val dy = hauteur / 2.0 / cote
    return (floor(cy - dy).toInt()..floor(cy + dy).toInt()).filter { it in 0 until n }.flatMap { b -> (floor(cx - dx).toInt()..floor(cx + dx).toInt()).map { a -> Tuile(z, a, b) } }
}

/** Fond de carte OpenStreetMap. Ses regles : se nommer, garder les images au moins sept jours, deux telechargements a la fois, citer la source. */
object FondDeCarte {
    private val file = Semaphore(2)
    private const val GARDER = 30L * 86_400_000

    suspend fun lire(c: Context, t: Tuile): ImageBitmap? = withContext(Dispatchers.IO) {
        val n = 1 shl t.z
        val x = ((t.x % n) + n) % n
        val f = File(File(c.cacheDir, "carte").apply { mkdirs() }, "${t.z}_${x}_${t.y}.png")
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > GARDER) file.withPermit { telecharger("https://tile.openstreetmap.org/${t.z}/$x/${t.y}.png", f) }
        if (!f.exists()) null else BitmapFactory.decodeFile(f.path)?.asImageBitmap() ?: run { f.delete(); null }
    }

    private fun telecharger(url: String, f: File) {
        var h: HttpURLConnection? = null
        try {
            h = URL(url).openConnection() as HttpURLConnection
            h.connectTimeout = 8_000
            h.readTimeout = 15_000
            h.setRequestProperty("User-Agent", "NabaztagPlus/${BuildConfig.VERSION_NAME} (Android; +https://github.com/PhilouElChapo/Nabaztag)")
            if (h.responseCode != 200) return
            val b = h.inputStream.use { it.readBytes() }
            val brouillon = File(f.path + ".tmp")
            brouillon.writeBytes(b)
            brouillon.renameTo(f)
        } catch (e: java.io.IOException) {
            // hors ligne : la case reste grise
        } finally {
            h?.disconnect()
        }
    }
}

data class Trouve(val nom: String, val latitude: Double, val longitude: Double)

/** Le service d'adresses d'Android. null : il ne repond pas. */
suspend fun chercherAdresse(c: Context, texte: String): List<Trouve>? = withContext(Dispatchers.IO) {
    try {
        @Suppress("DEPRECATION")                                            // la version moderne n'existe pas avant Android 13
        Geocoder(c).getFromLocationName(texte, 5).orEmpty().map { a -> Trouve(a.getAddressLine(0) ?: texte, a.latitude, a.longitude) }.distinctBy { it.nom }
    } catch (e: java.io.IOException) {
        null
    }
}

/** Carte plein ecran : on la fait glisser sous l'epingle, qui reste au milieu. */
@Composable
internal fun ChoixSurCarte(nom: String, depart: Pair<Double, Double>?, rayon: Int, fermer: () -> Unit, choisir: (Double, Double) -> Unit) =
    Dialog(fermer, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) { PageCarte(nom, depart, rayon, fermer, choisir) }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageCarte(nom: String, depart: Pair<Double, Double>?, rayon: Int, fermer: () -> Unit, choisir: (Double, Double) -> Unit) {
    val c = LocalContext.current
    val portee = rememberCoroutineScope()
    val clavier = LocalFocusManager.current
    var x by remember { mutableDoubleStateOf(enX(depart?.second ?: 2.5)) }
    var y by remember { mutableDoubleStateOf(enY(depart?.first ?: 46.6)) }
    var zoom by remember { mutableDoubleStateOf(if (depart == null) 5.0 else 16.0) }
    var texte by remember { mutableStateOf("") }
    var trouves by remember { mutableStateOf(emptyList<Trouve>()) }
    var message by remember { mutableStateOf("") }
    fun aller(t: Trouve) { x = enX(t.longitude); y = enY(t.latitude); zoom = 17.0; trouves = emptyList(); message = "" }
    fun chercher() {
        if (texte.isBlank()) return
        clavier.clearFocus()
        message = "Recherche…"
        portee.launch {
            val l = chercherAdresse(c, texte.trim())
            message = if (l == null) "La recherche ne répond pas : vérifie Internet, ou fais glisser la carte." else if (l.isEmpty()) "Adresse introuvable." else ""
            if (l?.size == 1) aller(l[0]) else trouves = l.orEmpty()
        }
    }
    val recherche: @Composable () -> Unit = {
        Text("Où se trouve « $nom » ?", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                texte, { texte = it }, Modifier.weight(1f), singleLine = true, label = { Text("Adresse ou ville") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { chercher() })
            )
            FilledTonalButton(onClick = { chercher() }) { Text("OK") }
        }
        if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
        trouves.forEach { t -> Text(t.nom, Modifier.fillMaxWidth().clickable { aller(t) }.padding(vertical = 12.dp)) }
    }
    val carte: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            Plan(x, y, zoom, rayon) { dx, dy, z ->
                zoom = (zoom + z).coerceIn(3.0, 19.0)
                x = ((x + dx) % 1.0 + 1.0) % 1.0
                y = (y + dy).coerceIn(0.0, 1.0)
            }
            Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((signe, quoi, pas) in listOf(Triple("+", "Agrandir la carte", 1.0), Triple("−", "Réduire la carte", -1.0)))
                    FilledTonalButton(onClick = { zoom = (zoom.roundToInt() + pas).coerceIn(3.0, 19.0) }, Modifier.semantics { contentDescription = quoi }) { Text(signe) }
            }
            Text("© OpenStreetMap", Modifier.align(Alignment.BottomEnd).background(Color(0xCCFFFFFF)).padding(horizontal = 4.dp), color = Color.Black, style = MaterialTheme.typography.labelSmall)
        }
    }
    val fin: @Composable () -> Unit = {
        Text("Fais glisser la carte pour mettre le lieu sous l'épingle. Le cercle montre la distance choisie, $rayon m.", style = MaterialTheme.typography.bodySmall)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = fermer) { Text("Annuler") }
            // trop loin, l'epingle couvre tout un quartier : l'emplacement serait faux sans qu'on le voie
            Button(enabled = zoom >= 14.0, onClick = { choisir(enLatitude(y), enLongitude(x)) }) { Text(if (zoom >= 14.0) "Choisir ce lieu" else "Agrandis d'abord la carte") }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val moitie = maxHeight * 0.5f
        if (maxWidth > maxHeight) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            carte(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { recherche(); fin() }
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.heightIn(max = moitie).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { recherche() }
            carte(Modifier.weight(1f).fillMaxWidth())
            fin()
        }
    }
}

/** bouger : deplacement du centre (monde de 0 a 1) et changement de zoom. */
@Composable
private fun Plan(x: Double, y: Double, zoom: Double, rayon: Int, bouger: (Double, Double, Double) -> Unit) {
    val c = LocalContext.current
    val base = with(LocalDensity.current) { 192.dp.toPx() }.toDouble()
    var taille by remember { mutableStateOf(IntSize.Zero) }
    val images = remember { mutableStateMapOf<Tuile, ImageBitmap>() }
    val courant = rememberUpdatedState(Triple(x, y, zoom))
    fun etage(z: Double) = floor(z + 0.01).toInt().coerceIn(3, 19)
    LaunchedEffect(base) {
        snapshotFlow { courant.value.let { (a, b, z) -> tuilesVisibles(a, b, etage(z), base * 2.0.pow(z - etage(z)), taille.width, taille.height) } }.collectLatest { l ->
            if (images.size > 120) images.keys.filter { it !in l }.forEach { images.remove(it) }
            coroutineScope {
                l.filter { it !in images }.forEach { t ->
                    launch { FondDeCarte.lire(c, t)?.let { images[t] = it } }
                }
            }
        }
    }
    val epingle = MaterialTheme.colorScheme.primary
    Canvas(
        Modifier.fillMaxSize().clipToBounds().background(Color(0xFFE0E0E0)).onSizeChanged { taille = it }.semantics { contentDescription = "Carte" }
            .pointerInput(base) {
                detectTransformGestures { _, pan, echelle, _ ->
                    val monde = base * 2.0.pow(courant.value.third)
                    bouger(-pan.x / monde, -pan.y / monde, if (echelle == 1f) 0.0 else ln(echelle.toDouble()) / ln(2.0))
                }
            }
    ) {
        val z = etage(zoom)
        val cote = base * 2.0.pow(zoom - z)
        val n = 1 shl z
        tuilesVisibles(x, y, z, cote, size.width.toInt(), size.height.toInt()).forEach { t ->
            images[t]?.let { i ->
                val gauche = (size.width / 2 + (t.x - x * n) * cote)
                val haut = (size.height / 2 + (t.y - y * n) * cote)
                drawImage(i, dstOffset = IntOffset(floor(gauche).toInt(), floor(haut).toInt()), dstSize = ceil(cote).toInt().let { IntSize(it + 1, it + 1) })
            }
        }
        val metre = n * cote / (40_075_017 * cos(Math.toRadians(enLatitude(y))))
        drawCircle(epingle.copy(alpha = 0.18f), (rayon * metre).toFloat())
        drawCircle(epingle, (rayon * metre).toFloat(), style = Stroke(2.dp.toPx()))
        val pointe = center
        val tete = Offset(pointe.x, pointe.y - 26.dp.toPx())
        drawLine(epingle, pointe, tete, 4.dp.toPx())
        drawCircle(epingle, 10.dp.toPx(), tete)
        drawCircle(Color.White, 4.dp.toPx(), tete)
    }
}

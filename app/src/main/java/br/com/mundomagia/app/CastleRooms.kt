package br.com.mundomagia.app

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal val CastleNight = Color(0xFF070A1C)
internal val CastleLight = Color(0xFFFFE6B0)
private val CastleGold = Color(0xFFFFD27E)
private val CastleInk = Color(0xE00B0E26)

/** One place to enter. [door] is where its lit window is in the picture and [sign] where its name hangs (0..1). */
internal data class CastleDoor(
    val id: String, val title: String, val line: String, val icon: String,
    val sign: Offset = Offset.Zero, val door: Offset = Offset(.5f, .5f), val short: String = title,
)

private const val BOOK = "M12 6c-2-2-5-2.5-9-2v14c4-.5 7 0 9 2 2-2 5-2.5 9-2V4c-4-.5-7 0-9 2zM12 6v14"
private const val WAND = "M4 20L16 8M14 6l4 4M18 3v3M21 6h-3M20 2l-1 1"
private const val GEAR = "M12 8.5a3.5 3.5 0 1 0 0 7a3.500 3.500 0 1 0 0 -7M12 3v3M12 18v3M3 12h3M18 12h3M5.600 5.600l2.200 2.200M16.200 16.200l2.200 2.200M18.400 5.600l-2.200 2.200M7.800 16.200l-2.200 2.200"

internal val castleDoors = listOf(
    CastleDoor("VISUAL", "Efeitos", "Magias que você vê e a câmera mágica", "M12 3l2 6 6 2-6 2-2 6-2-6-6-2 6-2z", Offset(.50f, .265f), Offset(.505f, .305f)),
    CastleDoor("ADVENTURES", "Aventuras", "Escola, minijogos e missões", "M5 21V4l13 4-13 4", Offset(.25f, .35f), Offset(.31f, .437f)),
    CastleDoor("HOME", "Casa encantada", "As lâmpadas e as cenas da sua casa", "M3 12l9-8 9 8M6 10v10h12V10M10 20v-6h4v6", Offset(.73f, .37f), Offset(.675f, .434f)),
    CastleDoor("BOOK", "Livro de feitiços", "Todos os feitiços para aprender", BOOK, Offset(.28f, .50f), Offset(.265f, .55f)),
    CastleDoor("MULTIPLAYER", "Duelos e Multiplayer", "Treinar ou duelar com um amigo", WAND, Offset(.74f, .475f), Offset(.727f, .565f), "Duelos"),
    CastleDoor("TRAINING", "Treinamento", "Desenhe com a mão e melhore", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0 -18M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0 -8M12 12h0", Offset(.50f, .575f), Offset(.51f, .55f)),
    CastleDoor("WAND", "Varinha", "Ligar a varinha, bateria e sinal", WAND, Offset(.50f, .67f), Offset(.53f, .705f)),
)
internal val castleButtons = listOf(
    CastleDoor("SCHOOL", "Meu perfil", "Seu nome, sua casa e seus feitiços", "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0 -8M4 21c0-5 4-7 8-7s8 2 8 7"),
    CastleDoor("TOWER", "Ajustes", "Configurações, televisões e a história do app", GEAR),
)
internal val towerDoors = listOf(
    CastleDoor("SETTINGS", "Configurações", "Som, letras e movimento", GEAR, door = Offset(.5f, .55f)),
    CastleDoor("TV", "Televisões", "Leve a magia para a TV", "M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2zM8 21h8M12 17v4", door = Offset(.5f, .55f)),
    CastleDoor("ABOUT", "Sobre", "A história de quem criou o castelo", BOOK, door = Offset(.5f, .55f)),
)

internal val libraryDoor = CastleDoor("open_book", "Abrir o livro", "Todos os feitiços para aprender", BOOK, door = Offset(.5f, .735f))
internal val profileDoors = listOf(
    CastleDoor("my_profile", "Meu perfil", "Seu nome, sua mão e sua casa", "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0 -8M4 21c0-5 4-7 8-7s8 2 8 7", door = Offset(.5f, .60f)),
    CastleDoor("companion", "Companheiro mágico", "A coruja Aurora e suas medalhas", "M6 20V9a6 6 0 0 1 12 0v11zM9.500 10h0M14.500 10h0M11 13l1 1.500 1-1.500", door = Offset(.5f, .60f)),
    CastleDoor("personal_spells", "Meus feitiços", "Os feitiços que você inventou", WAND, door = Offset(.5f, .60f)),
)

/** The common room of each house. Without a house, the room of the castle. */
internal fun commonRoomPicture(house: String) = when (house) {
    "gryffindor" -> R.drawable.room_gryffindor
    "hufflepuff" -> R.drawable.room_hufflepuff
    "ravenclaw" -> R.drawable.room_ravenclaw
    "slytherin" -> R.drawable.room_slytherin
    else -> R.drawable.room_castle
}
internal fun commonRoomTitle(house: String) = when (house) {
    "gryffindor" -> "Salão da Grifinória"
    "hufflepuff" -> "Salão da Lufa-Lufa"
    "ravenclaw" -> "Salão da Corvinal"
    "slytherin" -> "Salão da Sonserina"
    else -> "Salão comunal"
}

/** The internet room only exists when an adult has already set the family's server. */
internal fun duelDoors(roomServer: String?) = listOfNotNull(
    CastleDoor("training_duel", "Duelo de treinamento", "Sozinho, contra o castelo", WAND, door = Offset(.5f, .42f)),
    CastleDoor("arena", "Arena local", "Dois bruxos, um celular", "M9 2.500h6a2 2 0 0 1 2 2v15a2 2 0 0 1 -2 2H9a2 2 0 0 1 -2 -2v-15a2 2 0 0 1 2 -2zM10 9l4 4M14 9l-4 4", door = Offset(.5f, .42f)),
    CastleDoor("lan", "Duelo em rede", "Dois celulares na mesma casa", "M3 9a13 13 0 0 1 18 0M6 12.500a8.500 8.500 0 0 1 12 0M9 16a4.300 4.300 0 0 1 6 0M12 19.500h0", door = Offset(.5f, .42f)),
    CastleDoor("private_room", "Sala privada", "Com um amigo que está longe", "M5 21V10a7 7 0 0 1 14 0v11zM12 21V3M15 14.500h0", door = Offset(.5f, .42f)).takeIf { roomServer != null },
)

private val pictures = object : LruCache<Int, Bitmap>(56 * 1024 * 1024) {
    override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount
}

/** Decoded away from the screen thread; null while it is not ready. */
@Composable
internal fun castlePicture(id: Int): ImageBitmap? {
    val resources = LocalContext.current.applicationContext.resources
    var bitmap by remember(id) { mutableStateOf(pictures.get(id)) }
    LaunchedEffect(id) {
        if (bitmap == null) bitmap = withContext(Dispatchers.IO) { readPicture(resources, id) }
    }
    return remember(bitmap) { bitmap?.asImageBitmap() }
}
private val reading = Mutex()
/** One at a time: whoever opens a door while its picture is being prepared waits for that one instead of reading it again. */
private suspend fun readPicture(resources: Resources, id: Int): Bitmap? = reading.withLock {
    pictures.get(id) ?: BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })?.also { pictures.put(id, it) }
}

/** While the child looks at the castle, the next rooms get ready, so no door opens onto the dark. */
@Composable
internal fun PrepareRooms(house: String) {
    val resources = LocalContext.current.applicationContext.resources
    LaunchedEffect(house) {
        withContext(Dispatchers.IO) {
            for (id in listOf(R.drawable.castle_menu, commonRoomPicture(house), R.drawable.castle_library, R.drawable.castle_duels, R.drawable.castle_tower)) readPicture(resources, id)
        }
    }
}

/** Where the whole picture is when it covers an area of this size: the drawn life follows it on any screen. */
internal fun pictureFrame(area: Size, picture: Size = PICTURE): Rect {
    val scale = maxOf(area.width / picture.width, area.height / picture.height)
    val drawn = Size(picture.width * scale, picture.height * scale)
    return Rect(Offset((area.width - drawn.width) / 2f, (area.height - drawn.height) / 2f), drawn)
}
private val PICTURE = Size(810f, 1755f)
private fun Rect.at(point: Offset) = Offset(left + width * point.x, top + height * point.y)

/** The scene and what moves in it. [life] receives the phase of a slow cycle; without motion it is one still moment. */
@Composable
internal fun CastlePicture(id: Int, modifier: Modifier, motion: Boolean, life: DrawScope.(Float) -> Unit) {
    val picture = castlePicture(id)
    val phase = scenePhase(motion, 24_000, still = .5f)
    Box(modifier.clipToBounds().background(CastleNight)) {
        if (picture != null) {
            Image(picture, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Canvas(Modifier.matchParentSize()) { life(phase.value) }
        }
    }
}

private const val TURN = 2f * PI.toFloat()
/** Whole turns per cycle, so the loop has no visible seam. */
private fun wave(phase: Float, turns: Int, shift: Float) = .5f + .5f * sin((phase * turns + shift) * TURN)
private fun flicker(phase: Float, seed: Int) =
    .50f + .22f * wave(phase, 11 + seed % 5, seed * .37f) + .18f * wave(phase, 23 + seed % 7, seed * .61f) + .10f * wave(phase, 41, seed * .13f)

private fun DrawScope.glow(at: Offset, radius: Float, color: Color, alpha: Float) =
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), at, radius), radius, at, blendMode = BlendMode.Plus)

private fun DrawScope.stars(frame: Rect, phase: Float, amount: Int, depth: Float) = repeat(amount) { i ->
    val at = frame.at(Offset(i * .618034f % 1f, i * .381966f % 1f * depth))
    val shine = wave(phase, 3 + i % 6, i * .29f).let { it * it * it }
    // Two plain circles: this runs on every frame, and a gradient for each star would be wasteful.
    val radius = (.5f + i % 3 * .25f).dp.toPx() * (.7f + shine * .6f)
    drawCircle(Color(0xFFDDE8FF).copy(alpha = .16f * shine), radius * 2.8f, at)
    drawCircle(Color(0xFFF2F6FF).copy(alpha = .9f * shine), radius, at)
}

private fun DrawScope.mist(frame: Rect, phase: Float, height: Float, color: Color) = repeat(5) { i ->
    val x = (i * .27f + phase * (if (i % 2 == 0) 1f else -1f) + 2f) % 1f
    val at = frame.at(Offset(-.35f + x * 1.7f, height + i % 3 * .025f))
    val edge = sin(x * PI.toFloat())
    scale(1f, .22f, at) { drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .20f * edge), Color.Transparent), at, frame.width * .5f), frame.width * .5f, at) }
}

internal fun DrawScope.gateLife(phase: Float) {
    val frame = pictureFrame(size)
    stars(frame, phase, 26, .30f)
    glow(frame.at(Offset(.255f, .34f)), frame.width * .22f, Color(0xFFBFD4FF), .12f + .08f * wave(phase, 2, 0f))
    for ((i, at) in listOf(Offset(.28f, .64f), Offset(.51f, .60f), Offset(.74f, .64f), Offset(.46f, .57f)).withIndex())
        glow(frame.at(at), frame.width * .09f, CastleGold, .35f * flicker(phase, i))
    mist(frame, phase, .74f, Color(0xFF9FB4E6))
}

internal fun DrawScope.castleLife(phase: Float) {
    val frame = pictureFrame(size)
    stars(frame, phase, 34, .32f)
    for ((i, door) in castleDoors.withIndex()) glow(frame.at(door.door), frame.width * .11f, Color(0xFFFFB45A), .38f * flicker(phase, i))
    // Three lanterns rock on the lake.
    for ((i, at) in listOf(Offset(.267f, .765f), Offset(.41f, .748f), Offset(.665f, .756f)).withIndex())
        glow(frame.at(at + Offset(0f, .003f * wave(phase, 6, i * .3f))), frame.width * .05f, CastleGold, .55f * flicker(phase, i + 9))
    // Light broken by the small waves.
    repeat(22) { i ->
        val column = listOf(.265f, .53f, .725f)[i % 3]
        val y = .82f + i * .0072f
        val half = frame.width * (.012f + .022f * wave(phase, 7 + i % 4, i * .41f))
        val at = frame.at(Offset(column + .012f * (wave(phase, 5, i * .23f) - .5f), y))
        drawLine(CastleGold.copy(alpha = .10f + .30f * wave(phase, 9 + i % 5, i * .57f)), at - Offset(half, 0f), at + Offset(half, 0f), 1.4.dp.toPx(), StrokeCap.Round, blendMode = BlendMode.Plus)
    }
    mist(frame, phase, .70f, Color(0xFFB9A3D8))
    // Now and then an owl crosses the sky.
    val flight = (phase * 2f % 1f) / .42f
    if (flight in 0f..1f) owl(frame.at(Offset(-.08f + 1.16f * flight, .20f - .07f * sin(flight * PI.toFloat()))), frame.width * .030f, sin(flight * TURN * 13f))
}

private fun DrawScope.owl(at: Offset, half: Float, beat: Float) {
    val path = Path().apply {
        moveTo(at.x - half, at.y - half * .55f * beat)
        quadraticTo(at.x - half * .45f, at.y - half * .35f * beat - half * .12f, at.x, at.y)
        quadraticTo(at.x + half * .45f, at.y - half * .35f * beat - half * .12f, at.x + half, at.y - half * .55f * beat)
        quadraticTo(at.x + half * .4f, at.y + half * .12f, at.x, at.y + half * .32f)
        quadraticTo(at.x - half * .4f, at.y + half * .12f, at.x - half, at.y - half * .55f * beat)
    }
    drawPath(path, Color(0xFF141329))
}

internal fun DrawScope.hallLife(phase: Float) {
    val frame = pictureFrame(size)
    for ((i, at) in listOf(Offset(.02f, .468f), Offset(.115f, .468f), Offset(.205f, .468f), Offset(.255f, .468f), Offset(.77f, .468f), Offset(.815f, .468f), Offset(.89f, .468f), Offset(.985f, .468f)).withIndex())
        glow(frame.at(at), frame.width * .09f, Color(0xFFFFA24A), .42f * flicker(phase, i))
    glow(frame.at(Offset(.5f, .40f)), frame.width * .32f, Color(0xFFB9A8FF), .10f + .10f * wave(phase, 2, 0f))
    floatingDust(phase * 3f % 1f, 26)
}

internal fun DrawScope.towerLife(phase: Float) {
    val frame = pictureFrame(size)
    glow(frame.at(Offset(.5f, .54f)), frame.width * .30f, CastleGold, .22f + .16f * wave(phase, 4, 0f))
    stars(frame, phase, 22, .26f)
    floatingDust(phase * 3f % 1f, 20)
}

internal fun DrawScope.libraryLife(phase: Float) {
    val frame = pictureFrame(size)
    glow(frame.at(Offset(.5f, .46f)), frame.width * .26f, Color(0xFF9FC0FF), .08f + .08f * wave(phase, 2, 0f))
    // The open book breathes and its letters rise.
    val book = frame.at(Offset(.5f, .715f))
    glow(book, frame.width * .30f, CastleGold, .20f + .14f * wave(phase, 5, 0f))
    repeat(26) { i ->
        val t = (phase * 3f + i * .381966f) % 1f
        val at = Offset(book.x + frame.width * ((i * .618034f % 1f - .5f) * .34f * (1f - t * .5f) + .02f * sin((phase * 9f + i * .3f) * TURN)), book.y - frame.height * .26f * t)
        drawCircle(CastleLight.copy(alpha = .8f * sin(t * PI.toFloat())), (1.1f + i % 3 * .6f).dp.toPx(), at)
    }
    floatingDust(phase * 3f % 1f, 16)
}

/** The fire never rests and sparks go up the chimney. */
internal fun DrawScope.commonRoomLife(phase: Float, house: Color) {
    val frame = pictureFrame(size)
    val fire = frame.at(Offset(.505f, .605f))
    glow(fire, frame.width * .42f, Color(0xFFFF8A3A), .34f * flicker(phase, 3))
    glow(fire, frame.width * .17f, Color(0xFFFFC46A), .55f * flicker(phase, 8))
    glow(frame.at(Offset(.5f, .40f)), frame.width * .24f, house, .10f + .08f * wave(phase, 3, .2f))
    repeat(20) { i ->
        val t = (phase * (6 + i % 3) + i * .381966f) % 1f
        val at = Offset(fire.x + frame.width * ((i * .618034f % 1f - .5f) * .16f + .015f * sin((phase * 11f + i * .21f) * TURN)), fire.y + frame.height * (.02f - .085f * t))
        drawCircle(Color(0xFFFFB45A).copy(alpha = .9f * (1f - t)), (.8f + i % 3 * .5f).dp.toPx(), at, blendMode = BlendMode.Plus)
    }
    floatingDust(phase * 3f % 1f, 16)
}

/**
 * A place of the castle that fills the screen. Touching a door carries the picture towards it until its light
 * takes over; without motion the door simply opens.
 */
@Composable
internal fun CastlePlace(
    picture: Int, motion: Boolean, from: Offset?, onDoor: (CastleDoor) -> Unit, onStart: () -> Unit,
    life: DrawScope.(Float) -> Unit, content: @Composable BoxScope.(enter: (CastleDoor) -> Unit) -> Unit,
) {
    val zoom = remember { Animatable(if (motion && from != null) .45f else 0f) }
    var pivot by remember { mutableStateOf(from ?: Offset(.5f, .5f)) }
    var entering by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (zoom.value > 0f) zoom.animateTo(0f, tween(650, easing = FastOutSlowInEasing)) }
    val enter: (CastleDoor) -> Unit = { door ->
        if (!entering) {
            entering = true
            onStart()
            if (motion) scope.launch {
                pivot = door.door
                zoom.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                onDoor(door)
            } else onDoor(door)
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds().background(CastleNight)) {
        CastlePicture(picture, Modifier.matchParentSize().graphicsLayer {
            val frame = pictureFrame(size)
            val at = frame.at(pivot)
            transformOrigin = TransformOrigin((at.x / size.width).coerceIn(0f, 1f), (at.y / size.height).coerceIn(0f, 1f))
            scaleX = 1f + 2.6f * zoom.value * zoom.value
            scaleY = scaleX
        }, motion, life)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - zoom.value }) { content(enter) }
        Canvas(Modifier.matchParentSize()) {
            val light = ((zoom.value - .45f) / .55f).coerceIn(0f, 1f)
            if (light > 0f) drawRect(CastleLight.copy(alpha = light * light))
        }
    }
}

/** The light of the door that was just crossed, fading over the new page. It has no semantics and takes no touch. */
@Composable
internal fun CastleDoorLight(crossing: Int, motion: Boolean) {
    // Already full on the first frame: the page never flashes before the light.
    val light = remember(crossing) { Animatable(if (crossing > 0 && motion) 1f else 0f) }
    LaunchedEffect(light) { light.animateTo(0f, tween(620)) }
    Canvas(Modifier.fillMaxSize()) { if (light.value > 0f) drawRect(CastleLight.copy(alpha = light.value)) }
}

/** Every page comes up softly. Content exists only once, so nothing is announced or touched twice. */
@Composable
internal fun Modifier.pageArrival(page: Any?, motion: Boolean): Modifier {
    val shown = remember(page) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(shown) { shown.animateTo(1f, tween(320)) }
    return graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 22.dp.toPx() }
}

/** Title above and choices below, as far apart as the screen allows; it scrolls only when they do not fit. */
@Composable internal fun CastlePage(modifier: Modifier, above: @Composable ColumnScope.() -> Unit, below: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally, above)
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(11.dp), Alignment.CenterHorizontally, below)
        }
    }
}

private val signShadow = Shadow(Color.Black, Offset(0f, 2f), 14f)

@Composable internal fun CastleTitle(text: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, Modifier.fillMaxWidth().semantics { heading() }, color = CastleLight, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineLarge.copy(shadow = signShadow))
        Canvas(Modifier.width(128.dp).height(12.dp).clearAndSetSemantics {}) {
            val y = center.y
            drawLine(CastleGold, Offset(0f, y), Offset(center.x - 12.dp.toPx(), y), 1.dp.toPx())
            drawLine(CastleGold, Offset(center.x + 12.dp.toPx(), y), Offset(size.width, y), 1.dp.toPx())
            val r = 4.dp.toPx()
            drawPath(Path().apply { moveTo(center.x, y - r); lineTo(center.x + r, y); lineTo(center.x, y + r); lineTo(center.x - r, y); close() }, CastleGold)
        }
    }
}

@Composable internal fun CastleLine(text: String) =
    Text(text, Modifier.fillMaxWidth(), color = Color(0xFFF7EBD2), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleMedium.copy(shadow = signShadow))

@Composable internal fun CastleGoldButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Box(
        Modifier.shadow(18.dp, shape, ambientColor = CastleGold, spotColor = CastleGold).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFFFFE3A0), Color(0xFFD69A3E))))
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 30.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color(0xFF2A1705), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge) }
}

@Composable private fun CastlePill(door: CastleDoor, large: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier.clip(shape).clickable(role = Role.Button, onClickLabel = "Entrar", onClick = onClick)
            .heightIn(min = 48.dp).widthIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.shadow(10.dp, shape, ambientColor = CastleGold, spotColor = CastleGold).background(CastleInk, shape)
                .border(BorderStroke(1.dp, Color(0xFFE9B95A)), shape)
                .padding(horizontal = if (large) 20.dp else 13.dp, vertical = if (large) 12.dp else 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
            Text(door.short, color = CastleLight, style = style)
            if (door.short != door.title) Text(door.title.removePrefix(door.short).trim(), color = CastleGold,
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 14.sp))
        }
    }
}

/** A row that says where it leads, for a child who reads and for the screen reader. */
@Composable internal fun CastleRow(door: CastleDoor, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(listOf(CastleInk, Color(0xD91A1236))))
            .border(1.dp, Color(0xFFE9B95A), shape).clickable(role = Role.Button, onClickLabel = "Entrar", onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val path = remember(door.icon) { PathParser().parsePathString(door.icon).toPath() }
        Canvas(Modifier.size(34.dp).clearAndSetSemantics {}) {
            scale(size.minDimension / 24f, Offset.Zero) { drawPath(path, CastleGold, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
        Column(Modifier.weight(1f)) {
            Text(door.title, color = CastleLight, style = MaterialTheme.typography.titleMedium)
            Text(door.line, color = Color(0xFFE9DDC4), style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Start))
        }
    }
}

@Composable internal fun CastleSoundButton(on: Boolean, allowed: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.size(48.dp).toggleable(on && allowed, enabled = allowed, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = "Trilha sonora" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(28.dp)) {
            val live = on && allowed
            val color = if (live) CastleGold else Color(0xFF9AA3BF)
            scale(size.minDimension / 24f, Offset.Zero) {
                val line = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(PathParser().parsePathString("M4 9h4l5-4v14l-5-4H4z").toPath(), color, style = line)
                drawPath(PathParser().parsePathString(if (live) "M16 9a4 4 0 0 1 0 6M18.500 6.500a8 8 0 0 1 0 11" else "M17 9.500l5 5M22 9.500l-5 5").toPath(), color, style = line)
            }
        }
    }
}

/** The castle is the menu. Large letters or a low screen turn the hanging names into a list with the same doors. */
@Composable internal fun BoxScope.CastleMenu(top: @Composable () -> Unit, mission: (@Composable () -> Unit)? = null, enter: (CastleDoor) -> Unit) {
    BoxWithConstraints(Modifier.matchParentSize()) {
        val density = LocalDensity.current
        val list = density.fontScale > 1.2f || maxWidth < 330.dp || maxHeight < 600.dp || maxWidth > maxHeight * .8f
        if (list) {
            CastleRoomMenu("O castelo", "Escolha aonde você quer ir.", castleDoors + castleButtons, top, mission, enter)
        } else {
            val frame = with(density) { pictureFrame(Size(maxWidth.toPx(), maxHeight.toPx())) }
            val margin = with(density) { 6.dp.toPx() }
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.verticalGradient(0f to CastleNight.copy(alpha = .55f), .18f to Color.Transparent, .78f to Color.Transparent, 1f to CastleNight.copy(alpha = .75f)))
                for (door in castleDoors) drawLine(CastleGold.copy(alpha = .55f), frame.at(door.sign), frame.at(door.door), 1.dp.toPx())
            }
            for (door in castleDoors) CastlePill(door, false, Modifier.layout { measurable, constraints ->
                val placed = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val at = frame.at(door.sign)
                layout(placed.width, placed.height) {
                    val limit = (constraints.maxWidth - placed.width - margin).coerceAtLeast(margin)
                    placed.place((at.x - placed.width / 2f).coerceIn(margin, limit).roundToInt(), (at.y - placed.height / 2f).roundToInt())
                }
            }) { enter(door) }
            Column(Modifier.matchParentSize().safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                top()
                CastleTitle("O castelo")
                Spacer(Modifier.weight(1f))
                mission?.invoke()
                CastleLine("Toque em uma janela acesa para entrar.")
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (door in castleButtons) CastlePill(door, true) { enter(door) }
                }
            }
        }
    }
}

/** One thing to do in the room, in front of the picture. */
@Composable internal fun CastleLibrary(top: @Composable () -> Unit, enter: (CastleDoor) -> Unit) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to CastleNight.copy(alpha = .55f), .2f to Color.Transparent, .8f to Color.Transparent, 1f to CastleNight.copy(alpha = .8f)))
        .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        top()
        CastlePage(Modifier.weight(1f), above = { CastleTitle("A biblioteca") }) {
            CastleLine("O livro acordou. Abra para escolher um feitiço.")
            CastleGoldButton(libraryDoor.title) { enter(libraryDoor) }
        }
    }
}

@Composable internal fun CastleRoomMenu(
    title: String, line: String, doors: List<CastleDoor>, top: @Composable () -> Unit, first: (@Composable () -> Unit)? = null, enter: (CastleDoor) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to CastleNight.copy(alpha = .55f), .2f to Color.Transparent, .7f to Color.Transparent, 1f to CastleNight.copy(alpha = .6f)))
        .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        top()
        CastlePage(Modifier.weight(1f), above = {
            CastleTitle(title)
            CastleLine(line)
        }) { first?.invoke(); for (door in doors) CastleRow(door) { enter(door) } }
    }
}

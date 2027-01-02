package br.com.mundomagia.app

import androidx.annotation.DrawableRes
import androidx.compose.ui.draw.paint

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class SchoolDestination(val label: String) {
    BOOK("Abrir Livro de Feitiços"),
    TRAINING("Ir ao treinamento"),
    ADVENTURES("Explorar aventuras"),
}

/** Fixed home hero: the emergency target remains reachable while the menu scrolls.
 * Use the verified panoramic academy artwork; no new private assets or changes to menu cards. */
@Composable
internal fun MagicHomeHeader(onEmergencyStop: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF071426),
        border = BorderStroke(1.dp, Color(0xFFB89A58)),
    ) {
        Box {
            Image(
                painter = painterResource(R.drawable.magic_academy_twilight),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color(0x10071426),
                        .35f to Color.Transparent,
                        .58f to Color(0x30071426),
                        1f to Color(0xD9000917),
                    )
                )
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                    .padding(start = 14.dp, end = 8.dp, top = 2.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    AccessibleEmergencyStop(onEmergencyStop)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Mundo Magia BR",
                    color = Color(0xFFFFF2DA),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(end = 8.dp).semantics { heading() },
                )
            }
        }
    }
}

@Composable
internal fun MagicSceneHeader(title: String, artwork: String? = null, low: Boolean = false) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = LocalHouse.current.let { BorderStroke(if (it.isEmpty()) 1.dp else 2.dp, if (it.isEmpty()) Color(0xFFB89A58) else houseLight(it)) },
    ) {
        Box(contentAlignment = Alignment.Center) {
            LivingScene(
                painter = menuPainter(artwork),
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        .3f to Color(0x8C010E1F),
                        .7f to Color(0x8C010E1F),
                        1f to Color(0x40010E1F),
                    ),
                ),
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = if (low) 64.dp else 168.dp).padding(if (low) 10.dp else 16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    color = Color(0xFFFFF2DA),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 12f),
                    ),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics { heading() },
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MagicRoomSurface(
    arrivalRequested: Boolean = false,
    onArrived: () -> Unit = {},
    frame: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    var positioned by remember { mutableStateOf(false) }
    val arrivalHeight = with(LocalDensity.current) { 116.dp.toPx() }
    LaunchedEffect(arrivalRequested, positioned, arrivalHeight) {
        if (arrivalRequested && positioned) {
            requester.bringIntoView(Rect(0f, 0f, 1f, arrivalHeight))
            onArrived()
        }
    }
    // Inside another frame this is only a column: one border around each page is enough.
    val depth = LocalFrameDepth.current
    val framed = frame && depth == 0
    Surface(
        modifier = Modifier.fillMaxWidth()
            .bringIntoViewRequester(requester)
            .onGloballyPositioned { positioned = true },
        // Without a border, rounded corners would only cut the last button.
        shape = if (framed) RoundedCornerShape(16.dp) else androidx.compose.ui.graphics.RectangleShape,
        color = if (framed) MaterialTheme.colorScheme.surface else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (framed) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        CompositionLocalProvider(LocalFrameDepth provides if (frame) depth + 1 else depth) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(if (framed) 16.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}


private val sceneDecodeSlots=Semaphore(2)
private val sceneBitmapCache=object:LruCache<String,Bitmap>(32*1024*1024){
    override fun sizeOf(key:String,value:Bitmap):Int=value.allocationByteCount
}
@Composable
internal fun privateVisualPainter(name:String):BitmapPainter?{
    val context=LocalContext.current.applicationContext
    val cacheKey=context.packageName+":"+name
    var bitmap by remember(context,name){mutableStateOf(sceneBitmapCache.get(cacheKey))}
    LaunchedEffect(context,name){
        if(bitmap==null)bitmap=withContext(Dispatchers.IO){
            sceneDecodeSlots.withPermit {
                sceneBitmapCache.get(cacheKey) ?: try{
                    val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    context.assets.open("private_visual/$name").use{BitmapFactory.decodeStream(it,null,options)}
                    if(options.outWidth<=0||options.outHeight<=0)null else {
                        var sample=1
                        while(maxOf(options.outWidth,options.outHeight)/sample>2048)sample*=2
                        options.inJustDecodeBounds=false;options.inSampleSize=sample
                        context.assets.open("private_visual/$name").use{BitmapFactory.decodeStream(it,null,options)}
                            ?.also{sceneBitmapCache.put(cacheKey,it)}
                    }
                }catch(e:CancellationException){throw e}catch(_:Exception){null}
            }
        }
    }
    return remember(bitmap){bitmap?.asImageBitmap()?.let{BitmapPainter(it)}}
}


/** The house of who is playing, empty while nobody chose one. */
internal val LocalHouse = androidx.compose.runtime.compositionLocalOf { "" }

/** The colours of the house light every page from above. */
internal fun Modifier.houseBackground(house: String) =
    if (house.isEmpty()) this else background(Brush.verticalGradient(0f to houseColor(house).copy(alpha = .62f), .45f to houseColor(house).copy(alpha = .16f), 1f to Color.Transparent))

@Composable
internal fun Modifier.privateStarBackground(): Modifier {
    val painter = privateVisualPainter("stars_background.webp")
    return if (painter != null) {
        this.paint(
            painter = painter,
            contentScale = ContentScale.Crop
        )
    } else {
        this
    }
}

/** These menu pictures are logos or flat drawings in the complete package too: our lit scene always takes their place. */
private val flatMenus = setOf("atv", "lg", "matter", "matter_embedded", "matter_independent", "integration", "pin", "schedule", "media", "diagnostic", "scenes", "arena")

@Composable
internal fun menuPainter(artwork: String?): Painter =
    artwork?.takeIf { it !in flatMenus }?.let { privateVisualPainter("menus/$it.webp") } ?: painterResource(ownScene(artwork))

/** Our own scene for each place, when the person has no pictures of their own. */
@DrawableRes
internal fun ownScene(artwork: String?): Int = when (artwork) {
    "gesture", "personal_spells" -> R.drawable.workshop_table
    "performance", "backup", "book", "school" -> R.drawable.castle_library
    "arena", "simulator" -> R.drawable.duel_arena
    "practice_settings", "settings" -> R.drawable.castle_tower
    "profile" -> R.drawable.portrait_castle
    "companion" -> R.drawable.story_observatory_after
    "minigames", "visual" -> R.drawable.hunt_clearing
    "missions", "adventures" -> R.drawable.story_ship_after
    "lan", "multiplayer" -> R.drawable.castle_duels
    "private_room", "pin" -> R.drawable.castle_gate
    "wand" -> R.drawable.story_forge_after
    "diagnostic", "schedule" -> R.drawable.story_clock_after
    "home" -> R.drawable.bedroom_warm
    "lighting" -> R.drawable.story_lighthouse_after
    "scenes" -> R.drawable.story_garden_after
    "media" -> R.drawable.story_celebration
    "camera" -> R.drawable.story_mirror_after
    "tv", "atv", "lg" -> R.drawable.tv_hall
    "matter" -> R.drawable.lamp_new
    "matter_embedded" -> R.drawable.lamp_phone
    "matter_independent", "integration" -> R.drawable.lamp_hub
    else -> R.drawable.magic_academy_twilight
}

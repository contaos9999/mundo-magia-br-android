package br.com.mundomagia.app

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size as PixelSize
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import br.com.mundomagia.domain.ProtectedSessionAuthority
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** The invitation as a square code. One cell of the matrix is one module, with the quiet border around it. */
internal fun inviteMatrix(text: String): BitMatrix? = runCatching {
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 4))
}.getOrNull()

/** Reads the code from the brightness plane of one camera picture. Nothing is stored or sent.
 * Uneven light needs the first way of separating black from white; a grainy picture needs the second.
 * The reader looks for the corners of the code row by row, and a few codes imitate a corner in one direction only:
 * the same picture given a quarter turn reads them. */
internal fun readInvite(luminance: ByteArray, rowStride: Int, width: Int, height: Int): String? =
    readUpright(luminance, rowStride, width, height)
        ?: quarterTurn(luminance, rowStride, width, height)?.let { readUpright(it, height, height, width) }

private fun readUpright(luminance: ByteArray, rowStride: Int, width: Int, height: Int): String? {
    val source = runCatching { PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false) }.getOrNull() ?: return null
    return listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source)).firstNotNullOfOrNull { way ->
        runCatching { QRCodeReader().decode(BinaryBitmap(way), mapOf(DecodeHintType.TRY_HARDER to true)).text }.getOrNull()
    }
}

private fun quarterTurn(luminance: ByteArray, rowStride: Int, width: Int, height: Int): ByteArray? = runCatching {
    ByteArray(width * height).also { out ->
        for (y in 0 until height) for (x in 0 until width) out[(width - 1 - x) * height + y] = luminance[y * rowStride + x]
    }
}.getOrNull()

@Composable
internal fun InviteCode(text: String) {
    val matrix = remember(text) { inviteMatrix(text) } ?: return
    val shape = RoundedCornerShape(12.dp)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(Color.White).border(3.dp, Color(0xFFB89A58), shape)
        .semantics { contentDescription = "Código do convite" }) {
        // Whole pixels: soft edges between modules make the code harder to read.
        val module = (size.width / matrix.width).toInt().coerceAtLeast(1).toFloat()
        val margin = ((size.width - module * matrix.width) / 2).toInt().toFloat()
        for (y in 0 until matrix.height) {
            var x = 0
            while (x < matrix.width) {
                if (!matrix[x, y]) { x++; continue }
                val from = x
                while (x < matrix.width && matrix[x, y]) x++
                drawRect(Color.Black, Offset(margin + from * module, margin + y * module), Size((x - from) * module, module))
            }
        }
    }
}

/** Reads the other phone's code inside the app, so neither player leaves the match to send a message.
 * The same rules of every camera here: permission, movement allowed, app in front, one reading at a time. */
@Composable
internal fun InviteScanner(activity: ComponentActivity, authority: ProtectedSessionAuthority, motionAllowed: Boolean, accept: (String) -> Boolean, onRead: (String) -> Unit) {
    val security = remember { authority.securityContext() }
    var granted by remember { mutableStateOf(activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; refused = !it }
    if (!motionAllowed) { MagicGuidance("A câmera está desligada.", details = "Ela foi desligada em Configurações, Preferências e acessibilidade. No modo com movimento reduzido a câmera fica desligada. Use o convite escrito."); return }
    if (!granted) {
        MagicGuidance(if (refused) cameraRefusal(activity).let { if (it == CAMERA_BLOCKED) it else "A câmera ficou desligada." } else "A câmera vai ler o código do amigo.",
            details = "A imagem é usada só para ler o código. Nada é gravado nem enviado. Sem a câmera, use o convite escrito.")
        Button(onClick = { try { permission.launch(Manifest.permission.CAMERA) } catch (_: Exception) { refused = true } },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Ligar a câmera") }
        return
    }
    MagicGuidance("Aponte para o código do amigo.")
    val read by rememberUpdatedState(onRead)
    val valid by rememberUpdatedState(accept)
    val motion by rememberUpdatedState(motionAllowed)
    val controller = remember { LifecycleCameraController(activity) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(controller) {
        val done = AtomicBoolean(false)
        val worker = Executors.newSingleThreadExecutor()
        fun allowed() = authority.cameraAccessAllowed(security, motion,
            activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
            activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        try {
            controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            controller.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(PixelSize(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()
            controller.setImageAnalysisAnalyzer(worker) { image ->
                val text = image.use {
                    if (done.get() || !allowed()) return@use null
                    val plane = it.planes[0]
                    // The last row of the plane may come without its padding.
                    val bytes = ByteArray(plane.rowStride * it.height).also { all -> plane.buffer.get(all, 0, minOf(all.size, plane.buffer.remaining())) }
                    readInvite(bytes, plane.rowStride, it.width, it.height)
                }
                if (text != null && valid(text) && done.compareAndSet(false, true)) activity.runOnUiThread { if (allowed()) read(text) else done.set(false) }
            }
            controller.bindToLifecycle(activity)
        } catch (_: Exception) { failed = true }
        onDispose { done.set(true); controller.clearImageAnalysisAnalyzer(); controller.unbind(); worker.shutdown() }
    }
    if (failed) { MagicGuidance("A câmera não abriu. Use o convite escrito."); return }
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).border(2.dp, Color(0xFFB89A58), shape)) {
        AndroidView(factory = { PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; this.controller = controller } },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Câmera lendo o código" })
        Canvas(Modifier.fillMaxSize()) {
            val side = size.minDimension * .74f
            drawRect(Color(0xFFFFD27E), Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side), style = Stroke(4.dp.toPx()))
        }
    }
}

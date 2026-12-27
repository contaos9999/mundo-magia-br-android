package br.com.mundomagia.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

private const val vectorNs =
    "http://schemas.android.com/apk/res/android"

private fun Element.attr(
    key: String,
    default: String = "",
): String =
    getAttributeNS(vectorNs, key).ifEmpty { default }

private fun Element.number(
    key: String,
    default: Float = 0f,
): Float =
    attr(key).toFloatOrNull() ?: default

private fun vectorColor(value: String): SolidColor? {
    if (value.isEmpty() || value == "none") return null

    return SolidColor(
        Color(android.graphics.Color.parseColor(value))
    )
}

private fun ImageVector.Builder.readVectorChildren(
    parent: Element,
) {
    val children = parent.childNodes

    for (index in 0 until children.length) {
        val node = children.item(index) as? Element ?: continue

        when (node.tagName) {
            "group" -> {
                addGroup(
                    name = node.attr("name"),
                    rotate = node.number("rotation"),
                    pivotX = node.number("pivotX"),
                    pivotY = node.number("pivotY"),
                    scaleX = node.number("scaleX", 1f),
                    scaleY = node.number("scaleY", 1f),
                    translationX = node.number("translateX"),
                    translationY = node.number("translateY"),
                )
                readVectorChildren(node)
                clearGroup()
            }

            "path" -> {
                addPath(
                    pathData = PathParser()
                        .parsePathString(node.attr("pathData"))
                        .toNodes(),
                    pathFillType = if (
                        node.attr("fillType") == "evenOdd"
                    ) PathFillType.EvenOdd
                    else PathFillType.NonZero,
                    name = node.attr("name"),
                    fill = vectorColor(node.attr("fillColor")),
                    fillAlpha = node.number("fillAlpha", 1f),
                    stroke = vectorColor(node.attr("strokeColor")),
                    strokeAlpha = node.number("strokeAlpha", 1f),
                    strokeLineWidth = node.number("strokeWidth"),
                    strokeLineCap = when (node.attr("strokeLineCap")) {
                        "round" -> StrokeCap.Round
                        "square" -> StrokeCap.Square
                        else -> StrokeCap.Butt
                    },
                    strokeLineJoin = when (node.attr("strokeLineJoin")) {
                        "round" -> StrokeJoin.Round
                        "bevel" -> StrokeJoin.Bevel
                        else -> StrokeJoin.Miter
                    },
                    strokeLineMiter = node.number("strokeMiterLimit", 4f),
                    trimPathStart = node.number("trimPathStart"),
                    trimPathEnd = node.number("trimPathEnd", 1f),
                    trimPathOffset = node.number("trimPathOffset"),
                )
            }
        }
    }
}

private fun loadNavigationVector(
    context: Context,
    file: String,
    directory: String = "navigation",
): ImageVector {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }

    val root = context.assets.open(
        "private_visual/$directory/$file"
    ).use {
        val bytes = it.readBytes()
        val xml = bytes.toString(Charsets.UTF_8)

        require(!xml.contains("<!DOCTYPE", ignoreCase = true))
        require(!xml.contains("<!ENTITY", ignoreCase = true))

        factory.newDocumentBuilder()
            .parse(bytes.inputStream())
            .documentElement
    }

    val builder = ImageVector.Builder(
        name = file,
        defaultWidth = root.attr("width")
            .removeSuffix("dip").removeSuffix("dp").toFloat().dp,
        defaultHeight = root.attr("height")
            .removeSuffix("dip").removeSuffix("dp").toFloat().dp,
        viewportWidth = root.number("viewportWidth"),
        viewportHeight = root.number("viewportHeight"),
    )

    builder.readVectorChildren(root)

    return builder.build()
}

@Composable
internal fun restorationNavigationPainter(
    icon: String,
    active: Boolean,
): Painter? {
    val context = LocalContext.current
    val state = if (active) "active" else "inactive"

    val vector = remember(context, icon, state) {
        runCatching {
            loadNavigationVector(
                context,
                "ic_${icon}_${state}.xml",
            )
        }.getOrNull()
    }

    return if (vector != null)
        rememberVectorPainter(vector)
    else null
}


@Composable
internal fun restorationGestureVectorPainter(
    file: String,
): Painter? {
    val context = LocalContext.current

    val vector = remember(context, file) {
        runCatching {
            loadNavigationVector(
                context,
                file,
                directory = "gestures",
            )
        }.getOrNull()
    }

    return if (vector != null)
        rememberVectorPainter(vector)
    else null
}

package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import kotlin.reflect.KProperty

/**
 * A key or password while it is typed. It lives only in memory: it is never put in the saved state of the
 * screen. Use it as `var token by tokenText`.
 */
@Stable internal class SecretText {
    val state = TextFieldState()
    var text: String
        get() = state.text.toString()
        set(value) { if (!state.text.contentEquals(value)) state.setTextAndPlaceCursorAtEnd(value) }

    operator fun getValue(owner: Any?, property: KProperty<*>) = text
    operator fun setValue(owner: Any?, property: KProperty<*>, value: String) { text = value }
}

/** What stays in the field: only accepted characters, up to the limit. Longer pasted text is cut, not refused. */
internal fun keptSecret(typed: CharSequence, limit: Int, accept: (Char) -> Boolean) = typed.filter(accept).take(limit).toString()

/**
 * Every character stays hidden, and the text cannot be copied out. Left alone, the library hands the typed
 * text to screen readers and to the password manager of the phone; here they get dots and nothing to save.
 */
@Composable internal fun SecretField(
    secret: SecretText, label: String, limit: Int, enabled: Boolean, accept: (Char) -> Boolean = { true },
) = OutlinedSecureTextField(
    state = secret.state,
    modifier = Modifier.fillMaxWidth().semantics {
        editableText = AnnotatedString("•".repeat(secret.state.text.length))
        contentDataType = ContentDataType.None
    },
    enabled = enabled,
    label = { Text(label) },
    inputTransformation = InputTransformation {
        val kept = keptSecret(asCharSequence(), limit, accept)
        if (!asCharSequence().contentEquals(kept)) replace(0, length, kept)
    },
    textObfuscationMode = TextObfuscationMode.Hidden,
    shape = MMBRControlShape,
)

@Composable internal fun MagicSlider(
    value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier, enabled: Boolean = true, steps: Int = 0, onFinished: (() -> Unit)? = null,
) {
    val state = remember(steps, range) { SliderState(value, steps, range) }
    state.value = value
    Slider(state, onChange, modifier, enabled, onFinished)
}

package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class SecretFieldTest {
    @get:Rule val compose = screenRule()

    @Test fun keepsOnlyAcceptedCharactersUpToTheLimitAndNeverShowsThem() {
        val secret = SecretText()
        compose.setContent { MaterialTheme { SecretField(secret, "Chave", 4, true, Char::isDigit) } }
        val field = compose.onNode(hasSetTextAction())
        field.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        field.performTextInput("1a2")
        compose.runOnIdle { assertEquals("12", secret.text) }
        field.performTextReplacement("98-76-54")
        compose.runOnIdle { assertEquals("9876", secret.text) }
        val seen = field.fetchSemanticsNode()
        assertEquals("••••", seen.config[SemanticsProperties.EditableText].text)
        assertEquals(ContentDataType.None, seen.config[SemanticsProperties.ContentDataType])
        assertFalse("autofill", (seen.root as ViewRootForTest).view.isImportantForAutofill)
    }

    @Test fun theScreenCanEraseTheKey() {
        val secret = SecretText()
        var key by secret
        compose.setContent { MaterialTheme { SecretField(secret, "Chave", 64, true) } }
        compose.onNode(hasSetTextAction()).performTextInput("segredo")
        compose.runOnIdle { assertEquals("segredo", key); key = "" }
        compose.runOnIdle { assertEquals("", secret.text) }
    }
}

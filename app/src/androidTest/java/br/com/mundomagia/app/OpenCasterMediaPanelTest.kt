package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.ProtectedSessionAuthority
import br.com.mundomagia.domain.V3nSpellVideoCatalogue
import java.nio.file.Files
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenCasterMediaPanelTest {
    @get:Rule val compose = screenRule()
    @Test fun emptyLibraryIsOptionalAndImportRequiresExplicitAuthorization() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "mmbr-media-ui-").toFile()
        try {
            compose.setContent {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        OpenCasterMediaPanel(ProtectedSessionAuthority { 1000L }, 0, false, root, maintenance = true)
                    }
                }
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Nenhum pacote adicional disponível.").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("opencaster-import").assertIsNotEnabled()
            compose.onNodeWithTag("opencaster-repair").assertIsNotEnabled()
            compose.onNodeWithText("Tenho autorização de uso dos arquivos que vou importar").performScrollTo().performClick()
            compose.onNodeWithTag("opencaster-import").assertIsEnabled()
            compose.onNodeWithTag("opencaster-repair").assertIsEnabled()
            compose.onNodeWithText("Movimento reduzido: prévias de vídeo desativadas.").performScrollTo().assertIsDisplayed()
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun theGalleryShowsMagicsAndLeavesFilesToTheGuardianArea() {
        compose.setContent {
            MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { OpenCasterMediaPanel(ProtectedSessionAuthority { 1000L }, 0, true) } }
        }
        val total = V3nSpellVideoCatalogue.entries.size
        compose.onNodeWithTag("opencaster-import").assertDoesNotExist()
        compose.onNodeWithTag("opencaster-repair").assertDoesNotExist()
        compose.onNodeWithText("Tenho autorização de uso dos arquivos que vou importar").assertDoesNotExist()
        compose.onNodeWithText("Página 1 de ${(total + 7) / 8}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Próximas").performScrollTo().performClick()
        compose.onNodeWithText("Página 2 de ${(total + 7) / 8}").assertExists()
    }
}

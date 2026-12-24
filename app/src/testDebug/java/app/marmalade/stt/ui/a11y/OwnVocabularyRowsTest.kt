package app.marmalade.stt.ui.a11y

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.marmalade.stt.data.SpeechPrefs
import app.marmalade.stt.install.SttEngineCatalog
import app.marmalade.stt.speech.OwnVocabularyCounts
import app.marmalade.stt.ui.screen.OwnVocabularyRows
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings → Own vocabulary: offered only for an engine that supports it; its sources' counts and actions while on. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = A11Y_QUALIFIERS)
class OwnVocabularyRowsTest {
    @get:Rule
    val rule = createComposeRule()

    private val switched = mutableListOf<Boolean>()
    private var refreshed = 0
    private var removed = 0

    private fun show(prefs: SpeechPrefs, counts: OwnVocabularyCounts? = null) = rule.setThemedContent {
        OwnVocabularyRows(
            prefs = prefs,
            counts = counts,
            onOwnVocabularyChange = { switched += it },
            onImport = {},
            onRemoveList = { removed++ },
            onRefresh = { refreshed++ },
        )
    }

    @Test
    fun `an engine without support greys the switch out and says so`() {
        show(SpeechPrefs(selectedEngineId = SttEngineCatalog.COHERE_2_NANO, ownVocabulary = true))
        rule.onNodeWithText("Cohere Transcribe 2 Nano doesn't support it.", substring = true).assertExists()
        rule.onNodeWithText("Own vocabulary").performClick()
        assertEquals(emptyList<Boolean>(), switched)
        rule.onAllNodes(hasText("Import list")).assertCountEquals(0)
        rule.assertAccessible()
    }

    @Test
    fun `on Parakeet Ultra the switch turns it on, and the sources show only once it is on`() {
        show(SpeechPrefs(selectedEngineId = SttEngineCatalog.PARAKEET_ULTRA))
        rule.onAllNodes(hasText("doesn't support it", substring = true)).assertCountEquals(0)
        rule.onAllNodes(hasText("Import list")).assertCountEquals(0)
        rule.onNodeWithText("Own vocabulary").performClick()
        assertEquals(listOf(true), switched)
    }

    @Test
    fun `while on it counts each source and offers its actions`() {
        val on = SpeechPrefs(selectedEngineId = SttEngineCatalog.PARAKEET_ULTRA, ownVocabulary = true)
        show(on, OwnVocabularyCounts(dictionary = 3, imported = 0, hasImported = false))
        rule.onNodeWithText("From your personal dictionary: 3", substring = true).assertExists()
        rule.onNodeWithText("No list imported", substring = true).assertExists()
        rule.onNodeWithText("Import list").assertIsEnabled()
        rule.onNodeWithText("Remove list").assertIsNotEnabled()
        rule.onNodeWithText("Refresh").performClick()
        assertEquals(1, refreshed)
        rule.assertAccessible()
    }

    @Test
    fun `with a list imported it counts it and it can be removed`() {
        val on = SpeechPrefs(selectedEngineId = SttEngineCatalog.PARAKEET_ULTRA, ownVocabulary = true)
        show(on, OwnVocabularyCounts(dictionary = 0, imported = 12, hasImported = true))
        rule.onNodeWithText("From your imported list: 12", substring = true).assertExists()
        rule.onNodeWithText("Remove list").performClick()
        assertEquals(1, removed)
    }
}

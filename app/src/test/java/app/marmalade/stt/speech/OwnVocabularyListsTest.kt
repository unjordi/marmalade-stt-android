package app.marmalade.stt.speech

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.UserDictionary
import androidx.test.core.app.ApplicationProvider
import app.marmalade.stt.data.SpeechSettings
import app.marmalade.stt.data.TestDataStores
import app.marmalade.stt.install.FileRole
import app.marmalade.stt.install.InstalledModel
import app.marmalade.stt.install.SttEngineCatalog
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The hotwords file an engine loads with ([OwnVocabularyLists.listFor]) holds the personal dictionary's words and
 * the imported list's entries, split with the model's own tokens; a source that can't be read gives nothing and
 * never stops the engine from loading.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OwnVocabularyListsTest {

    /** Android's personal dictionary as its provider answers: [words], or a refusal with [denied]. */
    class Dictionary : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            if (denied) throw SecurityException("not the default keyboard")
            return MatrixCursor(arrayOf(UserDictionary.Words.WORD)).apply { words.forEach { addRow(arrayOf(it)) } }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

        companion object {
            var words = listOf<String>()
            var denied = false
        }
    }

    @get:Rule
    val tmp = TemporaryFolder()

    @get:Rule
    val stores = TestDataStores()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val settings by lazy { SpeechSettings(stores.open(File(tmp.root, "s.preferences_pb"))) }
    private val lists by lazy { OwnVocabularyLists(context, settings) }

    private val ultra = SttEngineCatalog.byId(SttEngineCatalog.PARAKEET_ULTRA)!!

    /** Parakeet Ultra installed with a small tokens.txt: single letters, `▁`, and `▁Z`. */
    private val installed by lazy {
        val dir = tmp.newFolder("model")
        val pieces = listOf("<unk>", "▁") + ('a'..'z').map { "$it" } + listOf("Z", "H", "▁Z", "<blk>")
        InstalledModel(ultra, dir).also { m ->
            m.path(FileRole.TOKENS).writeText(pieces.withIndex().joinToString("\n", postfix = "\n") { (id, p) -> "$p $id" })
        }
    }

    @Before
    fun dictionary() {
        Dictionary.words = emptyList()
        Dictionary.denied = false
        Robolectric.setupContentProvider(Dictionary::class.java, UserDictionary.AUTHORITY)
    }

    private fun listText(name: String, text: String) = Uri.fromFile(File(tmp.root, name).apply { writeText(text) })

    private fun hotwords(): List<String>? = lists.listFor(installed)?.readLines()

    @Test
    fun `the engine's list holds the dictionary's words and the imported entries as its pieces`() = runBlocking {
        Dictionary.words = listOf("zarco", "Heimdall")
        assertTrue(lists.import(listText("names.txt", "# names\nhola\n\nZarco\n")))
        assertEquals(
            listOf("▁ z a r c o", "▁Z a r c o", "▁ H e i m d a l l", "▁ h o l a", "▁ H o l a"),
            hotwords(),
        )
        assertEquals(OwnVocabularyCounts(dictionary = 2, imported = 2, hasImported = true), lists.counts())
    }

    @Test
    fun `a dictionary that refuses to be read gives no words and the imported list still applies`() = runBlocking {
        Dictionary.words = listOf("zarco")
        Dictionary.denied = true
        assertTrue(lists.import(listText("names.txt", "hola\n")))
        assertEquals(listOf("▁ h o l a", "▁ H o l a"), hotwords())
        assertEquals(0, lists.counts().dictionary)
    }

    @Test
    fun `importing or removing the list reloads an engine using it, and removing takes its entries out`() = runBlocking {
        val before = settings.current().ownVocabularyRevision
        assertTrue(lists.import(listText("names.txt", "hola\n")))
        val imported = settings.current().ownVocabularyRevision
        assertNotEquals(before, imported)
        lists.removeImported()
        assertNotEquals(imported, settings.current().ownVocabularyRevision)
        assertEquals(emptyList<String>(), hotwords())
        assertFalse(lists.counts().hasImported)
    }

    @Test
    fun `a file that can't be read is not imported and the list from before stays`() = runBlocking {
        assertTrue(lists.import(listText("names.txt", "hola\n")))
        assertFalse(lists.import(Uri.fromFile(File(tmp.root, "gone.txt"))))
        val big = File(tmp.root, "big.txt").apply { writeBytes(ByteArray(OwnVocabularyLists.MAX_IMPORT_BYTES + 1) { 'a'.code.toByte() }) }
        assertFalse(lists.import(Uri.fromFile(big)))
        assertEquals(listOf("▁ h o l a", "▁ H o l a"), hotwords())
    }

    @Test
    fun `without the model's tokens there is no list, and the engine loads without one`() {
        Dictionary.words = listOf("zarco")
        installed.path(FileRole.TOKENS).delete()
        assertNull(lists.listFor(installed))
    }
}

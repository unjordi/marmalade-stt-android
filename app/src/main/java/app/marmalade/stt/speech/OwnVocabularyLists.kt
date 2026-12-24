package app.marmalade.stt.speech

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.UserDictionary
import android.util.Log
import app.marmalade.stt.data.SpeechSettings
import app.marmalade.stt.install.FileRole
import app.marmalade.stt.install.InstalledModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How many entries each source of the own vocabulary gives ([OwnVocabularyLists.counts]). */
data class OwnVocabularyCounts(val dictionary: Int, val imported: Int, val hasImported: Boolean)

/**
 * The own vocabulary's sources and its hotwords files ([OwnVocabulary]): the words of Android's personal
 * dictionary (every locale) and a list the user imports, which is copied into the app's files. Each engine that
 * uses them gets its own hotwords file, rebuilt from both sources whenever its model loads ([listFor]); a change
 * to the sources ([import], [removeImported], [refresh]) reloads such an engine
 * ([SpeechSettings.ownVocabularyChanged]).
 */
@Singleton
class OwnVocabularyLists @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SpeechSettings,
) {
    private val dir get() = File(context.filesDir, DIR)

    /** The imported list, as copied: one entry per line. */
    private val importedFile get() = File(dir, IMPORTED_FILE)

    /** The personal dictionary's words; none when it can't be read (no provider, or access denied). */
    internal fun dictionaryWords(): List<String> = readDictionary(context.contentResolver)

    private fun importedEntries(): List<String> =
        importedFile.takeIf { it.isFile }?.let { OwnVocabulary.parseList(it.readText(Charsets.UTF_8)) }.orEmpty()

    /** Each source's entries, read now. */
    suspend fun counts(): OwnVocabularyCounts = withContext(Dispatchers.IO) {
        val imported = runCatching { importedEntries() }.getOrDefault(emptyList())
        OwnVocabularyCounts(dictionaryWords().distinct().size, imported.distinct().size, importedFile.isFile)
    }

    /**
     * Replaces the imported list with the text file at [uri] (UTF-8, one word or phrase per line; blank lines and
     * lines starting with `#` are skipped). False when it couldn't be read or is over [MAX_IMPORT_BYTES]; the
     * list from before stays then.
     */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val entries = try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_IMPORT_BYTES) throw IOException("over $MAX_IMPORT_BYTES bytes")
                }
                out.toByteArray()
            } ?: throw IOException("no stream")
            OwnVocabulary.parseList(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't import the word list", e)
            return@withContext false
        }
        try {
            OwnVocabulary.write(importedFile, entries)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't store the word list", e)
            return@withContext false
        }
        settings.ownVocabularyChanged()
        true
    }

    /** Forgets the imported list. */
    suspend fun removeImported() {
        withContext(Dispatchers.IO) { importedFile.delete() }
        settings.ownVocabularyChanged()
    }

    /** The sources are read again: an engine using them reloads with what they hold now. */
    suspend fun refresh() = settings.ownVocabularyChanged()

    /**
     * Writes [installed]'s hotwords file from both sources, split with its `tokens.txt` ([PieceTokenizer]), and
     * returns it (it may have no lines). Null, with a warning in the log, when that fails: the engine then
     * decodes without it.
     */
    fun listFor(installed: InstalledModel): File? = try {
        val tokenizer = PieceTokenizer.load(installed.path(FileRole.TOKENS))
        val lines = OwnVocabulary.hotwordLines(dictionaryWords() + importedEntries(), tokenizer)
        File(dir, "${installed.descriptor.id}.txt").also { OwnVocabulary.write(it, lines) }
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't build the own vocabulary for ${installed.descriptor.id}; it decodes without it", e)
        null
    }

    companion object {
        private const val TAG = "OwnVocabulary"

        /** Under the app's files, apart from the models. */
        const val DIR = "own-vocabulary"
        const val IMPORTED_FILE = "imported-list.txt"

        /** Largest list file [import] takes. */
        const val MAX_IMPORT_BYTES = 4 * 1024 * 1024

        /** The words of Android's personal dictionary, in every locale; none when it can't be read. */
        internal fun readDictionary(resolver: ContentResolver): List<String> = try {
            resolver.query(UserDictionary.Words.CONTENT_URI, arrayOf(UserDictionary.Words.WORD), null, null, null)?.use { c ->
                buildList { while (c.moveToNext()) c.getString(0)?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
            }.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the personal dictionary", e)
            emptyList()
        }
    }
}

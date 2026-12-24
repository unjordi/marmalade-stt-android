package app.marmalade.stt.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The hotwords file must hold each word split as the model's own tokenizer splits it (BPE merges by lowest id),
 * or the beam search never meets the pieces it is told to prefer.
 */
class OwnVocabularyTest {

    @get:Rule
    val dir = TemporaryFolder()

    private fun tokenizer(vararg pieces: String) =
        PieceTokenizer.parse(pieces.withIndex().joinToString("\n") { (id, piece) -> "$piece $id" })

    /**
     * In `▁abcd` the lowest-id pair is `bc`, then `▁a`: BPE gives `▁a bc d`. Taking the longest known piece first
     * gives `▁ab cd`, which is also the split with fewest pieces.
     */
    private val merges = tokenizer("<unk>", "▁", "a", "b", "c", "d", "bc", "▁a", "cd", "▁ab", "<blk>")

    @Test
    fun `a word is merged by lowest id, not into the longest or fewest pieces`() {
        assertEquals(listOf("▁a", "bc", "d"), merges.word("abcd"))
        assertEquals(listOf("▁ab"), merges.word("ab"))
    }

    @Test
    fun `of two equal pairs the leftmost merges first`() {
        val t = tokenizer("▁", "a", "aa")
        assertEquals(listOf("▁", "aa", "a"), t.word("aaa"))
    }

    @Test
    fun `a character outside the vocabulary leaves the word unsplit`() {
        assertNull(merges.word("abz"))
        assertNull(merges.phrase("ab abz"))
        assertEquals(listOf("▁ab", "▁a", "bc", "d"), merges.phrase("ab abcd"))
    }

    @Test
    fun `special pieces are never used`() {
        // Every character of "<unk>" is a piece, and so are the pairs that build up to it; only the special piece is missing.
        val t = tokenizer("<unk>", "▁", "<", "u", "n", "k", ">", "<u", "nk", "<unk")
        assertEquals(listOf("▁", "<unk", ">"), t.word("<unk>"))
        // A special piece doesn't make its characters known.
        assertNull(tokenizer("<x>", "▁").word("x"))
    }

    @Test
    fun `a phrase is split word by word on one line`() {
        val t = tokenizer("▁", "a", "b", "c", "d", "▁a", "▁c", "▁ab", "▁cd")
        assertEquals(listOf("▁ab", "▁cd"), t.phrase("  ab   cd "))
        assertNull(t.phrase("   "))
    }

    private val letters = tokenizer(*(listOf("<unk>", "▁") + ('a'..'z').map { "$it" } + listOf("Z", "▁z")).toTypedArray())

    @Test
    fun `a lower-case entry also gets its capitalised form, other entries only themselves`() {
        assertEquals(listOf("▁z a r c o", "▁ Z a r c o"), OwnVocabulary.hotwordLines(listOf("zarco"), letters))
        assertEquals(listOf("▁ Z a r c o"), OwnVocabulary.hotwordLines(listOf("Zarco"), letters))
        // "Ab" can't be split (no "A"), so "ab" brings only itself.
        assertEquals(listOf("▁ a b"), OwnVocabulary.hotwordLines(listOf("ab"), letters))
    }

    @Test
    fun `no line twice, and what can't be split is left out while the rest stays`() {
        val lines = OwnVocabulary.hotwordLines(listOf("zarco", "Zarco", "Ñandú", "zarco", "ok fine", "café"), letters)
        assertEquals(listOf("▁z a r c o", "▁ Z a r c o", "▁ o k ▁ f i n e"), lines)
    }

    @Test
    fun `at most MAX_LINES lines, the first entries kept`() {
        val words = (0 until OwnVocabulary.MAX_LINES + 700).map { n ->
            n.toString().padStart(4, '0').map { 'a' + (it - '0') }.joinToString("")
        }
        val lines = OwnVocabulary.hotwordLines(words, tokenizer(*(listOf("▁") + ('a'..'j').map { "$it" }).toTypedArray()))
        assertEquals(OwnVocabulary.MAX_LINES, lines.size)
        assertEquals("▁ a a a a", lines.first())
        assertEquals(words[OwnVocabulary.MAX_LINES - 1].map { "$it" }.joinToString(" ", prefix = "▁ "), lines.last())
    }

    @Test
    fun `an imported list skips blank lines and comments`() {
        val text = "\uFEFF# names\nZarco\n\n  Heimdall  \n   # indented comment\nnew york\n"
        assertEquals(listOf("Zarco", "Heimdall", "new york"), OwnVocabulary.parseList(text))
    }

    @Test
    fun `writing the file replaces what was there`() {
        val file = File(dir.root, "own-vocabulary/parakeet-ultra.txt")
        OwnVocabulary.write(file, listOf("▁a", "▁b c"))
        assertEquals("▁a\n▁b c\n", file.readText())
        OwnVocabulary.write(file, listOf("▁d"))
        assertEquals("▁d\n", file.readText())
        assertFalse(File(file.path + ".tmp").exists())
    }
}

package app.marmalade.stt.speech

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.Normalizer

/**
 * Splits words into a BPE model's pieces exactly as its tokenizer does, from the model's `tokens.txt` (lines
 * `piece id`), whose ids are in merge order: `▁` goes before the word, the word is split into characters, and
 * while some adjacent pair joins into a piece of the vocabulary, the pair whose joined piece has the lowest id
 * is merged (on a tie, the leftmost). Special pieces (`<unk>`, `<blk>`, any `<...>`) never take part.
 */
internal class PieceTokenizer(pieces: Map<String, Int>) {

    private val ids: Map<String, Int> = pieces.filterKeys { it.isNotEmpty() && !isSpecial(it) }

    /** [word]'s pieces, the first starting with [WORD_START]; null when one of its characters isn't a piece. */
    fun word(word: String): List<String>? {
        val normalized = Normalizer.normalize(word, Normalizer.Form.NFKC)
        if (normalized.isEmpty() || normalized.any { it.isWhitespace() }) return null
        val symbols = (WORD_START + normalized).codePoints().toArray().map { String(Character.toChars(it)) }.toMutableList()
        if (symbols.any { it !in ids }) return null
        while (symbols.size > 1) {
            var best = -1
            var bestId = Int.MAX_VALUE
            for (i in 0 until symbols.size - 1) {
                val id = ids[symbols[i] + symbols[i + 1]] ?: continue
                if (id < bestId) {
                    best = i
                    bestId = id
                }
            }
            if (best < 0) break
            symbols[best] = symbols[best] + symbols.removeAt(best + 1)
        }
        return symbols
    }

    /** [phrase]'s pieces, word by word; null when it has no words or one of them can't be split ([word]). */
    fun phrase(phrase: String): List<String>? {
        val words = phrase.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        return words.flatMap { word(it) ?: return null }
    }

    companion object {
        /** SentencePiece's word-start mark. */
        const val WORD_START = "\u2581"

        private val WHITESPACE = Regex("\\s+")

        private fun isSpecial(piece: String) = piece.length > 2 && piece.startsWith("<") && piece.endsWith(">")

        /** The pieces of a `tokens.txt` ([text]: lines `piece id`); lines that aren't that are skipped. */
        fun parse(text: String): PieceTokenizer {
            val pieces = HashMap<String, Int>()
            for (line in text.lineSequence()) {
                val cut = line.lastIndexOf(' ')
                if (cut <= 0) continue
                val id = line.substring(cut + 1).trim().toIntOrNull() ?: continue
                pieces[line.substring(0, cut)] = id
            }
            return PieceTokenizer(pieces)
        }

        fun load(tokens: File): PieceTokenizer = parse(tokens.readText(Charsets.UTF_8))
    }
}

/**
 * Settings → Own vocabulary: words and phrases the user wants recognised (Android's personal dictionary and a
 * list they import), turned into the hotwords file sherpa-onnx's NeMo transducer beam search prefers (sherpa
 * patch 0021: one phrase per line, already split into the model's pieces).
 */
internal object OwnVocabulary {

    /** Most lines a hotwords file gets; entries past it are left out. */
    const val MAX_LINES = 5_000

    /**
     * How much the beam search favours a hotword (sherpa's `hotwords_score`). At sherpa's default of 1.5 Parakeet
     * Ultra still wrote three of five listed names its own way in a spoken test sentence; at 3 it wrote those
     * three as listed, with the same decode time.
     */
    const val HOTWORDS_SCORE = 3f

    /** The entries of an imported list: one word or phrase per line; blank lines and lines starting with `#` are skipped. */
    fun parseList(text: String): List<String> =
        text.removePrefix("\uFEFF").lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()

    /**
     * The hotwords file's lines for [entries], in order: each entry's pieces ([PieceTokenizer.phrase]) and, for an
     * entry whose first letter is lower case, those of the entry with it in upper case too. No line twice; entries
     * [tokenizer] can't split are left out; at most [MAX_LINES].
     */
    fun hotwordLines(entries: Iterable<String>, tokenizer: PieceTokenizer): List<String> {
        val lines = LinkedHashSet<String>()
        for (entry in entries) {
            for (variant in variants(entry.trim())) {
                if (lines.size >= MAX_LINES) return lines.toList()
                tokenizer.phrase(variant)?.let { lines += it.joinToString(" ") }
            }
        }
        return lines.toList()
    }

    private fun variants(entry: String): List<String> {
        if (entry.isEmpty()) return emptyList()
        val first = entry.codePointAt(0)
        if (!Character.isLowerCase(first)) return listOf(entry)
        val upper = String(Character.toChars(Character.toTitleCase(first))) + entry.substring(Character.charCount(first))
        return listOf(entry, upper)
    }

    /** Replaces [file] with [lines], one per line: a reader sees the old file or the new one, never part of one. */
    @Throws(IOException::class)
    fun write(file: File, lines: List<String>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n").toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) throw IOException("couldn't replace ${file.name}")
        } catch (e: IOException) {
            tmp.delete()
            throw e
        }
    }
}

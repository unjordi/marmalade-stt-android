package app.marmalade.stt.speech

import app.marmalade.stt.install.SttEngineCatalog
import app.marmalade.stt.install.SttEngineDescriptor
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The recognizer [SherpaOfflineTranscriber.load] builds ([OfflineLoadPlan.of]): beam search with the own
 * vocabulary's hotwords only for an engine that supports it and a file with lines; any other case loads the
 * greedy recognizer every engine loads without one.
 */
class OwnVocabularyLoadPlanTest {

    @get:Rule
    val dir = TemporaryFolder()

    private val ultra = SttEngineCatalog.byId(SttEngineCatalog.PARAKEET_ULTRA)!!

    private fun config(engine: SttEngineDescriptor, ownVocabulary: File?): OfflineRecognizerConfig {
        val modelDir = File(dir.root, engine.id).apply { mkdirs() }
        engine.files.forEach { File(modelDir, it.name).createNewFile() }
        return OfflineLoadPlan.of(engine, modelDir, "", 1, OrtTuning.DEFAULT, ownVocabulary).config
    }

    private fun hotwords(text: String) = File(dir.root, "own-vocabulary/list.txt").apply {
        parentFile!!.mkdirs()
        writeText(text)
    }

    private fun assertLoadsWithout(engine: SttEngineDescriptor, ownVocabulary: File?) {
        val c = config(engine, ownVocabulary)
        assertEquals("greedy_search", c.decodingMethod)
        assertEquals("", c.hotwordsFile)
        assertEquals("", c.modelConfig.modelingUnit)
        // Nothing else differs from the recognizer loaded with no file at all.
        assertEquals(config(engine, null), c)
    }

    @Test
    fun `with a file of lines Parakeet Ultra decodes by beam search with the hotwords as pieces`() {
        val file = hotwords("▁Z ar co\n▁He im d all\n")
        val c = config(ultra, file)
        assertEquals("modified_beam_search", c.decodingMethod)
        assertEquals("pieces", c.modelConfig.modelingUnit)
        assertEquals(file.absolutePath, c.hotwordsFile)
        assertEquals(1.5f, c.hotwordsScore, 0f)
    }

    @Test
    fun `switched off, a missing file or an empty one loads Parakeet Ultra as without it`() {
        assertLoadsWithout(ultra, null)
        assertLoadsWithout(ultra, File(dir.root, "own-vocabulary/none.txt"))
        assertLoadsWithout(ultra, hotwords(""))
    }

    @Test
    fun `another NeMo transducer loads as without it, file and all`() {
        val nemo110m = SttEngineCatalog.byId(SttEngineCatalog.PARAKEET_110M)!!
        assertLoadsWithout(nemo110m, hotwords("▁Z ar co\n"))
    }
}

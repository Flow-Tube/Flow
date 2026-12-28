package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * The tables a first query generation would wait for (word frequencies, catalog phrases, title
 * vectors) are read ahead of it. Reading them ahead changes when they are read, never what is read.
 */
class NeuroTablesAheadTest {
    private val keys = listOf("pixel", "snapdragon", "better", "year", "long term", "galaxi s26", "hip hop", "pixel:tech")
    private val titles = listOf("Hip Hop beats for a long year", "Machine Learning on a Pixel", "Better earbuds, tested")

    private fun tokenizer(language: String) =
        NeuroTokenizer().apply {
            languageProfile = language
            keyLanguage = language
        }

    @Test
    fun `a tokenizer whose tables were read ahead reads keys as one that was not`() {
        listOf("en", "de", "ar").forEach { language ->
            val ahead = tokenizer(language).apply { readTablesAhead() }
            val plain = tokenizer(language)

            keys.forEach { key ->
                assertWithMessage("$language: $key").that(ahead.specificity(key)).isEqualTo(plain.specificity(key))
            }
            titles.forEach { title ->
                assertWithMessage("$language: $title").that(ahead.keysOf(title)).isEqualTo(plain.keysOf(title))
            }
        }
    }

    @Test
    fun `tables read ahead for one language are read again when the language changes`() {
        val changed = tokenizer("en").apply { readTablesAhead() }
        changed.languageProfile = "de"
        changed.keyLanguage = "de"

        val german = tokenizer("de")
        listOf("und", "jahr", "pixel", "besser").forEach { key ->
            assertWithMessage(key).that(changed.specificity(key)).isEqualTo(german.specificity(key))
        }
    }

    @Test
    fun `reading the tables ahead twice is the same as once`() {
        val twice = tokenizer("en").apply { repeat(2) { readTablesAhead() } }
        val once = tokenizer("en").apply { readTablesAhead() }

        keys.forEach { key -> assertWithMessage(key).that(twice.specificity(key)).isEqualTo(once.specificity(key)) }
    }

    private class CountedTable {
        val opens = AtomicInteger()
        val open: (String) -> InputStream? = { name ->
            opens.incrementAndGet()
            NeuroTitleVectors::class.java.getResourceAsStream("/neuro/embedding/$name")
        }
    }

    @Test
    fun `a title table read ahead is not read again by the first title`() {
        val table = CountedTable()
        val vectors = NeuroTitleVectors(table.open)

        assertThat(vectors.readAhead()).isTrue()
        val opened = table.opens.get()
        assertThat(opened).isGreaterThan(0)

        val vector = vectors.vector("how to build a mechanical keyboard")
        assertThat(table.opens.get()).isEqualTo(opened)
        assertThat(vector).isEqualTo(NeuroTitleVectors().vector("how to build a mechanical keyboard"))
    }

    @Test
    fun `a missing title table reads ahead as none and still yields no vector`() {
        val vectors = NeuroTitleVectors { null }

        assertThat(vectors.readAhead()).isFalse()
        assertThat(vectors.vector("anything at all")).isNull()
    }

    @Test
    fun `live titles read their table ahead once`() {
        val table = CountedTable()
        val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
        val live = NeuroLiveTitles(NeuroTokenizer(), store, NeuroTitleVectors(table.open))

        assertThat(live.readTableAhead()).isTrue()
        val opened = table.opens.get()

        assertThat(live.vectorOf("how to build a mechanical keyboard")).isNotNull()
        assertThat(table.opens.get()).isEqualTo(opened)
    }

    private fun engine(
        asked: AtomicInteger,
        following: Boolean,
    ): FlowNeuroEngine {
        val brain = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en", keyLanguage = "en")
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            NeuroContentStore(mockk(relaxed = true), persisted = false),
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = {
                asked.incrementAndGet()
                following
            },
        )
    }

    @Test
    fun `a query generation asks once whether live titles are followed`() =
        runTest {
            listOf(true, false).forEach { following ->
                val asked = AtomicInteger()
                val engine = engine(asked, following)
                engine.initialize()
                val before = asked.get()

                assertThat(engine.generateDiscoveryQueries(resetDepth = true)).isNotEmpty()
                assertThat(asked.get() - before).isEqualTo(1)

                assertThat(engine.generateDiscoveryQueries()).isNotEmpty()
                assertThat(asked.get() - before).isEqualTo(2)
                engine.shutdown()
            }
        }

    @Test
    fun `an engine stopped while its tables are read ahead still answers`() =
        runTest {
            val engine = engine(AtomicInteger(), following = true)
            engine.initialize()
            engine.shutdown()

            assertThat(engine.generateDiscoveryQueries(resetDepth = true)).isNotEmpty()
            assertThat(engine.getBrainSnapshot().languageProfile).isEqualTo("en")
        }
}

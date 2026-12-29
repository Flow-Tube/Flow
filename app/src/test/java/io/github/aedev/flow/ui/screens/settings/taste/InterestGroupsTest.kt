package io.github.aedev.flow.ui.screens.settings.taste

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.ContentVector
import io.github.aedev.flow.data.recommendation.NeuroClusters
import io.github.aedev.flow.data.recommendation.UserBrain
import org.junit.Test

/**
 * The page that lists every group lets the viewer remove a topic or a whole group. What it removes
 * is what the engine holds, which is more than what a row shows: a word listed as its phrase, and
 * the members a group does not list.
 */
class InterestGroupsTest {
    private val weights =
        mapOf(
            "orbit nine" to 0.3,
            "tool" to 0.2,
            "engineering" to 0.15,
            "kimi" to 0.1,
            "garden tool" to 0.05,
            "shed" to 0.04,
            "year" to 0.03,
        )
    private val brain = UserBrain(globalVector = ContentVector(topics = weights))
    private val watched =
        mapOf("orbit nine" to 4, "tool" to 3, "engineering" to 1, "kimi" to 2, "engineering tool" to 1, "garden tool" to 2, "shed" to 1)
    private val models = NeuroClusters.TopicCluster("orbit nine", listOf("orbit nine", "tool", "engineering", "kimi", "year"), 0.78)
    private val garden = NeuroClusters.TopicCluster("garden tool", listOf("garden tool", "shed"), 0.09)

    private fun groups(
        clusters: List<NeuroClusters.TopicCluster>,
        bound: Map<String, String> = emptyMap(),
        picks: Set<String> = emptySet(),
    ) = tasteGroups(
        brain,
        clusters,
        picks,
        { if (it == "year") 0.1 else 1.0 },
        count = Int.MAX_VALUE,
        naming = TasteNaming(setOf("orbit nine"), watched, emptyMap(), bound = bound),
    )

    @Test
    fun `removing a phrase removes the word it is listed for`() {
        val members = groups(listOf(models), mapOf("tool" to "engineering tool")).single().members

        assertThat(members.single { it.id == "engineering tool" }.standsFor).containsExactly("tool")
        assertThat(members.single { it.id == "orbit nine" }.standsFor).isEmpty()
        assertThat(members.single { it.id == "engineering" }.standsFor).isEmpty()
    }

    @Test
    fun `the word goes with its phrase when the phrase is listed in another group`() {
        val listed = groups(listOf(models, garden), mapOf("tool" to "garden tool"))

        val phrase = listed.flatMap { it.members }.single { it.id == "garden tool" }
        assertThat(phrase.standsFor).containsExactly("tool")
        assertThat(listed.single { it.id == "garden tool" }.keys).containsExactly("garden tool", "shed", "tool")
    }

    @Test
    fun `a word two listed phrases hold stays when one of them is removed`() {
        val both = brain.copy(globalVector = ContentVector(topics = weights + ("engineering tool" to 0.12)))
        val members =
            tasteGroups(
                both,
                listOf(models.copy(topics = models.topics + "engineering tool"), garden),
                emptySet(),
                { 1.0 },
                count = Int.MAX_VALUE,
                naming = TasteNaming(setOf("orbit nine"), watched, emptyMap(), bound = mapOf("tool" to "garden tool")),
            ).flatMap { it.members }

        assertThat(members.single { it.id == "garden tool" }.standsFor).isEmpty()
        assertThat(members.single { it.id == "engineering tool" }.standsFor).isEmpty()
    }

    @Test
    fun `removing a group removes every key the engine holds for it, the unlisted ones too`() {
        val group = groups(listOf(models), mapOf("tool" to "engineering tool")).single()

        assertThat(group.members.map { it.id }).doesNotContain("year")
        assertThat(group.keys).containsExactly("orbit nine", "kimi", "engineering tool", "engineering", "tool", "year")
    }

    @Test
    fun `a pick in the group is not among what removing it removes`() {
        val group = groups(listOf(models), picks = setOf("kimi")).single()

        assertThat(group.keys).doesNotContain("kimi")
        assertThat(group.members.map { it.id }).doesNotContain("kimi")
    }

    @Test
    fun `every group is listed, and a topic's bar is its weight beside the strongest of its group`() {
        val listed = groups(listOf(models, garden))

        assertThat(listed.map { it.id }).containsExactly("orbit nine", "garden tool").inOrder()
        val members = listed.first().members.associate { it.id to it.share }
        assertThat(members.getValue("orbit nine")).isEqualTo(1f)
        assertThat(members.getValue("kimi")).isWithin(0.001f).of(0.3333f)
    }

    @Test
    fun `a phrase listed in place of a word has that word's bar`() {
        val members = groups(listOf(models), mapOf("tool" to "engineering tool")).single().members

        assertThat(members.single { it.id == "engineering tool" }.share).isWithin(0.001f).of(0.6667f)
    }

    @Test
    fun `a phrase listed for two words has the weaker word's bar`() {
        val members =
            tasteGroups(
                brain,
                listOf(models),
                emptySet(),
                { 1.0 },
                count = Int.MAX_VALUE,
                naming =
                    TasteNaming(
                        setOf("orbit nine"),
                        watched,
                        emptyMap(),
                        bound = mapOf("tool" to "engineering tool", "engineering" to "engineering tool"),
                    ),
            ).single().members

        assertThat(members.single { it.id == "engineering tool" }.share).isWithin(0.001f).of(0.5f)
    }

    @Test
    fun `a group id survives a page address, whatever characters the key holds`() {
        listOf("orbit nine", "c#", "a~b#c", "東京 旅行", "").forEach { id ->
            val ref = InterestGroupRef.encode(id)
            assertThat(ref.any { it == '~' || it == '#' }).isFalse()
            assertThat(InterestGroupRef.decode(ref)).isEqualTo(id)
        }
        assertThat(InterestGroupRef.decode("not base64 !")).isNull()
    }

    @Test
    fun `an opened group is followed when removing its strongest topic renames it`() {
        val before = groups(listOf(models, garden))
        val showing = before.first().members.map { it.id }
        val renamed = NeuroClusters.TopicCluster("kimi", listOf("tool", "engineering", "kimi"), 0.45)
        val after = groups(listOf(renamed, garden))

        assertThat(interestGroup(before, "orbit nine", emptyList())?.id).isEqualTo("orbit nine")
        assertThat(interestGroup(after, "orbit nine", showing)?.id).isEqualTo("kimi")
        assertThat(interestGroup(listOf(after.last()), "orbit nine", showing)).isNull()
    }
}

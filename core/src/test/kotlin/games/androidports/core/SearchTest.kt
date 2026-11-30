package games.androidports.core

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTest {
    private val games: List<Game> = runBlocking {
        CatalogRepository("https://c.example", SampleFetcher(), MemoryStore()).sync().catalog!!.games
    }

    @Test fun `nickname search uses searchText`() =
        assertEquals(listOf("Metroid Prime 2: Echoes (Echoes Unbound)"), games.filtered(GameFilter(query = "mp2")).map { it.name })

    @Test fun `all tokens must match, in any order`() =
        assertEquals(1, games.filtered(GameFilter(query = "ocarina zelda")).size)

    @Test fun `accents are folded`() = assertEquals("pokemon", foldForSearch("Pokémon"))

    @Test fun `delisted hidden unless requested`() {
        assertEquals(2, games.filtered(GameFilter()).size)
        assertEquals(3, games.filtered(GameFilter(includeDelisted = true)).size)
    }

    @Test fun `platform and collection filters are exact`() {
        assertEquals(listOf("Nintendo 3DS"), games.filtered(GameFilter(platforms = setOf("Nintendo 3DS"))).flatMap { it.platforms })
        assertEquals(1, games.filtered(GameFilter(collection = "Metroid")).size)
        assertEquals(0, games.filtered(GameFilter(platforms = setOf("3DS"))).size)
    }

    @Test fun `ready-to-run filter excludes unknown and false`() =
        assertEquals(0, games.filtered(GameFilter(readyToRunOnly = true)).size)

    @Test fun `name sort is case-insensitive and popular sort puts higher popularity first`() {
        assertEquals(listOf("Metroid Prime 2: Echoes (Echoes Unbound)", "The Legend of Zelda: Ocarina of Time 3D (Ocarina-ReTuned)"),
            games.filtered(GameFilter(sort = GameSort.Name)).map { it.name })
        assertEquals("The Legend of Zelda: Ocarina of Time 3D (Ocarina-ReTuned)", games.filtered(GameFilter(sort = GameSort.Popular)).first().name)
    }

    @Test fun `platform counts`() =
        assertEquals(setOf("Nintendo GameCube" to 1, "Nintendo 3DS" to 1), games.platformCounts().toSet())

    @Test fun `windows mac and linux collapse into one PC platform`() {
        val g = games.first { !it.flags.delisted }.copy(platforms = listOf("Linux", "Mac", "PC (Microsoft Windows)", "Nintendo 3DS"))
        assertEquals(listOf("PC", "Nintendo 3DS"), g.platformGroups())
        assertEquals(1, listOf(g).filtered(GameFilter(platforms = setOf("PC"))).size)
        assertEquals(0, listOf(g).filtered(GameFilter(platforms = setOf("Mac"))).size)
    }

    @Test fun `genres must all match while other groups match any`() {
        val g = games.first { !it.flags.delisted }.copy(genres = listOf("RPG", "Puzzle"), themes = listOf("Fantasy"))
        assertEquals(1, listOf(g).filtered(GameFilter(genres = setOf("RPG", "Puzzle"))).size)
        assertEquals(0, listOf(g).filtered(GameFilter(genres = setOf("RPG", "Racing"))).size)
        assertEquals(1, listOf(g).filtered(GameFilter(themes = setOf("Fantasy", "Horror"))).size)
    }

    @Test fun `active filter count ignores search and sort`() {
        assertEquals(0, GameFilter(query = "x", sort = GameSort.Name).activeCount())
        assertEquals(2, GameFilter(readyToRunOnly = true, freeOnly = true, platforms = setOf("PC")).activeCount())
    }
}

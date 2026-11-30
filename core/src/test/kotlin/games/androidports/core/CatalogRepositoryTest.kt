package games.androidports.core

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogRepositoryTest {
    private val fetcher = SampleFetcher()
    private val store = MemoryStore()
    private val repo = CatalogRepository("https://c.example/", fetcher, store)

    private val mp2 = "Y7hWRZmGqGR0Ss"
    private val oot = "E4mYRk4H5jf2BL"
    private val dead = "DeadGame000001"

    @Test fun `first sync downloads everything and parses the Worker output`() = runBlocking<Unit> {
        val r = repo.sync()
        assertIs<SyncResult.Updated>(r)
        assertEquals(listOf("games", "handhelds", "collections", "platforms", "compat"), r.changedFiles)
        val c = r.catalog
        assertEquals(3, c.games.size)

        val g = assertNotNull(c.game(mp2))
        assertEquals("Odrannnn", g.links.github?.owner)
        assertEquals("MetroidPrime2Port", g.links.github?.repo)
        assertEquals(false, g.port.readyToRun)
        assertEquals(listOf("Decomp"), g.port.methods)
        assertEquals("https://dl.androidports.games/dl?recordId=$mp2", g.links.download)
        assertTrue(c.imageUrl(g.cover)!!.startsWith("https://catalog.example/img/"))

        val d = assertNotNull(c.game(dead))
        assertTrue(d.flags.delisted); assertNull(d.links.download); assertNull(d.links.obtainium)

        val o = assertNotNull(c.game(oot))
        assertEquals("Perfect", o.compat?.rating); assertEquals(2, o.compat?.reports)
        assertEquals(2, c.reportsFor(oot).size)

        val thor = c.handhelds.single()
        assertEquals("High-End", thor.performance); assertEquals(listOf("THOR10"), thor.coupons.map { it.code })
        assertEquals(listOf("Staff Picks", "Zelda"), c.collections.map { it.name })
    }

    @Test fun `second sync with same version fetches only the manifest`() = runBlocking<Unit> {
        repo.sync(); fetcher.requests.clear()
        val r = repo.sync()
        assertIs<SyncResult.UpToDate>(r)
        assertEquals(listOf("https://c.example/v1/manifest.json"), fetcher.requests)
    }

    @Test fun `offline sync returns the cached catalog instead of failing hard`() = runBlocking<Unit> {
        repo.sync(); fetcher.offline = true
        val r = repo.sync()
        assertIs<SyncResult.Failed>(r)
        assertEquals(3, r.catalog?.games?.size)
        assertEquals(3, repo.loadCached()?.games?.size)
    }

    @Test fun `offline first run has no catalog`() = runBlocking<Unit> {
        fetcher.offline = true
        val r = repo.sync()
        assertIs<SyncResult.Failed>(r); assertNull(r.catalog); assertNull(repo.loadCached())
    }

    @Test fun `tampered file is rejected and the old cache survives`() = runBlocking<Unit> {
        repo.sync()
        // Pretend the server published a new version with a different games.json hash, but the bytes are corrupted.
        val m = SampleFetcher.resource("manifest.json").decodeToString()
        val gamesEntry = Regex("\"games\":\\{[^}]*\"sha256\":\"([0-9a-f]{64})\"").find(m)!!.groupValues[1]
        fetcher.overrides["manifest.json"] = m.replace("sample0001", "sample0002").replace(gamesEntry, "f".repeat(64)).encodeToByteArray()
        val r = repo.sync()
        assertIs<SyncResult.Failed>(r)
        assertIs<CatalogIntegrityException>(r.error)
        assertEquals("sample0001", repo.loadCached()?.version) // manifest was NOT advanced
    }

    @Test fun `only changed files are re-downloaded`() = runBlocking<Unit> {
        repo.sync(); fetcher.requests.clear()
        // New version where only compat.json's hash differs: serve that file with a new body + matching hash.
        val newCompat = """{"schemaVersion":1,"count":0,"items":[]}""".encodeToByteArray()
        val m = SampleFetcher.resource("manifest.json").decodeToString()
        val oldHash = Regex("\"compat\":\\{[^}]*\"sha256\":\"([0-9a-f]{64})\"").find(m)!!.groupValues[1]
        fetcher.overrides["manifest.json"] = m.replace("sample0001", "sample0002").replace(oldHash, sha256(newCompat)).encodeToByteArray()
        fetcher.overrides["compat.json"] = newCompat
        val r = repo.sync()
        assertIs<SyncResult.Updated>(r)
        assertEquals(listOf("compat"), r.changedFiles)
        assertEquals(listOf("https://c.example/v1/manifest.json", "https://c.example/v1/compat.json"), fetcher.requests)
        assertEquals(0, r.catalog.reports.size)
    }

    @Test fun `newer schema is refused with a clear error`() = runBlocking<Unit> {
        val m = SampleFetcher.resource("manifest.json").decodeToString().replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        fetcher.overrides["manifest.json"] = m.encodeToByteArray()
        val r = repo.sync()
        assertIs<SyncResult.Failed>(r); assertIs<UnsupportedSchemaException>(r.error)
    }

    @Test fun `corrupt cache is ignored`() {
        store.files["manifest.json"] = "not json".encodeToByteArray()
        assertNull(repo.loadCached())
    }
}

package games.androidports.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RomMatchTest {
    private fun nds(title: String, code: String): ByteArray {
        val b = ByteArray(0x200)
        title.toByteArray().copyInto(b, 0)
        code.toByteArray().copyInto(b, 0x0C)
        return b
    }

    private class Probe(val bytes: Map<String, ByteArray>, val sums: Map<String, String> = emptyMap(), val big: Set<String> = emptySet()) : FileProbe {
        override fun hashes(file: LocalFile): FileHashes? = sums[file.path]?.let { FileHashes(null, it, null) }
        override fun header(file: LocalFile, offset: Long, length: Int): ByteArray? =
            bytes[file.path]?.copyOfRange(offset.toInt(), offset.toInt() + length)
        override fun canHash(file: LocalFile) = file.path !in big
    }

    private val white = RequiredFile("rom", "Pokémon White Version Nintendo DS ROM (English, French, German, Italian or Spanish)", extensions = listOf("nds"))
    private val files = listOf(
        LocalFile("Metroid Prime Hunters.nds", "Metroid Prime Hunters.nds", false, 100),
        LocalFile("roms/pw.nds", "pw.nds", false, 50),
    )

    @Test fun picksTheRightGameByHeader() {
        val p = Probe(mapOf("Metroid Prime Hunters.nds" to nds("METROID PRIM", "AMHE"), "roms/pw.nds" to nds("POKEMON W", "IRAO")))
        val c = checkOne(white, files, p)
        assertEquals(MatchState.Likely, c.state)
        assertEquals("roms/pw.nds", c.file?.path)
    }

    @Test fun refusesADifferentGame() {
        val p = Probe(mapOf("Metroid Prime Hunters.nds" to nds("METROID PRIM", "AMHE")))
        val c = checkOne(white, files.take(1), p)
        assertEquals(MatchState.WrongGame, c.state)
    }

    @Test fun blackIsNotWhite() {
        val p = Probe(mapOf("roms/pw.nds" to nds("POKEMON B", "IRBO")))
        assertEquals(MatchState.WrongGame, checkOne(white, files.drop(1), p).state)
    }

    @Test fun gameCodesVerify() {
        val coded = white.copy(gameCodes = listOf("IRAO", "IRAD"))
        val p = Probe(mapOf("roms/pw.nds" to nds("POKEMON W", "IRAO")))
        assertEquals(MatchState.Verified, checkOne(coded, files.drop(1), p).state)
        val jp = Probe(mapOf("roms/pw.nds" to nds("POKEMON W", "IRAJ")))
        assertEquals(MatchState.WrongVersion, checkOne(coded, files.drop(1), jp).state)
    }

    private val good = "bc696a0dfb448c7b3a8a206f0f8214411a039208"
    private val printed = white.copy(known = listOf(
        KnownDump("Pokemon - White Version (USA, Europe)", sha1 = good),
        KnownDump("Pokemon - White Version (Japan)", ok = false, sha1 = "1111111111111111111111111111111111111111"),
    ))

    @Test fun fingerprintNamesTheRelease() {
        val p = Probe(mapOf("roms/pw.nds" to nds("POKEMON W", "IRAO")), mapOf("roms/pw.nds" to good))
        val c = checkOne(printed, files.drop(1), p)
        assertEquals(MatchState.Verified, c.state)
        assertEquals("Pokemon - White Version (USA, Europe)", c.detail)
    }

    @Test fun unsupportedReleaseIsNamed() {
        val p = Probe(mapOf("roms/pw.nds" to nds("POKEMON W", "IRAJ")), mapOf("roms/pw.nds" to "1111111111111111111111111111111111111111"))
        assertEquals(MatchState.WrongVersion, checkOne(printed, files.drop(1), p).state)
    }

    // Fingerprints known: only a match counts, even when the header says it's the right game.
    @Test fun rightGameUnknownDumpIsNotAccepted() {
        val p = Probe(mapOf("roms/pw.nds" to nds("POKEMON W", "IRAO")), mapOf("roms/pw.nds" to "2222222222222222222222222222222222222222"))
        assertEquals(MatchState.WrongVersion, checkOne(printed, files.drop(1), p).state)
    }

    // The right file among others of the same kind is found, however many come before it.
    @Test fun strictFindsTheMatchAmongMany() {
        val many = (1..20).map { LocalFile("roms/other$it.nds", "other$it.nds", false, 50) } + files[1]
        val sums = many.associate { it.path to (if (it.path == "roms/pw.nds") good else "3333333333333333333333333333333333333333") }
        val c = checkOne(printed, many, Probe(emptyMap(), sums))
        assertEquals(MatchState.Verified, c.state)
        assertEquals("roms/pw.nds", c.file?.path)
    }

    // No fingerprints or names: a random disc of the right kind isn't taken; one named after the game is.
    @Test fun unnamedDiscIsNotTaken() {
        val sotn = RequiredFile("disc", "Castlevania: Symphony of the Night PS1 disc", extensions = listOf("bin"))
        val fs = listOf(
            LocalFile("PS1/Crash Bandicoot (USA).bin", "Crash Bandicoot (USA).bin", false, 600_000_000),
            LocalFile("PS1/Castlevania - Symphony of the Night (USA) (Track 1).bin", "Castlevania - Symphony of the Night (USA) (Track 1).bin", false, 538_655_040),
        )
        val p = Probe(emptyMap())
        assertEquals(MatchState.Missing, checkOne(sotn, fs.take(1), p, gameName = "Castlevania: Symphony of the Night").state)
        assertEquals(fs[1].path, checkOne(sotn, fs, p, gameName = "Castlevania: Symphony of the Night").file?.path)
    }

    @Test fun bigFilesWaitForTheButton() {
        val p = Probe(mapOf("roms/pw.nds" to nds("POKEMON W", "IRAO")), mapOf("roms/pw.nds" to good), big = setOf("roms/pw.nds"))
        val c = checkOne(printed, files.drop(1), p)
        assertEquals(true, c.canFingerprint)
        assertEquals(MatchState.Unconfirmed, c.state)
    }

    @Test fun xboxIsoIsNotAGameCubeDisc() {
        val ttyd = RequiredFile("disc", "Paper Mario: The Thousand-Year Door GameCube disc image", extensions = listOf("iso", "rvz", "gcm"), discIds = listOf("G8ME01"))
        val gc = ByteArray(0x40).also { "G8ME01".toByteArray().copyInto(it, 0); byteArrayOf(0xC2.toByte(), 0x33, 0x9F.toByte(), 0x3D).copyInto(it, 0x1C) }
        val xbox = ByteArray(0x40) { 0 }
        val fs = listOf(
            LocalFile("Halo - Combat Evolved (USA) (Rev 2).xiso.iso", "Halo - Combat Evolved (USA) (Rev 2).xiso.iso", false, 4_000_000_000),
            LocalFile("ttyd.iso", "ttyd.iso", false, 1_459_978_240),
        )
        val p = Probe(mapOf(fs[0].path to xbox, fs[1].path to gc))
        val c = checkOne(ttyd, fs, p)
        assertEquals(MatchState.Verified, c.state)
        assertEquals("ttyd.iso", c.file?.path)
        assertEquals(MatchState.WrongGame, checkOne(ttyd, fs.take(1), p).state)
    }

    private fun le(b: ByteArray, at: Int, v: Int) { for (i in 0 until 4) b[at + i] = (v ushr (8 * i)).toByte() }

    /** A tiny PS2 ISO: an ISO 9660 volume named PLAYSTATION with SYSTEM.CNF pointing at [serial] (e.g. SLUS_215.03). */
    private fun ps2Iso(serial: String): ByteArray {
        val b = ByteArray(0xB000)
        b[0x8000] = 1; "CD001".toByteArray().copyInto(b, 0x8001); "PLAYSTATION".padEnd(32).toByteArray().copyInto(b, 0x8008)
        le(b, 0x8000 + 156 + 2, 20); le(b, 0x8000 + 156 + 10, 2048)
        val dir = 20 * 2048
        b[dir] = 46; le(b, dir + 2, 21); le(b, dir + 10, 64); b[dir + 32] = 12; "SYSTEM.CNF;1".toByteArray().copyInto(b, dir + 33)
        "BOOT2 = cdrom0:\\$serial;1".toByteArray().copyInto(b, 21 * 2048)
        return b
    }

    /** A tiny Xbox 360 xiso: the XDVDFS marker, and default.xex in its root folder. */
    private fun x360Iso(): ByteArray {
        val b = ByteArray(0x16000)
        "MICROSOFT*XBOX*MEDIA".toByteArray().copyInto(b, 0x10000); le(b, 0x10014, 40); le(b, 0x10018, 2048)
        "....default.xex".toByteArray().copyInto(b, 40 * 2048)
        return b
    }

    @Test fun xboxAndPlayStationDiscsDontMix() {
        val godHand = RequiredFile("gh", "God Hand (USA) PS2 ISO, serial SLUS-21503", extensions = listOf("iso"), titleIds = listOf("SLUS-21503"))
        val fable = RequiredFile("iso", "Fable II Xbox 360 disc image", extensions = listOf("iso"))
        val x = LocalFile("Fable II.iso", "Fable II.iso", false, 0x16000)
        val ps = LocalFile("God Hand (USA).iso", "God Hand (USA).iso", false, 0xB000)
        val p = Probe(mapOf(x.path to x360Iso(), ps.path to ps2Iso("SLUS_215.03")))
        assertEquals(readDiscInfo(x, p)?.console, DiscConsole.Xbox360)
        assertEquals(readDiscInfo(ps, p)?.serial, "SLUS-21503")
        // Bigger Xbox image first in the folder: still the PS2 disc for God Hand, and the Xbox one for Fable.
        assertEquals("God Hand (USA).iso", checkOne(godHand, listOf(x, ps), p).file?.path)
        assertEquals(MatchState.Verified, checkOne(godHand, listOf(x, ps), p).state)
        assertEquals("Fable II.iso", checkOne(fable, listOf(ps, x), p).file?.path)
        assertEquals(MatchState.WrongGame, checkOne(godHand, listOf(x), p).state)
        assertEquals(MatchState.WrongGame, checkOne(fable, listOf(ps), p).state)
    }
}

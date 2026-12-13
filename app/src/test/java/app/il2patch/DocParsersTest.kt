package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class DocParsersTest {
    private val md = """
        # Il2Patch — What's NEW

        ## Latest

        - NEW: Styled dialogs
        - Patch list: tidy results
        - plain line without tag

        ## Earlier

        - FIX: old thing
    """.trimIndent()

    @Test fun changelogSectionsAndTags() {
        val s = ChangelogDoc.parse(md)
        assertEquals(2, s.size)
        assertEquals("Latest", s[0].title)
        assertEquals(ChangelogDoc.Item("NEW", "Styled dialogs"), s[0].items[0])
        assertEquals(ChangelogDoc.Item("Patch list", "tidy results"), s[0].items[1])
        assertNull(s[0].items[2].tag)
        assertEquals("Earlier", s[1].title)
    }

    @Test fun changelogStopsAtEarlier() {
        val s = ChangelogDoc.parse(md, stopAtEarlier = true)
        assertEquals(1, s.size); assertEquals(3, ChangelogDoc.itemCount(s))
    }

    @Test fun changelogBulletsWithoutHeaderAndLongTagIgnored() {
        val s = ChangelogDoc.parse("• NEW: a\n• This sentence is far too long to be a tag: x")
        assertEquals(1, s.size); assertNull(s[0].title)
        assertEquals("NEW", s[0].items[0].tag)
        assertNull(s[0].items[1].tag)
    }

    private val lic = """
        OPEN-SOURCE LICENCES
        Il2Patch itself is all rights reserved.

        LIBRARIES (Apache License 2.0, full text below)

        - Lib One
          Copyright Someone
          https://one.example/

        - Lib Two
          Copyright 2002
          This product includes software.
          https://two.example/x

        FONTS (SIL Open Font License 1.1, full text below)

        - Font A
          Copyright 2020 A
          (https://a.example/f)


        =====================================================================
        Apache License
        Version 2.0

        1. Definitions.

        =====================================================================
        SIL OPEN FONT LICENSE Version 1.1

        PREAMBLE
        text
    """.trimIndent()

    @Test fun licenceGroupsEntriesAndTexts() {
        val d = LicenseDoc.parse(lic)
        assertEquals("OPEN-SOURCE LICENCES", d.title)
        assertTrue(d.intro.startsWith("Il2Patch itself"))
        assertEquals(2, d.groups.size)
        assertEquals(2, d.groups[0].entries.size)
        val one = d.groups[0].entries[0]
        assertEquals("Lib One", one.name); assertEquals("https://one.example/", one.url)
        assertEquals(listOf("Copyright Someone"), one.notes)
        assertEquals(listOf("Copyright 2002", "This product includes software."), d.groups[0].entries[1].notes)
        val f = d.groups[1].entries[0]
        assertEquals("https://a.example/f", f.url); assertEquals(listOf("Copyright 2020 A"), f.notes)
        assertEquals(2, d.texts.size)
        assertEquals("Apache License", d.texts[0].title); assertTrue(d.texts[0].body.contains("1. Definitions."))
        assertTrue(d.texts[1].title.startsWith("SIL OPEN FONT"))
    }

    @Test fun progressLabel() {
        assertEquals("1.0 / 4.0 MB  ·  25%", UpdateProgress.label(1048576, 4194304))
        assertEquals("2.0 MB", UpdateProgress.label(2097152, -1))
        assertEquals(0, UpdateProgress.percent(5, 0)); assertEquals(100, UpdateProgress.percent(9, 4))
    }

    @Test fun licenceUrlOnOwnLineWinsOverInlineUrl() {
        val d = LicenseDoc.parse("T\nintro\n\nLIBRARIES (x)\n\n- Commons\n  Copyright A\n  Built at The Foundation (https://www.apache.org/).\n  https://commons.example/c\n")
        val e = d.groups[0].entries[0]
        assertEquals("https://commons.example/c", e.url)
        assertEquals(2, e.notes.size)
    }

    @Test fun abiPick() {
        assertEquals("arm64-v8a", AbiPick.abiOf("lib/arm64-v8a/libil2cpp.so"))
        assertEquals("", AbiPick.abiOf("libil2cpp.so"))
        val sorted = listOf("lib/x86/libil2cpp.so", "lib/armeabi-v7a/libil2cpp.so", "lib/arm64-v8a/libil2cpp.so", "weird/libil2cpp.so")
            .sortedBy { AbiPick.rank(AbiPick.abiOf(it)) }
        assertEquals("lib/arm64-v8a/libil2cpp.so", sorted[0]); assertEquals("weird/libil2cpp.so", sorted[3])
        assertEquals("armeabi-v7a  ·  1.0 MB", AbiPick.label("lib/armeabi-v7a/libil2cpp.so", 1048576, false))
        assertEquals("arm64-v8a  (recommended)", AbiPick.label("lib/arm64-v8a/libil2cpp.so", -1, true))
        assertTrue(AbiPick.describe("armeabi-v7a").startsWith("32-bit ARM"))
        assertTrue(AbiPick.describe("x86").contains("Cannot be patched"))
        assertEquals("1.0 MB", AbiPick.sizeText(1048576)); assertEquals("", AbiPick.sizeText(-1))
    }

    @Test fun splitCountFromPickerItems() {
        assertEquals(Pair("Ads", "12"), splitCount("Ads • 12"))
        assertEquals(Pair("All", "0"), splitCount("All (0)"))
        assertEquals(Pair("Patched", "3"), splitCount("Patched (3)"))
        assertEquals(Pair("⭐ Favorites", null), splitCount("⭐ Favorites"))
        assertEquals(Pair("Unlocks & Timers", null), splitCount("Unlocks & Timers"))
    }

    @Test fun githubFullChangelogLineIsDropped() {
        val s = ChangelogDoc.parse("- NEW: a\n\n**Full Changelog**: https://github.com/x/y/compare/v1...v2\n")
        assertEquals(1, ChangelogDoc.itemCount(s))
        assertTrue(s.flatMap { it.items }.none { it.text.contains("github.com") })
    }

    @Test fun suggestionNames() {
        val a = SugText.name("<>c", "<GetNextStarChance>b__139_0")
        assertEquals("GetNextStarChance", a.title); assertEquals("lambda", a.badge); assertEquals("closure", a.owner)
        val b = SugText.name("QuestBoard", "get_HasClaimable")
        assertEquals("get_HasClaimable", b.title); assertNull(b.badge); assertEquals("QuestBoard", b.owner)
        assertEquals("closure", SugText.name("<>c__DisplayClass12_0", "<Run>b__0").owner)
        assertEquals("coroutine", SugText.name("X", "<Foo>d__3").badge)
        assertEquals("Spawn", SugText.name("<Spawn>d__5", "MoveNext").owner)
        assertEquals("", SugText.name("", "x").owner)
    }

    @Test fun effectLine() {
        assertEquals(Pair("Returns 999999", "float"), SugText.effect("float", "999999"))
        assertEquals(Pair("Returns true", null), SugText.effect("bool", "true"))
    }

    @Test fun foldRuns() {
        val keys = listOf("a", "b", "b", "b", "b", "b", "b", "b", "c", "c")
        val r = SugFold.runs(keys, 6)
        assertEquals(1, r.size); assertEquals(1, r[0].start); assertEquals(7, r[0].count); assertEquals("b", r[0].key)
        assertTrue(SugFold.runs(listOf("a", "a", "b"), 6).isEmpty())
    }
}

class HelpDocTest {
    @org.junit.Test fun helpIsCompleteAndUnique() {
        org.junit.Assert.assertTrue(HelpDoc.items.size >= 8)
        org.junit.Assert.assertTrue(HelpDoc.items.all { it.question.isNotBlank() && it.answer.length > 20 })
        org.junit.Assert.assertEquals(HelpDoc.items.size, HelpDoc.items.map { it.question }.toSet().size)
        org.junit.Assert.assertEquals(4, HelpDoc.steps.size)
    }
}

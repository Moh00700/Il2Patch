package app.il2patch

import org.junit.Assert
import org.junit.Test

class TechReportTest {
    private val sample = """Done.
Metadata version: 31
Assemblies: 136, type definitions: 13240
Type definition size: 88 bytes, first type: "<Module>"
Method definition size: 36 bytes, methods in metadata: 76456
Assemblies analysed: 5 of 136
Library: ARM64, 4 load segments
Relocations: RELA, 289747 relative entries
Type table: 38808 entries at 0x2073290
Found 137 assembly name strings in the library
  Assembly-CSharp.dll: ok (17105 code entries, 17105 methods)
  Foo.dll: count differs (10 code entries, 12 methods)
  Bar.dll: name not found in the library
  Baz.dll: no code module found
Note: something odd"""

    @Test fun parsesTheSummary() {
        val p = TechReport.parse(sample)
        Assert.assertTrue(p.ok)
        val m = p.summary.associate { it.key to it.value }
        Assert.assertEquals("31", m["Metadata version"])
        Assert.assertEquals("13,240", m["Type definitions"])
        Assert.assertEquals("76,456", m["Methods in metadata"])
        Assert.assertEquals("ARM64 · 4 segments", m["Library"])
        Assert.assertEquals("RELA · 289,747 entries", m["Relocations"])
        Assert.assertEquals("38,808 entries @ 0x2073290", m["Type table"])
        Assert.assertEquals(listOf("Note: something odd"), p.notes)
    }

    @Test fun parsesAssembliesAndSortsProblemsFirst() {
        val p = TechReport.parse(sample)
        Assert.assertEquals(4, p.assemblies.size)
        val s = TechReport.sorted(p.assemblies).map { it.name }
        Assert.assertEquals("Assembly-CSharp.dll", s.last())          // the healthy one goes last
        Assert.assertEquals("differs", p.assemblies.first { it.name == "Foo.dll" }.status)
        Assert.assertEquals("missing", p.assemblies.first { it.name == "Bar.dll" }.status)
    }

    @Test fun aFailedReportIsKeptAsIs() {
        val p = TechReport.parse("Analysing failed:\nboom")
        Assert.assertFalse(p.ok)
        Assert.assertEquals("Analysing failed:\nboom", p.raw)
    }
}

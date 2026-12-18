package io.github.annusshahzad.solarx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RegisterFormulaEvaluatorTest {

    private fun loadAsset(name: String): String {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name"),
        )
        return candidates.first { it.exists() }.readText(Charsets.UTF_8)
    }

    @Test
    fun `bit16 handles signed and unsigned values`() {
        assertEquals(0L, RegisterFormulaEvaluator.bit16(1, 0))
        assertEquals(65_535L, RegisterFormulaEvaluator.bit16(1, 65_535))
        assertEquals(-1L, RegisterFormulaEvaluator.bit16(0, 65_535))
        assertEquals(32_767L, RegisterFormulaEvaluator.bit16(0, 32_767))
        assertEquals(-32_768L, RegisterFormulaEvaluator.bit16(0, 32_768))
    }

    @Test
    fun `bit32 handles signed and unsigned 32-bit pairs`() {
        assertEquals(0L, RegisterFormulaEvaluator.bit32(1, 0, 0))
        assertEquals(70_000L, RegisterFormulaEvaluator.bit32(1, 4_464, 1))
        assertEquals(-5_000L, RegisterFormulaEvaluator.bit32(0, 0xEC78, 0xFFFF))
        assertEquals(-1L, RegisterFormulaEvaluator.bit32(0, 0xFFFF, 0xFFFF))
    }

    @Test
    fun `bit8low bit8high and hextobtye extract bitfields accurately`() {
        // 0xFE05 -> high = 0xFE (254 unsigned, -2 signed), low = 0x05 (5)
        assertEquals(5L, RegisterFormulaEvaluator.bit8low(1, 0xFE05))
        assertEquals(254L, RegisterFormulaEvaluator.bit8high(1, 0xFE05))
        assertEquals(-2L, RegisterFormulaEvaluator.bit8high(0, 0xFE05))

        val bits = RegisterFormulaEvaluator.hextobtye(0b1010)
        assertEquals(0, bits[0])
        assertEquals(1, bits[1])
        assertEquals(0, bits[2])
        assertEquals(1, bits[3])
    }

    @Test
    fun `evaluates conditional ternary, fallback OR, addition, and text literals`() {
        val regs = IntArray(250)
        regs[70] = 123
        regs[193] = 0b0010 // bit 1 = 1
        regs[194] = 500
        regs[195] = 0
        val ternary = "1==hextobtye(e[193])[1]?bit32(1,e[194],e[195]):0.1*bit16(1,e[70])"
        assertEquals(500.0, RegisterFormulaEvaluator.evaluateDouble(ternary, regs), 1e-6)

        regs[193] = 0 // bit 1 = 0 -> takes else branch
        assertEquals(12.3, RegisterFormulaEvaluator.evaluateDouble(ternary, regs), 1e-6)

        regs[41] = 200
        regs[134] = 300
        assertEquals(500.0, RegisterFormulaEvaluator.evaluateDouble("bit16(0,e[41])+bit16(0,e[134])", regs), 1e-6)
        assertEquals(0.0, RegisterFormulaEvaluator.evaluateDouble("bit16(1,e[46])||0", regs), 1e-6)
        assertEquals(FormulaValue.TextValue("-"), RegisterFormulaEvaluator.evaluate("\"-\"", regs))
    }

    @Test
    fun `evaluates every formula across all 56 inverter types without error`() {
        val catalog = InverterCatalog.fromJson(
            loadAsset("inverter_types.json"),
            loadAsset("capability_flags.json"),
        )
        assertEquals(56, catalog.types.size)

        val registers = IntArray(320) { i -> (i * 17) and 0xFFFF }
        var formulaCount = 0
        for (profile in catalog.types.values) {
            for ((field, formula) in profile.fields) {
                val value = RegisterFormulaEvaluator.evaluate(formula, registers)
                assertTrue("Expected non-null for type ${profile.type} $field", value is FormulaValue)
                formulaCount++
            }
            val snap = catalog.decodeSnapshot(registers, profile.type)
            assertEquals(profile.type, snap.inverterType)
            assertTrue(snap.familyName.isNotBlank())
        }
        assertTrue("Expected over 1500 evaluated formulas, got $formulaCount", formulaCount > 1_500)
    }
}

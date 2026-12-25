package com.antigravity.note.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class ScientificExpressionEvaluatorTest {

    @Test
    fun basicPrecedenceAndImplicitMultiplication() {
        assertEquals(14.0, ScientificExpressionEvaluator.evaluate("2 + 3 * 4"), 1e-9)
        assertEquals(20.0, ScientificExpressionEvaluator.evaluate("(2 + 3) * 4"), 1e-9)
        assertEquals(2.0 * PI, ScientificExpressionEvaluator.evaluate("2pi"), 1e-9)
        assertEquals(27.0, ScientificExpressionEvaluator.evaluate("3(4+5)"), 1e-9)
        assertEquals(512.0, ScientificExpressionEvaluator.evaluate("2^3^2"), 1e-9)
    }

    @Test
    fun trigModesAndHyperbolicFunctions() {
        assertEquals(0.5, ScientificExpressionEvaluator.evaluate("sin(30)", AngleMode.DEG), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate("sin(pi/2)", AngleMode.RAD), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate("sin(100)", AngleMode.GRAD), 1e-9)
        assertEquals(30.0, ScientificExpressionEvaluator.evaluate("asin(0.5)", AngleMode.DEG), 1e-7)
        assertEquals(0.0, ScientificExpressionEvaluator.evaluate("sinh(0)", AngleMode.RAD), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate("cosh(0)", AngleMode.RAD), 1e-9)
    }

    @Test
    fun logsRootsFactorialAndCombinatorics() {
        assertEquals(3.0, ScientificExpressionEvaluator.evaluate("log(1000)"), 1e-9)
        assertEquals(10.0, ScientificExpressionEvaluator.evaluate("log2(1024)"), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate("ln(e)"), 1e-9)
        assertEquals(120.0, ScientificExpressionEvaluator.evaluate("5!"), 1e-9)
        assertEquals(10.0, ScientificExpressionEvaluator.evaluate("nCr(5,2)"), 1e-9)
        assertEquals(60.0, ScientificExpressionEvaluator.evaluate("nPr(5,3)"), 1e-9)
        assertEquals(6.0, ScientificExpressionEvaluator.evaluate("gcd(54,24)"), 1e-9)
        assertEquals(12.0, ScientificExpressionEvaluator.evaluate("lcm(4,6)"), 1e-9)
        assertEquals(3.0, ScientificExpressionEvaluator.evaluate("cbrt(27)"), 1e-9)
    }

    @Test
    fun quadraticRealAndComplexRoots() {
        val realSol = ScientificExpressionEvaluator.solveQuadratic(1.0, -5.0, 6.0)
        assertTrue(realSol.roots.any { it.contains("3") })
        assertTrue(realSol.roots.any { it.contains("2") })

        val complexSol = ScientificExpressionEvaluator.solveQuadratic(1.0, 0.0, 1.0)
        assertTrue(complexSol.summary.contains("complex"))
        assertTrue(complexSol.roots.all { it.contains("i") })
    }

    @Test
    fun linearSystemAndMatrixOperations() {
        val sol = ScientificExpressionEvaluator.solveLinearSystem(
            arrayOf(doubleArrayOf(2.0, 1.0), doubleArrayOf(1.0, -1.0)),
            doubleArrayOf(5.0, 1.0)
        )
        assertNotNull(sol)
        assertEquals(2.0, sol!![0], 1e-9)
        assertEquals(1.0, sol[1], 1e-9)

        val m = arrayOf(doubleArrayOf(4.0, 7.0), doubleArrayOf(2.0, 6.0))
        assertEquals(10.0, ScientificExpressionEvaluator.determinant(m), 1e-9)
        val inv = ScientificExpressionEvaluator.inverse2x2(m)!!
        assertEquals(0.6, inv[0][0], 1e-9)
        assertEquals(-0.7, inv[0][1], 1e-9)
        assertNull(ScientificExpressionEvaluator.inverse2x2(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 4.0))))
    }

    @Test
    fun numericalDerivativeAndIntegral() {
        // d/dx(x^2) at x=3 is 6
        assertEquals(6.0, ScientificExpressionEvaluator.numericalDerivative("x^2", 3.0, AngleMode.RAD), 1e-6)
        // ∫[0, pi] sin(x) dx = 2
        assertEquals(2.0, ScientificExpressionEvaluator.numericalIntegral("sin(x)", 0.0, PI, 200, AngleMode.RAD), 1e-6)
    }

    @Test
    fun statsAndErrorHandling() {
        val stats = ScientificExpressionEvaluator.computeStats(listOf(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0))!!
        assertEquals(8, stats.count)
        assertEquals(5.0, stats.mean, 1e-9)
        assertEquals(2.0, stats.stdDev, 1e-9)

        val bad = runCatching { ScientificExpressionEvaluator.evaluate("1/0") }
        assertTrue(bad.isFailure)
        assertTrue(abs(ScientificExpressionEvaluator.evaluate("ans + 5", ans = 7.0) - 12.0) < 1e-9)
    }
}

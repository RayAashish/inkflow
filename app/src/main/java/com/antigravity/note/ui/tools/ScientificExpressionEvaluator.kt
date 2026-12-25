package com.antigravity.note.ui.tools

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.acosh
import kotlin.math.asin
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.atanh
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class AngleMode { DEG, RAD, GRAD }

data class QuadraticSolution(val summary: String, val roots: List<String>)
data class StatsResult(
    val count: Int,
    val sum: Double,
    val mean: Double,
    val median: Double,
    val variance: Double,
    val stdDev: Double,
    val min: Double,
    val max: Double
)

/**
 * Pure-Kotlin recursive-descent scientific math engine for InkFlow's floating calculator.
 * Supports trigonometry, inverse/hyperbolic trig, logarithms, combinatorics, implicit
 * multiplication, calculus (numerical derivative/integral), linear/quadratic solvers,
 * 2x2 / 3x3 matrix ops, and descriptive statistics.
 */
object ScientificExpressionEvaluator {

    private val CONSTANT_NAMES = mapOf(
        "pi" to PI,
        "π" to PI,
        "e" to kotlin.math.E,
        "phi" to (1.0 + sqrt(5.0)) / 2.0,
        "φ" to (1.0 + sqrt(5.0)) / 2.0
    )

    private sealed class Token {
        data class Num(val value: Double) : Token()
        data class Ident(val name: String) : Token()
        data class Op(val ch: Char) : Token()
        object LParen : Token()
        object RParen : Token()
        object Comma : Token()
        object Fact : Token()
    }

    fun evaluate(
        rawExpression: String,
        angleMode: AngleMode = AngleMode.DEG,
        ans: Double = 0.0,
        variables: Map<String, Double> = emptyMap()
    ): Double {
        val cleaned = rawExpression
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("√", "sqrt")
            .replace("∛", "cbrt")
            .replace("²", "^2")
            .replace("³", "^3")
            .trim()
        if (cleaned.isEmpty()) throw IllegalArgumentException("Empty expression")

        val tokens = insertImplicitMultiplication(tokenize(cleaned))
        val parser = Parser(tokens, angleMode, ans, variables)
        val result = parser.parseExpression()
        if (!parser.atEnd()) throw IllegalArgumentException("Unexpected token near end")
        if (result.isNaN()) throw IllegalArgumentException("Undefined (NaN)")
        if (result.isInfinite()) throw IllegalArgumentException("Overflow (∞)")
        return result
    }

    fun formatResult(value: Double): String {
        if (!value.isFinite()) return value.toString()
        val nearZero = if (abs(value) < 1e-12) 0.0 else value
        val nearInt = round(nearZero)
        if (abs(nearZero - nearInt) < 1e-10 && abs(nearInt) < 1e14) {
            return nearInt.toLong().toString()
        }
        val formatted = if (abs(nearZero) >= 1e10 || (nearZero != 0.0 && abs(nearZero) < 1e-6)) {
            "%.8e".format(java.util.Locale.US, nearZero)
        } else {
            "%.10f".format(java.util.Locale.US, nearZero).trimEnd('0').trimEnd('.')
        }
        return formatted
    }

    private fun tokenize(input: String): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < input.length && (input[i].isDigit() || input[i] == '.')) i++
                    // Scientific notation (e.g. 1.5E-3)
                    if (i < input.length && (input[i] == 'E' || input[i] == 'e') &&
                        i + 1 < input.length && (input[i + 1].isDigit() || input[i + 1] == '+' || input[i + 1] == '-')
                    ) {
                        val check = if (input[i + 1] == '+' || input[i + 1] == '-') i + 2 else i + 1
                        if (check < input.length && input[check].isDigit()) {
                            i = check
                            while (i < input.length && input[i].isDigit()) i++
                        }
                    }
                    out += Token.Num(input.substring(start, i).toDouble())
                }
                c.isLetter() || c == 'π' || c == 'φ' -> {
                    val start = i
                    while (i < input.length && (input[i].isLetterOrDigit() || input[i] == '_' || input[i] == 'π' || input[i] == 'φ')) i++
                    out += Token.Ident(input.substring(start, i).lowercase())
                }
                c == '(' -> { out += Token.LParen; i++ }
                c == ')' -> { out += Token.RParen; i++ }
                c == ',' -> { out += Token.Comma; i++ }
                c == '!' -> { out += Token.Fact; i++ }
                c in "+-*/^%" -> { out += Token.Op(c); i++ }
                else -> throw IllegalArgumentException("Unsupported symbol: '$c'")
            }
        }
        return out
    }

    private fun insertImplicitMultiplication(tokens: List<Token>): List<Token> {
        val out = mutableListOf<Token>()
        for (i in tokens.indices) {
            val cur = tokens[i]
            if (i > 0) {
                val prev = tokens[i - 1]
                val prevIsValue = prev is Token.Num || prev is Token.RParen || prev is Token.Fact ||
                    (prev is Token.Ident && (prev.name in CONSTANT_NAMES || prev.name == "ans" || prev.name == "x"))
                val curStartsValue = cur is Token.LParen || cur is Token.Ident || cur is Token.Num
                if (prevIsValue && curStartsValue && !(prev is Token.Ident && cur is Token.LParen && prev.name !in CONSTANT_NAMES && prev.name != "ans" && prev.name != "x")) {
                    out += Token.Op('*')
                }
            }
            out += cur
        }
        return out
    }

    private class Parser(
        private val tokens: List<Token>,
        private val angleMode: AngleMode,
        private val ans: Double,
        private val variables: Map<String, Double>
    ) {
        private var pos = 0

        fun atEnd(): Boolean = pos >= tokens.size
        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun next(): Token = tokens[pos++]

        fun parseExpression(): Double {
            var v = parseTerm()
            while (peek() is Token.Op && ((peek() as Token.Op).ch == '+' || (peek() as Token.Op).ch == '-')) {
                val op = (next() as Token.Op).ch
                val rhs = parseTerm()
                v = if (op == '+') v + rhs else v - rhs
            }
            return v
        }

        private fun parseTerm(): Double {
            var v = parseUnary()
            while (peek() is Token.Op && (peek() as Token.Op).ch in "*/%") {
                val op = (next() as Token.Op).ch
                val rhs = parseUnary()
                v = when (op) {
                    '*' -> v * rhs
                    '/' -> if (rhs == 0.0) throw IllegalArgumentException("Division by zero") else v / rhs
                    else -> v % rhs
                }
            }
            return v
        }

        private fun parseUnary(): Double {
            val t = peek()
            if (t is Token.Op && (t.ch == '+' || t.ch == '-')) {
                next()
                val v = parseUnary()
                return if (t.ch == '-') -v else v
            }
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePostfix()
            if (peek() is Token.Op && (peek() as Token.Op).ch == '^') {
                next()
                val exponent = parseUnary()
                return base.pow(exponent)
            }
            return base
        }

        private fun parsePostfix(): Double {
            var v = parsePrimary()
            while (peek() is Token.Fact) {
                next()
                v = factorial(v)
            }
            return v
        }

        private fun parsePrimary(): Double {
            val t = peek() ?: throw IllegalArgumentException("Incomplete expression")
            return when (t) {
                is Token.Num -> { next(); t.value }
                is Token.LParen -> {
                    next()
                    val v = parseExpression()
                    if (peek() !is Token.RParen) throw IllegalArgumentException("Missing ')'")
                    next()
                    v
                }
                is Token.Ident -> {
                    next()
                    val name = t.name
                    if (peek() is Token.LParen) {
                        next()
                        val args = mutableListOf<Double>()
                        if (peek() !is Token.RParen) {
                            args += parseExpression()
                            while (peek() is Token.Comma) {
                                next()
                                args += parseExpression()
                            }
                        }
                        if (peek() !is Token.RParen) throw IllegalArgumentException("Missing ')'")
                        next()
                        applyFunction(name, args)
                    } else {
                        variables[name] ?: CONSTANT_NAMES[name] ?: when (name) {
                            "ans" -> ans
                            else -> throw IllegalArgumentException("Unknown symbol '$name'")
                        }
                    }
                }
                else -> throw IllegalArgumentException("Unexpected token")
            }
        }

        private fun toRad(v: Double): Double = when (angleMode) {
            AngleMode.DEG -> v * PI / 180.0
            AngleMode.RAD -> v
            AngleMode.GRAD -> v * PI / 200.0
        }

        private fun fromRad(v: Double): Double = when (angleMode) {
            AngleMode.DEG -> v * 180.0 / PI
            AngleMode.RAD -> v
            AngleMode.GRAD -> v * 200.0 / PI
        }

        private fun applyFunction(name: String, args: List<Double>): Double {
            fun a1(): Double = args.getOrNull(0) ?: throw IllegalArgumentException("$name() needs 1 argument")
            fun a2(): Pair<Double, Double> {
                if (args.size < 2) throw IllegalArgumentException("$name() needs 2 arguments")
                return args[0] to args[1]
            }
            return when (name) {
                "sin" -> sin(toRad(a1()))
                "cos" -> cos(toRad(a1()))
                "tan" -> tan(toRad(a1()))
                "csc" -> 1.0 / sin(toRad(a1()))
                "sec" -> 1.0 / cos(toRad(a1()))
                "cot" -> 1.0 / tan(toRad(a1()))
                "asin" -> fromRad(asin(a1()))
                "acos" -> fromRad(acos(a1()))
                "atan" -> fromRad(atan(a1()))
                "sinh" -> sinh(a1())
                "cosh" -> cosh(a1())
                "tanh" -> tanh(a1())
                "asinh" -> asinh(a1())
                "acosh" -> acosh(a1())
                "atanh" -> atanh(a1())
                "ln" -> ln(a1())
                "log" -> log10(a1())
                "log2" -> log2(a1())
                "exp" -> exp(a1())
                "sqrt" -> sqrt(a1())
                "cbrt" -> cbrt(a1())
                "abs" -> abs(a1())
                "floor" -> floor(a1())
                "ceil" -> ceil(a1())
                "round" -> round(a1())
                "fact" -> factorial(a1())
                "pow" -> { val (x, y) = a2(); x.pow(y) }
                "root" -> { val (n, x) = a2(); x.pow(1.0 / n) }
                "mod" -> { val (x, y) = a2(); x % y }
                "logb" -> { val (b, x) = a2(); ln(x) / ln(b) }
                "ncr" -> { val (n, r) = a2(); combinations(n.toInt(), r.toInt()) }
                "npr" -> { val (n, r) = a2(); permutations(n.toInt(), r.toInt()) }
                "gcd" -> { val (x, y) = a2(); gcd(abs(x.toLong()), abs(y.toLong())).toDouble() }
                "lcm" -> { val (x, y) = a2(); lcm(abs(x.toLong()), abs(y.toLong())).toDouble() }
                else -> throw IllegalArgumentException("Unknown function '$name'")
            }
        }
    }

    fun factorial(x: Double): Double {
        if (x < 0.0) throw IllegalArgumentException("Factorial of negative number")
        val n = x.toInt()
        if (abs(x - n) > 1e-9 || n > 170) throw IllegalArgumentException("Factorial range 0..170 integer")
        var res = 1.0
        for (i in 2..n) res *= i.toDouble()
        return res
    }

    fun permutations(n: Int, r: Int): Double {
        if (n < 0 || r < 0 || r > n) throw IllegalArgumentException("Invalid nPr bounds")
        var res = 1.0
        for (i in 0 until r) res *= (n - i).toDouble()
        return res
    }

    fun combinations(n: Int, r: Int): Double {
        if (n < 0 || r < 0 || r > n) throw IllegalArgumentException("Invalid nCr bounds")
        val k = minOf(r, n - r)
        var res = 1.0
        for (i in 1..k) res = res * (n - k + i) / i
        return res
    }

    fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    fun lcm(a: Long, b: Long): Long = if (a == 0L || b == 0L) 0L else abs(a / gcd(a, b) * b)

    fun solveQuadratic(a: Double, b: Double, c: Double): QuadraticSolution {
        if (abs(a) < 1e-12) {
            if (abs(b) < 1e-12) return QuadraticSolution("No unique solution", emptyList())
            val x = -c / b
            return QuadraticSolution("Linear root", listOf("x = ${formatResult(x)}"))
        }
        val disc = b * b - 4.0 * a * c
        val denom = 2.0 * a
        return when {
            disc > 1e-12 -> {
                val s = sqrt(disc)
                val r1 = (-b + s) / denom
                val r2 = (-b - s) / denom
                QuadraticSolution(
                    "Δ = ${formatResult(disc)} (2 real roots)",
                    listOf("x₁ = ${formatResult(r1)}", "x₂ = ${formatResult(r2)}")
                )
            }
            abs(disc) <= 1e-12 -> {
                val r = -b / denom
                QuadraticSolution("Δ = 0 (repeated real root)", listOf("x = ${formatResult(r)}"))
            }
            else -> {
                val real = -b / denom
                val imag = sqrt(-disc) / abs(denom)
                QuadraticSolution(
                    "Δ = ${formatResult(disc)} (complex conjugates)",
                    listOf(
                        "x₁ = ${formatResult(real)} + ${formatResult(imag)}i",
                        "x₂ = ${formatResult(real)} − ${formatResult(imag)}i"
                    )
                )
            }
        }
    }

    /** Gaussian elimination with partial pivoting for 2x2 or 3x3 linear systems Ax = b. */
    fun solveLinearSystem(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        val m = Array(n) { r -> DoubleArray(n + 1) { c -> if (c < n) a[r][c] else b[r] } }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) {
                if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
            }
            if (abs(m[pivot][col]) < 1e-12) return null
            val tmp = m[col]; m[col] = m[pivot]; m[pivot] = tmp
            for (r in col + 1 until n) {
                val factor = m[r][col] / m[col][col]
                for (c in col..n) m[r][c] -= factor * m[col][c]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var sum = m[r][n]
            for (c in r + 1 until n) sum -= m[r][c] * x[c]
            x[r] = sum / m[r][r]
        }
        return x
    }

    fun determinant(m: Array<DoubleArray>): Double {
        return when (m.size) {
            2 -> m[0][0] * m[1][1] - m[0][1] * m[1][0]
            3 -> m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) -
                m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
                m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])
            else -> throw IllegalArgumentException("Only 2x2 and 3x3 supported")
        }
    }

    fun transpose(m: Array<DoubleArray>): Array<DoubleArray> {
        val n = m.size
        return Array(n) { r -> DoubleArray(n) { c -> m[c][r] } }
    }

    fun inverse2x2(m: Array<DoubleArray>): Array<DoubleArray>? {
        val det = determinant(m)
        if (abs(det) < 1e-12) return null
        return arrayOf(
            doubleArrayOf(m[1][1] / det, -m[0][1] / det),
            doubleArrayOf(-m[1][0] / det, m[0][0] / det)
        )
    }

    /** 5-point central difference numerical derivative f'(x0). */
    fun numericalDerivative(expr: String, x0: Double, angleMode: AngleMode = AngleMode.RAD): Double {
        val h = 1e-4
        val f = { x: Double -> evaluate(expr, angleMode, 0.0, mapOf("x" to x)) }
        return (-f(x0 + 2 * h) + 8 * f(x0 + h) - 8 * f(x0 - h) + f(x0 - 2 * h)) / (12 * h)
    }

    /** Composite Simpson's rule numerical definite integral ∫[a,b] f(x) dx. */
    fun numericalIntegral(expr: String, a: Double, b: Double, n: Int = 200, angleMode: AngleMode = AngleMode.RAD): Double {
        val steps = if (n % 2 == 0) n else n + 1
        val h = (b - a) / steps
        val f = { x: Double -> evaluate(expr, angleMode, 0.0, mapOf("x" to x)) }
        var sum = f(a) + f(b)
        for (i in 1 until steps) {
            val weight = if (i % 2 == 0) 2.0 else 4.0
            sum += weight * f(a + i * h)
        }
        return sum * h / 3.0
    }

    fun computeStats(values: List<Double>): StatsResult? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val n = sorted.size
        val sum = sorted.sum()
        val mean = sum / n
        val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
        val variance = sorted.sumOf { (it - mean) * (it - mean) } / n
        return StatsResult(n, sum, mean, median, variance, sqrt(variance), sorted.first(), sorted.last())
    }
}

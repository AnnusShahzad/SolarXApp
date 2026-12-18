package io.github.annusshahzad.solarx.data

/** Result of evaluating one register formula from `inverter_types.json`. */
sealed interface FormulaValue {
    data class NumberValue(val value: Double) : FormulaValue
    data class BitsValue(val bits: IntArray) : FormulaValue {
        override fun equals(other: Any?): Boolean = other is BitsValue && bits.contentEquals(other.bits)
        override fun hashCode(): Int = bits.contentHashCode()
    }
    data class TextValue(val text: String) : FormulaValue
}

/**
 * Evaluates register parser formulas from `inverter_types.json` against a 16-bit register array.
 *
 * Supported grammar (covers all 56 legacy inverter types):
 * - Helpers: `bit16(signed, x)`, `bit32(signed, low, high)`, `bit8low(signed, x)`,
 *   `bit8high(signed, x)`, `hextobtye(x)`
 * - Register access: `e[index]` (out-of-bounds reads safely return 0)
 * - Operators: unary `-`, `*`, `+`, `-`, `==`, `||`, ternary `cond ? a : b`, indexing `[i]`
 * - Literals: numeric literals (including leading `.` like `.1`), double-quoted strings like `"-"`
 */
object RegisterFormulaEvaluator {

    fun evaluate(formula: String, registers: IntArray): FormulaValue {
        val parser = Parser(formula.trim(), registers)
        val result = parser.parseExpression()
        parser.skipWhitespace()
        require(parser.isAtEnd) { "Unexpected trailing token at pos ${parser.pos} in '$formula'" }
        return result
    }

    fun evaluateDouble(formula: String, registers: IntArray, default: Double = 0.0): Double =
        when (val v = evaluate(formula, registers)) {
            is FormulaValue.NumberValue -> if (v.value.isFinite()) v.value else default
            else -> default
        }

    /** `signed == 1` -> unsigned 0..65535; `signed == 0` -> signed -32768..32767. */
    fun bit16(unsignedFlag: Int, raw: Int): Long {
        val masked = raw and 0xFFFF
        return if (unsignedFlag == 1) {
            masked.toLong()
        } else {
            if (masked >= 32_768) (masked - 65_536).toLong() else masked.toLong()
        }
    }

    /**
     * Combines two 16-bit registers: `low + 65536 * high`.
     * `unsignedFlag == 0` signs on the high word (`high >= 32768`).
     */
    fun bit32(unsignedFlag: Int, lowRaw: Int, highRaw: Int): Long {
        val low = (lowRaw and 0xFFFF).toLong()
        val high = (highRaw and 0xFFFF).toLong()
        val unsigned = low + high * 65_536L
        return if (unsignedFlag == 1) {
            unsigned
        } else {
            if (high >= 32_768L) unsigned - 4_294_967_296L else unsigned
        }
    }

    /** Low 8 bits of a 16-bit register; `unsignedFlag == 0` treats bit 7 as sign. */
    fun bit8low(unsignedFlag: Int, raw: Int): Long {
        val low = raw and 0xFF
        return if (unsignedFlag == 1) {
            low.toLong()
        } else {
            if (low >= 128) (low - 256).toLong() else low.toLong()
        }
    }

    /** High 8 bits of a 16-bit register; `unsignedFlag == 0` treats bit 7 as sign. */
    fun bit8high(unsignedFlag: Int, raw: Int): Long {
        val high = (raw ushr 8) and 0xFF
        return if (unsignedFlag == 1) {
            high.toLong()
        } else {
            if (high >= 128) (high - 256).toLong() else high.toLong()
        }
    }

    /** 16-bit binary representation reversed to a least-significant-bit-first array of 0/1. */
    fun hextobtye(raw: Int): IntArray {
        val masked = raw and 0xFFFF
        return IntArray(16) { bit -> (masked ushr bit) and 1 }
    }

    private class Parser(private val src: String, private val regs: IntArray) {
        var pos: Int = 0
            private set

        val isAtEnd: Boolean get() = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseExpression(): FormulaValue = parseTernary()

        private fun parseTernary(): FormulaValue {
            val cond = parseLogicalOr()
            skipWhitespace()
            if (match('?')) {
                val thenVal = parseExpression()
                skipWhitespace()
                expect(':')
                val elseVal = parseExpression()
                return if (isTruthy(cond)) thenVal else elseVal
            }
            return cond
        }

        private fun parseLogicalOr(): FormulaValue {
            var left = parseEquality()
            while (true) {
                skipWhitespace()
                if (matchStr("||")) {
                    val right = parseEquality()
                    left = if (isTruthy(left)) left else right
                } else {
                    return left
                }
            }
        }

        private fun parseEquality(): FormulaValue {
            var left = parseAdditive()
            while (true) {
                skipWhitespace()
                if (matchStr("==")) {
                    val right = parseAdditive()
                    val equal = when {
                        left is FormulaValue.NumberValue && right is FormulaValue.NumberValue ->
                            left.value == right.value
                        left is FormulaValue.TextValue && right is FormulaValue.TextValue ->
                            left.text == right.text
                        else -> false
                    }
                    left = FormulaValue.NumberValue(if (equal) 1.0 else 0.0)
                } else {
                    return left
                }
            }
        }

        private fun parseAdditive(): FormulaValue {
            var left = parseMultiplicative()
            while (true) {
                skipWhitespace()
                when {
                    match('+') -> {
                        val right = parseMultiplicative()
                        left = FormulaValue.NumberValue(asNumber(left) + asNumber(right))
                    }
                    match('-') -> {
                        val right = parseMultiplicative()
                        left = FormulaValue.NumberValue(asNumber(left) - asNumber(right))
                    }
                    else -> return left
                }
            }
        }

        private fun parseMultiplicative(): FormulaValue {
            var left = parseUnary()
            while (true) {
                skipWhitespace()
                if (match('*')) {
                    val right = parseUnary()
                    left = FormulaValue.NumberValue(asNumber(left) * asNumber(right))
                } else {
                    return left
                }
            }
        }

        private fun parseUnary(): FormulaValue {
            skipWhitespace()
            if (match('-')) {
                return FormulaValue.NumberValue(-asNumber(parseUnary()))
            }
            return parsePostfix()
        }

        private fun parsePostfix(): FormulaValue {
            var value = parsePrimary()
            while (true) {
                skipWhitespace()
                if (match('[')) {
                    val index = asNumber(parseExpression()).toInt()
                    skipWhitespace()
                    expect(']')
                    value = when (value) {
                        is FormulaValue.BitsValue -> {
                            val bit = if (index in value.bits.indices) value.bits[index] else 0
                            FormulaValue.NumberValue(bit.toDouble())
                        }
                        else -> FormulaValue.NumberValue(0.0)
                    }
                } else {
                    return value
                }
            }
        }

        private fun parsePrimary(): FormulaValue {
            skipWhitespace()
            require(!isAtEnd) { "Unexpected end of formula '$src'" }
            val ch = src[pos]
            return when {
                ch == '(' -> {
                    pos++
                    val inner = parseExpression()
                    skipWhitespace()
                    expect(')')
                    inner
                }
                ch == '"' -> parseStringLiteral()
                ch.isDigit() || ch == '.' -> parseNumberLiteral()
                ch.isLetter() || ch == '_' -> parseIdentifierOrCall()
                else -> throw IllegalArgumentException("Unexpected character '$ch' at pos $pos in '$src'")
            }
        }

        private fun parseStringLiteral(): FormulaValue {
            expect('"')
            val start = pos
            while (pos < src.length && src[pos] != '"') pos++
            val text = src.substring(start, pos)
            expect('"')
            return FormulaValue.TextValue(text)
        }

        private fun parseNumberLiteral(): FormulaValue {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            val token = src.substring(start, pos)
            return FormulaValue.NumberValue(token.toDouble())
        }

        private fun parseIdentifierOrCall(): FormulaValue {
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
            val name = src.substring(start, pos)
            skipWhitespace()

            if (name == "e" && match('[')) {
                val index = asNumber(parseExpression()).toInt()
                skipWhitespace()
                expect(']')
                val raw = if (index in regs.indices) regs[index] else 0
                return FormulaValue.NumberValue(raw.toDouble())
            }

            if (match('(')) {
                val args = mutableListOf<FormulaValue>()
                skipWhitespace()
                if (!match(')')) {
                    while (true) {
                        args += parseExpression()
                        skipWhitespace()
                        if (match(',')) continue
                        expect(')')
                        break
                    }
                }
                return invokeFunction(name, args)
            }

            throw IllegalArgumentException("Unknown identifier '$name' in '$src'")
        }

        private fun invokeFunction(name: String, args: List<FormulaValue>): FormulaValue = when (name) {
            "bit16" -> {
                require(args.size == 2) { "bit16 requires 2 arguments" }
                FormulaValue.NumberValue(bit16(asNumber(args[0]).toInt(), asNumber(args[1]).toInt()).toDouble())
            }
            "bit32" -> {
                require(args.size == 3) { "bit32 requires 3 arguments" }
                FormulaValue.NumberValue(
                    bit32(asNumber(args[0]).toInt(), asNumber(args[1]).toInt(), asNumber(args[2]).toInt()).toDouble()
                )
            }
            "bit8low" -> {
                require(args.size == 2) { "bit8low requires 2 arguments" }
                FormulaValue.NumberValue(bit8low(asNumber(args[0]).toInt(), asNumber(args[1]).toInt()).toDouble())
            }
            "bit8high" -> {
                require(args.size == 2) { "bit8high requires 2 arguments" }
                FormulaValue.NumberValue(bit8high(asNumber(args[0]).toInt(), asNumber(args[1]).toInt()).toDouble())
            }
            "hextobtye" -> {
                require(args.size == 1) { "hextobtye requires 1 argument" }
                FormulaValue.BitsValue(hextobtye(asNumber(args[0]).toInt()))
            }
            else -> throw IllegalArgumentException("Unknown helper '$name' in '$src'")
        }

        private fun isTruthy(v: FormulaValue): Boolean = when (v) {
            is FormulaValue.NumberValue -> v.value.isFinite() && v.value != 0.0
            is FormulaValue.BitsValue -> v.bits.isNotEmpty()
            is FormulaValue.TextValue -> v.text.isNotEmpty()
        }

        private fun asNumber(v: FormulaValue): Double = when (v) {
            is FormulaValue.NumberValue -> v.value
            else -> 0.0
        }

        private fun match(expected: Char): Boolean {
            if (pos < src.length && src[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        private fun matchStr(expected: String): Boolean {
            if (src.startsWith(expected, pos)) {
                pos += expected.length
                return true
            }
            return false
        }

        private fun expect(expected: Char) {
            require(pos < src.length && src[pos] == expected) {
                "Expected '$expected' at pos $pos in '$src'"
            }
            pos++
        }
    }
}

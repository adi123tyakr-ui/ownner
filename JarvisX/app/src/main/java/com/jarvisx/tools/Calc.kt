package com.jarvisx.tools

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Safe offline calculator: a tiny recursive-descent parser (no eval, no code execution). */
object Calc {
    class CalcError(msg: String) : IllegalArgumentException(msg)

    /** Turns spoken maths ("25 times 4", "15 percent of 200", "square root of 81") into an expression. */
    fun normalise(spoken: String): String {
        var s = spoken.lowercase().trim().trimEnd('?', '.', '=')
        s = s.replace(Regex("(\\d),(\\d{3})"), "$1$2")
        s = Regex("(?:square root|sqrt) of ([\\d.]+)").replace(s) { "sqrt(${it.groupValues[1]})" }
        s = Regex("([\\d.]+) ?(?:%|percent) of ([\\d.]+)").replace(s) { "(${it.groupValues[1]}/100*${it.groupValues[2]})" }
        s = Regex("([\\d.]+) squared").replace(s) { "(${it.groupValues[1]}^2)" }
        s = Regex("([\\d.]+) cubed").replace(s) { "(${it.groupValues[1]}^3)" }
        listOf("multiplied by" to "*", "divided by" to "/", "to the power of" to "^", "power" to "^", "times" to "*", "into" to "*", "x" to "*", "×" to "*", "÷" to "/",
            "plus" to "+", "minus" to "-", "over" to "/").forEach { (w, op) -> s = s.replace(Regex("(?<=[\\d) ])$w(?=[ (\\d])"), op) }
        return s.replace(" ", "")
    }

    fun eval(expr: String): BigDecimal {
        if (expr.length > 100) throw CalcError("Expression too long")
        if (!Regex("^[0-9+\\-*/^().sqrt]+$").matches(expr)) throw CalcError("Only numbers and + - * / ^ ( ) sqrt are allowed")
        val p = P(expr); val v = p.expr()
        if (p.i != expr.length) throw CalcError("Could not understand \"${expr.substring(p.i)}\"")
        return v
    }

    fun format(v: BigDecimal): String = v.round(MathContext(12)).stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    private class P(val s: String) {
        var i = 0
        private val mc = MathContext(20, RoundingMode.HALF_EVEN)
        fun expr(): BigDecimal { var v = term(); while (i < s.length && s[i] in "+-") { val o = s[i++]; val r = term(); v = if (o == '+') v.add(r, mc) else v.subtract(r, mc) }; return v }
        fun term(): BigDecimal { var v = pow(); while (i < s.length && s[i] in "*/") { val o = s[i++]; val r = pow()
            v = if (o == '*') v.multiply(r, mc) else { if (r.signum() == 0) throw CalcError("Cannot divide by zero"); v.divide(r, mc) } }; return v }
        fun pow(): BigDecimal { val b = unary(); if (i < s.length && s[i] == '^') { i++; val e = pow()
            if (e.stripTrailingZeros().scale() > 0 || e.abs() > BigDecimal(999)) throw CalcError("Powers must be whole numbers up to 999")
            val n = e.toInt(); return if (n >= 0) b.pow(n, mc) else { if (b.signum() == 0) throw CalcError("Cannot divide by zero"); BigDecimal.ONE.divide(b.pow(-n, mc), mc) } }; return b }
        fun unary(): BigDecimal = if (i < s.length && s[i] == '-') { i++; unary().negate() } else if (i < s.length && s[i] == '+') { i++; unary() } else atom()
        /** Newton's method (BigDecimal.sqrt needs Android 13+). */
        fun sqrt(v: BigDecimal): BigDecimal {
            if (v.signum() == 0) return BigDecimal.ZERO
            var x = BigDecimal(Math.sqrt(v.toDouble()))
            val two = BigDecimal(2)
            repeat(6) { x = x.add(v.divide(x, mc), mc).divide(two, mc) }
            return x
        }
        fun atom(): BigDecimal {
            if (s.startsWith("sqrt(", i)) { i += 4; val v = atom(); if (v.signum() < 0) throw CalcError("No square root of a negative number"); return sqrt(v) }
            if (i < s.length && s[i] == '(') { i++; val v = expr(); if (i >= s.length || s[i] != ')') throw CalcError("Missing )"); i++; return v }
            val st = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw CalcError("Expected a number")
            return s.substring(st, i).toBigDecimalOrNull() ?: throw CalcError("Bad number")
        }
    }
}

/** Offline unit conversion for everyday units. */
object Units {
    private data class U(val kind: String, val factor: Double)
    private val units: Map<String, U> = buildMap {
        fun add(kind: String, f: Double, vararg names: String) = names.forEach { put(it, U(kind, f)) }
        add("length", 1.0, "m", "meter", "meters", "metre", "metres"); add("length", 1000.0, "km", "kilometer", "kilometers", "kilometre", "kilometres")
        add("length", 0.01, "cm", "centimeter", "centimeters"); add("length", 0.001, "mm", "millimeter", "millimeters")
        add("length", 1609.344, "mile", "miles", "mi"); add("length", 0.3048, "ft", "foot", "feet"); add("length", 0.0254, "inch", "inches", "in"); add("length", 0.9144, "yard", "yards", "yd")
        add("mass", 1.0, "kg", "kilogram", "kilograms", "kilo", "kilos"); add("mass", 0.001, "g", "gram", "grams"); add("mass", 0.45359237, "lb", "lbs", "pound", "pounds")
        add("mass", 0.028349523125, "oz", "ounce", "ounces"); add("mass", 1000.0, "tonne", "tonnes", "ton", "tons")
        add("volume", 1.0, "l", "liter", "liters", "litre", "litres"); add("volume", 0.001, "ml", "milliliter", "milliliters", "millilitre", "millilitres")
        add("volume", 3.785411784, "gallon", "gallons"); add("volume", 0.2365882365, "cup", "cups")
        add("speed", 1.0, "kmph", "km/h", "kph"); add("speed", 1.609344, "mph"); add("speed", 3.6, "m/s")
        add("data", 1.0, "mb", "megabyte", "megabytes"); add("data", 1024.0, "gb", "gigabyte", "gigabytes"); add("data", 1.0 / 1024, "kb", "kilobyte", "kilobytes"); add("data", 1024.0 * 1024, "tb", "terabyte", "terabytes")
        add("time", 1.0, "second", "seconds", "sec", "secs"); add("time", 60.0, "minute", "minutes", "min", "mins"); add("time", 3600.0, "hour", "hours", "hr", "hrs"); add("time", 86400.0, "day", "days"); add("time", 604800.0, "week", "weeks")
    }
    private val temps = mapOf("c" to "C", "celsius" to "C", "°c" to "C", "f" to "F", "fahrenheit" to "F", "°f" to "F", "k" to "K", "kelvin" to "K")

    fun knows(u: String) = u.lowercase().trim().let { it in units || it in temps }

    fun convert(value: Double, from: String, to: String): String {
        val f = from.lowercase().trim(); val t = to.lowercase().trim()
        val tf = temps[f]; val tt = temps[t]
        if (tf != null && tt != null) {
            val c = when (tf) { "C" -> value; "F" -> (value - 32) * 5 / 9; else -> value - 273.15 }
            val r = when (tt) { "C" -> c; "F" -> c * 9 / 5 + 32; else -> c + 273.15 }
            return "${fmt(value)} °$tf = ${fmt(r)} °$tt"
        }
        val a = units[f] ?: throw Calc.CalcError("Unknown unit \"$from\"")
        val b = units[t] ?: throw Calc.CalcError("Unknown unit \"$to\"")
        if (a.kind != b.kind) throw Calc.CalcError("Cannot convert ${a.kind} to ${b.kind}")
        return "${fmt(value)} $from = ${fmt(value * a.factor / b.factor)} $to"
    }
    private fun fmt(d: Double) = Calc.format(BigDecimal(d).round(MathContext(8)))
}

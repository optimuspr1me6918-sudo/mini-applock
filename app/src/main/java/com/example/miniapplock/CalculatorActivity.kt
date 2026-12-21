package com.example.miniapplock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

class CalculatorActivity : Activity() {

    private lateinit var display: TextView
    private val expression = StringBuilder("0")
    private var justEvaluated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_calculator)

        display = findViewById(R.id.calc_display)

        bindDigit(R.id.calc_0, "0")
        bindDigit(R.id.calc_1, "1")
        bindDigit(R.id.calc_2, "2")
        bindDigit(R.id.calc_3, "3")
        bindDigit(R.id.calc_4, "4")
        bindDigit(R.id.calc_5, "5")
        bindDigit(R.id.calc_6, "6")
        bindDigit(R.id.calc_7, "7")
        bindDigit(R.id.calc_8, "8")
        bindDigit(R.id.calc_9, "9")
        findViewById<Button>(R.id.calc_dot).setOnClickListener { appendDot() }

        bindOperator(R.id.calc_plus, getString(R.string.calc_plus))
        bindOperator(R.id.calc_minus, getString(R.string.calc_minus))
        bindOperator(R.id.calc_multiply, getString(R.string.calc_multiply))
        bindOperator(R.id.calc_divide, getString(R.string.calc_divide))

        findViewById<Button>(R.id.calc_equals).setOnClickListener { calculate() }
        findViewById<Button>(R.id.calc_clear).setOnClickListener {
            expression.clear().append("0")
            justEvaluated = false
            render()
        }
        findViewById<Button>(R.id.calc_backspace).setOnClickListener {
            if (justEvaluated) justEvaluated = false
            if (expression.isNotEmpty()) {
                expression.deleteCharAt(expression.length - 1)
                if (expression.isEmpty()) expression.append("0")
                render()
            }
        }

        // Long press on "+" is the hidden entry point to MiniAppLock settings.
        findViewById<Button>(R.id.calc_plus).setOnLongClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            true
        }

        render()
    }

    private fun bindDigit(id: Int, value: String) {
        findViewById<Button>(id).setOnClickListener { appendDigit(value) }
    }

    private fun bindOperator(id: Int, value: String) {
        findViewById<Button>(id).setOnClickListener { appendOperator(value) }
    }

    private fun appendDigit(value: String) {
        if (justEvaluated) {
            expression.clear()
            justEvaluated = false
        }
        if (expression.toString() == "0") expression.clear()
        expression.append(value)
        render()
    }

    private fun appendDot() {
        if (justEvaluated) {
            expression.clear()
            justEvaluated = false
        }
        val current = expression.toString()
        val lastNumber = current.takeLastWhile { it != '+' && it != '-' && it != '−' && it != '×' && it != '÷' }
        if (lastNumber.contains('.')) return
        if (current == "0") expression.clear()
        expression.append('.')
        render()
    }

    private fun appendOperator(value: String) {
        if (justEvaluated) justEvaluated = false
        val current = expression.toString()
        if (current.isEmpty() || current == getString(R.string.calc_error)) {
            expression.clear().append("0")
        }
        val last = expression.lastOrNull()
        if (last == '+' || last == '-' || last == '−' || last == '×' || last == '÷') {
            expression.deleteCharAt(expression.length - 1)
        }
        expression.append(value)
        render()
    }

    private fun calculate() {
        val result = evaluate(expression.toString())
        expression.clear()
        if (result == null) {
            expression.append(getString(R.string.calc_error))
        } else {
            expression.append(format(result))
        }
        justEvaluated = true
        render()
    }

    private fun render() {
        display.text = expression.toString()
    }

    private fun format(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return getString(R.string.calc_error)
        return if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            value.toString()
        }
    }

    private fun evaluate(input: String): Double? {
        val normalized = input.replace('×', '*').replace('÷', '/').replace('−', '-')
        val tokens = Regex("[0-9]+(?:\\.[0-9]+)?|[+\\-*/]")
            .findAll(normalized)
            .map { it.value }
            .toList()
        if (tokens.isEmpty()) return null
        var pos = 0

        fun parseFactor(): Double? {
            val token = tokens.getOrNull(pos++) ?: return null
            return when (token) {
                "+" -> parseFactor()
                "-" -> parseFactor()?.let { -it }
                else -> token.toDoubleOrNull()
            }
        }

        fun parseTerm(): Double? {
            var value = parseFactor() ?: return null
            while (pos < tokens.size && (tokens[pos] == "*" || tokens[pos] == "/")) {
                val op = tokens[pos++]
                val right = parseFactor() ?: return null
                if (op == "/") {
                    if (right == 0.0) return null
                    value /= right
                } else {
                    value *= right
                }
            }
            return value
        }

        fun parseSum(): Double? {
            var value = parseTerm() ?: return null
            while (pos < tokens.size && (tokens[pos] == "+" || tokens[pos] == "-")) {
                val op = tokens[pos++]
                val right = parseTerm() ?: return null
                value = if (op == "+") value + right else value - right
            }
            return value
        }

        val result = parseSum() ?: return null
        if (pos != tokens.size) return null
        return result
    }
}

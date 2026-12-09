/**
 * MiniJson —— 极简 JSON 解析（只覆盖审计报告需要的子集）
 *
 * 开发者：wxr
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 【为什么不引第三方库】
 * IntelliJ 平台对插件可见的库随版本变化，Gson 曾在某些版本被内部化。
 * 审计报告的 JSON 结构是固定的，自己解析 60 行就能覆盖，
 * 换来的是「任何版本都能编译、不会因平台升级挂掉」。
 *
 * 支持：对象、数组、字符串（含转义）、数字、true/false/null。
 */
package com.wxr.claudechan

object MiniJson {

    fun parse(text: String): Any? {
        val p = P(text)
        p.ws()
        val v = p.value()
        p.ws()
        return v
    }

    @Suppress("UNCHECKED_CAST")
    fun obj(v: Any?): Map<String, Any?> = v as? Map<String, Any?> ?: emptyMap()

    @Suppress("UNCHECKED_CAST")
    fun arr(v: Any?): List<Any?> = v as? List<Any?> ?: emptyList()

    fun str(v: Any?): String = when (v) {
        null -> ""
        is String -> v
        is Double -> if (v == Math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()
        else -> v.toString()
    }

    fun int(v: Any?): Int = when (v) {
        is Double -> v.toInt()
        is String -> v.toDoubleOrNull()?.toInt() ?: 0
        else -> 0
    }

    private class P(val s: String) {
        var i = 0

        fun ws() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            ws()
            if (i >= s.length) return null
            return when (s[i]) {
                '{' -> objValue()
                '[' -> arrValue()
                '"' -> strValue()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> numValue()
            }
        }

        fun expect(word: String) {
            require(s.startsWith(word, i)) { "JSON 解析失败：期望 $word，位置 $i" }
            i += word.length
        }

        fun objValue(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++ // {
            ws()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (i < s.length) {
                ws()
                val k = strValue()
                ws()
                require(i < s.length && s[i] == ':') { "JSON 解析失败：缺少冒号，位置 $i" }
                i++
                out[k] = value()
                ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                if (i < s.length && s[i] == '}') { i++; break }
                break
            }
            return out
        }

        fun arrValue(): List<Any?> {
            val out = ArrayList<Any?>()
            i++ // [
            ws()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (i < s.length) {
                out.add(value())
                ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                if (i < s.length && s[i] == ']') { i++; break }
                break
            }
            return out
        }

        fun strValue(): String {
            ws()
            require(i < s.length && s[i] == '"') { "JSON 解析失败：期望字符串，位置 $i" }
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i]
                when {
                    c == '"' -> { i++; return sb.toString() }
                    c == '\\' -> {
                        i++
                        if (i >= s.length) break
                        when (s[i]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = s.substring(i + 1, minOf(i + 5, s.length))
                                sb.append(hex.toInt(16).toChar())
                                i += 4
                            }
                            else -> sb.append(s[i])
                        }
                        i++
                    }
                    else -> { sb.append(c); i++ }
                }
            }
            return sb.toString()
        }

        fun numValue(): Double {
            val start = i
            if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' ||
                        s[i] == '-' || s[i] == '+')) i++
            return s.substring(start, i).toDoubleOrNull() ?: 0.0
        }
    }
}

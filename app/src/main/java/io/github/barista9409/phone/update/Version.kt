package io.github.barista9409.phone.update

/** "v1.2.3" や "1.2.3" を比べる（単体テストあり） */
object Version {
    fun parse(s: String): List<Int>? {
        val parts = s.trim().removePrefix("v").removePrefix("V").split(".")
        if (parts.size != 3) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    /** a が b より新しければ正 */
    fun compare(a: String, b: String): Int {
        val x = parse(a) ?: return -1
        val y = parse(b) ?: return 1
        for (i in 0..2) if (x[i] != y[i]) return x[i].compareTo(y[i])
        return 0
    }
}

package com.md.juniversalcopy.ocr

/** Pure helpers, unit-tested on the JVM. */
object TextCleaner {
    /** Trims blank lines at the edges and collapses 3+ blank lines into one. */
    fun clean(raw: String): String =
        raw.replace("\r\n", "\n")
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    /** Merges OCR results from several engines, dropping repeated lines. */
    fun merge(results: List<String>): String {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (result in results) {
            for (line in clean(result).lines()) {
                val key = line.trim().lowercase()
                if (key.isEmpty()) {
                    if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                } else if (seen.add(key)) {
                    out.add(line)
                }
            }
        }
        return clean(out.joinToString("\n"))
    }
}

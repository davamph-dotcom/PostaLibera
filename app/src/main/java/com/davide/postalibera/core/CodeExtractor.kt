package com.davide.postalibera.core

/**
 * Estrazione rapida di codici/stringhe brevi dal testo di un'email:
 * numeri di 4-8 cifre, gruppi tipo 123-456 / 123 456 e stringhe
 * alfanumeriche brevi con lettere+cifre. I candidati vicini a parole come
 * "codice", "verifica", "OTP" salgono in cima. Funzione pura, testata.
 */
object CodeExtractor {
    private val keywords = listOf(
        "codice", "verifica", "otp", "pin", "conferma", "accesso",
        "code", "verification", "passcode", "one-time", "security",
    )
    private val grouped = Regex("""\b\d{3}[- ]\d{3}\b""")
    private val digits = Regex("""\b\d{4,8}\b""")
    private val alnum = Regex("""\b(?=[A-Za-z0-9]*\d)(?=[A-Za-z0-9]*[A-Za-z])[A-Za-z0-9]{6,10}\b""")

    fun extract(text: String, max: Int = 8): List<String> {
        if (text.isBlank()) return emptyList()
        val scored = LinkedHashMap<String, Int>()
        fun consider(value: String, index: Int, base: Int) {
            val clean = value.trim()
            if (clean.length < 4) return
            // scarta anni isolati e sequenze banali
            if (clean.matches(Regex("""(19|20)\d{2}"""))) return
            if (clean.all { it == clean[0] }) return
            val window = text.substring(
                maxOf(0, index - 60), minOf(text.length, index + clean.length + 30),
            ).lowercase()
            var score = base
            if (keywords.any { window.contains(it) }) score += 50
            if (clean.length in 5..6) score += 5
            val prev = scored[clean] ?: Int.MIN_VALUE
            if (score > prev) scored[clean] = score
        }
        grouped.findAll(text).forEach { consider(it.value.replace(" ", "-"), it.range.first, 30) }
        digits.findAll(text).forEach { consider(it.value, it.range.first, 20) }
        alnum.findAll(text).forEach { m ->
            // evita parole comuni con una cifra attaccata e URL/id lunghi
            if (m.value.count { it.isDigit() } >= 2) consider(m.value, m.range.first, 10)
        }
        return scored.entries.sortedByDescending { it.value }.map { it.key }.take(max)
    }

    /** Testo semplice da HTML per l'estrazione (niente parser pesanti). */
    fun htmlToText(html: String): String = html
        .replace(Regex("""(?is)<script.*?</script>|<style.*?</style>"""), " ")
        .replace(Regex("""(?i)<br\s*/?>|</p>|</div>|</tr>|</li>"""), "\n")
        .replace(Regex("""<[^>]+>"""), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace(Regex("""[ \t]{2,}"""), " ")
        .trim()
}

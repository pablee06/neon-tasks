package de.neontasks.ai

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Request-scoped privacy filter. Original values and the reverse map exist only in memory
 * for one analysis and are never persisted by this class.
 */
class LocalPseudonymizer(
    private val enabled: Boolean = true,
    knownPrivateValues: List<Pair<String, String>> = emptyList()
) {
    private val originalToToken = linkedMapOf<String, String>()
    private val tokenToOriginal = linkedMapOf<String, String>()
    private val counters = mutableMapOf<String, Int>()

    init {
        knownPrivateValues
            .filter { it.first.isNotBlank() }
            .sortedByDescending { it.first.length }
            .forEach { (value, type) -> tokenFor(value, type) }
    }

    fun anonymize(input: String): String {
        if (!enabled || input.isBlank()) return input
        var result = input

        // Exact identities supplied by Android or configured by the user (highest priority).
        originalToToken.keys.sortedByDescending { it.length }.forEach { original ->
            result = result.replace(original, originalToToken.getValue(original), ignoreCase = true)
        }

        result = replaceMatches(result, EMAIL, "EMAIL")
        result = replaceMatches(result, IBAN, "IBAN")
        result = replaceMatches(result, PHONE, "TELEFON")
        result = replaceMatches(result, STREET_ADDRESS, "ADRESSE")
        result = replaceMatches(result, POSTAL_CITY, "ORT")
        result = replaceMatches(result, LONG_NUMBER, "NUMMER")

        // Names are hard to identify perfectly without sending the text to another service.
        // Catch common greetings and two-part proper names conservatively on-device.
        result = GREETING_NAME.replace(result) { match ->
            val name = match.groups[1]?.value ?: return@replace match.value
            match.value.replace(name, tokenFor(name, "PERSON"))
        }
        result = FULL_NAME.replace(result) { match ->
            val value = match.value
            if (value.lowercase(Locale.GERMAN) in COMMON_CAPITALIZED_PHRASES) value
            else tokenFor(value, "PERSON")
        }
        return result
    }

    fun restore(input: String): String {
        if (!enabled || input.isBlank()) return input
        var result = input
        tokenToOriginal.forEach { (token, original) -> result = result.replace(token, original, ignoreCase = true) }
        return result
    }

    fun restoreJson(json: JSONObject): JSONObject {
        if (!enabled) return json
        val keys = json.keys().asSequence().toList()
        keys.forEach { key ->
            when (val value = json.opt(key)) {
                is String -> json.put(key, restore(value))
                is JSONObject -> json.put(key, restoreJson(value))
                is JSONArray -> json.put(key, restoreJsonArray(value))
            }
        }
        return json
    }

    private fun restoreJsonArray(array: JSONArray): JSONArray {
        for (i in 0 until array.length()) {
            when (val value = array.opt(i)) {
                is String -> array.put(i, restore(value))
                is JSONObject -> array.put(i, restoreJson(value))
                is JSONArray -> array.put(i, restoreJsonArray(value))
            }
        }
        return array
    }

    private fun replaceMatches(input: String, regex: Regex, type: String): String =
        regex.replace(input) { match -> tokenFor(match.value, type) }

    private fun tokenFor(value: String, type: String): String {
        val key = value.lowercase(Locale.ROOT)
        originalToToken[key]?.let { return it }
        val next = (counters[type] ?: 0) + 1
        counters[type] = next
        val token = "[$type$next]"
        originalToToken[key] = token
        tokenToOriginal[token] = value
        return token
    }

    companion object {
        private val EMAIL = Regex("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b")
        private val IBAN = Regex("(?i)\\b[A-Z]{2}\\d{2}(?:[ -]?[A-Z0-9]){11,30}\\b")
        private val PHONE = Regex("(?<![A-Za-z0-9])(?:\\+49|0049|0)(?:[\\s()./-]*\\d){7,14}(?!\\d)")
        private val STREET_ADDRESS = Regex("(?i)\\b[\\p{L}.-]+(?:straße|strasse|str\\.|weg|allee|platz|gasse)\\s+\\d+[a-zA-Z]?\\b")
        private val POSTAL_CITY = Regex("\\b\\d{5}\\s+[A-ZÄÖÜ][\\p{L}-]{2,}\\b")
        private val LONG_NUMBER = Regex("(?<!\\d)\\d{8,20}(?!\\d)")
        private val GREETING_NAME = Regex("(?i)\\b(?:hallo|hi|hey|lieber|liebe|herr|frau|herrn|an)\\s+([A-ZÄÖÜ][\\p{L}'-]{1,}(?:\\s+[A-ZÄÖÜ][\\p{L}'-]{1,})?)")
        private val FULL_NAME = Regex("\\b[A-ZÄÖÜ][a-zäöüß]{2,}\\s+[A-ZÄÖÜ][a-zäöüß]{2,}\\b")
        private val COMMON_CAPITALIZED_PHRASES = setOf(
            "guten morgen", "guten tag", "guten abend", "viele grüße", "liebe grüße",
            "beste grüße", "mit freundlichen", "schönen tag", "schönen abend", "frohe weihnachten"
        )
    }
}

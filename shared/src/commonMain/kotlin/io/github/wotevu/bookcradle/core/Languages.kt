package io.github.wotevu.bookcradle.core

/** Two-letter codes, and the three-letter ones some books carry instead. */
private val LANGUAGES =
    mapOf(
        "ar" to "Arabic",
        "bg" to "Bulgarian",
        "bn" to "Bengali",
        "ca" to "Catalan",
        "cs" to "Czech",
        "da" to "Danish",
        "de" to "German",
        "el" to "Greek",
        "en" to "English",
        "es" to "Spanish",
        "et" to "Estonian",
        "fa" to "Persian",
        "fi" to "Finnish",
        "fr" to "French",
        "he" to "Hebrew",
        "hi" to "Hindi",
        "hr" to "Croatian",
        "hu" to "Hungarian",
        "id" to "Indonesian",
        "it" to "Italian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "la" to "Latin",
        "lt" to "Lithuanian",
        "lv" to "Latvian",
        "ms" to "Malay",
        "nl" to "Dutch",
        "no" to "Norwegian",
        "pl" to "Polish",
        "pt" to "Portuguese",
        "ro" to "Romanian",
        "ru" to "Russian",
        "sk" to "Slovak",
        "sl" to "Slovenian",
        "sr" to "Serbian",
        "sv" to "Swedish",
        "ta" to "Tamil",
        "th" to "Thai",
        "tl" to "Tagalog",
        "tr" to "Turkish",
        "uk" to "Ukrainian",
        "ur" to "Urdu",
        "vi" to "Vietnamese",
        "zh" to "Chinese",
    )

private val LONG =
    mapOf(
        "eng" to "en",
        "ger" to "de",
        "deu" to "de",
        "fre" to "fr",
        "fra" to "fr",
        "spa" to "es",
        "ita" to "it",
        "por" to "pt",
        "rus" to "ru",
        "jpn" to "ja",
        "kor" to "ko",
        "chi" to "zh",
        "zho" to "zh",
        "ara" to "ar",
        "urd" to "ur",
        "hin" to "hi",
        "dut" to "nl",
        "nld" to "nl",
        "pol" to "pl",
        "tur" to "tr",
        "swe" to "sv",
        "vie" to "vi",
        "ind" to "id",
    )

/** "English" for "en", "eng" or "en-US"; anything unknown stays as it is. */
fun languageName(code: String): String {
    val short = code.trim().lowercase().substringBefore('-').substringBefore('_')
    return LANGUAGES[LONG[short] ?: short] ?: languageOf(short) ?: code
}

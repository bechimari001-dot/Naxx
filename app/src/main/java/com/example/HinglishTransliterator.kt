package com.example

/**
 * Converts any Devanagari (Hindi) Unicode output from ASR / Live transcription
 * into natural Romanized Hinglish in real time, while leaving Latin/English text untouched.
 */
object HinglishTransliterator {

    private val independentVowels = mapOf(
        'अ' to "a",
        'आ' to "aa",
        'इ' to "i",
        'ई' to "ee",
        'उ' to "u",
        'ऊ' to "oo",
        'ऋ' to "ri",
        'ए' to "e",
        'ऐ' to "ai",
        'ओ' to "o",
        'औ' to "au",
        'ॲ' to "a",
        'ऑ' to "o"
    )

    private val matras = mapOf(
        'ा' to "a",
        'ि' to "i",
        'ी' to "i",
        'ु' to "u",
        'ू' to "oo",
        'ृ' to "ri",
        'े' to "e",
        'ै' to "ai",
        'ो' to "o",
        'ौ' to "au",
        'ॉ' to "o",
        'ॅ' to "e"
    )

    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        // Precomposed Nukta consonants
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y"
    )

    private val nuktaConsonants = mapOf(
        'क' to "q",
        'ख' to "kh",
        'ग' to "gh",
        'ज' to "z",
        'ड' to "r",
        'ढ' to "rh",
        'फ' to "f",
        'य' to "y"
    )

    private val digits = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
    )

    fun containsDevanagari(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u0900'..'\u097F') return true
        }
        return false
    }

    fun toHinglish(input: String): String {
        if (input.isEmpty() || !containsDevanagari(input)) return input

        val out = StringBuilder(input.length + 16)
        val n = input.length
        var i = 0

        while (i < n) {
            val ch = input[i]

            if (ch == '।') {
                out.append('.')
                i++
                continue
            }
            if (ch == '॥') {
                out.append('.')
                i++
                continue
            }

            digits[ch]?.let {
                out.append(it)
                i++
                continue
            }

            independentVowels[ch]?.let { vowel ->
                out.append(vowel)
                i++
                continue
            }

            val baseConsonant = consonants[ch]
            if (baseConsonant != null) {
                var roman = baseConsonant
                var nextIdx = i + 1

                // Handle combining Nukta (U+093C)
                if (nextIdx < n && input[nextIdx] == '़') {
                    roman = nuktaConsonants[ch] ?: roman
                    nextIdx++
                }

                out.append(roman)

                if (nextIdx < n) {
                    val next = input[nextIdx]
                    when {
                        next == '्' -> {
                            // Halant suppresses inherent 'a'
                            i = nextIdx + 1
                            continue
                        }
                        matras.containsKey(next) -> {
                            out.append(matras[next])
                            i = nextIdx + 1
                            continue
                        }
                        next == 'ं' || next == 'ँ' || next == 'ः' -> {
                            // Nasals/visarga at syllable boundary preserve short 'a' unless end-of-word nasalization
                            val afterNasal = nextIdx + 1
                            val isWordEnd = afterNasal >= n || !isDevanagariLetter(input[afterNasal])
                            if (!isWordEnd || roman == "h" || roman == "m") {
                                out.append('a')
                            }
                            out.append(if (next == 'ः') 'h' else 'n')
                            i = nextIdx + 1
                            continue
                        }
                        isDevanagariLetter(next) -> {
                            // Inherent schwa 'a' inside a multi-syllable word
                            out.append('a')
                        }
                    }
                }
                i = nextIdx
                continue
            }

            if (ch == 'ं' || ch == 'ँ') {
                out.append('n')
                i++
                continue
            }
            if (ch == 'ः') {
                out.append('h')
                i++
                continue
            }
            if (ch == '़' || ch == '्') {
                i++
                continue
            }

            matras[ch]?.let {
                out.append(it)
                i++
                continue
            }

            out.append(ch)
            i++
        }

        return out.toString()
    }

    private fun isDevanagariLetter(ch: Char): Boolean {
        return consonants.containsKey(ch) || independentVowels.containsKey(ch)
    }
}

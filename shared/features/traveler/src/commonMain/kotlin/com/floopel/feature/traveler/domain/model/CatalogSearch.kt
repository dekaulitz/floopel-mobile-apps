package com.floopel.feature.traveler.domain.model

/** Matches the API's Unicode-scalar minimum, rather than UTF-16 code-unit length. */
internal fun searchKeywordLength(value: String): Int {
    val keyword = value.trim()
    var count = 0
    var index = 0
    while (index < keyword.length) {
        val high = keyword[index] in '\uD800'..'\uDBFF'
        val paired = high && index + 1 < keyword.length && keyword[index + 1] in '\uDC00'..'\uDFFF'
        index += if (paired) 2 else 1
        count++
    }
    return count
}

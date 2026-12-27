package com.junkfood.seal.util

const val OPUS = 1
const val M4A = 2
const val FORMAT_COMPATIBILITY = 1
const val FORMAT_QUALITY = 2
const val HIGH = 1
const val MEDIUM = 2
const val LOW = 3

fun String?.toHttpsUrl(): String =
    this?.run { if (matches(Regex("^(http:).*"))) replaceFirst("http", "https") else this } ?: ""

fun connectWithDelimiter(vararg strings: String?, delimiter: String): String =
    strings
        .toList()
        .filter { !it.isNullOrBlank() }
        .joinToString(separator = delimiter) { it.toString() }

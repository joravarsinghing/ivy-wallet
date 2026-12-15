package com.ivy.base.file

/** Treat exported user text as text when a spreadsheet opens the CSV. */
fun spreadsheetSafeText(value: String): String {
    val first = value.firstOrNull()
    val contentFirst = value.firstOrNull { !it.isWhitespace() && it != '\uFEFF' }
    return if (first in listOf('\t', '\r', '\n') ||
        contentFirst in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠')) "'$value" else value
}

package io.github.romanvht.byedpi.utility

/** Returns false if the last option is missing its required argument. */
internal inline fun List<String>.forEachByeDpiOption(visit: (String, String?, Int) -> Unit): Boolean {
    val longFlags = setOf(
        "--daemon", "--no-domain", "--no-ipv6", "--no-udp", "--help", "--version",
        "--transparent", "--tfo", "--md5sig", "--wait-send", "--drop-sack",
    )
    var index = 0
    while (index < size) {
        val optionIndex = index
        val arg = this[index++]
        if (arg == "--") {
            visit(arg, null, optionIndex)
            break
        }
        if (arg.startsWith("--")) {
            val name = arg.substringBefore('=')
            if (longFlags.any { it.startsWith(name) }) {
                visit(name, null, optionIndex)
                continue
            }
            val value = if ('=' in arg) arg.substringAfter('=') else getOrNull(index++)
            visit(name, value, optionIndex)
            if (value == null) return false
        } else if (arg.startsWith("-")) {
            for (position in 1 until arg.length) {
                val key = arg[position]
                if (key in "DNXUhvEFSZY") {
                    visit("-$key", null, optionIndex)
                    continue
                }
                val value = arg.substring(position + 1).ifEmpty { getOrNull(index++) }
                visit("-$key", value, optionIndex)
                if (value == null) return false
                break
            }
        }
    }
    return true
}

// Based on https://gist.github.com/raymyers/8077031
fun shellSplit(string: CharSequence): List<String> {
    val tokens: MutableList<String> = ArrayList()
    var quoteChar = ' '
    var escaping = false
    var quoting = false
    var lastCloseQuoteIndex = Int.MIN_VALUE
    var current = StringBuilder()

    for (i in string.indices) {
        val c = string[i]

        if (escaping) {
            current.append(c)
            escaping = false
        } else if (c == '\\' && quoting) {
            if (i + 1 < string.length && string[i + 1] == quoteChar) {
                escaping = true
            } else {
                current.append(c)
            }
        } else if (quoting && c == quoteChar) {
            quoting = false
            lastCloseQuoteIndex = i
        } else if (!quoting && (c == '\'' || c == '"')) {
            quoting = true
            quoteChar = c
        } else if (!quoting && Character.isWhitespace(c)) {
            if (current.isNotEmpty() || lastCloseQuoteIndex == i - 1) {
                tokens.add(current.toString())
                current = StringBuilder()
            }
        } else {
            current.append(c)
        }
    }

    if (current.isNotEmpty() || lastCloseQuoteIndex == string.length - 1) {
        tokens.add(current.toString())
    }

    return tokens
}

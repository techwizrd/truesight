package com.truesight.truesight.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Bound nesting before constructing a JSON tree. Strings and escaped quotes are data. */
object PostJson {
    private const val maxDepth = 64
    const val maxBytes = 256_000

    internal fun parse(body: String): JsonElement {
        require(body.length <= maxBytes && body.encodeToByteArray().size <= maxBytes)
        var depth = 0
        var quoted = false
        var escaped = false
        for (c in body) {
            when {
                escaped -> escaped = false
                quoted && c == '\\' -> escaped = true
                c == '"' -> quoted = !quoted
                quoted -> continue
                c == '[' || c == '{' -> require(++depth <= maxDepth)
                c == ']' || c == '}' -> require(--depth >= 0)
            }
        }
        require(!quoted && depth == 0)
        return Json.parseToJsonElement(body)
    }
}

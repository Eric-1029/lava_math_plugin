// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.api.document.DocumentEnvelope
import com.lavacrafter.plugin.math.MathEditorDraft
import com.lavacrafter.plugin.math.MathProtocol
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class PluginMathDocument(val id: String, val expressionId: String,
    val pointId: String, val draft: MathEditorDraft) {
    fun encode(): ByteArray {
        val expression = JSONObject().put("id", expressionId).put("type", "expression").put("input", draft.expression).put("domain", "real")
        val point = JSONObject().put("id", pointId).put("type", "point")
            .put("x", draft.pointX).put("y", draft.pointY).put("approximate", true)
        val payload = JSONObject().put("format", "LMATH").put("version", 1)
            .put("objects", JSONArray().put(expression).put(point)).toString().toByteArray(Charsets.UTF_8)
        return DocumentEnvelope(MathProtocol.DOCUMENT_SCHEMA, id, payload).encode()
    }
    companion object {
        fun create(id: String) = PluginMathDocument(id, UUID.randomUUID().toString(), UUID.randomUUID().toString(),
            MathEditorDraft("sin(x)", 1.0, 1.0))
        fun decode(bytes: ByteArray): PluginMathDocument {
            val envelope = DocumentEnvelope.decode(bytes)
            require(envelope.schema == MathProtocol.DOCUMENT_SCHEMA) { "Unsupported math schema" }
            val json = JSONObject(envelope.payload.toString(Charsets.UTF_8))
            require(json.getString("format") == "LMATH" && json.get("version") == 1)
            require(json.keys().asSequence().toSet() == setOf("format", "version", "objects"))
            val objects = json.getJSONArray("objects")
            require(objects.length() == 2) { "Unsupported math objects" }
            val expression = objects.getJSONObject(0); val point = objects.getJSONObject(1)
            require(expression.getString("type") == "expression" && point.getString("type") == "point")
            require(expression.keys().asSequence().toSet() == setOf("id", "type", "input", "domain"))
            require(expression.getString("domain") == "real") { "Unsupported expression domain" }
            require(point.keys().asSequence().toSet() == setOf("id", "type", "x", "y", "approximate"))
            require(point.get("approximate") == true) { "Unsupported exact coordinate" }
            require(expression.get("input") is String && point.get("x") is Number && point.get("y") is Number)
            val expressionId = expression.getString("id"); val pointId = point.getString("id")
            DocumentEnvelope.requireUuid(expressionId); DocumentEnvelope.requireUuid(pointId)
            require(expressionId != pointId)
            return PluginMathDocument(envelope.documentId, expressionId, pointId,
                MathEditorDraft(expression.getString("input"), point.getDouble("x"), point.getDouble("y")))
        }
    }
}

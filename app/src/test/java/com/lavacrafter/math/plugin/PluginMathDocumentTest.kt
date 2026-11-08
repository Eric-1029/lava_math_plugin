package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.api.document.DocumentEnvelope
import com.lavacrafter.plugin.math.MathEditorDraft
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class PluginMathDocumentTest {
    @Test fun roundtripKeepsStableIdsRawExpressionAndApproximateCoordinates() {
        val original = PluginMathDocument.create(UUID.randomUUID().toString()).copy(
            draft = MathEditorDraft("1/3 + Unknown(x)", -1.25, 2.5))
        val restored = PluginMathDocument.decode(original.encode())
        assertEquals(original.id, restored.id)
        assertEquals(original.expressionId, restored.expressionId)
        assertEquals(original.pointId, restored.pointId)
        assertEquals(original.draft.expression, restored.draft.expression)
        assertEquals(-1.25, restored.draft.pointX, 0.0)
        val edited = restored.copy(draft = MathEditorDraft("sqrt(2)", 3.0, 4.0))
        assertEquals(original.expressionId, PluginMathDocument.decode(edited.encode()).expressionId)
    }

    @Test fun unsupportedContentIsRejectedRatherThanLostOnSave() {
        val original = DocumentEnvelope.decode(PluginMathDocument.create(UUID.randomUUID().toString()).encode())
        for (change in listOf<(JSONObject) -> Unit>(
            { it.put("version", 2) }, { it.put("version", 1.5) }, { it.put("version", "1") }, { it.put("unknown", 1) },
            { it.getJSONArray("objects").getJSONObject(0).put("type", "geometry") },
            { it.getJSONArray("objects").getJSONObject(0).put("domain", "complex") },
            { it.getJSONArray("objects").getJSONObject(1).put("approximate", false) },
            { it.getJSONArray("objects").getJSONObject(1).put("approximate", "true") },
            { it.getJSONArray("objects").getJSONObject(0).put("input", 123) },
            { it.getJSONArray("objects").getJSONObject(1).put("x", "1.0") },
            { it.getJSONArray("objects").getJSONObject(1).put("id", it.getJSONArray("objects").getJSONObject(0).getString("id")) },
        )) {
            val json = JSONObject(original.payload.toString(Charsets.UTF_8)).also(change)
            val bytes = DocumentEnvelope(original.schema, original.documentId, json.toString().toByteArray()).encode()
            assertThrows(IllegalArgumentException::class.java) { PluginMathDocument.decode(bytes) }
        }
    }
}

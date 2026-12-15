package us.snakepit.hylo.core.protocol

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6ProtocolSerializationTest {

    @Test
    fun `session search, bulk delete, and empty session payloads round-trip cleanly`() {
        val searchJson = """
            {
              "results": [
                {
                  "id": "sess-abc-tip",
                  "session_id": "sess-abc-tip",
                  "profile": "coder",
                  "is_default_profile": false,
                  "title": "Fix attachment upload",
                  "snippet": "...call file.attach before submit...",
                  "role": "assistant",
                  "source": "gui",
                  "model": "claude-sonnet",
                  "started_at": 1797300000.0,
                  "last_active": 1797300120.5,
                  "is_active": true,
                  "message_count": 14,
                  "archived": false
                }
              ]
            }
        """.trimIndent()
        val search = HyloJson.decodeFromString(SessionSearchResponse.serializer(), searchJson)
        assertEquals(1, search.results.size)
        assertEquals("sess-abc-tip", search.results.first().effectiveSessionId())
        assertEquals("coder", search.results.first().profile)
        assertEquals("...call file.attach before submit...", search.results.first().snippet)
        assertTrue(search.results.first().isActive)

        val bulkReq = BulkDeleteSessionsRequest(ids = listOf("s1", "s2"), profile = "default")
        val encodedReq = HyloJson.encodeToString(BulkDeleteSessionsRequest.serializer(), bulkReq)
        val decodedReq = HyloJson.decodeFromString(BulkDeleteSessionsRequest.serializer(), encodedReq)
        assertEquals(bulkReq, decodedReq)

        val bulkResp = HyloJson.decodeFromString(
            BulkDeleteSessionsResponse.serializer(),
            """{"ok": true, "deleted": 1, "skipped_active": ["s2"]}""",
        )
        assertTrue(bulkResp.ok)
        assertEquals(1, bulkResp.deleted)
        assertEquals(listOf("s2"), bulkResp.skippedActive)

        val emptyCount = HyloJson.decodeFromString(EmptySessionsCountResponse.serializer(), """{"count": 7}""")
        assertEquals(7, emptyCount.count)
    }

    @Test
    fun `chat file upload, file attach, and media payloads round-trip cleanly`() {
        val uploadResp = HyloJson.decodeFromString(
            ChatFileUploadResponse.serializer(),
            """
            {
              "ok": true,
              "path": "/home/u/.hermes/uploads/123_spec.pdf",
              "size": 4096,
              "staged_upload": {
                "path": "/home/u/.hermes/uploads/123_spec.pdf",
                "profile_home": "/home/u/.hermes",
                "token": "tok-1"
              }
            }
            """.trimIndent(),
        )
        assertTrue(uploadResp.ok)
        assertEquals(4096L, uploadResp.size)
        assertEquals("/home/u/.hermes/uploads/123_spec.pdf", uploadResp.path)

        val attachParams = FileAttachParams(
            sessionId = "sess-1",
            profile = "default",
            path = uploadResp.path,
            name = "spec.pdf",
            stagedUpload = buildJsonObject { put("token", JsonPrimitive("tok-1")) },
        )
        val encodedAttach = HyloJson.encodeToString(FileAttachParams.serializer(), attachParams)
        assertTrue(encodedAttach.contains("\"staged_upload\""))
        assertEquals(GatewayMethods.FILE_ATTACH, "file.attach")

        val attachResult = HyloJson.decodeFromString(
            FileAttachResult.serializer(),
            """
            {
              "attached": true,
              "name": "spec.pdf",
              "path": "/home/u/.hermes/attachments/spec.pdf",
              "ref_path": "/home/u/.hermes/attachments/spec.pdf",
              "ref_text": "@file:/home/u/.hermes/attachments/spec.pdf",
              "uploaded": true
            }
            """.trimIndent(),
        )
        assertTrue(attachResult.attached)
        assertEquals("@file:/home/u/.hermes/attachments/spec.pdf", attachResult.refText)

        val mediaResp = HyloJson.decodeFromString(
            GatewayMediaDataUrlResponse.serializer(),
            """{"data_url": "data:image/png;base64,iVBORw0KGgo="}""",
        )
        assertTrue(mediaResp.dataUrl.startsWith("data:image/png;base64,"))
    }

    @Test
    fun `approval high-risk helper matches smartDenied and high risk tiers`() {
        assertFalse(ApprovalRequestParams(command = "ls -la", risk = "low").isHighRiskApproval())
        assertFalse(ApprovalRequestParams(command = "git status").isHighRiskApproval())
        assertTrue(ApprovalRequestParams(command = "rm -rf /", risk = "HIGH").isHighRiskApproval())
        assertTrue(ApprovalRequestParams(command = "chmod 777", risk = "destructive").isHighRiskApproval())
        assertTrue(ApprovalRequestParams(command = "curl", smartDenied = true).isHighRiskApproval())
    }
}

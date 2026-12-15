package us.snakepit.hylo.core.protocol

import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave4RoutinesAndHostProtocolTest {

    @Test
    fun `cron job, blueprint, and runs decode canonical gateway payloads`() {
        val jobJson = """
            {
              "id": "job-morning-brief",
              "name": "Morning Brief",
              "prompt": "Summarize overnight PRs",
              "schedule_display": "0 8 * * 1-5",
              "repeat": { "times": null, "completed": 4 },
              "enabled": true,
              "state": "scheduled",
              "deliver": "inbox",
              "profile_name": "default"
            }
        """.trimIndent()
        val job = HyloJson.decodeFromString(CronJobItem.serializer(), jobJson)
        assertEquals("job-morning-brief", job.id)
        assertEquals("Morning Brief", job.displayTitle)
        assertEquals("inbox", job.deliverDisplay)
        assertEquals(4, job.repeat?.completed)

        val runsJson = """
            {
              "runs": [
                {
                  "id": "local-cron-run-1",
                  "source": "cron",
                  "title": "Morning Brief",
                  "preview": "3 PRs merged overnight.",
                  "started_at": "2026-12-15T08:00:00Z",
                  "message_count": 4,
                  "tool_call_count": 2,
                  "input_tokens": 1200,
                  "output_tokens": 350,
                  "is_active": false
                },
                {
                  "id": "cron_output:job-morning-brief:latest",
                  "source": "cron_output",
                  "title": "Script output",
                  "preview": "OK"
                }
              ],
              "limit": 20
            }
        """.trimIndent()
        val runs = HyloJson.decodeFromString(CronRunsResponse.serializer(), runsJson)
        assertEquals(2, runs.runs.size)
        assertTrue(runs.runs[0].canOpenInChat)
        assertFalse(runs.runs[1].canOpenInChat)
    }

    @Test
    fun `kanban board snapshot, workflow, and dispatch payloads decode accurately`() {
        val boardJson = """
            {
              "columns": [
                {
                  "name": "ready",
                  "tasks": [
                    {
                      "id": "t-101",
                      "title": "Ship Wave 4",
                      "status": "ready",
                      "assignee": "coder",
                      "priority": 1,
                      "comment_count": 2
                    }
                  ]
                }
              ],
              "tenants": ["default"],
              "assignees": ["coder"],
              "latest_event_id": 42,
              "now": 1797299000
            }
        """.trimIndent()
        val board = HyloJson.decodeFromString(KanbanBoardSnapshotResponse.serializer(), boardJson)
        assertEquals(1, board.columns.size)
        assertEquals("t-101", board.columns.first().tasks.first().id)
        assertEquals(2, board.columns.first().tasks.first().commentCount)

        val dispatchJson = """
            {
              "spawned": [["t-101", "coder", "/tmp/ws"]],
              "promoted": []
            }
        """.trimIndent()
        val dispatch = HyloJson.decodeFromString(KanbanDispatchResponse.serializer(), dispatchJson)
        assertEquals(1, dispatch.spawnedCount)
    }

    @Test
    fun `git status supports null response for non-repository directory`() {
        val nonRepo = HyloJson.decodeFromString(GitStatusResponse.serializer().nullable, "null")
        assertNull(nonRepo)

        val repoJson = """
            {
              "branch": "main",
              "ahead": 2,
              "behind": 0,
              "staged": 1,
              "unstaged": 2,
              "untracked": 1,
              "files": [
                { "path": "README.md", "staged": true, "unstaged": false, "untracked": false, "conflicted": false }
              ]
            }
        """.trimIndent()
        val status = HyloJson.decodeFromString(GitStatusResponse.serializer().nullable, repoJson)
        assertEquals("main", status?.branch)
        assertEquals(1, status?.files?.size)
    }

    @Test
    fun `env secret request and reveal response redact values in toString`() {
        val secretValue = "sk-super-secret-token-99999"
        val update = EnvVarUpdateRequest(key = "OPENAI_API_KEY", value = secretValue, profile = "default")
        val reveal = EnvVarRevealResponse(key = "OPENAI_API_KEY", value = secretValue)

        assertFalse(update.toString().contains(secretValue))
        assertTrue(update.toString().contains("<redacted>"))
        assertFalse(reveal.toString().contains(secretValue))
        assertTrue(reveal.toString().contains("<redacted>"))
    }

    @Test
    fun `gateway event decoder handles cron changed, subagent activity, and terminal output`() {
        val cronEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_CRON_CHANGED,
            buildJsonObject { put("broadcast_id", JsonPrimitive("bc-1")) },
        )
        assertTrue(cronEvent is GatewayEvent.CronChanged)

        val subagentEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_SUBAGENT_PROGRESS,
            buildJsonObject {
                put("subagent_id", JsonPrimitive("sub-7"))
                put("goal", JsonPrimitive("Run unit tests"))
                put("status", JsonPrimitive("running"))
            },
        )
        assertTrue(subagentEvent is GatewayEvent.SubagentActivity)
        assertEquals("sub-7", (subagentEvent as GatewayEvent.SubagentActivity).payload.subagentId)

        val termEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_AGENT_TERMINAL_OUTPUT,
            buildJsonObject {
                put("process_id", JsonPrimitive("proc-3"))
                put("chunk", JsonPrimitive("BUILD SUCCESSFUL\n"))
            },
        )
        assertTrue(termEvent is GatewayEvent.AgentTerminalOutput)
        assertEquals("proc-3", (termEvent as GatewayEvent.AgentTerminalOutput).payload.processId)
    }
}

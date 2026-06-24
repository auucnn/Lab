package lab.app.data

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawAgentRuntimeStandardTest {
    @Test
    fun phaseOneToolsMatchMinimumRuntimeLoop() {
        val phaseOneNames = RawAgentRuntimeStandard.phaseOneTools.map { it.wireName }

        assertEquals(
            listOf(
                "session_create",
                "session_observe",
                "gui_screenshot",
                "gui_click",
                "ssh_exec",
                "web_read",
            ),
            phaseOneNames,
        )
    }

    @Test
    fun minimumToolSetKeepsArtifactExportAsPhaseTwoExtension() {
        val minimumNames = RawAgentRuntimeStandard.minimumTools.map { it.wireName }.toSet()

        assertTrue(minimumNames.contains("session_destroy"))
        assertTrue(minimumNames.contains("session_stop"))
        assertTrue(minimumNames.contains("session_reset"))
        assertTrue(minimumNames.contains("gui_observe"))
        assertTrue(minimumNames.contains("gui_key"))
        assertTrue(minimumNames.contains("ssh_tty_write"))
        assertTrue(minimumNames.contains("ssh_tty_read"))
        assertTrue(minimumNames.contains("web_state"))
        assertTrue(minimumNames.contains("ftp_action"))
        assertTrue(minimumNames.contains("artifact_list"))
        assertTrue(minimumNames.contains("artifact_read"))
        assertTrue(minimumNames.contains("artifact_write"))
        assertFalse(minimumNames.contains("artifact_export"))
    }

    @Test
    fun guiToolDescriptionsExposeVirtualDisplayOnly() {
        val guiDescriptions = RawAgentRuntimeTool.entries
            .filter { it.surface == RawAgentRuntimeSurface.Gui }
            .joinToString("\n") { it.description }

        assertTrue(guiDescriptions.contains("GUI Control display"))
        assertTrue(guiDescriptions.contains("fresh screenshot"))
        assertTrue(guiDescriptions.contains("post-action screenshot"))
        assertTrue(guiDescriptions.contains("user's current screen is never captured"))
        assertFalse(guiDescriptions.contains("Agent" + " Mode virtual display"))
        assertFalse(guiDescriptions.contains("current local GUI"))
        assertFalse(guiDescriptions.contains("active local GUI"))
        assertFalse(guiDescriptions.contains("local GUI surface"))
        assertFalse(guiDescriptions.contains("built-in accessibility driver"))
    }

    @Test
    fun validatesActionEnvelopeAndRequiredArguments() {
        val validSsh = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "ssh_exec")
                .put("session_id", "s_123")
                .put("arguments", JSONObject().put("command", "pwd"))
        )

        assertTrue(validSsh.ok)
        assertEquals("ok", validSsh.reason)
        assertEquals(RawAgentRuntimeTool.SshExec, validSsh.tool)

        val missingSession = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "web_read")
                .put("arguments", JSONObject().put("url", "https://example.com"))
        )

        assertFalse(missingSession.ok)
        assertEquals("session_id_required", missingSession.reason)

        val missingCoordinate = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "gui_click")
                .put("session_id", "s_123")
                .put("arguments", JSONObject().put("x", 100))
        )

        assertFalse(missingCoordinate.ok)
        assertEquals("y_required", missingCoordinate.reason)
    }

    @Test
    fun rejectsNonObjectRuntimeActionArguments() {
        val malformedArguments = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "session_observe")
                .put("session_id", "s_123")
                .put("arguments", "not-json-object")
        )

        assertFalse(malformedArguments.ok)
        assertEquals("arguments_must_be_object", malformedArguments.reason)
        assertEquals(RawAgentRuntimeTool.SessionObserve, malformedArguments.tool)
    }

    @Test
    fun nullRuntimeActionArgumentsAreTreatedAsEmptyObject() {
        val validation = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "session_observe")
                .put("session_id", "s_123")
                .put("arguments", JSONObject.NULL)
        )

        assertTrue(validation.ok)
        assertEquals("ok", validation.reason)
        assertEquals(0, validation.arguments.length())
    }

    @Test
    fun sessionObserveAllowsAuditControlsForRealtimeObservation() {
        val validation = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "session_observe")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("include_audit", false)
                        .put("max_audit", 12),
                )
        )
        val schema = RawAgentRuntimeTool.SessionObserve
            .actionSchemaJson()
            .getJSONObject("arguments_schema")
            .getJSONObject("properties")

        assertTrue(validation.ok)
        assertEquals("ok", validation.reason)
        assertTrue(schema.has("include_audit"))
        assertEquals(200, schema.getJSONObject("max_audit").getInt("maximum"))
    }

    @Test
    fun rejectsUnknownRuntimeActionArguments() {
        val validation = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "web_read")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("url", "https://example.com")
                        .put("browser_cookie", "secret"),
                )
        )

        assertFalse(validation.ok)
        assertEquals("argument_unknown", validation.reason)
    }

    @Test
    fun webActionSchemaAllowsImplementedUrlAndLimitArguments() {
        val validation = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "web_action")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("action", "open")
                        .put("url", "https://example.com")
                        .put("max_chars", 4_000),
                )
        )

        assertTrue(validation.ok)
        assertEquals("ok", validation.reason)
    }

    @Test
    fun webActionSchemaAllowsRequestAndFormArguments() {
        val validation = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "web_action")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("action", "submit")
                        .put("url", "https://example.com/search")
                        .put("method", "POST")
                        .put("form_index", 1)
                        .put("headers", JSONObject().put("X-Lab-Test", "ok"))
                        .put("fields", JSONObject().put("q", "runtime"))
                        .put("body", "")
                        .put("body_base64", "")
                        .put("content_type", "application/x-www-form-urlencoded")
                        .put("max_chars", 4_000),
                )
        )

        assertTrue(validation.ok)
        assertEquals("ok", validation.reason)
    }

    @Test
    fun arrayArgumentSchemasUseDeclaredItemTypes() {
        val sessionCreateProperties = RawAgentRuntimeTool.SessionCreate
            .actionSchemaJson()
            .getJSONObject("arguments_schema")
            .getJSONObject("properties")
        val hotkeyProperties = RawAgentRuntimeTool.GuiHotkey
            .actionSchemaJson()
            .getJSONObject("arguments_schema")
            .getJSONObject("properties")

        assertEquals(
            "string",
            sessionCreateProperties
                .getJSONObject("surfaces")
                .getJSONObject("items")
                .getString("type"),
        )
        assertEquals(
            true,
            sessionCreateProperties
                .getJSONObject("ssh")
                .getJSONArray("type")
                .toString()
                .contains("object"),
        )
        assertEquals(
            true,
            sessionCreateProperties
                .getJSONObject("ftp")
                .getJSONArray("type")
                .toString()
                .contains("object"),
        )
        assertEquals(
            "string",
            hotkeyProperties
                .getJSONObject("keys")
                .getJSONObject("items")
                .getString("type"),
        )
    }

    @Test
    fun validatesArrayArgumentItemsAndRequiredArrayContent() {
        val invalidSurfaces = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "session_create")
                .put("arguments", JSONObject().put("surfaces", JSONArray().put(JSONObject())))
        )
        val emptyHotkey = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "gui_hotkey")
                .put("session_id", "s_123")
                .put("arguments", JSONObject().put("keys", JSONArray()))
        )

        assertFalse(invalidSurfaces.ok)
        assertEquals("surfaces_items_must_be_string", invalidSurfaces.reason)
        assertFalse(emptyHotkey.ok)
        assertEquals("keys_required", emptyHotkey.reason)
    }

    @Test
    fun rejectsSshCredentialsInsideModelAction() {
        val sessionBinding = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "session_create")
                .put(
                    "arguments",
                    JSONObject()
                        .put("surfaces", JSONArray().put("ssh"))
                        .put(
                            "ssh",
                            JSONObject()
                                .put("target", "root@example.com")
                                .put("password", "one-shot"),
                        ),
                )
        )
        val validation = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "ssh_exec")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("host", "server.example.com")
                        .put("user", "root")
                        .put("password", "secret")
                        .put("command", "uptime"),
                )
        )

        assertTrue(sessionBinding.ok)
        assertFalse(validation.ok)
        assertEquals("ssh_credentials_must_stay_in_session", validation.reason)
    }

    @Test
    fun ftpRuntimeSchemaBindsCredentialsOnlyAtSessionCreate() {
        val sessionBinding = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "session_create")
                .put(
                    "arguments",
                    JSONObject()
                        .put("surfaces", JSONArray().put("ftp"))
                        .put(
                            "ftp",
                            JSONObject()
                                .put("host", "ftp.example.com")
                                .put("user", "deploy")
                                .put("password", "one-shot"),
                        ),
                )
        )
        val validAction = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "ftp_action")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("action", "list")
                        .put("path", "/srv")
                        .put("max_entries", 50),
                )
        )
        val invalidAction = RawAgentRuntimeStandard.validateAction(
            JSONObject()
                .put("tool", "ftp_action")
                .put("session_id", "s_123")
                .put(
                    "arguments",
                    JSONObject()
                        .put("action", "list")
                        .put("host", "ftp.example.com")
                        .put("user", "deploy")
                        .put("password", "secret"),
                )
        )

        assertTrue(sessionBinding.ok)
        assertTrue(validAction.ok)
        assertFalse(invalidAction.ok)
        assertEquals("ftp_credentials_must_stay_in_session", invalidAction.reason)
    }

    @Test
    fun standardObservationAlwaysReturnsUnifiedEnvelope() {
        val observation = RawAgentRuntimeStandard.standardObservation(
            ok = true,
            reason = "ok",
            sessionId = "s_123",
            tool = "gui_click",
            session = JSONObject()
                .put("session_id", "s_123")
                .put("label", "visual run")
                .put("status", "active")
                .put("surfaces", JSONArray().put("gui"))
                .put("audit_count", 2),
            gui = JSONObject()
                .put("screenshot", "artifact://screenshots/1.png")
                .put("active_window", "Chrome")
                .put("driver", RawAgentRuntimeDriver.AgentDisplay.storageValue)
                .put("live", true)
                .put("observed_at_ms", 1234)
                .put("screen_size", JSONArray().put(1920).put(1080)),
            durationMs = 120,
        )

        assertTrue(observation.getBoolean("ok"))
        assertEquals("ok", observation.getString("reason"))
        assertEquals("s_123", observation.getString("session_id"))
        assertEquals("gui_click", observation.getString("tool"))
        assertEquals(120, observation.getLong("duration_ms"))

        val envelope = observation.getJSONObject("observation")
        assertTrue(envelope.has("session"))
        assertTrue(envelope.has("tty"))
        assertTrue(envelope.has("gui"))
        assertTrue(envelope.has("web"))
        assertTrue(envelope.has("ftp"))
        assertTrue(envelope.has("artifacts"))
        assertEquals("s_123", envelope.getJSONObject("session").getString("session_id"))
        assertEquals("visual run", envelope.getJSONObject("session").getString("label"))
        assertEquals("active", envelope.getJSONObject("session").getString("status"))
        assertEquals(2, envelope.getJSONObject("session").getInt("audit_count"))
        assertEquals("", envelope.getJSONObject("tty").getString("stdout"))
        assertEquals("Chrome", envelope.getJSONObject("gui").getString("active_window"))
        assertEquals("artifact://screenshots/1.png", envelope.getJSONObject("gui").getString("screenshot"))
        assertEquals("built_in_agent_display", envelope.getJSONObject("gui").getString("driver"))
        assertFalse(envelope.getJSONObject("gui").getBoolean("display_active"))
        assertFalse(envelope.getJSONObject("gui").getBoolean("session_active"))
        assertTrue(envelope.getJSONObject("gui").getBoolean("live"))
        assertEquals(1234, envelope.getJSONObject("gui").getLong("observed_at_ms"))
        assertEquals("", envelope.getJSONObject("web").getString("url"))
        assertEquals("built_in_web", envelope.getJSONObject("web").getString("driver"))
        assertEquals("android_webview", envelope.getJSONObject("web").getString("engine"))
        assertTrue(envelope.getJSONObject("web").getBoolean("rendered_browser"))
        assertFalse(envelope.getJSONObject("web").getBoolean("playwright"))
        assertTrue(envelope.getJSONObject("web").getJSONObject("capabilities").getBoolean("screenshot"))
        assertTrue(envelope.getJSONObject("web").getJSONObject("capabilities").getBoolean("snapshot_artifact"))
        assertFalse(envelope.getJSONObject("ftp").getBoolean("session_active"))
        assertEquals(0, envelope.getJSONArray("artifacts").length())
    }

    @Test
    fun guiActionsCaptureArtifactAfterEachVisualAction() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()

        assertTrue(source.contains("settings.agentModeAuthorizationEnabled"))
        assertTrue(source.contains("gui_virtual_screen_required"))
        assertFalse(source.contains("LabAccessibilityService"))
        assertTrue(source.contains("executeRuntimeVirtualGuiAction"))
        assertTrue(source.contains("runtimeVirtualGuiArguments"))
        assertTrue(source.contains("RawAgentRuntimeTool.GuiObserve -> JSONObject().put(\"action\", \"screenshot\")"))
        assertTrue(source.contains("validation.tool != RawAgentRuntimeTool.GuiObserve"))
        assertTrue(source.contains("\"screenshot_after_action\""))
        assertTrue(source.contains("put(\"visual_observation_required\", true)"))
        assertTrue(source.contains("gui_virtual_screenshot_required"))
        assertTrue(source.contains("rawRuntimeSessionStore.writeArtifact"))
        assertTrue(source.contains("put(\"screenshot_uri\", screenshotUri)"))
        assertTrue(source.contains("runtimeGuiSnapshots[validation.sessionId] = JSONObject(effectiveGui.toString())"))
        assertTrue(source.contains("gui = runtimeGuiStateJson(validation.sessionId)"))
        assertTrue(source.contains("toolName != \"agent_display\" && toolName != \"runtime_action\""))
        assertTrue(source.contains("buildToolScreenshotMessage(result.rawOutput)"))
        assertTrue(source.contains("observation.put(\"screenshot_base64\", screenshotBase64)"))
    }

    @Test
    fun accessibilityServiceDoesNotExposeCurrentScreenActions() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/runtime/LabAccessibilityService.kt",
        ).readText()

        assertTrue(source.contains("internal fun isReady(): Boolean"))
        assertFalse(source.contains("dispatchGesture"))
        assertFalse(source.contains("takeScreenshot"))
        assertFalse(source.contains("rootInActiveWindow"))
        assertFalse(source.contains("performGlobalAction"))
        assertFalse(source.contains("Display.DEFAULT_DISPLAY"))
    }

    @Test
    fun webRuntimeKeepsStateAndExecutesUrlAndLinkActions() {
        val root = findProjectRoot()
        val agent = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val runtime = File(root, "app/src/main/java/lab/app/data/RawAgentRuntime.kt").readText()
        val settings = File(root, "app/src/main/java/lab/app/ui/SettingsScreen.kt").readText()

        assertTrue(agent.contains("runtimeWebSessions"))
        assertTrue(agent.contains("runtimeWebClients"))
        assertTrue(agent.contains("executeRuntimeWebAction"))
        assertTrue(agent.contains("resolveRuntimeWebLink"))
        assertTrue(agent.contains("\"click\", \"follow\" -> runtimeWebReadRequest"))
        assertTrue(agent.contains("runtimeWebSubmitRequest"))
        assertTrue(agent.contains("resolveRuntimeWebForm"))
        assertTrue(agent.contains("forms.forEach { form ->"))
        assertTrue(agent.contains("runtimeWebClient(sessionId).requestUrlAsMarkdown(request)"))
        assertTrue(agent.contains("runtimeWebClients.getOrPut(sessionId) { WebToolsClient() }"))
        assertTrue(agent.contains("runtimeWebClients.remove(validation.sessionId)"))
        assertTrue(agent.contains("runtimeWebStateJson(page).put(\"action\", action)"))
        assertTrue(agent.contains("writeRuntimeWebArtifacts"))
        assertTrue(agent.contains("renderedWebToolsClient?.read(request)"))
        assertTrue(agent.contains("buildRuntimeWebSnapshotContent"))
        assertTrue(agent.contains("put(\"snapshot_uri\", page.snapshotUri)"))
        assertTrue(agent.contains("put(\"screenshot_uri\", page.screenshotUri)"))
        assertTrue(agent.contains("put(\"engine\", page.engine)"))
        assertTrue(agent.contains("put(\"rendered_browser\", page.renderedBrowser)"))
        assertTrue(agent.contains("put(\"playwright\", page.playwright)"))
        assertTrue(agent.contains("RawAgentRuntimeStandard.webDriverCapabilitiesJson()"))
        assertFalse(agent.contains("web_action_not_ready"))
        assertFalse(agent.contains("web_action_unsupported"))
        assertTrue(runtime.contains("Android WebView rendered browser with OkHttp + Jsoup HTTP fallback"))
        assertTrue(runtime.contains("It is not Playwright on Android."))
        assertTrue(runtime.contains("HTTP request actions"))
        assertFalse(runtime.contains("web_action and web_state stay disabled"))
        assertTrue(settings.contains("web_read and navigation run through the built-in rendered WebView session with HTTP request fallback."))
        assertTrue(settings.contains("ready = true"))
        assertFalse(settings.contains("Browser actions stay disabled"))
    }

    @Test
    fun sessionRuntimeReturnsStateInsideObservation() {
        val root = findProjectRoot()
        val agent = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val runtime = File(root, "app/src/main/java/lab/app/data/RawAgentRuntime.kt").readText()
        val store = File(root, "app/src/main/java/lab/app/data/RawAgentRuntimeSessionStore.kt").readText()

        assertTrue(runtime.contains("JSONArray(listOf(\"session\", \"tty\", \"gui\", \"web\", \"ftp\", \"artifacts\"))"))
        assertTrue(runtime.contains("canonicalSessionObservation"))
        assertTrue(store.contains("fun sessionStateJson(sessionId: String): JSONObject"))
        assertTrue(agent.contains("runtimeSessionStateJson(validation.sessionId)"))
        assertTrue(agent.contains("RawAgentRuntimeSurface.Session"))
        assertTrue(agent.contains("runtimeGuiSnapshots"))
        assertTrue(agent.contains("runtimeGuiStateJson(validation.sessionId)"))
        assertTrue(agent.contains("runtimeGuiSnapshots.remove(validation.sessionId)"))
        assertTrue(agent.contains(".put(\"ssh_bound\", runtimeSshBindings.containsKey(sessionId))"))
        assertTrue(agent.contains(".put(\"ftp_bound\", runtimeFtpBindings.containsKey(sessionId))"))
        assertTrue(agent.contains(".put(\"gui_active\", runtimeGuiSnapshots.containsKey(sessionId) || agentModeController.displayState.value.isActive)"))
        assertTrue(agent.contains(".put(\"web_active\", runtimeWebSessions.containsKey(sessionId) || runtimeWebClients.containsKey(sessionId))"))

        val createBody = agent.substringAfter("private fun executeRuntimeSessionCreate")
            .substringBefore("private suspend fun executeRuntimeSessionDestroy")
        val destroyBody = agent.substringAfter("private suspend fun executeRuntimeSessionDestroy")
            .substringBefore("private fun executeRuntimeSessionStop")
        val stopBody = agent.substringAfter("private fun executeRuntimeSessionStop")
            .substringBefore("private suspend fun executeRuntimeSessionReset")
        val resetBody = agent.substringAfter("private suspend fun executeRuntimeSessionReset")
            .substringBefore("private suspend fun executeRuntimeGuiAction")
        val rejectedBody = agent.substringAfter("if (!validation.ok) {")
            .substringBefore("if (tool != RawAgentRuntimeTool.SessionCreate")
        val stoppedBody = agent.substringAfter("reason = \"session_stopped\"")
            .substringBefore(")\n        }\n\n        return when")
        val recordRejectedBody = agent.substringAfter("private fun recordRejectedRuntimeAction")
            .substringBefore("private fun elapsedSince")

        assertTrue(createBody.contains("gui = runtimeGuiStateJson(sessionId)"))
        assertTrue(stopBody.contains("tty = runtimeSshStateJson(validation.sessionId)"))
        assertTrue(stopBody.contains("gui = runtimeGuiStateJson(validation.sessionId)"))
        assertTrue(stopBody.contains("web = runtimeWebSessionStateJson(validation.sessionId)"))
        assertTrue(stopBody.contains("ftp = runtimeFtpStateJson(validation.sessionId)"))
        assertTrue(resetBody.contains("web = runtimeWebSessionStateJson(validation.sessionId)"))
        assertTrue(destroyBody.contains("val tty = runtimeSshStateJson(validation.sessionId)"))
        assertTrue(destroyBody.contains("val gui = runtimeGuiStateJson(validation.sessionId)"))
        assertTrue(destroyBody.contains("val web = runtimeWebSessionStateJson(validation.sessionId)"))
        assertTrue(destroyBody.contains("val ftp = runtimeFtpStateJson(validation.sessionId)"))
        assertTrue(destroyBody.contains("tty = tty"))
        assertTrue(destroyBody.contains("gui = gui"))
        assertTrue(destroyBody.contains("web = web"))
        assertTrue(destroyBody.contains("ftp = ftp"))
        assertTrue(rejectedBody.contains("val hasKnownSession = validation.sessionId.isNotBlank()"))
        assertTrue(rejectedBody.contains("val ttyState = if (hasKnownSession) runtimeSshStateJson(validation.sessionId) else JSONObject()"))
        assertTrue(rejectedBody.contains("val guiState = if (hasKnownSession) runtimeGuiStateJson(validation.sessionId) else JSONObject()"))
        assertTrue(rejectedBody.contains("val webState = if (hasKnownSession) runtimeWebSessionStateJson(validation.sessionId) else JSONObject()"))
        assertTrue(rejectedBody.contains("val ftpState = if (hasKnownSession) runtimeFtpStateJson(validation.sessionId) else JSONObject()"))
        assertTrue(rejectedBody.contains("artifacts = artifacts"))
        assertTrue(stoppedBody.contains("session = runtimeSessionStateJson(validation.sessionId)"))
        assertTrue(stoppedBody.contains("tty = runtimeSshStateJson(validation.sessionId)"))
        assertTrue(stoppedBody.contains("gui = runtimeGuiStateJson(validation.sessionId)"))
        assertTrue(stoppedBody.contains("web = runtimeWebSessionStateJson(validation.sessionId)"))
        assertTrue(stoppedBody.contains("ftp = runtimeFtpStateJson(validation.sessionId)"))
        assertTrue(recordRejectedBody.contains("tty: JSONObject = JSONObject()"))
        assertTrue(recordRejectedBody.contains("gui: JSONObject = JSONObject()"))
        assertTrue(recordRejectedBody.contains("web: JSONObject = JSONObject()"))
        assertTrue(recordRejectedBody.contains("ftp: JSONObject = JSONObject()"))
        assertTrue(recordRejectedBody.contains("artifacts: JSONArray = JSONArray()"))
        assertTrue(recordRejectedBody.contains("tty = tty"))
        assertTrue(recordRejectedBody.contains("gui = gui"))
        assertTrue(recordRejectedBody.contains("web = web"))
        assertTrue(recordRejectedBody.contains("ftp = ftp"))
    }

    @Test
    fun artifactReadSupportsRuntimeSyntheticArtifacts() {
        val root = findProjectRoot()
        val store = File(root, "app/src/main/java/lab/app/data/RawAgentRuntimeSessionStore.kt").readText()

        assertTrue(store.contains("runtimeSyntheticArtifact(session, trimmedUri)"))
        assertTrue(store.contains("runtimeSessionStateArtifact(session)"))
        assertTrue(store.contains("runtimeArtifactListArtifact(session, artifacts)"))
        assertTrue(store.contains("artifact://runtime/${'$'}sessionId/session_state.json"))
        assertTrue(store.contains("artifact://runtime/${'$'}sessionId/artifacts.json"))
    }

    @Test
    fun sshRuntimeBindsSessionCreateToBuiltInSshTool() {
        val root = findProjectRoot()
        val agent = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val runtime = File(root, "app/src/main/java/lab/app/data/RawAgentRuntime.kt").readText()

        assertTrue(runtime.contains("name = \"ssh\""))
        assertTrue(runtime.contains("Later ssh_exec and ssh_tty_* actions must not repeat credentials"))
        assertTrue(agent.contains("runtimeSshBindings"))
        assertTrue(agent.contains("runtimeSshSnapshots"))
        assertTrue(agent.contains("RuntimeSshBinding(arguments = JSONObject(ssh.toString()))"))
        assertTrue(agent.contains("runtimeSshSnapshots[sessionId] = runtimeSshStateJson(sessionId)"))
        assertTrue(agent.contains("executeRuntimeSshExec"))
        assertTrue(agent.contains("executeRuntimeSshTtyWrite"))
        assertTrue(agent.contains("executeRuntimeSshTtyRead"))
        assertTrue(agent.contains("runtimeSshSnapshots[validation.sessionId] = JSONObject(ttyState.toString())"))
        assertTrue(agent.contains("JSONObject(runtimeSshSnapshots[sessionId]?.toString() ?: \"{}\")"))
        assertTrue(agent.contains("runtimeSshSnapshots.remove(validation.sessionId)"))
        assertTrue(agent.contains("sshTool.execute(arguments.toString())"))
        assertTrue(agent.contains("closeRuntimeSshTty(validation.sessionId)"))
        assertFalse(agent.contains("ssh_session_not_bound"))
        assertFalse(agent.contains("ssh_tty_not_bound"))
    }

    @Test
    fun ftpRuntimeBindsSessionCreateToBuiltInFtpTool() {
        val root = findProjectRoot()
        val agent = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val runtime = File(root, "app/src/main/java/lab/app/data/RawAgentRuntime.kt").readText()

        assertTrue(runtime.contains("wireName = \"ftp_action\""))
        assertTrue(runtime.contains("Later ftp_action calls must not repeat credentials"))
        assertTrue(runtime.contains("ftp_credentials_must_stay_in_session"))
        assertTrue(agent.contains("runtimeFtpBindings"))
        assertTrue(agent.contains("RuntimeFtpBinding(arguments = JSONObject(ftp.toString()))"))
        assertTrue(agent.contains("executeRuntimeFtpAction"))
        assertTrue(agent.contains("ftpTool.execute(arguments.toString())"))
        assertTrue(agent.contains("runtimeFtpOutputJson"))
        assertTrue(agent.contains("runtimeFtpBindings.remove(validation.sessionId)"))
        assertFalse(agent.contains("ftp_session_not_bound"))
    }

    @Test
    fun normalizeObservationEnvelopeCanonicalizesAliasesAndMissingSections() {
        val normalized = RawAgentRuntimeStandard.normalizeObservationEnvelope(
            raw = JSONObject()
                .put("ok", true)
                .put(
                    "observation",
                    JSONObject()
                        .put(
                            "session",
                            JSONObject()
                                .put("sessionId", "s_fallback")
                                .put("status", "active")
                                .put("webActive", true),
                        )
                        .put(
                            "gui",
                            JSONObject()
                                .put("activeWindow", "Terminal")
                                .put("displayActive", true)
                                .put("sessionActive", true)
                                .put("virtualScreenRequired", true)
                                .put("screenshotAfterAction", true)
                                .put("screenSize", JSONArray().put(1080).put(2400)),
                        )
                        .put(
                            "tty",
                            JSONObject()
                                .put("ttyId", "tty_123")
                                .put("action", "tty_read")
                                .put("stdout", "ready")
                                .put("stderr", "")
                                .put("sessionActive", true)
                                .put("stdoutTruncated", true)
                                .put("bytesWritten", 12),
                        )
                        .put(
                            "web",
                            JSONObject()
                                .put("final_url", "https://example.com")
                                .put("markdown", "Example text"),
                        ),
                ),
            fallbackSessionId = "s_fallback",
            fallbackTool = "gui_observe",
            fallbackDurationMs = 25,
        )
        val envelope = normalized.getJSONObject("observation")

        assertEquals("ok", normalized.getString("reason"))
        assertEquals("s_fallback", normalized.getString("session_id"))
        assertEquals("gui_observe", normalized.getString("tool"))
        assertEquals(25, normalized.getLong("duration_ms"))
        assertTrue(envelope.has("session"))
        assertTrue(envelope.has("tty"))
        assertTrue(envelope.has("gui"))
        assertTrue(envelope.has("web"))
        assertTrue(envelope.has("ftp"))
        assertTrue(envelope.has("artifacts"))
        assertEquals("s_fallback", envelope.getJSONObject("session").getString("session_id"))
        assertEquals("active", envelope.getJSONObject("session").getString("status"))
        assertTrue(envelope.getJSONObject("session").getBoolean("web_active"))
        assertEquals("tty_123", envelope.getJSONObject("tty").getString("tty_id"))
        assertEquals("tty_read", envelope.getJSONObject("tty").getString("action"))
        assertEquals("ready", envelope.getJSONObject("tty").getString("stdout"))
        assertTrue(envelope.getJSONObject("tty").getBoolean("session_active"))
        assertTrue(envelope.getJSONObject("tty").getBoolean("stdout_truncated"))
        assertEquals(12, envelope.getJSONObject("tty").getLong("bytes_written"))
        assertEquals("Terminal", envelope.getJSONObject("gui").getString("active_window"))
        assertTrue(envelope.getJSONObject("gui").getBoolean("display_active"))
        assertTrue(envelope.getJSONObject("gui").getBoolean("session_active"))
        assertTrue(envelope.getJSONObject("gui").getBoolean("virtual_screen_required"))
        assertTrue(envelope.getJSONObject("gui").getBoolean("screenshot_after_action"))
        assertEquals("https://example.com", envelope.getJSONObject("web").getString("url"))
        assertEquals("Example text", envelope.getJSONObject("web").getString("text"))
        assertEquals(0, envelope.getJSONArray("artifacts").length())
    }

    @Test
    fun runtimeActionToolDefinitionExposesStandardTools() {
        val function = RawAgentRuntimeStandard.runtimeActionToolDefinition()
            .getJSONObject("function")
        val parameters = function.getJSONObject("parameters")
        val toolEnum = parameters
            .getJSONObject("properties")
            .getJSONObject("tool")
            .getJSONArray("enum")
        val values = (0 until toolEnum.length()).map(toolEnum::getString).toSet()

        assertEquals("runtime_action", function.getString("name"))
        assertFalse(function.has("strict"))
        assertFalse(parameters.getBoolean("additionalProperties"))
        assertTrue(
            parameters
                .getJSONObject("properties")
                .getJSONObject("arguments")
                .getBoolean("additionalProperties"),
        )
        assertTrue(values.contains("session_create"))
        assertTrue(values.contains("session_stop"))
        assertTrue(values.contains("session_reset"))
        assertTrue(values.contains("web_read"))
        assertTrue(values.contains("ftp_action"))
        assertTrue(values.contains("artifact_write"))
        assertTrue(parameters.getJSONArray("required").toString().contains("tool"))
    }

    @Test
    fun runtimeActionToolDefinitionCarriesModelRuntimeContract() {
        val description = RawAgentRuntimeStandard.runtimeActionToolDefinition()
            .getJSONObject("function")
            .getString("description")

        assertTrue(description.contains("Raw Agent Runtime contract"))
        assertTrue(description.contains("AI outputs action only through runtime_action"))
        assertTrue(description.contains("session_create"))
        assertTrue(description.contains("session_observe"))
        assertTrue(description.contains("function schema is intentionally non-strict"))
        assertTrue(description.contains("latest retained GUI virtual-display screenshot state"))
        assertTrue(description.contains("session.audit is a low-load replay timeline"))
        assertTrue(description.contains("gui_screenshot"))
        assertTrue(description.contains("ssh_exec"))
        assertTrue(description.contains("Tool arguments"))
        assertTrue(description.contains("session_observe(include_audit:boolean"))
        assertTrue(description.contains("web_read"))
        assertTrue(description.contains("FTP"))
        assertTrue(description.contains("session_stop"))
        assertTrue(description.contains("session_reset"))
        assertTrue(description.contains("Never put SSH or FTP host"))
        assertTrue(description.contains("unified observation envelope"))
    }

    @Test
    fun defaultModelToolsRouteRuntimeSurfacesThroughRuntimeActionOnly() {
        val agent = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()
        val baseTools = agent.substringAfter("val baseTools = buildList {")
            .substringBefore("val hasMcpCatalog")
        val defaultTools = baseTools.substringBefore("if (useBasicToolCompatibility) {")
        val compatibilityTools = baseTools.substringAfter("if (useBasicToolCompatibility) {")
            .substringBefore("\n            }")
        val batchSchema = agent.substringAfter("private fun buildRunToolBatchToolDefinition")
            .substringBefore("private fun buildGetGoalToolDefinition")

        assertTrue(defaultTools.contains("add(RawAgentRuntimeStandard.runtimeActionToolDefinition())"))
        assertFalse(defaultTools.contains("sshTool.toolDefinition()"))
        assertFalse(defaultTools.contains("ftpTool.toolDefinition()"))
        assertFalse(defaultTools.contains("buildFetchWebUrlToolDefinition()"))
        assertFalse(defaultTools.contains("buildAgentModeToolDefinition()"))
        assertTrue(compatibilityTools.contains("add(sshTool.toolDefinition())"))
        assertTrue(compatibilityTools.contains("add(ftpTool.toolDefinition())"))
        assertTrue(compatibilityTools.contains("add(buildFetchWebUrlToolDefinition())"))
        assertTrue(compatibilityTools.contains("if (agentModeEnabled) add(buildAgentModeToolDefinition())"))
        assertTrue(batchSchema.contains("runtime_action calls that mutate SSH/FTP/WEB/GUI state"))
        assertFalse(batchSchema.contains("Agent" + " Mode display actions"))
    }

    @Test
    fun modelInterfaceJsonExposesRuntimeContractWithoutCredentials() {
        val metadata = RawAgentRuntimeStandard.modelInterfaceJson()

        assertEquals("runtime_action", metadata.getString("tool_name"))
        assertFalse(metadata.getBoolean("runtime_action_function_strict"))
        assertEquals("tool_selected_object", metadata.getString("runtime_action_arguments_schema"))
        assertEquals("raw_agent_runtime.v1", metadata.getString("protocol_version"))
        assertTrue(metadata.getString("contract").contains("Orchestrator validates action"))
        assertTrue(metadata.getString("contract").contains("unknown argument keys are rejected"))
        assertTrue(metadata.getJSONArray("runtime_loop").toString().contains("next_action"))
        assertTrue(metadata.getJSONArray("compact_tool_manifest").toString().contains("session_observe"))
        assertTrue(metadata.getJSONArray("phase_1_tools").toString().contains("session_create"))
        assertTrue(metadata.getJSONArray("minimum_tools").toString().contains("artifact_write"))
        assertTrue(metadata.getJSONArray("minimum_tools").toString().contains("ftp_action"))
        assertTrue(metadata.getJSONArray("phase_1_tool_schemas").toString().contains("gui_screenshot"))
        assertTrue(metadata.getJSONArray("minimum_tool_schemas").toString().contains("artifact_write"))
        assertTrue(metadata.getJSONArray("all_tool_schemas").toString().contains("artifact_export"))
        assertEquals(1, metadata.getJSONArray("model_function_schemas").length())
        assertEquals(1, metadata.getJSONArray("function_tool_schemas").length())
        assertTrue(metadata.getJSONArray("model_function_schemas").toString().contains("\"name\":\"runtime_action\""))
        assertFalse(metadata.getJSONArray("function_tool_schemas").toString().contains("\"name\":\"ssh_exec\""))
        assertFalse(metadata.getBoolean("direct_runtime_function_tools_exposed"))
        assertEquals("all_tool_schemas", metadata.getString("argument_tool_schemas_field"))
        assertEquals("rejected", metadata.getJSONObject("action_envelope").getString("unknown_arguments"))
        assertFalse(metadata.has("gateways"))

        val webDriver = metadata.getJSONObject("web_driver_capabilities")
        assertEquals("built_in_web", webDriver.getString("driver"))
        assertEquals("android_webview", webDriver.getString("engine"))
        assertEquals("okhttp_jsoup", webDriver.getString("fallback_engine"))
        assertTrue(webDriver.getBoolean("rendered_browser"))
        assertFalse(webDriver.getBoolean("playwright"))
        assertTrue(webDriver.getBoolean("javascript_execution"))
        assertTrue(webDriver.getBoolean("dom_after_script"))
        assertTrue(webDriver.getBoolean("screenshot"))
        assertTrue(webDriver.getBoolean("snapshot_artifact"))
        assertTrue(webDriver.getJSONArray("supported_actions").toString().contains("submit"))

        val driverPolicy = metadata.getJSONObject("driver_policy")
        assertTrue(driverPolicy.getBoolean("built_in_first"))
        assertFalse(driverPolicy.getBoolean("external_required"))
        assertFalse(driverPolicy.getBoolean("remote_adapter_supported"))
        assertTrue(driverPolicy.getBoolean("gui_virtual_screen_required"))
        assertFalse(driverPolicy.getBoolean("gui_current_screen_allowed"))
        assertTrue(driverPolicy.getBoolean("gui_screenshot_per_action"))

        val auditShape = metadata.getJSONObject("audit_event_shape")
        assertEquals(200, auditShape.getInt("retained_events_per_session"))
        assertFalse(auditShape.getBoolean("credential_values_stored"))
        assertFalse(auditShape.getBoolean("artifact_content_stored"))
        assertTrue(auditShape.getJSONArray("top_level").toString().contains("observation"))
        assertTrue(auditShape.getJSONArray("action").toString().contains("argument_keys"))
        assertTrue(auditShape.getJSONArray("observation").toString().contains("artifacts"))

        assertTrue(metadata.getJSONObject("observation_shape").getBoolean("live"))
        assertTrue(metadata.getJSONArray("drivers").toString().contains("built_in_agent_display"))
        assertTrue(metadata.getJSONArray("drivers").toString().contains("built_in_web"))
        assertTrue(metadata.getJSONArray("drivers").toString().contains("\"playwright\":false"))
        assertTrue(metadata.getJSONArray("drivers").toString().contains("built_in_ssh_pty"))
        assertTrue(metadata.getJSONArray("drivers").toString().contains("built_in_ftp"))
        assertTrue(metadata.getJSONArray("tool_drivers").toString().contains("ssh_exec"))
        assertTrue(metadata.getJSONArray("tool_drivers").toString().contains("ftp_action"))
        assertTrue(metadata.getJSONArray("tool_drivers").toString().contains("live_observation"))

        val credentialPolicy = metadata.getJSONObject("credential_policy")
        assertFalse(credentialPolicy.getBoolean("ai_gets_system_credentials"))
        assertFalse(credentialPolicy.getBoolean("ai_connects_ssh_directly"))
        assertTrue(credentialPolicy.getJSONArray("ssh_sensitive_argument_keys").toString().contains("private_key"))
        assertTrue(credentialPolicy.getJSONArray("ftp_sensitive_argument_keys").toString().contains("password"))

        val observationShape = metadata.getJSONObject("observation_shape")
        assertTrue(observationShape.getBoolean("unified"))
        assertTrue(observationShape.getJSONArray("top_level").toString().contains("duration_ms"))
        assertTrue(observationShape.getJSONArray("observation").toString().contains("session"))
        assertTrue(observationShape.getJSONArray("observation").toString().contains("ftp"))
        assertTrue(observationShape.getJSONArray("observation").toString().contains("artifacts"))
    }

    @Test
    fun everyRuntimeToolUsesBuiltInDriver() {
        val mappings = RawAgentRuntimeStandard.toolDriversJson()

        assertEquals(RawAgentRuntimeTool.entries.size, mappings.length())
        for (index in 0 until mappings.length()) {
            val mapping = mappings.getJSONObject(index)
            assertTrue(mapping.getString("driver").startsWith("built_in_"))
            assertTrue(mapping.getBoolean("live_observation"))
        }
    }

    private fun findProjectRoot(): File {
        var current = File(System.getProperty("user.dir").orEmpty()).canonicalFile
        repeat(8) {
            if (File(current, "settings.gradle.kts").isFile && File(current, "app").isDirectory) {
                return current
            }
            current = current.parentFile ?: current
        }
        error("Project root not found from ${System.getProperty("user.dir")}")
    }
}

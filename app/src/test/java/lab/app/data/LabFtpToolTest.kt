package lab.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabFtpToolTest {
    @Test
    fun toolSchemaExposesBuiltInFtpActions() {
        val function = LabFtpTool()
            .toolDefinition()
            .getJSONObject("function")
        val parameters = function.getJSONObject("parameters")
        val properties = parameters.getJSONObject("properties")
        val actionEnum = properties
            .getJSONObject("action")
            .getJSONArray("enum")
        val actions = (0 until actionEnum.length()).map(actionEnum::getString).toSet()

        assertEquals("ftp", function.getString("name"))
        assertTrue(function.getString("description").contains("Built-in FTP"))
        assertTrue(actions.contains("check"))
        assertTrue(actions.contains("list"))
        assertTrue(actions.contains("read_file"))
        assertTrue(actions.contains("write_file"))
        assertTrue(actions.contains("upload_file"))
        assertTrue(actions.contains("download_file"))
        assertTrue(actions.contains("mkdir"))
        assertTrue(actions.contains("delete"))
        assertTrue(actions.contains("move"))
        assertTrue(properties.has("host"))
        assertTrue(properties.has("user"))
        assertTrue(properties.has("password"))
        assertTrue(properties.has("local_path"))
        assertTrue(properties.has("content_base64"))
        assertFalse(parameters.getBoolean("additionalProperties"))
    }
}

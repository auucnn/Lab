package lab.app.ui

import lab.app.data.ModelParameterSupport
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelCapabilityLabelsTest {
    @Test
    fun visualParameterCountExcludesControlFlags() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        assertEquals(4, support.visualParameterCount())
    }

    @Test
    fun modelCapabilityLabelsUseShortReadableChineseLabels() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = false,
            maxTokens = false,
            reasoningEffort = true,
            verbosity = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        assertEquals(listOf("工具", "推理", "详略", "1项参数"), support.modelCapabilityPillLabels(isChinese = true))
    }

    @Test
    fun parameterPillLabelsUseFallbackWhenNoOptionalParameters() {
        val support = ModelParameterSupport(
            temperature = false,
            topP = false,
            maxTokens = false,
            reasoningEffort = false,
            verbosity = false,
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = false,
            parallelToolCalls = false,
        )

        assertEquals(listOf("None"), support.parameterPillLabels("None"))
    }
}

package io.github.circuitvortex.nestwarden.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiParserTest {

    @Test
    fun `parses a fenced debloat block`() {
        val text = """
            ```text
            NESTWARDEN-DEBLOAT v1
            MODE: safe
            REMOVE com.example.bloat
            REMOVE: com.example.ads
            KEEP com.example.keep
            END
            ```
            Applied.
        """.trimIndent()
        val plan = AiParser.parse(text)
        assertEquals(AiSection.DEBLOAT, plan.section)
        assertEquals("safe", plan.mode)
        assertEquals(listOf("com.example.bloat", "com.example.ads"), plan.remove)
        assertEquals(listOf("com.example.keep"), plan.keep)
        assertTrue(plan.actions.isEmpty())
    }

    @Test
    fun `parses optimizer commands and drops invented packages`() {
        val text = """
            NESTWARDEN-OPTIMIZE v1
            MODE: aggressive
            ANIMATIONS 0
            RESTRICT_BACKGROUND com.example.chat
            NOTIFICATIONS_OFF com.example.news
            BLUR off
            TRIM_CACHES
            REMOVE Package.With Spaces
        """.trimIndent()
        val plan = AiParser.parse(text)
        assertEquals(AiSection.OPTIMIZE, plan.section)
        assertEquals(5, plan.actions.size)
        assertEquals("com.example.chat", plan.actions[1].packageName)
        assertEquals("0", plan.actions[0].value)
        assertTrue(plan.ignored.any { it.contains("Package.With Spaces") })
    }

    @Test
    fun `empty answer yields nothing usable`() {
        assertTrue(AiParser.parse("Sorry, I cannot help with that.").isEmpty)
    }
}

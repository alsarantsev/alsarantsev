package io.github.alsarantsev.writewell.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    @Test
    fun roundTripsThroughJson() {
        val s = AppSettings(claudeApiKey = "sk", dictionary = setOf("WriteWell"), enabledCategories = setOf(IssueCategory.SPELLING), thoroughness = Thoroughness.THOROUGH)
        assertEquals(s, AppSettings.fromJson(AppSettings.toJson(s)))
    }

    @Test
    fun toleratesUnknownAndBrokenJson() {
        assertEquals(AppSettings(), AppSettings.fromJson("not json"))
        assertEquals("x", AppSettings.fromJson("""{"claudeApiKey":"x","futureOption":true,"thoroughness":"LUDICROUS"}""").claudeApiKey)
    }
}

package do_.linux.lindo

import do_.linux.lindo.ui.CommunityCustomization
import do_.linux.lindo.ui.CustomizationPreferences
import do_.linux.lindo.ui.DiscoverSection
import kotlin.test.Test
import kotlin.test.assertEquals

class DiscoverSectionOrderTest {

    @Test
    fun defaultOrderKeepsHotTopicsFirst() {
        val expected = listOf(
            DiscoverSection.HOT_TOPICS,
            DiscoverSection.CATEGORIES,
            DiscoverSection.TAGS,
            DiscoverSection.ECOSYSTEM
        )
        assertEquals(expected, DiscoverSection.entries.toList())
        assertEquals(expected, CustomizationPreferences().discoverSectionOrder)
    }

    @Test
    fun restoreNormalizesNullUnknownDuplicatesAndKebabKeys() {
        val defaultOrder = DiscoverSection.entries.toList()
        assertEquals(defaultOrder, DiscoverSection.restore(null))
        assertEquals(defaultOrder, DiscoverSection.restore(""))
        assertEquals(defaultOrder, DiscoverSection.restore("  ,  "))

        assertEquals(
            listOf(
                DiscoverSection.TAGS,
                DiscoverSection.HOT_TOPICS,
                DiscoverSection.CATEGORIES,
                DiscoverSection.ECOSYSTEM
            ),
            DiscoverSection.restore("TAGS,UNKNOWN_SECTION,TAGS,HOT_TOPICS")
        )

        assertEquals(
            listOf(
                DiscoverSection.ECOSYSTEM,
                DiscoverSection.HOT_TOPICS,
                DiscoverSection.CATEGORIES,
                DiscoverSection.TAGS
            ),
            DiscoverSection.restore("ecosystem, hot-topics, ecosystem")
        )
    }

    @Test
    fun serializeAndCommunityCustomizationRestoreRoundTrip() {
        val original = CommunityCustomization.preferences
        val previousPersist = CommunityCustomization.onPersist
        try {
            CommunityCustomization.onPersist = null
            val customOrder = listOf(
                DiscoverSection.ECOSYSTEM,
                DiscoverSection.TAGS,
                DiscoverSection.HOT_TOPICS,
                DiscoverSection.CATEGORIES
            )
            val serialized = DiscoverSection.serialize(customOrder)
            assertEquals("ECOSYSTEM,TAGS,HOT_TOPICS,CATEGORIES", serialized)

            CommunityCustomization.restore(
                showMotto = false,
                keepTopics = false,
                order = null,
                autoOpenFirstTopic = false,
                rememberReadingFloor = true,
                discoverSectionOrder = serialized
            )
            assertEquals(customOrder, CommunityCustomization.preferences.discoverSectionOrder)

            // Backward-compatible restore omitting discoverSectionOrder defaults to HOT_TOPICS first
            CommunityCustomization.restore(
                showMotto = true,
                keepTopics = false,
                order = null
            )
            assertEquals(DiscoverSection.entries.toList(), CommunityCustomization.preferences.discoverSectionOrder)
        } finally {
            CommunityCustomization.onPersist = null
            CommunityCustomization.update(original)
            CommunityCustomization.onPersist = previousPersist
        }
    }
}

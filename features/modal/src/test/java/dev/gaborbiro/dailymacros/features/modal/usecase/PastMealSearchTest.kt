package dev.gaborbiro.dailymacros.features.modal.usecase

import dev.gaborbiro.dailymacros.repositories.common.model.Nutrients
import dev.gaborbiro.dailymacros.repositories.common.model.TopContributors
import dev.gaborbiro.dailymacros.repositories.common.model.ZonedInstant
import dev.gaborbiro.dailymacros.repositories.records.domain.model.Record
import dev.gaborbiro.dailymacros.repositories.records.domain.model.Template
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

class PastMealSearchTest {

    private fun record(
        recordId: Long,
        templateId: Long,
        name: String,
        description: String = "",
        loggedAt: Long,
        images: List<String> = emptyList(),
        nutrients: Nutrients = Nutrients(),
    ) = Record(
        recordId = recordId,
        timestamp = ZonedInstant(Instant.fromEpochMilliseconds(loggedAt), TimeZone.UTC),
        template = Template(
            dbId = templateId,
            imageFilenames = images,
            isRepresentativeOfMealByImageIndex = images.map { null },
            name = name,
            description = description,
            isPending = false,
            nutrients = nutrients,
            notes = "",
            mealComponents = emptyList(),
            topContributors = TopContributors(),
            quickPickOverride = null,
        ),
    )

    @Test
    fun `each meal appears once, as last logged, most recent first`() {
        val meals = listOf(
            record(1, templateId = 10, name = "Plain bagel", loggedAt = 100),
            record(2, templateId = 20, name = "Soup", loggedAt = 200),
            record(3, templateId = 10, name = "Plain bagel", loggedAt = 300),
        ).toPastMeals()

        assertEquals(listOf(10L, 20L), meals.map { it.templateId })
        assertEquals(300L, meals.first().lastLoggedEpochMillis)
    }

    @Test
    fun `copies with the same title and description appear once, as the one logged last`() {
        val meals = listOf(
            record(1, templateId = 10, name = "Bagel", description = "Salmon", loggedAt = 100),
            record(2, templateId = 11, name = "bagel ", description = "salmon", loggedAt = 200),
            record(3, templateId = 12, name = "Bagel", description = "Avocado", loggedAt = 50),
        ).toPastMeals()

        assertEquals(listOf(11L, 12L), meals.map { it.templateId })
    }

    @Test
    fun `untitled meals show their description, empty ones are left out`() {
        val meals = listOf(
            record(1, templateId = 10, name = "", description = "Leftover curry", loggedAt = 100),
            record(2, templateId = 20, name = " ", description = "", loggedAt = 200),
        ).toPastMeals()

        assertEquals(listOf("Leftover curry"), meals.map { it.caption })
    }

    @Test
    fun `meals carry their first photo and a macros summary`() {
        val meal = listOf(
            record(
                1, templateId = 10, name = "Bagel", loggedAt = 1,
                images = listOf("a.jpg", "b.jpg"),
                nutrients = Nutrients(calories = 520, protein = 27.6f, carbs = 55f, fat = 19.2f),
            ),
            record(2, templateId = 20, name = "Tea", loggedAt = 0),
        ).toPastMeals()

        assertEquals("a.jpg", meal[0].imageFilename)
        assertEquals("520 kcal · P 28g · C 55g · F 19g", meal[0].macrosSummary)
        assertEquals(null, meal[1].imageFilename)
        assertEquals("", meal[1].macrosSummary)
    }

    @Test
    fun `every word must match, title matches first, then most recent`() {
        val meals = listOf(
            record(1, templateId = 10, name = "Plain bagel", loggedAt = 100),
            record(2, templateId = 20, name = "Lunch", description = "Smoked salmon bagel", loggedAt = 300),
            record(3, templateId = 30, name = "Smoked salmon bagel", loggedAt = 200),
            record(4, templateId = 40, name = "Soup", loggedAt = 400),
        ).toPastMeals()

        assertEquals(listOf(30L, 10L, 20L), filterPastMeals(meals, "BAGEL").map { it.templateId })
        assertEquals(listOf(30L, 20L), filterPastMeals(meals, "salmon  bagel").map { it.templateId })
        assertEquals(listOf(40L, 20L, 30L, 10L), filterPastMeals(meals, " ").map { it.templateId })
    }
}

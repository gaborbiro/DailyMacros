package dev.gaborbiro.dailymacros.features.modal.usecase

import dev.gaborbiro.dailymacros.features.modal.model.PastMeal
import dev.gaborbiro.dailymacros.repositories.common.model.Nutrients
import dev.gaborbiro.dailymacros.repositories.records.domain.RecordsRepository
import dev.gaborbiro.dailymacros.repositories.records.domain.model.Record
import javax.inject.Inject
import kotlin.math.roundToInt

/** Every meal logged before, once each, to log again as it was. */
class GetPastMealsUseCase @Inject constructor(
    private val recordsRepository: RecordsRepository,
) {

    suspend fun execute(): List<PastMeal> = recordsRepository.getRecords().toPastMeals()
}

/**
 * One [PastMeal] per meal, from its most recent log. Meals with the same title and description
 * (e.g. an edit that forked a copy) appear once, as the one logged last.
 */
internal fun List<Record>.toPastMeals(): List<PastMeal> =
    groupBy { it.template.dbId }
        .values
        .map { records -> records.maxBy { it.timestamp.instant } }
        .sortedByDescending { it.timestamp.instant }
        .distinctBy { it.template.name.trim().lowercase() to it.template.description.trim().lowercase() }
        .filter { it.template.name.isNotBlank() || it.template.description.isNotBlank() }
        .map { record ->
            val template = record.template
            PastMeal(
                templateId = template.dbId,
                caption = template.name.ifBlank { template.description }.trim(),
                titleText = template.name.lowercase(),
                searchText = "${template.name}\n${template.description}".lowercase(),
                imageFilename = template.imageFilenames.firstOrNull(),
                macrosSummary = template.nutrients.toSummary(),
                lastLoggedEpochMillis = record.timestamp.instant.toEpochMilliseconds(),
            )
        }

private fun Nutrients.toSummary(): String = listOfNotNull(
    calories?.let { "$it kcal" },
    protein?.let { "P ${it.roundToInt()}g" },
    carbs?.let { "C ${it.roundToInt()}g" },
    fat?.let { "F ${it.roundToInt()}g" },
).joinToString(" · ")

/**
 * The meals matching [query], best first: every word must appear in the meal's title or
 * description; meals whose title has every word come first, then the most recently logged.
 */
fun filterPastMeals(meals: List<PastMeal>, query: String): List<PastMeal> {
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return meals
        .filter { meal -> words.all { it in meal.searchText } }
        .sortedWith(
            compareBy<PastMeal> { meal -> if (words.all { it in meal.titleText }) 0 else 1 }
                .thenByDescending { it.lastLoggedEpochMillis }
        )
}

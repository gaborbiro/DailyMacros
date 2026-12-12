package dev.gaborbiro.dailymacros.features.modal.usecase

import dev.gaborbiro.dailymacros.features.modal.model.PastMeal
import dev.gaborbiro.dailymacros.repositories.records.domain.RecordsRepository
import dev.gaborbiro.dailymacros.repositories.records.domain.model.Record
import javax.inject.Inject

/** Every meal logged before, once each, most recently logged first. */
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
                imageFilenames = template.imageFilenames,
                lastLoggedEpochMillis = record.timestamp.instant.toEpochMilliseconds(),
            )
        }

/** The lowercased words of a search query; a blank query has none, and matches everything. */
internal fun searchWords(query: String): List<String> =
    query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * The meals matching [query], best first: every word must appear in the meal's title or
 * description; meals whose title has every word come first, then the most recently logged.
 */
fun filterPastMeals(meals: List<PastMeal>, query: String): List<PastMeal> {
    val words = searchWords(query)
    return meals
        .filter { meal -> words.all { it in meal.searchText } }
        .sortedWith(
            compareBy<PastMeal> { meal -> if (words.all { it in meal.titleText }) 0 else 1 }
                .thenByDescending { it.lastLoggedEpochMillis }
        )
}

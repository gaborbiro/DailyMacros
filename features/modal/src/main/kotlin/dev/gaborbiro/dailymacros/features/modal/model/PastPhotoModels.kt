package dev.gaborbiro.dailymacros.features.modal.model

/** A photo from an earlier meal that can be added to the meal being edited. */
data class PastPhoto(
    val filename: String,
    /** The title (or, for an untitled meal, the description) of the meal that used it last. */
    val caption: String,
    /** Titles of every meal that used it, most recent first. */
    val mealTitles: List<String>,
    /** Titles and descriptions of every meal that used it, lowercased, for search. */
    val searchText: String,
    /** The AI saw a label or packaging rather than the dish: the most reusable kind of photo. */
    val isPackagingShot: Boolean,
    val lastUsedEpochMillis: Long,
)

data class PastPhotoUiModel(
    val filename: String,
    val caption: String,
)

/** An earlier meal that can be logged again, as it was. */
data class PastMeal(
    val templateId: Long,
    /** The title, or, for an untitled meal, the description. */
    val caption: String,
    /** The meal's title, lowercased, for ranking title matches first. */
    val titleText: String,
    /** The meal's title and description, lowercased, for search. */
    val searchText: String,
    val imageFilename: String?,
    /** e.g. "520 kcal · P 32g · C 40g · F 18g"; empty when the meal hasn't been analysed. */
    val macrosSummary: String,
    val lastLoggedEpochMillis: Long,
)

data class PastMealUiModel(
    val templateId: Long,
    val caption: String,
    val macrosSummary: String,
    val imageFilename: String?,
)

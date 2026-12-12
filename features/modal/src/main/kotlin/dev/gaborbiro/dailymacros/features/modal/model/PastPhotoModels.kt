package dev.gaborbiro.dailymacros.features.modal.model

/** An earlier meal: its photos can be added to the meal being edited, or the meal opened to log it again. */
data class PastMeal(
    val templateId: Long,
    /** The title, or, for an untitled meal, the description. */
    val caption: String,
    /** The meal's title, lowercased, for ranking title matches first. */
    val titleText: String,
    /** The meal's title and description, lowercased, for search. */
    val searchText: String,
    val imageFilenames: List<String>,
    val lastLoggedEpochMillis: Long,
)

/** A past meal in the picker, with the photos that can still be added from it. */
data class PastMealUiModel(
    val templateId: Long,
    val caption: String,
    val photos: List<PastPhotoUiModel>,
)

data class PastPhotoUiModel(
    val filename: String,
    /** The meal it is shown under. */
    val caption: String,
)

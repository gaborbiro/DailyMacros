package dev.gaborbiro.dailymacros.features.modal.model

import androidx.compose.ui.text.input.TextFieldValue
import dev.gaborbiro.dailymacros.features.shared.model.NutrientsUiModel
import java.time.ZonedDateTime

data class ModalUiState(
    val rootDialog: DialogHandle? = null,
    val overlayDialog: DialogHandle? = null,
    val photoExportInProgress: Boolean = false,
    /**
     * Terminal close request. Held in state (not a one-shot event) so it is observed even when set
     * before the UI starts collecting — e.g. an action that logs and closes immediately on launch,
     * before composition subscribes. Null while the modal should stay open.
     */
    val closeSignal: CloseSignal? = null,
)

enum class CloseSignal {
    CLOSE,
    CLOSE_AND_REQUEST_NOTIFICATION_PERMISSION,
}

sealed class DialogHandle {
    data class ViewImageDialog(
        val title: String,
        val imageFilenames: List<String>,
        val initialPage: Int = 0,
    ) : DialogHandle()

    sealed class RecordDetailsDialog(
        open val titleHint: String,
        open val titleValidationError: String? = null,
        open val title: TextFieldValue,
        open val description: TextFieldValue,
        open val imageFilenames: List<String>,
        open val hasUnsavedEdits: Boolean = false,
    ) : DialogHandle() {

        data class Edit(
            override val title: TextFieldValue,
            override val titleHint: String,
            override val titleValidationError: String? = null,
            override val description: TextFieldValue,
            override val imageFilenames: List<String>,
            val showProgressIndicator: Boolean = false,
            val showRunAIButton: Boolean = false,
            val recognisedFood: RecognisedFood?,
            val pristineSnapshot: RecordDetailsPristineSnapshot,
            override val hasUnsavedEdits: Boolean = false,
            /** When the user started assembling this record — the record's saved timestamp, not save time. */
            val startedAt: ZonedDateTime,
        ) : RecordDetailsDialog(
            titleHint = titleHint,
            titleValidationError = titleValidationError,
            title = title,
            description = description,
            imageFilenames = imageFilenames,
        ) {
            override fun withTitleValidationError(titleValidationError: String?) =
                copy(titleValidationError = titleValidationError)

            override fun withTitle(title: TextFieldValue) = copy(title = title)
            override fun withDescription(description: TextFieldValue) =
                copy(description = description)
        }

        data class View(
            val recordId: Long,
            val templateDbId: Long,
            /** Source template for fork when opened from quick-pick template details (Add). */
            val variabilityAnchorTemplateDbId: Long,
            val nutrientBreakdown: NutrientBreakdownUiModel?,
            val compactNutrients: NutrientsUiModel,
            val showLoadingIndicator: Boolean = false,
            val allowEdit: Boolean,
            val isEditing: Boolean = false,
            override val titleHint: String,
            override val titleValidationError: String? = null,
            override val title: TextFieldValue,
            override val description: TextFieldValue,
            override val imageFilenames: List<String>,
            /** Keyed by filename; survives reorder so flags follow their photo on save. */
            val imageRepresentativeFlags: Map<String, Boolean?> = emptyMap(),
            /** Opened from quick-pick template “Details”; submit creates a new template + new record. */
            val openedFromTemplateDetailsOnly: Boolean = false,
            /** When non-null, template has other logged variants; combo is shown above the title field. */
            val variantPickerOptions: List<MealVariantPickerOption>? = null,
            /** Whether this template is shown as a Quick Pick (override or natural ranking). */
            val quickPickStarred: Boolean = false,
            val linkedRecordCountForTemplate: Int = 0,
            val pristineSnapshot: RecordDetailsPristineSnapshot,
            override val hasUnsavedEdits: Boolean = false,
            /** When the user started editing; used as the new record's timestamp for "log meal again with edits". */
            val editStartedAt: ZonedDateTime? = null,
            /** When this record actually happened; user-editable via [EditTimestampDialog]. */
            val timestamp: ZonedDateTime,
            /** Wall-clock hour a new food diary day begins; used to label [timestamp] as Today/Yesterday. */
            val diaryDayStartHour: Int = 0,
            /** Whether the "Something off?" description shortcut is offered under the AI's findings (logged meals only). */
            val allowCorrection: Boolean = false,
            /** The description shortcut uses normal editing, but saves without closing the dialog. */
            val editingFromCorrection: Boolean = false,
            /** Brief persistence step before analysis is handed to the background worker. */
            val isSavingEdits: Boolean = false,
            /** Whether saving the current edits sends the meal back to the AI. */
            val editsRequireAnalysis: Boolean = false,
        ) : RecordDetailsDialog(
            titleHint = titleHint,
            titleValidationError = titleValidationError,
            title = title,
            description = description,
            imageFilenames = imageFilenames,
        ) {
            override fun withTitleValidationError(titleValidationError: String?) =
                copy(titleValidationError = titleValidationError)

            override fun withTitle(title: TextFieldValue) = copy(title = title)
            override fun withDescription(description: TextFieldValue) =
                copy(description = description)
        }

        abstract fun withTitleValidationError(titleValidationError: String?): RecordDetailsDialog
        abstract fun withTitle(title: TextFieldValue): RecordDetailsDialog
        abstract fun withDescription(description: TextFieldValue): RecordDetailsDialog
    }

    data class ImageInput(val type: ImageInputType) : DialogHandle()

    /** Search among photos of earlier meals, to add them to the meal being edited without retaking them. */
    data class PastPhotoPicker(
        val query: TextFieldValue = TextFieldValue(),
        /** Matches for [query], best first. */
        val photos: List<PastPhotoUiModel> = emptyList(),
        val isLoading: Boolean = true,
        /** Whether there are any past photos at all, to tell an empty history from a search with no hits. */
        val hasPastPhotos: Boolean = false,
        /** In the order they were picked, which is the order they are added in. */
        val selectedFilenames: List<String> = emptyList(),
        /** Photos the meal still has room for. */
        val maxSelectable: Int,
        /** The photo opened full screen, or null when none is. */
        val previewFilename: String? = null,
        /**
         * Whether earlier meals are offered too, to log one again as it was. Only when creating a
         * meal: an existing meal can only borrow photos.
         */
        val includeMeals: Boolean = false,
        /** Matches for [query], best first. Empty unless [includeMeals]. */
        val meals: List<PastMealUiModel> = emptyList(),
        val hasPastMeals: Boolean = false,
        /** Opened to look up a meal rather than to add a photo: the search field takes focus. */
        val focusSearchOnOpen: Boolean = false,
        /** A meal tapped while the new meal already has content: asks before replacing it. */
        val mealPendingConfirmation: PastMealUiModel? = null,
    ) : DialogHandle()

    data class ConfirmSwitchTemplateDialog(
        val pendingTemplateId: Long,
    ) : DialogHandle()

    data class InfoDialog(val message: String) : DialogHandle()

    data class QuickPickWidgetConfirmDialog(
        val templateId: Long,
        val templateName: String,
        val dontShowAgain: Boolean = false,
    ) : DialogHandle()

    data class EditTimestampDialog(
        val recordId: Long,
        val timestamp: ZonedDateTime,
    ) : DialogHandle()
}

/** Baseline for unsaved detection on create-record [DialogHandle.RecordDetailsDialog.Edit]. */
fun recordDetailsEditPristineSnapshot(
    title: TextFieldValue,
    description: TextFieldValue,
    imageFilenames: List<String>,
) = RecordDetailsPristineSnapshot(
    templateDbId = 0L,
    title = title.text,
    description = description.text,
    imageFilenames = imageFilenames,
)


data class RecognisedFood(
    val title: String?,
    val warning: String?,
)

sealed class ImageInputType {
    data object Camera : ImageInputType()
    data object BrowseImages : ImageInputType()
}

data class NutrientBreakdownUiModel(
    /** The full breakdown, top to bottom, "of which" lines indented under their parent. */
    val nutrients: List<NutrientRowUiModel>,
    val notes: String?,
    val components: List<String> = emptyList(),
    /** Single-line rendition of [components] (e.g. "1 slice bread · ~1 tbsp marmalade") for the collapsed AI section. */
    val componentsSummary: String? = null,
    val hasDisplayableContent: Boolean = false,
    /** Whether the AI said what it read from the meal (notes or components), so the "What the AI inferred" section shows. */
    val hasAiInference: Boolean = false,
    /** What the collapsed AI section previews: [componentsSummary], or the notes when there are no components. */
    val aiInferencePreview: String = "",
    /** The preview shows the components, so the notes can only be reached by expanding the section. */
    val notesHiddenByPreview: Boolean = false,
)

/** One line of the expanded macros, e.g. "Protein · 6g · red bean paste, egg". */
data class NutrientRowUiModel(
    val kind: NutrientKind,
    val label: String,
    val amount: String,
    /** What contributes most to this nutrient, when the AI said and the amount is big enough to matter. */
    val sources: String? = null,
    /** 0 for a nutrient, 1 for "of which", 2 for "of which, of which" (added sugar under sugar). */
    val indent: Int = 0,
)

/** Which macro a row belongs to; the view picks its colour. */
enum class NutrientKind { CALORIES, PROTEIN, FAT, CARBS, SALT, FIBRE }

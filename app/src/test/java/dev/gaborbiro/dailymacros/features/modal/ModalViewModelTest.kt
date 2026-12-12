package dev.gaborbiro.dailymacros.features.modal

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import dev.gaborbiro.dailymacros.core.analytics.AnalyticsLogger
import dev.gaborbiro.dailymacros.data.image.domain.ImageStore
import dev.gaborbiro.dailymacros.features.modal.model.CloseSignal
import dev.gaborbiro.dailymacros.features.modal.model.DialogHandle
import dev.gaborbiro.dailymacros.features.modal.usecase.ApplyQuickPickOverrideAndReloadWidgetUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.BaseRecordsRepositoryStub
import dev.gaborbiro.dailymacros.features.modal.usecase.BuildRecordDetailsViewDialogUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.CreateRecordWithNewTemplateUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.CreateTemplateUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.LogMealFromTemplateUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.LogQuickPickMealUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.ExportImageToGalleryUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.FoodRecognitionUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.GetPastMealsUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.GetPastPhotosUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.GetRecordImageUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.GetTemplateImageUseCase
import dev.gaborbiro.dailymacros.features.shared.ListMealVariantsForTemplateUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.ModalRecordFixtures
import dev.gaborbiro.dailymacros.features.modal.usecase.ResolveFirstRecordIdForTemplateUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.SaveImageUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.SaveRecordEditsUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.ScheduleAnalysisIfTemplateIncompleteUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.UpdateRecordWithNewTemplateUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.ValidateCreateRecordUseCase
import dev.gaborbiro.dailymacros.features.modal.usecase.ValidateEditRecordUseCase
import dev.gaborbiro.dailymacros.features.shared.CreateRecordFromTemplateUseCase
import dev.gaborbiro.dailymacros.features.shared.ErrorUiMapper
import dev.gaborbiro.dailymacros.features.shared.ReportUserFacingErrorUseCase
import dev.gaborbiro.dailymacros.features.shared.mealreminders.MealReminderRefresher
import dev.gaborbiro.dailymacros.features.shared.TemplateUiMapper
import dev.gaborbiro.dailymacros.repositories.chatgpt.domain.ChatGPTRepository
import dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.FoodRecognitionRequest
import dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.FoodRecognitionResult
import dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.NutrientAnalysisResult
import dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.NutrientAnalysisRequest
import dev.gaborbiro.dailymacros.repositories.records.domain.RecordsRepository
import dev.gaborbiro.dailymacros.repositories.records.domain.model.MealComponent
import dev.gaborbiro.dailymacros.repositories.records.domain.model.PhotoUsage
import dev.gaborbiro.dailymacros.repositories.records.domain.model.Record
import dev.gaborbiro.dailymacros.repositories.records.domain.model.Template
import dev.gaborbiro.dailymacros.repositories.records.domain.model.TemplateImageUpdate
import dev.gaborbiro.dailymacros.repositories.records.domain.model.TemplateToSave
import dev.gaborbiro.dailymacros.repositories.common.model.Nutrients
import dev.gaborbiro.dailymacros.repositories.common.model.TopContributors
import dev.gaborbiro.dailymacros.repositories.common.model.ZonedInstant
import dev.gaborbiro.dailymacros.repositories.common.model.toZonedDateTime
import dev.gaborbiro.dailymacros.repositories.common.model.toZonedInstant
import dev.gaborbiro.dailymacros.repositories.settings.domain.SettingsRepository
import dev.gaborbiro.dailymacros.repositories.settings.domain.model.Target
import dev.gaborbiro.dailymacros.repositories.settings.domain.model.Targets
import dev.gaborbiro.dailymacros.test.WorkManagerTestSupport
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.ByteArrayInputStream
import java.io.File
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class ModalViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private val activeViewModels = mutableListOf<ModalViewModel>()

    @Before
    fun initWorkManager() {
        WorkManagerTestSupport.setUp(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        activeViewModels.forEach { it.viewModelScope.cancel() }
        activeViewModels.clear()
        WorkManagerTestSupport.tearDown(ApplicationProvider.getApplicationContext())
    }

    private class FakeImageStore : ImageStore {
        override suspend fun open(filename: String, thumbnail: Boolean) =
            ByteArrayInputStream(ByteArray(0))

        override suspend fun read(filename: String, thumbnail: Boolean) = null

        override suspend fun readScaled(filename: String, maxEdgePx: Int) = null

        override suspend fun write(filename: String, bitmap: Bitmap) = Unit

        override suspend fun delete(filename: String) = Unit
    }

    private class VmFakeChatGpt : ChatGPTRepository {
        override suspend fun recogniseFood(request: FoodRecognitionRequest) = FoodRecognitionResult(title = "X", error = null)

        override suspend fun analyseNutrients(request: NutrientAnalysisRequest): NutrientAnalysisResult =
            error("unused")

        override fun getDefaultFoodRecognitionPromptSegments() = emptyList<dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.PromptSegment>()
        override fun getDefaultNutrientAnalysisPromptSegments() = emptyList<dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.PromptSegment>()
        override fun getDefaultWeeklyInsightsPromptSegments() = emptyList<dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.PromptSegment>()
        override fun getDefaultOngoingWeekInsightsPromptSegments() = emptyList<dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.PromptSegment>()
        override suspend fun getWeeklyInsights(request: dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.WeeklyInsightsRequest): dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.WeeklyInsightsResult = error("unused")
        override suspend fun getOngoingInsights(request: dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.OngoingWeekInsightsRequest): dev.gaborbiro.dailymacros.repositories.chatgpt.domain.model.OngoingWeekInsightsResult = error("unused")
        override suspend fun validateApiKey(apiKey: String): Boolean = error("unused")
    }

    private val disabledTarget = Target(enabled = false)

    private var quickPickConfirmationEnabled = true

    private val testSettingsRepository = object : SettingsRepository {
        override fun getTargets(): Targets = Targets(
            calories = disabledTarget,
            protein = disabledTarget,
            salt = disabledTarget,
            fat = disabledTarget,
            carbs = disabledTarget,
            fibre = disabledTarget,
            ofWhichSaturated = disabledTarget,
            ofWhichSugar = disabledTarget,
        )

        override fun setTargets(targets: Targets) = Unit

        override fun getDiaryDayStartHour(): Int = 0

        override fun setDiaryDayStartHour(hourOfDay: Int) = Unit

        override fun getPromptCustomisations(): Map<String, String> = emptyMap()
        override fun setPromptCustomisations(values: Map<String, String>) = Unit
        override fun clearPromptCustomisations() = Unit
        override fun getPromptVersions(type: String) = emptyList<dev.gaborbiro.dailymacros.repositories.settings.domain.model.PromptVersion>()
        override fun savePromptVersion(type: String, customisations: Map<String, String>) = dev.gaborbiro.dailymacros.repositories.settings.domain.model.PromptVersion(1, 0L, emptyMap())
        override fun deletePromptVersion(version: Int) = Unit
        override fun getApiKeyOverride(): String? = null
        override fun setApiKeyOverride(key: String) = Unit
        override fun clearApiKeyOverride() = Unit
        override fun getQuickPickConfirmationEnabled() = quickPickConfirmationEnabled
    }

    private fun viewModel(
        repo: RecordsRepository = BaseRecordsRepositoryStub(),
        mealReminderRefresher: MealReminderRefresher = MealReminderRefresher { },
        applicationScope: CoroutineScope = CoroutineScope(testDispatcher),
    ): ModalViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val nutrients = TemplateUiMapper()
        val modalUiMapper = ModalUiMapper(nutrients)
        val buildDetails = BuildRecordDetailsViewDialogUseCase(modalUiMapper)
        val listMealVariants = ListMealVariantsForTemplateUseCase(
            recordsRepository = repo,
        )
        val createTemplate = CreateTemplateUseCase(repo)
        val createFromTemplate = CreateRecordFromTemplateUseCase(repo)
        val updateRec = UpdateRecordWithNewTemplateUseCase(repo, createTemplate)
        val scheduleAnalysis = ScheduleAnalysisIfTemplateIncompleteUseCase(app, repo)
        val imageStore = FakeImageStore()
        val reportUserFacingError = ReportUserFacingErrorUseCase(
            errorUiMapper = ErrorUiMapper(app),
            analyticsLogger = AnalyticsLogger(sinks = emptySet()),
        )
        return ModalViewModel(
            application = app,
            modalUiMapper = modalUiMapper,
            recordsRepository = repo,
            buildRecordDetailsViewDialogUseCase = buildDetails,
            resolveFirstRecordIdForTemplateUseCase = ResolveFirstRecordIdForTemplateUseCase(repo),
            listMealVariantsForTemplateUseCase = listMealVariants,
            settingsRepository = testSettingsRepository,
            createRecordFromTemplateUseCase = createFromTemplate,
            createTemplateUseCase = createTemplate,
            createRecordWithNewTemplateUseCase = CreateRecordWithNewTemplateUseCase(createTemplate, createFromTemplate),
            saveRecordEditsUseCase = SaveRecordEditsUseCase(app, repo, updateRec),
            scheduleAnalysisIfTemplateIncompleteUseCase = scheduleAnalysis,
            validateEditRecordUseCase = ValidateEditRecordUseCase(repo),
            validateCreateRecordUseCase = ValidateCreateRecordUseCase(),
            saveImageUseCase = SaveImageUseCase(app, imageStore, testSettingsRepository),
            getPastPhotosUseCase = GetPastPhotosUseCase(repo),
            getPastMealsUseCase = GetPastMealsUseCase(repo),
            exportImageToGalleryUseCase = ExportImageToGalleryUseCase(app, imageStore),
            getRecordImageUseCase = GetRecordImageUseCase(repo),
            getTemplateImageUseCase = GetTemplateImageUseCase(repo),
            foodRecognitionUseCase = FoodRecognitionUseCase(imageStore, VmFakeChatGpt(), testSettingsRepository),
            applyQuickPickOverrideAndReloadWidgetUseCase = ApplyQuickPickOverrideAndReloadWidgetUseCase(repo),
            logQuickPickMealUseCase = LogQuickPickMealUseCase(
                appContext = app,
                applicationScope = applicationScope,
                logMealFromTemplateUseCase = LogMealFromTemplateUseCase(createFromTemplate, scheduleAnalysis),
                reportUserFacingErrorUseCase = reportUserFacingError,
            ),
            reportUserFacingErrorUseCase = reportUserFacingError,
            mealReminderRefresher = mealReminderRefresher,
        ).also { activeViewModels.add(it) }
    }

    @Test
    fun `text deeplink opens empty edit dialog`() {
        val vm = viewModel()
        vm.onCreateRecordWithTextDeeplinkReceived()
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals("", root.title.text)
        assertTrue(root.imageFilenames.isEmpty())
        // Nothing to lose yet, so cancelling closes without asking.
        assertFalse(root.hasUnsavedEdits)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real ImageDecoder, which saving the shared photo uses.
    fun `photo shared into the app opens a new record that asks before discarding`() = runTest(testDispatcher) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val photo = File(app.cacheDir, "shared.png").apply {
            outputStream().use { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val vm = viewModel()
        vm.onImagesShared(listOf(Uri.fromFile(photo)))
        // Saving the photo hops to Dispatchers.IO, outside the test scheduler, so wait in real time.
        val root = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) {
                vm.uiState.first { it.rootDialog is DialogHandle.RecordDetailsDialog.Edit }
            }
        }.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals(1, root.imageFilenames.size)
        // Same as picking the photo after opening the dialog from the widget.
        assertTrue(root.hasUnsavedEdits)
        // Stops the AI food recognition queued after the photo arrived; it isn't under test here.
        vm.viewModelScope.cancel()
    }

    @Test
    fun `photo recognition details open a new record that asks before discarding`() {
        val vm = viewModel()
        vm.onPhotoRecognitionDetailsDeeplinkReceived(recognisedTitle = "Pasta", imageFilename = "pic.jpg")
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals("Pasta", root.title.text)
        assertEquals(listOf("pic.jpg"), root.imageFilenames)
        assertTrue(root.hasUnsavedEdits)
    }

    private class PastPhotosRepo(
        private val usages: List<PhotoUsage>,
    ) : BaseRecordsRepositoryStub() {
        val deleteRequests = mutableListOf<String>()
        override suspend fun getPhotoUsages() = usages
        override suspend fun deleteImageIfUnused(imageFilename: String): Boolean {
            deleteRequests += imageFilename
            return false
        }
    }

    private fun photoUsage(filename: String, title: String, lastUsed: Long) = PhotoUsage(
        filename = filename,
        mealTitle = title,
        mealDescription = "",
        isRepresentativeOfMeal = null,
        lastUsedEpochMillis = lastUsed,
    )

    @Test
    fun `past photos are searched and added to the new meal in the order picked`() {
        val repo = PastPhotosRepo(
            listOf(
                photoUsage("milk.jpg", "Granola with soy milk", lastUsed = 1),
                photoUsage("milk.jpg", "Porridge with soy milk", lastUsed = 2),
                photoUsage("latte.jpg", "Soy latte", lastUsed = 3),
                photoUsage("pasta.jpg", "Pasta", lastUsed = 4),
            )
        )
        val vm = viewModel(repo)
        vm.onCreateRecordWithTextDeeplinkReceived()
        // A title skips AI food recognition, which isn't under test here.
        vm.onTitleChanged(TextFieldValue("Granola"))

        vm.onAddImageFromPastTapped()
        var picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertFalse(picker.isLoading)
        assertTrue(picker.hasPastPhotos)
        // Each photo once, however many meals used it.
        assertEquals(listOf("pasta.jpg", "latte.jpg", "milk.jpg"), picker.photos.map { it.filename })
        assertEquals("Porridge with soy milk", picker.photos.last().caption)

        vm.onPastPhotoQueryChanged(TextFieldValue("soy"))
        picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertEquals(listOf("latte.jpg", "milk.jpg"), picker.photos.map { it.filename })

        vm.onPastPhotoToggled("milk.jpg")
        vm.onPastPhotoToggled("latte.jpg")
        vm.onPastPhotosConfirmed()

        assertNull(vm.uiState.value.overlayDialog)
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals(listOf("milk.jpg", "latte.jpg"), root.imageFilenames)

        // Photos already on the meal aren't offered again.
        vm.onAddImageFromPastTapped()
        picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertEquals(listOf("pasta.jpg"), picker.photos.map { it.filename })
        assertEquals(3, picker.maxSelectable)
    }

    @Test
    fun `past photo picker stops picking when the meal is full`() {
        val repo = PastPhotosRepo((1..6).map { photoUsage("$it.jpg", "Meal $it", lastUsed = it.toLong()) })
        val vm = viewModel(repo)
        vm.onPhotoRecognitionDetailsDeeplinkReceived(recognisedTitle = "Pasta", imageFilename = "pic.jpg")
        vm.onAddImageFromPastTapped()
        (1..6).forEach { vm.onPastPhotoToggled("$it.jpg") }
        val picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertEquals(listOf("1.jpg", "2.jpg", "3.jpg", "4.jpg"), picker.selectedFilenames)
    }

    @Test
    fun `a past photo can be previewed and picked from the preview`() {
        val vm = viewModel(PastPhotosRepo(listOf(photoUsage("a.jpg", "Soup", lastUsed = 1))))
        vm.onPhotoRecognitionDetailsDeeplinkReceived(recognisedTitle = "Pasta", imageFilename = "pic.jpg")
        vm.onAddImageFromPastTapped()
        vm.onPastPhotoPreviewTapped("a.jpg")
        assertEquals("a.jpg", (vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker).previewFilename)

        vm.onPastPhotoToggled("a.jpg")
        vm.onPastPhotoPreviewDismissed()
        val picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertNull(picker.previewFilename)
        assertEquals(listOf("a.jpg"), picker.selectedFilenames)
    }

    @Test
    fun `closing the past photo picker keeps the new meal open`() {
        val vm = viewModel(PastPhotosRepo(listOf(photoUsage("a.jpg", "Soup", lastUsed = 1))))
        vm.onPhotoRecognitionDetailsDeeplinkReceived(recognisedTitle = "Pasta", imageFilename = "pic.jpg")
        vm.onAddImageFromPastTapped()
        vm.onPastPhotoToggled("a.jpg")
        vm.onPastPhotoPickerDismissed()
        assertNull(vm.uiState.value.overlayDialog)
        assertNull(vm.uiState.value.closeSignal)
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals(listOf("pic.jpg"), root.imageFilenames)
    }

    @Test
    fun `discarding a new meal only deletes photos no other meal uses`() {
        val repo = PastPhotosRepo(listOf(photoUsage("milk.jpg", "Granola", lastUsed = 1)))
        val vm = viewModel(repo)
        vm.onPhotoRecognitionDetailsDeeplinkReceived(recognisedTitle = "Granola", imageFilename = "new.jpg")
        vm.onAddImageFromPastTapped()
        vm.onPastPhotoToggled("milk.jpg")
        vm.onPastPhotosConfirmed()

        vm.onDialogDismissRequested(vm.uiState.value.rootDialog!!)

        // The repository keeps milk.jpg: the earlier meal still uses it.
        assertEquals(listOf("new.jpg", "milk.jpg"), repo.deleteRequests)
        assertEquals(CloseSignal.CLOSE, vm.uiState.value.closeSignal)
    }

    /** Earlier meals to log again, and what gets logged or thrown away. */
    private class PastMealsRepo(
        private val records: List<Record>,
        private val usages: List<PhotoUsage> = emptyList(),
    ) : BaseRecordsRepositoryStub() {
        val loggedTemplateIds = mutableListOf<Long>()
        val deleteRequests = mutableListOf<String>()

        override suspend fun getRecords(since: kotlin.time.Instant?) = records
        override suspend fun getPhotoUsages() = usages
        override suspend fun getTemplate(templateId: Long) = records.first { it.template.dbId == templateId }.template

        override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
            loggedTemplateIds += templateId
            return 100L
        }

        override suspend fun deleteImageIfUnused(imageFilename: String): Boolean {
            deleteRequests += imageFilename
            return true
        }
    }

    private fun pastMealsRepo() = PastMealsRepo(
        listOf(
            ModalRecordFixtures.record(
                1L,
                ModalRecordFixtures.template(dbId = 10L, name = "Smoked salmon bagel", imageFilenames = listOf("salmon.jpg"))
                    .copy(nutrients = Nutrients(calories = 520)),
            ),
            ModalRecordFixtures.record(
                2L,
                ModalRecordFixtures.template(dbId = 20L, name = "Soup").copy(nutrients = Nutrients(calories = 200)),
            ),
        ),
        usages = listOf(photoUsage("salmon.jpg", "Smoked salmon bagel", lastUsed = 1)),
    )

    @Test
    fun `a past meal tapped on an empty new meal is logged straight away`() = runTest(testDispatcher) {
        val repo = pastMealsRepo()
        val vm = viewModel(repo)
        vm.onCreateRecordWithTextDeeplinkReceived()

        vm.onFindPastMealTapped()
        var picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertTrue(picker.includeMeals)
        assertTrue(picker.focusSearchOnOpen)
        assertTrue(picker.hasPastMeals)
        assertEquals(listOf(10L, 20L), picker.meals.map { it.templateId }.sorted())

        vm.onPastPhotoQueryChanged(TextFieldValue("bagel"))
        picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertEquals(listOf("Smoked salmon bagel"), picker.meals.map { it.caption })
        assertEquals("520 kcal", picker.meals.single().macrosSummary)
        assertEquals(listOf("salmon.jpg"), picker.photos.map { it.filename })

        vm.onPastMealTapped(10L)
        advanceUntilIdle()
        assertEquals(listOf(10L), repo.loggedTemplateIds)
        assertEquals(CloseSignal.CLOSE, vm.uiState.value.closeSignal)
        assertEquals("Meal logged", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `a past meal tapped on a new meal with content asks before replacing it`() = runTest(testDispatcher) {
        val repo = pastMealsRepo()
        val vm = viewModel(repo)
        vm.onPhotoRecognitionDetailsDeeplinkReceived(recognisedTitle = "Bagel", imageFilename = "new.jpg")

        vm.onAddImageFromPastTapped()
        vm.onPastMealTapped(10L)
        advanceUntilIdle()
        var picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertEquals(10L, picker.mealPendingConfirmation?.templateId)
        assertTrue(repo.loggedTemplateIds.isEmpty())

        // Keep editing: nothing is lost, the picker stays open.
        vm.onPastMealReplaceCancelled()
        picker = vm.uiState.value.overlayDialog as DialogHandle.PastPhotoPicker
        assertNull(picker.mealPendingConfirmation)
        assertNull(vm.uiState.value.closeSignal)
        assertEquals(listOf("new.jpg"), (vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit).imageFilenames)

        vm.onPastMealTapped(10L)
        vm.onPastMealReplaceConfirmed()
        advanceUntilIdle()
        assertEquals(listOf(10L), repo.loggedTemplateIds)
        assertEquals(listOf("new.jpg"), repo.deleteRequests)
        assertEquals(CloseSignal.CLOSE, vm.uiState.value.closeSignal)
    }

    @Test
    fun `template details button opens details for first record of template`() = runTest(testDispatcher) {
        val tpl = ModalRecordFixtures.template(dbId = 99L, name = "Snack")
        val rec = ModalRecordFixtures.record(3L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }

            override suspend fun getRecordsByTemplate(templateId: Long) =
                if (templateId == 99L) listOf(rec) else emptyList()

            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long): List<Long> =
                listOf(templateId)

            override suspend fun getTemplate(templateId: Long): Template =
                tpl.takeIf { it.dbId == templateId } ?: error("unexpected template $templateId")
        }
        val vm = viewModel(repo)
        vm.onTemplateDetailsButtonTapped(99L)
        advanceUntilIdle()
        val dlg = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals("Snack", dlg.title.text)
        assertTrue(dlg.openedFromTemplateDetailsOnly)
    }

    @Test
    fun `title change updates root edit state`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onCreateRecordWithTextDeeplinkReceived()
        vm.onTitleChanged(TextFieldValue("Hello"))
        advanceUntilIdle()
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals("Hello", root.title.text)
    }

    @Test
    fun `image reorder swaps photos in edit mode`() = runTest(testDispatcher) {
        val tpl = ModalRecordFixtures.template(
            dbId = 7L,
            name = "Soup",
            imageFilenames = listOf("a.jpg", "b.jpg", "c.jpg"),
        )
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getRecordsByTemplate(templateId: Long) = listOf(rec)
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
        }
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onRecordDetailsEditStarted()
        vm.onImageMoveRightTapped("a.jpg")
        advanceUntilIdle()
        var root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(listOf("b.jpg", "a.jpg", "c.jpg"), root.imageFilenames)
        vm.onImageMoveLeftTapped("c.jpg")
        advanceUntilIdle()
        root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(listOf("b.jpg", "c.jpg", "a.jpg"), root.imageFilenames)
        vm.onImageMoveLeftTapped("b.jpg")
        advanceUntilIdle()
        root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(listOf("b.jpg", "c.jpg", "a.jpg"), root.imageFilenames)
    }

    @Test
    fun `cancelling edit mode clears unsaved edits flag`() = runTest(testDispatcher) {
        val tpl = ModalRecordFixtures.template(
            dbId = 7L,
            name = "Soup",
            imageFilenames = listOf("a.jpg", "b.jpg"),
        )
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getRecordsByTemplate(templateId: Long) = listOf(rec)
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
        }
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onRecordDetailsEditStarted()
        vm.onImageDeleteTapped("a.jpg")
        advanceUntilIdle()
        var root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertTrue(root.hasUnsavedEdits)
        vm.onRecordDetailsEditCancelled()
        root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertFalse(root.isEditing)
        assertEquals(listOf("a.jpg", "b.jpg"), root.imageFilenames)
        assertFalse(root.hasUnsavedEdits)
    }

    @Test
    fun `add and analyze submit saves template and record before clearing dialog`() = runTest(testDispatcher) {
        var saveTemplateCalls = 0
        var saveRecordCalls = 0
        val repo = object : BaseRecordsRepositoryStub() {
            override suspend fun saveTemplate(templateToSave: TemplateToSave): Long {
                saveTemplateCalls++
                return 42L
            }

            override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
                saveRecordCalls++
                assertEquals(42L, templateId)
                return 99L
            }
        }
        val vm = viewModel(repo)
        vm.onCreateRecordWithTextDeeplinkReceived()
        vm.onTitleChanged(TextFieldValue("Lunch"))
        vm.onSubmitButtonTapped()
        advanceUntilIdle()
        assertEquals(1, saveTemplateCalls)
        assertEquals(1, saveRecordCalls)
        assertNull(vm.uiState.value.rootDialog)
    }

    @Test
    fun `submit uses the timestamp captured when record creation started, not when it's saved`() =
        runTest(testDispatcher) {
            var savedAt: ZonedInstant? = null
            val repo = object : BaseRecordsRepositoryStub() {
                override suspend fun saveTemplate(templateToSave: TemplateToSave) = 42L
                override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
                    savedAt = timestamp
                    return 99L
                }
            }
            val vm = viewModel(repo)
            vm.onCreateRecordWithTextDeeplinkReceived()
            val startedAt =
                (vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit).startedAt.toZonedInstant()
            // Simulate the app being backgrounded for a while between opening the create-record
            // screen and finally submitting it.
            Thread.sleep(50)
            vm.onTitleChanged(TextFieldValue("Lunch"))
            vm.onSubmitButtonTapped()
            advanceUntilIdle()
            assertEquals(startedAt, savedAt)
        }

    @Test
    fun `editing timestamp persists the new value and updates the dialog state`() = runTest(testDispatcher) {
        var updatedRecord: Record? = null
        val tpl = ModalRecordFixtures.template(dbId = 7L, name = "Soup")
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getRecordsByTemplate(templateId: Long) = listOf(rec)
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
            override suspend fun updateRecord(record: Record) {
                updatedRecord = record
            }
        }
        val refreshTriggers = mutableListOf<String>()
        val vm = viewModel(repo, mealReminderRefresher = { refreshTriggers += it })
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        val originalTimestamp =
            (vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View).timestamp
        vm.onEditTimestampTapped()
        advanceUntilIdle()
        val overlay = vm.uiState.value.overlayDialog as DialogHandle.EditTimestampDialog
        assertEquals(5L, overlay.recordId)
        assertEquals(originalTimestamp, overlay.timestamp)

        val newTimestamp = originalTimestamp.minusDays(1).withHour(8).withMinute(30)
        vm.onTimestampPicked(newTimestamp)
        advanceUntilIdle()

        assertEquals(newTimestamp, updatedRecord?.timestamp?.toZonedDateTime())
        assertEquals(5L, updatedRecord?.recordId)
        // Meal reminders re-plan straight away, since the meal may have moved to another slot.
        assertEquals(listOf("timestamp edit"), refreshTriggers)
        assertNull(vm.uiState.value.overlayDialog)
        assertEquals(
            newTimestamp,
            (vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View).timestamp,
        )
    }

    @Test
    fun `record details save with no edits closes without persisting`() = runTest(testDispatcher) {
        var updateRecordCalls = 0
        var updateTemplateCalls = 0
        val tpl = ModalRecordFixtures.template(dbId = 7L, name = "Soup")
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getRecordsByTemplate(templateId: Long) = listOf(rec)
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
            override suspend fun updateRecord(record: Record) {
                updateRecordCalls++
            }

            override suspend fun updateTemplate(
                templateId: Long,
                name: String?,
                description: String?,
                templateImages: List<TemplateImageUpdate>?,
                nutrients: Pair<Nutrients, TopContributors>?,
                notes: String?,
                mealComponents: List<MealComponent>?,
            ) {
                updateTemplateCalls++
            }
        }
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onRecordDetailsEditStarted()
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        assertEquals(0, updateRecordCalls)
        assertEquals(0, updateTemplateCalls)
        assertNull(vm.uiState.value.rootDialog)
    }

    @Test
    fun `log meal again from template details creates single record`() = runTest(testDispatcher) {
        var saveRecordCalls = 0
        val tpl = ModalRecordFixtures.template(dbId = 99L, name = "Snack").copy(
            nutrients = Nutrients(calories = 200),
        )
        val rec = ModalRecordFixtures.record(3L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun getRecordsByTemplate(templateId: Long) =
                if (templateId == 99L) listOf(rec) else emptyList()
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
            override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
                saveRecordCalls++
                assertEquals(99L, templateId)
                return 100L
            }
        }
        val vm = viewModel(repo)
        vm.onTemplateDetailsButtonTapped(99L)
        advanceUntilIdle()
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        assertEquals(1, saveRecordCalls)
        assertNull(vm.uiState.value.rootDialog)
    }

    @Test
    fun `add again without edits only logs from existing template`() = runTest(testDispatcher) {
        var saveTemplateCalls = 0
        var saveRecordCalls = 0
        val tpl = ModalRecordFixtures.template(dbId = 7L, name = "Soup").copy(
            nutrients = Nutrients(calories = 100),
        )
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getRecordsByTemplate(templateId: Long) = listOf(rec)
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
            override suspend fun saveTemplate(templateToSave: TemplateToSave): Long {
                saveTemplateCalls++
                return 99L
            }

            override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
                saveRecordCalls++
                assertEquals(7L, templateId)
                return 88L
            }
        }
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        assertEquals(0, saveTemplateCalls)
        assertEquals(1, saveRecordCalls)
        assertNull(vm.uiState.value.rootDialog)
    }

    @Test
    fun `add again without edits logs from template even when meal is unrecognised`() = runTest(testDispatcher) {
        var saveTemplateCalls = 0
        var saveRecordCalls = 0
        // Unrecognised meal: no title/macros yet. "Log meal again" must still duplicate it.
        val tpl = ModalRecordFixtures.template(dbId = 7L, name = "").copy(
            isPending = true,
        )
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun countRecordsForTemplate(templateId: Long) = 1
            override suspend fun getRecordsByTemplate(templateId: Long) = listOf(rec)
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
            override suspend fun getTemplate(templateId: Long) = tpl
            override suspend fun saveTemplate(templateToSave: TemplateToSave): Long {
                saveTemplateCalls++
                return 99L
            }

            override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
                saveRecordCalls++
                assertEquals(7L, templateId)
                return 88L
            }
        }
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        assertEquals(0, saveTemplateCalls)
        assertEquals(1, saveRecordCalls)
        assertNull(vm.uiState.value.rootDialog)
    }

    /** A quick pick's meal, already analysed (so logging it schedules no analysis), counting what gets logged. */
    private class QuickPickRepo : BaseRecordsRepositoryStub() {
        val loggedTemplateIds = mutableListOf<Long>()
        private val tpl = ModalRecordFixtures.template(dbId = 99L, name = "Snack").copy(
            nutrients = Nutrients(calories = 200),
        )

        override suspend fun getTemplate(templateId: Long) = tpl

        override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
            loggedTemplateIds += templateId
            return 100L
        }
    }

    @Test
    fun `quick pick with confirmation off logs the meal and closes before returning`() = runTest(testDispatcher) {
        quickPickConfirmationEnabled = false
        val repo = QuickPickRepo()
        val vm = viewModel(repo)
        vm.onQuickPickWidgetConfirmDeeplinkReceived(99L, "Snack")
        // Closed synchronously, so ModalActivity can finish before its window is drawn.
        assertEquals(CloseSignal.CLOSE, vm.uiState.value.closeSignal)
        assertNull(vm.uiState.value.rootDialog)
        advanceUntilIdle()
        assertEquals(listOf(99L), repo.loggedTemplateIds)
        assertEquals("Meal logged", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `quick pick with confirmation on logs the meal only once log again is tapped`() = runTest(testDispatcher) {
        val repo = QuickPickRepo()
        val vm = viewModel(repo)
        vm.onQuickPickWidgetConfirmDeeplinkReceived(99L, "Snack")
        assertTrue(vm.uiState.value.rootDialog is DialogHandle.QuickPickWidgetConfirmDialog)
        assertNull(vm.uiState.value.closeSignal)
        assertTrue(repo.loggedTemplateIds.isEmpty())

        vm.onQuickPickWidgetLogAgainTapped()
        advanceUntilIdle()
        assertEquals(CloseSignal.CLOSE, vm.uiState.value.closeSignal)
        assertEquals(listOf(99L), repo.loggedTemplateIds)
        assertEquals("Meal logged", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `quick pick meal still gets logged after the screen's scope is cancelled`() = runTest(testDispatcher) {
        quickPickConfirmationEnabled = false
        val repo = QuickPickRepo()
        // Doesn't run launched work until the scheduler advances, unlike the screen's dispatcher.
        val applicationScope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val vm = viewModel(repo, applicationScope = applicationScope)
        vm.onQuickPickWidgetConfirmDeeplinkReceived(99L, "Snack")
        // The Activity finishes straight away, which clears the ViewModel.
        vm.viewModelScope.cancel()
        assertTrue(repo.loggedTemplateIds.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf(99L), repo.loggedTemplateIds)
    }

    /** A single-variant meal whose records can be re-pointed at a new template (as re-analysis does). */
    private class ReanalysisRepo(
        initial: Record,
    ) : BaseRecordsRepositoryStub() {
        val records = MutableStateFlow(initial)
        val savedTemplates = mutableListOf<TemplateToSave>()

        override fun observe(recordId: Long) = records
        override suspend fun get(recordId: Long) = records.value.takeIf { it.recordId == recordId }
        override suspend fun countRecordsForTemplate(templateId: Long) = 1
        override suspend fun getRecordsByTemplate(templateId: Long) = listOf(records.value)
        override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(templateId)
        override suspend fun getTemplate(templateId: Long) = when (templateId) {
            records.value.template.dbId -> records.value.template
            42L -> ModalRecordFixtures.template(dbId = 42L, name = savedTemplates.last().name)
                .copy(description = savedTemplates.last().description)
            else -> error("unexpected template $templateId")
        }

        override suspend fun saveTemplate(templateToSave: TemplateToSave): Long {
            savedTemplates += templateToSave
            return 42L
        }

        override suspend fun updateRecord(record: Record) {
            records.value = record
        }
    }

    private fun analysedSoup() = ModalRecordFixtures.record(
        5L,
        ModalRecordFixtures.template(dbId = 7L, name = "Soup", description = "Lentil").copy(
            nutrients = Nutrients(calories = 300),
        ),
    )

    @Test
    fun `macros updates keep the timestamp editor open and confirming preserves the new macros`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onEditTimestampTapped()
        val editor = vm.uiState.value.overlayDialog as DialogHandle.EditTimestampDialog

        repo.records.value = repo.records.value.let { it.copy(template = it.template.copy(isPending = true)) }
        advanceUntilIdle()
        assertTrue(editor === vm.uiState.value.overlayDialog)
        assertTrue((vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View).showLoadingIndicator)

        repo.records.value = repo.records.value.let {
            it.copy(template = it.template.copy(isPending = false, nutrients = Nutrients(calories = 250)))
        }
        advanceUntilIdle()
        assertTrue(editor === vm.uiState.value.overlayDialog)
        val refreshed = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertFalse(refreshed.showLoadingIndicator)
        assertEquals("250kcal", refreshed.compactNutrients.calories)
        assertNull(vm.uiState.value.closeSignal)

        val picked = editor.timestamp.minusDays(1).withHour(8).withMinute(30)
        vm.onTimestampPicked(picked)
        advanceUntilIdle()
        assertNull(vm.uiState.value.overlayDialog)
        assertEquals(picked, repo.records.value.timestamp.toZonedDateTime())
        assertEquals(250, repo.records.value.template.nutrients?.calories)
        val saved = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(picked, saved.timestamp)
        assertEquals("250kcal", saved.compactNutrients.calories)
    }

    @Test
    fun `timestamp editor can be cancelled after macros arrive without closing meal details`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onEditTimestampTapped()
        val editor = vm.uiState.value.overlayDialog as DialogHandle.EditTimestampDialog

        repo.records.value = repo.records.value.let {
            it.copy(template = it.template.copy(nutrients = Nutrients(calories = 250)))
        }
        advanceUntilIdle()
        assertTrue(editor === vm.uiState.value.overlayDialog)

        vm.onDialogDismissRequested(editor)
        assertNull(vm.uiState.value.overlayDialog)
        assertNull(vm.uiState.value.closeSignal)
        val details = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(editor.timestamp, details.timestamp)
        assertEquals(editor.timestamp, repo.records.value.timestamp.toZonedDateTime())
        assertEquals("250kcal", details.compactNutrients.calories)
    }

    @Test
    fun `description shortcut opens the editor at a new line without marking it dirty`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()

        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertTrue(root.allowCorrection)
        assertTrue(root.isEditing)
        assertTrue(root.editingFromCorrection)
        assertEquals("Lentil\n", root.description.text)
        assertEquals(TextRange(root.description.text.length), root.description.selection)
        assertFalse(root.hasUnsavedEdits)
        assertFalse(root.editsRequireAnalysis)
        assertTrue(repo.savedTemplates.isEmpty())
    }

    @Test
    fun `saving from the description shortcut uses the rewritten description and keeps the dialog open`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil, no cream"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()

        assertEquals(1, repo.savedTemplates.size)
        assertEquals("Soup", repo.savedTemplates.single().name)
        assertEquals("Lentil, no cream", repo.savedTemplates.single().description)
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(42L, root.templateDbId)
        assertEquals("Lentil, no cream", root.description.text)
        assertFalse(root.isEditing)
        assertFalse(root.editingFromCorrection)
        assertFalse(root.isSavingEdits)
        assertFalse(root.hasUnsavedEdits)
        assertTrue(root.showLoadingIndicator)
        assertNull(vm.uiState.value.closeSignal)
    }

    @Test
    fun `re-analysis shows analyzing until the worker has finished with the meal`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil\nSmall bowl"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()

        fun details() = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View

        // Forked template, not yet picked up by the worker: no results, not marked pending.
        assertTrue(details().showLoadingIndicator)
        val forked = repo.records.value
        repo.records.value = forked.copy(template = forked.template.copy(isPending = true))
        advanceUntilIdle()
        assertTrue(details().showLoadingIndicator)
        repo.records.value = forked.copy(
            template = forked.template.copy(isPending = false, nutrients = Nutrients(calories = 250)),
        )
        advanceUntilIdle()
        assertFalse(details().showLoadingIndicator)
        assertEquals("250kcal", details().compactNutrients.calories)
    }

    @Test
    fun `closing after submitting a correction leaves the queued analysis running and never reopens the dialog`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil, small bowl"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertFalse(root.hasUnsavedEdits)

        vm.onDialogDismissRequested(root)
        assertNull(vm.uiState.value.rootDialog)
        assertEquals(CloseSignal.CLOSE, vm.uiState.value.closeSignal)
        assertTrue(analysisQueuedFor(5L))
        val forked = repo.records.value
        repo.records.value = forked.copy(template = forked.template.copy(isPending = true))
        advanceUntilIdle()
        repo.records.value = forked.copy(template = forked.template.copy(nutrients = Nutrients(calories = 250)))
        advanceUntilIdle()
        assertNull(vm.uiState.value.rootDialog)
    }

    @Test
    fun `cancelling a correction restores the description and ordinary editing mode`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Changed description"))
        assertTrue((vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View).hasUnsavedEdits)
        vm.onRecordDetailsEditCancelled()
        var root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals("Lentil", root.description.text)
        assertFalse(root.hasUnsavedEdits)
        assertFalse(root.isEditing)
        assertFalse(root.editingFromCorrection)
        assertTrue(repo.savedTemplates.isEmpty())

        vm.onRecordDetailsEditStarted()
        root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertTrue(root.isEditing)
        assertFalse(root.editingFromCorrection)
        assertEquals("Lentil", root.description.text)
    }

    @Test
    fun `failed validation keeps correction edits available for retry`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil, small bowl"))
        vm.onTitleChanged(TextFieldValue(""))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertTrue(root.isEditing)
        assertTrue(root.editingFromCorrection)
        assertTrue(root.hasUnsavedEdits)
        assertFalse(root.isSavingEdits)
        assertEquals("Lentil, small bowl", root.description.text)
        assertEquals("Title cannot be empty", root.titleValidationError)
        assertTrue(repo.savedTemplates.isEmpty())

        vm.onTitleChanged(TextFieldValue("Soup"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        assertEquals("Lentil, small bowl", repo.savedTemplates.single().description)
        assertFalse((vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View).isEditing)
    }

    @Test
    fun `description edits through the shortcut keep the existing length limit`() = runTest(testDispatcher) {
        val longDescription = "x".repeat(250)
        val repo = ReanalysisRepo(
            ModalRecordFixtures.record(5L, ModalRecordFixtures.template(dbId = 7L, description = longDescription)),
        )
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue(longDescription + "\nabcdefgh"))
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals(longDescription + "\nabcde", root.description.text)
        assertEquals(256, root.description.text.length)
        assertTrue(root.hasUnsavedEdits)
    }

    @Test
    fun `dictated title is appended to what's already typed`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onCreateRecordWithTextDeeplinkReceived()
        vm.onTitleChanged(TextFieldValue("Porridge "))
        vm.onTitleSpoken("with blueberries")
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals("Porridge with blueberries", root.title.text)
    }

    @Test
    fun `dictated description starts an empty field with a capital`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onCreateRecordWithTextDeeplinkReceived()
        vm.onDescriptionSpoken(" two eggs on toast ")
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.Edit
        assertEquals("Two eggs on toast", root.description.text)
    }

    @Test
    fun `dictation in the shortcut edits the description with its existing length limit`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(
            ModalRecordFixtures.record(5L, ModalRecordFixtures.template(dbId = 7L, description = "x".repeat(250))),
        )
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionSpoken("abcdefgh")
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertEquals("x".repeat(250) + " abcde", root.description.text)
        assertTrue(root.hasUnsavedEdits)
        assertTrue(root.editsRequireAnalysis)
    }

    @Test
    fun `quick pick details do not enter the description correction flow`() = runTest(testDispatcher) {
        val repo = ReanalysisRepo(analysedSoup())
        val vm = viewModel(repo)
        vm.onTemplateDetailsButtonTapped(7L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil\nSmall bowl"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        val root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertFalse(root.allowCorrection)
        assertFalse(root.isEditing)
        assertFalse(root.editingFromCorrection)
        assertEquals("Lentil", root.description.text)
        assertTrue(repo.savedTemplates.isEmpty())
    }

    @Test
    fun `editing the title marks the update as one that re-analyzes, reordering photos doesn't`() = runTest(testDispatcher) {
        val tpl = ModalRecordFixtures.template(dbId = 7L, name = "Soup", imageFilenames = listOf("a.jpg", "b.jpg"))
        val repo = ReanalysisRepo(ModalRecordFixtures.record(5L, tpl))
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onRecordDetailsEditStarted()
        vm.onImageMoveRightTapped("a.jpg")
        var root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertTrue(root.hasUnsavedEdits)
        assertFalse(root.editsRequireAnalysis)
        vm.onTitleChanged(TextFieldValue("Stew"))
        root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertTrue(root.editsRequireAnalysis)
        vm.onRecordDetailsEditCancelled()
        root = vm.uiState.value.rootDialog as DialogHandle.RecordDetailsDialog.View
        assertFalse(root.editsRequireAnalysis)
    }

    @Test
    fun `varied family save with edits updates shared template in place`() = runTest(testDispatcher) {
        var updateTemplateCalls = 0
        val tpl = ModalRecordFixtures.template(dbId = 7L, name = "Soup")
        val tplOther = ModalRecordFixtures.template(dbId = 8L, name = "Other")
        val rec = ModalRecordFixtures.record(5L, tpl)
        val repo = object : BaseRecordsRepositoryStub() {
            override fun observe(recordId: Long) = flowOf(rec)
            override suspend fun get(recordId: Long) = rec.takeIf { it.recordId == recordId }
            override suspend fun getRecordsByTemplate(templateId: Long) = when (templateId) {
                7L -> listOf(rec, rec.copy(recordId = 6L))
                8L -> listOf(ModalRecordFixtures.record(9L, tplOther))
                else -> emptyList()
            }

            override suspend fun countRecordsForTemplate(templateId: Long): Int =
                getRecordsByTemplate(templateId).size
            override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) = listOf(7L, 8L)
            override suspend fun getTemplate(templateId: Long) = when (templateId) {
                7L -> tpl
                8L -> tplOther
                else -> error("unexpected $templateId")
            }
            override suspend fun updateTemplate(
                templateId: Long,
                name: String?,
                description: String?,
                templateImages: List<TemplateImageUpdate>?,
                nutrients: Pair<Nutrients, TopContributors>?,
                notes: String?,
                mealComponents: List<MealComponent>?,
            ) {
                updateTemplateCalls++
                assertEquals(7L, templateId)
                assertEquals("Stew", name)
            }
        }
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onRecordDetailsEditStarted()
        vm.onTitleChanged(TextFieldValue("Stew"))
        advanceUntilIdle()
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        assertEquals(1, updateTemplateCalls)
        assertNull(vm.uiState.value.rootDialog)
    }

    // Saving edits and re-analysis: which template gets written and whether the AI runs again.

    /** Whether a nutrient analysis is queued for [recordId], under the unique work name NutrientAnalysisWorker uses. */
    private fun analysisQueuedFor(recordId: Long): Boolean =
        WorkManager.getInstance(ApplicationProvider.getApplicationContext<Application>())
            .getWorkInfosForUniqueWork("nutrient_analysis_$recordId").get()
            .any { !it.state.isFinished }

    /**
     * A logged meal whose writes are recorded. With [otherVariant], the meal has another logged variant
     * (record 9), so edits go to the shared template in place.
     */
    private class MealEditsRepo(
        initial: Record,
        private val otherVariant: Template? = null,
    ) : BaseRecordsRepositoryStub() {
        data class TemplateUpdate(
            val templateId: Long,
            val name: String?,
            val description: String?,
            val templateImages: List<TemplateImageUpdate>?,
        )

        private val ownTemplate = initial.template
        val records = MutableStateFlow(initial)
        val savedTemplates = mutableListOf<TemplateToSave>()
        val templateUpdates = mutableListOf<TemplateUpdate>()
        val loggedTemplateIds = mutableListOf<Long>()

        override fun observe(recordId: Long) = records
        override suspend fun get(recordId: Long) = records.value.takeIf { it.recordId == recordId }
        override suspend fun getRecordsByTemplate(templateId: Long) =
            if (templateId == records.value.template.dbId) {
                listOf(records.value)
            } else if (otherVariant != null && templateId == otherVariant.dbId) {
                listOf(ModalRecordFixtures.record(9L, otherVariant))
            } else {
                emptyList()
            }

        override suspend fun countRecordsForTemplate(templateId: Long) = getRecordsByTemplate(templateId).size
        override suspend fun getTemplateIdsInSameVariantFamily(templateId: Long) =
            listOfNotNull(ownTemplate.dbId, otherVariant?.dbId)

        override suspend fun getTemplate(templateId: Long) =
            if (templateId == ownTemplate.dbId) {
                ownTemplate
            } else if (otherVariant != null && templateId == otherVariant.dbId) {
                otherVariant
            } else if (templateId == 42L) {
                val saved = savedTemplates.last()
                ModalRecordFixtures.template(
                    dbId = 42L,
                    name = saved.name,
                    description = saved.description,
                    imageFilenames = saved.imageFilenames,
                )
            } else {
                error("unexpected template $templateId")
            }

        override suspend fun saveTemplate(templateToSave: TemplateToSave): Long {
            savedTemplates += templateToSave
            return 42L
        }

        override suspend fun saveRecord(templateId: Long, timestamp: ZonedInstant): Long {
            loggedTemplateIds += templateId
            return 88L
        }

        override suspend fun updateRecord(record: Record) {
            records.value = record
        }

        override suspend fun updateTemplate(
            templateId: Long,
            name: String?,
            description: String?,
            templateImages: List<TemplateImageUpdate>?,
            nutrients: Pair<Nutrients, TopContributors>?,
            notes: String?,
            mealComponents: List<MealComponent>?,
        ) {
            templateUpdates += TemplateUpdate(templateId, name, description, templateImages)
        }
    }

    private fun loggedSoup(nutrients: Nutrients = Nutrients(calories = 300), isPending: Boolean = false) =
        ModalRecordFixtures.record(
            5L,
            ModalRecordFixtures.template(
                dbId = 7L,
                name = "Soup",
                description = "Lentil",
                imageFilenames = listOf("a.jpg", "b.jpg"),
            ).copy(nutrients = nutrients, isPending = isPending),
        )

    private fun soupVariant() = ModalRecordFixtures.template(dbId = 8L, name = "Soup with bread")

    private fun TestScope.openForEditing(repo: MealEditsRepo): ModalViewModel {
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onRecordDetailsEditStarted()
        return vm
    }

    private fun TestScope.save(vm: ModalViewModel) {
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        assertNull(vm.uiState.value.rootDialog)
    }

    @Test
    fun `saving a new title gives the meal its own template and re-analyzes it`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = openForEditing(repo)
        vm.onTitleChanged(TextFieldValue("Stew "))
        save(vm)
        val saved = repo.savedTemplates.single()
        assertEquals("Stew", saved.name)
        assertEquals("Lentil", saved.description)
        assertEquals(listOf("a.jpg", "b.jpg"), saved.imageFilenames)
        assertEquals(7L, saved.parentTemplateId)
        assertEquals(42L, repo.records.value.template.dbId)
        assertTrue(repo.templateUpdates.isEmpty())
        assertTrue(analysisQueuedFor(5L))
    }

    @Test
    fun `saving a new description gives the meal its own template and re-analyzes it`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = openForEditing(repo)
        vm.onDescriptionChanged(TextFieldValue(" Lentil, no cream"))
        save(vm)
        assertEquals("Lentil, no cream", repo.savedTemplates.single().description)
        assertTrue(analysisQueuedFor(5L))
    }

    @Test
    fun `saving reordered photos updates the template in place without re-analysis`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = openForEditing(repo)
        vm.onImageMoveRightTapped("a.jpg")
        save(vm)
        assertEquals(
            listOf(
                MealEditsRepo.TemplateUpdate(
                    templateId = 7L,
                    name = "Soup",
                    description = "Lentil",
                    templateImages = listOf(TemplateImageUpdate("b.jpg", null), TemplateImageUpdate("a.jpg", null)),
                ),
            ),
            repo.templateUpdates,
        )
        assertTrue(repo.savedTemplates.isEmpty())
        assertFalse(analysisQueuedFor(5L))
    }

    @Test
    fun `saving with a photo removed gives the meal its own template and re-analyzes it`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = openForEditing(repo)
        vm.onImageDeleteTapped("a.jpg")
        save(vm)
        assertEquals(listOf("b.jpg"), repo.savedTemplates.single().imageFilenames)
        assertTrue(repo.templateUpdates.isEmpty())
        assertTrue(analysisQueuedFor(5L))
    }

    /** Whitespace around the wording isn't new content: the meal keeps its template, and with it its nutrients. */
    private fun assertSavedInPlaceWithoutReanalysis(repo: MealEditsRepo) {
        assertEquals(
            listOf(
                MealEditsRepo.TemplateUpdate(
                    templateId = 7L,
                    name = "Soup",
                    description = "Lentil",
                    templateImages = listOf(TemplateImageUpdate("a.jpg", null), TemplateImageUpdate("b.jpg", null)),
                ),
            ),
            repo.templateUpdates,
        )
        assertTrue(repo.savedTemplates.isEmpty())
        assertEquals(7L, repo.records.value.template.dbId)
        assertFalse(analysisQueuedFor(5L))
        assertFalse(analysisQueuedFor(9L))
    }

    @Test
    fun `saving a whitespace-only title change keeps the meal's template without re-analysis`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup())
            val vm = openForEditing(repo)
            vm.onTitleChanged(TextFieldValue("Soup "))
            save(vm)
            assertSavedInPlaceWithoutReanalysis(repo)
        }

    @Test
    fun `saving a whitespace-only description change keeps the meal's template without re-analysis`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup())
            val vm = openForEditing(repo)
            vm.onDescriptionChanged(TextFieldValue("Lentil "))
            save(vm)
            assertSavedInPlaceWithoutReanalysis(repo)
        }

    @Test
    fun `saving a whitespace-only title change on a meal with logged variants doesn't re-analyze`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup(), otherVariant = soupVariant())
            val vm = openForEditing(repo)
            vm.onTitleChanged(TextFieldValue(" Soup"))
            save(vm)
            assertSavedInPlaceWithoutReanalysis(repo)
        }

    @Test
    fun `saving a whitespace-only description change on a meal with logged variants doesn't re-analyze`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup(), otherVariant = soupVariant())
            val vm = openForEditing(repo)
            vm.onDescriptionChanged(TextFieldValue("Lentil\n"))
            save(vm)
            assertSavedInPlaceWithoutReanalysis(repo)
        }

    @Test
    fun `saving a whitespace-only title change with a photo removed still re-analyzes`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = openForEditing(repo)
        vm.onTitleChanged(TextFieldValue("Soup "))
        vm.onImageDeleteTapped("a.jpg")
        save(vm)
        val saved = repo.savedTemplates.single()
        assertEquals("Soup", saved.name)
        assertEquals(listOf("b.jpg"), saved.imageFilenames)
        assertEquals(42L, repo.records.value.template.dbId)
        assertTrue(repo.templateUpdates.isEmpty())
        assertTrue(analysisQueuedFor(5L))
    }

    @Test
    fun `saving a whitespace-only title change with a photo removed on a meal with logged variants still re-analyzes`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup(), otherVariant = soupVariant())
            val vm = openForEditing(repo)
            vm.onTitleChanged(TextFieldValue("Soup "))
            vm.onImageDeleteTapped("a.jpg")
            save(vm)
            val update = repo.templateUpdates.single()
            assertEquals("Soup", update.name)
            assertEquals(listOf("b.jpg"), update.templateImages?.map { it.filename })
            assertTrue(repo.savedTemplates.isEmpty())
            assertTrue(analysisQueuedFor(5L))
        }

    @Test
    fun `saving new wording on a meal with logged variants updates the shared template and re-analyzes it`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup(), otherVariant = soupVariant())
            val vm = openForEditing(repo)
            vm.onDescriptionChanged(TextFieldValue("Lentil, no cream"))
            save(vm)
            val update = repo.templateUpdates.single()
            assertEquals(7L, update.templateId)
            assertEquals("Soup", update.name)
            assertEquals("Lentil, no cream", update.description)
            assertEquals(listOf("a.jpg", "b.jpg"), update.templateImages?.map { it.filename })
            assertTrue(repo.savedTemplates.isEmpty())
            // One run on the shared template covers every log of it.
            assertTrue(analysisQueuedFor(5L))
            assertFalse(analysisQueuedFor(9L))
        }

    @Test
    fun `saving reordered photos on a meal with logged variants updates the shared template without re-analysis`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup(), otherVariant = soupVariant())
            val vm = openForEditing(repo)
            vm.onImageMoveRightTapped("a.jpg")
            save(vm)
            assertEquals(listOf("b.jpg", "a.jpg"), repo.templateUpdates.single().templateImages?.map { it.filename })
            assertTrue(repo.savedTemplates.isEmpty())
            assertFalse(analysisQueuedFor(5L))
        }

    @Test
    fun `editing only the timestamp neither writes the template nor re-analyzes`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onEditTimestampTapped()
        vm.onTimestampPicked(ZonedDateTime.of(2024, 1, 1, 8, 30, 0, 0, ModalRecordFixtures.zone))
        advanceUntilIdle()
        assertEquals(7L, repo.records.value.template.dbId)
        assertTrue(repo.savedTemplates.isEmpty())
        assertTrue(repo.templateUpdates.isEmpty())
        assertFalse(analysisQueuedFor(5L))
    }

    @Test
    fun `updating through the description shortcut queues a nutrient analysis for the meal`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil\nSmall bowl"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        val saved = repo.savedTemplates.single()
        assertEquals("Soup", saved.name)
        assertEquals("Lentil\nSmall bowl", saved.description)
        assertEquals(listOf("a.jpg", "b.jpg"), saved.imageFilenames)
        assertTrue(analysisQueuedFor(5L))
    }

    @Test
    fun `updating through the description shortcut keeps logged variants on their shared template`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup(), otherVariant = soupVariant())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onCorrectionEditStarted()
        vm.onDescriptionChanged(TextFieldValue("Lentil\nSmall bowl"))
        vm.onSaveDetailsTapped()
        advanceUntilIdle()
        val update = repo.templateUpdates.single()
        assertEquals(7L, update.templateId)
        assertEquals("Soup", update.name)
        assertEquals("Lentil\nSmall bowl", update.description)
        assertTrue(repo.savedTemplates.isEmpty())
        assertTrue(analysisQueuedFor(5L))
    }

    @Test
    fun `log again without edits queues analysis for the new log when the meal isn't analysed`() =
        runTest(testDispatcher) {
            val repo = MealEditsRepo(loggedSoup(nutrients = Nutrients(), isPending = true))
            val vm = viewModel(repo)
            vm.onRecordDetailsButtonTapped(5L)
            advanceUntilIdle()
            vm.onSaveAndAddDetailsTapped()
            advanceUntilIdle()
            assertEquals(listOf(7L), repo.loggedTemplateIds)
            assertTrue(analysisQueuedFor(88L))
            assertFalse(analysisQueuedFor(5L))
        }

    @Test
    fun `log again without edits queues analysis when the meal has no calories yet`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup(nutrients = Nutrients(protein = 10f)))
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        assertTrue(analysisQueuedFor(88L))
    }

    @Test
    fun `log again without edits doesn't queue analysis for an analysed meal`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = viewModel(repo)
        vm.onRecordDetailsButtonTapped(5L)
        advanceUntilIdle()
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        assertEquals(listOf(7L), repo.loggedTemplateIds)
        assertFalse(analysisQueuedFor(88L))
    }

    @Test
    fun `log again with edits logs a new variant and analyzes it`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup())
        val vm = openForEditing(repo)
        vm.onTitleChanged(TextFieldValue("Stew"))
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        val saved = repo.savedTemplates.single()
        assertEquals("Stew", saved.name)
        assertEquals(7L, saved.parentTemplateId)
        assertEquals(listOf(42L), repo.loggedTemplateIds)
        assertEquals(7L, repo.records.value.template.dbId)
        assertTrue(analysisQueuedFor(88L))
        assertFalse(analysisQueuedFor(5L))
    }

    @Test
    fun `quick pick details log again queues analysis when the meal isn't analysed`() = runTest(testDispatcher) {
        val repo = MealEditsRepo(loggedSoup(nutrients = Nutrients(), isPending = true))
        val vm = viewModel(repo)
        vm.onTemplateDetailsButtonTapped(7L)
        advanceUntilIdle()
        vm.onSaveAndAddDetailsTapped()
        advanceUntilIdle()
        assertEquals(listOf(7L), repo.loggedTemplateIds)
        assertTrue(analysisQueuedFor(88L))
    }

    @Test
    fun `quick pick log queues analysis when the meal isn't analysed`() = runTest(testDispatcher) {
        quickPickConfirmationEnabled = false
        val repo = MealEditsRepo(loggedSoup(nutrients = Nutrients(), isPending = true))
        val vm = viewModel(repo)
        vm.onQuickPickWidgetConfirmDeeplinkReceived(7L, "Soup")
        advanceUntilIdle()
        assertEquals(listOf(7L), repo.loggedTemplateIds)
        assertTrue(analysisQueuedFor(88L))
    }

    @Test
    fun `quick pick log doesn't queue analysis for an analysed meal`() = runTest(testDispatcher) {
        quickPickConfirmationEnabled = false
        val repo = MealEditsRepo(loggedSoup())
        val vm = viewModel(repo)
        vm.onQuickPickWidgetConfirmDeeplinkReceived(7L, "Soup")
        advanceUntilIdle()
        assertEquals(listOf(7L), repo.loggedTemplateIds)
        assertFalse(analysisQueuedFor(88L))
    }
}

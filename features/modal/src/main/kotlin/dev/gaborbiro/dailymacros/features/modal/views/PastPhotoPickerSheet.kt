package dev.gaborbiro.dailymacros.features.modal.views

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.gaborbiro.dailymacros.features.common.views.LocalImage
import dev.gaborbiro.dailymacros.features.common.views.ViewPreviewContext
import dev.gaborbiro.dailymacros.features.modal.R
import dev.gaborbiro.dailymacros.features.modal.model.DialogHandle
import dev.gaborbiro.dailymacros.features.modal.model.PastMealUiModel
import dev.gaborbiro.dailymacros.features.modal.model.PastPhotoUiModel
import kotlinx.coroutines.delay

/**
 * Search among photos of earlier meals and pick some to add to the meal being edited. When creating
 * a meal, earlier meals are offered too, above the photos, to log one again as it was.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PastPhotoPickerSheet(
    dialogHandle: DialogHandle.PastPhotoPicker,
    onQueryChanged: (TextFieldValue) -> Unit,
    onPhotoToggled: (String) -> Unit,
    onPreviewTapped: (String) -> Unit,
    onPreviewDismissed: () -> Unit,
    onAddTapped: () -> Unit,
    onMealTapped: (Long) -> Unit,
    onMealReplaceConfirmed: () -> Unit,
    onMealReplaceCancelled: () -> Unit,
    onDismissRequested: () -> Unit,
) {
    ModalBottomSheet(
        containerColor = MaterialTheme.colorScheme.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        onDismissRequest = onDismissRequested,
    ) {
        PastPhotoPickerContent(
            modifier = Modifier
                .fillMaxHeight(0.9f)
                .imePadding(),
            dialogHandle = dialogHandle,
            onQueryChanged = onQueryChanged,
            onPhotoToggled = onPhotoToggled,
            onPreviewTapped = onPreviewTapped,
            onAddTapped = onAddTapped,
            onMealTapped = onMealTapped,
            onCloseTapped = onDismissRequested,
        )
    }
    dialogHandle.mealPendingConfirmation?.let { meal ->
        AlertDialog(
            onDismissRequest = onMealReplaceCancelled,
            title = { Text(stringResource(R.string.past_meals_replace_title)) },
            text = { Text(stringResource(R.string.past_meals_replace_message, meal.caption)) },
            confirmButton = {
                TextButton(onClick = onMealReplaceConfirmed) {
                    Text(stringResource(R.string.past_meals_replace_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onMealReplaceCancelled) {
                    Text(stringResource(R.string.meal_details_switch_variant_cancel))
                }
            },
        )
    }
    dialogHandle.previewFilename?.let { filename ->
        PastPhotoPreview(
            photos = dialogHandle.photos,
            initialFilename = filename,
            selectedFilenames = dialogHandle.selectedFilenames,
            onPhotoToggled = onPhotoToggled,
            onDismissRequested = onPreviewDismissed,
        )
    }
}

@Composable
private fun PastPhotoPickerContent(
    dialogHandle: DialogHandle.PastPhotoPicker,
    onQueryChanged: (TextFieldValue) -> Unit,
    onPhotoToggled: (String) -> Unit,
    onPreviewTapped: (String) -> Unit,
    onAddTapped: () -> Unit,
    onMealTapped: (Long) -> Unit,
    onCloseTapped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchFocusRequester = remember { FocusRequester() }
    if (dialogHandle.focusSearchOnOpen) {
        LaunchedEffect(Unit) {
            delay(100)
            searchFocusRequester.requestFocus()
        }
    }
    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCloseTapped) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.past_photos_close_cd),
                )
            }
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(
                    if (dialogHandle.includeMeals) R.string.past_meals_and_photos_title else R.string.past_photos_title
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            val selectedCount = dialogHandle.selectedFilenames.size
            Button(
                enabled = selectedCount > 0,
                onClick = onAddTapped,
            ) {
                Text(
                    if (selectedCount > 0) {
                        stringResource(R.string.past_photos_add_count, selectedCount)
                    } else {
                        stringResource(R.string.past_photos_add)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(searchFocusRequester),
            value = dialogHandle.query,
            onValueChange = onQueryChanged,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.past_photos_search_hint)) },
            leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (dialogHandle.query.text.isNotEmpty()) {
                    IconButton(onClick = { onQueryChanged(TextFieldValue()) }) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = stringResource(R.string.past_photos_clear_search_cd),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                dialogHandle.isLoading -> CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 32.dp),
                )

                !dialogHandle.hasPastPhotos && !dialogHandle.hasPastMeals -> EmptyMessage(
                    stringResource(
                        if (dialogHandle.includeMeals) R.string.past_meals_empty else R.string.past_photos_empty
                    )
                )

                dialogHandle.photos.isEmpty() && dialogHandle.meals.isEmpty() -> EmptyMessage(
                    stringResource(
                        if (dialogHandle.includeMeals) R.string.past_meals_no_matches else R.string.past_photos_no_matches,
                        dialogHandle.query.text.trim(),
                    )
                )

                else -> LazyVerticalGrid(
                    modifier = Modifier.fillMaxSize(),
                    columns = GridCells.Adaptive(minSize = 100.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    if (dialogHandle.meals.isNotEmpty()) {
                        pastMealsSection(
                            meals = dialogHandle.meals,
                            // Typing a new search collapses the list again.
                            query = dialogHandle.query.text,
                            onMealTapped = onMealTapped,
                        )
                        if (dialogHandle.photos.isNotEmpty()) {
                            sectionHeader(R.string.past_photos_section_header)
                        }
                    }
                    items(dialogHandle.photos, key = { it.filename }) { photo ->
                        PastPhotoTile(
                            photo = photo,
                            selectionNumber = dialogHandle.selectedFilenames.indexOf(photo.filename) + 1,
                            onTapped = { onPhotoToggled(photo.filename) },
                            onPreviewTapped = { onPreviewTapped(photo.filename) },
                        )
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.sectionHeader(textRes: Int) {
    item(key = "header-$textRes", span = { GridItemSpan(maxLineSpan) }) {
        Text(
            modifier = Modifier.padding(top = 4.dp),
            text = stringResource(textRes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Full-width rows, unlike the photo tiles below them, so a meal doesn't read as a photo: tapping one
 * logs the whole meal again. The first few show; the rest are a tap away.
 */
private fun LazyGridScope.pastMealsSection(
    meals: List<PastMealUiModel>,
    query: String,
    onMealTapped: (Long) -> Unit,
) {
    sectionHeader(R.string.past_meals_section_header)
    item(key = "meals", span = { GridItemSpan(maxLineSpan) }) {
        var expanded by remember(query) { mutableStateOf(false) }
        val shown = if (expanded) meals else meals.take(COLLAPSED_MEAL_COUNT)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { meal ->
                PastMealRow(meal = meal, onTapped = { onMealTapped(meal.templateId) })
            }
            val hidden = meals.size - shown.size
            if (hidden > 0) {
                TextButton(onClick = { expanded = true }) {
                    Text(pluralStringResource(R.plurals.past_meals_show_more, hidden, hidden))
                }
            }
        }
    }
}

@Composable
private fun PastMealRow(
    meal: PastMealUiModel,
    onTapped: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onTapped,
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (meal.imageFilename != null) {
                    LocalImage(
                        name = meal.imageFilename,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        contentDescription = meal.caption,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = meal.caption,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meal.macrosSummary.isNotEmpty()) {
                    Text(
                        text = meal.macrosSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = stringResource(R.string.past_meals_log_again),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Tapping picks the photo, like in the system photo picker. The expand button in the corner, or a
 * long press anywhere, opens it full screen instead, to read a label before picking it.
 *
 * @param selectionNumber the photo's position among the picked ones (they are added in that order),
 * or 0 when it isn't picked
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PastPhotoTile(
    photo: PastPhotoUiModel,
    selectionNumber: Int,
    onTapped: () -> Unit,
    onPreviewTapped: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val selected = selectionNumber > 0
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier.combinedClickable(
            onClick = onTapped,
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onPreviewTapped()
            },
            onLongClickLabel = stringResource(R.string.past_photos_preview_cd),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.06f),
                    shape = shape,
                ),
        ) {
            LocalImage(
                name = photo.filename,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                contentDescription = photo.caption,
                maxEdgePx = TILE_IMAGE_MAX_EDGE_PX,
            )
            IconButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(40.dp),
                onClick = onPreviewTapped,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        modifier = Modifier.size(16.dp),
                        imageVector = Icons.Filled.OpenInFull,
                        contentDescription = stringResource(R.string.past_photos_preview_cd),
                        tint = Color.White,
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = selectionNumber.toString(),
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        if (photo.caption.isNotEmpty()) {
            Text(
                modifier = Modifier.padding(top = 4.dp),
                text = photo.caption,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A past photo full screen, zoomable to read its label, swipeable through the search results, with a
 * button to pick the photo on show.
 */
@Composable
private fun PastPhotoPreview(
    photos: List<PastPhotoUiModel>,
    initialFilename: String,
    selectedFilenames: List<String>,
    onPhotoToggled: (String) -> Unit,
    onDismissRequested: () -> Unit,
) {
    if (photos.isEmpty()) return
    Dialog(
        onDismissRequest = onDismissRequested,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pagerState = rememberPagerState(
            initialPage = photos.indexOfFirst { it.filename == initialFilename }.coerceAtLeast(0),
            pageCount = { photos.size },
        )
        var currentPageZoomed by remember { mutableStateOf(false) }
        val current = photos[pagerState.currentPage.coerceIn(0, photos.lastIndex)]
        val selectionNumber = selectedFilenames.indexOf(current.filename) + 1

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.9f)),
        ) {
            HorizontalPager(
                modifier = Modifier.fillMaxSize(),
                state = pagerState,
                key = { photos[it].filename },
                beyondViewportPageCount = 1,
                userScrollEnabled = !currentPageZoomed,
            ) { page ->
                LazyZoomableImage(
                    imageFilename = photos[page].filename,
                    contentDescription = photos[page].caption,
                    onZoomChanged = { scale ->
                        if (page == pagerState.currentPage) currentPageZoomed = scale > 1f
                    },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismissRequested) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.past_photos_preview_close_cd),
                        tint = Color.White,
                    )
                }
                Text(
                    modifier = Modifier.weight(1f),
                    text = current.caption,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val toggle = { onPhotoToggled(current.filename) }
            val buttonModifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
            if (selectionNumber > 0) {
                Button(modifier = buttonModifier, onClick = toggle) {
                    Icon(
                        modifier = Modifier.size(18.dp),
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.past_photos_preview_selected, selectionNumber))
                }
            } else {
                OutlinedButton(
                    modifier = buttonModifier,
                    onClick = toggle,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.4f),
                        contentColor = Color.White,
                    ),
                ) {
                    Text(stringResource(R.string.past_photos_preview_select))
                }
            }
        }
    }
}

@Composable
private fun EmptyMessage(text: String) {
    Text(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp, start = 16.dp, end = 16.dp),
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

private const val COLLAPSED_MEAL_COUNT = 3

/** Tiles are at most about 140dp wide; this keeps them sharp up to ~3.5x screen density. */
private const val TILE_IMAGE_MAX_EDGE_PX = 480

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PastPhotoPickerPreview() {
    ViewPreviewContext {
        PastPhotoPickerContent(
            modifier = Modifier.height(480.dp),
            dialogHandle = DialogHandle.PastPhotoPicker(
                query = TextFieldValue("soy"),
                photos = listOf(
                    PastPhotoUiModel("1", "Granola with soy milk"),
                    PastPhotoUiModel("2", "Porridge with soy milk and banana"),
                    PastPhotoUiModel("3", "Soy latte"),
                ),
                isLoading = false,
                hasPastPhotos = true,
                selectedFilenames = listOf("2"),
                maxSelectable = 4,
            ),
            onQueryChanged = {},
            onPhotoToggled = {},
            onPreviewTapped = {},
            onAddTapped = {},
            onMealTapped = {},
            onCloseTapped = {},
        )
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PastPhotoPickerWithMealsPreview() {
    ViewPreviewContext {
        PastPhotoPickerContent(
            modifier = Modifier.height(640.dp),
            dialogHandle = DialogHandle.PastPhotoPicker(
                query = TextFieldValue("bagel"),
                photos = listOf(
                    PastPhotoUiModel("1", "Chicken avo bagel"),
                    PastPhotoUiModel("2", "Plain bagel"),
                ),
                isLoading = false,
                hasPastPhotos = true,
                maxSelectable = 5,
                includeMeals = true,
                hasPastMeals = true,
                meals = listOf(
                    PastMealUiModel(1, "Cucumber and smoked salmon bagel", "520 kcal · P 28g · C 55g · F 19g", "3"),
                    PastMealUiModel(2, "Avocado bagel sandwich", "610 kcal · P 14g · C 62g · F 31g", null),
                    PastMealUiModel(3, "Plain bagel", "", "2"),
                    PastMealUiModel(4, "Bagel with home made turkey", "480 kcal", null),
                ),
            ),
            onQueryChanged = {},
            onPhotoToggled = {},
            onPreviewTapped = {},
            onAddTapped = {},
            onMealTapped = {},
            onCloseTapped = {},
        )
    }
}

@Preview
@Composable
private fun PastPhotoPickerNoMatchesPreview() {
    ViewPreviewContext {
        PastPhotoPickerContent(
            modifier = Modifier.height(240.dp),
            dialogHandle = DialogHandle.PastPhotoPicker(
                query = TextFieldValue("kombucha"),
                isLoading = false,
                hasPastPhotos = true,
                maxSelectable = 5,
            ),
            onQueryChanged = {},
            onPhotoToggled = {},
            onPreviewTapped = {},
            onAddTapped = {},
            onMealTapped = {},
            onCloseTapped = {},
        )
    }
}

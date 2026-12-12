package dev.gaborbiro.dailymacros.features.modal.views

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.gaborbiro.dailymacros.features.modal.R

/** Logging a past meal opened from the picker throws away the new meal waiting underneath. */
@Composable
internal fun ConfirmReplaceDraftDialog(
    mealTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.past_meals_replace_title)) },
        text = { Text(stringResource(R.string.past_meals_replace_message, mealTitle)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.past_meals_replace_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.meal_details_action_cancel))
            }
        },
    )
}

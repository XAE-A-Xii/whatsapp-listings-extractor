package com.privacy.whatsappdecryptor.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.privacy.whatsappdecryptor.core.inventory.InventoryWindow.FIFTEEN_DAYS
import com.privacy.whatsappdecryptor.core.inventory.InventoryWindow.MAX_DAYS
import com.privacy.whatsappdecryptor.core.inventory.InventoryWindow.MIN_DAYS
import com.privacy.whatsappdecryptor.core.inventory.InventoryWindow.ONE_MONTH
import com.privacy.whatsappdecryptor.ui.fold.Fold6CoverPreview
import com.privacy.whatsappdecryptor.ui.fold.Fold6InnerPreview
import com.privacy.whatsappdecryptor.ui.theme.Spacing
import com.privacy.whatsappdecryptor.ui.theme.WhatsAppDecryptorTheme


/**
 * Stateless segmented picker for selecting the rolling scan window (15 days, 1 month, or custom 1–90 days).
 */
@Composable
fun ScanWindowPicker(
    selectedDays: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomDialog by remember { mutableStateOf(false) }

    val isCustomSelected = selectedDays != FIFTEEN_DAYS && selectedDays != ONE_MONTH
    val options = listOf(
        "15 days",
        "1 month",
        if (isCustomSelected) "Custom · ${selectedDays}d" else "Custom"
    )
    val selectedIndex = when (selectedDays) {
        FIFTEEN_DAYS -> 0
        ONE_MONTH -> 1
        else -> 2
    }

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selectedIndex,
                onClick = {
                    when (index) {
                        0 -> onSelect(FIFTEEN_DAYS)
                        1 -> onSelect(ONE_MONTH)
                        2 -> showCustomDialog = true
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                // Omit the default checkmark icon so all three labels fit inside the 369 dp cover card without clipping.
                icon = {},
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }

    if (showCustomDialog) {
        CustomDaysDialog(
            initialDays = selectedDays,
            onConfirm = { days ->
                showCustomDialog = false
                onSelect(days)
            },
            onDismiss = { showCustomDialog = false }
        )
    }
}

/**
 * Modal dialog allowing the user to enter a custom rolling scan window between 1 and 90 days.
 */
@Composable
fun CustomDaysDialog(
    initialDays: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var daysText by remember(initialDays) {
        mutableStateOf(if (initialDays in MIN_DAYS..MAX_DAYS) initialDays.toString() else "")
    }
    val validDays = daysText.toLongOrNull()?.takeIf { it in MIN_DAYS..MAX_DAYS }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Custom scan window",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            OutlinedTextField(
                value = daysText,
                onValueChange = { input ->
                    daysText = input.filter { it.isDigit() }.take(2)
                },
                label = { Text("Days") },
                supportingText = { Text("1–90 days") },
                isError = daysText.isNotEmpty() && validDays == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { validDays?.let(onConfirm) }
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { validDays?.let(onConfirm) },
                enabled = validDays != null
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ScanWindowPickerPreviewContent() {
    WhatsAppDecryptorTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                ScanWindowPicker(
                    selectedDays = FIFTEEN_DAYS,
                    onSelect = {},
                    modifier = Modifier.fillMaxWidth()
                )
                ScanWindowPicker(
                    selectedDays = ONE_MONTH,
                    onSelect = {},
                    modifier = Modifier.fillMaxWidth()
                )
                ScanWindowPicker(
                    selectedDays = 45L,
                    onSelect = {},
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Fold6CoverPreview
@Composable
private fun ScanWindowPickerCoverPreview() {
    ScanWindowPickerPreviewContent()
}

@Fold6InnerPreview
@Composable
private fun ScanWindowPickerInnerPreview() {
    ScanWindowPickerPreviewContent()
}

@Composable
private fun CustomDaysDialogPreviewContent() {
    WhatsAppDecryptorTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            CustomDaysDialog(
                initialDays = 45L,
                onConfirm = {},
                onDismiss = {}
            )
        }
    }
}

@Fold6CoverPreview
@Composable
private fun CustomDaysDialogCoverPreview() {
    CustomDaysDialogPreviewContent()
}

@Fold6InnerPreview
@Composable
private fun CustomDaysDialogInnerPreview() {
    CustomDaysDialogPreviewContent()
}

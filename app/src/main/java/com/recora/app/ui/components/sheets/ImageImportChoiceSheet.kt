package com.recora.app.ui.components.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.recora.app.R
import com.recora.app.importer.ImportChoice

/**
 * Lets the user decide how a multi-image selection becomes memories.
 *
 * The sheet only offers the choices that make sense for the current flow, so
 * editing an existing memory can never spawn a batch of new memories.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageImportChoiceSheet(
    imageCount: Int,
    choices: List<ImportChoice>,
    groupTitle: String = stringResource(R.string.import_choice_group_title),
    groupDescription: String = stringResource(R.string.import_choice_group_desc),
    separateTitle: String = stringResource(R.string.import_choice_separate_title),
    separateDescription: String = stringResource(R.string.import_choice_separate_desc),
    sharedNoteHint: Boolean = true,
    onSelect: (ImportChoice) -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .navigationBarsPadding()
    ) {
        Text(
            text = stringResource(R.string.import_choice_title, imageCount),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(bottom = 16.dp)
        )

        choices.forEach { choice ->
            val title = when (choice) {
                ImportChoice.GROUP -> groupTitle
                ImportChoice.SEPARATE -> separateTitle
            }
            val description = when (choice) {
                ImportChoice.GROUP -> groupDescription
                ImportChoice.SEPARATE -> separateDescription
            }
            val icon = when (choice) {
                ImportChoice.GROUP -> Icons.Default.Collections
                ImportChoice.SEPARATE -> Icons.Default.ViewCarousel
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clickable { onSelect(choice) }
                    .testTag("import_choice_${choice.name.lowercase()}")
                    .semantics { role = Role.Button }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (sharedNoteHint && ImportChoice.SEPARATE in choices) {
            Text(
                text = stringResource(R.string.import_choice_shared_note_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        TextButton(
            onClick = onCancel,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("import_choice_cancel")
        ) {
            Text(stringResource(R.string.common_cancel))
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

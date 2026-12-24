package app.marmalade.stt.ui.screen

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.marmalade.stt.R
import app.marmalade.stt.data.SpeechPrefs
import app.marmalade.stt.speech.OwnVocabularyCounts
import app.marmalade.stt.ui.components.MarmaladeTextButton
import app.marmalade.stt.ui.components.SettingsSwitchRow
import app.marmalade.stt.util.launchPicker

/**
 * Settings → Speech → Own vocabulary: the switch, offered only for an engine that supports it
 * ([app.marmalade.stt.install.SttEngineDescriptor.ownVocabulary]; otherwise greyed out, saying so), and while it
 * is on, how many entries each source gives ([counts]) with Import list, Remove list and Refresh.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OwnVocabularyRows(
    prefs: SpeechPrefs,
    counts: OwnVocabularyCounts?,
    onOwnVocabularyChange: (Boolean) -> Unit,
    onImport: (Uri) -> Unit,
    onRemoveList: () -> Unit,
    onRefresh: () -> Unit,
) {
    val engine = prefs.activeEngine
    val supported = engine.ownVocabulary
    SettingsSwitchRow(
        label = stringResource(R.string.settings_own_vocabulary),
        supporting = listOfNotNull(
            stringResource(R.string.settings_own_vocabulary_desc),
            if (supported) null else stringResource(R.string.settings_own_vocabulary_unsupported, engine.displayName),
        ).joinToString("\n"),
        checked = supported && prefs.ownVocabulary,
        onCheckedChange = onOwnVocabularyChange,
        enabled = supported,
    )
    if (!supported || !prefs.ownVocabulary) return

    val context = LocalContext.current
    val pickList = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(onImport) }
    Column(modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp)) {
        if (counts != null) {
            Text(
                text = listOf(
                    stringResource(R.string.settings_own_vocabulary_dictionary_count, counts.dictionary),
                    if (counts.hasImported) {
                        stringResource(R.string.settings_own_vocabulary_list_count, counts.imported)
                    } else {
                        stringResource(R.string.settings_own_vocabulary_no_list)
                    },
                ).joinToString("\n"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MarmaladeTextButton(onClick = { launchPicker(context) { pickList.launch(arrayOf("text/*")) } }) {
                Text(stringResource(R.string.settings_own_vocabulary_import))
            }
            MarmaladeTextButton(onClick = onRemoveList, enabled = counts?.hasImported == true) {
                Text(stringResource(R.string.settings_own_vocabulary_remove))
            }
            MarmaladeTextButton(onClick = onRefresh) {
                Text(stringResource(R.string.settings_own_vocabulary_refresh))
            }
        }
    }
}

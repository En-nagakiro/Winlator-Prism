package com.winlator.cmod.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr

@Composable
internal fun CodecsSettings(
    decoder: String,
    software: Boolean,
    onDecoder: (String) -> Unit,
    onSoftware: (Boolean) -> Unit,
    showSoftwareToggle: Boolean = true
) {
    val entries = stringArrayResource(R.array.builtin_decoder_entries).toList()
    SettingsCard {
        Text(
            stringResource(R.string.codecs),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        SettingChoice(
            stringResource(R.string.builtin_decoder),
            entries[if (decoder == "ffmpeg") 1 else 0],
            entries,
            hint = uiStr(R.string.prism_adv_hint_decoder)
        ) {
            onDecoder(if (entries.indexOf(it) == 1) "ffmpeg" else "gstreamer")
        }
        if (showSoftwareToggle) {
            SettingsDivider()
            SettingToggle(
                stringResource(R.string.software_decoding),
                software,
                hint = uiStr(R.string.prism_adv_hint_soft_decode),
                onChanged = onSoftware
            )
        }
    }
}

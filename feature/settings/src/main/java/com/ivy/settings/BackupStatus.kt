package com.ivy.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.ivy.design.system.JvyExportLabel
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal data class SavedWalletBackup(val savedAt: Instant, val name: String?) {
    fun encode() = "$savedAt\n${name.orEmpty()}"

    companion object {
        fun decode(value: String?): SavedWalletBackup? {
            val fields = value?.split('\n', limit = 2) ?: return null
            if (fields.size != 2) return null
            return runCatching { SavedWalletBackup(Instant.parse(fields[0]), fields[1].takeIf(String::isNotBlank)) }.getOrNull()
        }
    }
}

@Composable
internal fun BackupStatus(
    lastBackup: SavedWalletBackup?,
    connectedToGoogle: Boolean,
    saving: Boolean,
    failed: Boolean,
    onBackup: () -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = JvySpacing.Group), shape = JvyShapes.Card) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Text(stringResource(R.string.wallet_backups_title), style = JvyTypography.SectionTitle)
            Text(stringResource(R.string.wallet_backups_manual), style = JvyTypography.Supporting)
            if (connectedToGoogle) {
                Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_google_sign_in), contentDescription = null, tint = Color.Unspecified)
                    Text(stringResource(R.string.wallet_backups_google), style = JvyTypography.Supporting)
                }
            }
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (lastBackup == null) {
                    Text(stringResource(R.string.wallet_backups_none), style = JvyTypography.Supporting)
                } else {
                    val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                        .withLocale(LocalConfiguration.current.locales[0])
                        .withZone(ZoneId.systemDefault()).format(lastBackup.savedAt)
                    Text(stringResource(R.string.wallet_backups_last_saved, date), style = JvyTypography.Supporting)
                    lastBackup.name?.let { Text(it, style = JvyTypography.Supporting) }
                }
                if (failed) Text(stringResource(R.string.wallet_backups_failed), style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.error)
            }
            JvyOutlinedButton(onBackup, enabled = !saving) {
                JvyExportLabel(stringResource(if (saving) R.string.wallet_backups_saving else com.ivy.ui.R.string.backup_data))
            }
        }
    }
}

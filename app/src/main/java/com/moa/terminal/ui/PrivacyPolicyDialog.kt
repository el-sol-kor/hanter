package com.moa.terminal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.moa.terminal.MoaViewModel
import com.moa.terminal.R
import com.moa.terminal.data.AppLanguage

/**
 * Options, user guide, and privacy policy dialog. Places language and WakeLock timeout options at
 * the top of the scrollable body, followed by the guide and the full localized privacy policy text.
 */
@Composable
fun PrivacyPolicyDialog(vm: MoaViewModel, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val resolvedLang = vm.resolvedLanguage
    var showTmuxBridgeWarning by remember { mutableStateOf(false) }
    val rawRes = if (resolvedLang == AppLanguage.KO) R.raw.privacy_policy else R.raw.privacy_policy_en
    val policy = remember(rawRes) {
        runCatching {
            context.resources.openRawResource(rawRes).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault(s.privacyLoadFailed)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.93f).widthIn(max = 720.dp).padding(vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaBorder)
        ) {
            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.optionsAndPrivacyTitle,
                        color = MoaText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = s.optionsAndPrivacyCloseCd, tint = MoaText)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    // --- Options section ---
                    Text(
                        s.optionsSectionTitle,
                        color = MoaTealBright,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MoaPanel,
                        border = BorderStroke(1.dp, MoaBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(s.optionLanguageLabel, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OptionChip(
                                    label = s.optionLanguageKo,
                                    selected = resolvedLang == AppLanguage.KO,
                                    modifier = Modifier.weight(1f).testTag("option-lang-ko"),
                                    onClick = { vm.updateSettings(vm.settings.copy(languageCode = AppLanguage.KO.code)) }
                                )
                                OptionChip(
                                    label = s.optionLanguageEn,
                                    selected = resolvedLang == AppLanguage.EN,
                                    modifier = Modifier.weight(1f).testTag("option-lang-en"),
                                    onClick = { vm.updateSettings(vm.settings.copy(languageCode = AppLanguage.EN.code)) }
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(s.optionWakeLockLabel, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OptionChip(
                                    label = s.optionWakeLock1h,
                                    selected = !vm.settings.unlimitedWakeLock,
                                    modifier = Modifier.weight(1f).testTag("option-wakelock-1h"),
                                    onClick = { vm.updateSettings(vm.settings.copy(unlimitedWakeLock = false)) }
                                )
                                OptionChip(
                                    label = s.optionWakeLockUnlimited,
                                    selected = vm.settings.unlimitedWakeLock,
                                    modifier = Modifier.weight(1f).testTag("option-wakelock-unlimited"),
                                    onClick = { vm.updateSettings(vm.settings.copy(unlimitedWakeLock = true)) }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(s.optionWakeLockDesc, color = MoaFaint, fontSize = 11.sp, lineHeight = 16.sp)
                            Spacer(Modifier.height(14.dp))
                            Text(s.optionTmuxBridgeLabel, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OptionChip(
                                    label = s.optionTmuxBridgeOff,
                                    selected = !vm.settings.tmuxNotificationBridgeEnabled,
                                    modifier = Modifier.weight(1f).testTag("option-tmux-bridge-off"),
                                    onClick = { vm.updateSettings(vm.settings.copy(tmuxNotificationBridgeEnabled = false)) }
                                )
                                OptionChip(
                                    label = s.optionTmuxBridgeOn,
                                    selected = vm.settings.tmuxNotificationBridgeEnabled,
                                    modifier = Modifier.weight(1f).testTag("option-tmux-bridge-on"),
                                    onClick = {
                                        if (!vm.settings.tmuxNotificationBridgeEnabled) {
                                            showTmuxBridgeWarning = true
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(s.optionTmuxBridgeDesc, color = MoaFaint, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = MoaBorder)
                    Spacer(Modifier.height(16.dp))

                    // --- User guide section ---
                    Text(
                        s.guideSectionTitle,
                        color = MoaTealBright,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MoaPanel,
                        border = BorderStroke(1.dp, MoaBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(s.guideHomeHint, color = MoaMuted, fontSize = 13.sp, lineHeight = 20.sp)
                            Spacer(Modifier.height(12.dp))
                            Text(s.guideTabsHint, color = MoaMuted, fontSize = 13.sp, lineHeight = 20.sp)
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = MoaBorder)
                    Spacer(Modifier.height(16.dp))

                    // --- Privacy policy section ---
                    Text(
                        s.privacySectionTitle,
                        color = MoaTealBright,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(policy, color = MoaMuted, fontSize = 13.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) { Text(s.close, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
    if (showTmuxBridgeWarning) {
        ConfirmDialog(
            title = s.optionTmuxBridgeWarnTitle,
            message = s.optionTmuxBridgeWarnMsg,
            confirmLabel = s.optionTmuxBridgeWarnConfirm,
            onConfirm = {
                showTmuxBridgeWarning = false
                vm.updateSettings(vm.settings.copy(tmuxNotificationBridgeEnabled = true))
            },
            onDismiss = { showTmuxBridgeWarning = false }
        )
    }
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(11.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (selected) MoaTeal else MoaSurfaceHigh,
        border = BorderStroke(1.dp, if (selected) MoaTealBright else MoaBorder)
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF0A0A0A) else MoaText,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

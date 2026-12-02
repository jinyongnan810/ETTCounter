package com.ettcounter.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ettcounter.common.R
import com.ettcounter.common.update.ApkUpdateManager
import com.ettcounter.common.update.AppUpdateRelease
import com.ettcounter.common.ui.components.QuestButtonVariant
import com.ettcounter.common.ui.components.QuestModalDialog
import com.ettcounter.common.ui.components.QuestPillButton
import com.ettcounter.common.ui.theme.EttColors
import java.io.File

// Hosts the lifecycle-aware APK update dialog, installer Intent launcher, and permission-resume observer.
@Composable
fun AppUpdateDialogHost(
    state: AppUpdateUiState,
    currentVersionName: String,
    apkUpdateManager: ApkUpdateManager,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetryLaunchInstaller: () -> Unit,
    onMarkInstallerLaunched: () -> Unit,
    onInstallLaunchFailed: (AppUpdateRelease, String) -> Unit,
    onRefreshInstallPermission: () -> Unit,
    onSkipUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Re-check "Install unknown apps" permission when returning from system Settings (including Quest overlays).
    DisposableEffect(lifecycleOwner, state is AppUpdateUiState.NeedsInstallPermission) {
        if (state !is AppUpdateUiState.NeedsInstallPermission) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshInstallPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Automatically launch Android's package installer once download & permission are ready.
    if (state is AppUpdateUiState.ReadyToInstall && !state.launchAttempted) {
        LaunchedEffect(state.apkFile, state.launchAttempted) {
            onMarkInstallerLaunched()
            launchApkInstaller(
                context = context,
                apkUpdateManager = apkUpdateManager,
                apkFile = state.apkFile,
                release = state.release,
                onFailed = onInstallLaunchFailed
            )
        }
    }

    when (state) {
        AppUpdateUiState.Idle,
        AppUpdateUiState.Checking,
        is AppUpdateUiState.UpToDate,
        is AppUpdateUiState.CheckFailed -> Unit

        is AppUpdateUiState.Available -> AppUpdateModal(
            title = stringResource(R.string.update_dialog_title),
            release = state.release,
            currentVersionName = currentVersionName,
            onDismiss = onDismiss
        ) {
            val uriHandler = LocalUriHandler.current
            ReleaseSummaryCard(
                currentVersionName = currentVersionName,
                release = state.release
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_download_install),
                icon = Icons.Default.Download,
                onClick = onStartDownload,
                variant = QuestButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_open_browser),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                onClick = { runCatching { uriHandler.openUri(state.release.downloadUrl) } },
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuestPillButton(
                    text = stringResource(R.string.update_action_later),
                    onClick = onDismiss,
                    variant = QuestButtonVariant.Secondary,
                    modifier = Modifier.weight(1f)
                )
                QuestPillButton(
                    text = stringResource(R.string.update_action_skip, state.release.versionName),
                    onClick = onSkipUpdate,
                    variant = QuestButtonVariant.Secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is AppUpdateUiState.Downloading -> AppUpdateModal(
            title = stringResource(R.string.update_dialog_title),
            release = state.release,
            currentVersionName = currentVersionName,
            onDismiss = onCancelDownload
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(EttColors.Surface)
                    .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.update_downloading),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                val total = state.totalBytes
                if (total != null && total > 0L) {
                    val progress = (state.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        color = EttColors.Middle,
                        trackColor = EttColors.SurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = stringResource(
                            R.string.update_download_progress_known,
                            bytesToMb(state.downloadedBytes),
                            bytesToMb(total),
                            (progress * 100f).toInt()
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    LinearProgressIndicator(
                        color = EttColors.Middle,
                        trackColor = EttColors.SurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = stringResource(
                            R.string.update_download_progress_unknown,
                            bytesToMb(state.downloadedBytes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                }
            }
            QuestPillButton(
                text = stringResource(R.string.action_cancel),
                onClick = onCancelDownload,
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
        }

        is AppUpdateUiState.NeedsInstallPermission -> AppUpdateModal(
            title = stringResource(R.string.update_permission_needed_title),
            release = state.release,
            currentVersionName = currentVersionName,
            onDismiss = onDismiss
        ) {
            val uriHandler = LocalUriHandler.current
            Text(
                text = stringResource(R.string.update_permission_needed_body),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_open_settings),
                icon = Icons.Default.Settings,
                onClick = {
                    val opened = runCatching {
                        context.startActivity(apkUpdateManager.buildInstallPermissionIntent())
                    }.isSuccess
                    if (!opened) {
                        onInstallLaunchFailed(state.release, "Unable to open install permission settings")
                    }
                },
                variant = QuestButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_open_browser),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                onClick = { runCatching { uriHandler.openUri(state.release.downloadUrl) } },
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
        }

        is AppUpdateUiState.ReadyToInstall -> AppUpdateModal(
            title = stringResource(R.string.update_ready_title),
            release = state.release,
            currentVersionName = currentVersionName,
            onDismiss = onDismiss
        ) {
            val uriHandler = LocalUriHandler.current
            Text(
                text = stringResource(R.string.update_ready_body),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_install_now),
                icon = Icons.Default.Download,
                onClick = {
                    if (apkUpdateManager.canRequestPackageInstalls()) {
                        onRetryLaunchInstaller()
                    } else {
                        onRefreshInstallPermission()
                    }
                },
                variant = QuestButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_open_browser),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                onClick = { runCatching { uriHandler.openUri(state.release.downloadUrl) } },
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.cd_close),
                onClick = onDismiss,
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
        }

        is AppUpdateUiState.Error -> AppUpdateModal(
            title = stringResource(R.string.update_error_title),
            release = state.release,
            currentVersionName = currentVersionName,
            onDismiss = onDismiss
        ) {
            val uriHandler = LocalUriHandler.current
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.Error
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_retry),
                icon = Icons.Default.Refresh,
                onClick = onStartDownload,
                variant = QuestButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.update_action_open_browser),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                onClick = { runCatching { uriHandler.openUri(state.release.downloadUrl) } },
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
            QuestPillButton(
                text = stringResource(R.string.cd_close),
                onClick = onDismiss,
                variant = QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Formats an optional Settings status subtitle from the current update check state.
@Composable
fun appUpdateSettingsStatusText(state: AppUpdateUiState): String? = when (state) {
    AppUpdateUiState.Checking -> stringResource(R.string.settings_checking_updates)
    is AppUpdateUiState.UpToDate -> stringResource(R.string.settings_up_to_date, state.versionName)
    is AppUpdateUiState.CheckFailed -> stringResource(R.string.settings_update_check_failed)
    is AppUpdateUiState.Available -> stringResource(R.string.settings_update_available_badge, state.release.versionName)
    is AppUpdateUiState.Downloading -> stringResource(R.string.update_downloading)
    is AppUpdateUiState.NeedsInstallPermission -> stringResource(R.string.update_permission_needed_title)
    is AppUpdateUiState.ReadyToInstall -> stringResource(R.string.update_ready_title)
    is AppUpdateUiState.Error -> stringResource(R.string.update_error_title)
    AppUpdateUiState.Idle -> null
}

@Composable
private fun AppUpdateModal(
    title: String,
    release: AppUpdateRelease,
    currentVersionName: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    QuestModalDialog(
        title = title,
        onDismiss = onDismiss,
        maxWidth = 520.dp
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.update_version_transition,
                    currentVersionName,
                    release.versionName
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = EttColors.Middle
            )
            content()
        }
    }
}

@Composable
private fun ReleaseSummaryCard(
    currentVersionName: String,
    release: AppUpdateRelease
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (release.sizeBytes != null && release.sizeBytes > 0L) {
            Text(
                text = stringResource(R.string.update_size_mb, bytesToMb(release.sizeBytes)),
                style = MaterialTheme.typography.labelMedium,
                color = EttColors.TextSecondary
            )
        }
        val notes = release.notes?.trim()
        if (!notes.isNullOrEmpty()) {
            Text(
                text = stringResource(R.string.update_notes_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = notes,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        } else {
            Text(
                text = stringResource(
                    R.string.update_version_transition,
                    currentVersionName,
                    release.versionName
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
    }
}

private fun launchApkInstaller(
    context: android.content.Context,
    apkUpdateManager: ApkUpdateManager,
    apkFile: File,
    release: AppUpdateRelease,
    onFailed: (AppUpdateRelease, String) -> Unit
) {
    runCatching {
        val intent = apkUpdateManager.buildInstallApkIntent(apkFile)
        context.startActivity(intent)
    }.onFailure { err ->
        onFailed(release, err.message ?: "Unable to launch package installer")
    }
}

private fun bytesToMb(bytes: Long): Float = bytes.toFloat() / (1024f * 1024f)

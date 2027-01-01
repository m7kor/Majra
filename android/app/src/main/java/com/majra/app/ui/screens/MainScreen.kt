package com.majra.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.majra.app.data.ToastKind
import com.majra.app.ui.MajraViewModel
import com.majra.app.ui.components.DottedBackground
import com.majra.app.ui.components.MajraTopBar
import com.majra.app.ui.components.ToastHost
import com.majra.app.ui.theme.MajraTheme

@Composable
fun MainScreen(viewModel: MajraViewModel) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val clipboard = LocalClipboardManager.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val inputError by viewModel.inputError.collectAsStateWithLifecycle()
    val analyzing by viewModel.analyzing.collectAsStateWithLifecycle()
    val currentMeta by viewModel.currentMeta.collectAsStateWithLifecycle()
    val picker by viewModel.picker.collectAsStateWithLifecycle()
    val activeJobs by viewModel.activeJobs.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val monitorStats by viewModel.monitorStats.collectAsStateWithLifecycle()
    val histFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
    val histQuery by viewModel.historyQuery.collectAsStateWithLifecycle()
    val settingsOpen by viewModel.settingsOpen.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val hasCookies by viewModel.hasCookies.collectAsStateWithLifecycle()
    val cookiesLoginOpen by viewModel.cookiesLoginOpen.collectAsStateWithLifecycle()
    val previewFilePath by viewModel.previewFilePath.collectAsStateWithLifecycle()
    val previewLoading by viewModel.previewLoading.collectAsStateWithLifecycle()
    val previewError by viewModel.previewError.collectAsStateWithLifecycle()
    val ytdlpUpdating by viewModel.ytdlpUpdating.collectAsStateWithLifecycle()
    val updateChecking by viewModel.updateChecking.collectAsStateWithLifecycle()
    val updateStatusMsg by viewModel.updateStatusMsg.collectAsStateWithLifecycle()
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val updateDownloading by viewModel.updateDownloading.collectAsStateWithLifecycle()
    val updateDownloadProgress by viewModel.updateDownloadProgress.collectAsStateWithLifecycle()

    val cookiesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importCookies(uri)
    }

    // Smart Clipboard auto-detection on resume (non-intrusive banner inside AnalyzerSection)
    var clipboardSuggestion by remember { mutableStateOf<String?>(null) }
    var dismissedClipboard by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.allowAllPlatforms) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val clipText = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                val found = com.majra.app.data.UrlValidator.extractFirstUrl(clipText, settings.allowAllPlatforms)
                clipboardSuggestion = if (found != null && found != dismissedClipboard) found else null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(p.accentDim.copy(alpha = 0.5f), p.bg, p.bg2)))
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            MajraTopBar(
                activeCount = monitorStats.active,
                queuedCount = monitorStats.queued,
                isDark = settings.darkTheme,
                isEnglish = en,
                onToggleTheme = viewModel::toggleTheme,
                onToggleLanguage = viewModel::toggleLanguage,
                onOpenSettings = viewModel::openSettings
            )

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 840.dp
                val isMedium = maxWidth in 600.dp..839.dp

                val mainColumnContent: @Composable ColumnScope.() -> Unit = {
                    AnalyzerSection(
                        urlInput = urlInput,
                        analyzing = analyzing,
                        error = inputError,
                        clipboardSuggestion = clipboardSuggestion,
                        onAcceptClipboard = { suggested ->
                            dismissedClipboard = suggested
                            clipboardSuggestion = null
                            viewModel.onUrlInputChange(suggested)
                            viewModel.analyze(suggested)
                        },
                        onDismissClipboard = {
                            dismissedClipboard = clipboardSuggestion
                            clipboardSuggestion = null
                        },
                        onUrlChange = viewModel::onUrlInputChange,
                        onAnalyze = viewModel::analyze,
                        onNoClipboardUrl = {
                            viewModel.showToast(
                                ToastKind.WARN,
                                if (en) "No link in clipboard" else "لا يوجد رابط في الحافظة",
                                if (en) "Copy a video link and try again" else "انسخ رابط الفيديو ثم أعد المحاولة"
                            )
                        },
                        onOpenCookiesLogin = viewModel::openCookiesLogin,
                        onUpdateYtDlp = viewModel::updateYtDlpEngine
                    )

                    AnimatedVisibility(
                        visible = currentMeta != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        currentMeta?.let { meta ->
                            Spacer(Modifier.height(16.dp))
                            VideoOptionsCard(
                                meta = meta,
                                picker = picker,
                                effectiveDuration = viewModel.effectiveDurationSec(),
                                previewFilePath = previewFilePath,
                                previewLoading = previewLoading,
                                previewError = previewError,
                                onRetryPreview = { viewModel.prepareTrimPreview(forceRetry = true) },
                                onPickerChange = viewModel::updatePicker,
                                onResetName = viewModel::resetFileName,
                                onClose = viewModel::closeVideoCard,
                                onEnqueue = viewModel::enqueueCurrent
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    ActiveJobsSection(
                        jobs = activeJobs,
                        onCancel = viewModel::cancelJob
                    )
                }

                val sidePanelContent: @Composable (Boolean) -> Unit = { tabbed ->
                    MonitorAndHistoryPanel(
                        stats = monitorStats,
                        history = history,
                        filter = histFilter,
                        query = histQuery,
                        tabbed = tabbed,
                        onFilterChange = viewModel::setHistoryFilter,
                        onQueryChange = viewModel::setHistoryQuery,
                        onOpenDownloads = viewModel::openDownloadsFolder,
                        onOpenFile = viewModel::openFile,
                        onShareFile = viewModel::shareFile,
                        onCopyUrl = { item ->
                            clipboard.setText(AnnotatedString(item.url))
                            viewModel.showToast(
                                ToastKind.OK,
                                if (en) "Link copied to clipboard" else "تم نسخ الرابط إلى الحافظة",
                                item.url
                            )
                        },
                        onRedo = { item ->
                            viewModel.onUrlInputChange(item.url)
                            viewModel.analyze(item.url)
                        },
                        onRetryAllFailed = viewModel::retryAllFailed,
                        onShowError = { item ->
                            val msg = item.error.ifEmpty { if (en) "Unknown error" else "خطأ غير معروف" }
                            clipboard.setText(AnnotatedString(msg))
                            viewModel.showToast(
                                ToastKind.ERR,
                                if (en) "Error copied" else "تفاصيل الخطأ (تم النسخ)",
                                msg
                            )
                        }
                    )
                }

                when {
                    isWide -> {
                        // Tablet / Foldable / ChromeOS two-pane pro layout
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .navigationBarsPadding(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 1280.dp)
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 22.dp),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    mainColumnContent()
                                }
                                Column(modifier = Modifier.width(360.dp)) {
                                    sidePanelContent(false)
                                }
                            }
                        }
                    }

                    isMedium -> {
                        // Large phone / Tablet portrait centered single-column
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .navigationBarsPadding(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 640.dp)
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp)
                            ) {
                                mainColumnContent()
                                Spacer(Modifier.height(16.dp))
                                sidePanelContent(true)
                                Spacer(Modifier.height(20.dp))
                                Text(
                                    text = if (en) "Majra — High-speed media studio without sign-in"
                                    else "مَجْرَى — استوديو التحميل السريع بدون تسجيل دخول",
                                    color = p.text3,
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                                )
                            }
                        }
                    }

                    else -> {
                        // Compact phone layout
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 18.dp)
                        ) {
                            mainColumnContent()
                            Spacer(Modifier.height(16.dp))
                            sidePanelContent(true)
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = if (en) "Majra — High-speed media studio without sign-in"
                                else "مَجْرَى — استوديو التحميل السريع بدون تسجيل دخول",
                                color = p.text3,
                                fontSize = 11.5.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom toast overlay
        ToastHost(
            toast = toast,
            onDismiss = viewModel::dismissToast,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }

    if (settingsOpen) {
        SettingsBottomSheet(
            settings = settings,
            hasCookies = hasCookies,
            ytdlpUpdating = ytdlpUpdating,
            updateChecking = updateChecking,
            updateStatusMsg = updateStatusMsg,
            onDismiss = viewModel::closeSettings,
            onUpdateSettings = viewModel::updateSettings,
            onOpenCookiesLogin = {
                viewModel.closeSettings()
                viewModel.openCookiesLogin()
            },
            onImportCookies = { cookiesPicker.launch(arrayOf("text/plain", "*/*")) },
            onClearCookies = viewModel::clearCookies,
            onUpdateYtDlp = viewModel::updateYtDlpEngine,
            onCheckUpdate = { viewModel.checkForUpdates(manual = true) },
            onClearHistory = viewModel::clearHistory,
            onResetSettings = viewModel::resetSettings
        )
    }

    if (cookiesLoginOpen) {
        val initial = if (urlInput.contains("youtube", ignoreCase = true) || urlInput.contains("youtu.be", ignoreCase = true)) {
            LoginPlatform.YOUTUBE
        } else if (urlInput.contains("tiktok", ignoreCase = true)) {
            LoginPlatform.TIKTOK
        } else {
            LoginPlatform.INSTAGRAM
        }
        CookiesLoginDialog(
            initialPlatform = initial,
            onSaveCookies = viewModel::saveCookiesFromWebView,
            onDismiss = viewModel::closeCookiesLogin
        )
    }

    updateInfo?.takeIf { it.hasUpdate }?.let { info ->
        UpdateReleaseDialog(
            info = info,
            downloading = updateDownloading,
            downloadProgress = updateDownloadProgress,
            onInstallClick = { viewModel.downloadAndInstallUpdate(info) },
            onDismiss = viewModel::dismissUpdateDialog
        )
    }
}

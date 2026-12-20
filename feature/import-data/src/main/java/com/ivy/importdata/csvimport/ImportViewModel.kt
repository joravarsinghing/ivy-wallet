package com.ivy.importdata.csvimport

import android.content.Context
import android.net.Uri
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.frp.test.TestIdlingResource
import com.ivy.legacy.domain.deprecated.logic.csv.CSVImporter
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.DriveWalletBackupReview
import java.util.UUID
import com.ivy.legacy.utils.asLiveData
import com.ivy.base.legacy.getFileName
import com.ivy.navigation.ImportScreen
import com.ivy.navigation.Navigation
import com.ivy.navigation.OnboardingScreen
import com.ivy.onboarding.viewmodel.OnboardingViewModel
import com.ivy.wallet.domain.deprecated.logic.csv.CSVMapper
import com.ivy.wallet.domain.deprecated.logic.csv.CSVNormalizer
import com.ivy.data.file.FileSystem
import com.ivy.data.backup.ImportResult
import com.ivy.data.backup.AiImportContract
import com.ivy.data.backup.AiImportPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val ivyContext: com.ivy.legacy.IvyWalletCtx,
    private val nav: Navigation,
    private val fileReader: FileSystem,
    private val csvNormalizer: CSVNormalizer,
    private val csvMapper: CSVMapper,
    private val csvImporter: CSVImporter,
    private val backupDataUseCase: BackupDataUseCase,
    private val driveWalletBackupReview: DriveWalletBackupReview,
) : ViewModel() {
    private val _importStep = MutableLiveData<ImportStep>()
    val importStep = _importStep.asLiveData()

    private val _importType = MutableLiveData<ImportType>()
    val importType = _importType.asLiveData()

    private val _importProgressPercent = MutableLiveData<Int>()
    val importProgressPercent = _importProgressPercent.asLiveData()

    private val _importResult = MutableLiveData<ImportResult>()
    val importResult = _importResult.asLiveData()

    private val _isWalletBackup = MutableLiveData(false)
    val isWalletBackup = _isWalletBackup.asLiveData()

    private val _aiPreview = MutableLiveData<AiImportPreview?>(null)
    val aiPreview = _aiPreview.asLiveData()
    private val _aiError = MutableLiveData<String?>(null)
    val aiError = _aiError.asLiveData()
    private var aiBusy = false
    private val _backupPreview = MutableLiveData<com.ivy.data.backup.WalletBackupPreview?>(null)
    val backupPreview = _backupPreview.asLiveData()
    private var restoredCurrency: String? = null
    private var currentDriveReviewId: UUID? = null
    private val _driveBackupName = MutableLiveData<String?>(null)
    val driveBackupName = _driveBackupName.asLiveData()

    fun openDriveReview(id: UUID, unavailableMessage: String) {
        if (currentDriveReviewId == id) return
        resetState()
        currentDriveReviewId = id
        _isWalletBackup.value = true
        _importProgressPercent.value = 0
        val entry = driveWalletBackupReview.take(id)
        if (entry == null) {
            _importResult.value = failureResult(IllegalStateException(unavailableMessage))
            _importStep.value = ImportStep.RESULT
        } else {
            _driveBackupName.value = entry.name
            _backupPreview.value = entry.preview
            _importStep.value = ImportStep.BACKUP_REVIEW
        }
    }

    fun registerBackHandler(screen: ImportScreen, onboardingViewModel: OnboardingViewModel): () -> Unit =
        nav.registerScreenBackHandler(screen) {
            when (importStep.value) {
                ImportStep.IMPORT_FROM -> false
                ImportStep.INSTRUCTIONS -> {
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                ImportStep.AI_GUIDE -> {
                    _aiError.value = null
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                ImportStep.AI_REVIEW -> {
                    _aiPreview.value = null
                    _aiError.value = null
                    _importStep.value = ImportStep.AI_GUIDE
                    true
                }

                ImportStep.BACKUP_REVIEW -> {
                    cancelBackupPreview()
                    true
                }

                ImportStep.LOADING -> {
                    // do nothing, disable back
                    true
                }

                ImportStep.RESULT -> {
                    if (currentDriveReviewId != null || screen.launchedFromOnboarding && restoredCurrency != null) {
                        finish(screen, onboardingViewModel)
                    } else {
                        _importStep.value = ImportStep.IMPORT_FROM
                    }
                    true
                }

                null -> false
            }
        }

    fun openAiGuide() {
        _isWalletBackup.value = false
        _aiError.value = null
        _aiPreview.value = null
        _importStep.value = ImportStep.AI_GUIDE
    }

    fun selectAiFile() {
        if (aiBusy) return
        ivyContext.openFile { uri ->
            viewModelScope.launch {
                if (aiBusy) return@launch
                aiBusy = true
                TestIdlingResource.increment()
                _aiError.value = null
                _importStep.value = ImportStep.LOADING
                try {
                    val payload = withContext(Dispatchers.IO) {
                        fileReader.readAutoBounded(uri, AiImportContract.MAX_BYTES).fold(
                            { throw IllegalArgumentException("Cannot read this JSON file. Choose an uncompressed JSON file smaller than 8 MB.") }, { it })
                    }
                    _aiPreview.value = backupDataUseCase.prepareAiImport(payload)
                    _importStep.value = ImportStep.AI_REVIEW
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    _aiPreview.value = null
                    _aiError.value = safeAiError(error)
                    _importStep.value = ImportStep.AI_GUIDE
                } finally {
                    aiBusy = false
                    TestIdlingResource.decrement()
                }
            }
        }
    }

    fun confirmAiImport() {
        val preview = _aiPreview.value ?: return
        if (aiBusy) return
        aiBusy = true
        viewModelScope.launch {
            TestIdlingResource.increment()
            _importStep.value = ImportStep.LOADING
            try {
                val result: com.ivy.data.backup.ImportResult = backupDataUseCase.importAiPreview(preview)
                _importResult.value = result
                _aiPreview.value = null
                _importStep.value = ImportStep.RESULT
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _aiPreview.value = null
                _aiError.value = safeAiError(error)
                _importStep.value = ImportStep.AI_GUIDE
            } finally {
                aiBusy = false
                TestIdlingResource.decrement()
            }
        }
    }

    // Never expose parser excerpts or log the converted financial payload.
    private fun safeAiError(error: Exception): String = if (error is IllegalArgumentException &&
        error !is kotlinx.serialization.SerializationException) {
        error.message?.takeIf { it.length <= 300 } ?: "The file did not pass validation. Compare it with the copied guide."
    } else "The file could not be imported. Compare it with the copied guide; nothing was imported."

    @ExperimentalStdlibApi
    fun uploadFile(context: Context) {
        val importType = importType.value ?: return

        selectImportFile { fileUri ->
            if (hasCSVExtension(context, fileUri)) {
                restoreCSVFile(fileUri, importType)
            } else {
                restoreBackup(fileUri)
            }
        }
    }

    fun selectBackupFile() = ivyContext.openFile { uri ->
        viewModelScope.launch {
            if (_importStep.value == ImportStep.LOADING) return@launch
            _isWalletBackup.value = true
            restoredCurrency = null
            _importProgressPercent.value = 0
            _importStep.value = ImportStep.LOADING
            try {
                _backupPreview.value = backupDataUseCase.prepareWalletBackup(uri)
                _importStep.value = ImportStep.BACKUP_REVIEW
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _importResult.value = failureResult(IllegalArgumentException(
                    "Could not read this wallet backup. Choose a Jvy Wallet ZIP or JSON backup and try again."
                ))
                _importStep.value = ImportStep.RESULT
            }
        }
    }

    fun cancelBackupPreview() {
        if (currentDriveReviewId != null) nav.back()
        resetState()
    }

    fun confirmBackupRestore() {
        val preview = _backupPreview.value ?: return
        if (_importStep.value != ImportStep.BACKUP_REVIEW) return
        _backupPreview.value = null
        _importStep.value = ImportStep.LOADING
        viewModelScope.launch {
            val result: ImportResult = backupDataUseCase.importBackupPreview(preview) { progress ->
                withContext(Dispatchers.Main) { _importProgressPercent.value = (progress * 100).roundToInt() }
            }
            _importResult.value = result
            restoredCurrency = preview.currency.takeIf { result.errorMessage == null }
            _importStep.value = ImportStep.RESULT
        }
    }

    private fun selectImportFile(
        importFile: suspend (Uri) -> ImportResult,
    ) {
        ivyContext.openFile { fileUri ->
            viewModelScope.launch {
                if (_importStep.value == ImportStep.LOADING) return@launch
                TestIdlingResource.increment()
                try {
                    _isWalletBackup.value = false
                    _importProgressPercent.value = 0
                    _importStep.value = ImportStep.LOADING
                    _importResult.value = importFile(fileUri)
                    _importStep.value = ImportStep.RESULT
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e("Import failed; details are available in the in-app result.")
                    _importResult.value = failureResult(e)
                    _importStep.value = ImportStep.RESULT
                } finally {
                    TestIdlingResource.decrement()
                }
            }
        }
    }

    private suspend fun restoreBackup(fileUri: Uri): ImportResult =
        backupDataUseCase.importBackupFile(fileUri) { progressPercent ->
            com.ivy.legacy.utils.uiThread {
                _importProgressPercent.value = (progressPercent * 100).roundToInt()
            }
        }

    @ExperimentalStdlibApi
    private suspend fun restoreCSVFile(fileUri: Uri, importType: ImportType): ImportResult {
        return com.ivy.legacy.utils.ioThread {
            val rawCSV = fileReader.readAuto(fileUri).getOrNull()
            if (rawCSV.isNullOrBlank()) {
                return@ioThread ImportResult(
                    rowsFound = 0,
                    transactionsImported = 0,
                    accountsImported = 0,
                    categoriesImported = 0,
                    failedRows = persistentListOf(),
                    errorMessage = "The selected CSV file is empty or unreadable."
                )
            }

            val normalizedCSV = csvNormalizer.normalize(
                rawCSV = rawCSV,
                importType = importType
            )

            val mapping = csvMapper.mapping(
                type = importType,
                headerRow = normalizedCSV.lineSequence().firstOrNull()
            )

            return@ioThread try {
                val result = csvImporter.import(
                    csv = normalizedCSV,
                    rowMapping = mapping,
                    onProgress = { progressPercent ->
                        com.ivy.legacy.utils.uiThread {
                            _importProgressPercent.value =
                                (progressPercent * 100).roundToInt()
                        }
                    }
                )

                if (result.failedRows.isNotEmpty()) {
                    Timber.e("Import rejected ${result.failedRows.size} rows; see the in-app result.")
                }

                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e("CSV import failed; details are available in the in-app result.")
                ImportResult(
                    rowsFound = 0,
                    transactionsImported = 0,
                    accountsImported = 0,
                    categoriesImported = 0,
                    failedRows = persistentListOf(),
                    errorMessage = e.userFacingImportMessage()
                )
            }
        }
    }

    fun setImportType(importType: ImportType) {
        _importType.value = importType
        _importStep.value = ImportStep.INSTRUCTIONS
    }

    fun skip(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        if (screen.launchedFromOnboarding) {
            onboardingViewModel.importSkip()
        }

        nav.back()
        resetState()
    }

    fun finish(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        if (screen.launchedFromOnboarding) {
            val result = importResult.value
            val importSuccess = result != null &&
                result.errorMessage == null &&
                (isWalletBackup.value == true || result.transactionsImported > 0 || result.accountsImported > 0 ||
                    result.categoriesImported > 0 || result.duplicatesSkipped > 0)
            val currency = restoredCurrency
            if (importSuccess && currency != null) {
                onboardingViewModel.importFinished(success = true, restoredCurrency = currency)
                resetState()
                return
            }
            onboardingViewModel.importFinished(success = importSuccess)
            if (importSuccess && screen.driveReviewId != null && nav.backTo(OnboardingScreen)) {
                resetState()
                return
            }
        }

        nav.back()
        resetState()
    }

    private fun resetState() {
        currentDriveReviewId = null
        _driveBackupName.value = null
        _backupPreview.value?.discard()
        _backupPreview.value = null
        restoredCurrency = null
        _isWalletBackup.value = false
        _aiPreview.value = null
        _aiError.value = null
        _importStep.value = ImportStep.IMPORT_FROM
    }

    override fun onCleared() {
        _backupPreview.value?.discard()
        _backupPreview.value = null
        super.onCleared()
    }

    private suspend fun hasCSVExtension(
        context: Context,
        fileUri: Uri
    ): Boolean = com.ivy.legacy.utils.ioThread {
        val fileName = context.getFileName(fileUri)
        fileName?.endsWith(suffix = ".csv", ignoreCase = true) ?: false
    }

    private fun failureResult(error: Throwable): ImportResult = ImportResult(
        rowsFound = 0,
        transactionsImported = 0,
        accountsImported = 0,
        categoriesImported = 0,
        failedRows = persistentListOf(),
        errorMessage = error.userFacingImportMessage()
    )

    private fun Throwable.userFacingImportMessage(): String =
        message?.takeIf { it.isNotBlank() }
            ?: "The import could not be completed. Check the result before retrying."
}

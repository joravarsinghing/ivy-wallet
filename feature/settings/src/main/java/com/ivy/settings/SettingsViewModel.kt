package com.ivy.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.refreshWidget
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.DriveWalletBackupReview
import com.ivy.data.backup.WalletBackupAttachmentsTooLargeException
import java.util.UUID
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.write.WriteSettingsDao
import com.ivy.data.model.primitive.AssetCode
import com.ivy.domain.usecase.csv.ExportCsvUseCase
import com.ivy.domain.usecase.exchange.SyncExchangeRatesUseCase
import com.ivy.frp.monad.Res
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.LogoutLogic
import com.ivy.legacy.domain.action.settings.UpdateSettingsAct
import com.ivy.base.file.WalletExportName
import com.ivy.legacy.utils.ioThread
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import com.ivy.legacy.utils.uiThread
import com.ivy.ui.ComposeViewModel
import com.ivy.wallet.domain.action.global.StartDayOfMonthAct
import com.ivy.wallet.domain.action.global.UpdateStartDayOfMonthAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.widget.balance.WalletBalanceWidgetReceiver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val DRIVE_CONNECTED_EMAIL = "jvy_drive_connected_email"
private const val LAST_DRIVE_BACKUP = "jvy_last_drive_backup"
private const val LAST_WALLET_BACKUP = "jvy_last_wallet_backup"
private const val GOOGLE_ACCOUNT_EMAIL = "jvy_google_account_email"

internal enum class DriveAction { Upload, Restore }

@Stable
@SuppressLint("StaticFieldLeak")
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDao: SettingsDao,
    private val ivyContext: IvyWalletCtx,
    private val logoutLogic: LogoutLogic,
    private val sharedPrefs: SharedPrefs,
    private val backupDataUseCase: BackupDataUseCase,
    private val driveWalletBackupReview: DriveWalletBackupReview,
    internal val walletSync: com.ivy.data.sync.WalletSync,
    private val startDayOfMonthAct: StartDayOfMonthAct,
    private val updateStartDayOfMonthAct: UpdateStartDayOfMonthAct,
    private val syncExchangeRatesUseCase: SyncExchangeRatesUseCase,
    private val settingsAct: SettingsAct,
    private val updateSettingsAct: UpdateSettingsAct,
    private val settingsWriter: WriteSettingsDao,
    private val exportCsvUseCase: ExportCsvUseCase,
    @ApplicationContext private val context: Context
) : ComposeViewModel<SettingsState, SettingsEvent>() {

    internal var lastWalletBackup by mutableStateOf(SavedWalletBackup.decode(sharedPrefs.getString(LAST_WALLET_BACKUP, null)))
        private set
    internal var localBackupSaving by mutableStateOf(false)
        private set
    internal var backupFailed by mutableStateOf(false)
        private set

    internal var googleAccountEmail by mutableStateOf(sharedPrefs.getString(GOOGLE_ACCOUNT_EMAIL, null))
        private set

    internal var lastDriveBackup by mutableStateOf(SavedWalletBackup.decode(sharedPrefs.getString(LAST_DRIVE_BACKUP, null)))
        private set
    internal var pendingDriveReview by mutableStateOf<UUID?>(null)
        private set
    internal var driveAction by mutableStateOf<DriveAction?>(null)
        private set
    internal var driveStage by mutableStateOf<Int?>(null)
        private set
    internal val driveBusy get() = driveStage != null
    internal var driveError by mutableStateOf<Int?>(null)
        private set

    internal fun showDriveError(action: DriveAction, message: Int?) {
        driveAction = action
        driveError = message
    }

    internal fun clearDriveReview() {
        pendingDriveReview = null
    }

    internal fun restoreLatestDriveBackup(email: String, token: String) {
        if (driveBusy || progressState.value || googleAccountEmail != email) return
        showDriveError(DriveAction.Restore, null)
        driveStage = R.string.drive_restore_finding
        viewModelScope.launch {
            try {
                val client = DriveBackupClient(token)
                val backup = ioThread {
                    client.verifyAccount(email)
                    client.latestAndroidBackup()
                }
                driveStage = R.string.drive_restore_downloading
                val file = ioThread { File.createTempFile("jvy-restore-", ".zip", context.cacheDir) }
                val preview = try {
                    ioThread { client.download(backup, file) }
                    driveStage = R.string.drive_restore_reading
                    backupDataUseCase.prepareWalletBackup(Uri.fromFile(file))
                } finally {
                    file.delete()
                }
                pendingDriveReview = driveWalletBackupReview.stage(backup.name, preview)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                driveError = when {
                    error is DriveBackupNotFound -> R.string.drive_restore_empty
                    error is DriveBackupInvalidSize -> R.string.drive_restore_size
                    error is DriveBackupException && error.httpStatus in listOf(401, 403) ->
                        R.string.drive_backup_permission_failed
                    driveStage == R.string.drive_restore_reading -> R.string.drive_restore_invalid
                    else -> R.string.drive_restore_failed
                }
            } finally {
                driveStage = null
            }
        }
    }

    internal fun authorizeDrive(email: String, token: String) {
        if (driveBusy || progressState.value || googleAccountEmail != email) return
        showDriveError(DriveAction.Upload, null)
        driveStage = R.string.drive_backup_checking
        viewModelScope.launch {
            try {
                val client = DriveBackupClient(token)
                ioThread { client.verifyAccount(email) }
                sharedPrefs.putString(DRIVE_CONNECTED_EMAIL, email)
                driveStage = R.string.drive_backup_preparing
                val name = WalletExportName.BACKUP.forTime(LocalDateTime.now())
                val file = ioThread { File.createTempFile("jvy-drive-", ".zip", context.cacheDir) }
                try {
                    ioThread { backupDataUseCase.exportToFile(Uri.fromFile(file)) }
                    driveStage = R.string.drive_backup_uploading
                    ioThread { client.upload(file, name) }
                } finally {
                    file.delete()
                }
                val saved = SavedWalletBackup(Instant.now(), name)
                sharedPrefs.putString(LAST_DRIVE_BACKUP, saved.encode())
                lastDriveBackup = saved
                sharedPrefs.putBoolean(SharedPrefs.DATA_BACKUP_COMPLETED, true)
                ivyContext.dataBackupCompleted = true
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                driveError = when {
                    error is DriveBackupException && error.httpStatus in listOf(401, 403) ->
                        R.string.drive_backup_permission_failed
                    driveStage == R.string.drive_backup_checking -> R.string.drive_backup_connect_failed
                    driveStage == R.string.drive_backup_preparing -> R.string.drive_backup_prepare_failed
                    else -> R.string.drive_backup_upload_failed
                }
            } finally {
                driveStage = null
            }
        }
    }

    internal fun setGoogleAccountEmail(email: String?) {
        if (driveBusy) return
        if (email != googleAccountEmail) {
            sharedPrefs.remove(DRIVE_CONNECTED_EMAIL)
            sharedPrefs.remove(LAST_DRIVE_BACKUP)
            driveError = null
            lastDriveBackup = null
        }
        if (email == null) sharedPrefs.remove(GOOGLE_ACCOUNT_EMAIL)
        else sharedPrefs.putString(GOOGLE_ACCOUNT_EMAIL, email)
        googleAccountEmail = email
    }

    private val currencyCode = mutableStateOf("")
    private val name = mutableStateOf("")
    private val currentTheme = mutableStateOf<Theme>(Theme.AUTO)
    private val lockApp = mutableStateOf(false)
    private val showNotifications = mutableStateOf(true)
    private val hideCurrentBalance = mutableStateOf(false)
    private val hideIncome = mutableStateOf(false)
    private val treatTransfersAsIncomeExpense = mutableStateOf(false)
    private val startDateOfMonth = mutableIntStateOf(1)
    private val progressState = mutableStateOf(false)
    internal val fileExportBusy get() = progressState.value
    private val currencyError = mutableStateOf<String?>(null)

    @Composable
    override fun uiState(): SettingsState {
        LaunchedEffect(Unit) {
            onStart()
        }

        return SettingsState(
            currencyCode = getCurrencyCode(),
            name = getName(),
            currentTheme = getCurrentTheme(),
            lockApp = getLockApp(),
            showNotifications = getShowNotifications(),
            hideCurrentBalance = getHideCurrentBalance(),
            treatTransfersAsIncomeExpense = getTreatTransfersAsIncomeExpense(),
            startDateOfMonth = getStartDateOfMonth(),
            progressState = getProgressState(),
            hideIncome = getHideIncome(),
            languageOptionVisible = isLanguageOptionVisible(),
            currencyError = currencyError.value,
        )
    }

    private suspend fun onStart() {
        initializeCurrency()
        initializeName()
        initializeCurrentTheme()
        initializeLockApp()
        initializeShowNotifications()
        initializeHideCurrentBalance()
        initializeHideIncome()
        initializeTransfersAsIncomeExpense()
        initializeStartDateOfMonth()
    }

    private suspend fun initializeCurrency() {
        val settings = ioThread {
            settingsDao.findFirst()
        }

        currencyCode.value = settings.currency
    }

    private suspend fun initializeName() {
        val settings = ioThread {
            settingsDao.findFirst()
        }

        name.value = settings.name
    }

    private suspend fun initializeCurrentTheme() {
        currentTheme.value = settingsAct(Unit).theme
    }

    fun setAccentColor(value: String?) {
        if (value == null) sharedPrefs.remove(SharedPrefs.ACCENT_COLOR)
        else sharedPrefs.putString(SharedPrefs.ACCENT_COLOR, value)
    }

    private fun initializeLockApp() {
        lockApp.value = sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false)
    }

    private fun initializeShowNotifications() {
        showNotifications.value = sharedPrefs.getBoolean(
            SharedPrefs.SHOW_NOTIFICATIONS, true
        )
    }

    private fun initializeHideCurrentBalance() {
        hideCurrentBalance.value =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)
    }

    private fun initializeHideIncome() {
        hideIncome.value =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false)
    }

    private fun initializeTransfersAsIncomeExpense() {
        treatTransfersAsIncomeExpense.value =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false)
    }

    private suspend fun initializeStartDateOfMonth() {
        startDateOfMonth.intValue = startDayOfMonthAct(Unit)
    }

    @Composable
    private fun getCurrencyCode(): String {
        return currencyCode.value
    }

    @Composable
    private fun getName(): String {
        return name.value
    }

    @Composable
    private fun getCurrentTheme(): Theme {
        return currentTheme.value
    }

    @Composable
    private fun getLockApp(): Boolean {
        return lockApp.value
    }

    @Composable
    private fun getShowNotifications(): Boolean {
        return showNotifications.value
    }

    @Composable
    private fun getHideCurrentBalance(): Boolean {
        return hideCurrentBalance.value
    }

    @Composable
    private fun getHideIncome(): Boolean {
        return hideIncome.value
    }

    @Composable
    private fun getTreatTransfersAsIncomeExpense(): Boolean {
        return treatTransfersAsIncomeExpense.value
    }

    @Composable
    private fun getStartDateOfMonth(): String {
        return startDateOfMonth.intValue.toString()
    }

    @Composable
    private fun getProgressState(): Boolean {
        return progressState.value
    }

    private fun isLanguageOptionVisible(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }

    override fun onEvent(event: SettingsEvent) {
        when (event) {
            is SettingsEvent.SetCurrency -> setCurrency(event.newCurrency)
            SettingsEvent.DismissCurrencyError -> currencyError.value = null
            is SettingsEvent.SetName -> setName(event.newName)
            SettingsEvent.ExportToCsv -> exportToCSV()
            SettingsEvent.BackupData -> exportToZip()
            SettingsEvent.SwitchTheme -> switchTheme()
            is SettingsEvent.SetLockApp -> setLockApp(event.lockApp)
            is SettingsEvent.SetShowNotifications -> setShowNotifications(event.showNotifications)
            is SettingsEvent.SetHideCurrentBalance -> setHideCurrentBalance(
                event.hideCurrentBalance
            )

            is SettingsEvent.SetHideIncome -> setHideIncome(
                event.hideIncome
            )

            is SettingsEvent.SetTransfersAsIncomeExpense -> setTransfersAsIncomeExpense(
                event.treatTransfersAsIncomeExpense
            )

            is SettingsEvent.SetStartDateOfMonth -> setStartDateOfMonth(event.startDate)

            SettingsEvent.DeleteCloudUserData -> deleteCloudUserData()
            SettingsEvent.DeleteAllUserData -> deleteAllUserData()
            SettingsEvent.SwitchLanguage -> switchLanguage()
        }
    }

    private fun setCurrency(newCurrency: String) {
        currencyError.value = null
        viewModelScope.launch {
            try {
                ioThread {
                    settingsWriter.save(settingsDao.findFirst().copy(currency = newCurrency))
                }
                currencyCode.value = newCurrency
            } catch (error: com.ivy.data.repository.WalletCurrencyChangeBlocked) {
                // A persistent, scrollable explanation is readable at large text sizes;
                // Android's two-line toast cannot explain this safety decision.
                currencyError.value = error.message
                return@launch
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                currencyError.value = "Could not change currency. Your existing amounts are unchanged."
                return@launch
            }
            // Optional rate fetching must not misreport a completed settings write
            // as an unchanged currency when the device is offline.
            try {
                ioThread { AssetCode.from(newCurrency).onRight { syncExchangeRatesUseCase.sync(it) } }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) { /* Existing values stay available offline. */ }
        }
    }

    private fun setName(newName: String) {
        name.value = newName

        viewModelScope.launch {
            ioThread {
                settingsWriter.save(
                    settingsDao.findFirst().copy(
                        name = newName
                    )
                )
            }
        }
    }

    private fun exportToCSV() {
        if (progressState.value || driveBusy) return
        ivyContext.createNewFile(
            WalletExportName.TRANSACTIONS.forTime(LocalDateTime.now())
        ) { fileUri ->
            viewModelScope.launch {
                progressState.value = true
                try {
                    val result = exportCsvUseCase.exportToFile(outputFile = fileUri)
                    if (result.isRight()) notifyExport(com.ivy.ui.R.string.jvy_export_saved)
                    else notifyExportFailure()
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (_: Exception) { notifyExportFailure() }
                finally { progressState.value = false }
            }
        }
    }

    private fun exportToZip() {
        if (progressState.value || driveBusy) return
        val suggestedName = WalletExportName.BACKUP.forTime(LocalDateTime.now())
        ivyContext.createNewFile(suggestedName) { fileUri ->
            viewModelScope.launch {
                progressState.value = true
                localBackupSaving = true
                backupFailed = false
                try {
                    val saved = ioThread {
                        backupDataUseCase.exportToFile(zipFileUri = fileUri)
                        SavedWalletBackup(Instant.now(), backupDisplayName(fileUri))
                    }
                    sharedPrefs.putString(LAST_WALLET_BACKUP, saved.encode())
                    lastWalletBackup = saved
                    sharedPrefs.putBoolean(SharedPrefs.DATA_BACKUP_COMPLETED, true)
                    ivyContext.dataBackupCompleted = true
                    notifyExport(com.ivy.ui.R.string.jvy_backup_saved)
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (_: WalletBackupAttachmentsTooLargeException) {
                    backupFailed = true
                    notifyExport(com.ivy.ui.R.string.jvy_backup_attachments_too_large)
                } catch (_: Exception) {
                    backupFailed = true
                    notifyExportFailure()
                } finally {
                    localBackupSaving = false
                    progressState.value = false
                }
            }
        }
    }

    private fun backupDisplayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf(String::isNotBlank) else null
            }
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private fun notifyExportFailure() = notifyExport(com.ivy.ui.R.string.jvy_export_failed)

    private fun notifyExport(message: Int) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
    }

    private fun switchTheme() {
        viewModelScope.launch {
            settingsAct.getSettingsWithNextTheme().run {
                updateSettingsAct(this)
                ivyContext.switchTheme(this.theme)
                currentTheme.value = this.theme
            }
        }
    }

    private fun setLockApp(lock: Boolean) {
        lockApp.value = lock

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, lock)
            refreshWidget(WalletBalanceWidgetReceiver::class.java)
        }
    }

    private fun setShowNotifications(notificationsShow: Boolean) {
        showNotifications.value = notificationsShow

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.SHOW_NOTIFICATIONS, notificationsShow)
        }
    }

    private fun setHideCurrentBalance(hideBalance: Boolean) {
        hideCurrentBalance.value = hideBalance

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, hideBalance)
            refreshWidget(WalletBalanceWidgetReceiver::class.java)
        }
    }

    private fun setHideIncome(isHideIncome: Boolean) {
        hideIncome.value = isHideIncome

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.HIDE_INCOME, isHideIncome)
        }
    }

    private fun setTransfersAsIncomeExpense(setTransfersAsIncomeExpense: Boolean) {
        treatTransfersAsIncomeExpense.value = setTransfersAsIncomeExpense

        viewModelScope.launch {
            sharedPrefs.putBoolean(
                SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE,
                treatTransfersAsIncomeExpense.value
            )
        }
    }

    private fun setStartDateOfMonth(startDate: Int) {
        viewModelScope.launch {
            when (val res = updateStartDayOfMonthAct(startDate)) {
                is Res.Err -> {}
                is Res.Ok -> {
                    startDateOfMonth.intValue = res.data
                }
            }
        }
    }

    private fun deleteCloudUserData() {
        viewModelScope.launch {
            cloudLogout()
        }
    }

    private fun cloudLogout() {
        viewModelScope.launch {
            logoutLogic.cloudLogout()
        }
    }

    private fun deleteAllUserData() {
        viewModelScope.launch {
            logout()
        }
    }

    private fun logout() {
        viewModelScope.launch {
            logoutLogic.logout()
        }
    }

    private fun switchLanguage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS)
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.data = Uri.fromParts("package", context.packageName, null)
            context.applicationContext.startActivity(intent)
        }
    }
}

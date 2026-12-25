package com.ivy.wallet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.room.invalidationTrackerFlow
import com.ivy.base.legacy.SharedPrefs
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.widget.budget.BudgetWidgetReceiver
import com.ivy.widget.home.HomeWidgetRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import androidx.work.Configuration
import com.ivy.base.legacy.appContext
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import timber.log.Timber.DebugTree
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import javax.inject.Inject

/**
 * Created by iliyan on 24.02.18.
 */
@HiltAndroidApp
class IvyAndroidApp : Application(), Configuration.Provider {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var authSession: com.ivy.security.AuthSessionController

    @Inject
    lateinit var database: IvyRoomDatabase

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        appContext = this
        authSession.initialize(this)
        applicationScope.launch {
            combine(authSession.settings, authSession.locked, authSession.storageError) { settings, locked, error ->
                // Wait for vault initialization: an initial OFF placeholder must never
                // overwrite a legacy lock preference while it is being migrated.
                if (locked == null) null else settings.enabled || error != null
            }.filterNotNull().distinctUntilChanged().collect { protectionEnabled ->
                com.ivy.base.legacy.SharedPrefs(this@IvyAndroidApp)
                    .putBoolean(com.ivy.base.legacy.SharedPrefs.APP_LOCK_ENABLED, protectionEnabled)
                com.ivy.widget.balance.WalletBalanceWidgetReceiver.updateBroadcast(this@IvyAndroidApp)
            }
        }

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            applicationScope.launch {
                val prefs = SharedPrefs(this@IvyAndroidApp)
                val privacy = combine(authSession.settings, authSession.locked, authSession.storageError,
                    prefs.observeBoolean(SharedPrefs.HIDE_CURRENT_BALANCE),
                    prefs.observeBoolean(SharedPrefs.APP_LOCK_ENABLED),
                ) { settings, locked, error, hidden, legacyLock ->
                    locked != false || settings.enabled || error != null || hidden || legacyLock
                }.distinctUntilChanged()
                merge(
                    database.invalidationTrackerFlow("budgets", "transactions", "accounts", "settings", "exchange_rates",
                        "categories", "goals", "goal_allocations", "saved_analytics", "settlements").map { Unit },
                    privacy.map { Unit },
                    prefs.observeInt(SharedPrefs.START_DATE_OF_MONTH, 1).map { Unit },
                ).conflate().collect {
                    try {
                        BudgetWidgetReceiver.refreshAll(this@IvyAndroidApp)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Timber.w("Budget widgets could not refresh")
                    }
                    try {
                        HomeWidgetRefresh.refreshAll(this@IvyAndroidApp)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Timber.w("Home widgets could not refresh")
                    }
                }
            }
        }

        applicationScope.launch {
            try {
                HomeWidgetRefresh.refreshAll(this@IvyAndroidApp)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Timber.w("Home widgets could not refresh on app start")
            }
        }

        if (BuildConfig.DEBUG) {
            Timber.plant(DebugTree())
        }
    }
}

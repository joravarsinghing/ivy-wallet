package com.ivy.data.backup

class WalletBackupPreview internal constructor(
    internal val payload: String,
    val format: WalletBackupFormat,
    val transactions: Int,
    val accounts: Int,
    val categories: Int,
    val currency: String?,
    val settlements: Int,
    val plannedPayments: Int,
    val budgets: Int,
    val goals: Int,
    val loans: Int,
    val netWorthItems: Int,
    val tags: Int,
    val savedReports: Int,
)

enum class WalletBackupFormat { ZIP, JSON }

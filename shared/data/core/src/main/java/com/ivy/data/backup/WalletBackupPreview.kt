package com.ivy.data.backup

import com.ivy.data.settlements.ReceiptImport
import java.io.File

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
    val reimbursementReceipts: Int = 0,
    val reimbursementReceiptBytes: Long = 0L,
    internal val receiptImports: List<ReceiptImport> = emptyList(),
    internal val stagingDirectory: File? = null,
) {
    /** Deletes the staged attachment copies. Safe to call more than once. */
    fun discard() {
        stagingDirectory?.deleteRecursively()
    }
}

enum class WalletBackupFormat { ZIP, JSON }

package com.ivy.data.backup

class WalletBackupPreview internal constructor(
    internal val payload: String,
    val format: WalletBackupFormat,
    val transactions: Int,
    val accounts: Int,
    val categories: Int,
    val currency: String?,
    val settlements: Int,
)

enum class WalletBackupFormat { ZIP, JSON }

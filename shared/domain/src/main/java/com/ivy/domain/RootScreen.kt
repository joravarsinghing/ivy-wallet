package com.ivy.domain

interface RootScreen {
    /**
     * BuildConfig.DEBUG
     */
    val isDebug: Boolean

    /**
     * BuildConfig.VERSION_NAME
     */
    val buildVersionName: String

    /**
     * BuildConfig.VERSION_CODE
     */
    val buildVersionCode: Int

    fun reviewIvyWallet(dismissReviewCard: Boolean)

    fun shareIvyWallet()

    fun openUrlInBrowser(url: String)

    fun openGooglePlayAppPage(appId: String)

    fun <T> pinWidget(widget: Class<T>)
}

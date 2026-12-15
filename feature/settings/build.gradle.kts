plugins {
    id("ivy.feature")
}

// A public OAuth client ID from Jvy's own Google Cloud project.
val googleWebClientId = providers.gradleProperty("jvyGoogleWebClientId")
    .orElse(providers.environmentVariable("JVY_GOOGLE_WEB_CLIENT_ID"))
    .getOrElse("")
require(googleWebClientId.isEmpty() || googleWebClientId.matches(Regex("[a-zA-Z0-9-]+\\.apps\\.googleusercontent\\.com"))) {
    "Use a Google OAuth web client ID for jvyGoogleWebClientId."
}

android {
    namespace = "com.ivy.settings"
    buildFeatures.buildConfig = true
    defaultConfig.buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
}

dependencies {
    implementation("com.google.android.gms:play-services-auth:21.1.1")
    implementation(libs.kotlin.coroutines.googleplay.temp)
    implementation(libs.androidx.credential.manager)
    implementation(libs.androidx.credential.play.auth)
    implementation(libs.google.identity.googleid)
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)
    implementation(projects.temp.legacyCode)
    implementation(projects.temp.oldDesign)
    implementation(projects.widget.balance)

    testImplementation(projects.shared.ui.testing)
}

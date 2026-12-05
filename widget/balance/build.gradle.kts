plugins {
    id("ivy.widget")
}

android {
    namespace = "com.ivy.widget.balance"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.security)
    implementation(libs.compose.material3)
    implementation(libs.compose.activity)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)

    implementation(projects.temp.oldDesign)
    implementation(projects.widget.sharedBase)
    implementation(projects.temp.legacyCode)
}

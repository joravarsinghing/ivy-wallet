plugins {
    id("ivy.widget")
}

android {
    namespace = "com.ivy.widget.home"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.domain)
    implementation(projects.shared.security)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)
    implementation(projects.temp.legacyCode)
    implementation(projects.temp.oldDesign)
    implementation(projects.widget.sharedBase)
    implementation(libs.compose.material3)
    implementation(libs.compose.activity)
}

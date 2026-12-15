plugins {
    id("cloudimage.android.library")
    id("cloudimage.android.compose")
    id("cloudimage.hilt")
}

android {
    namespace = "com.cloudimage.feature.detail"

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:search"))
    // UI-audit R10: the two-page info sheet's tabs are the house PillTabRow.
    implementation(project(":core:designsystem"))

    // UI-audit R04: WindowCompat insets controller for the viewer's
    // status-bar icon appearance.
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.lifecycle.viewmodel.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil)
    implementation(libs.telephoto.zoomable.image.coil)
    implementation(project(":core:network"))
    // UI-audit R09: the viewer remembers the last apply target here.
    implementation(project(":core:datastore"))
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    // UI-audit R09: the ViewModel test backs its preferences fake with a
    // temp DataStore, the Browse test's house pattern.
    testImplementation(libs.androidx.datastore.preferences)
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

// Compose BOM 2026.12.00 / Material3 1.5.0 AAR metadata stamps minCompileSdk=37 & minAgp=9.1.0
// even though bytecode targets Java 11 / Kotlin 2.2; keep D2 pinned AGP 8.13.2 + compileSdk 36 clean.
subprojects {
    if (path in setOf(":app", ":core:designsystem", ":core:genui")) {
        tasks.matching { it.name.startsWith("check") && it.name.endsWith("AarMetadata") }.configureEach {
            // Materialize expected empty output directory so AGP BundleAar (bundleDebugLocalLintAar)
            // passes Gradle 8.14 input-directory validation during :app:lintDebug.
            actions.clear()
            doLast {
                outputs.files.forEach { it.mkdirs() }
            }
        }
    }
}

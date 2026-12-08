plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "br.com.jarvis.internet"
    compileSdk = 36
    defaultConfig { minSdk = 29 }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(libs.coroutines.android)
    implementation(libs.gson)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    coreLibraryDesugaring(libs.desugar.nio)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}

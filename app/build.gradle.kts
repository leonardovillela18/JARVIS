plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "br.com.jarvis"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "br.com.jarvis"
        minSdk = 29
        targetSdk = 36
        versionCode = providers.gradleProperty("jarvisVersionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("jarvisVersionName").getOrElse("0.1.0")
        manifestPlaceholders["updateRepository"] = providers.gradleProperty("jarvisUpdateRepository").getOrElse("")
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":engines:intelligence"))
    implementation(project(":engines:utility"))
    implementation(project(":engines:tasks"))
    implementation(project(":engines:communication"))
    implementation(libs.play.auth)
    implementation(libs.work.runtime)
    implementation(project(":engines:planner"))
    implementation(project(":engines:routines"))
    implementation(project(":engines:vision"))
    implementation(project(":engines:memory"))
    implementation(project(":engines:ai"))
    implementation(project(":engines:hybrid-ai"))
    implementation(project(":engines:voice"))
    implementation(project(":engines:speech"))
    implementation(project(":engines:tool"))
    implementation(project(":engines:smart-home"))
    implementation(project(":engines:automation"))
    implementation(project(":engines:internet"))
    implementation(project(":engines:update"))
    implementation(project(":engines:desktop"))
    implementation(project(":engines:remote-desktop"))
    coreLibraryDesugaring(libs.desugar.nio)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}

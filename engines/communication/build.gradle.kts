plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.kapt)
}

android {
    namespace = "br.com.jarvis.communication"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

kapt {
    arguments {
        arg("room.schemaLocation", file("schemas").path)
    }
}

dependencies {
    implementation(project(":engines:memory"))
    implementation(libs.room.runtime)
    implementation(libs.coroutines.android)
    kapt(libs.room.compiler)
    implementation(libs.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}

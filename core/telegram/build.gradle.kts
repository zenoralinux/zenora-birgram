import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    id("com.google.devtools.ksp") version "2.3.7"
    id("com.google.dagger.hilt.android")
}

// Read local.properties through Gradle's provider API so Configuration Cache
// can track credential-file changes and safely reuse the configured project.
val localPropertiesText = providers
    .fileContents(rootProject.layout.projectDirectory.file("local.properties"))
    .asText
    .orElse("")
    .get()

val properties = Properties().apply {
    load(StringReader(localPropertiesText))
}

val apiId = properties.getProperty("api_id")?.takeIf { it.isNotBlank() } ?: "\"\\\"\\\""
val apiHash = properties.getProperty("api_hash")?.takeIf { it.isNotBlank() } ?: "\"\\\"\\\""

android {
    namespace = "org.gaziz.birgram.core.telegram"
    compileSdk {
        version = release(37)
    }
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        buildConfigField("String", "API_ID", apiId)
        buildConfigField("String", "API_HASH", apiHash)
        minSdk = 28

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    //Android framework
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    //Junit and tests
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    //Internal modules
    implementation(project(":core:tdlib"))
    //Hilt
    ksp(libs.hilt.android.compiler)
    implementation(libs.hilt.android)
}

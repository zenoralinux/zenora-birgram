import java.io.StringReader
import java.util.Properties
import org.gradle.api.GradleException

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

fun requiredTelegramProperty(name: String): String {
    return properties.getProperty(name)
        ?.trim()
        ?.removeSurrounding("\"")
        ?.takeIf { it.isNotBlank() }
        ?: throw GradleException(
            "Missing '$name' in local.properties. Set TELEGRAM_API_ID and TELEGRAM_API_HASH for CI builds."
        )
}

val apiIdValue = requiredTelegramProperty("api_id")
if (!apiIdValue.matches(Regex("[0-9]+"))) {
    throw GradleException("'api_id' must contain only digits.")
}
val apiHashValue = requiredTelegramProperty("api_hash")

fun asBuildConfigString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val apiId = asBuildConfigString(apiIdValue)
val apiHash = asBuildConfigString(apiHashValue)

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

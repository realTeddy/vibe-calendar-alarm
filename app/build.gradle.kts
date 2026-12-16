import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

/** Runs a git command and returns its trimmed output, or null if git is unavailable. */
fun git(vararg args: String): String? = try {
    val process = ProcessBuilder("git", *args)
        .directory(rootDir)
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().readText().trim()
    if (process.waitFor() == 0) output else null
} catch (e: Exception) {
    null
}

/** Version code: -PversionCode, then $VERSION_CODE, then the number of v* git tags. */
fun resolveVersionCode(): Int {
    (findProperty("versionCode")?.toString() ?: System.getenv("VERSION_CODE"))
        ?.toIntOrNull()
        ?.let { return it }
    val tagCount = git("tag", "--list", "v*")?.lines()?.count { it.isNotBlank() } ?: 0
    return maxOf(1, tagCount)
}

/** Version name: -PversionName, then $VERSION_NAME, then the latest git tag. */
fun resolveVersionName(): String {
    (findProperty("versionName")?.toString() ?: System.getenv("VERSION_NAME"))
        ?.takeIf { it.isNotBlank() }
        ?.let { return it }
    return git("describe", "--tags", "--abbrev=0")?.removePrefix("v")?.takeIf { it.isNotBlank() }
        ?: "1.0.0"
}

val releaseKeystore = file(findProperty("KEYSTORE_FILE")?.toString() ?: "keystore.jks")

android {
    namespace = "me.tewodros.vibecalendaralarm"
    compileSdk = 36

    defaultConfig {
        applicationId = "me.tewodros.vibecalendaralarm"
        minSdk = 26
        targetSdk = 36
        versionCode = resolveVersionCode()
        versionName = resolveVersionName()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore.exists()) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}

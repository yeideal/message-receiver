/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val releaseStoreFile = providers.environmentVariable("ANDROID_KEYSTORE_PATH")
val releaseStorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS")
val releaseKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD")
val releaseSigningAvailable = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { it.isPresent }

// Keep the texts in one source of truth and include them in every APK.
abstract class GenerateLicenseAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceTexts: ConfigurableFileCollection

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val thirdPartyTexts: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:javax.inject.Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun generate() {
        files.sync {
            into(outputDirectory)
            into("licenses") {
                from(sourceTexts)
                from(thirdPartyTexts) { into("third-party") }
            }
        }
    }
}
val prepareLicenseAssets = tasks.register<GenerateLicenseAssets>("prepareLicenseAssets") {
    outputDirectory.set(layout.buildDirectory.dir("generated/licenseAssets"))
    sourceTexts.from(rootProject.file("LICENSE"), rootProject.file("NOTICE"),
        rootProject.file("THIRD_PARTY_NOTICES.txt"), rootProject.file("runtime-components.txt"))
    thirdPartyTexts.set(rootProject.layout.projectDirectory.dir("third-party-licenses"))
}
androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(prepareLicenseAssets, GenerateLicenseAssets::outputDirectory)
}
val verifyLicenseInventory = tasks.register("verifyLicenseInventory") {
    // Resolve only on execution; compare actual release binaries rather than BOM entries.
    doLast {
        val expected = rootProject.file("runtime-components.txt").readLines()
            .map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val actual = configurations.getByName("releaseRuntimeClasspath").resolvedConfiguration
            .resolvedArtifacts.map { it.moduleVersion.id.toString() }.toSet()
        check(expected == actual) {
            "Refresh third-party license review. Added: ${actual - expected}; removed: ${expected - actual}"
        }
    }
}
tasks.named("preBuild") { dependsOn(verifyLicenseInventory) }

android {
    namespace = "com.mistong.tools.msgreceiver"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.mistong.tools.msgreceiver"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningAvailable) {
            create("release") {
                storeFile = file(releaseStoreFile.get())
                storePassword = releaseStorePassword.get()
                keyAlias = releaseKeyAlias.get()
                keyPassword = releaseKeyPassword.get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.uiautomator)
}

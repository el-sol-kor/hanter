import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing material is deliberately NOT stored in the source tree. Put the upload keystore and
// passwords in ~/.gradle/gradle.properties (or CI secrets) under these names. Without them the
// release APK/AAB is unsigned and cannot be uploaded to Google Play.
val uploadStoreFile = providers.gradleProperty("HANTER_UPLOAD_STORE_FILE").orNull
    ?: providers.environmentVariable("HANTER_UPLOAD_STORE_FILE").orNull
val uploadStorePassword = providers.gradleProperty("HANTER_UPLOAD_STORE_PASSWORD").orNull
    ?: providers.environmentVariable("HANTER_UPLOAD_STORE_PASSWORD").orNull
val uploadKeyAlias = providers.gradleProperty("HANTER_UPLOAD_KEY_ALIAS").orNull
    ?: providers.environmentVariable("HANTER_UPLOAD_KEY_ALIAS").orNull
val uploadKeyPassword = providers.gradleProperty("HANTER_UPLOAD_KEY_PASSWORD").orNull
    ?: providers.environmentVariable("HANTER_UPLOAD_KEY_PASSWORD").orNull

android {
    namespace = "com.moa.terminal"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    signingConfigs {
        if (!uploadStoreFile.isNullOrBlank() && !uploadStorePassword.isNullOrBlank() &&
            !uploadKeyAlias.isNullOrBlank() && !uploadKeyPassword.isNullOrBlank()
        ) {
            create("upload") {
                storeFile = file(uploadStoreFile)
                storePassword = uploadStorePassword
                keyAlias = uploadKeyAlias
                keyPassword = uploadKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.elsol.hanter"
        minSdk = 26
        targetSdk = 37
        versionCode = 47
        versionName = "1.1.41"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("upload")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric keeps its download cache and lock under user.home. Point the test JVM
            // at a writable build directory so sandboxed/CI environments work without touching ~.
            val testHome = project.layout.buildDirectory.dir("test-home").get().asFile
            val testTmp = File(testHome, "tmp")
            it.systemProperty("user.home", testHome.absolutePath)
            it.systemProperty("java.io.tmpdir", testTmp.absolutePath)
            // Optional offline Robolectric runtime (useful in sandboxed/CI builds).
            System.getenv("MOA_ROBOLECTRIC_DEPS")?.let { deps ->
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", deps)
            }
            it.doFirst {
                testHome.mkdirs()
                testTmp.mkdirs()
            }
        }
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1"
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    testImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Pure-Java SSH/SFTP client. Only password authentication is enabled by the app.
    implementation("com.github.mwiede:jsch:0.2.21")
    // JSch uses its BouncyCastle EdDSA provider on Android (API 26+ does not have Java 15 JCE Ed25519).
    // Without bcprov the ssh-ed25519 host-key algorithm is silently omitted from the client proposal.
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    implementation("net.i2p.crypto:eddsa:0.3.0")

    // Markdown preview inside the built-in text editor.
    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:ext-tables:4.6.2")
    implementation("io.noties.markwon:ext-strikethrough:4.6.2")
    implementation("io.noties.markwon:ext-tasklist:4.6.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

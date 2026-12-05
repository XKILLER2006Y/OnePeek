import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
}

val gitCommitId = rootProject.extra["gitCommitId"] as String
val gitCommitCount = rootProject.extra["gitCommitCount"] as Int
val appVersionName = rootProject.extra["appVersionName"] as String

android {
    namespace = "io.github.sheikhmehraann.onepeek"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.sheikhmehraann.onepeek"
        minSdk = 26
        targetSdk = 36
        versionCode = gitCommitCount
        versionName = appVersionName

        buildConfigField("String", "COMMIT_HASH", "\"$gitCommitId\"")
    }

    flavorDimensions += "xposed"

    productFlavors {
        create("universal") {
            dimension = "xposed"
            buildConfigField("String", "XPOSED_FLAVOR", "\"universal-api82\"")
        }
        create("api102") {
            dimension = "xposed"
            buildConfigField("String", "XPOSED_FLAVOR", "\"libxposed-api102\"")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        val envKeystore = System.getenv("ONEPEEK_KEYSTORE_PATH")
            ?.takeIf { it.isNotBlank() }
            ?.let(::file)
            ?.takeIf { it.isFile }
        val defaultKeystore = file(System.getProperty("user.home") + "/.android/onepeek.keystore")
            .takeIf { it.isFile }
        val keystoreFile = envKeystore ?: defaultKeystore

        if (keystoreFile != null) {
            register("release") {
                storeFile = keystoreFile
                storePassword = System.getenv("ONEPEEK_STORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "onepeek"
                keyAlias = System.getenv("ONEPEEK_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "onepeek"
                keyPassword = System.getenv("ONEPEEK_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "onepeek"
            }
        }
    }

    buildTypes {
        getByName("release") {
            // Keep ProxyBillingActivity and BillingClient class names intact for host manifest resolution.
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "**"
            merges += "META-INF/xposed/*"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    "universalCompileOnly"(libs.xposed.legacy.api)
    "api102CompileOnly"(libs.libxposed.api)
    // Billing 9.1.0 exposes QueryProductDetailsResult, UnfetchedProduct, ReplacementMode, and suspended subs while retaining ProxyBillingActivity.
    implementation(libs.play.billing)
    testImplementation(libs.junit)
}

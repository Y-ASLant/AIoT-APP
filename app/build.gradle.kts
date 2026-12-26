plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.ksp)
}

ktlint {
    android.set(true)
    baseline.set(file("ktlint-baseline.xml"))
    outputColorName.set("NONE")
    filter {
        exclude("**/build/**")
        exclude("**/generated/**")
    }
    reporters {
        reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.CHECKSTYLE)
        reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.SARIF)
    }
}

android {
    namespace = "compose.iot"

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "compose.iot"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("VERSION_CODE") as? String)?.toInt() ?: 20260412
        versionName = (project.findProperty("VERSION_NAME") as? String) ?: "1.5.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file("../ASLant")
            storePassword = "ASLant"
            keyAlias = "ASLant"
            keyPassword = "ASLant"
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    androidResources {
        localeFilters += listOf("zh", "en")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "META-INF/**"
            excludes += "kotlin/**"
        }
    }
}

androidComponents {
    onVariants { variant ->
        // 调试使用通用 APK，发布保留 CI 的两个 ARM 安装包。
        val isDebug = variant.buildType == "debug"
        variant.outputs.forEach { output ->
            val isUniversal = output.filters.isEmpty()
            output.enabled.set(if (isDebug) isUniversal else !isUniversal)
        }
    }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    lintChecks(libs.androidx.material3.lint)

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.org.eclipse.paho.client.mqttv3)
    implementation(libs.timber)
}

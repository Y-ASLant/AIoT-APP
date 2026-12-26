import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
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

val signingFile = File(System.getProperty("user.home"), ".android/aiot-legacy/signing.properties")
val signingKeys = listOf("AIOT_KEYSTORE", "AIOT_KEY_ALIAS", "AIOT_STORE_PASSWORD", "AIOT_KEY_PASSWORD")
val signingEnv = signingKeys.associateWith { providers.environmentVariable(it).orNull }
// 整组选择来源，避免把本机密码与 CI 或临时指定的密钥库混用。
val useSigningEnv = signingEnv.values.any { it != null } || providers.environmentVariable("GITHUB_ACTIONS").orNull == "true"
val releaseSigning =
    if (useSigningEnv) {
        signingEnv
    } else {
        val local = Properties()
        if (signingFile.isFile) signingFile.reader(Charsets.UTF_8).use { local.load(it) }
        signingKeys.associateWith { local.getProperty(it) }
    }
val missingSigningKeys = signingKeys.filter { releaseSigning[it].isNullOrBlank() }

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
        versionCode = (project.findProperty("VERSION_CODE") as? String)?.toInt() ?: 20261226
        versionName = (project.findProperty("VERSION_NAME") as? String) ?: "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs.create("release") {
        storeFile = releaseSigning["AIOT_KEYSTORE"]?.takeIf { it.isNotBlank() }?.let { path ->
            if (useSigningEnv) rootProject.file(path) else signingFile.parentFile.resolve(path)
        }
        storePassword = releaseSigning["AIOT_STORE_PASSWORD"]
        keyAlias = releaseSigning["AIOT_KEY_ALIAS"]
        keyPassword = releaseSigning["AIOT_KEY_PASSWORD"]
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
    if (missingSigningKeys.isNotEmpty()) {
        val source = if (useSigningEnv) "环境变量" else signingFile.path
        val reason = "Release 签名配置不完整：$source 缺少 ${missingSigningKeys.joinToString()}。请参考 docs/mise.md。"
        val requireSigning = tasks.register("requireReleaseSigning") {
            doLast { throw GradleException(reason) }
        }
        onVariants(selector().withBuildType("release")) { it.lifecycleTasks.registerPreBuild(requireSigning) }
    }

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
    implementation(libs.androidx.animation)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.material3)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.icons)
    implementation(libs.miuix.preference)

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.org.eclipse.paho.client.mqttv3)
    implementation(libs.timber)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jsonpath)
    implementation(libs.zxing.core)
    implementation(libs.zxing.embedded)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

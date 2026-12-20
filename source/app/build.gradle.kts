plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProperties = buildMap<String, String> {
    val f = rootProject.file("local.properties")
    if (f.exists()) {
        f.readLines().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0 && !line.trimStart().startsWith('#')) {
                put(line.substring(0, idx).trim(), line.substring(idx + 1).trim())
            }
        }
    }
}

android {
    namespace = "com.nyapic.app"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.nyapic.app"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    signingConfigs {
        // 开发阶段固定签名：覆盖 AGP 自动生成的 debug 配置，改用随仓库提交的
        // debug.keystore，保证每次构建签名一致，避免覆盖安装时因签名不同而报
        // "包名冲突 / 更新不兼容"。
        getByName("debug") {
            storeFile = rootProject.file("app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            storeFile = rootProject.file(localProperties["keystore.file"] ?: "release-keystore.jks")
            storePassword = localProperties["keystore.password"] ?: ""
            keyAlias = localProperties["keystore.keyAlias"] ?: "nyapic"
            keyPassword = localProperties["keystore.keyPassword"] ?: ""
        }
    }

    buildTypes {
        debug {
            // 覆盖默认自动生成的 ~/.android/debug.keystore，统一使用仓库内的固定签名
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    sourceSets["main"].jniLibs.srcDirs(rootProject.file("rust/jniLibs"))
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))
    implementation(project(":feature:albums"))
    implementation(project(":feature:browse"))
    implementation(project(":feature:tags"))
    implementation(project(":feature:viewer"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.material)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    debugImplementation(libs.compose.ui.tooling)
}

val rustBuild = tasks.register<Exec>("buildRust") {
    workingDir = rootProject.file("rust")
    val sdk = android.sdkDirectory.absolutePath
    val ndk = android.ndkDirectory.absolutePath
    environment("ANDROID_SDK_ROOT", sdk)
    environment("ANDROID_NDK_HOME", ndk)
    if (System.getProperty("os.name").startsWith("Windows")) {
        commandLine(
            "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
            "-File", rootProject.file("scripts/build-rust.ps1").absolutePath
        )
    } else {
        commandLine("bash", rootProject.file("scripts/build-rust.sh").absolutePath)
    }
}

tasks.named("preBuild").configure {
    dependsOn(rustBuild)
}

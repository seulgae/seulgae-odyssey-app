import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

// 루트 keystore.properties가 완전할 때만 release 서명을 쓴다(아니면 서명 없는 APK, 디버그 빌드는 영향 없음).
val keystoreFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) }
}
val signingKeys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
val releaseStoreFile: File? = run {
    if (!keystoreFile.exists()) return@run null
    val blank = signingKeys.filter { keystoreProps.getProperty(it).isNullOrBlank() }
    if (blank.isNotEmpty()) {
        logger.warn("keystore.properties에 비었거나 없는 항목이 있어 release 서명을 건너뛰어요: $blank")
        return@run null
    }
    val f = rootProject.file(keystoreProps.getProperty("storeFile").trim())
    if (!f.exists()) {
        logger.warn("keystore.properties의 storeFile을 찾을 수 없어 release 서명을 건너뛰어요: $f")
        return@run null
    }
    f
}

android {
    namespace = "com.seulgae.odyssey.app"
    // 최신 androidx 라이브러리가 compileSdk 37 이상을 요구한다. targetSdk는 36 유지.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.seulgae.odyssey.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // 운영 서버 주소(내보내기·불러오기).
        buildConfigField("String", "SERVER_URL", "\"https://seulgae-lab.tail2fcf41.ts.net:8443/\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword").trim()
                keyAlias = keystoreProps.getProperty("keyAlias").trim()
                keyPassword = keystoreProps.getProperty("keyPassword").trim()
            }
        }
    }

    buildTypes {
        release {
            if (releaseStoreFile != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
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

    lint {
        // minSdk 26보다 높은 API 호출이 경고로 묻히지 않게 오류로 올린다.
        error += "NewApi"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // MigrationTestHelper(Robolectric)는 디버그 병합 assets에서 내보낸 스키마 JSON을 읽는다.
    // 릴리스 APK에는 들어가지 않는다.
    sourceSets {
        getByName("debug") {
            assets.directories.add("$projectDir/schemas")
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.okhttp.mockwebserver3)
}

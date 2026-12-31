plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "cz.marek.healthforge"
    compileSdk = 36

    defaultConfig {
        applicationId = "cz.marek.healthforge"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }

    // Vlastní klíč z proměnných prostředí nebo ze složky klic vedle projektu (viz README), jinak ladicí klíč stroje.
    val near = rootProject.file("../klic/healthforge-podpis.jks")
    val pass = rootProject.file("../klic/heslo.txt")
    val ks = System.getenv("KEYSTORE_FILE").orEmpty().ifEmpty { if (near.exists() && pass.exists()) near.path else "" }
    val pw = System.getenv("KEYSTORE_PASSWORD") ?: if (pass.exists()) pass.readText().trim() else ""
    signingConfigs {
        if (ks.isNotEmpty()) create("vlastni") {
            storeFile = file(ks)
            storePassword = pw
            keyAlias = System.getenv("KEY_ALIAS") ?: "healthforge"
            keyPassword = pw
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (ks.isNotEmpty()) "vlastni" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "2g"; it.systemProperty("robolectric.graphicsMode", "NATIVE"); it.systemProperty("obrazky", (project.findProperty("obrazky") ?: "").toString()) } } }
    packaging { resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES") } }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.health.connect:connect-client:1.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.health.connect:connect-testing:1.0.0-alpha03")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

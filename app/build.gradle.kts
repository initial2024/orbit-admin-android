plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing keys are supplied only at protected release time. They are never checked in.
val orbitReleaseKeystoreFile = System.getenv("ORBIT_RELEASE_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
val orbitReleaseKeystorePassword = System.getenv("ORBIT_RELEASE_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val orbitReleaseKeyAlias = System.getenv("ORBIT_RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val orbitReleaseKeyPassword = System.getenv("ORBIT_RELEASE_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val orbitReleaseSigningReady = listOf(
    orbitReleaseKeystoreFile, orbitReleaseKeystorePassword,
    orbitReleaseKeyAlias, orbitReleaseKeyPassword
).all { it != null }

android {
    // Only the separate compact instrumentation job opts into minified tests.
    // Every existing Debug/Keystore workflow continues using debug by default.
    testBuildType = if (providers.gradleProperty("orbit.instrumentCompact").orNull == "true")
        "compact" else "debug"
    namespace = "de.kango99w.orbitadmin"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.kango99w.orbitadmin"
        minSdk = 30
        targetSdk = 35
        versionCode = 67
        versionName = "0.9.50"
        // Owner-selected dedicated first-party origin; explicit empty property disables networking.
        // Reject arbitrary build-time destinations for independent REPI owner credentials.
        val approvedRepiOrigin = "https://repi.kango99w.de"
        val repiOrigin = providers.gradleProperty("orbit.repiPrivateOrigin").orNull ?: approvedRepiOrigin
        require(repiOrigin.isEmpty() || repiOrigin == approvedRepiOrigin) {
            "REPI private origin must be the approved first-party service or empty"
        }
        buildConfigField("String", "REPI_PRIVATE_ORIGIN", "\"$repiOrigin\"")
        // AVENQIR browser-only is the default; this does not affect Orbit Mail credentials.
        buildConfigField("boolean", "AVENQIR_NATIVE_PASSKEY_ENABLED",
            (providers.gradleProperty("orbit.avenqirNativePasskey").orNull == "true").toString())
        // Firebase mobile config values are public identifiers, not service-account secrets.
        // All four must be provided or the optional background push client stays off.
        val fcmNames = listOf("ORBIT_FIREBASE_APP_ID", "ORBIT_FIREBASE_API_KEY",
            "ORBIT_FIREBASE_SENDER_ID", "ORBIT_FIREBASE_PROJECT_ID")
        for (name in fcmNames) {
            val value = (System.getenv(name) ?: "").replace("\\", "\\\\").replace("\"", "\\\"")
            buildConfigField("String", name, "\"${value}\"")
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("orbitRelease") {
            if (orbitReleaseSigningReady) {
                storeFile = file(requireNotNull(orbitReleaseKeystoreFile))
                storePassword = requireNotNull(orbitReleaseKeystorePassword)
                keyAlias = requireNotNull(orbitReleaseKeyAlias)
                keyPassword = requireNotNull(orbitReleaseKeyPassword)
            }
        }
    }
    buildTypes {
        // Experimental storage-optimized *test* variant. It uses exactly the
        // same package name, features and debug signing as the baseline.
        // Keep the normal debug variant until the size, runtime, and
        // auth/WebView/FCM instrumentation gates pass for this variant.
        create("compact") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Only a separately installed test app receives a different Android ID.
        create("compactPreview") {
            initWith(getByName("compact"))
            applicationIdSuffix = ".compactpreview"
            versionNameSuffix = "-compactpreview"
            matchingFallbacks += listOf("compact", "debug")
            // Separate preview package must not receive production REPI credentials.
            buildConfigField("String", "REPI_PRIVATE_ORIGIN", "\"\"")
            // Never register test app push credentials or production FCM tokens.
            for (name in listOf(
                "ORBIT_FIREBASE_APP_ID", "ORBIT_FIREBASE_API_KEY",
                "ORBIT_FIREBASE_SENDER_ID", "ORBIT_FIREBASE_PROJECT_ID"
            )) buildConfigField("String", name, "\"\"")
        }
        // Debug uses the same application ID as the user's installed app.
        // Its ephemeral CI signature requires uninstalling the old APK first.
        // No signing keys are generated, copied, or claimed to be reusable.
        release {
            // No environment secrets = unsigned release; publishing must reject it.
            if (orbitReleaseSigningReady)
                signingConfig = signingConfigs.getByName("orbitRelease")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-release.pro")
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
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.fragment:fragment:1.8.6")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.browser:browser:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.4")
    implementation(platform("com.google.firebase:firebase-bom:35.1.0"))
    implementation("com.google.firebase:firebase-messaging")
    // Persistent, network-constrained retry for Firebase token rotation.
    implementation("androidx.work:work-runtime:2.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.05.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "cn.sandatt.ytdlpandroid"
    compileSdk = 36

    defaultConfig {
        applicationId = "cn.sandatt.ytdlpandroid"
        minSdk = 24
        targetSdk = 36
        versionCode = 10
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    // Windows and Android package the same plugin sources; no hand-copied assets.
    sourceSets.getByName("main").assets.srcDir("../../plugins")
    sourceSets.getByName("main").assets.exclude("**/__pycache__/**", "**/*.pyc", "**/*.pyo")

    packaging {
        jniLibs {
            useLegacyPackaging = true
            // x86 exists only as a local legacy-emulator aid; user APKs target phone ABIs.
            excludes += "**/x86/**"
            // App-owned ARM64 runtime includes curl_cffi; prefer it over the
            // bootstrap Python 3.12 runtime from youtubedl-android 0.18.1.
            pickFirsts += setOf("lib/arm64-v8a/libpython.so", "lib/arm64-v8a/libpython.zip.so")
        }
        resources.excludes += setOf(
            "/META-INF/AL2.0",
            "/META-INF/LGPL2.1",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*"
        )
    }

    splits {
        abi {
            isEnable = true
            reset()
            include(*providers.gradleProperty("targetAbis")
                .orElse("arm64-v8a,armeabi-v7a").get().split(",").toTypedArray())
            isUniversalApk = providers.gradleProperty("universalApk").orNull == "true"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Signed after packaging by scripts/sign-android-release.py. Android 9+
            // rotates to the private release key; older devices keep upgrade compatibility.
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
}

kotlin {
    jvmToolchain(17)
}

kapt {
    correctErrorTypes = true
}

val verifyArm64PythonRuntime by tasks.registering {
    val expected = mapOf(
        "libpython.so" to "4f8d78ede7fc26e96e99342dd83ce42d32c9b4d0806bc9a99ff7151396269b25",
        "libpython.zip.so" to "f2595d85c42e444ac0228d794ab88b43a5978c05268325cf5c7a2a22cea60346",
    )
    doLast {
        expected.forEach { (name, hash) ->
            val runtime = file("src/main/jniLibs/arm64-v8a/$name")
            check(runtime.isFile) { "Run python scripts/prepare-android-curl-runtime.py from the repository root." }
            val actual = MessageDigest.getInstance("SHA-256")
                .digest(runtime.readBytes()).joinToString("") { "%02x".format(it) }
            check(actual == hash) { "ARM64 runtime checksum mismatch: $name. Re-run the preparation script." }
        }
    }
}
tasks.named("preBuild") { dependsOn(verifyArm64PythonRuntime) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.google.android.material:material:1.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    kapt("androidx.room:room-compiler:2.7.2")

    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:aria2c:0.18.1")
    // The library exposes VideoInfo through Jackson but declares Jackson as runtime-only.
    // Prefetching parses its --dump-single-json output on the app side, so it must be present
    // on the compile classpath as well. Keep the version aligned with youtubedl-android 0.18.1.
    implementation("com.fasterxml.jackson.core:jackson-databind:2.11.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test:2.1.21")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

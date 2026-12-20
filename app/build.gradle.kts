plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.protobuf")
}

android {
    namespace = "com.mtga.legacy.nexaview"
    compileSdk = 36

    fun propOrEnv(name: String): String? {
        val fromProp = project.findProperty(name) as String?
        if (!fromProp.isNullOrBlank()) return fromProp
        val fromEnv = System.getenv(name)
        if (!fromEnv.isNullOrBlank()) return fromEnv
        return null
    }

    val releaseStoreFile = rootProject.file("keystore/release.keystore")
    val releaseStorePassword = propOrEnv("RELEASE_STORE_PASSWORD")
    val releaseKeyAlias = propOrEnv("RELEASE_KEY_ALIAS")
    val releaseKeyPassword = propOrEnv("RELEASE_KEY_PASSWORD")
    val hasReleaseSigning =
        releaseStoreFile.isFile &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank()
    val appVersionName = project.findProperty("versionName") as String? ?: "0.1.0"
    val requestedUpdateChannel = (project.findProperty("updateChannel") as String?)?.trim()?.lowercase()
    val defaultUpdateChannel = if (requestedUpdateChannel == "test") "test" else "formal"
    val semanticVersion = Regex("""^v?(\d+)\.(\d+)\.(\d+)""").find(appVersionName)
    val semanticVersionCode = semanticVersion?.groupValues?.let { groups ->
        (groups[1].toInt() * 1_000_000 + groups[2].toInt() * 1_000 + groups[3].toInt()) * 1_000
    } ?: 1

    defaultConfig {
        // Stable public application id shared by all architecture variants.
        applicationId = "com.mtga.legacy.nexaview"
        minSdk = 19
        targetSdk = 36
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: semanticVersionCode
        versionName = appVersionName

        buildConfigField("String", "DEFAULT_UPDATE_CHANNEL", "\"$defaultUpdateChannel\"")

        vectorDrawables {
            useSupportLibrary = true
        }

        multiDexEnabled = true
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    flavorDimensions += "api"
    productFlavors {
        create("arm32") {
            dimension = "api"
            minSdk = 19
            ndk {
                abiFilters += "armeabi-v7a"
            }
        }
        create("arm64") {
            dimension = "api"
            minSdk = 24
            ndk {
                abiFilters += "arm64-v8a"
            }
        }
        create("all") {
            dimension = "api"
            // Universal Android 7+ package: bundle both supported ARM ABIs.
            minSdk = 24
            ndk {
                abiFilters += setOf("armeabi-v7a", "arm64-v8a")
            }
        }
    }

    // The universal flavor uses the modern OkHttp/Media3 implementation from arm64.
    sourceSets.getByName("all").java.srcDirs("src/arm64/java")

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
            )
        }
    }

    // Keep native libraries isolated per architecture.
    androidComponents {
        onVariants { variant ->
            if (variant.flavorName == "arm32") {
                // API 19 devices are 32-bit ARM only; include libijkplayer.so but strip other ABIs
                variant.packaging.jniLibs.excludes.set(setOf(
                    "**/arm64-v8a/**",
                    "**/x86/**",
                    "**/x86_64/**",
                ))
                // The API19-specific ARM32 library intentionally overrides the
                // same ABI entry bundled in the IJK AAR. Keep one deterministic
                // entry in the APK and avoid AGP's duplicate native library warning.
                variant.packaging.jniLibs.pickFirsts.add("**/armeabi-v7a/libijkplayer.so")
            } else if (variant.flavorName == "arm64") {
                variant.packaging.jniLibs.excludes.set(setOf(
                    "**/armeabi-v7a/**",
                    "**/x86/**",
                    "**/x86_64/**",
                ))
                variant.packaging.jniLibs.pickFirsts.add("**/arm64-v8a/libijkplayer.so")
            } else if (variant.flavorName == "all") {
                variant.packaging.jniLibs.excludes.set(setOf(
                    "**/x86/**",
                    "**/x86_64/**",
                ))
                variant.packaging.jniLibs.pickFirsts.add("**/armeabi-v7a/libijkplayer.so")
                variant.packaging.jniLibs.pickFirsts.add("**/arm64-v8a/libijkplayer.so")
            }
        }
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:3.25.3"
    }
    plugins {
        register("grpc") {
            artifact = "io.grpc:protoc-gen-grpc-java:1.72.0"
        }
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                register("java") {
                    option("lite")
                }
            }
            task.plugins {
                register("grpc") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    implementation(files("libs/ijkplayer-cmake-release.aar"))

    implementation("androidx.multidex:multidex:2.0.1")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.0.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("org.brotli:dec:0.1.2")
    "arm32Implementation"("org.conscrypt:conscrypt-android:2.5.2")

    "arm32Implementation"("com.squareup.okhttp3:okhttp:3.12.13")
    "arm64Implementation"("com.squareup.okhttp3:okhttp:4.12.0")
    "allImplementation"("com.squareup.okhttp3:okhttp:4.12.0")

    "arm32Implementation"("androidx.media3:media3-exoplayer:1.4.1")
    "arm32Implementation"("androidx.media3:media3-exoplayer-dash:1.4.1")
    "arm32Implementation"("androidx.media3:media3-exoplayer-hls:1.4.1")
    "arm32Implementation"("androidx.media3:media3-ui:1.4.1")
    "arm32Implementation"("androidx.media3:media3-datasource:1.4.1")

    "arm64Implementation"("androidx.media3:media3-exoplayer:1.8.0")
    "arm64Implementation"("androidx.media3:media3-exoplayer-dash:1.8.0")
    "arm64Implementation"("androidx.media3:media3-exoplayer-hls:1.8.0")
    "arm64Implementation"("androidx.media3:media3-ui:1.8.0")
    "arm64Implementation"("androidx.media3:media3-datasource:1.8.0")
    "arm64Implementation"("androidx.media3:media3-datasource-okhttp:1.8.0")

    "allImplementation"("androidx.media3:media3-exoplayer:1.8.0")
    "allImplementation"("androidx.media3:media3-exoplayer-dash:1.8.0")
    "allImplementation"("androidx.media3:media3-exoplayer-hls:1.8.0")
    "allImplementation"("androidx.media3:media3-ui:1.8.0")
    "allImplementation"("androidx.media3:media3-datasource:1.8.0")
    "allImplementation"("androidx.media3:media3-datasource-okhttp:1.8.0")

    implementation("com.google.protobuf:protobuf-javalite:3.25.5")
    implementation("io.grpc:grpc-okhttp:1.72.0")
    implementation("io.grpc:grpc-protobuf-lite:1.72.0")
    implementation("io.grpc:grpc-stub:1.72.0")
    compileOnly("javax.annotation:javax.annotation-api:1.3.2")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

// Enforce theme-token usage in layouts so adding new theme presets doesn't silently break contrast.
val checkThemeTokens =
    tasks.register("checkThemeTokens") {
        group = "verification"
        description = "Fails if layouts reference fixed palette colors instead of theme attributes."

        doLast {
            val resDir = file("src/main/res")
            val layoutDirs =
                resDir
                    .listFiles()
                    ?.filter { it.isDirectory && it.name.startsWith("layout") }
                    .orEmpty()

            fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

            // Match whole resource refs (word boundary) to avoid false positives like
            // `@color/nexaview_text_on_media` or `@drawable/nexaview_focus_bg_round_danger`.
            fun containsWholeToken(line: String, token: String): Boolean {
                var fromIndex = 0
                while (true) {
                    val idx = line.indexOf(token, startIndex = fromIndex)
                    if (idx < 0) return false
                    val before = line.getOrNull(idx - 1)
                    val after = line.getOrNull(idx + token.length)
                    val beforeOk = before == null || !isWordChar(before)
                    val afterOk = after == null || !isWordChar(after)
                    if (beforeOk && afterOk) return true
                    fromIndex = idx + token.length
                }
            }

            val forbidden =
                listOf(
                    "@color/nexaview_bg",
                    "@color/nexaview_surface",
                    "@color/nexaview_text",
                    "@color/nexaview_text_secondary",
                    "@color/nexaview_focus_stroke",
                    "@drawable/nexaview_focus_bg_round",
                )

            val violations = mutableListOf<String>()
            for (dir in layoutDirs) {
                dir.walkTopDown()
                    .filter { it.isFile && it.extension.equals("xml", ignoreCase = true) }
                    .forEach { f ->
                        val relPath = f.relativeTo(projectDir).invariantSeparatorsPath
                        val lines = f.readLines(Charsets.UTF_8)
                        for ((index, line) in lines.withIndex()) {
                            for (token in forbidden) {
                                if (containsWholeToken(line, token)) {
                                    violations.add("$relPath:${index + 1}: $token")
                                }
                            }
                        }
                    }
            }

            if (violations.isNotEmpty()) {
                val msg =
                    buildString {
                        appendLine("Theme token check failed: layouts must use theme attributes, not fixed palette colors.")
                        appendLine(
                            "Use ?attr/colorOnSurface, ?android:attr/textColorSecondary, ?attr/colorBackground, " +
                                "?attr/colorSurface, ?attr/nexaviewOnPageBackdrop, ?attr/nexaviewFocusBgRound, " +
                                "?attr/nexaviewFocusStrokeColor, etc.",
                        )
                        appendLine("Violations:")
                        violations.forEach { appendLine("  $it") }
                    }
                throw GradleException(msg)
            }
        }
    }

tasks.named("preBuild").configure {
    dependsOn(checkThemeTokens)
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.soundly"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.soundly"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a"))
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-O3"
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    androidResources {
        // Excluir del APK todos los modelos pesados: se descargan bajo demanda desde Ajustes.
        ignoreAssetsPatterns.add("vi-nnet.onnx")
        ignoreAssetsPatterns.add("mdx_9703.onnx")
        ignoreAssetsPatterns.add("beat_this_int8.onnx")
        ignoreAssetsPatterns.add("beat_this_final0_q8.onnx")
        ignoreAssetsPatterns.add("vocals_umxhq_int8.onnx")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
            excludes += "**/lib*debug.so"
        }
        resources {
            excludes += "META-INF/{AL2.0,LGPL2.1,*.SF,*.RSA,*.DSA}"
        }
    }
}

kotlin {
    jvmToolchain(17)
}

composeCompiler {
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose_stability.conf"))
}

ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
    arg("room.verifySchemas", "false")
    arg("room.incremental", "true")
    arg("room.expandProjection", "true")
}

configurations.all {
    exclude(group = "com.intellij", module = "annotations")
}

tasks.withType(com.android.build.gradle.internal.tasks.DexArchiveBuilderTask::class.java).configureEach {
    if (name == "dexBuilderDebug") {
        // Reject an incomplete incremental archive before it can be deployed.
        val startupInjector = projectOutputs.dex.file("com/soundly/SoundlyApp_GeneratedInjector.dex")
        outputs.upToDateWhen { startupInjector.get().asFile.isFile }
        doLast {
            check(startupInjector.get().asFile.isFile) {
                "Debug DEX archive is missing SoundlyApp_GeneratedInjector."
            }
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation(project(":SoundlyCloud"))
    implementation(libs.mochi.compose)
    implementation(libs.mochi.icons)
    implementation(libs.mochi.ios)
    implementation(libs.mochi.nothing)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.androidx.animation)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.unit)

    implementation(libs.androidx.material3)
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("io.coil-kt:coil-compose:2.6.0")
    // Firmas de artista: el proveedor sirve SVG, que Coil decodifica con este
    // decodificador (se pide por petición, sin tocar el cargador global).
    implementation("io.coil-kt:coil-svg:2.6.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    "baselineProfile"(project(":baselineprofile"))
    ksp(libs.hilt.compiler)
    ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    // Carátulas animadas: Apple sirve HLS y los clips se leen por OkHttp con
    // caché en disco para que el bucle no vuelva a descargarlos.
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.room.paging)
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("ir.mahozad.multiplatform:wavy-slider-android:1.0.0")
    implementation(libs.reorderable)
    implementation(libs.androidx.mediarouter)
    implementation(libs.play.services.cast.framework)
    implementation(libs.media3.cast)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("org.commonmark:commonmark:0.32.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

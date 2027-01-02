import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.baselineprofile)
}

val releaseAbis = listOf("arm64-v8a", "armeabi-v7a")

// Publicar genera un APK por arquitectura (cerca de la mitad de peso) y el universal que piden las versiones
// ya instaladas. El resto de compilaciones empaqueta uno solo, y perfiles y benchmarks lo necesitan así.
val splitReleaseByAbi = gradle.startParameter.taskNames.any {
    it.substringAfterLast(':') in setOf("assembleRelease", "packageRelease")
}

android {
    namespace = "com.soundly"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.soundly"
        minSdk = 29
        targetSdk = 36
        versionCode = 4
        versionName = "2.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
            // Los emuladores x86_64 con Google APIs también ejecutan arm64; así C++ y Rust se compilan una sola vez.
            ndk {
                abiFilters += "arm64-v8a"
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (!splitReleaseByAbi) {
                ndk {
                    abiFilters += releaseAbis
                }
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    splits {
        abi {
            isEnable = splitReleaseByAbi
            reset()
            include(*releaseAbis.toTypedArray())
            isUniversalApk = true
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
        // Las bibliotecas traen decenas de idiomas que la app no ofrece.
        localeFilters += listOf("en", "es", "de", "fr", "hi", "in", "it", "ja", "ko", "pt-rBR", "ru", "zh-rCN")
        // Excluir del APK todos los modelos pesados: se descargan bajo demanda desde Ajustes.
        ignoreAssetsPatterns.add("vi-nnet.onnx")
        ignoreAssetsPatterns.add("mdx_9703.onnx")
        ignoreAssetsPatterns.add("beat_this_int8.onnx")
        ignoreAssetsPatterns.add("beat_this_final0_q8.onnx")
        ignoreAssetsPatterns.add("vocals_umxhq_int8.onnx")
    }

    lint {
        // Casi 9 minutos de análisis en cada release, a la vez que R8. Se pasa aparte: ./gradlew :app:lintRelease
        checkReleaseBuilds = false
    }
    packaging {
        jniLibs {
            // Requerido por youtubedl-android: necesita libpython.zip.so extraído en nativeLibraryDir.
            useLegacyPackaging = true
            excludes += "**/lib*debug.so"
            // Gana el Python recortado por SlimPythonTask, que se declara como fuente de la app.
            // Solo en ARM: una regla general ganaría a la exclusión de x86 de más abajo.
            pickFirsts += setOf("lib/arm64-v8a/libpython.zip.so", "lib/armeabi-v7a/libpython.zip.so")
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
    // Solo sirve para descifrar trazas de Compose, que la app no recopila, y ocupa más de 200 MB por compilación.
    includeComposeMappingFile = false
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

/**
 * Recorta el Python que trae youtubedl-android. yt-dlp corre sin terminal ni pruebas, así que sobran la
 * biblioteca estática de QuickJS, SQLite, ncurses/readline, los módulos de prueba y las curvas elípticas
 * de Cryptodome. Los archivos que se quedan se copian sin recomprimir, con sus permisos y enlaces.
 */
@CacheableTask
abstract class SlimPythonTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val nativeLibraries: ConfigurableFileCollection

    @get:Input
    abstract val abis: ListProperty<String>

    @get:Input
    abstract val unusedFiles: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun slim() {
        val unused = Regex(unusedFiles.get().joinToString("|", "usr/lib/(?:", ")"))
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        abis.get().forEach { abi ->
            val source = nativeLibraries.asFileTree.files.single { it.name == "libpython.zip.so" && it.parentFile.name == abi }
            val target = output.resolve("$abi/libpython.zip.so").apply { parentFile.mkdirs() }
            ZipFile.builder().setFile(source).get().use { zip ->
                ZipArchiveOutputStream(target).use { slim ->
                    zip.copyRawEntries(slim) { entry -> !unused.matches(entry.name) }
                }
            }
            logger.info("Python {}: {} -> {} bytes", abi, source.length(), target.length())
        }
    }
}

androidComponents.onVariants { variant ->
    // El APK se descarga de GitHub, sin la compresión de Play: con el bytecode comprimido pesa unos 10 MB menos.
    // En debug se deja como estaba para que instalar cada cambio sea rápido.
    if (variant.buildType != "debug") {
        variant.packaging.dex.useLegacyPackaging.set(true)
        // El APK universal incluye todas las arquitecturas de las dependencias; las de x86 solo sirven en emuladores.
        variant.packaging.jniLibs.excludes.addAll("lib/x86/**", "lib/x86_64/**")
    }

    val python = tasks.register<SlimPythonTask>("slim${variant.name.replaceFirstChar(Char::uppercase)}Python") {
        nativeLibraries.from(
            variant.runtimeConfiguration.incoming.artifactView {
                attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "android-jni")
                componentFilter { (it as? ModuleComponentIdentifier)?.group == "io.github.junkfood02.youtubedl-android" }
            }.files
        )
        abis.set(if (variant.buildType == "debug") listOf("arm64-v8a") else releaseAbis)
        unusedFiles.set(
            listOf(
                """quickjs/libquickjs\.a""",
                """lib(?:form|menu|panel|ncurses)w?\.so.*""",
                """lib(?:readline|gdbm|gdbm_compat|sqlite3)\.so.*""",
                """python3\.\d+/(?:sqlite3|lib2to3)/.*""",
                """python3\.\d+/(?:pydoc|doctest|pdb)\.py""",
                """python3\.\d+/lib-dynload/(?:_test|_ctypes_test|_xx|xxlimited|_curses|readline|_gdbm|_dbm|_sqlite3).*""",
                """python3\.\d+/site-packages/Cryptodome/PublicKey/_(?:ec_ws|ed448|curve448|ed25519|curve25519)\..*""",
            )
        )
    }
    variant.sources.jniLibs?.addGeneratedSourceDirectory(python, SlimPythonTask::outputDirectory)
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation(project(":SoundlyCloud"))
    implementation(libs.mochi.compose)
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
    "baselineProfile"(project(":baselineProfile"))
    ksp(libs.hilt.compiler)
    ksp(libs.kotlin.metadata.jvm)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    // La trae Glance (misma versión); se declara para configurar su inicio bajo demanda en SoundlyApp.
    implementation("androidx.work:work-runtime:2.7.1")
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    // Carátulas animadas: Apple sirve HLS y los clips se leen por OkHttp con
    // caché en disco para que el bucle no vuelva a descargarlos.
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.room.paging)
    ksp("androidx.room:room-compiler:2.7.1")
    implementation(libs.reorderable)
    implementation(libs.androidx.mediarouter)
    implementation(libs.play.services.cast.framework)
    implementation(libs.media3.cast)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("org.commonmark:commonmark:0.32.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.mlkit.genai.tts)
    // Lo que Gemini y otros asistentes pueden pedirle a la app desde Android 16.
    implementation("androidx.appfunctions:appfunctions:1.0.0")
    ksp("androidx.appfunctions:appfunctions-compiler:1.0.0")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

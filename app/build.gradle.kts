import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    val signingProps = file("../signing.properties")
    val commitHash = providers.exec {
        workingDir = rootDir
        commandLine = "git rev-parse --short HEAD".split(" ")
    }.standardOutput.asText.get().trim()
    val commitSubject = providers.exec {
        workingDir = rootDir
        commandLine = "git log -1 --pretty=%s".split(" ")
    }.standardOutput.asText.get().trim()

    namespace = "com.aistra.hail"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aistra.hail"
        minSdk = 23
        targetSdk = 36
        versionCode = 38
        versionName = "1.11.0-haoke.3"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-qa"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (!commitSubject.startsWith("[release]")) versionNameSuffix = "-g$commitHash"
            signingConfig = run {
                val envStoreFile = System.getenv("HAOKE_RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }
                val envStorePass = System.getenv("HAOKE_RELEASE_STORE_PASS")?.takeIf { it.isNotBlank() }
                val envKeyAlias = System.getenv("HAOKE_RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
                val envKeyPass = System.getenv("HAOKE_RELEASE_KEY_PASS")?.takeIf { it.isNotBlank() }
                when {
                    envStoreFile != null && envStorePass != null && envKeyAlias != null && envKeyPass != null -> {
                        signingConfigs.create("release") {
                            storeFile = file(envStoreFile)
                            storePassword = envStorePass
                            keyAlias = envKeyAlias
                            keyPassword = envKeyPass
                        }
                    }
                    signingProps.exists() -> {
                        val props = `java.util`.Properties().apply { load(signingProps.reader()) }
                        signingConfigs.create("release") {
                            storeFile = file(props.getProperty("storeFile"))
                            storePassword = props.getProperty("storePassword")
                            keyAlias = props.getProperty("keyAlias")
                            keyPassword = props.getProperty("keyPassword")
                        }
                    }
                    else -> signingConfigs.getByName("debug")
                }
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"
            )
        }
    }
    androidResources {
        generateLocaleConfig = false
        localeFilters += listOf(
            "en",
            "zh",
            "zh-rCN",
            "zh-rTW",
            "zh-rHK",
            "zh-rMO",
            "zh-rSG",
            "b+zh+Hans",
            "b+zh+Hant"
        )
        // Do not compress the dex files, so the apk can be imported as a privileged app
        noCompress += "dex"
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.withType<Test>().configureEach {
    doFirst {
        if (System.getProperty("os.name").lowercase().contains("win") &&
            projectDir.absolutePath.any { it.code > 127 }
        ) {
            val stageRoot = File(System.getProperty("java.io.tmpdir"), "hail-unit-test-cp")
            stageRoot.deleteRecursively()
            stageRoot.mkdirs()
            var idx = 0
            val mapped = classpath.files.map { file ->
                if (file.exists() && file.absolutePath.any { it.code > 127 }) {
                    val dest = File(stageRoot, "entry_${idx++}_${file.name}")
                    if (file.isDirectory) {
                        file.copyRecursively(dest, overwrite = true)
                    } else {
                        file.copyTo(dest, overwrite = true)
                    }
                    dest
                } else {
                    file
                }
            }
            classpath = files(mapped)
        }
    }
}
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach {
            if (it is com.android.build.api.variant.impl.VariantOutputImpl)
                it.outputFileName = "Hail-v${it.versionName.get()}.apk"
        }
    }
}
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}
kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.ui.tooling.preview)
    debugImplementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.pinyin4j)
    implementation(libs.material)
    implementation(libs.insetter)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.dhizuku.api)
    implementation(libs.appiconloader)
    implementation(libs.compose.preference)
    implementation(libs.commons.text)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hiddenapibypass)
    implementation(libs.eddsa)
    compileOnly(libs.libxposed.api)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

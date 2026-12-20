import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.Properties

plugins {
    id("com.android.application")
    // AGP 9 内置 Kotlin：不再应用 org.jetbrains.kotlin.android。
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.mianxyz.fanqiecustomizer"

    // Compose 1.12.x requires compileSdk 37.
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.mianxyz.fanqiecustomizer"
        minSdk = 28
        targetSdk = 35
        versionCode = 146
        versionName = "6.2"
        testInstrumentationRunner = "io.github.mianxyz.fanqiecustomizer.ConfigBridgeInstrumentation"
    }

    // Hook 源码目录：Kotlin 位于 src/main/kotlin 与 ../src，保留历史基线校验的 Java 文件位于 ../src。
    sourceSets["main"].java.srcDirs("src/main/java", "../src")
    sourceSets["main"].kotlin.srcDirs("src/main/kotlin", "../src")
    sourceSets["main"].res.srcDirs("src/main/res", "../res")
    // LSPosed 元数据（module.prop / scope.list / java_init.list）随 APK 自动打包。
    sourceSets["main"].resources.srcDirs("../resources")

    val signingProps = Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.isFile) file.inputStream().use { load(it) }
    }

    fun signingProp(name: String): String? =
        signingProps.getProperty(name)?.takeIf { it.isNotBlank() }

    val releaseStore = signingProp("pulp.storeFile")
    val releaseStorePassword = signingProp("pulp.storePassword")
    val releaseAlias = signingProp("pulp.keyAlias")
    val releaseKeyPassword = signingProp("pulp.keyPassword")
    val hasReleaseSigning = releaseStore != null && releaseStorePassword != null &&
        releaseAlias != null && releaseKeyPassword != null

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(releaseStore!!)
                storePassword = releaseStorePassword
                keyAlias = releaseAlias
                keyPassword = releaseKeyPassword
                // 与 5.0.5 公开包一致：v1 + v2 + v3 全签，保证可覆盖升级。
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // 未配置签名时保留 null，产出未签名 APK 而不是构建失败。
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = false
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/LICENSE*",
            "META-INF/NOTICE*",
            "META-INF/*.kotlin_module",
            "kotlin/**",
        )
    }

    androidResources {
        // 模块只发布中英文案；裁掉无关库语言包以缩小 APK。
        localeFilters += listOf("zh", "en")
    }

    lint {
        abortOnError = true
    }
}

kotlin {
    compilerOptions {
        // 内置 Kotlin 下 jvmTarget 默认跟随 compileOptions.targetCompatibility，
        // 这里显式写出以保留原有 Java 17 目标。
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // libxposed API 102 —— 运行时由框架提供，不打包进 APK。
    compileOnly(files("../libs/api-102.0.0.jar"))
    // service + interface 垫片随 APK 一起 dex。
    implementation(files("../libs/service-102.0.0.jar"))
    implementation(files("../libs/interface-102.0.0.jar"))

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")

    val miuixVersion = "0.9.4"
    implementation("top.yukonga.miuix.kmp:miuix-ui:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference:$miuixVersion")


    debugImplementation("androidx.compose.ui:ui-tooling")
}


val releaseDir = rootProject.layout.projectDirectory.dir("../release").asFile

/** 把某个 variant 的 APK 归档到 release 目录。 */
fun archiveApk(variant: String, apk: File) {
    if (!apk.exists()) return
    releaseDir.mkdirs()

    val base = "pulp-${android.defaultConfig.versionName}-${android.defaultConfig.versionCode}-$variant"
    val versioned = File(releaseDir, "$base.apk")
    apk.copyTo(versioned, overwrite = true)
    apk.copyTo(File(releaseDir, "pulp-latest-$variant.apk"), overwrite = true)

    val digest = MessageDigest.getInstance("SHA-256")
    versioned.inputStream().use { input ->
        val buf = ByteArray(65536)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            digest.update(buf, 0, n)
        }
    }
    val sha = digest.digest().joinToString("") { "%02x".format(it) }

    File(releaseDir, "build-info.txt").writeText(
        buildString {
            appendLine("module      : Pulp (fanqie-customizer)")
            appendLine("package     : ${android.defaultConfig.applicationId}")
            appendLine("versionName : ${android.defaultConfig.versionName}")
            appendLine("versionCode : ${android.defaultConfig.versionCode}")
            appendLine("variant     : $variant")
            appendLine("builtAt     : ${LocalDateTime.now()}")
            appendLine("size        : ${"%,d".format(versioned.length())} bytes")
            appendLine("sha256      : $sha")
            appendLine("source      : ${apk.absolutePath}")
        }
    )
    println("[release] $variant -> ${versioned.absolutePath} (${"%.2f".format(versioned.length() / 1048576.0)} MB)")
}

tasks.register("archiveDebugApk") {
    group = "distribution"
    description = "把 debug APK 归档到 D:\\FQMK\\release"
    dependsOn("assembleDebug")
    doLast {
        archiveApk("debug", layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile)
    }
}

tasks.register("archiveReleaseApk") {
    group = "distribution"
    description = "把 release APK 归档到 D:\\FQMK\\release"
    dependsOn("assembleRelease")
    doLast {
        val dir = layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val apk = dir.listFiles()?.firstOrNull { it.extension == "apk" && !it.name.contains("unsigned") }
        if (apk != null) archiveApk("release", apk)
    }
}

// 让 assemble* 之后自动归档，避免忘记手动执行。
tasks.matching { it.name == "assembleDebug" || it.name == "assembleRelease" }.configureEach {
    finalizedBy(if (name == "assembleDebug") "archiveDebugApk" else "archiveReleaseApk")
}

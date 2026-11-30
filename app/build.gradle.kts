import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 正式发版：在项目根目录放一个 keystore.properties（不要提交进版本库），
// 内容形如 storeFile=/path/to/lumen.jks、storePassword=...、keyAlias=lumen、keyPassword=...。
// 没有这个文件时退回 debug 签名，云端 / CI 上照样能出包。
// 注意：一旦换成自己的密钥，之前装的 debug 包必须先卸载才能装新包（签名不一致）。
val releaseKeystore = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) FileInputStream(file).use { load(it) }
}

android {
    namespace = "com.lumen.player"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lumen.player"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.2.0"
        resourceConfigurations += setOf("zh", "en")
    }

    signingConfigs {
        if (!releaseKeystore.isEmpty) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore.getProperty("storeFile"))
                storePassword = releaseKeystore.getProperty("storePassword")
                keyAlias = releaseKeystore.getProperty("keyAlias")
                keyPassword = releaseKeystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }

    // 不做 abiFilters：整个包里只有 8 个 .so（4 个 ABI × 2 个，共约 66KB，
    // 来自 androidx.graphics.path 与 datastore 计数器），砍 ABI 省不了体积，
    // 还会让 x86 模拟器 / Chromebook 装不上。
    externalNativeBuild { }

    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val media3Version = "1.11.1"

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.appcompat:appcompat-resources:1.7.1")

    // DLNA / UPnP 投屏：SSDP 发现 + AVTransport 控制 + 内置带 Range 的本地文件服务
    // 它带进来的 appcompat / material / recyclerview 全都没被引用，剔掉省体积
    implementation("com.github.yinnho:UPnPCast:v1.3.0") {
        exclude(group = "androidx.appcompat", module = "appcompat")
        exclude(group = "androidx.recyclerview", module = "recyclerview")
        exclude(group = "com.google.android.material", module = "material")
    }

    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.media3:media3-common:$media3Version")
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
}

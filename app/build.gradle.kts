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
        versionCode = 12
        versionName = "1.4.3"
        resourceConfigurations += setOf("zh", "en")

        // 兼容模式（libVLC）带 4 个 ABI 会让包体涨到 200MB 以上，
        // 这里只留手机真正会用的两个：arm64-v8a 23.0MiB + armeabi-v7a 19.5MiB（deflate 之后，
        // 见下面的 packaging.jniLibs）。代价见 README：x86 / x86_64（模拟器、部分 Chromebook）装不上。
        ndk {
            abiFilters += setOf("arm64-v8a", "armeabi-v7a")
        }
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
        // 关键：默认（useLegacyPackaging = false）会把 .so 原样存进 APK 供 mmap 直接读取，
        // libVLC 两个 ABI 未压缩就是 52.7 + 38.6 = 91.3MiB，整包 94MB 上下，远超 50MB 的预算。
        // 打开 legacy 打包后 .so 以 deflate 存，实测 23.0 + 19.5 = 42.5MiB，整包约 45MB；
        // 代价是安装时系统要把 .so 解压到 /data（每个 ABI 约 40~55MB 磁盘占用），启动不受影响。
        jniLibs.useLegacyPackaging = true
    }

    // 1.2.x 的结论（全包只有 8 个 .so、共 60KB，砍 ABI 省不了体积）在 1.3.0 之后不再成立：
    // 兼容模式带进来的 libVLC 一个 ABI 就 20MiB 以上，所以必须显式限定 ABI，见 defaultConfig.ndk。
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

    // 协议扩展（纯 Java，没有 .so，合计一百来 KB）：Manifest 已经声明了 rtsp 的 ACTION_VIEW，
    // 之前这个地址送进来只会报「格式不支持」；SmoothStreaming / RTMP 一并接上，
    // 别的 App 递 http(s) / rtmp 链接时不用先转格式。
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3Version")
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:$media3Version")
    implementation("androidx.media3:media3-datasource-rtmp:$media3Version")

    // 兼容模式：系统解码器啃不动的容器 / 编码（RM、WMV、MPEG-2、DTS、TrueHD……）交给 libVLC。
    // 官方 Java 绑定只发在 Maven Central，一个 AAR 带 4 个 ABI，体积靠上面的 abiFilters 控制。
    implementation("org.videolan.android:libvlc-all:3.7.8")
}

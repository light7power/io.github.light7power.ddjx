plugins {
    id("com.android.application")
}

android {
    namespace = "com.ddjx.mod"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.light7power.ddjx"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "1.5.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            // 自用模块，直接用 debug 签名，免去配置 keystore
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += "**"
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // 编译期只引用 API，运行期由框架提供
    compileOnly("io.github.libxposed:api:102.0.0")
    // 设置页写入 remote preferences 需要 service
    implementation("io.github.libxposed:service:102.0.0")
}

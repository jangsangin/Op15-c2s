plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.ctshandle"
    // Android 17 is a minor-version platform (android-37.0); same setting the original project uses.
    compileSdk = 37
    compileSdkMinor = 0

    defaultConfig {
        applicationId = "com.example.ctshandle"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        buildConfig = false
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

dependencies {
    // libxposed API 102 is provided by the framework at runtime.
    compileOnly(project(":libxposed-api"))
    compileOnly("androidx.annotation:annotation:1.9.1")
}

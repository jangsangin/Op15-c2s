plugins {
    id("com.android.application")
}

android {
    namespace = "dev.leseraphim.mochiglass"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.leseraphim.mochiglass"
        minSdk = 33
        targetSdk = 36
        // CI passes its run number, so every build installs over the previous one.
        versionCode = providers.gradleProperty("buildNumber").orNull?.toIntOrNull() ?: 1
        versionName = "0.1.${providers.gradleProperty("buildNumber").orNull ?: "0"}"
    }
    signingConfigs {
        // A throwaway key for this private build. It only keeps updates installable.
        create("personal") {
            storeFile = file("personal.jks")
            storePassword = "mochiglass"
            keyAlias = "personal"
            keyPassword = "mochiglass"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("personal") }
        release { isMinifyEnabled = false }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint { abortOnError = false }
}

dependencies {
    implementation("io.github.libxposed:service:102.0.0")
    compileOnly("io.github.libxposed:api:102.0.0")
    testImplementation("junit:junit:4.13.2")
}

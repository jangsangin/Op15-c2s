import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.Properties

val releaseSigningProperties = Properties().apply {
    rootProject.file("signing.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
val hasReleaseSigning = !releaseSigningProperties.getProperty("storeFile").isNullOrBlank()
val computedVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull()
    ?: runCatching {
        providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
            workingDir(rootProject.projectDir)
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().toIntOrNull()?.takeIf { it > 0 }?.plus(42)
    }.getOrNull()
    ?: 92

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.glass.soundbar"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.sultlus.colorglass"
        minSdk = 33
        targetSdk = 36
        versionCode = computedVersionCode
        versionName = "3.0.3"
    }
    if (hasReleaseSigning) {
        signingConfigs {
            create("releaseDistribution") {
                storeFile = file(releaseSigningProperties.getProperty("storeFile"))
                storePassword = releaseSigningProperties.getProperty("storePassword")
                keyAlias = releaseSigningProperties.getProperty("keyAlias")
                keyPassword = releaseSigningProperties.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        debug {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("releaseDistribution")
            }
            versionNameSuffix = "-debug"
        }
        release {
            // Without a release key the debug key signs it. An unsigned APK cannot be installed.
            signingConfig = signingConfigs.getByName(if (hasReleaseSigning) "releaseDistribution" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}
// Mirror default Simplified Chinese strings into values-zh so bilingual devices
// (e.g. zh-TW, en-US) match Chinese before falling through to values-en.
abstract class GenerateZhResTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val target = outputDir.get().file("values-zh/strings.xml").asFile
        target.parentFile.mkdirs()
        sourceFile.get().asFile.copyTo(target, overwrite = true)
    }
}
androidComponents {
    onVariants { variant ->
        val task = tasks.register<GenerateZhResTask>(
            "generate${variant.name.replaceFirstChar { it.uppercase() }}ZhStrings",
        ) {
            sourceFile.set(layout.projectDirectory.file("src/main/res/values/strings.xml"))
        }
        variant.sources.res?.addGeneratedSourceDirectory(task, GenerateZhResTask::outputDir)
    }
}
tasks.withType<KotlinCompile>().configureEach {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
}
dependencies {
    implementation("dev.liquidglass:liquidglass-ui:3.0.0")
    implementation("dev.liquidglass:coui-native:3.0.0")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("io.github.libxposed:service:102.0.0")
    compileOnly("io.github.libxposed:api:102.0.0")
    testImplementation("junit:junit:4.13.2")
}

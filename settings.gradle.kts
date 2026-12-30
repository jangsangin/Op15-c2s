pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        providers.gradleProperty("liquidglassRepo").orNull?.let { repoPath ->
            exclusiveContent {
                forRepository {
                    maven {
                        name = "LiquidGlassDistribution"
                        url = uri(repoPath)
                    }
                }
                filter { includeGroup("dev.liquidglass") }
            }
        }
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "ColorGlass"
include(":app")

if (!providers.gradleProperty("liquidglassRepo").isPresent) {
    val liquidGlassDir = providers.gradleProperty("liquidglassDir").orNull
        ?.let(::file)
        ?: file("LiquidGlassUI")
    if (!liquidGlassDir.resolve("settings.gradle.kts").isFile) {
        throw GradleException(
            "LiquidGlassUI submodule not found at ${liquidGlassDir.absolutePath}. " +
                "Run `git submodule update --init` or pass -PliquidglassRepo=<maven-dir>."
        )
    }
    val rootLocalProps = file("local.properties")
    val subLocalProps = liquidGlassDir.resolve("local.properties")
    if (rootLocalProps.isFile && !subLocalProps.isFile) {
        rootLocalProps.copyTo(subLocalProps)
    }
    includeBuild(liquidGlassDir) {
        dependencySubstitution {
            substitute(module("dev.liquidglass:liquidglass-ui")).using(project(":liquidglass-ios27"))
            substitute(module("dev.liquidglass:liquidglass-core")).using(project(":liquidglass"))
            substitute(module("dev.liquidglass:liquidglass-navigation")).using(project(":melox-tabbar"))
            substitute(module("dev.liquidglass:coui-native")).using(project(":coui"))
        }
    }
}

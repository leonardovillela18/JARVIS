pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "JARVIS"
include(":app", ":engines:memory", ":engines:ai", ":engines:voice", ":engines:speech")
include(":engines:tool")
include(":engines:hybrid-ai")
include(":engines:smart-home", ":engines:automation")
include(":engines:internet")
include(":engines:update")
include(":engines:desktop", ":engines:remote-desktop")
include(":engines:vision")

include(":engines:utility", ":engines:tasks", ":engines:planner", ":engines:routines")

include(":engines:communication")

include(":engines:intelligence")

// Eigenständiges Gradle-Projekt für die Windows-App (wird vom Workflow mit „gradle -p desktop packageMsi“ gebaut).
// Die Android-App im Hauptordner ist davon unabhängig.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}
rootProject.name = "MusikplayerPC"

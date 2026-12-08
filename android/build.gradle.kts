buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.3.0")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

// allprojects block removed because it conflicts with RepositoryMode.FAIL_ON_PROJECT_REPOS in settings.gradle.kts

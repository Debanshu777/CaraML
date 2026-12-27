plugins {
    alias(libs.plugins.kotlinJvm)
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation(libs.commons.compress)
    testImplementation(libs.kotlin.test)
}

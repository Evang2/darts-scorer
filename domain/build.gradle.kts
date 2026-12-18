/**
 * Darts Scorer — Domain Module
 *
 * This module contains the core business logic of the application:
 *
 * - Game models (Dart, Visit, Leg, Match)
 * - Game engines (X01, Cricket, Around the Clock)
 * - Scoring and bust validation
 * - Checkout calculations
 * - Player statistics
 *
 * The domain module is independent of Android, Jetpack Compose,
 * Room and other Android-specific frameworks.
 *
 * This allows us to test game logic directly on the JVM
 * without requiring an Android device or emulator.
 */

plugins {
    // Use the Kotlin JVM plugin already available through
    // the project's Gradle plugin classpath.
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    // Use Java 11 for compilation and testing to match
    // the application's Java compatibility target.
    jvmToolchain(11)
}

dependencies {
    // JUnit 4 provides the testing framework for our
    // game engines, validation rules and statistics.
    //
    // testImplementation ensures this dependency is only
    // available during testing.
    testImplementation(libs.junit)
}
/**
 * Root build configuration for Darts Scorer.
 * Declares the Android and Compose plugins.
 */

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
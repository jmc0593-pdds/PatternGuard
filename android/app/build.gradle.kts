plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}
android {
    namespace = "com.patternguard"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.patternguard"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "FEATURE_SET", "\"motion_plus_touch_plus_usage\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
room { schemaDirectory("$projectDir/schemas") }
tasks.register<Copy>("archiveConnectedResults") {
    mustRunAfter("connectedDebugAndroidTest")
    val serial = providers.environmentVariable("ANDROID_SERIAL")
    doFirst { require(serial.isPresent) { "Set ANDROID_SERIAL before archiving target-specific results" } }
    from(layout.buildDirectory.dir("outputs/androidTest-results/connected")) { into("results") }
    from(layout.buildDirectory.dir("reports/androidTests/connected")) { into("reports") }
    into(rootProject.layout.projectDirectory.dir("verification-results/${serial.orElse("unselected").get()}"))
}
dependencies {
    implementation("com.patternguard:featureExtractor:0.1.0")
    implementation("com.patternguard:lib:0.1.0")
    implementation(platform(libs.compose.bom))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation(libs.activity)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.coroutines)
    implementation(libs.work.runtime.ktx)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

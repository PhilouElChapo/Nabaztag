plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// un seul endroit pour le numero : android/version.txt
val versionNab: String = rootProject.file("version.txt").readText().trim().ifEmpty { "0.0.0" }
val versionCodeNab: Int = versionNab.split(".").map { p -> p.filter { it.isDigit() }.toIntOrNull() ?: 0 }
    .let { it.getOrElse(0) { 0 } * 1_000_000 + it.getOrElse(1) { 0 } * 1_000 + it.getOrElse(2) { 0 } }
val clef: String? = System.getenv("ANDROID_KEYSTORE_FILE")

android {
    namespace = "io.github.philouelchapo.nabplus"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.philouelchapo.nabplus"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeNab
        versionName = versionNab
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // github : « Nabaztag+ », se met a jour depuis les publications du depot
    // play   : « Nab+ », mis a jour par Google Play (aucune permission d'installation)
    flavorDimensions += "voie"
    productFlavors {
        create("github") {
            dimension = "voie"
            resValue("string", "app_name", "Nabaztag+")
            buildConfigField("boolean", "PLAY_STORE", "false")
        }
        create("play") {
            dimension = "voie"
            resValue("string", "app_name", "Nab+")
            buildConfigField("boolean", "PLAY_STORE", "true")
        }
    }

    signingConfigs {
        create("nabplus") {
            if (clef != null) {
                storeFile = file(clef)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (clef != null) "nabplus" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")      // lieux d'arrivee : une a quelques minutes, sans vider la batterie
    // « rien de coupe » : TestsTronques, repris de PhilPDF
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

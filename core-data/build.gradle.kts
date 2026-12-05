plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "id.penjagaanak.core.data"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Base URL API. Ganti lewat -PapiBaseUrl=… atau gradle.properties saat deploy.
        val apiBaseUrl = (project.findProperty("apiBaseUrl") as String?)
            ?: "https://example.invalid/"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")

        // Base URL Supabase Auth (login/daftar orang tua).
        //
        // Bila tidak diisi eksplisit, diturunkan dari apiBaseUrl dengan mengambil
        // **asal** (skema + host + port) lalu menambahkan `/auth/v1/`. Cara ini
        // bekerja untuk dua bentuk yang dipakai proyek ini:
        //   https://<project>.supabase.co/functions/v1/  → https://<project>.supabase.co/auth/v1/
        //   http://10.0.2.2:8099/ (server uji)           → http://10.0.2.2:8099/auth/v1/
        // Mengganti string "/functions/v1/" saja tidak cukup untuk yang kedua, dan
        // akibatnya login menembak ke example.invalid.
        val authBaseUrl = (project.findProperty("authBaseUrl") as String?)
            ?: run {
                val asal = apiBaseUrl.substringBefore("/functions/v1/")
                    .substringBefore("/auth/v1/")
                    .let { if (it.endsWith("/")) it else "$it/" }
                "${asal}auth/v1/"
            }
        buildConfigField("String", "AUTH_BASE_URL", "\"$authBaseUrl\"")

        // Anon key Supabase (kunci publik, dilindungi RLS — bukan rahasia server).
        // Kosong = login dinonaktifkan dengan pesan jelas, bukan galat jaringan.
        val anonKey = (project.findProperty("supabaseAnonKey") as String?) ?: ""
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$anonKey\"")
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Ekspor skema Room agar migrasi bisa diverifikasi (disimpan di core-data/schemas/).
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core-policy"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.security.crypto)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
}

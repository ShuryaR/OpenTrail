plugins { alias(libs.plugins.android.library) }

// On-device speech recognition: whisper.cpp behind a small Kotlin API. Knows nothing about the CRM.
android {
  namespace = "com.example.whisper"
  compileSdk { version = release(36) { minorApiLevel = 1 } }
  ndkVersion = "25.2.9519653"

  defaultConfig {
    minSdk = 24
    // 64-bit phones only; WhisperEngine.isSupported() hides the feature elsewhere.
    ndk { abiFilters += "arm64-v8a" }
    // Unoptimised whisper.cpp is about 50x slower, so debug builds are optimised too.
    externalNativeBuild { cmake { arguments += "-DCMAKE_BUILD_TYPE=Release" } }
  }
  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

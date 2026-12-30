plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
    id("maven-publish")
    id("signing")
}

// ---- Version comes from gradle.properties (single source of truth) ----
val sdkGroupId: String = providers.gradleProperty("SDK_GROUP_ID").get()
val sdkArtifactId: String = providers.gradleProperty("SDK_ARTIFACT_ID").get()
val sdkVersion: String = providers.gradleProperty("SDK_VERSION").get()

group = sdkGroupId
version = sdkVersion

android {
    namespace = "ps.blockbuilders.payment"
    compileSdk = 34

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")

        // Exposes the version to Kotlin as BuildConfig.SDK_VERSION so the SDK
        // can report itself (useful in logs / gateway analytics headers).
        buildConfigField("String", "SDK_VERSION", "\"$sdkVersion\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    // Google Pay in the card form: turns on the WebView's Payment Request API.
    implementation("androidx.webkit:webkit:1.14.0")
}

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = sdkGroupId
            artifactId = sdkArtifactId
            version = sdkVersion

            afterEvaluate { from(components["release"]) }

            // Metadata below is REQUIRED by Maven Central.
            // Harmless (but nice) for JitPack / GitHub Packages / local.
            pom {
                name.set("BlockBuilders Payment SDK")
                description.set("Native Android payment SDK — WebView gateway integration.")
                url.set("https://github.com/YOUR_GITHUB_USER/payment-sdk-android")

                licenses {
                    license {
                        name.set("The Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        id.set("blockbuilders")
                        name.set("BlockBuilders")
                        email.set("dev@blockbuilders.ps")
                    }
                }
                scm {
                    connection.set("scm:git:git://github.com/YOUR_GITHUB_USER/payment-sdk-android.git")
                    developerConnection.set("scm:git:ssh://github.com/YOUR_GITHUB_USER/payment-sdk-android.git")
                    url.set("https://github.com/YOUR_GITHUB_USER/payment-sdk-android")
                }
            }
        }
    }

    repositories {
        // --- Option A: plain local folder (a "repo in a folder" you can zip
        //     or commit to a git repo and serve over HTTPS/GitHub Pages) ---
        maven {
            name = "localRepo"
            url = uri(layout.buildDirectory.dir("repo"))
        }

        // --- Option B: GitHub Packages (private-friendly, needs a token) ---
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/YOUR_GITHUB_USER/payment-sdk-android")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull
                    ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.token").orNull
                    ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
}

// GPG signing — required for Maven Central, skipped everywhere else.
// Only runs when signing keys are configured, so local builds never break.
signing {
    val signingKey = providers.gradleProperty("signingInMemoryKey").orNull
    val signingPassword = providers.gradleProperty("signingInMemoryKeyPassword").orNull
    if (signingKey != null) {
        useInMemoryPgpKeys(signingKey, signingPassword)
        sign(publishing.publications)
    }
}

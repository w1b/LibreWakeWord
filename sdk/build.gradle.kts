import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.SourcesJar

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "org.librewakeword.sdk"
    compileSdk = 37

    defaultConfig {
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.activity.ktx)
    testImplementation(libs.junit4)
}

mavenPublishing {
    configure(AndroidSingleVariantLibrary(
        javadocJar = JavadocJar.Empty(),
        sourcesJar = SourcesJar.Sources(),
        variant = "release",
    ))
    publishToMavenCentral()
    // Maven Central requires signatures; local publishing works without a key.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
    coordinates("io.github.w1b", "librewakeword-sdk", "0.1.0")

    pom {
        name.set("LibreWakeWord Android SDK")
        description.set("Versioned consumer API for LibreWakeWord")
        url.set("https://github.com/w1b/LibreWakeWord")
        licenses {
            license {
                name.set("Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("w1b")
                name.set("w1b")
                url.set("https://github.com/w1b")
            }
        }
        scm {
            url.set("https://github.com/w1b/LibreWakeWord")
            connection.set("scm:git:https://github.com/w1b/LibreWakeWord.git")
            developerConnection.set("scm:git:ssh://git@github.com/w1b/LibreWakeWord.git")
        }
    }
}

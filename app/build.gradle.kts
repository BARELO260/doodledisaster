import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Todo lo configurable por el desarrollador vive aquí o en local.properties / keystore.properties (no versionados).
// IDs de prueba oficiales de Google AdMob (no son tuyos; nunca generan ingresos).
val TEST_ADMOB_APP = "ca-app-pub-3940256099942544~3347511713"
val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"

val appId = (findProperty("APP_ID") as String?) ?: "com.tudominio.doodledisaster"
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.doodledisaster.app"
    compileSdk = 36

    defaultConfig {
        applicationId = appId
        minSdk = 24
        targetSdk = 36              // Google Play exige >= 36 para apps nuevas desde el 31/08/2026
        versionCode = (findProperty("VERSION_CODE") as String?)?.toInt() ?: 1
        versionName = (findProperty("VERSION_NAME") as String?) ?: "0.1.0"
        // URL del servidor online (wss://...). Sin secretos: el servidor no requiere claves de cliente.
        // Debug: emulador -> tu PC (10.0.2.2). Release: se define SOLO con -PSERVER_URL_RELEASE=wss://... (ver abajo).
        buildConfigField("String", "SERVER_URL", "\"${(findProperty("SERVER_URL") as String?) ?: "ws://10.0.2.2:8080"}\"")
        // URL pública de tu política de privacidad (Play Console la exige). Vacía = el botón avisa de que falta.
        // URL pública de tus términos de uso (obligatorios en apps con contenido de usuarios; se enlazan antes de jugar en línea).
        buildConfigField("String", "TERMS_URL", "\"${(findProperty("TERMS_URL") as String?) ?: ""}\"")
        buildConfigField("String", "PRIVACY_URL", "\"${(findProperty("PRIVACY_URL") as String?) ?: ""}\"")
        // IDs de AdMob: en debug SIEMPRE los de PRUEBA oficiales de Google. Los reales solo se inyectan en release (ver buildTypes).
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$TEST_INTERSTITIAL\"")
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"$TEST_REWARDED\"")
        // ID de producto de "quitar anuncios" (créalo igual en Play Console > Monetizar > Productos únicos).
        buildConfigField("String", "REMOVE_ADS_PRODUCT_ID", "\"remove_ads\"")
        manifestPlaceholders["admobAppId"] = TEST_ADMOB_APP
    }

    // Idiomas soportados: Android genera locale_config y el selector por app (Ajustes del sistema).
    androidResources { generateLocaleConfig = true }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            // Nunca se publica con localhost: si no se pasa un wss:// el modo online avisa de que no hay servidor.
            val releaseUrl = (findProperty("SERVER_URL_RELEASE") as String?) ?: ""
            require(releaseUrl.isEmpty() || releaseUrl.startsWith("wss://")) { "SERVER_URL_RELEASE debe empezar por wss://" }
            buildConfigField("String", "SERVER_URL", "\"$releaseUrl\"")
            // IDs REALES de AdMob (de tu cuenta): -PADMOB_APP_ID, -PADMOB_INTERSTITIAL_ID, -PADMOB_REWARDED_ID.
            // Si faltan, el release sale con anuncios de PRUEBA (válido para pruebas internas, NO para producción).
            val adApp = findProperty("ADMOB_APP_ID") as String?
            val adInter = findProperty("ADMOB_INTERSTITIAL_ID") as String?
            val adRewarded = findProperty("ADMOB_REWARDED_ID") as String?
            if (adApp != null && adInter != null && adRewarded != null) {
                manifestPlaceholders["admobAppId"] = adApp
                buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$adInter\"")
                buildConfigField("String", "ADMOB_REWARDED_ID", "\"$adRewarded\"")
            } else {
                logger.warn("AVISO: build release con IDs de anuncios de PRUEBA. Define ADMOB_APP_ID, ADMOB_INTERSTITIAL_ID y ADMOB_REWARDED_ID antes de publicar en producción.")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlin { jvmToolchain(17) }
    bundle { language { enableSplit = false } } // el usuario puede cambiar de idioma en la app sin descargar splits
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui); implementation(libs.compose.material3)
    implementation(libs.compose.foundation); implementation(libs.compose.icons)
    implementation(libs.activity.compose); implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose); implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android); implementation(libs.okhttp)
    implementation(libs.appcompat); implementation(libs.core.ktx)
    implementation(libs.play.ads); implementation(libs.play.ump); implementation(libs.play.billing)
}

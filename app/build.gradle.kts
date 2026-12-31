import java.io.File
import java.net.URI
import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }

val githubEdition = providers.environmentVariable("EXPRESSIVE_GITHUB_EDITION").orNull == "1"
val review = providers.environmentVariable("EXPRESSIVE_PUBLIC_REVIEW").orNull == "1"
val clientId = providers.environmentVariable(if (review) "TRAKT_DEV_CLIENT_ID" else "TRAKT_PRODUCTION_CLIENT_ID").orNull.orEmpty().trim()
val privacyUrl = providers.environmentVariable("EXPRESSIVE_PUBLIC_PRIVACY_URL").orNull.orEmpty()
val contact = providers.environmentVariable("EXPRESSIVE_OPEN_LIBRARY_CONTACT").orNull.orEmpty()
val signingPath = providers.environmentVariable("EXPRESSIVE_SIGNING_PROPERTIES").orNull
val publicSigning = Properties()
if (!review) {
    require(clientId.matches(Regex("[A-Za-z0-9_-]{16,160}"))) { "Supply a Trakt Production Client ID." }
    val policy = URI(privacyUrl)
    require(policy.scheme == "https" && policy.host != null && policy.userInfo == null) { "Supply the public HTTPS privacy policy." }
    require(contact.matches(Regex("[^@\\s()]+@[^@\\s()]+"))) { "Supply the Open Library contact address." }
    val file = File(signingPath ?: error("Supply external signing properties.")).canonicalFile
    require(file.isFile && !file.toPath().startsWith(rootDir.canonicalFile.toPath())) { "Signing properties must stay outside the repository." }
    file.inputStream().use { publicSigning.load(it) }
}
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "").replace("\r", "") + "\""

android {
    namespace = "com.expressivelists"
    compileSdk = 36
    defaultConfig {
        applicationId = if (githubEdition) "app.expressivelists" else "com.expressivelists"
        minSdk = 26
        targetSdk = 36
        versionCode = if (githubEdition) 32 else 27
        versionName = if (githubEdition) "1.1.0" else "1.0.0"
        manifestPlaceholders["appLabel"] = "Expressive Lists"
        buildConfigField("boolean", "PUBLIC_LOCAL", "true")
        buildConfigField("boolean", "PUBLIC_DISTRIBUTION", "true")
        buildConfigField("boolean", "PLAY_STORE", "false")
        buildConfigField("boolean", "SHARED_CLOUD_CLIENT", "false")
        buildConfigField("boolean", "REMOTE_SYNC_STAGING", "false")
        buildConfigField("boolean", "GITHUB_EDITION", githubEdition.toString())
        buildConfigField("boolean", "SYNC_DISABLED", "true")
        buildConfigField("boolean", "TRAKT_TRIAL", "false")
        buildConfigField("boolean", "TRAKT_STAGING", "false")
        buildConfigField("boolean", "TRAKT_LOOKUP_ENABLED", "true")
        buildConfigField("String", "METADATA_API_BASE_URL", quoted(""))
        buildConfigField("String", "SYNC_API_BASE_URL", quoted(""))
        buildConfigField("String", "TRAKT_DEV_CLIENT_ID", quoted(clientId))
        buildConfigField("String", "PUBLIC_PRIVACY_URL", quoted(privacyUrl))
        buildConfigField("String", "OPEN_LIBRARY_CONTACT", quoted(contact))
    }
    sourceSets.getByName("main").java.srcDir("src/publicLocal/java")
    buildFeatures { compose = true; buildConfig = true }
    if (!review) signingConfigs.create("distribution") {
        val keystore = File(publicSigning.getProperty("storeFile") ?: error("Missing storeFile")).canonicalFile
        require(keystore.isFile && !keystore.toPath().startsWith(rootDir.canonicalFile.toPath()))
        storeFile = keystore
        storePassword = publicSigning.getProperty("storePassword")
        keyAlias = publicSigning.getProperty("keyAlias")
        keyPassword = publicSigning.getProperty("keyPassword")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (review) "debug" else "distribution")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

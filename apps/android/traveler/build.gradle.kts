import java.net.URI
import groovy.json.JsonSlurper
import com.google.gms.googleservices.GoogleServicesTask
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.google.services) apply false
}

fun environmentValue(property: String, variable: String, fallback: String = ""): String =
    providers.gradleProperty(property).orElse(providers.environmentVariable(variable)).orElse(fallback).get().trim()

fun checkedOrigin(value: String, name: String, httpsOnly: Boolean = false): String {
    if (value.isBlank()) return ""
    val uri = runCatching { URI(value) }.getOrNull()
    require(uri != null && uri.host != null && uri.scheme in (if (httpsOnly) listOf("https") else listOf("http", "https")) &&
        uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null && uri.rawPath in listOf("", "/") &&
        (uri.port == -1 || uri.port in 1..65535)) { "$name must be an origin without credentials, path, query or fragment" }
    return value.trimEnd('/')
}

fun checkedGoogleClient(value: String): String = value.also {
    require(it.isBlank() || Regex("[A-Za-z0-9._-]+\\.apps\\.googleusercontent\\.com").matches(it)) { "Invalid Google server client identifier" }
}

fun checkedProject(value: String): Long = requireNotNull(value.toLongOrNull()?.takeIf { it >= 0 }) { "Play Cloud project number must be nonnegative" }

val developmentOrigin = checkedOrigin(environmentValue("floopelDevelopmentApiOrigin", "FLOOPEL_DEVELOPMENT_API_ORIGIN",
    providers.gradleProperty("floopelApiOrigin").orElse("http://10.0.2.2:8080").get()), "Development API origin")
val productionOrigin = checkedOrigin(environmentValue("floopelProductionApiOrigin", "FLOOPEL_PRODUCTION_API_ORIGIN"), "Production API origin", httpsOnly = true)
// Each stage includes its prerequisites. Never inherit developer switches in production.
val productionFollowStage = environmentValue("floopelProductionFollowStage", "FLOOPEL_PRODUCTION_FOLLOW_STAGE", "0")
    .also { require(it in setOf("0", "1", "2", "3")) { "Production Follow stage must be 0, 1, 2 or 3" } }.toInt()
val publicWebOrigins = mapOf(
    "development" to checkedOrigin(environmentValue("floopelDevelopmentPublicWebOrigin", "FLOOPEL_DEVELOPMENT_PUBLIC_WEB_ORIGIN"), "Development public web origin", httpsOnly = true),
    "production" to checkedOrigin(environmentValue("floopelProductionPublicWebOrigin", "FLOOPEL_PRODUCTION_PUBLIC_WEB_ORIGIN"), "Production public web origin", httpsOnly = true),
)
val firebaseFiles = mapOf(
    "development" to environmentValue("floopelDevelopmentGoogleServicesJson", "FLOOPEL_DEVELOPMENT_GOOGLE_SERVICES_JSON"),
    "production" to environmentValue("floopelProductionGoogleServicesJson", "FLOOPEL_PRODUCTION_GOOGLE_SERVICES_JSON"),
)
val mapsKeys = mapOf(
    "development" to environmentValue("floopelDevelopmentGoogleMapsApiKey", "FLOOPEL_DEVELOPMENT_GOOGLE_MAPS_API_KEY"),
    "production" to environmentValue("floopelProductionGoogleMapsApiKey", "FLOOPEL_PRODUCTION_GOOGLE_MAPS_API_KEY"),
)
val updatePolicyEnabled = listOf("development", "production").associateWith { environment ->
    environmentValue("floopel${environment.replaceFirstChar(Char::uppercaseChar)}AppUpdatePolicyEnabled",
        "FLOOPEL_${environment.uppercase()}_APP_UPDATE_POLICY_ENABLED", "false").toBooleanStrict()
}
val updateChannels = listOf("development", "production").associateWith { environment ->
    environmentValue("floopel${environment.replaceFirstChar(Char::uppercaseChar)}AppUpdateChannel",
        "FLOOPEL_${environment.uppercase()}_APP_UPDATE_CHANNEL").also { channel ->
        require((!updatePolicyEnabled.getValue(environment) && channel.isBlank()) || channel.matches(Regex("[a-z0-9][a-z0-9-]{0,31}"))) {
            "An explicit distribution channel is required when the update-policy API is enabled"
        }
    }
}
val updatePolicyEnvironments = listOf("development", "production").associateWith { environment ->
    environmentValue("floopel${environment.replaceFirstChar(Char::uppercaseChar)}AppUpdatePolicyEnvironment",
        "FLOOPEL_${environment.uppercase()}_APP_UPDATE_POLICY_ENVIRONMENT").also { deployment ->
        val allowed = if (environment == "production") setOf("production") else setOf("local", "dev", "staging")
        require((!updatePolicyEnabled.getValue(environment) && deployment.isBlank()) || deployment in allowed) {
            "An explicit matching backend deployment environment is required for update policy"
        }
    }
}
// With no Firebase input, local/API-only builds remain usable. Once enabled, every
// built variant receives only its explicit file, without the plugin's root-file fallback.
if (firebaseFiles.values.any(String::isNotBlank)) apply(plugin = "com.google.gms.google-services")
val productionSigning = listOf("KEYSTORE_FILE", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD").associateWith {
    providers.environmentVariable("FLOOPEL_TRAVELER_PRODUCTION_$it").orNull
}

android {
    namespace = "com.floopel.traveler"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.floopel.traveler"
        resValue("string", "app_name", "Floopel")
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = providers.environmentVariable("FLOOPEL_TRAVELER_VERSION_CODE").orElse("1").get().toInt().also { require(it > 0) }
        versionName = providers.environmentVariable("FLOOPEL_TRAVELER_VERSION_NAME").orElse("0.1.0").get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs.create("production") {
        productionSigning["KEYSTORE_FILE"]?.takeIf(String::isNotBlank)?.let { storeFile = file(it) }
        storePassword = productionSigning["KEYSTORE_PASSWORD"]
        keyAlias = productionSigning["KEY_ALIAS"]
        keyPassword = productionSigning["KEY_PASSWORD"]
    }
    flavorDimensions += "environment"
    productFlavors {
        create("development") {
            dimension = "environment"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "BUILD_ENVIRONMENT", "\"development\"")
            buildConfigField("boolean", "FOLLOW_ENABLED", environmentValue(
                "floopelDevelopmentFollowEnabled", "FLOOPEL_DEVELOPMENT_FOLLOW_ENABLED", "false").toBooleanStrict().toString())
            buildConfigField("boolean", "TRAVELER_FEED_ENABLED", environmentValue(
                "floopelDevelopmentTravelerFeedEnabled", "FLOOPEL_DEVELOPMENT_TRAVELER_FEED_ENABLED", "false").toBooleanStrict().toString())
            buildConfigField("boolean", "TRAVELER_SOCIAL_ENABLED", environmentValue(
                "floopelDevelopmentTravelerSocialEnabled", "FLOOPEL_DEVELOPMENT_TRAVELER_SOCIAL_ENABLED", "false").toBooleanStrict().toString())
            buildConfigField("boolean", "APP_UPDATE_POLICY_ENABLED", updatePolicyEnabled.getValue("development").toString())
            buildConfigField("String", "APP_UPDATE_CHANNEL", "\"${updateChannels.getValue("development")}\"")
            buildConfigField("String", "APP_UPDATE_POLICY_ENVIRONMENT", "\"${updatePolicyEnvironments.getValue("development")}\"")
            buildConfigField("boolean", "MAPS_CONFIGURED", mapsKeys.getValue("development").isNotBlank().toString())
            buildConfigField("boolean", "FIREBASE_CONFIGURED", firebaseFiles.getValue("development").isNotBlank().toString())
            manifestPlaceholders["floopelMapsApiKey"] = mapsKeys.getValue("development")
            buildConfigField("String", "API_ORIGIN", "\"$developmentOrigin\"")
            buildConfigField("String", "PUBLIC_WEB_ORIGIN", "\"${publicWebOrigins.getValue("development")}\"")
            manifestPlaceholders["floopelPublicWebHost"] = publicWebOrigins.getValue("development").takeIf(String::isNotBlank)
                ?.let { URI(it).host.lowercase() } ?: "links-unconfigured.invalid"
            val client = checkedGoogleClient(environmentValue("floopelDevelopmentGoogleServerClientId", "FLOOPEL_DEVELOPMENT_GOOGLE_SERVER_CLIENT_ID",
                providers.gradleProperty("floopelGoogleServerClientId").orElse("").get()))
            val projectNumber = checkedProject(environmentValue("floopelDevelopmentPlayCloudProjectNumber", "FLOOPEL_DEVELOPMENT_PLAY_CLOUD_PROJECT_NUMBER",
                providers.gradleProperty("floopelPlayCloudProjectNumber").orElse("0").get()))
            buildConfigField("String", "GOOGLE_SERVER_CLIENT_ID", "\"$client\"")
            buildConfigField("long", "PLAY_CLOUD_PROJECT_NUMBER", "${projectNumber}L")
        }
        create("production") {
            dimension = "environment"
            signingConfig = signingConfigs.getByName("production")
            buildConfigField("String", "BUILD_ENVIRONMENT", "\"production\"")
            buildConfigField("boolean", "FOLLOW_ENABLED", (productionFollowStage >= 1).toString())
            buildConfigField("boolean", "TRAVELER_FEED_ENABLED", (productionFollowStage >= 2).toString())
            buildConfigField("boolean", "TRAVELER_SOCIAL_ENABLED", (productionFollowStage >= 3).toString())
            buildConfigField("boolean", "APP_UPDATE_POLICY_ENABLED", updatePolicyEnabled.getValue("production").toString())
            buildConfigField("String", "APP_UPDATE_CHANNEL", "\"${updateChannels.getValue("production")}\"")
            buildConfigField("String", "APP_UPDATE_POLICY_ENVIRONMENT", "\"${updatePolicyEnvironments.getValue("production")}\"")
            buildConfigField("boolean", "MAPS_CONFIGURED", mapsKeys.getValue("production").isNotBlank().toString())
            buildConfigField("boolean", "FIREBASE_CONFIGURED", firebaseFiles.getValue("production").isNotBlank().toString())
            manifestPlaceholders["floopelMapsApiKey"] = mapsKeys.getValue("production")
            buildConfigField("String", "API_ORIGIN", "\"$productionOrigin\"")
            buildConfigField("String", "PUBLIC_WEB_ORIGIN", "\"${publicWebOrigins.getValue("production")}\"")
            manifestPlaceholders["floopelPublicWebHost"] = publicWebOrigins.getValue("production").takeIf(String::isNotBlank)
                ?.let { URI(it).host.lowercase() } ?: "links-unconfigured.invalid"
            val client = checkedGoogleClient(environmentValue("floopelProductionGoogleServerClientId", "FLOOPEL_PRODUCTION_GOOGLE_SERVER_CLIENT_ID"))
            val projectNumber = checkedProject(environmentValue("floopelProductionPlayCloudProjectNumber", "FLOOPEL_PRODUCTION_PLAY_CLOUD_PROJECT_NUMBER", "0"))
            buildConfigField("String", "GOOGLE_SERVER_CLIENT_ID", "\"$client\"")
            buildConfigField("long", "PLAY_CLOUD_PROJECT_NUMBER", "${projectNumber}L")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    sourceSets.named("androidTest") {
        kotlin.directories.add(rootProject.file("shared/features/traveler/src/androidTestFixtures/kotlin").path)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared:features:traveler"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.splashscreen)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.coil.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.coroutines.android)
    implementation(libs.play.integrity)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.google.id)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.work.runtime)
    implementation(libs.play.app.update)
    constraints {
        implementation(libs.androidx.fragment) {
            because("The credential provider's older transitive Fragment must support Activity Result permission launchers")
        }
    }
    implementation(libs.play.services.maps)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.compose.foundation)
    androidTestImplementation(libs.ktor.mock)
    androidTestImplementation(libs.coroutines.test)
    androidTestImplementation(libs.zxing.core)
    androidTestImplementation(project(":shared:core:designsystem"))
    androidTestImplementation(project(":shared:core:model"))
    debugImplementation(libs.compose.ui.test.manifest)
}

val validateProductionEnvironment = tasks.register("validateProductionEnvironment") {
    val origin = productionOrigin
    val webOrigin = publicWebOrigins.getValue("production")
    doLast {
        require(origin.isNotBlank()) { "Set FLOOPEL_PRODUCTION_API_ORIGIN or floopelProductionApiOrigin before building production" }
        require(webOrigin.isNotBlank()) { "Set FLOOPEL_PRODUCTION_PUBLIC_WEB_ORIGIN or floopelProductionPublicWebOrigin before building production" }
    }
}
val validateProductionSigning = tasks.register("validateProductionSigning") {
    val complete = productionSigning.values.all { !it.isNullOrBlank() }
    doLast { require(complete) { "Set all FLOOPEL_TRAVELER_PRODUCTION_KEYSTORE_FILE/KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD variables for production release signing" } }
}
tasks.matching { it.name == "preProductionDebugBuild" || it.name == "preProductionReleaseBuild" }.configureEach {
    dependsOn(validateProductionEnvironment)
    if (name == "preProductionReleaseBuild") dependsOn(validateProductionSigning)
}

/** Validate client inputs before any SDK resource generation; diagnostics never print their values. */
abstract class ValidateTravelerGoogleProviders : DefaultTask() {
    @get:Input abstract val expectedApplicationId: Property<String>
    @get:Input abstract val requireComplete: Property<Boolean>
    @get:Input abstract val serverClientId: Property<String>
    @get:Input abstract val mapsApiKey: Property<String>
    @get:Optional @get:InputFile abstract val firebaseFile: RegularFileProperty

    @TaskAction fun validate() {
        fun requireInput(condition: Boolean, message: String) {
            if (!condition) throw GradleException(message)
        }
        val clientId = serverClientId.get()
        val mapsKey = mapsApiKey.get()
        if (requireComplete.get()) {
            requireInput(firebaseFile.isPresent, "Production requires FLOOPEL_PRODUCTION_GOOGLE_SERVICES_JSON")
            requireInput(clientId.isNotBlank(), "Production requires FLOOPEL_PRODUCTION_GOOGLE_SERVER_CLIENT_ID")
            requireInput(mapsKey.isNotBlank(), "Production requires FLOOPEL_PRODUCTION_GOOGLE_MAPS_API_KEY")
        }
        requireInput(mapsKey.isEmpty() || Regex("[A-Za-z0-9_-]{20,512}").matches(mapsKey),
            "Maps API key contains unsupported characters or length")
        if (!firebaseFile.isPresent) return
        val document = try { JsonSlurper().parse(firebaseFile.get().asFile) as? Map<*, *> }
            catch (_: Exception) { null }
        requireInput(document != null, "Invalid Firebase client JSON")
        val root = document ?: return
        requireInput(root["type"] != "service_account" && "private_key" !in root && "private_key_id" !in root,
            "Firebase Admin/service-account credentials must stay on the server")
        val project = root["project_info"] as? Map<*, *>
        val number = project?.get("project_number")?.toString().orEmpty()
        requireInput(number.toLongOrNull()?.let { it > 0 } == true &&
            (project?.get("project_id") as? String)?.isNotBlank() == true, "Firebase client project metadata is missing")
        val matches = (root["client"] as? List<*>)?.mapNotNull { it as? Map<*, *> }?.filter {
            val info = it["client_info"] as? Map<*, *>
            val android = info?.get("android_client_info") as? Map<*, *>
            android?.get("package_name") == expectedApplicationId.get()
        }.orEmpty()
        requireInput(matches.size == 1, "Firebase client JSON must contain exactly one client for this variant's application ID")
        val selected = matches.single()
        val info = selected["client_info"] as? Map<*, *>
        val appId = info?.get("mobilesdk_app_id") as? String
        requireInput(appId?.startsWith("1:$number:android:") == true, "Firebase app ID does not match its project number")
        requireInput((selected["api_key"] as? List<*>)?.any {
            ((it as? Map<*, *>)?.get("current_key") as? String)?.isNotBlank() == true
        } == true, "Firebase client API key is missing")
        if (clientId.isNotBlank()) {
            val webClients = (selected["oauth_client"] as? List<*>)?.mapNotNull { it as? Map<*, *> }?.filter {
                it["client_type"]?.toString() == "3"
            }.orEmpty()
            requireInput(webClients.any { it["client_id"] == clientId },
                "Google server client ID must match a Web OAuth client in this Firebase client JSON; download updated client configuration")
        }
    }
}

androidComponents.onVariants { variant ->
    val environment = variant.productFlavors.single { it.first == "environment" }.second
    val capitalized = variant.name.replaceFirstChar(Char::uppercaseChar)
    val selectedFile = firebaseFiles.getValue(environment).takeIf(String::isNotBlank)?.let(::file)
    val selectedClient = checkedGoogleClient(environmentValue(
        "floopel${environment.replaceFirstChar(Char::uppercaseChar)}GoogleServerClientId",
        "FLOOPEL_${environment.uppercase()}_GOOGLE_SERVER_CLIENT_ID",
        if (environment == "development") providers.gradleProperty("floopelGoogleServerClientId").orElse("").get() else ""))
    val validation = tasks.register<ValidateTravelerGoogleProviders>("validate${capitalized}GoogleProviders") {
        expectedApplicationId.set(variant.applicationId)
        requireComplete.set(environment == "production")
        serverClientId.set(selectedClient)
        mapsApiKey.set(mapsKeys.getValue(environment))
        if (selectedFile != null) firebaseFile.set(selectedFile)
    }
    tasks.matching { it.name == "pre${capitalized}Build" }.configureEach { dependsOn(validation) }
    tasks.withType<GoogleServicesTask>().matching { it.name == "process${capitalized}GoogleServices" }.configureEach {
        dependsOn(validation)
        googleServicesJsonFiles.set(listOfNotNull(selectedFile))
        missingGoogleServicesStrategy.set(MissingGoogleServicesStrategy.ERROR)
    }
}

import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
}

// A voz vem da página oficial de versões na primeira compilação, e não fica no git: traz dentro dela o espeak-ng, que é GPL-3.0.
// Última versão que lê português (docs/DECISOES.md, AD-003).
val vozAar = file("libs/sherpa-onnx-1.13.8.aar")
val vozSha256 = "633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96"
if (!vozAar.exists()) {
    val parte = file("libs/sherpa-onnx.parte").apply { parentFile.mkdirs() }
    URI("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar").toURL().openStream().use { de -> parte.outputStream().use(de::copyTo) }
    val lido = MessageDigest.getInstance("SHA-256").digest(parte.readBytes()).joinToString("") { "%02x".format(it) }
    check(lido == vozSha256) { "O sherpa-onnx baixado não é o esperado: $lido" }
    check(parte.renameTo(vozAar)) { "Não consegui gravar $vozAar" }
}

android {
    namespace = "br.painelcentral"
    compileSdk = 37
    buildToolsVersion = "37.0.0"
    // Com o NDK, o Gradle tira os símbolos das bibliotecas do GPS: 133 MB viram 7,6 MB.
    ndkVersion = "27.1.12297006"

    defaultConfig {
        applicationId = "br.painelcentral"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        // A chave da HERE fica fora do git, e só sai daqui para dentro do APK. Sem ela, o GPS anda sem trânsito.
        val locais = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.reader()?.use(::load) }
        buildConfigField("String", "HERE", "\"${locais.getProperty("here.apiKey", "").trim()}\"")
        // O emulador do teste sem o carro é x86_64: -Pemulador.
        ndk { abiFilters += if (providers.gradleProperty("emulador").isPresent) "x86_64" else "arm64-v8a" }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.maplibre.gl:android-sdk:13.8.1")
    implementation("io.github.rallista:valhalla-mobile:0.6.6")
    implementation("io.github.rallista:valhalla-models-config:0.6.0")
    implementation(files(vozAar))
    implementation("com.squareup.moshi:moshi-kotlin:1.15.1")
    testImplementation("junit:junit:4.13.2")
    // O do Android só existe no aparelho.
    testImplementation("org.json:json:20250517")
}

plugins { alias(libs.plugins.kotlin.jvm) }

kotlin { jvmToolchain(17) }

dependencies {
    testImplementation(libs.junit)
}

// Ejecuta CoreChecks.kt (mismas comprobaciones verificadas con kotlinc) contra los vectores del servidor.
tasks.register<JavaExec>("coreChecks") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.doodledisaster.core.CoreChecksKt")
    args(rootProject.file("core-vectors/engine-vectors.json").absolutePath)
}
tasks.named("check") { dependsOn("coreChecks") }

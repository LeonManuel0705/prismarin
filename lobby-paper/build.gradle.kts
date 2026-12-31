plugins {
    id("prismarin.java")
}

dependencies {
    compileOnly(project(":api"))
    compileOnly(project(":shared"))
    compileOnly(project(":core-paper"))

    compileOnly(libs.paper.api)
    compileOnly(libs.guice)
    compileOnly(libs.configurate.yaml)

    testImplementation(libs.paper.api)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockito.junit.jupiter)
    testImplementation(libs.configurate.yaml)
    testImplementation(libs.gson)
    testImplementation(project(":api"))
    testImplementation(project(":shared"))
    testImplementation(testFixtures(project(":shared")))
}

tasks.processResources {
    filteringCharset = "UTF-8"
    inputs.property("version", version)
    filesMatching("plugin.yml") {
        expand("version" to version)
    }
}

tasks.jar {
    metaInf {
        from(rootProject.files("LICENSE", "NOTICE"))
    }
}

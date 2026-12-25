plugins {
    id("prismarin.java")
    `java-library`
    `maven-publish`
}

java {
    withSourcesJar()
}

dependencies {
    compileOnly(libs.adventure.api)
    compileOnly(libs.adventure.minimessage)
    compileOnly(libs.gson)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.adventure.api)
    testImplementation(libs.adventure.minimessage)
    testImplementation(libs.gson)
}

publishing {
    publications {
        register<MavenPublication>("api") {
            groupId = "net.prismarin"
            artifactId = "prismarin-api"
            from(components["java"])
            pom {
                name = "PRISMARIN API"
                description = "Public API of PRISMARIN, a framework for Minecraft networks on Paper and Velocity."
                url = "https://github.com/LeonManuel0705/prismarin"
                licenses {
                    license {
                        name = "MIT License"
                        url = "https://opensource.org/licenses/MIT"
                    }
                }
                scm {
                    url = "https://github.com/LeonManuel0705/prismarin"
                    connection = "scm:git:https://github.com/LeonManuel0705/prismarin.git"
                }
            }
        }
    }
}

tasks.withType<Jar>().configureEach {
    metaInf {
        from(layout.projectDirectory.file("LICENSE")) {
            into("licenses")
            rename { "prismarin-api.txt" }
        }
    }
}

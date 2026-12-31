plugins {
    java
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.codemc.io/repository/creatorfromhell/") {
        content {
            includeGroup("net.milkbowl.vault")
        }
    }
    maven("https://repo.extendedclip.com/releases/") {
        content {
            includeGroup("me.clip")
        }
    }
    maven("https://jitpack.io") {
        content {
            includeGroup("com.github.NuVotifier.NuVotifier")
        }
        metadataSources {
            mavenPom()
            artifact()
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}

tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("integration")
    }
    jvmArgs("-XX:+EnableDynamicAgentLoading")
    systemProperty("net.bytebuddy.experimental", "true")
    systemProperty("prismarin.start-wait", "1")
    systemProperty("prismarin.copy-delay", "3600")
}

tasks.register<Test>("integrationTest") {
    description = "Runs tests tagged with 'integration' against real containers."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("integration")
    }
    jvmArgs("-XX:+EnableDynamicAgentLoading")
    systemProperty("net.bytebuddy.experimental", "true")
    shouldRunAfter(tasks.test)
}

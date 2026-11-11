plugins {
    java
    id("com.gradleup.shadow") version "8.3.5"
}

group = "com.kotsasmin"
version = "1.1.0"

repositories {
    mavenCentral()
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
    maven("https://oss.sonatype.org/content/repositories/snapshots/")
    maven("https://repo.papermc.io/repository/maven-public/")
}

val nettyVersion = "4.1.115.Final"

dependencies {
    // Compile against the oldest API we support, so nothing newer than 1.8 slips in.
    // Newer server features (Paper action bar, TPS, MSPT, ...) are found by reflection at runtime.
    compileOnly("org.spigotmc:spigot-api:1.8.8-R0.1-SNAPSHOT")
    compileOnly("io.netty:netty-transport:$nettyVersion")
    compileOnly("io.netty:netty-transport-classes-epoll:$nettyVersion")
    compileOnly("io.netty:netty-transport-native-unix-common:$nettyVersion")

    // Old servers don't ship JNA, so it's bundled. Newer servers load their own copy first.
    implementation("net.java.dev.jna:jna:5.15.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.spigotmc:spigot-api:1.8.8-R0.1-SNAPSHOT")
    testImplementation("io.netty:netty-transport-native-epoll:$nettyVersion:linux-x86_64")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.compileJava {
    options.encoding = "UTF-8"
    options.release.set(8) // 1.8 - 1.16 servers run on Java 8
    options.compilerArgs.add("-Xlint:-options")
}

tasks.compileTestJava {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.shadowJar {
    archiveClassifier.set("")
    // Linux is the only OS with tcp_info, so drop JNA's natives for every other platform.
    exclude("com/sun/jna/aix-*/**", "com/sun/jna/darwin*/**", "com/sun/jna/freebsd-*/**",
            "com/sun/jna/openbsd-*/**", "com/sun/jna/sunos-*/**", "com/sun/jna/win32-*/**",
            "com/sun/jna/dragonflybsd-*/**", "META-INF/maven/**")
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

tasks.test {
    useJUnitPlatform()
    testLogging { events("passed", "failed"); showStandardStreams = true }
}

tasks.processResources {
    filesMatching("plugin.yml") { expand("version" to project.version) }
}

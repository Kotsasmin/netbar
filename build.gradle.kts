plugins {
    java
}

group = "com.kotsasmin"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

val nettyVersion = "4.1.115.Final"

dependencies {
    // Everything below ships inside the Paper server jar, so nothing is shaded.
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    compileOnly("io.netty:netty-transport:$nettyVersion")
    compileOnly("io.netty:netty-transport-classes-epoll:$nettyVersion")
    compileOnly("io.netty:netty-transport-native-unix-common:$nettyVersion")
    compileOnly("net.java.dev.jna:jna:5.15.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    testImplementation("io.netty:netty-transport-native-epoll:$nettyVersion:linux-x86_64")
    testImplementation("net.java.dev.jna:jna:5.15.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.test {
    useJUnitPlatform()
    testLogging { events("passed", "failed"); showStandardStreams = true }
}

tasks.processResources {
    filesMatching("plugin.yml") { expand("version" to project.version) }
}

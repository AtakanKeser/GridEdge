plugins {
    java
    application
    id("me.champeau.jmh") version "0.7.3"
}

group = "com.gridedge"
version = "1.0.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.14.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    // Java Object Layout: measures the real heap footprint of the order books.
    jmhImplementation("org.openjdk.jol:jol-core:0.17")
}

application {
    mainClass = "com.gridedge.GridEdgeApp"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

jmh {
    jmhVersion = "1.37"
    // Short defaults so a full run finishes in minutes.
    warmupIterations = 3
    warmup = "1s"
    iterations = 5
    timeOnIteration = "1s"
    fork = 1
    resultFormat = "JSON"
    // ./gradlew jmh -Pbenchmarks=OrderBook -Pprofilers=gc -Pforks=3
    providers.gradleProperty("benchmarks").orNull?.let { includes = listOf(it) }
    providers.gradleProperty("profilers").orNull?.let { profilers = it.split(",") }
    providers.gradleProperty("forks").orNull?.let { fork = it.toInt() }
}

tasks.register<JavaExec>("footprint") {
    description = "Prints the heap footprint of both order book implementations (measured with JOL)."
    group = "benchmark"
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "com.gridedge.benchmark.BookFootprint"
    jvmArgs("-Djdk.attach.allowAttachSelf=true", "-XX:+EnableDynamicAgentLoading")
}

tasks.register<JavaExec>("profile") {
    description = "Runs a simulation with Java Flight Recorder into build/gridedge.jfr (see docs/PROFILING.md)."
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.gridedge.GridEdgeApp"
    val recording = layout.buildDirectory.file("gridedge.jfr").get().asFile
    // config/gridedge.jfc = the JDK "profile" settings with 1 ms CPU sampling and every lock wait recorded.
    val settings = layout.projectDirectory.file("config/gridedge.jfc").asFile
    jvmArgs("-XX:StartFlightRecording=filename=$recording,settings=$settings,dumponexit=true")
    // ./gradlew profile -PprofileArgs="--events 5000000 --mode partitioned --threads 4"
    args = (providers.gradleProperty("profileArgs").orNull ?: "--events 5000000").split(" ")
}

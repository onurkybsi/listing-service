import org.jooq.meta.jaxb.Generate

plugins {
  java
  `java-test-fixtures`
  alias(libs.plugins.jooq.docker)
  alias(libs.plugins.spring.boot)
  alias(libs.plugins.spotless)
}

group = "com.onurkayabasi"

version = "0.0.1-SNAPSHOT"

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(27)
  }
}

repositories {
  mavenCentral()
}

val gatling = sourceSets.create("gatling")

val e2eTest =
  sourceSets.create("e2eTest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
  }

configurations[e2eTest.implementationConfigurationName].extendsFrom(
  configurations.implementation.get(),
  configurations.testImplementation.get(),
)

configurations[e2eTest.runtimeOnlyConfigurationName].extendsFrom(
  configurations.runtimeOnly.get(),
  configurations.testRuntimeOnly.get(),
)

dependencies {
  add(gatling.implementationConfigurationName, libs.gatling)
  implementation(platform(libs.spring.boot.bom))
  implementation(libs.elasticsearch.java)
  implementation(libs.elasticsearch.rest5)
  implementation(libs.spring.boot.starter.flyway)
  implementation(libs.spring.boot.starter.jooq)
  implementation(libs.spring.boot.starter.kafka)
  implementation(libs.spring.boot.starter.validation)
  implementation(libs.spring.boot.starter.webmvc)
  runtimeOnly(libs.flyway.database.postgresql)
  runtimeOnly(libs.postgresql)
  runtimeOnly(libs.swagger.ui)
  runtimeOnly(libs.webjars.locator.lite)
  testImplementation(libs.spring.boot.starter.webmvc.test)
  testImplementation(libs.spring.kafka.test)
  testImplementation(libs.testcontainers.kafka)
  testImplementation(libs.testcontainers.postgresql)
  testRuntimeOnly(libs.junit.platform.launcher)

  testFixturesImplementation(platform(libs.spring.boot.bom))
  testFixturesImplementation(libs.elasticsearch.java)
  testFixturesImplementation(libs.spring.boot.starter.flyway)
  testFixturesImplementation(libs.spring.boot.starter.jooq)
  testFixturesImplementation(libs.spring.boot.starter.kafka)
  testFixturesImplementation(libs.spring.boot.starter.webmvc.test)
  testFixturesImplementation(libs.spring.kafka.test)
  testFixturesImplementation(libs.testcontainers.kafka)
  testFixturesImplementation(libs.testcontainers.postgresql)

  add(e2eTest.implementationConfigurationName, testFixtures(project(":")))
  add(e2eTest.implementationConfigurationName, libs.awaitility)

  jooqCodegen(enforcedPlatform(libs.spring.boot.bom))
  jooqCodegen(libs.flyway.database.postgresql)
  jooqCodegen(libs.jooq.codegen)
  jooqCodegen(libs.postgresql)
}

jooq {
  withContainer {
    image { name = "postgres:18" }
  }
}

tasks.generateJooqClasses {
  basePackageName.set("com.onurkayabasi.listingservice.adapter.persistence.jooq")
  outputDirectory.set(layout.buildDirectory.dir("generated-sources/jooq"))
  usingJavaConfig { withGenerate(Generate().withGeneratedAnnotationDate(false)) }
}

tasks.register<Test>("databaseTest") {
  description = "Verifies PostgreSQL repository adapters using an isolated database."
  group = "verification"
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  useJUnitPlatform { includeTags("database") }
  systemProperty("user.timezone", "UTC")
  shouldRunAfter(tasks.test)
}

tasks.register<Test>("elasticsearchTest") {
  description = "Verifies Elasticsearch adapters using an isolated index and server."
  group = "verification"
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  useJUnitPlatform { includeTags("elasticsearch") }
  shouldRunAfter(tasks.test)
}

tasks.register<Test>("kafkaTest") {
  description = "Verifies Kafka entrypoints using an isolated broker."
  group = "verification"
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  useJUnitPlatform { includeTags("kafka") }
  shouldRunAfter(tasks.test)
}

tasks.test {
  useJUnitPlatform { excludeTags("database", "elasticsearch", "kafka") }
}

tasks.register<Test>("e2eTest") {
  description =
    "Verifies complete application flows with PostgreSQL, Kafka, Debezium and Elasticsearch."
  group = "verification"
  testClassesDirs = e2eTest.output.classesDirs
  classpath = e2eTest.runtimeClasspath
  useJUnitPlatform()
  systemProperty("user.timezone", "UTC")
  shouldRunAfter(tasks.test)
}

tasks.register<JavaExec>("loadTest") {
  description =
    "Measures HTTP reservation contention against an already-running service using Gatling."
  group = "verification"
  classpath = gatling.runtimeClasspath
  javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
  mainClass.set("io.gatling.app.Gatling")
  jvmArgs(
    "-Xmx1G",
    "--enable-native-access=ALL-UNNAMED",
    "--add-opens=java.base/java.lang=ALL-UNNAMED",
    "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED",
  )
  args(
    "-s",
    "com.onurkayabasi.listingservice.ReservationContentionSimulation",
    "-rf",
    layout.buildDirectory.dir("reports/gatling").get().asFile.absolutePath,
  )
}

spotless {
  java {
    target("src/**/*.java")
    googleJavaFormat(libs.versions.google.java.format.get())
  }
  kotlinGradle {
    target("*.gradle.kts")
    ktfmt(libs.versions.ktfmt.get()).googleStyle()
  }
  format("buildFiles") {
    target("gradle.properties", "gradle/libs.versions.toml")
    trimTrailingWhitespace()
    endWithNewline()
  }
}

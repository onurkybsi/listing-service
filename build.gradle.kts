plugins {
  java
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

dependencies {
  implementation(platform(libs.spring.boot.bom))
  implementation(libs.spring.boot.starter.flyway)
  implementation(libs.spring.boot.starter.validation)
  implementation(libs.spring.boot.starter.webmvc)
  runtimeOnly(libs.flyway.database.postgresql)
  runtimeOnly(libs.postgresql)
  runtimeOnly(libs.swagger.ui)
  runtimeOnly(libs.webjars.locator.lite)
  testImplementation(libs.spring.boot.starter.webmvc.test)
  testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
  useJUnitPlatform()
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

import net.ltgt.gradle.errorprone.errorprone

plugins {
  java
  id("org.springframework.boot") version "3.5.16"
  id("io.spring.dependency-management") version "1.1.7"
  id("com.diffplug.spotless") version "8.9.0"
  id("net.ltgt.errorprone") version "5.2.0"
}

group = "io.github.aborgatin"

version = "0.0.1-SNAPSHOT"

java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

repositories { mavenCentral() }

// Spring Boot 3.5 manages a Flyway that predates PostgreSQL 18 support; production runs 18.
extra["flyway.version"] = "11.20.3"

dependencyManagement {
  imports {
    mavenBom("org.springframework.modulith:spring-modulith-bom:1.4.14")
    // The MCP server (spec #167 "Transport"): the 1.1.x line is the last for Spring Boot 3.5.
    mavenBom("org.springframework.ai:spring-ai-bom:1.1.8")
  }
}

dependencies {
  implementation("org.springframework.boot:spring-boot-starter-web")
  implementation("org.springframework.boot:spring-boot-starter-security")
  implementation("org.springframework.boot:spring-boot-starter-data-jpa")
  implementation("org.springframework.boot:spring-boot-starter-actuator")
  implementation("org.springframework.session:spring-session-jdbc")
  // Assistants (spec #167, ADR-0012): the app's own OAuth server (Spring Authorization Server
  // 1.5.x, managed by Boot 3.5) and the stateless MCP server on /mcp.
  implementation("org.springframework.boot:spring-boot-starter-oauth2-authorization-server")
  implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")
  implementation("org.springframework.modulith:spring-modulith-starter-core")
  implementation("org.flywaydb:flyway-core")
  runtimeOnly("org.flywaydb:flyway-database-postgresql")
  runtimeOnly("org.postgresql:postgresql")
  // Web Push with VAPID (spec #104). Only its request building (VAPID header, aes128gcm payload)
  // is used; WebPushGateway sends with the JDK's HttpClient, so neither HTTP client it brings is
  // needed. Its Bouncy Castle and jose4j are replaced by maintained versions (same packages).
  implementation("nl.martijndwars:web-push:5.1.2") {
    exclude(group = "org.asynchttpclient", module = "async-http-client")
    exclude(group = "org.apache.httpcomponents", module = "httpasyncclient")
    exclude(group = "com.beust", module = "jcommander")
    exclude(group = "org.bouncycastle", module = "bcprov-jdk15on")
    exclude(group = "org.bitbucket.b_c", module = "jose4j")
  }
  implementation("org.bouncycastle:bcprov-jdk18on:1.80")
  implementation("org.bitbucket.b_c:jose4j:0.9.6")
  // Document files in Cloudflare R2 (ticket #135, ADR-0010) through the S3 API: the AWS SDK's s3
  // module with the JDK's URLConnection client, so neither Apache's nor Netty's HTTP client comes
  // along (backend.md "Stack").
  implementation(platform("software.amazon.awssdk:bom:2.57.8"))
  implementation("software.amazon.awssdk:s3") {
    exclude(group = "software.amazon.awssdk", module = "apache-client")
    exclude(group = "software.amazon.awssdk", module = "apache5-client")
    exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
  }
  implementation("software.amazon.awssdk:url-connection-client")
  // An Assistant reading a PDF Document (ticket #178): its text layer as text, a scan's pages as
  // images. JBIG2, common in scans, decodes only with its plugin (Apache 2.0); JPEG 2000's plugin
  // has a licence of its own and is left out, so such a page renders blank.
  // Spring's spring-jcl already provides commons-logging's API, so its own jar stays out.
  implementation("org.apache.pdfbox:pdfbox:3.0.8") {
    exclude(group = "commons-logging", module = "commons-logging")
  }
  runtimeOnly("org.apache.pdfbox:jbig2-imageio:3.0.5")

  errorprone("com.google.errorprone:error_prone_core:2.52.0")

  testImplementation("org.springframework.boot:spring-boot-starter-test")
  testImplementation("org.springframework.security:spring-security-test")
  testImplementation("org.springframework.boot:spring-boot-testcontainers")
  testImplementation("org.springframework.modulith:spring-modulith-starter-test")
  testImplementation("org.testcontainers:junit-jupiter")
  testImplementation("org.testcontainers:postgresql")
  testImplementation("org.testcontainers:minio")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
  // -parameters keeps Spring's parameter-name binding working. -Werror turns every javac lint and
  // Error Prone warning into a build failure (CODING_STANDARDS "Enforced by tooling"); silencing
  // one needs a @SuppressWarnings with a reason.
  options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all", "-Werror"))
  options.errorprone.disableWarningsInGeneratedCode = true
}

tasks.withType<Test>().configureEach {
  useJUnitPlatform()
  // Without it the JVM warns that class sharing is off once Mockito's agent attaches.
  jvmArgs("-Xshare:off")
  // A failing test prints its name, assertion and stack trace here, so nobody has to read
  // build/test-results/*.xml; passing tests stay quiet.
  testLogging {
    events("failed")
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    showExceptions = true
    showCauses = true
    showStackTraces = true
  }
}

// The Child color palette and the Avatar set are defined once, in the web app's shared folder (spec
// #5: "shared by API validation and the web picker"; ticket #124); the backend reads the same files
// from its classpath.
tasks.processResources {
  from("../web/src/shared/palette/childColors.json") { into("palette") }
  from("../web/src/shared/palette/childAvatars.json") { into("palette") }
  // An MCP tool error carries the web app's Russian message for its code (spec #167 "Tools"):
  // the web's code → i18n key maps and ru.json (mcp.server.WebErrorMessages).
  from("../web/src/shared/i18n/locales/ru.json") { into("web-errors") }
  from("../web/src/shared/api/errorMessages.ts") { into("web-errors") }
  from("../web/src/shared/sync/saveRejection.ts") { into("web-errors") }
}

// Progress, the Year marker and the Streak are computed on both sides (spec #167 "Java ports"):
// the server's ports run the web's case files, kept next to the web rules.
tasks.processTestResources { from("../web/src/features/goals/cases") { into("goals/cases") } }

spotless {
  java {
    googleJavaFormat()
    removeUnusedImports()
    trimTrailingWhitespace()
    endWithNewline()
  }
  kotlinGradle {
    ktfmt().googleStyle()
  }
}

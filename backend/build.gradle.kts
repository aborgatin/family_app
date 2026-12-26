import java.time.LocalDateTime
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

// Google's mirror of Maven Central first: Central answers CI's shared addresses with 429 (too many
// requests). Central itself has what the mirror doesn't have yet.
repositories {
  maven("https://maven-central.storage-download.googleapis.com/maven2/")
  mavenCentral()
}

// Spring Boot 3.5 manages a Flyway that predates PostgreSQL 18 support; production runs 18.
extra["flyway.version"] = "11.20.3"

// Spring Boot 3.5 manages an HttpClient whose core reads headers without a limit (CVE-2026-54399).
extra["httpclient5.version"] = "5.6.6"

extra["httpcore5.version"] = "5.4.4"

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
  // How the camera was held (EXIF orientation), which ImageIO doesn't read: a Recipe's cover is
  // stored the right way up (ticket #253).
  implementation("com.drewnoakes:metadata-extractor:2.19.0")
  // Reading the page of a saved Link (ticket #263): an HTTP client that connects to the very
  // address it was given (its DnsResolver), which the JDK's can't, and a parser of whatever HTML
  // there is.
  implementation("org.apache.httpcomponents.client5:httpclient5")
  implementation("org.jsoup:jsoup:1.24.1")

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

/**
 * One test run per worktree (#200): scripts/check.sh holds `.check.lock` at the repo root for its
 * whole run (scripts/merge-gate.sh for its own), and a `gradlew test` here takes it for the build.
 * A second run fails at once, naming the one running, instead of both writing build/ and sharing a
 * database container. A test run that check.sh started (FAMILY_APP_CHECK_TOKEN is the holder's
 * token) runs under that lock. A lock whose process is gone is stale and taken over.
 */
abstract class WorktreeLock : BuildService<WorktreeLock.Params>, AutoCloseable {
  interface Params : BuildServiceParameters {
    val dir: DirectoryProperty
  }

  private var held = false

  @Synchronized
  fun acquire() {
    if (held) return
    val dir = parameters.dir.get().asFile
    val owner = dir.resolve("owner")
    val token = System.getenv("FAMILY_APP_CHECK_TOKEN")
    while (true) {
      if (dir.mkdir()) {
        owner.writeText(
          "pid=${ProcessHandle.current().pid()}\nby=gradlew test (a Gradle daemon)\n" +
            "started=${LocalDateTime.now().withNano(0)}\ntoken=\n"
        )
        held = true
        return
      }
      val fields =
        (if (owner.exists()) owner.readLines() else listOf())
          .mapNotNull { it.split("=", limit = 2).takeIf { kv -> kv.size == 2 } }
          .associate { (k, v) -> k to v }
      if (token != null && token.isNotEmpty() && fields["token"] == token) return
      val pid = fields["pid"]?.toLongOrNull()
      if (pid != null && ProcessHandle.of(pid).map { it.isAlive }.orElse(false)) {
        throw GradleException(
          "${fields["by"]} (pid $pid, since ${fields["started"]}) is already running in this " +
            "worktree (${dir}): wait for it to finish, or stop it (kill $pid). Two runs in one " +
            "worktree overwrite each other's build/ and fail for no reason of their own."
        )
      }
      if (pid == null && System.currentTimeMillis() - dir.lastModified() < 5_000) {
        Thread.sleep(200) // the owner file is being written
        continue
      }
      dir.deleteRecursively() // stale: its process is gone
    }
  }

  override fun close() {
    if (held) parameters.dir.get().asFile.deleteRecursively()
  }
}

val worktreeLock =
  gradle.sharedServices.registerIfAbsent("worktreeLock", WorktreeLock::class) {
    parameters.dir.set(layout.projectDirectory.dir("../.check.lock"))
  }

tasks.withType<Test>().configureEach {
  usesService(worktreeLock)
  doFirst { worktreeLock.get().acquire() }
  useJUnitPlatform()
  // Test classes run in several JVMs at once, each with a PostgreSQL of its own: two on CI's four
  // cores. More than three gain little and take a laptop's memory from the other worktrees.
  maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)
  // -PtestPart: CI runs the tests in two jobs side by side. `links` has over half of their time;
  // `rest` is whatever `links` leaves out, so no test can be in neither.
  val links = "io.github.aborgatin.familyapp.links.*"
  when (val part = providers.gradleProperty("testPart").orNull) {
    null -> {}
    "links" -> filter.includeTestsMatching(links)
    "rest" -> filter.excludeTestsMatching(links)
    else -> throw GradleException("testPart is `links` or `rest`, not `$part`")
  }
  // What a test reads from disk, not from the classpath: without this a change to it alone leaves
  // the tests up to date. ModulePublicApiTest reads the Javadoc of the package-info files,
  // GlossaryNamesTest the web's list of avoid-words.
  inputs
    .files(fileTree("src/main/java") { include("**/package-info.java") })
    .withPropertyName("packageInfos")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .files("../web/eslint.config.js")
    .withPropertyName("glossaryAvoidWords")
    .withPathSensitivity(PathSensitivity.NONE)
  // Without it a test that draws or reads a picture without Spring, which sets it, puts Java into
  // the Mac's Dock and takes the focus.
  systemProperty("java.awt.headless", "true")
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

// The Dockerfile runs it in a layer of its own, which source changes reuse. The report of
// `dependencies` downloads only the libraries' descriptions, not the libraries.
tasks.register("downloadLibraries") {
  description = "Downloads every library bootJar needs."
  val libraries =
    listOf("compileClasspath", "annotationProcessor", "runtimeClasspath").map { configurations[it] }
  inputs.files(libraries)
  doLast { inputs.files.forEach { check(it.exists()) } }
}

// Boot sets it too, but only once the app starts.
tasks.bootRun { systemProperty("java.awt.headless", "true") }

// The Child color palette and the Avatar set are defined once, in the web app's shared folder (spec
// #5: "shared by API validation and the web picker"; ticket #124); the backend reads the same files
// from its classpath.
tasks.processResources {
  from("../web/src/shared/palette/childColors.json") { into("palette") }
  from("../web/src/shared/palette/childAvatars.json") { into("palette") }
  // An MCP tool error carries the web app's Russian message for its code (spec #167 "Tools"):
  // the web's code → i18n key maps and ru.errors.json (mcp.server.WebErrorMessages).
  from("../web/src/shared/i18n/locales/ru.errors.json") { into("web-errors") }
  from("../web/src/shared/api/errorMessages.ts") { into("web-errors") }
  from("../web/src/shared/sync/saveRejection.ts") { into("web-errors") }
}

// Progress, the Year marker and the Streak are computed on both sides (spec #167 "Java ports"):
// the server's ports run the web's case files, kept next to the web rules.
// The push payload contract is the example payloads the service worker's tests read (ticket #114):
// a backend test sends each one.
tasks.processTestResources {
  from("../web/src/features/goals/cases") { into("goals/cases") }
  // The Lessons of a Course, its count of paid ones and when it is due a Payment (ADR-0017).
  from("../web/src/features/lessons/cases") { into("lessons/cases") }
  from("../web/src/serviceWorker/fixtures") { into("push/fixtures") }
  from("../web/src/shared/cases") { into("shared/cases") }
}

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

package io.github.leanish.gradleconventions

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Runs the shell of the reusable publishing workflow's `central` job, step by step, on a made-up hand-over: with a key
 * made for the test, and against a stand-in for Maven Central's API. It needs bash 4 or later, gpg, zip, curl, python3
 * and the `*sum` tools, like the job: a missing one fails the test.
 */
class PublishingWorkflowCentralTest {
    private data class Request(val method: String, val target: String, val authorization: String?, val body: ByteArray)

    private data class Outcome(val exit: Int, val output: String)

    // Gradle runs tests from the project directory.
    private val workflow = File("").absoluteFile.resolve(".github/workflows/publishing-github-packages.yml").readLines()

    // Not a @TempDir: gpg's agent listens on a socket in here, whose path can't be much longer than 100 characters.
    private val runnerTemp: File = Files.createTempDirectory(Path.of("/tmp"), "central-").toFile()
    private val summary = runnerTemp.resolve("summary.md")
    private val files = runnerTemp.resolve("handover/files")
    private val requests = CopyOnWriteArrayList<Request>()
    private val states = ArrayDeque<String>()
    private var uploadStatus = 201
    private var uploadAnswer = DEPLOYMENT
    private var unreadableStatus = false
    private val central = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)

    @BeforeEach
    fun prepareHandOver() {
        summary.writeText("")
        SUFFIXES.forEach { suffix -> writeWithChecksums("$DIRECTORY/sample-1.2.3$suffix", "contents of $suffix") }
        central.createContext("/") { exchange ->
            val target = exchange.requestURI.toString()
            requests.add(
                Request(
                    exchange.requestMethod,
                    target,
                    exchange.requestHeaders.getFirst("Authorization"),
                    exchange.requestBody.readBytes(),
                ),
            )
            val isUpload = target.startsWith("/upload")
            val answer = when {
                isUpload -> uploadAnswer
                unreadableStatus -> "<html>busy</html>"
                else -> """{"deploymentId": "$DEPLOYMENT", "deploymentState": "${nextState()}", "errors": {"sample": ["no license"]}}"""
            }.toByteArray()
            exchange.sendResponseHeaders(if (isUpload) uploadStatus else 200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        central.start()
    }

    @AfterEach
    fun cleanUp() {
        central.stop(0)
        runnerTemp.deleteRecursively()
    }

    @Test
    fun sendsTheSignedReleaseAndWaitsForItsValidation() {
        states.addAll(listOf("PENDING", "VALIDATING", "VALIDATED"))

        assertThat(check()).returns(0, Outcome::exit)
        val signed = sign()
        assertThat(signed.exit).describedAs(signed.output).isZero()
        val uploaded = upload()
        assertThat(uploaded.exit).describedAs(uploaded.output).isZero()

        assertThat(requests.map { it.method + " " + it.target }).containsExactly(
            "POST /upload?name=sample-1.2.3&publishingType=USER_MANAGED",
            "POST /status?id=$DEPLOYMENT",
            "POST /status?id=$DEPLOYMENT",
            "POST /status?id=$DEPLOYMENT",
        )
        assertThat(requests.map(Request::authorization)).containsOnly("Bearer $TOKEN")
        val expected = SUFFIXES.flatMap { suffix ->
            listOf("", ".asc", ".md5", ".sha1", ".sha256", ".sha512").map { "$DIRECTORY/sample-1.2.3$suffix$it" }
        }
        assertThat(bundledFiles()).containsExactlyInAnyOrderElementsOf(expected)
        assertThat(summary.readText()).contains(DEPLOYMENT, "Publish it at")
        // GitHub reads that line instead of logging it, and hides the token from then on.
        assertThat(uploaded.output).startsWith("::add-mask::$TOKEN\n")
        val logged = signed.output + uploaded.output.substringAfter("\n") + summary.readText()
        assertThat(logged).doesNotContain(PASSPHRASE, PASSWORD, TOKEN)
        assertThat(runnerTemp.list()).noneMatch { it.startsWith("gnupg.") || it == "central-auth-header" }
    }

    @Test
    fun failsWithCentralsErrorsWhenItRefusesTheDeployment() {
        states.addAll(listOf("VALIDATING", "FAILED"))
        check()
        sign()

        assertThat(upload()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains(DEPLOYMENT, "no license")
    }

    @Test
    fun givesUpOnADeploymentThatIsNotValidatedInTime() {
        states.add("VALIDATING")
        check()
        sign()

        assertThat(upload()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("$DEPLOYMENT is still VALIDATING")
        assertThat(requests).hasSize(1 + POLLS)
    }

    @Test
    fun doesNotRepeatAnUploadThatFailed() {
        uploadStatus = 502
        uploadAnswer = "bad gateway for $TOKEN"
        check()
        sign()

        assertThat(upload()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("the upload returned 502, bad gateway for ***: $LOOK_FIRST")
        assertThat(requests).hasSize(1)
    }

    @Test
    fun saysWhereToLookWhenTheDeploymentIdIsUnexpected() {
        uploadAnswer = "accepted"
        check()
        sign()

        assertThat(upload()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("unexpected deployment id, accepted: $LOOK_FIRST")
        assertThat(requests).hasSize(1)
    }

    @Test
    fun namesTheDeploymentWhenItsStatusCannotBeRead() {
        unreadableStatus = true
        check()
        sign()

        assertThat(upload()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString()
            .contains("the status can't be read: <html>busy</html>", "$DEPLOYMENT is still unknown")
        assertThat(requests).hasSize(1 + POLLS)
    }

    @ParameterizedTest(name = "{0} from {1}")
    @CsvSource("1.2.3, v1.2.4", "1.2.3, 1.2.3", "1.2.3-SNAPSHOT, v1.2.3-SNAPSHOT", "1.2.3-SNAPSHOT, v1.2.3")
    fun takesOnlyAReleaseFromItsOwnTag(version: String, tag: String) {
        assertThat(check(version = version, tag = tag)).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("only a release from its own tag")
    }

    @Test
    fun refusesAPluginMarker() {
        assertThat(check(coordinates = "$COORDINATE org/acme/org.acme.gradle.plugin")).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("is a plugin marker")
    }

    @ParameterizedTest
    @ValueSource(strings = ["sample-1.2.3.module", "sample-1.2.3.pom.sha1"])
    fun refusesAHandOverWithAMissingFile(missing: String) {
        assertThat(files.resolve("$DIRECTORY/$missing").delete()).isTrue()

        assertThat(check()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("< $DIRECTORY/$missing")
    }

    @Test
    fun refusesAHandOverWithAnotherFile() {
        files.resolve("$DIRECTORY/sample-1.2.3-all.jar").writeText("unexpected")

        assertThat(check()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("> $DIRECTORY/sample-1.2.3-all.jar")
    }

    @Test
    fun refusesAFileThatDoesNotMatchItsChecksum() {
        files.resolve("$DIRECTORY/sample-1.2.3.jar").writeText("other contents")

        assertThat(check()).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("sample-1.2.3.jar.md5 doesn't match the file")
    }

    @Test
    fun refusesToSignWithASubkey() {
        check()

        assertThat(sign(fingerprint = key.subkey)).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("isn't signed by the primary key")
    }

    @Test
    fun refusesAnEnvironmentWithoutItsSecrets() {
        assertThat(sign(fingerprint = "")).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("MAVEN_SIGNING_FINGERPRINT")
        assertThat(upload(password = "")).returns(1, Outcome::exit)
            .extracting(Outcome::output).asString().contains("MAVEN_CENTRAL_PASSWORD")
        assertThat(requests).isEmpty()
    }

    private fun check(version: String = "1.2.3", tag: String = "v1.2.3", coordinates: String = COORDINATE) = run(
        "Check the release",
        mapOf(
            "VERSION" to version,
            "REF_NAME" to tag,
            "COORDINATES" to coordinates,
            "FILES_LIBRARY" to workflow.first { it.startsWith("  FILES_LIBRARY: ") }.substringAfter(": "),
        ),
    )

    private fun sign(fingerprint: String = key.primary) = run(
        "Sign",
        mapOf(
            "SIGNING_KEY" to key.armored,
            "SIGNING_PASSPHRASE" to PASSPHRASE,
            "SIGNING_FINGERPRINT" to fingerprint,
        ),
    )

    private fun upload(password: String = PASSWORD) = run(
        "Upload and wait for the validation",
        mapOf(
            "VERSION" to "1.2.3",
            "GITHUB_REPOSITORY" to "acme/sample",
            "GITHUB_STEP_SUMMARY" to summary.path,
            "CENTRAL" to "http://${central.address.hostString}:${central.address.port}",
            "CENTRAL_USERNAME" to USERNAME,
            "CENTRAL_PASSWORD" to password,
            "POLLS" to "$POLLS",
            "POLL_SECONDS" to "0",
        ),
    )

    /** The `run` block of one of the `central` job's steps. */
    private fun shellOf(step: String): String {
        val job = workflow.drop(workflow.indexOf("  central:"))
        val afterName = job.drop(job.indexOf("      - name: $step") + 1)
        return afterName.drop(afterName.indexOf("        run: |") + 1)
            .takeWhile { it.isBlank() || it.startsWith("          ") }
            .joinToString("\n")
            .trimIndent()
    }

    private fun run(step: String, environment: Map<String, String>) =
        run(listOf("bash", "-c", shellOf(step)), environment + ("RUNNER_TEMP" to runnerTemp.path), runnerTemp)

    private fun writeWithChecksums(path: String, contents: String) {
        val file = files.resolve(path)
        file.parentFile.mkdirs()
        file.writeText(contents)
        mapOf("md5" to "MD5", "sha1" to "SHA-1", "sha256" to "SHA-256", "sha512" to "SHA-512").forEach { (extension, algorithm) ->
            val digest = MessageDigest.getInstance(algorithm).digest(contents.toByteArray())
            files.resolve("$path.$extension").writeText(HexFormat.of().formatHex(digest))
        }
    }

    private fun nextState() = if (states.size > 1) states.removeFirst() else states.first()

    /** The files in the archive that the upload's multipart body carries. */
    private fun bundledFiles(): List<String> {
        val body = requests.first().body.toString(ISO_8859_1)
        assertThat(body).contains("name=\"bundle\"", "Content-Type: application/octet-stream")
        val archive = body.substring(body.indexOf("PK\u0003\u0004")).toByteArray(ISO_8859_1)
        return ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
    }

    private class Key(val armored: String, val primary: String, val subkey: String)

    private companion object {
        const val COORDINATE = "io/github/acme/sample"
        const val LOOK_FIRST = "look for the deployment sample-1.2.3 in the Portal before running this again"
        const val DIRECTORY = "$COORDINATE/1.2.3"
        const val DEPLOYMENT = "28570f16-da32-4c14-bd2e-c1acc0782365"
        const val USERNAME = "portal-user"
        const val PASSWORD = "portal-password"
        val TOKEN: String = Base64.getEncoder().encodeToString("$USERNAME:$PASSWORD".toByteArray())
        const val PASSPHRASE = "a passphrase for tests"
        const val POLLS = 3
        val SUFFIXES = listOf(".jar", "-sources.jar", "-javadoc.jar", ".pom", ".module")

        val key: Key by lazy(::createKey)

        /** A key whose primary signs, with a subkey that signs too. */
        fun createKey(): Key {
            val home = Files.createTempDirectory(Path.of("/tmp"), "gpg-").toFile()
            val gpg = listOf("gpg", "--homedir", home.path, "--batch", "--quiet", "--pinentry-mode", "loopback", "--passphrase", PASSPHRASE)
            fun gpg(vararg arguments: String): String {
                val outcome = run(gpg + arguments, emptyMap(), home)
                check(outcome.exit == 0) { outcome.output }
                return outcome.output
            }
            fun fingerprints() = gpg("--with-colons", "--list-keys").lines()
                .filter { it.startsWith("fpr:") }
                .map { it.split(":")[9] }
            try {
                gpg("--quick-generate-key", "Test <test@example.com>", "ed25519", "sign", "never")
                gpg("--quick-add-key", fingerprints().single(), "ed25519", "sign", "never")
                val (primary, subkey) = fingerprints()
                return Key(gpg("--armor", "--export-secret-keys", primary), primary, subkey)
            } finally {
                run(listOf("gpgconf", "--homedir", home.path, "--kill", "all"), emptyMap(), home)
                home.deleteRecursively()
            }
        }

        fun run(command: List<String>, environment: Map<String, String>, directory: File): Outcome {
            val output = Files.createTempFile("output-", ".txt").toFile()
            try {
                val process = ProcessBuilder(command)
                    .directory(directory)
                    .redirectErrorStream(true)
                    .redirectOutput(output)
                    .apply { environment().putAll(environment) }
                    .start()
                assertThat(process.waitFor(60, TimeUnit.SECONDS)).describedAs("%s ends", command.first()).isTrue()
                return Outcome(process.exitValue(), output.readText())
            } finally {
                output.delete()
            }
        }
    }
}

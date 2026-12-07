package com.example

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.devtools.ApkEditPatch
import com.example.devtools.ApkEditorEngine
import com.example.devtools.DevToolsEngine
import com.example.editor.CodeLanguage
import com.example.editor.EditorTabState
import com.example.editor.EditorTextEngine
import com.example.editor.SyntaxHighlighter
import com.example.engine.ApkSignerV1V2
import com.example.engine.BinaryXmlCodec
import com.example.engine.ProjectAnalyzer
import com.example.engine.SigningKeyManager
import com.example.engine.WebsiteFetcher
import com.example.iconstudio.GalleryScaleMode
import com.example.iconstudio.IconBackgroundStyle
import com.example.iconstudio.IconCategory
import com.example.iconstudio.IconLibraryCatalog
import com.example.iconstudio.IconSourceMode
import com.example.iconstudio.IconStudioConfig
import com.example.iconstudio.LauncherMaskShape
import com.example.model.DiagnosticSeverity
import com.example.model.ProjectEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipInputStream

class ExampleUnitTest {

    @Test
    fun `binary xml manifest encodes and decodes cleanly`() {
        val input = BinaryXmlCodec.ManifestInfo(
            packageName = "com.zenix.demoapp",
            appName = "DemoApp",
            versionName = "2.1.0",
            versionCode = 7,
            minSdk = 24,
            targetSdk = 34,
            screenOrientation = "portrait",
            permissions = listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")
        )
        val encoded = BinaryXmlCodec.encodeManifest(input)
        val decoded = BinaryXmlCodec.decodeManifest(encoded)
        assertNotNull(decoded)
        assertEquals("com.zenix.demoapp", decoded!!.packageName)
        assertEquals("DemoApp", decoded.appName)
        assertEquals("2.1.0", decoded.versionName)
        assertEquals(7, decoded.versionCode)
        assertEquals(24, decoded.minSdk)
        assertEquals(34, decoded.targetSdk)
        assertEquals("portrait", decoded.screenOrientation)
        assertTrue(decoded.permissions.contains("android.permission.INTERNET"))
        assertTrue(decoded.permissions.contains("android.permission.ACCESS_NETWORK_STATE"))
    }

    @Test
    fun `apk v1 pkcs7 and v2 signing block and 4-byte aligned arsc are valid`() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val keyPair = kpg.generateKeyPair()

        val certBundle = ApkSignerV1V2.generateSelfSignedCertificate(keyPair)
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certBundle.certDer)) as X509Certificate
        cert.verify(keyPair.public)
        assertTrue(cert.subjectX500Principal.name.contains("Zenix Web2APK"))

        val dexBytes = File("src/main/assets/zenix_runtime.bin").let {
            if (it.exists()) it.readBytes() else ByteArray(64)
        }
        val arscBytes = File("src/main/assets/zenix_resources.arsc").let {
            if (it.exists()) it.readBytes() else ByteArray(64)
        }
        val manifestBytes = BinaryXmlCodec.encodeManifest(
            BinaryXmlCodec.ManifestInfo(
                packageName = "com.zenix.htmltest",
                appName = "HtmlTest",
                versionName = "1.0.0",
                versionCode = 1,
                minSdk = 24,
                targetSdk = 34,
                screenOrientation = "unspecified",
                permissions = listOf("android.permission.INTERNET")
            )
        )

        val tinyPng = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
            0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
            0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
            0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
            0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
            0x42, 0x60, 0x82.toByte()
        )
        val deflatedEntries = linkedMapOf(
            "AndroidManifest.xml" to manifestBytes,
            "classes.dex" to dexBytes,
            "assets/zenix_config.json" to """{"homepage":"index.html"}""".toByteArray(StandardCharsets.UTF_8),
            "assets/www/index.html" to "<h1>Hello</h1>".toByteArray(StandardCharsets.UTF_8),
            "assets/www/style.css" to "body{color:#fff;}".toByteArray(StandardCharsets.UTF_8),
            "assets/www/app.js" to "console.log('ok');".toByteArray(StandardCharsets.UTF_8),
            "res/mipmap-xxhdpi-v4/ic_launcher.png" to tinyPng
        )
        val storedEntries = linkedMapOf("resources.arsc" to arscBytes)
        val allForV1 = linkedMapOf<String, ByteArray>().apply {
            putAll(storedEntries)
            putAll(deflatedEntries)
        }
        val (mfBytes, sfBytes) = ApkSignerV1V2.buildV1ManifestAndSf(allForV1)
        val pkcs7Bytes = ApkSignerV1V2.generatePkcs7SignedData(sfBytes, certBundle, keyPair.private)

        val pkcs7Certs = cf.generateCertificates(ByteArrayInputStream(pkcs7Bytes))
        assertTrue(pkcs7Certs.isNotEmpty())

        val apkBytes = ApkSignerV1V2.buildSignedApk(
            entries = deflatedEntries,
            storedAlignedEntries = storedEntries,
            manifestMf = mfBytes,
            zenixSf = sfBytes,
            zenixRsa = pkcs7Bytes,
            certBundle = certBundle,
            keyPair = keyPair
        )

        val nameLen = ByteBuffer.wrap(apkBytes, 26, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        val extraLen = ByteBuffer.wrap(apkBytes, 28, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        val payloadOffset = 30 + nameLen + extraLen
        assertEquals(0, payloadOffset % 4)

        val apkText = String(apkBytes, StandardCharsets.US_ASCII)
        assertTrue(apkText.contains("APK Sig Block 42"))

        val entryNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(apkBytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entryNames.add(e.name)
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        assertTrue(entryNames.contains("resources.arsc"))
        assertTrue(entryNames.contains("AndroidManifest.xml"))
        assertTrue(entryNames.contains("classes.dex"))
        assertTrue(entryNames.contains("assets/www/index.html"))
        assertTrue(entryNames.contains("META-INF/ZENIX.RSA"))

        val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
        if (sdkRoot != null) {
            val buildTools = File(sdkRoot, "build-tools").listFiles()?.sortedByDescending { it.name }?.firstOrNull()
            if (buildTools != null) {
                val tmpApk = File.createTempFile("zenix_verify_", ".apk")
                try {
                    tmpApk.writeBytes(apkBytes)
                    val apksigner = File(buildTools, "apksigner")
                    if (apksigner.exists()) {
                        val proc = ProcessBuilder(apksigner.absolutePath, "verify", "--verbose", tmpApk.absolutePath)
                            .redirectErrorStream(true).start()
                        val out = proc.inputStream.bufferedReader().readText()
                        assertEquals("apksigner verify failed:\n$out", 0, proc.waitFor())
                    }
                    val aapt2 = File(buildTools, "aapt2")
                    if (aapt2.exists()) {
                        val proc = ProcessBuilder(aapt2.absolutePath, "dump", "badging", tmpApk.absolutePath)
                            .redirectErrorStream(true).start()
                        val out = proc.inputStream.bufferedReader().readText()
                        assertEquals("aapt2 dump badging failed:\n$out", 0, proc.waitFor())
                        assertTrue("Missing package name in badging:\n$out", out.contains("com.zenix.htmltest"))
                    }
                } finally {
                    tmpApk.delete()
                }
            }
        }
    }

    @Test
    fun `rsa 2048 signing and sha256 verification succeed`() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val pair = kpg.generateKeyPair()

        val payload = "Manifest-Version: 1.0\r\nCreated-By: Zenix Web2APK (AJIT // ZENIX)\r\n"
            .toByteArray(StandardCharsets.UTF_8)

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(pair.private)
        signer.update(payload)
        val sigBytes = signer.sign()

        assertTrue(SigningKeyManager.verifyRsaSha256(pair.public.encoded, payload, sigBytes))
        val fp = SigningKeyManager.computeSha256ColonHex(pair.public.encoded)
        assertEquals(32 * 2 + 31, fp.length)
    }

    @Test
    fun `editor text engine computes cursor find replace bracket match and lossless fold`() {
        val sample = "function hello() {\n  const x = 1;\n  return x;\n}\nconst y = 2;"
        val (line, col) = EditorTextEngine.computeLineAndColumn(sample, 24)
        assertEquals(2, line)
        assertTrue(col > 1)

        val matches = EditorTextEngine.findMatches(sample, "const", caseSensitive = true, wholeWord = true, useRegex = false)
        assertEquals(2, matches.size)

        val (replaced, count) = EditorTextEngine.replaceAllMatches(
            sample, "const", "let", caseSensitive = true, wholeWord = true, useRegex = false
        )
        assertEquals(2, count)
        assertFalse(replaced.contains("const"))
        assertTrue(replaced.contains("let x = 1"))

        val foldBlocks = EditorTextEngine.detectFoldBlocks(sample)
        assertTrue(foldBlocks.isNotEmpty())
        val tab = EditorTabState(
            relativePath = "app.js",
            language = CodeLanguage.JS,
            value = TextFieldValue(sample, TextRange(0)),
            savedText = sample
        )
        val collapsedTab = EditorTextEngine.collapseBlock(tab, foldBlocks.first())
        assertTrue(collapsedTab.value.text.contains("Folded"))
        assertEquals(sample, collapsedTab.expandedText())

        val openIdx = sample.indexOf('{')
        val closeIdx = sample.indexOf('}')
        val bracketPair = SyntaxHighlighter.findMatchingBracket(sample, openIdx)
        assertEquals(openIdx to closeIdx, bracketPair)
    }

    @Test
    fun `dev tools engine codecs hashes diff and qr matrix are accurate`() {
        val raw = "AJIT // ZENIX <Web2APK> & Co"
        val b64 = DevToolsEngine.encodeBase64(raw)
        assertEquals(raw, DevToolsEngine.decodeBase64(b64).getOrThrow())

        val escaped = DevToolsEngine.encodeHtmlEntities(raw)
        assertTrue(escaped.contains("&lt;Web2APK&gt;") && escaped.contains("&amp;"))
        assertEquals(raw, DevToolsEngine.decodeHtmlEntities(escaped))

        val sha256 = DevToolsEngine.computeHash("zenix", "SHA-256")
        assertEquals(64, sha256.length)

        val stats = DevToolsEngine.countTextStats("hello world\nzenix")
        assertEquals(3, stats.words)
        assertEquals(2, stats.lines)

        val diff = DevToolsEngine.computeLineDiff("a\nb\nc", "a\nx\nc")
        assertTrue(diff.any { it.prefix == '-' && it.text == "b" })
        assertTrue(diff.any { it.prefix == '+' && it.text == "x" })

        val qr = DevToolsEngine.generateQrMatrix("https://zenix.dev")
        assertTrue(qr.size >= 21)
        assertTrue(qr[0][0])
        assertTrue(qr[6][6])
    }

    @Test
    fun `project analyzer detects broken links and evaluates readiness`() {
        val tmpWww = Files.createTempDirectory("zenix_audit_").toFile()
        try {
            File(tmpWww, "index.html").writeText(
                """
                <!DOCTYPE html>
                <html>
                <head><meta name="viewport" content="width=device-width,initial-scale=1"><link rel="stylesheet" href="missing.css"></head>
                <body><h1>Demo</h1></body>
                </html>
                """.trimIndent()
            )
            val project = ProjectEntity(
                id = "p1",
                name = "AuditDemo",
                packageName = "com.zenix.auditdemo",
                homepage = "index.html"
            )
            val report = ProjectAnalyzer.analyzeProject(project, tmpWww)
            assertTrue(report.issues.any { it.severity == DiagnosticSeverity.ERROR && it.title.contains("Broken") })
            assertFalse(report.isBuildReady)
        } finally {
            tmpWww.deleteRecursively()
        }
    }

    @Test
    fun `icon library catalog has 12 categories and 48 unique icons`() {
        assertEquals(12, IconCategory.entries.size)
        assertTrue(IconLibraryCatalog.icons.size >= 48)
        assertEquals(IconLibraryCatalog.icons.size, IconLibraryCatalog.icons.map { it.id }.toSet().size)
        IconCategory.entries.forEach { cat ->
            val count = IconLibraryCatalog.icons.count { it.category == cat }
            assertTrue("Category $cat should have >= 4 icons", count >= 4)
        }
        assertEquals("#0E3B8C", IconStudioConfig.darkenHex("#1A6DFF").uppercase())
        assertTrue(IconStudioConfig.darkenHex("#1A6DFF").startsWith("#"))
    }

    @Test
    fun `adaptive launcher icon assets and manifest icon refs are bundled`() {
        assertTrue(File("src/main/assets/zenix_resources.arsc").exists())
        assertTrue(File("src/main/assets/zenix_ic_launcher.xml").exists())
        assertTrue(File("src/main/assets/zenix_ic_launcher_round.xml").exists())

        val manifestBytes = BinaryXmlCodec.encodeManifest(
            BinaryXmlCodec.ManifestInfo(
                packageName = "com.zenix.icontest",
                appName = "IconTest",
                versionName = "1.0.0",
                versionCode = 1,
                minSdk = 24,
                targetSdk = 34,
                screenOrientation = "unspecified",
                permissions = listOf("android.permission.INTERNET"),
                includeIconRef = true
            )
        )
        val decoded = BinaryXmlCodec.decodeManifest(manifestBytes)
        assertNotNull(decoded)
        assertEquals("com.zenix.icontest", decoded!!.packageName)
    }

    @Test
    fun `syntax highlighter caches repeated highlights cleanly`() {
        val html = "<html><body><h1>Zenix</h1></body></html>"
        val first = SyntaxHighlighter.highlight(html, CodeLanguage.HTML)
        val second = SyntaxHighlighter.highlight(html, CodeLanguage.HTML)
        assertEquals(html, first.text)
        assertEquals(first.spanStyles.size, second.spanStyles.size)
        assertTrue(first.spanStyles.isNotEmpty())
    }

    @Test
    fun `editor clipboard engine preserves exact caret on paste cut selectAll and cutAll`() {
        val initial = TextFieldValue("hello world", TextRange(6, 11))
        val pasted = EditorTextEngine.pasteAtCursor(initial, "zenix_ide")
        assertEquals("hello zenix_ide", pasted.text)
        assertEquals(TextRange(15), pasted.selection)

        val (afterCut, cutText) = EditorTextEngine.cutSelection(
            TextFieldValue("abcdef", TextRange(1, 4))
        )
        assertEquals("bcd", cutText)
        assertEquals("aef", afterCut.text)
        assertEquals(TextRange(1), afterCut.selection)

        val allSel = EditorTextEngine.selectAll(afterCut)
        assertEquals(TextRange(0, 3), allSel.selection)

        val (emptyVal, cutAllStr) = EditorTextEngine.cutAll(allSel)
        assertEquals("", emptyVal.text)
        assertEquals("aef", cutAllStr)

        // Guard >25k char fast-path in detectFoldBlocks
        val huge = "{\n".repeat(13000) + "}\n".repeat(13000)
        assertTrue(EditorTextEngine.detectFoldBlocks(huge).isEmpty())
    }

    @Test
    fun `icon studio config supports clean gallery defaults, zero padding, and border toggle`() {
        val clean = IconStudioConfig(
            paddingPercent = 0.25f,
            borderEnabled = true,
            borderWidthDp = 4f
        ).withCleanGalleryDefaults()
        assertEquals(IconSourceMode.GALLERY, clean.sourceMode)
        assertEquals(0f, clean.paddingPercent, 0.0001f)
        assertEquals(IconBackgroundStyle.TRANSPARENT, clean.bgStyle)
        assertEquals(GalleryScaleMode.FILL, clean.galleryScaleMode)
        assertFalse(clean.borderEnabled)
        assertEquals(0f, clean.borderWidthDp, 0.0001f)

        val customOriginal = clean.copy(
            galleryScaleMode = GalleryScaleMode.ORIGINAL,
            borderEnabled = true,
            borderWidthDp = 2.5f
        )
        assertEquals(GalleryScaleMode.ORIGINAL, customOriginal.galleryScaleMode)
        assertTrue(customOriginal.borderEnabled)
        assertEquals(2.5f, customOriginal.borderWidthDp, 0.01f)
        assertEquals(IconStudioConfig.darkenHex("#1A6DFF"), "#0E3B8C")
    }

    @Test
    fun `website fetcher parses stylesheet hrefs regardless of attribute order`() {
        val html = """
            <html><head>
            <link href="/assets/main.css" rel="stylesheet" />
            <link rel='stylesheet' media="screen" href='styles/theme.css'>
            <link rel="icon" href="favicon.png">
            </head></html>
        """.trimIndent()
        val hrefs = WebsiteFetcher().extractStylesheetHrefs(html)
        assertEquals(listOf("/assets/main.css", "styles/theme.css"), hrefs)
    }

    @Test
    fun `apk editor engine patches binary axml manifest preserving structure and updating fields`() {
        val original = BinaryXmlCodec.ManifestInfo(
            packageName = "com.zenix.original",
            appName = "Original App",
            versionName = "1.0.0",
            versionCode = 1,
            minSdk = 24,
            targetSdk = 34,
            screenOrientation = "portrait",
            permissions = listOf(
                "android.permission.INTERNET",
                "android.permission.VIBRATE"
            )
        )
        val rawManifest = BinaryXmlCodec.encodeManifest(original)

        val patch = ApkEditPatch(
            appName = "Upgraded Zenix App",
            packageName = "com.zenix.upgraded",
            versionName = "2.5.1",
            versionCode = 14,
            minSdk = 26,
            targetSdk = 35,
            permissions = listOf(
                "android.permission.INTERNET",
                "android.permission.CAMERA"
            )
        )
        val patchedBytes = ApkEditorEngine.patchBinaryManifest(rawManifest, patch).getOrThrow()
        val decoded = BinaryXmlCodec.decodeManifest(patchedBytes)
        assertNotNull(decoded)
        assertEquals("com.zenix.upgraded", decoded!!.packageName)
        assertEquals("Upgraded Zenix App", decoded.appName)
        assertEquals("2.5.1", decoded.versionName)
        assertEquals(14, decoded.versionCode)
        assertEquals(26, decoded.minSdk)
        assertEquals(35, decoded.targetSdk)
        assertEquals("portrait", decoded.screenOrientation)
        assertTrue(decoded.permissions.contains("android.permission.INTERNET"))
        assertTrue(decoded.permissions.contains("android.permission.CAMERA"))
        assertFalse(decoded.permissions.contains("android.permission.VIBRATE"))
        assertEquals("com.zenix.demo", ApkEditorEngine.sanitizePackageName("Demo"))
    }
}

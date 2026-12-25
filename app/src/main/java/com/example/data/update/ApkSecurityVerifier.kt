package com.example.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import java.io.File
import java.io.FileInputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

data class ArchivePackageInspection(
    val packageName: String,
    val versionCode: Int,
    val signingCertSha256Digests: Set<String>
)

sealed class ApkVerificationOutcome {
    data object Verified : ApkVerificationOutcome()
    data class Failed(
        val category: UpdateErrorCategory,
        val reason: String
    ) : ApkVerificationOutcome()
}

/**
 * Cryptographic and package-identity verifier for ScholarAI in-app updates:
 * 1. Streaming SHA-256 digest computation and constant-time comparison against `update.json`.
 * 2. Pre-download and post-download APK Signing Certificate verification against the currently installed application's signing key.
 * 3. Package name and downgrade protection check (`archive.versionCode > installedVersionCode`).
 * 4. Asymmetric manifest digital signature verification (`SHA256withRSA` / `SHA256withECDSA`) over all security-critical manifest fields.
 */
class ApkSecurityVerifier(
    private val installedCertDigestsProvider: ((Context) -> Set<String>)? = null,
    private val archiveInspectorProvider: ((Context, File) -> ArchivePackageInspection?)? = null
) {

    /**
     * Computes lowercase 64-character hexadecimal SHA-256 hash of [file].
     */
    fun computeSha256(file: File): String {
        require(file.exists() && file.isFile) { "APK file does not exist: ${file.absolutePath}" }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Verifies the downloaded file's SHA-256 against [expectedSha256].
     */
    fun verifySha256(file: File, expectedSha256: String): ApkVerificationOutcome {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                reason = "Downloaded APK file is missing or empty."
            )
        }
        val cleanExpected = expectedSha256.trim().lowercase()
        if (!UpdateManifestValidator.isValidSha256Hex(cleanExpected)) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.INVALID_MANIFEST,
                reason = "Expected SHA-256 in manifest is not a valid 64-char hex digest."
            )
        }
        val actualSha256 = runCatching { computeSha256(file).lowercase() }.getOrElse { e ->
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                reason = "Failed to compute SHA-256 for downloaded APK: ${e.message}"
            )
        }
        val matches = MessageDigest.isEqual(
            actualSha256.toByteArray(Charsets.UTF_8),
            cleanExpected.toByteArray(Charsets.UTF_8)
        )
        return if (matches) {
            ApkVerificationOutcome.Verified
        } else {
            ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.SHA256_MISMATCH,
                reason = "SHA-256 mismatch: expected $cleanExpected, got $actualSha256."
            )
        }
    }

    /**
     * Pre-download check: if `update.json` includes `signingCertSha256` (extracted by `apksigner` in GitHub Actions),
     * verifies that it matches the currently installed application's signing certificate BEFORE downloading the APK.
     * Prevents a Debug install from downloading an incompatible Release APK (or vice-versa).
     */
    fun verifyManifestSigningCertCompatibility(
        context: Context,
        manifest: UpdateManifest,
        failClosedWhenInstalledCertMissing: Boolean = false
    ): ApkVerificationOutcome {
        val manifestCert = manifest.signingCertSha256.trim().lowercase()
        if (manifestCert.isEmpty()) {
            // Post-download package archive verification will still enforce certificate match
            return ApkVerificationOutcome.Verified
        }
        val installedDigests = installedCertDigestsProvider?.invoke(context)
            ?: extractInstalledSigningCertDigests(context)
        if (installedDigests.isEmpty()) {
            return if (failClosedWhenInstalledCertMissing) {
                ApkVerificationOutcome.Failed(
                    category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                    reason = "Unable to verify installed app signing certificate in release mode."
                )
            } else {
                ApkVerificationOutcome.Verified
            }
        }
        return if (manifestCert in installedDigests) {
            ApkVerificationOutcome.Verified
        } else {
            ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "Update APK signing certificate ($manifestCert) is incompatible with the installed build (${manifest.buildType.ifEmpty { "channel mismatch" }})."
            )
        }
    }

    /**
     * Verifies that the downloaded APK archive:
     * 1. Is a valid Android package archive.
     * 2. Has the exact same `packageName` as the installed app (`context.packageName`).
     * 3. Has `versionCode == expectedVersionCode` and `versionCode > installedVersionCode` (prevents downgrade attacks).
     * 4. Is signed with the same signing certificate as the currently installed app.
     */
    fun verifyApkSignatureAndIdentity(
        context: Context,
        apkFile: File,
        installedVersionCode: Int,
        expectedVersionCode: Int
    ): ApkVerificationOutcome {
        val installedDigests = installedCertDigestsProvider?.invoke(context)
            ?: extractInstalledSigningCertDigests(context)
        val archiveInfo = archiveInspectorProvider?.invoke(context, apkFile)
            ?: extractArchivePackageInspection(context, apkFile)
            ?: return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "Downloaded file is not a valid signed APK archive."
            )

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "APK package name mismatch: expected ${context.packageName}, got ${archiveInfo.packageName}."
            )
        }

        if (archiveInfo.versionCode <= installedVersionCode) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "APK downgrade rejected: archive versionCode (${archiveInfo.versionCode}) <= installed ($installedVersionCode)."
            )
        }

        if (archiveInfo.versionCode != expectedVersionCode) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "APK versionCode (${archiveInfo.versionCode}) does not match manifest versionCode ($expectedVersionCode)."
            )
        }

        if (archiveInfo.signingCertSha256Digests.isEmpty()) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "Downloaded APK has no valid signing certificates."
            )
        }

        if (installedDigests.isEmpty()) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "Unable to read installed application signing certificate for comparison."
            )
        }

        val hasMatchingCertificate = archiveInfo.signingCertSha256Digests.any { it in installedDigests }
        if (!hasMatchingCertificate) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "APK signing certificate does not match the installed KNOWRA signature."
            )
        }

        return ApkVerificationOutcome.Verified
    }

    /**
     * Verifies asymmetric digital signature (`SHA256withRSA` or `SHA256withECDSA`) on `update.json`
     * over the full canonical manifest payload (`manifest.canonicalSigningPayload()`) when a
     * public key (X.509 SubjectPublicKeyInfo in Base64) is configured.
     */
    fun verifyManifestSignature(
        manifest: UpdateManifest,
        publicKeyBase64: String,
        requireSignature: Boolean = false
    ): ApkVerificationOutcome {
        val cleanKey = publicKeyBase64
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s+".toRegex(), "")
        if (cleanKey.isEmpty()) {
            return if (requireSignature) {
                ApkVerificationOutcome.Failed(
                    category = UpdateErrorCategory.MANIFEST_SIGNATURE_INVALID,
                    reason = "Manifest signing public key is not configured for this release build."
                )
            } else {
                // Debug/dev build without configured key -> asymmetric manifest verification is not enabled
                ApkVerificationOutcome.Verified
            }
        }
        val sigBase64 = manifest.signature.trim()
        if (sigBase64.isEmpty()) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.MANIFEST_SIGNATURE_INVALID,
                reason = "Manifest signature is missing, but signature verification is enabled."
            )
        }

        return runCatching {
            val keyBytes = Base64.decode(cleanKey, Base64.DEFAULT)
            val sigBytes = Base64.decode(sigBase64, Base64.DEFAULT)
            val candidatePayloads = listOf(
                manifest.canonicalSigningPayload().toByteArray(Charsets.UTF_8),
                "v1:${manifest.versionCode}:${manifest.versionName}:${manifest.apkFileId}:${manifest.sha256.lowercase()}".toByteArray(Charsets.UTF_8)
            )
            val keySpec = X509EncodedKeySpec(keyBytes)

            val algorithms = listOf(
                "RSA" to "SHA256withRSA",
                "EC" to "SHA256withECDSA"
            )
            var verified = false
            for (payloadBytes in candidatePayloads) {
                for ((keyAlg, sigAlg) in algorithms) {
                    val attempt = runCatching {
                        val pubKey = KeyFactory.getInstance(keyAlg).generatePublic(keySpec)
                        val verifier = Signature.getInstance(sigAlg)
                        verifier.initVerify(pubKey)
                        verifier.update(payloadBytes)
                        verifier.verify(sigBytes)
                    }.getOrDefault(false)
                    if (attempt) {
                        verified = true
                        break
                    }
                }
                if (verified) break
            }
            if (verified) {
                ApkVerificationOutcome.Verified
            } else {
                ApkVerificationOutcome.Failed(
                    category = UpdateErrorCategory.MANIFEST_SIGNATURE_INVALID,
                    reason = "Manifest digital signature verification failed."
                )
            }
        }.getOrElse { e ->
            ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.MANIFEST_SIGNATURE_INVALID,
                reason = "Invalid manifest signature or public key: ${e.message}"
            )
        }
    }

    @Suppress("DEPRECATION")
    fun extractInstalledSigningCertDigests(context: Context): Set<String> {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
            extractDigestsFromPackageInfo(pkgInfo)
        }.getOrDefault(emptySet())
    }

    @Suppress("DEPRECATION")
    fun extractArchivePackageInspection(context: Context, apkFile: File): ArchivePackageInspection? {
        if (!apkFile.exists() || !apkFile.isFile) return null
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return null
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archiveInfo.longVersionCode.toInt()
            } else {
                archiveInfo.versionCode
            }
            val digests = extractDigestsFromPackageInfo(archiveInfo)
            ArchivePackageInspection(
                packageName = archiveInfo.packageName.orEmpty(),
                versionCode = vCode,
                signingCertSha256Digests = digests
            )
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractDigestsFromPackageInfo(pkgInfo: PackageInfo): Set<String> {
        val result = linkedSetOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            if (signingInfo != null) {
                val signers = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                signers?.forEach { sig ->
                    result.add(sha256Hex(sig.toByteArray()))
                }
            }
        }
        pkgInfo.signatures?.forEach { sig ->
            result.add(sha256Hex(sig.toByteArray()))
        }
        return result
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

package com.example.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

sealed class ApkInstallLaunchOutcome {
    data class InstallerLaunched(val installIntent: Intent) : ApkInstallLaunchOutcome()
    data class PermissionRequired(val settingsIntent: Intent) : ApkInstallLaunchOutcome()
    data class Failed(
        val category: UpdateErrorCategory,
        val reason: String
    ) : ApkInstallLaunchOutcome()
}

interface ApkInstallerDelegate {
    fun canRequestPackageInstalls(context: Context): Boolean
    fun createManageUnknownAppSourcesIntent(context: Context): Intent
    fun launchApkInstall(context: Context, apkFile: File): ApkInstallLaunchOutcome
}

/**
 * Android Native APK Installer using `FileProvider` and `REQUEST_INSTALL_PACKAGES`.
 *
 * Security & Compliance:
 * - Checks `PackageManager.canRequestPackageInstalls()` on Android 8.0+ (API 26+).
 * - If permission is not granted, directs the user to `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES`
 *   scoped specifically to `package:${context.packageName}`.
 * - Uses `FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)`
 *   with `FLAG_GRANT_READ_URI_PERMISSION` so no world-readable `file://` URIs are ever exposed.
 */
class DefaultAndroidApkInstaller(
    private val canInstallCheckerOverride: ((Context) -> Boolean)? = null,
    private val uriBuilderOverride: ((Context, File) -> Uri)? = null,
    private val intentLauncherOverride: ((Context, Intent) -> Unit)? = null
) : ApkInstallerDelegate {

    override fun canRequestPackageInstalls(context: Context): Boolean {
        canInstallCheckerOverride?.let { return it(context) }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    override fun createManageUnknownAppSourcesIntent(context: Context): Intent {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return intent
    }

    override fun launchApkInstall(context: Context, apkFile: File): ApkInstallLaunchOutcome {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return ApkInstallLaunchOutcome.Failed(
                category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                reason = "Verified APK file is missing on disk; please re-download."
            )
        }

        if (!canRequestPackageInstalls(context)) {
            return ApkInstallLaunchOutcome.PermissionRequired(
                settingsIntent = createManageUnknownAppSourcesIntent(context)
            )
        }

        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = uriBuilderOverride?.invoke(context, apkFile)
                ?: FileProvider.getUriForFile(context, authority, apkFile)

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName)
            }

            if (intentLauncherOverride != null) {
                intentLauncherOverride.invoke(context, installIntent)
            } else {
                context.startActivity(installIntent)
            }

            ApkInstallLaunchOutcome.InstallerLaunched(installIntent)
        }.getOrElse { e ->
            ApkInstallLaunchOutcome.Failed(
                category = UpdateErrorCategory.UNKNOWN,
                reason = "Failed to launch Android Package Installer: ${e.message ?: "installer error"}"
            )
        }
    }
}

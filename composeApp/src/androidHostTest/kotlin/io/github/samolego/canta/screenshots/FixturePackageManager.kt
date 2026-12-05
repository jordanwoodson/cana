package io.github.samolego.canta.screenshots

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import org.robolectric.annotation.ClassName
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager

/**
 * Robolectric's package manager, with removed apps kept the way Android keeps them: a system app
 * removed for the user stays known, with its label and flags, but without
 * [ApplicationInfo.FLAG_INSTALLED], and only a query with [PackageManager.MATCH_UNINSTALLED_PACKAGES]
 * sees it. That is how Cana's Removed tab finds it. Robolectric's own `deletePackage` keeps only the
 * package name, and a package it installs is always marked installed, so the fixture installs the
 * removed apps normally and names them in [removed].
 */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
class FixturePackageManager : ShadowApplicationPackageManager() {

    @Implementation(minSdk = 33)
    override fun getInstalledPackages(
        @ClassName("android.content.pm.PackageManager\$PackageInfoFlags") flags: Any,
    ): List<PackageInfo> {
        val all = super.getInstalledPackages(flags)
        return if (matchUninstalled((flags as PackageManager.PackageInfoFlags).value)) all.map(::asRemoved)
        else all.filter { it.packageName !in removed }
    }

    @Implementation(minSdk = 33)
    override fun getPackageInfo(
        packageName: String,
        @ClassName("android.content.pm.PackageManager\$PackageInfoFlags") flags: Any,
    ): PackageInfo {
        val info = super.getPackageInfo(packageName, flags)
        if (packageName in removed && !matchUninstalled((flags as PackageManager.PackageInfoFlags).value)) {
            throw PackageManager.NameNotFoundException(packageName)
        }
        return asRemoved(info)
    }

    @Implementation(minSdk = 33)
    override fun getApplicationInfo(
        packageName: String,
        @ClassName("android.content.pm.PackageManager\$ApplicationInfoFlags") flags: Any,
    ): ApplicationInfo {
        val info = super.getApplicationInfo(packageName, flags)
        if (packageName !in removed) return info
        if (!matchUninstalled((flags as PackageManager.ApplicationInfoFlags).value)) throw PackageManager.NameNotFoundException(packageName)
        return ApplicationInfo(info).apply { this.flags = this.flags and ApplicationInfo.FLAG_INSTALLED.inv() }
    }

    private fun matchUninstalled(flags: Long) = flags and PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong() != 0L

    private fun asRemoved(info: PackageInfo): PackageInfo {
        val app = info.applicationInfo
        if (info.packageName !in removed || app == null) return info
        info.applicationInfo = ApplicationInfo(app).apply { flags = flags and ApplicationInfo.FLAG_INSTALLED.inv() }
        return info
    }

    companion object {
        /** The packages removed for the user; [ScreenshotFixtures] sets them before Cana starts. */
        @JvmStatic var removed: Set<String> = emptySet()
    }
}

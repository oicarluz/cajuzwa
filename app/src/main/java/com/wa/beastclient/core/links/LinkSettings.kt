package com.wa.beastclient.core.links

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings

private val officialLinkPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

internal data class OfficialLinkApp(val packageName: String, val approvedHosts: Set<String>?)
internal data class LinkSetupSnapshot(val activeHosts: Set<String>?, val officialApps: List<OfficialLinkApp>) {
    val enabledCount: Int get() = activeHosts?.size ?: -1
    val allEnabled: Boolean get() = activeHosts?.containsAll(WhatsAppLinks.HOSTS) == true
}

/** The master toggle controls every domain, even if individual selections remain visible. */
internal fun enabledWhatsAppHosts(allowed: Boolean, states: Map<String, Int>): Set<String> =
    if (!allowed) emptySet() else states.filter { (host, state) ->
        host in WhatsAppLinks.HOSTS && (state == DomainVerificationUserState.DOMAIN_STATE_SELECTED ||
            state == DomainVerificationUserState.DOMAIN_STATE_VERIFIED)
    }.keys.toSet()

internal fun linkDefaultsIntents(ownPackage: String, target: String, nativeDefaults: Boolean): List<Intent> {
    if (target != ownPackage && target !in officialLinkPackages) return emptyList()
    val uri = Uri.parse("package:$target")
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
    return if(nativeDefaults) listOf(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, uri), details) else listOf(details)
}

/**
 * Only the OS/user can select a default handler for WhatsApp's domains.
 * Never use verification spoofing or change another app's settings in the background.
 */
fun openLinkDefaultsSettings(context: Context, packageName: String = context.packageName): Boolean =
    linkDefaultsIntents(context.packageName,packageName,Build.VERSION.SDK_INT >= Build.VERSION_CODES.S).any { intent ->
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

private fun approvedHosts(context: Context, packageName: String): Set<String>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return runCatching {
        val manager = context.getSystemService(DomainVerificationManager::class.java) ?: return null
        val state = manager.getDomainVerificationUserState(packageName) ?: return null
        enabledWhatsAppHosts(state.isLinkHandlingAllowed, state.hostToStateMap)
    }.getOrNull()
}

@Suppress("DEPRECATION")
internal fun readLinkSetup(context: Context): LinkSetupSnapshot =
    LinkSetupSnapshot(approvedHosts(context, context.packageName), officialLinkPackages.mapNotNull { pkg ->
        // These two packages are already declared in <queries>. No broad app inventory.
        if (runCatching { context.packageManager.getPackageInfo(pkg,0) }.isSuccess)
            OfficialLinkApp(pkg, approvedHosts(context,pkg))
        else null
    })

/** Local status, refreshed after returning from Settings; -1 when Android cannot report it. */
fun enabledLinkHostCount(context: Context): Int = approvedHosts(context,context.packageName)?.size ?: -1

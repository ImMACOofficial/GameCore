package com.immaco.gamecore

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import org.json.JSONArray
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

data class ModuleInfo(
    val id: String, val name: String, val description: String,
    val file: String, val size: Long, val sha256: String, val versionCode: Long,
)

object Modules {
    const val TEST_ID = "com.immaco.gamecore.module.test"

    private fun open(url: String): HttpsURLConnection {
        val c = URL(url).openConnection() as HttpsURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        check(c.responseCode == 200) {
            "Download failed (HTTP ${c.responseCode}). The GitHub repository must be public."
        }
        return c
    }

    fun fetchList(): List<ModuleInfo> {
        val text = open(BuildConfig.RELEASE_BASE + "modules.json").inputStream.bufferedReader().use { it.readText() }
        val array = JSONArray(text)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            ModuleInfo(
                o.getString("id"), o.getString("name"), o.getString("description"),
                o.getString("file"), o.getLong("size"), o.getString("sha256"), o.getLong("versionCode"),
            )
        }
    }

    fun installed(context: Context, id: String): PackageInfo? = try {
        context.packageManager.getPackageInfo(id, 0)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    fun versionOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

    fun trusted(context: Context, id: String) =
        context.packageManager.checkSignatures(context.packageName, id) == PackageManager.SIGNATURE_MATCH

    @Suppress("DEPRECATION")
    private fun certificates(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val modern = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else null
        return (modern ?: info.signatures)?.map { it.toCharsString() }?.toSet() ?: emptySet()
    }

    /** Downloads, then refuses anything whose checksum, name, version or signing key is wrong. */
    fun download(context: Context, module: ModuleInfo): File {
        require(module.file.matches(Regex("[A-Za-z0-9._-]+\\.apk"))) { "Bad file name in module list" }
        val target = File(context.cacheDir, module.file)
        val digest = MessageDigest.getInstance("SHA-256")
        open(BuildConfig.RELEASE_BASE + module.file).inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(65536)
                var count = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    count += n
                    check(count <= module.size) { "Download is larger than listed" }
                    digest.update(buffer, 0, n)
                    output.write(buffer, 0, n)
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        check(hash.equals(module.sha256, ignoreCase = true)) { "Checksum does not match. Nothing was installed." }

        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_SIGNATURES or
            (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
        val apk = pm.getPackageArchiveInfo(target.path, flags)
        val own = certificates(pm.getPackageInfo(context.packageName, flags))
        check(apk != null && apk.packageName == module.id) { "Unexpected package. Nothing was installed." }
        check(own.isNotEmpty() && certificates(apk) == own) { "Signing key does not match. Nothing was installed." }
        installed(context, module.id)?.let { check(versionOf(apk) >= versionOf(it)) { "Downgrade blocked" } }
        return target
    }

    /** Android shows its own confirmation before anything is installed. */
    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("module", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val result = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
            session.commit(result.intentSender)
        }
        apk.delete()
    }

    fun uninstall(context: Context, id: String) {
        context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Tells a trusted module whether it may run, and returns its own answer. */
    fun setState(context: Context, id: String, enabled: Boolean): String {
        if (!trusted(context, id)) return "Not trusted: signed with a different key"
        return runCatching {
            val reply: Bundle? = context.contentResolver.call(
                Uri.parse("content://$id.control"), "setEnabled", enabled.toString(), null,
            )
            reply?.getString("status") ?: "No reply"
        }.getOrElse { "Could not reach module: ${it.message}" }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS ->
                Toast.makeText(context, "Module installed", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(
                context,
                "Not installed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}

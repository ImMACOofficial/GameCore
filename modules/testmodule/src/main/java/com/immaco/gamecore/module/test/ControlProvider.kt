package com.immaco.gamecore.module.test

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/** The only door into this module. Only GameCore, signed with the same key, gets through. */
class ControlProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = context!!
        val caller = callingPackage
        if (caller != "com.immaco.gamecore" ||
            context.packageManager.checkSignatures(caller, context.packageName) != PackageManager.SIGNATURE_MATCH
        ) {
            throw SecurityException("Caller not allowed")
        }
        require(method == "setEnabled") { "Unknown request" }
        val status = if (arg == "true") "running when asked, no background work" else "switched off"
        return Bundle().apply { putString("status", status) }
    }

    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

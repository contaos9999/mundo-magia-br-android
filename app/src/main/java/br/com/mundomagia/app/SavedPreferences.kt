package br.com.mundomagia.app

import android.content.SharedPreferences

/** Writes now and says whether it was stored. The library's shorter edit form hides a failed write, which a limit or a revocation cannot ignore. */
@android.annotation.SuppressLint("UseKtx")
internal inline fun SharedPreferences.saved(change: SharedPreferences.Editor.() -> Unit): Boolean {
    val editor = edit()
    editor.change()
    return editor.commit()
}

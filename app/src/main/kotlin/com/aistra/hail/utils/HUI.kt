package com.aistra.hail.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.getSystemService
import androidx.core.view.WindowInsetsCompat
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R

object HUI {
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * The types of edges that the UI will avoid by default,
     * including the status bar, navigation bar, and camera area.
     */
    val INSETS_TYPE_DEFAULT = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()

    fun showToast(text: CharSequence, isLengthLong: Boolean = false) {
        val show = {
            Toast.makeText(
                app.localizedContext(),
                text,
                if (isLengthLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
            ).show()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) show() else mainHandler.post(show)
    }

    fun showToast(resId: Int, isLengthLong: Boolean = false) =
        showToast(app.localizedContext().getString(resId), isLengthLong)

    fun showToast(resId: Int, text: CharSequence, isLengthLong: Boolean = false) =
        showToast(app.localizedContext().getString(resId, text), isLengthLong)

    fun startActivity(action: String = Intent.ACTION_VIEW, uri: String): Boolean = runCatching {
        app.startActivity(
            Intent(action, Uri.parse(uri)).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    fun openLink(url: String, notifyFailure: Boolean = true): Boolean {
        val opened = startActivity(uri = url)
        if (!opened && notifyFailure) {
            showToast(R.string.msg_open_link_failed, true)
        }
        return opened
    }

    fun copyText(text: String) = app.getSystemService<ClipboardManager>()
        ?.setPrimaryClip(ClipData.newPlainText(app.localizedContext().getString(R.string.app_name), text))

    fun pasteText(): String? = app.getSystemService<ClipboardManager>()?.primaryClip?.getItemAt(0)?.text?.toString()
}

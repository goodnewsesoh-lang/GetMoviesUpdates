package com.getmovies.updates

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.io.File
import kotlin.concurrent.thread

/** The Get Movies post maker, running fully offline inside the app. */
class PostMakerActivity : Activity() {
    private var web: WebView? = null
    private var chooser: ValueCallback<Array<Uri>>? = null
    private var pendingSave: Pair<String, String>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.apply(this)
        val page = Ui.column(this)
        val bar = Ui.row(this)
        bar.setPadding(dp(16), dp(10), dp(16), dp(8))
        bar.addView(Ui.circle(this, R.drawable.ic_back, "Back") { finish() })
        bar.addView(Ui.text(this, "Post Maker", 20f, bold = true), Ui.params(this, left = 14))
        page.addView(bar)
        val body = FrameLayout(this)
        page.addView(body, Ui.params(this, MATCH, 0, 1f))
        setContentView(page)

        val w = try {
            WebView(this)
        } catch (_: Exception) {
            Actions.toast(this, "This phone's web viewer isn't available.")
            finish()
            return
        }
        web = w
        w.setBackgroundColor(0xFF090D16.toInt())
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = true
        s.allowContentAccess = false
        s.allowFileAccessFromFileURLs = false
        s.allowUniversalAccessFromFileURLs = false
        s.setSupportZoom(false)
        s.builtInZoomControls = false
        s.textZoom = 100
        w.addJavascriptInterface(Bridge(), "GM")
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "file") return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, u))
                } catch (_: Exception) {
                }
                return true
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                v: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                chooser?.onReceiveValue(null)
                chooser = callback
                val intent = Intent(Intent.ACTION_GET_CONTENT)
                intent.addCategory(Intent.CATEGORY_OPENABLE)
                intent.type = "image/*"
                if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                return try {
                    startActivityForResult(Intent.createChooser(intent, "Choose a picture"), PICK)
                    true
                } catch (_: Exception) {
                    chooser = null
                    callback.onReceiveValue(null)
                    false
                }
            }
        }
        body.addView(w, FrameLayout.LayoutParams(MATCH, MATCH))
        w.loadUrl("file:///android_asset/post-maker.html")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK) return
        val callback = chooser ?: return
        chooser = null
        val uris = ArrayList<Uri>()
        if (resultCode == RESULT_OK && data != null) {
            data.data?.let { uris.add(it) }
            val clip: ClipData? = data.clipData
            if (clip != null) for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        }
        if (uris.isEmpty()) {
            callback.onReceiveValue(null)
            return
        }
        thread {
            val out = uris.distinct().mapNotNull { shrink(it) }
            runOnUiThread { callback.onReceiveValue(if (out.isEmpty()) null else out.toTypedArray()) }
        }
    }

    /** Big camera pictures can crash a 1 GB phone, so keep a smaller copy. */
    private fun shrink(uri: Uri): Uri? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return uri
            val mime = contentResolver.getType(uri) ?: ""
            val png = mime.contains("png")
            if (longest <= MAX_SIDE) {
                // Small enough in size on screen; still avoid huge files.
                val size = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
                if (size in 1..2_500_000L) return uri
            }
            var sample = 1
            while (longest / sample > MAX_SIDE * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return uri
            val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
            if (scale < 1f) {
                val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1), true)
                if (scaled !== bmp) bmp.recycle()
                bmp = scaled
            }
            val folder = File(cacheDir, "picked")
            folder.mkdirs()
            folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000L }
                ?.forEach { it.delete() }
            val file = File(folder, "p${System.nanoTime()}.${if (png) "png" else "jpg"}")
            file.outputStream().use {
                if (png) bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                else bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)
            }
            bmp.recycle()
            Uri.fromFile(file)
        } catch (_: Throwable) {
            uri
        }
    }

    /** What the page calls to save or share the finished picture. */
    inner class Bridge {
        @JavascriptInterface
        fun save(dataUrl: String, name: String) {
            runOnUiThread {
                if (Build.VERSION.SDK_INT < 29 &&
                    checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingSave = dataUrl to name
                    requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 7)
                    Actions.toast(this@PostMakerActivity, "Allow access to save the picture.")
                    return@runOnUiThread
                }
                saveNow(dataUrl)
            }
        }

        @JavascriptInterface
        fun share(dataUrl: String, name: String) {
            runOnUiThread { shareNow(dataUrl) }
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        val p = pendingSave
        pendingSave = null
        if (code == 7 && p != null && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) saveNow(p.first)
    }

    private fun decode(dataUrl: String): File {
        val comma = dataUrl.indexOf(',')
        val head = dataUrl.substring(0, comma)
        val ext = if (head.contains("jpeg")) "jpg" else "png"
        val folder = File(cacheDir, "share")
        folder.mkdirs()
        folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }
            ?.forEach { it.delete() }
        val file = File(folder, "%x.%s".format(System.nanoTime(), ext))
        file.writeBytes(Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT))
        return file
    }

    private fun saveNow(dataUrl: String) {
        Actions.toast(this, "Saving picture…")
        val c = applicationContext
        thread {
            val ok = try {
                Actions.write(c, decode(dataUrl))
                true
            } catch (_: Throwable) {
                false
            }
            runOnUiThread {
                Actions.toast(c, if (ok) "Picture saved in Pictures/Get Movies Updates" else "Couldn't save the picture.")
            }
        }
    }

    private fun shareNow(dataUrl: String) {
        thread {
            val uri = try {
                val f = decode(dataUrl)
                Uri.parse("content://com.getmovies.updates.share/${f.name}") to
                    (if (f.extension == "jpg") "image/jpeg" else "image/png")
            } catch (_: Throwable) {
                null
            }
            runOnUiThread {
                if (uri == null) {
                    Actions.toast(this, "Couldn't prepare the picture.")
                    return@runOnUiThread
                }
                val intent = Intent(Intent.ACTION_SEND)
                intent.type = uri.second
                intent.putExtra(Intent.EXTRA_STREAM, uri.first)
                intent.clipData = ClipData.newRawUri("Picture", uri.first)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val installed = listOf("com.whatsapp", "com.whatsapp.w4b").filter {
                    try {
                        packageManager.getPackageInfo(it, 0)
                        true
                    } catch (_: PackageManager.NameNotFoundException) {
                        false
                    }
                }
                try {
                    if (installed.size == 1) {
                        intent.setPackage(installed[0])
                        startActivity(intent)
                    } else {
                        startActivity(Intent.createChooser(intent, "Share picture"))
                    }
                } catch (_: Exception) {
                    Actions.toast(this, "Couldn't open the sharing app.")
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        finish()
    }

    override fun onDestroy() {
        chooser?.onReceiveValue(null)
        chooser = null
        web?.let {
            (it.parent as? android.view.ViewGroup)?.removeView(it)
            it.destroy()
        }
        web = null
        super.onDestroy()
    }

    companion object {
        private const val PICK = 41
        private const val MAX_SIDE = 2000
    }
}

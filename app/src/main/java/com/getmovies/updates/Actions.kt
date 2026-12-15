package com.getmovies.updates

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread

object Actions {
    private const val FOLDER = "Get Movies Updates"

    fun toast(c: Context, message: String) = Toast.makeText(c, message, Toast.LENGTH_LONG).show()

    /** The text ready to paste into WhatsApp. Stars make the title bold there. */
    fun compose(c: Context, item: Item, details: Tmdb.Details?, trailer: String, summary: String = ""): String {
        val out = StringBuilder("🎬 *${item.title.replace("*", "")}*")
        val body = summary.ifEmpty { item.summary }
        if (body.isNotEmpty()) out.append("\n\n").append(body)
        val facts = ArrayList<String>()
        if (item.releaseDate.isNotEmpty()) facts.add("📅 Release date: ${Ui.niceDate(item.releaseDate, "d MMMM yyyy")}")
        if (details != null) {
            if (details.genres.isNotEmpty()) facts.add("🎭 Genre: ${details.genres}")
            if (details.streaming.isNotEmpty()) facts.add("📺 Streaming on: ${details.streaming}")
        }
        if (facts.isNotEmpty()) out.append("\n\n").append(facts.joinToString("\n"))
        if (trailer.isNotEmpty()) out.append("\n\n▶️ Watch: ").append(trailer)
        if (Prefs.bool(c, "copy_source", true)) out.append("\n\nSource: ").append(item.source)
        if (Prefs.bool(c, "copy_link", false) && item.link != trailer) out.append("\n").append(item.link)
        return out.toString()
    }

    fun copy(c: Context, text: String, message: String = "Copied") {
        c.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Movie update", text))
        // Newer phones show their own "copied" notice.
        if (Build.VERSION.SDK_INT < 33 || message != "Copied") toast(c, message)
    }

    fun openLink(c: Context, url: String) {
        try {
            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast(c, "No app can open this link.")
        }
    }

    private fun extension(file: File) = when (Images.mime(file)) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> null
    }

    /** Opens WhatsApp with the picture and text. [anyApp] offers every app instead. */
    fun share(a: Activity, text: String, imageUrl: String, anyApp: Boolean = false) {
        if (imageUrl.isEmpty()) {
            send(a, text, null, "", anyApp)
            return
        }
        toast(a, "Preparing the picture…")
        thread {
            var uri: Uri? = null
            var type = ""
            try {
                val source = Images.file(imageUrl)
                val ext = extension(source)
                if (ext != null) {
                    val folder = File(a.cacheDir, "share")
                    folder.mkdirs()
                    folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }
                        ?.forEach { it.delete() }
                    val target = File(folder, "${source.name}.$ext")
                    source.copyTo(target, true)
                    uri = Uri.parse("content://com.getmovies.updates.share/${target.name}")
                    type = Images.mime(target) ?: "image/jpeg"
                }
            } catch (_: Exception) {
            }
            a.runOnUiThread { send(a, text, uri, type, anyApp) }
        }
    }

    private fun send(a: Activity, text: String, uri: Uri?, type: String, anyApp: Boolean) {
        // WhatsApp sometimes drops the caption, so keep a copy ready to paste.
        copy(a, text, if (uri == null) "Text copied too" else "Text copied too, paste it if the caption is empty")
        val intent = Intent(Intent.ACTION_SEND)
        intent.putExtra(Intent.EXTRA_TEXT, text)
        if (uri != null) {
            intent.type = type
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.clipData = ClipData.newRawUri("Picture", uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            intent.type = "text/plain"
        }
        val installed = listOf("com.whatsapp", "com.whatsapp.w4b").filter {
            try {
                a.packageManager.getPackageInfo(it, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
        try {
            if (!anyApp && installed.size == 1) {
                intent.setPackage(installed[0])
                a.startActivity(intent)
            } else {
                a.startActivity(Intent.createChooser(intent, "Share update"))
            }
        } catch (_: Exception) {
            toast(a, "Couldn't open the sharing app.")
        }
    }

    /** Saves the original picture into the phone's gallery. */
    fun savePicture(a: Activity, url: String) {
        if (Build.VERSION.SDK_INT < 29 &&
            a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            a.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 2)
            toast(a, "Allow access, then tap Picture again.")
            return
        }
        toast(a, "Saving picture…")
        val c = a.applicationContext
        thread {
            val saved = try {
                write(c, Images.file(url))
                true
            } catch (_: Exception) {
                false
            }
            a.runOnUiThread {
                toast(c, if (saved) "Picture saved in Pictures/$FOLDER" else "Couldn't save the picture.")
            }
        }
    }

    private fun write(c: Context, source: File) {
        val ext = extension(source) ?: throw IllegalStateException("Not a picture")
        val mime = Images.mime(source)
        val name = "GM_${System.currentTimeMillis()}.$ext"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues()
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name)
            values.put(MediaStore.Images.Media.MIME_TYPE, mime)
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            values.put(MediaStore.Images.Media.IS_PENDING, 1)
            val resolver = c.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("No space")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IllegalStateException("Can't write")
                out.use { o -> source.inputStream().use { it.copyTo(o) } }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)
            folder.mkdirs()
            val target = File(folder, name)
            source.copyTo(target, true)
            MediaScannerConnection.scanFile(c, arrayOf(target.path), null, null)
        }
    }
}

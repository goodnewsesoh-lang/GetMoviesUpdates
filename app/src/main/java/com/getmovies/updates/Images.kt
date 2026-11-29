package com.getmovies.updates

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors

/** A small picture loader that is gentle on phones with little memory. */
object Images {
    private lateinit var dir: File
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(3)
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    fun init(c: Context) {
        dir = File(c.cacheDir, "pictures")
        dir.mkdirs()
    }

    fun load(url: String, view: ImageView, width: Int) {
        val key = "$url@$width"
        view.tag = key
        if (url.isEmpty()) {
            view.setImageDrawable(null)
            return
        }
        val ready = memory.get(key)
        if (ready != null) {
            view.setImageBitmap(ready)
            return
        }
        view.setImageDrawable(null)
        pool.execute {
            // Skip rows that scrolled away before their turn came.
            if (view.tag != key) return@execute
            try {
                val file = file(url)
                val bitmap = decode(file, width) ?: return@execute
                memory.put(key, bitmap)
                main.post { if (view.tag == key) view.setImageBitmap(bitmap) }
            } catch (_: Exception) {
            } catch (_: OutOfMemoryError) {
                memory.evictAll()
            }
        }
    }

    /** The picture saved on the phone, downloading it first if needed. Not for the main thread. */
    fun file(url: String): File {
        dir.mkdirs()
        val target = File(dir, Refresher.id(url))
        if (target.length() > 0) return target
        val bytes = Net.get(url.replaceFirst("http://", "https://"), maxBytes = 12_000_000).body
        val tmp = File.createTempFile("load", null, dir)
        tmp.writeBytes(bytes)
        tmp.renameTo(target)
        return target
    }

    fun mime(file: File): String? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, o)
        return o.outMimeType
    }

    private fun decode(file: File, width: Int): Bitmap? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, o)
        if (o.outWidth <= 0) {
            file.delete()
            return null
        }
        var sample = 1
        while (o.outWidth / (sample * 2) >= width) sample *= 2
        val read = BitmapFactory.Options()
        read.inSampleSize = sample
        read.inPreferredConfig = Bitmap.Config.RGB_565
        return BitmapFactory.decodeFile(file.path, read)
    }

    fun trimDisk(limit: Long = 50_000_000L) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for (f in files) {
            total += f.length()
            if (total > limit) f.delete()
        }
    }
}

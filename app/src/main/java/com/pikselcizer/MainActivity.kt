package com.pikselcizer

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {
    private lateinit var listBox: LinearLayout
    private lateinit var status: TextView

    private fun imagesDir(): File = File(filesDir, "images").apply { mkdirs() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 40)
        }
        sv.addView(col)
        setContentView(sv)

        col.addView(TextView(this).apply { text = "Piksel Çizer"; textSize = 26f })
        status = TextView(this).apply { textSize = 16f; setPadding(0, 16, 0, 16) }
        col.addView(status)
        col.addView(btn("1) Resim Yükle (16x16 / 32x32)") { pick() })
        col.addView(btn("2) Erişilebilirlik Ayarlarını Aç") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(btn("3) Yüzen Simgeyi Göster") {
            val s = DrawService.instance
            if (s == null) toast("Önce 2. butondan servisi aç")
            else { s.showBubble(); toast("Simge ekranda. Oyuna geç.") }
        })
        col.addView(TextView(this).apply { text = "\nYüklü resimler:"; textSize = 16f })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun btn(t: String, f: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { f() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun refresh() {
        status.text = if (DrawService.instance != null) "Servis: AÇIK ✔"
        else "Servis: KAPALI ✖  (2. butonla aç)"
        listBox.removeAllViews()
        val files = imagesDir().listFiles()?.sortedBy { it.name } ?: emptyList()
        if (files.isEmpty()) listBox.addView(TextView(this).apply { text = "Henüz resim yok." })
        for (f in files) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(TextView(this).apply {
                text = "${f.name}  (${o.outWidth}x${o.outHeight})"
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(btn("Sil") { f.delete(); refresh() })
            listBox.addView(row)
        }
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        data.clipData?.let { c -> for (k in 0 until c.itemCount) uris.add(c.getItemAt(k).uri) }
        data.data?.let { uris.add(it) }
        for (u in uris) {
            try {
                var name = "resim.png"
                contentResolver.query(u, null, null, null, null)?.use {
                    if (it.moveToFirst()) {
                        val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) name = it.getString(idx)
                    }
                }
                name = name.replace("/", "_")
                var out = File(imagesDir(), name)
                if (out.exists()) out = File(imagesDir(), "${System.currentTimeMillis()}_$name")
                contentResolver.openInputStream(u)?.use { inp ->
                    out.outputStream().use { inp.copyTo(it) }
                }
            } catch (e: Exception) {
                toast("Yüklenemedi: ${e.message}")
            }
        }
        refresh()
    }
}

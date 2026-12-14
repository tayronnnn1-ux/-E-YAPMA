package com.pikselcizer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.math.abs

class DrawService : AccessibilityService() {

    companion object {
        var instance: DrawService? = null
    }

    private class Op(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val len: Int, val palette: Boolean
    )

    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var bubble: TextView? = null
    private var panel: ScrollView? = null
    private var capture: View? = null
    private var drawing = false
    private var retries = 0
    private var selected: File? = null
    private var bmp: Bitmap? = null
    private val prefs by lazy { getSharedPreferences("pc", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun hex(c: Int) = String.format("#%06X", c)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showBubble()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        drawing = false
        closePanel()
        removeCapture()
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null
        instance = null
        super.onDestroy()
    }

    // ---------- Yüzen simge ----------
    fun showBubble() {
        if (bubble != null) return
        val tv = TextView(this).apply {
            text = "✏"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xCC3F51B5.toInt())
            }
        }
        val lp = LP(
            dp(52), dp(52), LP.TYPE_ACCESSIBILITY_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8); y = dp(100)
        }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        lp.x = ox + dx.toInt(); lp.y = oy + dy.toInt()
                        wm.updateViewLayout(tv, lp)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onBubbleClick()
            }
            true
        }
        wm.addView(tv, lp)
        bubble = tv
    }

    private fun onBubbleClick() {
        if (drawing) {
            drawing = false
            bubble?.text = "✏"
            toast("Durduruldu")
        } else if (panel != null) closePanel() else openPanel()
    }

    // ---------- Yatay panel ----------
    private fun openPanel() {
        closePanel()
        val dm = resources.displayMetrics
        val sv = ScrollView(this).apply { setBackgroundColor(0xEE1E1E2E.toInt()) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        sv.addView(col)
        val lp = LP(
            (dm.widthPixels * 0.85).toInt(), (dm.heightPixels * 0.5).toInt(),
            LP.TYPE_ACCESSIBILITY_OVERLAY, LP.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        wm.addView(sv, lp)
        panel = sv
        buildPanel(col)
    }

    private fun closePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
    }

    private fun refreshPanel() {
        val col = panel?.getChildAt(0) as? LinearLayout ?: return
        col.removeAllViews()
        buildPanel(col)
    }

    private fun label(t: String, size: Float = 14f) = TextView(this).apply {
        text = t; textSize = size; setTextColor(Color.WHITE)
    }

    private fun btn(t: String, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { f() }
    }

    private fun buildPanel(col: LinearLayout) {
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(label("Piksel Çizer", 18f).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(btn("✕") { closePanel() })
        col.addView(head)

        val files = File(filesDir, "images").listFiles()?.sortedBy { it.name } ?: emptyList()
        if (files.isEmpty()) {
            col.addView(label("Resim yok. Uygulamayı açıp resim yükle."))
            return
        }
        col.addView(label("Resim seç:"))
        val hs = HorizontalScrollView(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hs.addView(row)
        for (f in files) {
            val b = BitmapFactory.decodeFile(f.path) ?: continue
            val thumb = Bitmap.createScaledBitmap(b, dp(56), dp(56), false)
            row.addView(ImageView(this).apply {
                setImageBitmap(thumb)
                setPadding(dp(3), dp(3), dp(3), dp(3))
                setBackgroundColor(if (f == selected) 0xFF4CAF50.toInt() else 0xFF444444.toInt())
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
                setOnClickListener { selected = f; bmp = b; refreshPanel() }
            })
        }
        col.addView(hs)

        val b = bmp
        if (selected == null || b == null) return
        val counts = colorCounts(b)
        col.addView(label("${selected!!.name}  •  ${b.width}x${b.height}  •  ${counts.size} renk"))

        val hasArea = prefs.getString("area_${b.width}", null) != null
        val setCount = counts.keys.count { prefs.getString("col_${hex(it)}", null) != null }
        col.addView(label(
            "Alan: ${if (hasArea) "✓ ayarlı" else "✗ ayarlanmadı"}   •   Renkler: $setCount/${counts.size} ayarlı",
            15f
        ).apply { setTextColor(if (hasArea && setCount > 0) 0xFF8BC34A.toInt() else 0xFFFFC107.toInt()) })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(btn(if (hasArea) "Alan Ayarla ✓" else "1) Alan Ayarla") { calibrateArea(b.width) })
        actions.addView(btn("2) Renkleri Sırayla Ayarla") { calibrateColors(counts.keys.toList(), 0) })
        actions.addView(btn("3) Başla ▶") { start() })
        actions.addView(btn("Sıfırla") {
            prefs.edit().clear().apply(); refreshPanel(); toast("Ayarlar silindi")
        })
        col.addView(actions)

        col.addView(label("Renge dokun, sonra oyundaki paletten o rengin yerine dokun:"))
        val hs2 = HorizontalScrollView(this)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hs2.addView(row2)
        for (c in counts.keys) {
            val done = prefs.getString("col_${hex(c)}", null) != null
            val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            row2.addView(Button(this).apply {
                text = hex(c) + if (done) "\n✓" else ""
                isAllCaps = false
                textSize = 11f
                setTextColor(if (lum > 140) Color.BLACK else Color.WHITE)
                setBackgroundColor(0xFF000000.toInt() or c)
                layoutParams = LinearLayout.LayoutParams(dp(84), dp(56)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
                setOnClickListener {
                    askPoint("${hex(c)} rengine oyundaki PALETTEN dokun") { x, y ->
                        prefs.edit().putString("col_${hex(c)}", "$x,$y").apply()
                        openPanel()
                    }
                }
            })
        }
        col.addView(hs2)
    }

    // ---------- Resim analizi ----------
    private fun px(b: Bitmap, x: Int, y: Int): Int {
        val p = b.getPixel(x, y)
        return if (Color.alpha(p) < 128) -1 else (p and 0xFFFFFF)
    }

    private fun colorCounts(b: Bitmap): LinkedHashMap<Int, Int> {
        val m = LinkedHashMap<Int, Int>()
        for (y in 0 until b.height) for (x in 0 until b.width) {
            val c = px(b, x, y)
            if (c >= 0) m[c] = (m[c] ?: 0) + 1
        }
        return m
    }

    // ---------- Dokunma noktası alma ----------
    private fun removeCapture() {
        capture?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        capture = null
    }

    private fun askPoint(hint: String, cb: (Float, Float) -> Unit) {
        closePanel()
        removeCapture()
        val fl = FrameLayout(this).apply { setBackgroundColor(0x22000000) }
        fl.addView(TextView(this).apply {
            text = hint
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xDD000000.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ))
        fl.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                val x = e.rawX; val y = e.rawY
                removeCapture()
                cb(x, y)
            }
            true
        }
        val lp = LP(
            LP.MATCH_PARENT, LP.MATCH_PARENT, LP.TYPE_ACCESSIBILITY_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
        )
        wm.addView(fl, lp)
        capture = fl
    }

    private fun calibrateColors(list: List<Int>, i: Int) {
        if (i >= list.size) { openPanel(); return }
        val c = list[i]
        askPoint("Renk ${i + 1}/${list.size}: ${hex(c)} rengine oyundaki PALETTEN dokun") { x, y ->
            prefs.edit().putString("col_${hex(c)}", "$x,$y").apply()
            calibrateColors(list, i + 1)
        }
    }

    private fun calibrateArea(size: Int) {
        askPoint("Çizim alanının SOL ÜST köşesine dokun") { x1, y1 ->
            askPoint("Şimdi çizim alanının SAĞ ALT köşesine dokun") { x2, y2 ->
                prefs.edit().putString("area_$size", "$x1,$y1,$x2,$y2").apply()
                openPanel()
            }
        }
    }

    // ---------- Çizim ----------
    private fun start() {
        val b = bmp ?: return
        val area = prefs.getString("area_${b.width}", null)?.split(",")?.map { it.toFloat() }
        if (area == null) { toast("Önce 'Alan Ayarla' yap"); return }
        val ready = colorCounts(b).keys.count { prefs.getString("col_${hex(it)}", null) != null }
        if (ready == 0) { toast("Önce renklerin konumunu ayarla (2. düğme)"); return }
        closePanel()
        drawing = true
        retries = 0
        bubble?.text = "■"
        toast("3 sn sonra başlıyor. Durdurmak için ■ simgesine bas")
        handler.postDelayed({
            if (drawing) runOps(buildOps(b, area), 0)
        }, 3000)
    }

    private fun buildOps(b: Bitmap, a: List<Float>): List<Op> {
        val x1 = a[0]; val y1 = a[1]
        val cw = (a[2] - a[0]) / b.width
        val ch = (a[3] - a[1]) / b.height
        val ops = ArrayList<Op>()
        for (c in colorCounts(b).keys) {
            val pos = prefs.getString("col_${hex(c)}", null)?.split(",")?.map { it.toFloat() } ?: continue
            ops.add(Op(pos[0], pos[1], pos[0], pos[1], 1, true))
            for (y in 0 until b.height) {
                var x = 0
                while (x < b.width) {
                    if (px(b, x, y) == c) {
                        var e = x
                        while (e + 1 < b.width && px(b, e + 1, y) == c) e++
                        val py = y1 + (y + 0.5f) * ch
                        ops.add(Op(x1 + (x + 0.5f) * cw, py, x1 + (e + 0.5f) * cw, py, e - x + 1, false))
                        x = e + 1
                    } else x++
                }
            }
        }
        return ops
    }

    private fun runOps(ops: List<Op>, from: Int) {
        if (!drawing) return
        if (from >= ops.size) { finish("Çizim bitti ✔"); return }
        val g = GestureDescription.Builder()
        var t = 0L
        var n = 0
        var j = from
        while (j < ops.size && n < 8) {
            val op = ops[j]
            val p = Path()
            p.moveTo(op.x1, op.y1)
            val tap = op.palette || op.len == 1
            if (!tap) p.lineTo(op.x2, op.y2)
            val dur = if (op.palette) 60L else if (tap) 40L else 60L + 8L * op.len
            g.addStroke(GestureDescription.StrokeDescription(p, t, dur))
            t += dur + 40L + (if (op.palette) 200L else 0L)
            n++; j++
        }
        val next = j
        val ok = dispatchGesture(g.build(), object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) {
                retries = 0
                handler.postDelayed({ runOps(ops, next) }, 60)
            }
            override fun onCancelled(d: GestureDescription?) {
                if (++retries > 3) finish("Çizim kesildi")
                else handler.postDelayed({ runOps(ops, from) }, 300)
            }
        }, null)
        if (!ok) finish("Dokunma gönderilemedi")
    }

    private fun finish(msg: String) {
        drawing = false
        bubble?.text = "✏"
        toast(msg)
    }
}

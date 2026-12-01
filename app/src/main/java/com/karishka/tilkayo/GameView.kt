package com.karishka.tilkayo

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class GameView(context: Context) : View(context) {

    private enum class State { MENU, HOWTO, PLAY, PAUSE, OVER }
    private enum class BtnStyle { PRIMARY, SECONDARY, WARN }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }

    private var W = 1f
    private var H = 1f
    private var scale = 1f
    private var state = State.MENU

    private var bgShader: LinearGradient? = null
    private var glowShader: RadialGradient? = null

    private var t = 0f
    private var animTime = 0f
    private var jumps = 0
    private var spawnTimer = 0f
    private var spawnInterval = 2.4f
    private var shake = 0f
    private var flash = 0f
    private var muted = false
    private var best = 0f

    private val cats = ArrayList<Cat>()
    private val particles = ArrayList<Particle>()

    private var fx0 = 0f
    private var fy0 = 0f
    private var fx1 = 0f
    private var fy1 = 0f

    private var px = 0f
    private var py = 0f
    private var pz = 0f
    private var pFromX = 0f
    private var pFromY = 0f
    private var pToX = 0f
    private var pToY = 0f
    private var pJumping = false
    private var pJT = 0f
    private var pDur = 0.46f
    private var pRecovery = 0f
    private var pCooldown = 0f
    private var pFace = 1
    private var pSquash = 0f

    private var bmpA: Bitmap? = null
    private var bmpB: Bitmap? = null

    private val prefs = context.getSharedPreferences("tik", Context.MODE_PRIVATE)
    private val sound = SoundFx(context.applicationContext)

    private var lastNano = 0L

    init {
        isFocusable = true
        bmpA = loadAsset("tilkayo_a.png")
        bmpB = loadAsset("tilkayo_b.png")
        best = prefs.getFloat("best", 0f)
        muted = prefs.getBoolean("muted", false)
        sound.muted = muted
    }

    private fun loadAsset(name: String): Bitmap? = try {
        context.assets.open(name).use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        W = w.toFloat()
        H = h.toFloat()
        scale = (min(W, H) / 720f).coerceIn(0.75f, 1.7f)
        val padX = max(24f * scale, W * 0.06f)
        fx0 = padX
        fx1 = W - padX
        fy0 = H * 0.33f
        fy1 = H * 0.90f
        bgShader = LinearGradient(
            0f, 0f, 0f, H,
            intArrayOf(0xFF0A2016.toInt(), 0xFF0B2418.toInt(), 0xFF061009.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        val gy = (fy0 + fy1) / 2f
        glowShader = RadialGradient(
            W / 2f, gy, max(W, H) * 0.62f,
            intArrayOf(Color.argb(50, 30, 70, 45), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastNano = 0L
        sound.startMusic()
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        sound.release()
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        if (lastNano == 0L) lastNano = now
        var dt = (now - lastNano) / 1_000_000_000f
        lastNano = now
        dt = dt.coerceIn(0f, 0.05f)

        update(dt)
        drawBackground(c)

        if (state == State.PLAY || state == State.PAUSE || state == State.OVER) {
            c.save()
            if (shake > 0f) {
                c.translate(rand(-shake * 8f, shake * 8f), rand(-shake * 8f, shake * 8f))
            }
            drawWorld(c)
            c.restore()
        }

        when (state) {
            State.MENU -> drawMenu(c)
            State.HOWTO -> drawHowTo(c)
            State.PLAY -> drawHud(c)
            State.PAUSE -> { drawHud(c); drawPause(c) }
            State.OVER -> drawOver(c)
        }

        if (flash > 0f) {
            fill.shader = null
            fill.color = Color.argb((flash * 128f).toInt().coerceIn(0, 255), 255, 84, 112)
            c.drawRect(0f, 0f, W, H, fill)
        }

        postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        animTime += dt
        if (state == State.PLAY) {
            t += dt
            updatePlayer(dt)
            updateCats(dt)
            updateSpawn(dt)
            checkCollisions()
        }
        updateParticles(dt)
        shake = max(0f, shake - dt * 3f)
        flash = max(0f, flash - dt * 2.5f)
    }

    private fun updatePlayer(dt: Float) {
        if (pCooldown > 0f) pCooldown -= dt
        if (pRecovery > 0f) pRecovery -= dt
        pSquash = max(0f, pSquash - dt * 4f)

        if (pJumping) {
            pJT += dt
            val prog = (pJT / pDur).coerceIn(0f, 1f)
            val e = easeInOut(prog)
            px = pFromX + (pToX - pFromX) * e
            py = pFromY + (pToY - pFromY) * e
            pz = sin(prog * PI_F) * (70f * scale)
            if (prog >= 1f) {
                pJumping = false
                pz = 0f
                pSquash = 1f
                pRecovery = 0.10f
                sound.land()
                spawnParticles(px, py, false)
            }
        } else {
            pz = 0f
        }
    }

    private fun updateCats(dt: Float) {
        for (cat in cats) {
            val dx = px - cat.x
            val dy = py - cat.y
            val d = hypot(dx, dy).coerceAtLeast(1f)
            cat.face = if (dx >= 0f) 1 else -1
            val sp = cat.speed * if (d < 60f * scale) 0.6f else 1f
            cat.x += dx / d * sp * dt
            cat.y += dy / d * sp * dt

            cat.hopT += dt
            if (cat.hopT >= cat.hopDur) {
                cat.hopT = 0f
                cat.hopDur = rand(0.35f, 0.65f)
            }
            val ht = cat.hopT / cat.hopDur
            cat.z = if (ht < 0.7f) sin((ht / 0.7f) * PI_F) * (26f * scale) else 0f
        }
    }

    private fun updateSpawn(dt: Float) {
        spawnInterval = (2.4f - t * 0.045f).coerceIn(0.75f, 2.4f)
        spawnTimer += dt
        if (spawnTimer >= spawnInterval) {
            spawnTimer = 0f
            if (cats.size < 16) spawnCat()
        }
    }

    private fun checkCollisions() {
        if (pJumping && pz > 18f * scale) return
        val catchR = 26f * scale * 0.9f
        for (cat in cats) {
            if (cat.z > 16f * scale) continue
            if (hypot(cat.x - px, cat.y - py) < catchR) {
                gameOver()
                return
            }
        }
    }

    private val PI_F = Math.PI.toFloat()

    private fun rand(a: Float, b: Float): Float = a + Math.random().toFloat() * (b - a)

    private fun easeInOut(x: Float): Float =
        if (x < 0.5f) 2f * x * x
        else 1f - Math.pow((-2f * x + 2f).toDouble(), 2.0).toFloat() / 2f

    private fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun spawnCat() {
        val edge = (Math.random() * 4).toInt().coerceIn(0, 3)
        val m = 40f * scale
        var x: Float
        var y: Float
        when (edge) {
            0 -> { x = rand(fx0, fx1); y = fy0 - m }
            1 -> { x = fx1 + m; y = rand(fy0, fy1) }
            2 -> { x = rand(fx0, fx1); y = fy1 + m }
            else -> { x = fx0 - m; y = rand(fy0, fy1) }
        }
        val cat = Cat()
        cat.x = x
        cat.y = y
        cat.speed = rand(55f, 85f) * scale
        cat.size = rand(0.5f, 0.72f)
        cat.bmp = if (Math.random() < 0.5) bmpA else bmpB
        cat.hopT = rand(0f, 0.4f)
        cat.hopDur = rand(0.35f, 0.65f)
        cats.add(cat)
        sound.meow()
    }

    private fun spawnParticles(x: Float, y: Float, danger: Boolean) {
        val n = if (danger) 18 else 8
        repeat(n) {
            val a = rand(0f, 2f * PI_F)
            val sp = rand(40f, 190f) * scale
            val p = Particle()
            p.x = x
            p.y = y
            p.vx = cos(a) * sp
            p.vy = sin(a) * sp * 0.6f - rand(20f, 80f)
            p.life = rand(0.3f, 0.7f)
            p.t = 0f
            p.color = if (danger) 0xFFFF5470.toInt() else 0xFF7BFFB0.toInt()
            p.size = rand(2f, 5f) * scale
            particles.add(p)
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.t += dt
            if (p.t >= p.life) {
                it.remove()
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += 260f * dt
            p.vx *= 0.98f
        }
    }

    private fun resetPlayer() {
        px = (fx0 + fx1) / 2f
        py = fy0 + (fy1 - fy0) * 0.72f
        pFromX = px
        pFromY = py
        pToX = px
        pToY = py
        pJumping = false
        pJT = 0f
        pz = 0f
        pRecovery = 0f
        pCooldown = 0f
        pSquash = 0f
        pFace = 1
    }

    private fun tryJumpTo(tx0: Float, ty0: Float) {
        if (state != State.PLAY) return
        if (pJumping || pRecovery > 0f || pCooldown > 0f) return
        val tx = tx0.coerceIn(fx0, fx1)
        val ty = ty0.coerceIn(fy0, fy1)
        pFromX = px
        pFromY = py
        pToX = tx
        pToY = ty
        pFace = if (tx >= px) 1 else -1
        pJumping = true
        pJT = 0f
        val d = hypot(tx - px, ty - py)
        pDur = (0.30f + d / 1800f).coerceIn(0.30f, 0.55f)
        jumps++
        sound.jump()
        spawnParticles(px, py, false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            onTap(event.x, event.y)
        }
        return true
    }

    private fun onTap(x: Float, y: Float) {
        when (state) {
            State.MENU -> {
                val l = menuLayout()
                if (l.play.contains(x, y)) startGame()
                else if (l.how.contains(x, y)) state = State.HOWTO
                else if (l.exit.contains(x, y)) exitApp()
                else if (l.mute.contains(x, y)) toggleMute()
            }
            State.HOWTO -> {
                if (howtoLayout().back.contains(x, y)) state = State.MENU
            }
            State.PLAY -> {
                val hb = hudButtons()
                if (hb.pause.contains(x, y)) { pauseGame(); return }
                if (hb.mute.contains(x, y)) { toggleMute(); return }
                tryJumpTo(x, y)
            }
            State.PAUSE -> {
                val l = panelLayout(300f * scale)
                if (l.b1.contains(x, y)) resumeGame()
                else if (l.b2.contains(x, y)) goMenu()
            }
            State.OVER -> {
                val l = panelLayout(440f * scale)
                if (l.b1.contains(x, y)) startGame()
                else if (l.b2.contains(x, y)) goMenu()
            }
        }
    }

    private fun menuLayout(): MenuLayout {
        val cx = W / 2f
        val bw = min(W * 0.82f, 360f * scale)
        val bh = 62f * scale
        val gap = 16f * scale
        val catH = 128f * scale
        val catsCY = H * 0.17f
        val titleCY = catsCY + catH * 0.5f + 74f * scale
        val subY = titleCY + 52f * scale
        val bestY = subY + 40f * scale
        val playTop = bestY + 46f * scale
        val play = RectF(cx - bw / 2, playTop, cx + bw / 2, playTop + bh)
        val how = RectF(cx - bw / 2, playTop + bh + gap, cx + bw / 2, playTop + 2 * bh + gap)
        val exit = RectF(cx - bw / 2, playTop + 2 * (bh + gap), cx + bw / 2, playTop + 2 * (bh + gap) + bh)
        val sz = 44f * scale
        val mute = RectF(W - 16f * scale - sz, 16f * scale, W - 16f * scale, 16f * scale + sz)
        return MenuLayout(play, how, exit, mute, catsCY, catH, titleCY, subY, bestY)
    }

    private fun panelLayout(cardH: Float): PanelLayout {
        val cardW = min(W * 0.86f, 420f * scale)
        val cx = W / 2f
        val cy = H / 2f
        val card = RectF(cx - cardW / 2, cy - cardH / 2, cx + cardW / 2, cy + cardH / 2)
        val bw = cardW * 0.74f
        val bh = 58f * scale
        val gap = 14f * scale
        val b2 = RectF(cx - bw / 2, card.bottom - 24f * scale - bh, cx + bw / 2, card.bottom - 24f * scale)
        val b1 = RectF(cx - bw / 2, b2.top - gap - bh, cx + bw / 2, b2.top - gap)
        return PanelLayout(card, b1, b2)
    }

    private fun howtoLayout(): HowLayout {
        val cardW = min(W * 0.90f, 470f * scale)
        val cardH = min(H * 0.84f, 620f * scale)
        val cx = W / 2f
        val cy = H / 2f
        val card = RectF(cx - cardW / 2, cy - cardH / 2, cx + cardW / 2, cy + cardH / 2)
        val bw = cardW * 0.62f
        val bh = 56f * scale
        val back = RectF(cx - bw / 2, card.bottom - 24f * scale - bh, cx + bw / 2, card.bottom - 24f * scale)
        return HowLayout(card, back)
    }

    private fun hudButtons(): HudButtons {
        val pad = 14f * scale
        val sz = 46f * scale
        val gap = 8f * scale
        val pause = RectF(W - pad - sz, pad, W - pad, pad + sz)
        val mute = RectF(W - pad - sz * 2 - gap, pad, W - pad - sz - gap, pad + sz)
        return HudButtons(mute, pause)
    }

    private fun drawBackground(c: Canvas) {
        fill.color = Color.WHITE
        fill.shader = bgShader
        c.drawRect(0f, 0f, W, H, fill)
        fill.shader = glowShader
        c.drawRect(0f, 0f, W, H, fill)
        fill.shader = null

        fill.color = 0xBF061A10.toInt()
        for (i in 0 until 7) {
            val x = (i / 7f) * W + sin(animTime * 0.3f + i) * 14f * scale
            val r = (70f + (i % 3) * 44f) * scale
            c.drawCircle(x, -20f * scale, r, fill)
        }

        for (i in 0 until 26) {
            val seed = i * 97.13f
            val rawX = (sin(seed) * 0.5f + 0.5f) * W + sin(animTime * 0.5f + i) * 22f * scale
            val fx = ((rawX % W) + W) % W
            val fy = (cos(seed * 1.7f) * 0.5f + 0.5f) * (H * 0.8f) + sin(animTime * 0.7f + i * 2f) * 16f * scale
            val a = 0.15f + 0.25f * (0.5f + 0.5f * sin(animTime * 1.5f + i))
            fill.color = Color.argb((a * 255).toInt().coerceIn(0, 255), 150, 255, 190)
            c.drawCircle(fx, fy, 1.8f * scale, fill)
        }
    }

    private fun drawShadow(c: Canvas, x: Float, y: Float, rx: Float, alpha: Float) {
        fill.shader = null
        fill.color = Color.argb((alpha * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
        c.drawOval(RectF(x - rx, y - rx * 0.42f, x + rx, y + rx * 0.42f), fill)
    }

    private fun drawSprite(c: Canvas, bmp: Bitmap, cx: Float, cy: Float, targetH: Float, flip: Boolean) {
        val w = targetH * bmp.width / bmp.height.toFloat()
        c.save()
        c.translate(cx, cy)
        if (flip) c.scale(-1f, 1f)
        c.drawBitmap(bmp, null, RectF(-w / 2f, -targetH / 2f, w / 2f, targetH / 2f), fill)
        c.restore()
    }

    private fun drawCat(c: Canvas, cat: Cat) {
        val baseR = 26f * scale
        val r = baseR * (cat.size / 0.6f)
        val hop = cat.z
        val gy = cat.y
        val dy = gy - hop
        val shR = r * (1f - (hop / (60f * scale)).coerceIn(0f, 0.5f))
        drawShadow(c, cat.x, gy + r * 0.15f, shR * 0.9f, 0.35f - (hop / (120f * scale)).coerceIn(0f, 0.2f))

        val bmp = cat.bmp
        if (bmp == null) {
            fill.color = 0xFFC8A06A.toInt()
            c.drawCircle(cat.x, dy, r * 0.7f, fill)
            return
        }
        val w = r * 2.4f
        val h = w * bmp.height / bmp.width.toFloat()
        val rot = sin((cat.hopT / cat.hopDur) * PI_F) * 0.12f * cat.face
        c.save()
        c.translate(cat.x, dy)
        c.rotate(Math.toDegrees(rot.toDouble()).toFloat())
        c.scale(cat.face.toFloat(), 1f)
        c.drawBitmap(bmp, null, RectF(-w / 2f, -h * 0.62f, w / 2f, -h * 0.62f + h), fill)
        c.restore()
    }

    private fun drawPlayer(c: Canvas) {
        val r = 20f * scale
        val hop = pz
        val dy = py - hop
        val prog = if (pDur > 0f) (pJT / pDur).coerceIn(0f, 1f) else 0f
        val jumpArc = if (pJumping) sin(prog * PI_F) else 0f
        val sx = 1f + 0.18f * jumpArc - pSquash * 0.16f
        val sy = 1f + 0.22f * pSquash - 0.10f * jumpArc
        val shR = r * (1f + 0.15f * pSquash) * (1f - (hop / (120f * scale)).coerceIn(0f, 0.45f))
        drawShadow(c, px, py + r * 0.15f, shR, 0.4f - (hop / (200f * scale)).coerceIn(0f, 0.22f))

        c.save()
        c.translate(px, dy)
        c.scale(sx * pFace, sy)

        val bodyGrad = LinearGradient(
            0f, -r * 1.2f, 0f, r * 0.3f,
            0xFFD8FAFF.toInt(), 0xFF4FB7FF.toInt(), Shader.TileMode.CLAMP
        )
        fill.shader = bodyGrad
        c.drawRoundRect(-r * 0.8f, -r * 1.0f, r * 0.8f, r * 0.55f, r * 0.6f, r * 0.6f, fill)
        fill.shader = null
        stroke.color = 0x8C0A283C.toInt()
        stroke.strokeWidth = max(2f, r * 0.12f)
        c.drawRoundRect(-r * 0.8f, -r * 1.0f, r * 0.8f, r * 0.55f, r * 0.6f, r * 0.6f, stroke)

        val earPath = Path()
        for (ex in floatArrayOf(-0.5f, 0.5f)) {
            earPath.reset()
            earPath.moveTo(ex * r - r * 0.28f, -r * 0.9f)
            earPath.lineTo(ex * r + r * 0.02f, -r * 1.5f)
            earPath.lineTo(ex * r + r * 0.28f, -r * 0.85f)
            earPath.close()
            fill.color = 0xFF4FB7FF.toInt()
            c.drawPath(earPath, fill)
            c.drawPath(earPath, stroke)
        }

        fill.color = 0xFF0A2233.toInt()
        for (ex in floatArrayOf(-0.34f, 0.34f)) {
            c.drawOval(RectF(ex * r - r * 0.13f, -r * 0.61f, ex * r + r * 0.13f, -r * 0.23f), fill)
        }
        fill.color = 0xE6FFFFFF.toInt()
        for (ex in floatArrayOf(-0.30f, 0.38f)) {
            c.drawCircle(ex * r, -r * 0.50f, r * 0.05f, fill)
        }
        fill.color = Color.argb(90, 255, 120, 150)
        for (ex in floatArrayOf(-0.55f, 0.55f)) {
            c.drawOval(RectF(ex * r - r * 0.16f, -r * 0.28f, ex * r + r * 0.16f, -r * 0.08f), fill)
        }
        fill.color = 0xFFFF5470.toInt()
        c.drawRoundRect(-r * 0.7f, -r * 0.05f, r * 0.7f, r * 0.29f, r * 0.16f, r * 0.16f, fill)
        val scarf = Path()
        scarf.moveTo(-r * 0.2f, r * 0.1f)
        scarf.lineTo(-r * 0.5f, r * 0.7f)
        scarf.lineTo(-r * 0.15f, r * 0.6f)
        scarf.close()
        c.drawPath(scarf, fill)

        c.restore()
    }

    private fun drawParticles(c: Canvas) {
        fill.shader = null
        for (p in particles) {
            val a = 1f - p.t / p.life
            fill.color = Color.argb((a * 255f).toInt().coerceIn(0, 255), Color.red(p.color), Color.green(p.color), Color.blue(p.color))
            c.drawCircle(p.x, p.y, p.size * (0.6f + a * 0.6f), fill)
        }
    }

    private fun drawWorld(c: Canvas) {
        val order = cats.sortedBy { it.y }
        var playerDrawn = false
        for (cat in order) {
            if (!playerDrawn && cat.y > py) {
                drawPlayer(c)
                playerDrawn = true
            }
            drawCat(c, cat)
        }
        if (!playerDrawn) drawPlayer(c)
        drawParticles(c)
    }

    private fun drawMenu(c: Canvas) {
        val l = menuLayout()
        val slot = min(W * 0.28f, 140f * scale)
        for (i in 0 until 3) {
            val cx = W / 2f + (i - 1) * slot
            val bob = sin(animTime * 2.2f + i * 1.3f) * 10f * scale
            val bmp = if (i == 1) bmpB else bmpA
            if (bmp != null) drawSprite(c, bmp, cx, l.catsCY + bob, l.catH, i == 1)
        }
        drawTitle(c, "Побег от Тилкайо", W / 2f, l.titleCY, min(W * 0.10f, 80f * scale))
        text.isFakeBoldText = false
        text.color = 0xCCEAF7EF.toInt()
        drawTextCenteredFit(c, "Кликай, чтобы прыгать и убегать от прыгучих котиков", W / 2f, l.subY, 18f * scale, 0.9f)
        text.isFakeBoldText = true
        text.color = 0xFFFFD54A.toInt()
        drawTextCenteredFit(c, "Рекорд: " + fmt1(best) + " с", W / 2f, l.bestY, 18f * scale, 0.9f)
        drawButton(c, l.play, "Играть", BtnStyle.PRIMARY)
        drawButton(c, l.how, "Как играть", BtnStyle.SECONDARY)
        drawButton(c, l.exit, "Выход", BtnStyle.SECONDARY)
        drawRoundButtonBg(c, l.mute)
        drawSpeaker(c, l.mute, muted)
    }

    private fun drawHowTo(c: Canvas) {
        dim(c, 0.55f)
        val l = howtoLayout()
        drawCard(c, l.card)
        text.textAlign = Paint.Align.CENTER
        text.isFakeBoldText = true
        text.color = 0xFF7BFFB0.toInt()
        text.textSize = 34f * scale
        c.drawText("Как играть", l.card.centerX(), l.card.top + 66f * scale, text)
        val left = l.card.left + 34f * scale
        val maxW = l.card.width() - 68f * scale
        val top = l.card.top + 118f * scale
        val items = listOf(
            "Ты — маленький бегун. Тилкайо прыгают и охотятся на тебя.",
            "Тап по полю — бегун прыгает в это место.",
            "Пока ты в воздухе — котики тебя не ловят.",
            "Не приземляйся прямо на Тилкайо и не стой на месте.",
            "Продержись как можно дольше — время и есть твой счёт!"
        )
        drawBullets(c, items, left, top, maxW, 16f * scale)
        drawButton(c, l.back, "Понятно", BtnStyle.PRIMARY)
    }

    private fun drawHud(c: Canvas) {
        val pad = 14f * scale
        drawStat(c, pad, pad, fmt1(t), "СЕКУНД", 0xFF7BFFB0.toInt())
        drawStat(c, pad, pad + 52f * scale, fmt1(best), "РЕКОРД", 0xFFFFD54A.toInt())
        drawStat(c, pad, H - pad - 46f * scale, jumps.toString(), "ПРЫЖКОВ", 0xFFEAF7EF.toInt())
        val hb = hudButtons()
        drawRoundButtonBg(c, hb.mute)
        drawSpeaker(c, hb.mute, muted)
        drawRoundButtonBg(c, hb.pause)
        drawPauseIcon(c, hb.pause)
    }

    private fun drawPause(c: Canvas) {
        dim(c, 0.5f)
        val l = panelLayout(300f * scale)
        drawCard(c, l.card)
        text.textAlign = Paint.Align.CENTER
        text.isFakeBoldText = true
        text.textSize = 38f * scale
        text.color = 0xFFFFD54A.toInt()
        c.drawText("Пауза", l.card.centerX(), l.card.top + 84f * scale, text)
        text.isFakeBoldText = false
        text.textSize = 16f * scale
        text.color = 0xCCEAF7EF.toInt()
        c.drawText("Отдышись немного.", l.card.centerX(), l.card.top + 120f * scale, text)
        drawButton(c, l.b1, "Продолжить", BtnStyle.PRIMARY)
        drawButton(c, l.b2, "В меню", BtnStyle.SECONDARY)
    }

    private fun drawOver(c: Canvas) {
        dim(c, 0.5f)
        val l = panelLayout(440f * scale)
        drawCard(c, l.card)
        val cx = l.card.centerX()
        text.textAlign = Paint.Align.CENTER
        text.isFakeBoldText = true
        text.textSize = 40f * scale
        text.color = 0xFFFF5470.toInt()
        c.drawText("Поймали!", cx, l.card.top + 76f * scale, text)
        text.isFakeBoldText = false
        text.textSize = 16f * scale
        text.color = 0xCCEAF7EF.toInt()
        c.drawText("Тилкайо тебя догнали", cx, l.card.top + 108f * scale, text)

        val boxW = min(l.card.width() * 0.34f, 110f * scale)
        val boxH = 78f * scale
        val gap = 16f * scale
        val boxTop = l.card.top + 136f * scale
        drawStatBox(c, RectF(cx - boxW - gap / 2f, boxTop, cx - gap / 2f, boxTop + boxH), fmt1(t), "СЕКУНД", 0xFF7BFFB0.toInt())
        drawStatBox(c, RectF(cx + gap / 2f, boxTop, cx + gap / 2f + boxW, boxTop + boxH), jumps.toString(), "ПРЫЖКОВ", 0xFFEAF7EF.toInt())

        text.isFakeBoldText = true
        text.textSize = 16f * scale
        text.color = 0xFFFFD54A.toInt()
        c.drawText("Рекорд: " + fmt1(best) + " с", cx, l.card.top + 262f * scale, text)

        drawButton(c, l.b1, "Ещё раз", BtnStyle.PRIMARY)
        drawButton(c, l.b2, "В меню", BtnStyle.SECONDARY)
    }

    private fun drawCard(c: Canvas, r: RectF) {
        fill.shader = null
        fill.color = 0x66000000
        c.drawRoundRect(r.left, r.top + 8f * scale, r.right, r.bottom + 8f * scale, 30f * scale, 30f * scale, fill)
        fill.color = 0xE60A1610.toInt()
        c.drawRoundRect(r, 24f * scale, 24f * scale, fill)
        stroke.color = 0x1FFFFFFF
        stroke.strokeWidth = 1.5f * scale
        c.drawRoundRect(r, 24f * scale, 24f * scale, stroke)
    }

    private fun drawButton(c: Canvas, r: RectF, label: String, style: BtnStyle) {
        val rad = 16f * scale
        val border = 5f * scale
        fill.shader = null
        fill.color = when (style) {
            BtnStyle.PRIMARY -> 0xFF2F9A58.toInt()
            BtnStyle.SECONDARY -> 0xFF0A1A11.toInt()
            BtnStyle.WARN -> 0xFFA1233B.toInt()
        }
        c.drawRoundRect(r.left, r.top + border, r.right, r.bottom + border, rad, rad, fill)
        fill.color = when (style) {
            BtnStyle.PRIMARY -> 0xFF4FE089.toInt()
            BtnStyle.SECONDARY -> 0xFF163021.toInt()
            BtnStyle.WARN -> 0xFFFF5470.toInt()
        }
        c.drawRoundRect(r, rad, rad, fill)
        text.textAlign = Paint.Align.CENTER
        text.isFakeBoldText = true
        text.textSize = 22f * scale
        text.color = when (style) {
            BtnStyle.PRIMARY -> 0xFF06210F.toInt()
            BtnStyle.SECONDARY -> 0xFFEAF7EF.toInt()
            BtnStyle.WARN -> 0xFF2A0710.toInt()
        }
        c.drawText(label, r.centerX(), r.centerY() + text.textSize * 0.34f, text)
    }

    private fun drawTitle(c: Canvas, s: String, cx: Float, y: Float, size0: Float) {
        var size = size0
        titlePaint.textAlign = Paint.Align.CENTER
        titlePaint.isFakeBoldText = true
        titlePaint.textSize = size
        val limit = W * 0.94f
        while (titlePaint.measureText(s) > limit && size > 16f) {
            size *= 0.94f
            titlePaint.textSize = size
        }
        val sh = LinearGradient(
            0f, y - size * 0.8f, 0f, y + size * 0.25f,
            intArrayOf(0xFFBFFFD6.toInt(), 0xFF57E08A.toInt(), 0xFFFFD54A.toInt()),
            null, Shader.TileMode.CLAMP
        )
        titlePaint.shader = null
        titlePaint.color = 0x55000000
        c.drawText(s, cx + 2f * scale, y + 4f * scale, titlePaint)
        titlePaint.shader = sh
        c.drawText(s, cx, y, titlePaint)
        titlePaint.shader = null
    }

    private fun drawTextCenteredFit(c: Canvas, s: String, cx: Float, y: Float, size0: Float, maxFrac: Float) {
        var size = size0
        text.textAlign = Paint.Align.CENTER
        text.textSize = size
        val limit = W * maxFrac
        while (text.measureText(s) > limit && size > 10f) {
            size *= 0.94f
            text.textSize = size
        }
        c.drawText(s, cx, y, text)
    }

    private fun drawBullets(c: Canvas, items: List<String>, left: Float, top: Float, maxW: Float, size: Float) {
        text.textAlign = Paint.Align.LEFT
        text.isFakeBoldText = false
        var y = top
        val indent = size * 1.3f
        for (item in items) {
            text.textSize = size
            text.color = 0xFF7BFFB0.toInt()
            c.drawText("•", left, y, text)
            y = drawWrapped(c, item, left + indent, maxW - indent, y, size, 0xFFEAF7EF.toInt(), size * 0.30f)
            y += size * 0.55f
        }
    }

    private fun drawWrapped(
        c: Canvas, s: String, x: Float, maxW: Float, firstBaseline: Float,
        size: Float, color: Int, lineGap: Float
    ): Float {
        text.textSize = size
        text.color = color
        text.textAlign = Paint.Align.LEFT
        text.isFakeBoldText = false
        val words = s.split(" ")
        var line = ""
        var y = firstBaseline
        for (w in words) {
            val test = if (line.isEmpty()) w else line + " " + w
            if (text.measureText(test) > maxW && line.isNotEmpty()) {
                c.drawText(line, x, y, text)
                y += size + lineGap
                line = w
            } else {
                line = test
            }
        }
        if (line.isNotEmpty()) {
            c.drawText(line, x, y, text)
            y += size + lineGap
        }
        return y
    }

    private fun drawStat(c: Canvas, x: Float, y: Float, value: String, label: String, color: Int) {
        text.isFakeBoldText = true
        text.textSize = 22f * scale
        val vw = text.measureText(value)
        text.textSize = 11f * scale
        val lw = text.measureText(label)
        val w = max(vw, lw) + 22f * scale
        val h = 46f * scale
        fill.shader = null
        fill.color = 0x8006100A.toInt()
        c.drawRoundRect(x, y, x + w, y + h, 12f * scale, 12f * scale, fill)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 22f * scale
        text.color = color
        c.drawText(value, x + 11f * scale, y + 25f * scale, text)
        text.textSize = 11f * scale
        text.color = 0x99EAF7EF.toInt()
        c.drawText(label, x + 11f * scale, y + 40f * scale, text)
    }

    private fun drawStatBox(c: Canvas, r: RectF, value: String, label: String, color: Int) {
        fill.shader = null
        fill.color = 0x14FFFFFF
        c.drawRoundRect(r, 14f * scale, 14f * scale, fill)
        text.textAlign = Paint.Align.CENTER
        text.isFakeBoldText = true
        text.textSize = 30f * scale
        text.color = color
        c.drawText(value, r.centerX(), r.centerY() + 4f * scale, text)
        text.textSize = 11f * scale
        text.color = 0x99EAF7EF.toInt()
        c.drawText(label, r.centerX(), r.centerY() + 26f * scale, text)
    }

    private fun drawRoundButtonBg(c: Canvas, r: RectF) {
        fill.shader = null
        fill.color = 0x8006100A.toInt()
        c.drawRoundRect(r, 12f * scale, 12f * scale, fill)
        stroke.color = 0x14FFFFFF
        stroke.strokeWidth = 1f * scale
        c.drawRoundRect(r, 12f * scale, 12f * scale, stroke)
    }

    private fun drawSpeaker(c: Canvas, r: RectF, m: Boolean) {
        val s = min(r.width(), r.height())
        val cx = r.centerX()
        val cy = r.centerY()
        val x0 = cx - s * 0.24f
        val path = Path()
        path.moveTo(x0, cy - s * 0.10f)
        path.lineTo(x0 + s * 0.15f, cy - s * 0.10f)
        path.lineTo(x0 + s * 0.35f, cy - s * 0.30f)
        path.lineTo(x0 + s * 0.35f, cy + s * 0.30f)
        path.lineTo(x0 + s * 0.15f, cy + s * 0.10f)
        path.lineTo(x0, cy + s * 0.10f)
        path.close()
        fill.shader = null
        fill.color = 0xFFEAF7EF.toInt()
        c.drawPath(path, fill)
        if (!m) {
            stroke.color = 0xFF7BFFB0.toInt()
            stroke.strokeWidth = s * 0.06f
            for (i in 1..2) {
                val rr = s * (0.18f + i * 0.14f)
                val rect = RectF(cx + s * 0.10f - rr, cy - rr, cx + s * 0.10f + rr, cy + rr)
                c.drawArc(rect, -52f, 104f, false, stroke)
            }
        } else {
            stroke.color = 0xFFFF5470.toInt()
            stroke.strokeWidth = s * 0.08f
            c.drawLine(x0 - s * 0.10f, cy - s * 0.34f, x0 + s * 0.50f, cy + s * 0.34f, stroke)
        }
    }

    private fun drawPauseIcon(c: Canvas, r: RectF) {
        val s = min(r.width(), r.height())
        val barW = s * 0.14f
        val barH = s * 0.5f
        val cy = r.centerY()
        fill.shader = null
        fill.color = 0xFFEAF7EF.toInt()
        val x1 = r.centerX() - barW * 1.15f
        val x2 = r.centerX() + barW * 0.15f
        c.drawRoundRect(x1, cy - barH / 2f, x1 + barW, cy + barH / 2f, barW * 0.4f, barW * 0.4f, fill)
        c.drawRoundRect(x2, cy - barH / 2f, x2 + barW, cy + barH / 2f, barW * 0.4f, barW * 0.4f, fill)
    }

    private fun dim(c: Canvas, alpha: Float) {
        fill.shader = null
        fill.color = Color.argb((alpha * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
        c.drawRect(0f, 0f, W, H, fill)
    }

    private fun startGame() {
        state = State.PLAY
        t = 0f
        jumps = 0
        cats.clear()
        particles.clear()
        spawnTimer = -1.2f
        spawnInterval = 2.4f
        shake = 0f
        flash = 0f
        resetPlayer()
        sound.start()
    }

    private fun gameOver() {
        if (state != State.PLAY) return
        state = State.OVER
        sound.over()
        shake = 1f
        flash = 1f
        spawnParticles(px, py, true)
        if (t > best) {
            best = t
            prefs.edit().putFloat("best", best).apply()
        }
    }

    private fun goMenu() {
        state = State.MENU
        cats.clear()
        particles.clear()
    }

    private fun pauseGame() {
        if (state == State.PLAY) state = State.PAUSE
    }

    private fun resumeGame() {
        if (state == State.PAUSE) {
            state = State.PLAY
            lastNano = 0L
        }
    }

    private fun toggleMute() {
        muted = !muted
        sound.applyMute(muted)
        prefs.edit().putBoolean("muted", muted).apply()
    }

    private fun exitApp() {
        (context as? Activity)?.finish()
    }

    fun pauseIfPlaying() {
        if (state == State.PLAY) state = State.PAUSE
    }

    fun onPauseAudio() {
        sound.pauseMusic()
    }

    fun onResumeAudio() {
        sound.resumeMusic()
    }

    fun onBackPressed(): Boolean {
        return when (state) {
            State.PLAY -> { state = State.PAUSE; true }
            State.PAUSE -> { goMenu(); true }
            State.OVER -> { goMenu(); true }
            State.HOWTO -> { state = State.MENU; true }
            State.MENU -> false
        }
    }

    private class MenuLayout(
        val play: RectF,
        val how: RectF,
        val exit: RectF,
        val mute: RectF,
        val catsCY: Float,
        val catH: Float,
        val titleCY: Float,
        val subY: Float,
        val bestY: Float
    )

    private class PanelLayout(val card: RectF, val b1: RectF, val b2: RectF)

    private class HowLayout(val card: RectF, val back: RectF)

    private class HudButtons(val mute: RectF, val pause: RectF)

    private class Cat {
        var x = 0f
        var y = 0f
        var z = 0f
        var hopT = 0f
        var hopDur = 0.5f
        var speed = 60f
        var size = 0.6f
        var face = 1
        var bmp: Bitmap? = null
    }

    private class Particle {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var life = 0.5f
        var t = 0f
        var color = 0
        var size = 3f
    }

    private class SoundFx(private val context: Context) {
        private var pool: SoundPool? = null
        private var bgm: MediaPlayer? = null
        private val ids = HashMap<String, Int>()
        private val meowNames = arrayOf("meow1", "meow2", "meow3", "meow4", "purreow1", "purreow2")
        var muted = false

        init {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val p = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attrs).build()
            pool = p
            ids["jump"] = p.load(context, R.raw.jump, 1)
            ids["land"] = p.load(context, R.raw.land, 1)
            ids["start"] = p.load(context, R.raw.start, 1)
            ids["over"] = p.load(context, R.raw.over, 1)
            ids["meow1"] = p.load(context, R.raw.meow1, 1)
            ids["meow2"] = p.load(context, R.raw.meow2, 1)
            ids["meow3"] = p.load(context, R.raw.meow3, 1)
            ids["meow4"] = p.load(context, R.raw.meow4, 1)
            ids["purreow1"] = p.load(context, R.raw.purreow1, 1)
            ids["purreow2"] = p.load(context, R.raw.purreow2, 1)
            try {
                bgm = MediaPlayer.create(context, R.raw.bgm)
                bgm?.isLooping = true
                bgm?.setVolume(0.42f, 0.42f)
            } catch (e: Exception) {
                bgm = null
            }
        }

        fun startMusic() {
            if (muted) return
            try {
                val b = bgm
                if (b != null && !b.isPlaying) b.start()
            } catch (e: Exception) {
            }
        }

        fun pauseMusic() {
            try {
                val b = bgm
                if (b != null && b.isPlaying) b.pause()
            } catch (e: Exception) {
            }
        }

        fun resumeMusic() {
            if (!muted) startMusic()
        }

        fun applyMute(m: Boolean) {
            muted = m
            try {
                bgm?.setVolume(if (m) 0f else 0.42f, if (m) 0f else 0.42f)
            } catch (e: Exception) {
            }
            if (m) pauseMusic() else startMusic()
        }

        fun start() = play("start", 1f, 0.9f)
        fun jump() = play("jump", 1f, 0.85f)
        fun land() = play("land", 1f, 0.7f)
        fun over() = play("over", 1f, 0.9f)
        fun meow() = play(
            meowNames[(Math.random() * meowNames.size).toInt().coerceIn(0, meowNames.size - 1)],
            0.9f + Math.random().toFloat() * 0.25f,
            0.75f
        )

        private fun play(name: String, rate: Float, vol: Float) {
            if (muted) return
            val id = ids[name] ?: return
            try {
                pool?.play(id, vol, vol, 1, 0, rate)
            } catch (e: Exception) {
            }
        }

        fun release() {
            try {
                bgm?.release()
            } catch (e: Exception) {
            }
            bgm = null
            try {
                pool?.release()
            } catch (e: Exception) {
            }
            pool = null
        }
    }
}

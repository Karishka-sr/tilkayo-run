package com.karishka.tilkayo

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class GameView(context: Context) : View(context) {

    private enum class State { MENU, SETTINGS, LEVELS, PLAY, PAUSE, INVENTORY, CRAFT, UPGRADE, OVER }
    private enum class BtnStyle { PRIMARY, SECONDARY, WARN }
    private enum class SType { TOGGLE, SLIDER, CYCLER, ACTION }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = false }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }

    private var W = 1f
    private var H = 1f
    private var scale = 1f
    private var insetTop = 0f
    private var insetBottom = 0f
    private var insetLeft = 0f
    private var insetRight = 0f

    private fun safeLeft(): Float = insetLeft + 10f * scale
    private fun safeRight(): Float = W - insetRight - 10f * scale
    private fun safeTop(): Float = insetTop + 10f * scale
    private fun safeBottom(): Float = H - insetBottom - 10f * scale
    private var state = State.MENU
    private var prevState = State.MENU

    private var t = 0f
    private var animTime = 0f
    private var lastNano = 0L
    private var spreadX = 0f
    private var spreadY = 0f
    private var shake = 0f
    private var flash = 0f

    // ---- настройки (SharedPreferences) ----
    private val prefs = context.getSharedPreferences("tik", Context.MODE_PRIVATE)
    private var uiScaleIdx = 1
    private var musicOn = true
    private var sfxOn = true
    private var musicVol = 70
    private var sfxVol = 80
    private var particlesOn = true
    private var shakeOn = true
    private var vibroOn = false
    private var fpsOn = false
    private var orient = 0
    private var fpsTime = 0f
    private var fpsFrames = 0
    private var fpsValue = 0

    private val uiMult: Float get() = when (uiScaleIdx) { 0 -> 0.86f; 2 -> 1.08f; else -> 1f }

    // ---- мир и прогресс ----
    private var levelKind = 0 // 0 = мир, 1 = шахта
    private var levelIdx = 1  // 1..100 мир / 1..30 шахта
    private var bestWorld = 1
    private var bestMine = 1
    private var worldSel = 1
    private var mineSel = 1
    private var muted = false

    private var mapW = 44
    private var mapH = 30
    private var map = Array(44) { IntArray(30) }
    private var blockDmg = Array(44) { FloatArray(30) }
    private var torchGrid = Array(44) { BooleanArray(30) }
    private val tilePx: Float get() = (min(W, H) / 30f).coerceIn(15f, 40f)

    // ---- игрок ----
    private var px = 0f
    private var py = 0f
    private var lookDir = 1
    private var hp = 20f
    private var hunger = 20f
    private var xp = 0f
    private var totalXp = 0f
    private var totalFood = 0
    private var level = 1
    private var nextNeed = 30f
    private var points = 0
    private val upg = IntArray(7)
    private var moveTgX = -1f
    private var moveTgY = -1f
    private var joyOx = 0f
    private var joyOy = 0f
    private var joyOn = false
    private var joyDx = 0f
    private var jumpQueued = false
    private var joyDy = 0f
    private var mineTick = 0f
    private var attackCd = 0f
    private var goal = 0
    private var goalNeed = 12
    private var alive = true
    private var gameStartT = 0f
    private var oreMined = 0

    private class ItemStack(var item: Int, var count: Int)
    private val inv = ArrayList<ItemStack>()
    private var hot0 = 0
    private var sel = -1
    private var sel2 = -1
    private var scroll = 0

    // ---- коты ----
    private class Cat(var x: Float, var y: Float, var hp: Float, var calm: Float, var atCd: Float, var dir: Int, var vy: Float) {
        var tame = false
        var boss = false
        var petRe = 0f
    }
    private val cats = ArrayList<Cat>()
    private var spawnTimer = 0f
    private var grace = 0f
    private var penalty = 0f
    private var msgShow = 0f
    private var msgTitle = "🚫 ЗАПРЕЩЕНО БИТЬ КОШЕК!"
    private var msgSub = "Они милые! 💔 -50 HP • оружие заблокировано 10 с"
    private var treasureLeft = 0
    private var catCount = 3
    private var surfaceTop = IntArray(0)
    private var surfaceMean = 0
    private var worldSeed = 0L
    private var vy = 0f
    private var onGround = false
    private var runKills = 0
    private var totalMined = 0
    private var totalPlaced = 0
    private var runStXp = 0f
    private var tutorialT = 0f
    private var miniBmp: Bitmap? = null
    private var vignette: Paint? = null
    private var lastSaveT = 0f
    private var ambientT = 4f
    private val potionT = FloatArray(3) // 0 скорость, 1 сопротивление, 2 невидимость
    private var walkPhase = 0f
    private var weather = 0
    private var biome = 0
    private var userSeed = 0L
    private var holdActive = false
    private var holdSx = 0f
    private var holdSy = 0f
    private var holdT = 0f
    private var lightTheme = false
    private var reduceMotion = false
    private var colorblind = false
    private var achCount = 0
    private var achOpen = false
    private var eventT = 24f
    private var leafTimer = 0f
    private var worldTheme = 0
    private var deepest = 0
    private var worldName = ""
    private var wasInWater = false
    private var dailyDay = ""
    private var dailyType = 0
    private var dailyTarget = 10
    private var dailyProg = 0
    private var dailyDone = false
    private var dailyToasted = ""
    private var dailyToastT = 0f
    private var dailyClaimRect: RectF? = null

    private val particles = ArrayList<Particle>()
    private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, var t: Float, var color: Int, var size: Float)

    private val achDefs = listOf(
        "miner" to "⛏ Копатель — добыть первый блок",
        "diamond" to "💎 Алмазная жила — найти алмаз",
        "tame" to "😻 Друг котиков — приручить кота",
        "boss" to "👑 Победитель короля — одолеть босса",
        "lvl5" to "✨ Опытный игрок — 5 уровень",
        "win" to "🏆 Победитель — пройти мир",
        "portal" to "🌀 Портал — первое путешествие между мирами",
        "depth" to "🕳 Глубокий копатель — опуститься на 40 блоков",
        "kill10" to "⚔ Охотник на котов — 10 побед за забег",
        "food" to "🍒 Гурман — съесть 20 порций еды",
        "potion" to "⚗ Зельевар — выпить зелье",
        "worlds" to "🌎 Путешественник — пройти 5 миров",
        "rich" to "💰 Зажиточный — накопить 1500 XP"
    )
    private var settingsToast = ""
    private var settingsToastT = 0f
    private var achBackRect: RectF? = null

    private var fx0 = 0f
    private var fy0 = 0f
    private var fx1 = 0f
    private var fy1 = 0f

    private var bmpA: Bitmap? = null
    private var bmpB: Bitmap? = null
    private val catBitmaps = ArrayList<Bitmap>()
    private val tileTex = arrayOfNulls<Bitmap>(17)

    private val sound = SoundFx(context.applicationContext)

    init {
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                java.io.File(context.filesDir, "crash.log")
                    .appendText("time=" + System.currentTimeMillis() + " thread=" + thread.name + "\n" + sw + "\n")
            } catch (_: Exception) {
            }
            android.util.Log.e("Tilkayo", "FATAL", e)
        }
        isFocusable = true
        setOnApplyWindowInsetsListener { _, insets ->
            insetTop = insets.systemWindowInsetTop.toFloat()
            insetBottom = insets.systemWindowInsetBottom.toFloat()
            insetLeft = insets.systemWindowInsetLeft.toFloat()
            insetRight = insets.systemWindowInsetRight.toFloat()
            insets
        }
        bmpA = loadAsset("tilkayo_a.png")
        bmpB = loadAsset("tilkayo_b.png")
        for (s in arrayOf("tilkayo_a", "tilkayo_b", "cat2", "cat3", "cat4", "cat5", "cat6", "cat7")) {
            loadAsset("$s.png")?.let { catBitmaps.add(it) }
        }
        loadPrefs()
        bestWorld = prefs.getInt("bestWorld", 1)
        bestMine = prefs.getInt("bestMine", 1)
        sound.muted = muted
        sound.refresh()
        applyOrient()
    }

    private fun loadPrefs() {
        uiScaleIdx = prefs.getInt("uiScale", 1).coerceIn(0, 2)
        musicOn = prefs.getBoolean("musicOn", true)
        sfxOn = prefs.getBoolean("sfxOn", true)
        musicVol = prefs.getInt("musicVol", 70).coerceIn(0, 100)
        sfxVol = prefs.getInt("sfxVol", 80).coerceIn(0, 100)
        particlesOn = prefs.getBoolean("particles", true)
        shakeOn = prefs.getBoolean("shake", true)
        vibroOn = prefs.getBoolean("vibro", false)
        fpsOn = prefs.getBoolean("fps", false)
        orient = prefs.getInt("orient", 0).coerceIn(0, 2)
        muted = prefs.getBoolean("muted", false)
        lightTheme = prefs.getBoolean("lightTheme", false)
        reduceMotion = prefs.getBoolean("noMotion", false)
        colorblind = prefs.getBoolean("colorblind", false)
        achCount = prefs.getInt("achCount", 0)
        totalMined = prefs.getInt("totalMined", 0)
        totalPlaced = prefs.getInt("totalPlaced", 0)
        userSeed = prefs.getLong("userSeed", 0L)
        upg[0] = prefs.getInt("upg0", 0).coerceIn(0, 10)
        upg[1] = prefs.getInt("upg1", 0).coerceIn(0, 10)
        upg[2] = prefs.getInt("upg2", 0).coerceIn(0, 10)
        upg[3] = prefs.getInt("upg3", 0).coerceIn(0, 10)
        upg[4] = prefs.getInt("upg4", 0).coerceIn(0, 10)
        upg[5] = prefs.getInt("upg5", 0).coerceIn(0, 10)
        upg[6] = prefs.getInt("upg6", 0).coerceIn(0, 10)
        level = prefs.getInt("level", 1).coerceAtLeast(1)
        xp = prefs.getFloat("xp", 0f)
        totalXp = prefs.getFloat("totalXp", 0f)
        totalFood = prefs.getInt("foodCount", 0)
        points = prefs.getInt("points", 0).coerceAtLeast(0)
        nextNeed = 30f + (level - 1) * 20f
        val today = System.currentTimeMillis() / 86_400_000L
        val lastDay = prefs.getLong("lastDay", -1L)
        if (lastDay != today) {
            prefs.edit().putLong("lastDay", today).apply()
            if (lastDay > 0L) {
                points += 2
                giveXp(20f)
                msgShow = 3.5f
                msgTitle = "🎁 Ежедневный вход: +2 очка, +20 XP"
                msgSub = "Заходи каждый день ради бонусов"
            }
        }
        dailyDay = prefs.getString("dailyDay", "") ?: ""
        dailyType = prefs.getInt("dailyType", 0).coerceIn(0, 3)
        dailyTarget = prefs.getInt("dailyTarget", 10).coerceAtLeast(1)
        dailyProg = prefs.getInt("dailyProg", 0).coerceIn(0, dailyTarget)
        dailyDone = prefs.getBoolean("dailyDone", false)
        ensureDaily()
    }

    private fun applyOrient() {
        val a = context as? Activity ?: return
        try {
            a.requestedOrientation = when (orient) {
                1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                2 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        } catch (e: Exception) {
        }
    }

    

    // ==================== БЛОКИ ====================
    companion object {
        const val FLOOR = 0
        const val DIRT = 1
        const val STONE = 2
        const val WOOD = 3
        const val COAL = 4
        const val IRON = 5
        const val GOLD = 6
        const val EMERALD = 7
        const val DIAMOND = 8
        const val REDSTONE = 9
        const val LAPIS = 10
        const val OBSIDIAN = 11
        const val BEDROCK = 12
        const val BAR = 13
        const val WATER = 14
        const val CHEST = 15
        const val PORTAL = 16

        const val IT_PICK_WOOD = 101
        const val IT_SHO_WOOD = 111
        const val IT_AXE_WOOD = 121
        const val IT_SWD_WOOD = 131
        const val IT_BARR = 140
        const val IT_TORCH = 141
        const val POTION_BASE = 150
        const val FOOD_BASE = 200
    }

    private fun blockHardness(b: Int): Float = when (b) {
        DIRT -> 1.5f; STONE -> 3f; WOOD -> 2f; COAL -> 3f; IRON -> 4f; GOLD -> 5f
        EMERALD -> 5.5f; DIAMOND -> 6f; REDSTONE -> 4.5f; LAPIS -> 4.5f
        OBSIDIAN -> 12f; BEDROCK -> 1e9f; BAR -> 35f; CHEST -> 2f
        WATER -> 0f; PORTAL -> 0f; else -> 0f
    }

    private fun blockName(b: Int): String = when (b) {
        DIRT -> "Дёрн"; STONE -> "Камень"; WOOD -> "Дерево"; COAL -> "Уголь"; IRON -> "Железо"
        GOLD -> "Золото"; EMERALD -> "Изумруд"; DIAMOND -> "Алмаз"; REDSTONE -> "Редстоун"
        LAPIS -> "Лазурит"; OBSIDIAN -> "Обсидиан"; BEDROCK -> "Бедрок"; BAR -> "Баррикада"
        CHEST -> "Сундук сокровищ"; WATER -> "Вода"; PORTAL -> "Портал"; else -> "Пол"
    }

    private fun blockColor(b: Int): Int = when (b) {
        DIRT -> 0xFF8B5A2B.toInt(); STONE -> 0xFF7F8C8D.toInt(); WOOD -> 0xFF6D4C2F.toInt()
        COAL -> 0xFF303030.toInt(); IRON -> 0xFFD8CDC4.toInt(); GOLD -> 0xFFFFD54A.toInt()
        EMERALD -> 0xFF4FC98A.toInt(); DIAMOND -> 0xFF6FE3FF.toInt(); REDSTONE -> 0xFFE0515B.toInt()
        LAPIS -> 0xFF3F6FB5.toInt(); OBSIDIAN -> 0xFF241a3b.toInt(); BEDROCK -> 0xFF3A3A3A.toInt()
        BAR -> 0xFFA1887F.toInt(); CHEST -> 0xFFB8802F.toInt(); else -> 0xFF4C8C3F.toInt()
    }

    private fun isOre(b: Int): Boolean = b in COAL..LAPIS

    // ==================== ИНСТРУМЕНТЫ ====================
    private fun toolKind(i: Int): Int = when (i) {
        in IT_PICK_WOOD..IT_PICK_WOOD + 4 -> 1
        in IT_SHO_WOOD..IT_SHO_WOOD + 4 -> 2
        in IT_AXE_WOOD..IT_AXE_WOOD + 4 -> 3
        in IT_SWD_WOOD..IT_SWD_WOOD + 4 -> 4
        else -> 0
    }
    private fun toolTier(i: Int): Int = when (i) {
        in IT_PICK_WOOD..IT_PICK_WOOD + 4 -> i - IT_PICK_WOOD + 1
        in IT_SHO_WOOD..IT_SHO_WOOD + 4 -> i - IT_SHO_WOOD + 1
        in IT_AXE_WOOD..IT_AXE_WOOD + 4 -> i - IT_AXE_WOOD + 1
        in IT_SWD_WOOD..IT_SWD_WOOD + 4 -> i - IT_SWD_WOOD + 1
        else -> 0
    }

    private val tierPower = floatArrayOf(1.5f, 2.5f, 4f, 5.5f, 8f)

    private fun mineRate(hand: Int, block: Int): Float {
        if (block == FLOOR || block == BEDROCK) return 0f
        val k = toolKind(hand)
        val tt = toolTier(hand)
        val base = if (tt in 1..5) tierPower[tt - 1] else 0.6f
        return when {
            k == 1 && (block == STONE || isOre(block) || block == OBSIDIAN) -> base * 3f
            k == 2 && block == DIRT -> base * 3f
            k == 3 && block == WOOD -> base * 3f
            k == 0 -> 0.6f
            else -> base
        }
    }

    private fun swordDmg(i: Int): Int {
        val tt = toolTier(i)
        if (toolKind(i) != 4) return 2
        return if (tt in 1..5) intArrayOf(3, 4, 6, 7, 11)[tt - 1] else 2
    }

    private fun isWeapon(i: Int): Boolean = toolKind(i) == 4

    // ==================== ЕДА (60 видов) ====================
    private class Food(val name: String, val hunger: Int, val heal: Int)
    private fun foods(): List<Food> = listOf(
        Food("Яблоко", 4, 1), Food("Золотое яблоко", 7, 8), Food("Стейк", 8, 2),
        Food("Жареная свинина", 8, 2), Food("Жареная курица", 6, 2), Food("Хлеб", 5, 1),
        Food("Печенье", 2, 0), Food("Морковь", 3, 0), Food("Печёный картофель", 5, 1),
        Food("Золотая морковь", 6, 4), Food("Арбуз", 3, 0), Food("Сладкие ягоды", 2, 0),
        Food("Светящиеся ягоды", 2, 0), Food("Грибной суп", 6, 2), Food("Тыквенный пирог", 8, 3),
        Food("Торт", 6, 2), Food("Суп из кролика", 10, 4), Food("Жареный лосось", 6, 2),
        Food("Сырой лосось", 2, 0), Food("Сырая треска", 2, 0), Food("Жареная треска", 5, 1),
        Food("Сырая говядина", 3, 0), Food("Сырая свинина", 3, 0), Food("Сырая курица", 2, 0),
        Food("Гнилая плоть", 4, -2), Food("Тропическая рыба", 1, 0), Food("Пузырьковый чай", 4, 1),
        Food("Суши", 6, 2), Food("Пицца", 9, 3), Food("Шаурма", 10, 2),
        Food("Борщ", 9, 3), Food("Пельмени", 7, 2), Food("Блины с мёдом", 8, 3),
        Food("Сыр", 5, 1), Food("Молоко", 2, 1), Food("Яйцо", 1, 0),
        Food("Варёное яйцо", 3, 1), Food("Омлет", 5, 1), Food("Чизкейк", 7, 2),
        Food("Мороженое", 4, 1), Food("Шоколад", 4, 1), Food("Шоколадный батончик", 5, 1),
        Food("Мармелад", 3, 1), Food("Зефир", 3, 1), Food("Пончик", 6, 1),
        Food("Круассан", 5, 1), Food("Гамбургер", 9, 2), Food("Картофель фри", 5, 0),
        Food("Попкорн", 3, 0), Food("Чипсы", 4, 0), Food("Орехи", 3, 1),
        Food("Сухофрукты", 4, 1), Food("Банан", 4, 0), Food("Апельсин", 4, 1),
        Food("Виноград", 2, 0), Food("Вишня", 2, 0), Food("Клубника", 2, 0),
        Food("Мёд", 4, 3), Food("Зелье силы", 0, 6)
    )

    private fun foodOf(item: Int): Food? =
        if (item in FOOD_BASE..(FOOD_BASE + 59)) foods()[item - FOOD_BASE] else null

    private fun isFood(i: Int): Boolean = i in FOOD_BASE..(FOOD_BASE + 59)
    private fun isPotion(i: Int): Boolean = i in POTION_BASE..POTION_BASE + 3
    private fun isConsumable(i: Int): Boolean = isFood(i) || isPotion(i)

    // ==================== РЕЦЕПТЫ ====================
    private class Recipe(val name: String, val result: Int, val count: Int, val cost: List<Pair<Int, Int>>)
    private val recipes: List<Recipe> = listOf(
        Recipe("Баррикада", IT_BARR, 1, listOf(WOOD to 4)),
        Recipe("Факел", IT_TORCH, 2, listOf(WOOD to 1, COAL to 1)),
        Recipe("Деревянная кирка", IT_PICK_WOOD, 1, listOf(WOOD to 2)),
        Recipe("Каменная кирка", IT_PICK_WOOD + 1, 1, listOf(STONE to 3, WOOD to 1)),
        Recipe("Железная кирка", IT_PICK_WOOD + 2, 1, listOf(IRON to 3, WOOD to 1)),
        Recipe("Золотая кирка", IT_PICK_WOOD + 3, 1, listOf(GOLD to 3, WOOD to 1)),
        Recipe("Алмазная кирка", IT_PICK_WOOD + 4, 1, listOf(DIAMOND to 3, WOOD to 1)),
        Recipe("Деревянная лопата", IT_SHO_WOOD, 1, listOf(WOOD to 1)),
        Recipe("Каменная лопата", IT_SHO_WOOD + 1, 1, listOf(STONE to 2)),
        Recipe("Железная лопата", IT_SHO_WOOD + 2, 1, listOf(IRON to 2)),
        Recipe("Деревянный топор", IT_AXE_WOOD, 1, listOf(WOOD to 2)),
        Recipe("Каменный топор", IT_AXE_WOOD + 1, 1, listOf(STONE to 3)),
        Recipe("Железный топор", IT_AXE_WOOD + 2, 1, listOf(IRON to 3)),
        Recipe("Деревянный меч", IT_SWD_WOOD, 1, listOf(WOOD to 2)),
        Recipe("Каменный меч", IT_SWD_WOOD + 1, 1, listOf(STONE to 2)),
        Recipe("Железный меч", IT_SWD_WOOD + 2, 1, listOf(IRON to 2)),
        Recipe("Хлеб", FOOD_BASE + 5, 1, listOf(FOOD_BASE + 22 to 2)),
        Recipe("Печёный картофель", FOOD_BASE + 8, 1, listOf(FOOD_BASE + 4 to 1)),
        Recipe("Золотое яблоко", FOOD_BASE + 1, 1, listOf(FOOD_BASE to 1, GOLD to 4)),
        Recipe("Омлет", FOOD_BASE + 38, 1, listOf(FOOD_BASE + 36 to 2)),
        Recipe("Зелье лечения", POTION_BASE, 1, listOf(FOOD_BASE + 2 to 1, REDSTONE to 3)),
        Recipe("Зелье скорости", POTION_BASE + 1, 1, listOf(FOOD_BASE + 12 to 1, LAPIS to 2)),
        Recipe("Зелье защиты", POTION_BASE + 2, 1, listOf(FOOD_BASE + 6 to 1, EMERALD to 2)),
        Recipe("Зелье невидимости", POTION_BASE + 3, 1, listOf(FOOD_BASE + 18 to 1, DIAMOND to 1, REDSTONE to 1))
    )

    private fun itemName(i: Int): String {
        if (i in 1..13) return blockName(i)
        if (i >= FOOD_BASE) return foods()[i - FOOD_BASE].name
        return when (i) {
            IT_BARR -> "Баррикада"
            IT_TORCH -> "Факел"
            IT_PICK_WOOD -> "Дер. кирка"
            IT_PICK_WOOD + 1 -> "Каменная кирка"
            IT_PICK_WOOD + 2 -> "Жел. кирка"
            IT_PICK_WOOD + 3 -> "Зол. кирка"
            IT_PICK_WOOD + 4 -> "Алм. кирка"
            IT_SHO_WOOD -> "Дер. лопата"
            IT_SHO_WOOD + 1 -> "Каменная лопата"
            IT_SHO_WOOD + 2 -> "Жел. лопата"
            IT_AXE_WOOD -> "Дер. топор"
            IT_AXE_WOOD + 1 -> "Каменный топор"
            IT_AXE_WOOD + 2 -> "Жел. топор"
            IT_SWD_WOOD -> "Дер. меч"
            IT_SWD_WOOD + 1 -> "Каменный меч"
            IT_SWD_WOOD + 2 -> "Жел. меч"
            POTION_BASE -> "Зелье лечения"
            POTION_BASE + 1 -> "Зелье скорости"
            POTION_BASE + 2 -> "Зелье защиты"
            POTION_BASE + 3 -> "Зелье невидимости"
            else -> "?"
        }
    }

    private fun itemColor(i: Int): Int = when {
        i in 1..13 || i == CHEST -> blockColor(i)
        toolKind(i) == 1 -> 0xFFB0BEC5.toInt()
        toolKind(i) == 2 -> 0xFFB0BEC5.toInt()
        toolKind(i) == 3 -> 0xFF8D6E63.toInt()
        toolKind(i) == 4 -> 0xFFE0E0E0.toInt()
        i == IT_BARR -> 0xFFA1887F.toInt()
        i == IT_TORCH -> 0xFFFF9800.toInt()
        i == POTION_BASE -> 0xFFFF5470.toInt()
        i == POTION_BASE + 1 -> 0xFF4FC3F7.toInt()
        i == POTION_BASE + 2 -> 0xFFC0CA33.toInt()
        i == POTION_BASE + 3 -> 0xFFB39DDB.toInt()
        isFood(i) -> 0xFFFFF176.toInt()
        else -> 0xFF9E9E9E.toInt()
    }

    private fun itemGlyph(i: Int): String = when {
        i in 1..13 -> "#"
        toolKind(i) == 1 -> "P"
        toolKind(i) == 2 -> "Л"
        toolKind(i) == 3 -> "T"
        toolKind(i) == 4 -> "M"
        i == IT_BARR -> "Б"
        i == IT_TORCH -> "F"
        i == POTION_BASE -> "H"
        i == POTION_BASE + 1 -> "S"
        i == POTION_BASE + 2 -> "D"
        i == POTION_BASE + 3 -> "I"
        isFood(i) -> "E"
        else -> "?"
    }

    // ==================== ТЕКСТУРЫ (пиксель-арт в стиле Майнкрафт) ====================
    private fun genTileTex(b: Int): Bitmap {
        val s = 16f
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val base = blockColor(b)
        val dark = Color.rgb((Color.red(base) * 0.7f).toInt(), (Color.green(base) * 0.7f).toInt(), (Color.blue(base) * 0.7f).toInt())
        val light = Color.rgb(min(255, (Color.red(base) * 1.25f).toInt()), min(255, (Color.green(base) * 1.25f).toInt()), min(255, (Color.blue(base) * 1.25f).toInt()))
        val p = Paint()
        p.color = base
        c.drawRect(0f, 0f, s, s, p)
        if (b == WATER) {
            p.color = 0xFF2E6FD8.toInt()
            c.drawRect(0f, 0f, s, s, p)
            p.color = 0xFF6FB4F5.toInt()
            c.drawRect(0f, s - 3f, s, s, p)
            p.color = 0x88D6F2FF.toInt()
            for (i in 0 until 6) {
                val x = ((i * 5) % 16).toFloat()
                val y = ((i * 3) % 12 + 2).toFloat()
                c.drawRect(x, y, min(16f, x + 2f), y + 1f, p)
            }
            return bmp
        }
        if (b == PORTAL) {
            p.color = 0xFF2A0E3A.toInt()
            c.drawRect(0f, 0f, s, s, p)
            p.color = 0xFFB45AE6.toInt()
            c.drawCircle(8f, 8f, 4.5f, p)
            p.color = 0xFFE0A8FF.toInt()
            c.drawCircle(11f, 5f, 1.5f, p)
            c.drawCircle(5f, 11f, 1.2f, p)
            return bmp
        }
        if (b == CHEST) {
            // золотой сундук с замком
            p.color = 0xFFB8802F.toInt()
            c.drawRect(2f, 4f, 14f, 14f, p)
            p.color = 0xFF8A5A22.toInt()
            c.drawRect(2f, 4f, 14f, 6f, p)
            p.color = 0xFFFFD54A.toInt()
            c.drawRect(4f, 6f, 12f, 12f, p)
            p.color = 0xFF6E4A1E.toInt()
            c.drawRect(7f, 6f, 9f, 10f, p)
            p.color = 0xFFFFF3B0.toInt()
            c.drawRect(4f, 6f, 5f, 12f, p)
            return bmp
        }
        if (b == FLOOR) {
            p.color = dark
            for (yy in 0 until 4) for (xx in 0 until 4) {
                if ((xx + yy) % 3 == 0 || (xx * 7 + yy * 11) % 4 == 1) {
                    c.drawRect((xx * 4).toFloat(), (yy * 4).toFloat(), (xx * 4 + 4).toFloat(), (yy * 4 + 4).toFloat(), p)
                }
            }
            p.color = light
            for (i in 0 until 8) {
                val x = ((i * 7) % 16).toFloat()
                val y = ((i * 5) % 16).toFloat()
                c.drawRect(x, y, x + 2f, y + 2f, p)
            }
        } else {
            for (i in 0 until 24) {
                val r = (Math.random() * 16).toInt().toFloat()
                val rr = (Math.random() * 16).toInt().toFloat()
                p.color = if (Math.random() < 0.5) dark else light
                c.drawRect(r, rr, min(16f, r + 1f), min(16f, rr + 1f), p)
            }
            // Terraria-фаска: свет сверху-слева, тень снизу-справа
            p.color = dark
            c.drawRect(0f, s - 1f, s, s, p)
            c.drawRect(s - 1f, 0f, s, s, p)
            p.color = light
            c.drawRect(0f, 0f, s, 1f, p)
            c.drawRect(0f, 0f, 1f, s, p)
            if (b == WOOD || b == BAR) {
                p.color = dark
                c.drawRect(6f, 0f, 10f, s, p)
                p.color = light
                c.drawRect(7f, 0f, 9f, s, p)
            }
            if (isOre(b)) {
                p.color = 0xBB000000.toInt()
                c.drawRect(3f, 3f, 5f, 4f, p); c.drawRect(10f, 6f, 12f, 8f, p)
                c.drawRect(5f, 11f, 7f, 12f, p); c.drawRect(12f, 11f, 13f, 13f, p)
                c.drawRect(2f, 8f, 3f, 9f, p)
                p.color = 0xFFFFFFFF.toInt()
                c.drawRect(3f, 3f, 4f, 4f, p); c.drawRect(10f, 6f, 11f, 7f, p)
            }
            if (b == COAL || b == REDSTONE) {
                p.color = light
                c.drawRect(4f, 4f, 12f, 12f, p)
                p.color = 0xFF111111.toInt()
                c.drawRect(6f, 6f, 10f, 10f, p)
            }
        }
        return bmp
    }


    // ==================== ЗАГРУЗКА / ЦИКЛ ====================
    private fun loadAsset(name: String): Bitmap? = try {
        context.assets.open(name).use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        W = w.toFloat()
        H = h.toFloat()
        scale = (min(W / 720f, H / 860f)).coerceIn(0.62f, 1.75f)
        fx0 = max(24f * scale, W * 0.04f)
        fx1 = W - fx0
        fy0 = max(24f * scale, H * 0.05f)
        fy1 = H - fy0
        for (b in 0..16) tileTex[b] = genTileTex(b)
        vignette = Paint().apply {
            shader = RadialGradient(W / 2f, H / 2f, hypot(W, H) / 2f + 20f, intArrayOf(0x00000000.toInt(), 0x30000000.toInt()), floatArrayOf(0.62f, 1f), Shader.TileMode.CLAMP)
        }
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

        if (state == State.PLAY) {
            c.save()
            if (shake > 0f && shakeOn) {
                c.translate(rand(-shake * 9f, shake * 9f), rand(-shake * 9f, shake * 9f))
            }
            drawWorld(c)
            c.restore()
        }

        when (state) {
            State.MENU -> uiZone(c) { drawMenu(it) }
            State.SETTINGS -> uiZone(c) { drawSettings(it) }
            State.LEVELS -> uiZone(c) { drawLevels(it) }
            State.PLAY -> uiZone(c) { drawHud(it) }
            State.PAUSE -> uiZone(c) { drawPause(it) }
            State.INVENTORY -> uiZone(c) { drawInv(it) }
            State.CRAFT -> uiZone(c) { drawCraft(it) }
            State.UPGRADE -> uiZone(c) { drawUpgrade(it) }
            State.OVER -> uiZone(c) { drawOver(it) }
        }

        if (flash > 0f) {
            fill.shader = null
            fill.color = Color.argb((flash * 150f).toInt().coerceIn(0, 255), 255, 40, 60)
            c.drawRect(0f, 0f, W, H, fill)
        }
        if (msgShow > 0f) {
            val a = (msgShow / 3f).coerceIn(0f, 1f)
            fill.shader = null
            fill.color = Color.argb((a * 205f).toInt().coerceIn(0, 255), 90, 0, 0)
            val bw = min(W * 0.92f, 440f * scale)
            val mr = RectF(W / 2f - bw / 2, H * 0.28f, W / 2f + bw / 2, H * 0.28f + 100f * scale)
            c.drawRoundRect(mr, 16f * scale, 16f * scale, fill)
            stroke.color = Color.argb((a * 255f).toInt().coerceIn(0, 255), 255, 80, 90)
            stroke.strokeWidth = 2.5f * scale
            c.drawRoundRect(mr, 16f * scale, 16f * scale, stroke)
            text.textAlign = Paint.Align.CENTER
            text.isFakeBoldText = true
            text.color = 0xFFFF7B85.toInt()
            text.textSize = 18f * scale
            c.drawText(msgTitle, W / 2f, mr.top + 36f * scale, text)
            text.textSize = 13f * scale
            text.color = 0xFFBFEFFF.toInt()
            c.drawText(msgSub, W / 2f, mr.top + 62f * scale, text)
            text.isFakeBoldText = false
        }
        if (fpsOn) {
            fpsFrames++
            fpsTime += dt
            if (fpsTime >= 0.5f) {
                fpsValue = (fpsFrames / fpsTime).toInt()
                fpsFrames = 0
                fpsTime = 0f
            }
            text.textSize = max(11f, 12f * scale)
            text.color = 0x99FFFFFF.toInt()
            text.textAlign = Paint.Align.RIGHT
            c.drawText("FPS " + fpsValue, W - 8f, H - 8f, text)
        }
        postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        animTime += dt
        grawDecreases(dt)
        for (i in 0..2) if (potionT[i] > 0f) potionT[i] = max(0f, potionT[i] - dt)
        if (settingsToastT > 0f) settingsToastT -= dt
        if (dailyToastT > 0f) dailyToastT -= dt
        if (mineTick > 0f) mineTick = max(0f, mineTick - dt)
        deepest = max(deepest, (py / tilePx).toInt())
        if (deepest >= 40) unlockAchievement("depth", "Глубокий копатель", "Опустился на 40 блоков")
        if (totalMined >= 200) unlockAchievement("miner200", "Упорный шахтёр", "Добыто 200 блоков за всё время")
        if (totalPlaced >= 10) unlockAchievement("builder", "Домостроитель", "Поставлено 10 блоков")
        if (state == State.PLAY && alive) {
            t += dt
            gameStartT += dt
            if (gameStartT - lastSaveT >= 30f) { lastSaveT = gameStartT; saveProgress() }
            xp += dt * 3f
            giveXp(0f)
            updatePlayer(dt)
            updateCats(dt)
            updateSpawns(dt)
            updateHunger(dt)
            walkPhase += dt * (if (abs(joyDx) > 0.1f || moveTgX >= 0f) 11f else 3f)
            if (levelKind == 1) {
                ambientT -= dt
                if (ambientT <= 0f) {
                    ambientT = 6f + Math.random().toFloat() * 9f
                    sound.ambientDrip()
                }
            }
            eventT -= dt
            if (eventT <= 0f) {
                eventT = 40f + Math.random().toFloat() * 50f
                triggerEvent()
            }
            if (holdActive) {
                holdT -= dt
                if (holdT <= 0f) {
                    holdT = 0.16f
                    tapOnBoard(holdSx, holdSy)
                }
            }
            if (levelKind == 0 && !reduceMotion) {
                leafTimer -= dt
                if (leafTimer <= 0f) {
                    leafTimer = 0.3f
                    spawnLeaf()
                }
            }
        }
        updateParticles(dt)
        shake = max(0f, shake - dt * 3f)
        flash = max(0f, flash - dt * 2.2f)
    }

    private fun grawDecreases(dt: Float) {
        if (grace > 0f) grace = max(0f, grace - dt)
        if (penalty > 0f) penalty = max(0f, penalty - dt)
        if (msgShow > 0f) msgShow = max(0f, msgShow - dt)
        if (tutorialT > 0f) tutorialT = max(0f, tutorialT - dt)
    }

    // ==================== ИГРОК ====================
    private fun playerCellX(): Int = (px / tilePx).toInt().coerceIn(0, mapW - 1)
    private fun playerCellY(): Int = (py / tilePx).toInt().coerceIn(0, mapH - 1)
    private fun cellX(v: Float): Int = (v / tilePx).toInt()
    private fun cellY(v: Float): Int = (v / tilePx).toInt()
    private fun solidAt(cx: Int, cy: Int): Boolean {
        if (cx < 0 || cy < 0 || cx >= mapW || cy >= mapH) return true
        val b = map[cy][cx]
        return b != FLOOR && b != WATER && b != PORTAL
    }
    private fun solidAtP(x: Float, y: Float): Boolean = solidAt(cellX(x), cellY(y))

    private fun inWaterAt(x: Float, y: Float): Boolean {
        val cx = cellX(x); val cy = cellY(y)
        return cx in 1 until mapW - 1 && cy in 1 until mapH - 1 && map[cy][cx] == WATER
    }
    private fun playerInWater(): Boolean = inWaterAt(px, py + tilePx * 0.12f)

    private fun switchDimension() {
        levelKind = 1 - levelKind
        unlockAchievement("portal", "Портал", "Первое путешествие между мирами")
        giveXp(25f)
        startLevel(true)
        msgShow = 2.5f
        msgTitle = if (levelKind == 1) "🌀 Вход в шахту" else "☀ Возвращение на поверхность"
        msgSub = worldName + " • +25 XP"
        sound.portal()
    }

    // ==================== ЕЖЕДНЕВНОЕ ЗАДАНИЕ ====================
    private fun ensureDaily() {
        val df = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        if (dailyDay != df) {
            dailyDay = df
            val p = java.util.Random(df.hashCode().toLong())
            dailyType = p.nextInt(4)
            dailyTarget = when (dailyType) {
                0 -> 20 + p.nextInt(21)
                1 -> 5 + p.nextInt(6)
                2 -> 2 + p.nextInt(3)
                else -> 1 + p.nextInt(2)
            }
            dailyProg = 0
            dailyDone = false
            saveDaily()
        }
    }

    private fun saveDaily() {
        prefs.edit().putString("dailyDay", dailyDay).putInt("dailyType", dailyType)
            .putInt("dailyTarget", dailyTarget).putInt("dailyProg", dailyProg)
            .putBoolean("dailyDone", dailyDone).apply()
    }

    private fun dailyTick(type: Int) {
        if (!dailyDone && dailyType == type && dailyProg < dailyTarget) {
            dailyProg++
            saveDaily()
        }
    }

    private fun dailyDesc(): String = when (dailyType) {
        0 -> "⛏ Добудь блоков: " + dailyProg + "/" + dailyTarget
        1 -> "🍖 Съешь еды: " + dailyProg + "/" + dailyTarget
        2 -> "😻 Приручи котиков: " + dailyProg + "/" + dailyTarget
        else -> "🌍 Пройди миров: " + dailyProg + "/" + dailyTarget
    }

    private fun dailyReward(): Int = 60 + level * 10

    private fun dailyPanel(): RectF {
        val s = scale
        val bw = min(W * 0.9f, 380f * s)
        val bottom = safeBottom()
        return RectF(W / 2f - bw / 2, bottom - 64f * s, W / 2f + bw / 2, bottom)
    }

    private fun dailyClaim() {
        if (dailyProg >= dailyTarget && !dailyDone) {
            dailyDone = true
            val rw = dailyReward()
            giveXp(rw.toFloat())
            points += rw / 10
            saveDaily()
            dailyToasted = "Задание дня: +" + rw + " XP и " + rw / 10 + " очков!"
            dailyToastT = 2.5f
            sound.levelUp()
        }
    }

    private fun updatePlayer(dt: Float) {
        val t = tilePx
        val inWater = playerInWater()
        if (inWater != wasInWater) {
            wasInWater = inWater
            if (inWater) {
                sound.splash()
                spawnBurst(px, py + t * 0.2f, 0xFF8FDAFF.toInt())
            }
        }
        val speed = 175f * scale * (1f + upg[1] * 0.06f) * (if (potionT[0] > 0f) 1.5f else 1f) * (if (inWater) 0.55f else 1f)
        var hx = 0f
        if (joyOn) {
            val maxD = 70f * scale
            val nx = (joyDx / maxD).coerceIn(-1f, 1f)
            hx = nx * speed
        } else if (moveTgX >= 0f) {
            val tx = moveTgX * t + t / 2
            val ddx = tx - px
            if (abs(ddx) < 10f) moveTgX = -1f
            else hx = if (ddx > 0f) speed * 0.9f else -speed * 0.9f
        }
        if (hx > 0.1f) lookDir = 1 else if (hx < -0.1f) lookDir = -1
        val hw = t * 0.30f
        val hh = t * 0.40f
        val xNew = px + hx * dt
        if (hx > 0f) {
            val front = cellX(xNew + hw)
            if (!solidAt(front, cellY(py - hh * 0.2f)) && !solidAt(front, cellY(py + hh * 0.4f))) px = xNew
            else px = front * t - hw
        } else if (hx < 0f) {
            val front = cellX(xNew - hw)
            if (!solidAt(front, cellY(py - hh * 0.2f)) && !solidAt(front, cellY(py + hh * 0.4f))) px = xNew
            else px = (front + 1) * t + hw
        }
        if (jumpQueued && onGround) {
            vy = -t * 14f
            onGround = false
            jumpQueued = false
            sound.tick()
        }
        val grav = t * 64f
        vy += grav * dt
        if (inWater) {
            vy = min(vy, t * 14f)     // медленное падение в воде
            vy -= t * 46f * dt         // плавучесть
        }
        if (vy > t * 36f) vy = t * 36f
        val yNew = py + vy * dt
        val feet = yNew + hh
        val footRow = cellY(feet)
        val belowL = solidAt(cellX(px - hw), footRow)
        val belowR = solidAt(cellX(px + hw), footRow)
        if (vy > 0f) {
            if (belowL || belowR) {
                py = footRow * t - hh
                vy = 0f
                onGround = true
            } else {
                py = yNew
                onGround = false
            }
        } else {
            onGround = false
            val headRow = cellY(yNew - hh)
            if (solidAt(cellX(px - hw), headRow) || solidAt(cellX(px + hw), headRow)) {
                py = (headRow + 1) * t + hh
                vy = 0f
            } else {
                py = yNew
            }
        }
        px = px.coerceIn(t * 0.8f, mapW * t - t * 0.8f)
        py = py.coerceIn(t * 1.2f, mapH * t - t * 1.2f)

        // автопереход через портал
        if (state == State.PLAY && map[cellY(py)][playerCellX()] == PORTAL) {
            switchDimension()
        }
    }

    private fun updateHunger(dt: Float) {
        val decay = (0.10f - upg[5] * 0.006f).coerceAtLeast(0.03f)
        hunger = max(-10f, hunger - decay * dt)
        if (hunger <= 0f) damagePlayer(1.2f * dt)
    }

    // ==================== МИР / ГЕНЕРАЦИЯ ====================
    private fun startLevel(keepInv: Boolean = false) {
        state = State.PLAY
        alive = true
        won = false
        cats.clear()
        particles.clear()
        if (!keepInv) {
            inv.clear()
            inv.add(ItemStack(IT_PICK_WOOD, 1))
            inv.add(ItemStack(IT_SHO_WOOD, 1))
            inv.add(ItemStack(WOOD, 8))
            sel = -1
            hp = maxHp()
            hunger = maxHunger()
            grace = 4f
        } else {
            sel = -1
            grace = 1.5f
        }
        spawnTimer = 2f
        gameStartT = 0f
        goal = 0
        oreMined = 0
        scroll = 0
        craftScroll = 0
        joyOn = false
        moveTgX = -1f
        moveTgY = -1f
        genWorld()
        buildMini()
        if (levelKind == 0 && levelIdx % 10 == 0) {
            val bx = mapW / 2 * tilePx
            val by = (surfaceTop.getOrElse(mapW / 2) { 40 }) * tilePx - tilePx * 0.5f
            val boss = Cat(bx, by, 18f + levelIdx * 0.3f, 0f, 0f, 1, 0f)
            boss.boss = true
            cats.add(boss)
            msgShow = 3f
            msgTitle = "👑 Король тилкайо!"
            msgSub = "Победи его, чтобы открыть следующий мир"
        }
        weather = if (reduceMotion) 0 else when {
            levelKind == 1 -> 0
            levelIdx % 7 == 0 -> 1
            levelIdx % 9 == 0 -> 2
            else -> 0
        }
        biome = if (levelKind == 1) levelIdx % 3 else (levelIdx / 7) % 3
        runKills = 0
        runStXp = xp
        tutorialT = if (levelKind == 0 && levelIdx == 1) 16f else 0f
        lastSaveT = 0f
        val sc = mapW / 2
        val ss = if (surfaceTop.size > sc) surfaceTop[sc] else 40
        px = sc * tilePx + tilePx / 2f
        py = ss * tilePx - tilePx * 0.6f
        vy = 0f
        onGround = false
        sound.start()
    }

    private fun maxHp(): Float = 20f + upg[0] * 4f
    private fun maxHunger(): Float = 20f + upg[4] * 2f

    private fun genWorld() {
        val seed = levelIdx * 7919L + levelKind * 104729L + 31337L + userSeed
        worldSeed = seed
        val p = java.util.Random(seed)
        mapW = 140
        mapH = 96
        map = Array(mapH) { IntArray(mapW) { STONE } }
        blockDmg = Array(mapH) { FloatArray(mapW) }
        torchGrid = Array(mapH) { BooleanArray(mapW) }
        for (cx in 0 until mapW) map[mapH - 1][cx] = BEDROCK
        for (cy in 0 until mapH) { map[cy][0] = BEDROCK; map[cy][mapW - 1] = BEDROCK }
        val region = if (levelKind == 0) maxOf(1, 3 - levelIdx / 40) else when (levelIdx) {
            in 1..10 -> 0
            in 11..20 -> 1
            else -> 2
        }
        val pickOre: (Float) -> Int = { r ->
            if (levelKind == 0) {
                if (r < 0.50f) COAL else if (r < 0.75f) IRON else if (r < 0.88f) GOLD else EMERALD
            } else {
                when (region) {
                    0 -> if (r < 0.6f) COAL else IRON
                    1 -> if (r < 0.35f) IRON else if (r < 0.6f) GOLD else if (r < 0.8f) REDSTONE else LAPIS
                    else -> if (r < 0.3f) GOLD else if (r < 0.5f) EMERALD else if (r < 0.75f) DIAMOND else OBSIDIAN
                }
            }
        }
        if (levelKind == 1) {
            // шахта целиком под землёй
            for (cy in 1 until mapH - 2) for (cx in 1 until mapW - 1) map[cy][cx] = STONE
            surfaceTop = IntArray(mapW)
            surfaceMean = -1000
            carveCaves(p, 8, 42)
            repeat(200) {
                val cx = p.nextInt(mapW - 2) + 1
                val cy = 3 + p.nextInt(mapH - 20)
                if (map[cy][cx] == STONE) map[cy][cx] = pickOre(p.nextFloat())
                repeat(2 + p.nextInt(4)) {
                    val ex = (cx + p.nextInt(3) - 1).coerceIn(1, mapW - 2)
                    val ey = (cy + p.nextInt(3) - 1).coerceIn(2, mapH - 10)
                    if (map[ey][ex] == STONE) map[ey][ex] = pickOre(p.nextFloat())
                }
            }
            // стартовая камера
            val cc = mapW / 2
            val cr = mapH / 2
            for (dy in -3..3) for (dx in -4..4) {
                val cxcell = (cc + dx).coerceIn(1, mapW - 2)
                val cycell = (cr + dy).coerceIn(1, mapH - 3)
                if (map[cycell][cxcell] != BEDROCK) map[cycell][cxcell] = FLOOR
            }
            surfaceTop = IntArray(mapW) { cr }
        } else {
            // поверхность Terraria: небо / трава / земля / камень
            val base = (mapH * 0.30f).toInt()
            surfaceTop = IntArray(mapW)
            var prev = base
            for (cx in 1 until mapW - 1) {
                var h = base + p.nextInt(7) - 3
                if (h < prev - 2) h = prev - 2 else if (h > prev + 2) h = prev + 2
                h = ((h + base + 1) * 0.5f).toInt()
                prev = h
                surfaceTop[cx] = h.coerceIn(8, mapH - 22)
            }
            surfaceMean = surfaceTop.sum() / mapW
            for (cy in 1 until mapH - 1) for (cx in 1 until mapW - 1) {
                val s = surfaceTop[cx]
                when {
                    cy < s -> map[cy][cx] = FLOOR
                    cy < s + 3 -> map[cy][cx] = DIRT
                    else -> map[cy][cx] = STONE
                }
            }
            // деревья
            repeat(mapW / 14 + 1) {
                val cx = 3 + p.nextInt(mapW - 6)
                val s = surfaceTop[cx]
                if (s > 10 && s < mapH - 20) {
                    val hh = 3 + p.nextInt(3)
                    for (k in 0 until hh + 1) if (s - 1 - k > 1) map[s - 1 - k][cx] = WOOD
                }
            }
            // руды
            repeat(120) {
                val cx = p.nextInt(mapW - 2) + 1
                val depth = mapH - surfaceTop[cx] - 20
                val cy = surfaceTop[cx] + 5 + (if (depth > 0) p.nextInt(depth) else 5)
                if (cy in 2 until mapH - 2 && map[cy][cx] == STONE) map[cy][cx] = pickOre(p.nextFloat())
                repeat(1 + p.nextInt(3)) {
                    val ex = (cx + p.nextInt(3) - 1).coerceIn(1, mapW - 2)
                    val ey = (cy + p.nextInt(3) - 1).coerceIn(2, mapH - 2)
                    if (map[ey][ex] == STONE) map[ey][ex] = pickOre(p.nextFloat())
                }
            }
            carveCaves(p, 5, 30)
            // поляна для спавна
            val sc = mapW / 2
            val ss = surfaceTop[sc]
            for (dx in -2..2) for (dy in -3..-1) {
                val cxcell = (sc + dx).coerceIn(1, mapW - 2)
                val cycell = (ss + dy).coerceIn(1, mapH - 2)
                if (map[cycell][cxcell] != BEDROCK) map[cycell][cxcell] = FLOOR
            }
            // озёра на поверхности (не в спавне)
            repeat(2 + p.nextInt(3)) {
                val lx = 6 + p.nextInt(mapW - 16)
                val lw = 4 + p.nextInt(5)
                for (dx in 0 until lw) {
                    val lcx = (lx + dx).coerceIn(1, mapW - 2)
                    if (abs(lcx - mapW / 2) < 7) continue
                    val lt = surfaceTop.getOrElse(lcx) { base }
                    val depth = if (dx == 0 || dx == lw - 1) 1 else 2
                    for (dy in 0 until depth) {
                        val lcy = lt + dy
                        if (lcy in 1..mapH - 4 && map[lcy][lcx] != BEDROCK && map[lcy][lcx] != WOOD) {
                            map[lcy][lcx] = WATER
                        }
                    }
                }
            }
        }
        // сундуки-сокровища (секретные локации)
        treasureLeft = 0
        if (levelKind == 0) {
            repeat(1 + levelIdx / 20) {
                val cx = 5 + p.nextInt(mapW - 10)
                val ty = surfaceTop.getOrElse(cx) { 40 }
                if (ty in 5..mapH - 4 && map[ty][cx] == DIRT && map[ty - 1][cx] == FLOOR) {
                    map[ty][cx] = CHEST
                    treasureLeft++
                }
            }
        } else {
            repeat(1 + levelIdx / 30) {
                val cx = 4 + p.nextInt(mapW - 8)
                for (cy in mapH / 2 until mapH - 4) {
                    if (map[cy][cx] == STONE && map[cy - 1][cx] == FLOOR) {
                        map[cy][cx] = CHEST
                        treasureLeft++
                        break
                    }
                }
            }
        }
        if (levelKind == 0) {
            // сталактиты в пещерах — не дают проходу стать скучным
            var decoLeft = 26
            var guard = 0
            while (decoLeft > 0 && guard < 700) {
                guard++
                val cx = 2 + p.nextInt(mapW - 4)
                val cy = 6 + p.nextInt(mapH - 14)
                if (map[cy][cx] != FLOOR || map[cy - 1][cx] == FLOOR) continue
                if (map[cy + 1][cx] != FLOOR || map[cy + 4][cx] != FLOOR) continue
                map[cy][cx] = STONE
                if (p.nextBoolean()) map[cy + 1][cx] = STONE
                decoLeft--
            }
        }
        // порталы: в мире — на правом краю, в шахте — у спавна
        if (levelKind == 0) {
            val pcx = mapW - 3
            val ps = surfaceTop.getOrElse(pcx) { 40 }
            for (dy in 0..1) {
                val pcy = (ps - dy).coerceIn(2, mapH - 4)
                map[pcy][pcx] = PORTAL
            }
            // неглубокая дорожка к порталу, чтобы до него легко дойти
            for (dx in 1..4) {
                val pxy = (pcx - dx).coerceIn(1, mapW - 2)
                map[surfaceTop.getOrElse(pxy) { ps }][pxy] = PORTAL
            }
        } else {
            val ccx = mapW / 2 + 4
            val ccy = mapH / 2 - 1
            if (map[ccy][ccx] == FLOOR) {
                map[ccy][ccx] = PORTAL
                map[ccy][ccx - 1] = PORTAL
            }
        }
        goalNeed = if (levelKind == 0) 16 else 14
        catCount = if (levelKind == 0) 2 + levelIdx / 12 else 2 + levelIdx / 6
        worldName = if (levelKind == 0) {
            val a = arrayOf("Луна", "Остров", "Скала", "Туман", "Заря", "Гром", "Тихий", "Вольный", "Медовый", "Янтарный")
            val b = arrayOf("дол", "край", "лес", "поле", "холм", "берег")
            a[p.nextInt(a.size)] + "-" + b[p.nextInt(b.size)]
        } else {
            val c = arrayOf("Глубь", "Жила", "Тьма", "Звон", "Эхо")
            val d = arrayOf("шахта", "рудник", "грот", "туннель")
            c[p.nextInt(c.size)] + "-" + d[p.nextInt(d.size)]
        }
    }

    private fun carveCaves(p: java.util.Random, count: Int, steps: Int) {
        repeat(count) {
            var cx = 2 + p.nextInt(mapW - 4)
            var cy = if (levelKind == 0) surfaceTop[cx] + 6 + p.nextInt(26) else 4 + p.nextInt(mapH - 26)
            var dir = if (p.nextBoolean()) 1 else -1
            var stepsLeft = steps
            while (stepsLeft > 0) {
                stepsLeft--
                if (cx in 2 until mapW - 2 && cy in 2 until mapH - 7) {
                    for (dyy in 0..1) for (dxx in 0..1) {
                        val ex = cx + dxx
                        val ey = cy + dyy
                        if (map[ey][ex] != BEDROCK) map[ey][ex] = FLOOR
                    }
                    val r = p.nextFloat()
                    if (r < 0.5f) cy += 1 else if (r < 0.66f) cy -= 1
                    cx += dir
                    if (p.nextFloat() < 0.22f) dir = -dir
                }
            }
        }
    }

    // ==================== МИНИ-КАРТА ====================
    private fun miniColor(b: Int, cy: Int, cx: Int): Int = when {
        b == FLOOR -> 0x00000000.toInt()
        b == BEDROCK -> 0xFF3E2A23.toInt()
        b == WOOD -> 0xFF5C4425.toInt()
        b == DIRT -> if (cy > 0 && map[cy - 1][cx] == FLOOR) 0xFF5DB844.toInt() else 0xFF8B6B43.toInt()
        b == BAR -> 0xFFB08968.toInt()
        b == CHEST -> 0xFFFFD75E.toInt()
        b == WATER -> 0xFF3E86E8.toInt()
        b == PORTAL -> 0xFFB45AE6.toInt()
        isOre(b) -> 0xFFE8C435.toInt()
        else -> 0xFF7C8790.toInt()
    }

    private fun buildMini() {
        if (mapW < 2 || mapH < 2) return
        miniBmp?.recycle()
        miniBmp = Bitmap.createBitmap(mapW, mapH, Bitmap.Config.ARGB_8888)
        val mb = miniBmp
        if (mb != null) {
            for (cy in 0 until mapH) for (cx in 0 until mapW) {
                mb.setPixel(cx, cy, miniColor(map[cy][cx], cy, cx))
            }
        }
    }

    private fun miniPaintCell(cx: Int, cy: Int) {
        if (cx < 0 || cy < 0 || cx >= mapW || cy >= mapH) return
        val mb = miniBmp ?: return
        mb.setPixel(cx, cy, miniColor(map[cy][cx], cy, cx))
    }

    private fun drawMinimap(c: Canvas, s: Float) {
        val mb = miniBmp ?: return
        if (mapW < 2) return
        val mw = min(150f * s, W * 0.3f)
        val mh = mw * mapH / mapW
        val x = 12f * s
        val y = 112f * s
        fill.shader = null
        fill.color = 0xCC101A12.toInt()
        c.drawRoundRect(RectF(x - 3f * s, y - 3f * s, x + mw + 3f * s, y + mh + 3f * s), 8f * s, 8f * s, fill)
        c.drawBitmap(mb, null, RectF(x, y, x + mw, y + mh), fill)
        val t = tilePx
        fill.color = 0xFFFFFFFF.toInt()
        c.drawCircle(x + mw * (px / (mapW * t)), y + mh * (py / (mapH * t)), 3.5f * s, fill)
        fill.color = 0xFFFF5A6A.toInt()
        for (cat in cats) {
            c.drawCircle(x + mw * (cat.x / (mapW * t)), y + mh * (cat.y / (mapH * t)), 2.6f * s, fill)
        }
    }

    private fun drawTutorial(c: Canvas, s: Float) {
        if (tutorialT <= 0f) return
        text.textAlign = Paint.Align.CENTER
        text.color = 0xEFFFFFFF.toInt()
        text.isFakeBoldText = true
        text.textSize = 15f * s
        val yb = H - 200f * s
        c.drawText("ДЖОЙСТИК — движение  •  КНОПКА ▲ — прыжок", W / 2f, yb, text)
        text.textSize = 13f * s
        c.drawText("Тап по блоку рядом — добыча / атака / установка", W / 2f, yb + 24f * s, text)
        c.drawText("Цель: добудь блоков " + goal + "/" + goalNeed + " (начни с земли и камня)", W / 2f, yb + 46f * s, text)
        text.isFakeBoldText = false
    }

    // ==================== ДЕЙСТВИЯ ====================
    private fun handItem(): Int = if (sel in 0 until inv.size) inv[sel].item else 0

    private fun tapOnBoard(sx: Float, sy: Float) {
        val t = tilePx
        val camX = if (mapW * t <= W) (W - mapW * t) / 2f else (W / 2f - px).coerceIn(-(mapW * t - W), 0f)
        val camY = if (mapH * t <= H) (H - mapH * t) / 2f else (H / 2f - py).coerceIn(-(mapH * t - H), 0f)
        val wx = sx - camX - t / 2
        val wy = sy - camY - t / 2
        val cx = cellX(wx)
        val cy = cellY(wy)
        if (cx < 0 || cy < 0 || cx >= mapW || cy >= mapH) return
        if (map[cy][cx] == PORTAL) {
            switchDimension()
            return
        }
        if (isFishFood(handItem())) {
            val cand = cats.find { !it.tame && cellX(it.x) == cx && cellY(it.y) == cy }
            if (cand != null) { tameCat(cand); return }
        }
        val pcx = playerCellX()
        val pcy = playerCellY()
        val dist = max(abs(cx - pcx), abs(cy - pcy))
        if (toolKind(handItem()) == 4 && dist <= 1) {
            val cat = cats.find { cellX(it.x) == cx && cellY(it.y) == cy }
            if (cat != null) { hitCat(cat); return }
        }
        if (dist > 1) {
            moveTgX = cx.toFloat()
            moveTgY = cy.toFloat()
            return
        }
        val block = map[cy][cx]
        if (block == FLOOR) {
            val hand = handItem()
            if (hand == IT_BARR || hand == IT_TORCH) {
                placeHand(cx, cy, hand)
                return
            }
            moveTgX = cx.toFloat()
            moveTgY = cy.toFloat()
        } else if (block != BEDROCK) {
            mineCell(cx, cy)
        } else {
            moveTgX = cx.toFloat()
            moveTgY = cy.toFloat()
        }
    }

    private fun blockNeedTier(b: Int): Int = when (b) {
    DIAMOND -> 3; EMERALD -> 2; GOLD -> 2; IRON -> 1; REDSTONE -> 1; LAPIS -> 1
    OBSIDIAN -> 4; else -> 0
}
    private fun tierName(t: Int): String = when (t) { 1 -> "каменная"; 2 -> "железная"; 3 -> "алмазная"; 4 -> "золотая/алмазная"; else -> "любая" }

    private fun mineCell(cx: Int, cy: Int) {
        val b = map[cy][cx]
        mineTick = 0.35f
        if (b == FLOOR || b == BEDROCK || b == WATER || b == PORTAL) return
        val need = blockNeedTier(b)
        if (need > 0 && (toolKind(handItem()) != 1 || toolTier(handItem()) < need) && msgShow <= 0f) {
            msgShow = 2f
            msgTitle = "🔨 Нужен кирка+" + tierName(need)
            msgSub = blockName(b) + " слишком прочный для этого инструмента"
        }
        val rate = mineRate(handItem(), b) * (1f + upg[2] * 0.1f)
        blockDmg[cy][cx] += rate
        if (blockDmg[cy][cx] >= blockHardness(b)) {
            breakBlock(cx, cy)
            return
        }
        sound.tick()
    }

    private fun breakBlock(cx: Int, cy: Int) {
        val b = map[cy][cx]
        unlockAchievement("miner", "Копатель", "Добыт первый блок")
        if (b == DIAMOND) unlockAchievement("diamond", "Алмазная жила", "Найден алмаз")
        val wx = cx * tilePx + tilePx / 2
        val wy = cy * tilePx + tilePx / 2
        blockDmg[cy][cx] = 0f
        map[cy][cx] = FLOOR
        miniPaintCell(cx, cy)
        spawnBurst(wx, wy, blockColor(b))
        if (b != BAR) {
            if (b == CHEST) {
                treasureLeft = max(0, treasureLeft - 1)
                goal++
                giveXp(40f)
                msgShow = 2.8f
                msgTitle = "🎁 СОКРОВИЩЕ! +40 XP"
                msgSub = "Держи самоцвет!"
                addItem(if (Math.random() < 0.5) EMERALD else DIAMOND, 1)
            } else {
                addItem(b, 1)
                if (isOre(b)) { oreMined++; giveXp(4f) } else giveXp(1f)
                totalMined++
                prefs.edit().putInt("totalMined", totalMined).apply()
                goal++
            }
        } else {
            addItem(WOOD, 1)
            giveXp(1f)
        }
                    sound.breakBlock(isOre(b), b == DIRT || b == FLOOR || b == WATER, b == WOOD || b == BAR)
        dailyTick(0)
        if (Math.random() < 0.10) addItem(FOOD_BASE + (Math.random() * 60).toInt().coerceIn(0, 59), 1)
        checkGoal()
    }

    private fun placeHand(cx: Int, cy: Int, item: Int) {
        if (item == IT_BARR) {
            if (!solidAt(cx, cy)) {
                map[cy][cx] = BAR
                blockDmg[cy][cx] = 0f
                miniPaintCell(cx, cy)
                removeItem(item, 1)
                totalPlaced++
                prefs.edit().putInt("totalPlaced", totalPlaced).apply()
                sound.place()
            }
        } else if (item == IT_TORCH) {
            if (!solidAt(cx, cy)) {
                torchGrid[cy][cx] = true
                removeItem(item, 1)
                totalPlaced++
                prefs.edit().putInt("totalPlaced", totalPlaced).apply()
                sound.place()
            }
        }
    }

    private fun hitCat(cat: Cat) {
        if (penalty > 0f && !cat.boss) return
        val dmg = (swordDmg(handItem()) + upg[3]) * (if (cat.boss) 1f else 1.4f)
        cat.hp -= dmg
        spawnBurst(cat.x, cat.y, 0xFFFF6B81.toInt())
        if (vibroOn) vibrate(if (cat.boss) 60 else 25)
        sound.catHurt()
        if (cat.hp <= 0) killCat(cat)
        if (!cat.boss) catPenalty()
        else if (penalty > 0f) penalty = 0f
    }

    private fun catPenalty() {
        penalty = 10f
        msgShow = 3f
        msgTitle = "🚫 ЗАПРЕЩЕНО БИТЬ КОШЕК!"
        msgSub = "Они милые! 💔 -50 HP • оружие заблокировано 10 с"
        if (sel in 0 until inv.size && isWeapon(inv[sel].item)) sel = -1
        damagePlayer(50f)
    }

    private fun killCat(c: Cat) {
        cats.remove(c)
        runKills++
        if (runKills >= 10) unlockAchievement("kill10", "Охотник на котов", "10 побед за забег")
        sound.catDeath()
        for (i in 0..15) spawnBurst(c.x + rand(-tilePx, tilePx), c.y + rand(-tilePx, tilePx), if (c.boss) 0xFFFFD54A.toInt() else 0xFFFF6B81.toInt())
        if (c.boss) {
            addItem(GOLD, 4); addItem(DIAMOND, 2); giveXp(30f); unlockAchievement("boss", "Победитель короля", "Ты одолел Короля тилкайо")
        } else {
            addItem(FOOD_BASE + (Math.random() * 60).toInt().coerceIn(0, 59), 1)
            giveXp(3f)
            grace = max(grace, 60f)
        }
    }

    private fun checkGoal() {
        if (alive && goal >= goalNeed) {
            won = true
            val bonus = goalNeed * 3
            giveXp(bonus.toFloat())
            unlockAchievement("win", "Победитель", "Пройден мир")
            alive = false
            state = State.OVER
            if (levelKind == 0) { if (levelIdx > bestWorld) { bestWorld = levelIdx; prefs.edit().putInt("bestWorld", bestWorld).apply() } }
            else { if (levelIdx > bestMine) { bestMine = levelIdx; prefs.edit().putInt("bestMine", bestMine).apply() } }
            if (maxOf(bestWorld, bestMine) >= 5) unlockAchievement("worlds", "Путешественник", "Пройдено 5 миров и шахт")
            dailyTick(3)
            sound.over()
        }
    }

    // ==================== ИНВЕНТАРЬ ====================
    private fun addItem(item: Int, count: Int) {
        if (count <= 0) return
        for (s in inv) if (s.item == item) { s.count += count; return }
        if (inv.size < 16) inv.add(ItemStack(item, count))
    }

    private fun countItem(item: Int): Int = inv.filter { it.item == item }.sumOf { it.count }

    private fun removeItem(item: Int, n: Int): Boolean {
        var left = n
        val it = inv.iterator()
        while (it.hasNext()) {
            val s = it.next()
            if (s.item == item) {
                val take = min(left, s.count)
                s.count -= take
                left -= take
                if (s.count <= 0) it.remove()
                if (left <= 0) break
            }
        }
        return left <= 0
    }

    private fun tryConsume(cost: List<Pair<Int, Int>>): Boolean {
        for ((it, n) in cost) if (countItem(it) < n) return false
        for ((it, n) in cost) removeItem(it, n)
        return true
    }

    private fun craftRecipe(r: Recipe) {
        if (tryConsume(r.cost)) {
            addItem(r.result, r.count)
            giveXp(2f)
            sound.place()
        }
    }

    private fun eatItem(idx: Int) {
        if (idx !in 0 until inv.size) return
        val item = inv[idx].item
        sound.eat()
        if (isPotion(item)) {
            removeItem(item, 1)
            unlockAchievement("potion", "Зельевар", "Выпито зелье")
            when (item) {
                POTION_BASE -> { hp = min(maxHp(), hp + 12f); spawnBurst(px, py - tilePx * 0.4f, 0xFFFF5470.toInt()) }
                POTION_BASE + 1 -> potionT[0] = potionT[0].coerceAtLeast(30f)
                POTION_BASE + 2 -> potionT[1] = potionT[1].coerceAtLeast(30f)
                POTION_BASE + 3 -> potionT[2] = potionT[2].coerceAtLeast(20f)
            }
            return
        }
        val f = foodOf(item) ?: return
        hunger = min(maxHunger(), hunger + f.hunger.toFloat())
        if (f.heal != 0) hp = min(maxHp(), hp + f.heal.toFloat())
        removeItem(item, 1)
        totalFood++
        prefs.edit().putInt("foodCount", totalFood).apply()
        if (totalFood >= 20) unlockAchievement("food", "Гурман", "Съедено 20 порций еды")
        dailyTick(1)
    }

    private fun giveXp(add: Float) {
        if (add != 0f) {
            xp += add
            totalXp += add
        }
        if (totalXp >= 1500f) unlockAchievement("rich", "Зажиточный", "1500 XP накоплено")
        var leveled = false
        while (xp >= nextNeed) {
            xp -= nextNeed
            level++
            points++
            nextNeed = 30f + (level - 1) * 20f
            leveled = true
        }
        if (leveled) {
            sound.levelUp()
            saveProgress()
            if (level >= 5) unlockAchievement("lvl5", "Опытный игрок", "5 уровень")
        }
    }

    // ==================== КОТЫ ====================
    private fun triggerEvent() {
        when ((Math.random() * 3).toInt()) {
            0 -> { // дождь из рыбы
                repeat(3) { addItem(FOOD_BASE + 17 + (Math.random() * 4).toInt().coerceIn(0, 3), 1) }
                msgShow = 3f; msgTitle = "🐟 Дождь из рыбы!"; msgSub = "+3 рыбы в рюкзак"
                spawnBurst(px, py - tilePx * 0.4f, 0xFF6FE3FF.toInt())
            }
            1 -> { // метеоритный дождь
                repeat(2) { addItem(listOf(IRON, GOLD, COAL, DIAMOND)[(Math.random() * 4).toInt()], 1) }
                msgShow = 3f; msgTitle = "☄ Метеоритный дождь!"; msgSub = "+2 руды"
                spawnBurst(px, py - tilePx * 0.4f, 0xFFFFD54A.toInt())
            }
            else -> { // удачный момент
                giveXp(15f)
                msgShow = 3f; msgTitle = "✨ Удачный момент!"; msgSub = "+15 XP"
            }
        }
    }

    private fun spawnLeaf() {
        val t = tilePx
        val cx = 2 + (Math.random() * (mapW - 4)).toInt()
        val cy = surfaceTop.getOrElse(cx) { 40 } - 3
        if (cy < 2) return
        particles.add(
            Particle(
                cx * t + rand(0f, t), cy * t + t,
                rand(-12f, 12f) * scale, rand(18f, 42f) * scale,
                rand(2.4f, 4.5f), rand(0f, 1f),
                if (Math.random() < 0.3) 0xFF9C6B30.toInt() else 0xFF4C8C3F.toInt(),
                2.5f * scale
            )
        )
    }

    private fun unlockAchievement(key: String, title: String, sub: String) {
        if (prefs.getBoolean("ach_" + key, false)) return
        prefs.edit().putBoolean("ach_" + key, true).apply()
        achCount++
        prefs.edit().putInt("achCount", achCount).apply()
        msgShow = 3.5f
        msgTitle = "🏆 Достижение: " + title
        msgSub = sub + " • всего: " + achCount
        sound.levelUp()
    }

    private fun updateSpawns(dt: Float) {
        if (grace > 0f) return
        if (cats.size >= catCount) return
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = rand(2.2f, 4.5f) * (if (levelKind == 0) (1f - levelIdx * 0.003f) else (1f - levelIdx * 0.012f)).coerceAtLeast(0.4f)
            spawnCat()
        }
    }

    private fun spawnCat() {
        val t = tilePx
        val pccx = playerCellX()
        val side = if (Math.random() < 0.5) -1 else 1
        val dist = 9 + (Math.random() * 14).toInt()
        val cx = (pccx + side * dist).coerceIn(1, mapW - 2)
        var cy = (py / t).toInt().coerceIn(2, mapH - 3)
        while (cy < mapH - 3 && !solidAt(cx, cy)) cy++
        if (cy >= mapH - 3) cy = surfaceTop.getOrElse(cx) { mapH / 2 }
        val cat = Cat(cx * t + t / 2, cy * t - t * 0.35f, 4f, 0f, 0f, side, 0f)
        cats.add(cat)
        sound.meow()
    }

    private fun updateCats(dt: Float) {
        val t = tilePx
        val catSpeed = 66f * scale * (if (levelKind == 0) (1f + levelIdx * 0.006f) else (1f + levelIdx * 0.03f))
        val chase = grace <= 0f && potionT[2] <= 0f
        val hw = t * 0.34f
        val hh = t * 0.28f
        val it = cats.iterator()
        while (it.hasNext()) {
            val c = it.next()
            if (c.calm > 0f) c.calm -= dt
            val pdx = px - c.x
            val pdy = py - c.y
            val dist = hypot(pdx, pdy)
            if (dist > t * 40f) {
                it.remove()
                if (cats.isEmpty()) grace = max(grace, 60f)
                continue
            }
            // гравитация кота
            c.vy += t * 64f * dt
            if (c.vy > t * 36f) c.vy = t * 36f
            val fy = c.y + c.vy * dt
            val footRow = cellY(fy + hh)
            val grounded = solidAt(cellX(c.x - hw), footRow) || solidAt(cellX(c.x + hw), footRow)
            if (c.vy > 0f && grounded) {
                c.y = footRow * t - hh
                c.vy = 0f
            } else {
                c.y = fy
            }
            // погоня по земле
            if (c.tame) {
                val push = when {
                    dist > t * 3.2f -> 1f
                    dist < t * 1.4f -> -1f
                    else -> 0f
                }
                if (push != 0f) {
                    val dir = if (pdx * push > 0f) 1 else -1
                    c.dir = dir
                    val xn = c.x + dir * catSpeed * 0.9f * dt
                    val front = cellX(xn + dir * hw)
                    if (!solidAt(front, cellY(c.y - hh * 0.2f)) && !solidAt(front, cellY(c.y + hh * 0.3f))) c.x = xn
                    else if (grounded) c.vy = -t * 13f
                }
                c.petRe += dt
                if (c.petRe >= 8f) {
                    c.petRe = 0f
                    giveXp(1f)
                    spawnBurst(c.x, c.y - t * 0.4f, 0xFFFF6B81.toInt())
                }
            } else if (chase && dist > t * 0.5f) {
                val dir = if (pdx > 0f) 1 else -1
                c.dir = dir
                val xn = c.x + dir * catSpeed * dt
                val front = cellX(xn + dir * hw)
                val frontFree = !solidAt(front, cellY(c.y - hh * 0.2f)) && !solidAt(front, cellY(c.y + hh * 0.3f))
                val pitAhead = grounded && !solidAt(front, footRow)
                if (frontFree && !pitAhead) {
                    c.x = xn
                } else if (grounded) {
                    c.vy = -t * 14.5f
                }
            } else if (!chase && c.calm <= 0f) {
                c.x += cos(animTime * 0.7f + c.hp) * catSpeed * 0.3f * dt
            }
            // грызёт баррикады
            val ccx = cellX(c.x)
            val ccy = cellY(c.y)
            if (!c.tame) {
                for ((dx, dy) in listOf(0 to 1, 1 to 0, -1 to 0)) {
                    val bx = ccx + dx
                    val by = ccy + dy
                    if (bx in 0 until mapW && by in 0 until mapH && map[by][bx] == BAR) {
                        blockDmg[by][bx] += 3f * dt
                        if (blockDmg[by][bx] >= 35f) {
                            blockDmg[by][bx] = 0f
                            map[by][bx] = FLOOR
                            miniPaintCell(bx, by)
                            addItem(WOOD, 1)
                            spawnBurst(bx * t + t / 2, by * t + t / 2, blockColor(BAR))
                        }
                        break
                    }
                }
            }
            // атака игрока
            if (!c.tame && dist < t * 0.7f && abs(pdy) < t * 1.1f) {
                c.atCd = max(0f, c.atCd - dt)
                if (c.atCd <= 0f) {
                    c.atCd = 0.8f
                    damagePlayer((4f + levelIdx * 0.03f) * (1f - upg[6] * 0.05f))
                    val sd = if (pdx > 0) 1 else -1
                    px += sd * t * 0.35f
                }
            }
        }
    }

    private fun damagePlayer(v: Float) {
        val real = if (potionT[1] > 0f) v * 0.5f else v
        hp -= real
        flash = 1f
        if (shakeOn) shake = 1f
        if (hp <= 0f) {
            hp = 0f
            alive = false
            won = false
            state = State.OVER
            sound.over()
            if (vibroOn) vibrate(140)
        }
    }

    // ==================== ЧАСТИЦЫ ====================
    private fun spawnBurst(x: Float, y: Float, color: Int) {
        if (!particlesOn) return
        repeat(10) {
            val a = rand(0f, 2f * Math.PI.toFloat())
            val sp = rand(30f, 140f) * scale
            particles.add(Particle(x, y, cos(a) * sp, sin(a) * sp, rand(0.25f, 0.6f), 0f, color, rand(2f, 5f) * scale))
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.t += dt
            if (p.t >= p.life) { it.remove(); continue }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += 220f * dt
            p.vx *= 0.98f
        }
    }

    private fun vibrate(ms: Long) {
        if (!vibroOn) return
        try {
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, 120))
            else @Suppress("DEPRECATION") v.vibrate(ms)
        } catch (e: Exception) {
        }
    }

    private fun rand(a: Float, b: Float): Float = a + Math.random().toFloat() * (b - a)

    private fun abs(v: Float): Float = if (v < 0f) -v else v
    private fun abs(v: Int): Int = if (v < 0) -v else v

    private fun lerpColor(a: Int, b: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        return Color.rgb(r, g, bl)
    }

    // ==================== UI HELPERS ====================
    private inline fun uiZone(c: Canvas, draw: (Canvas) -> Unit) {
        val m = uiMult
        if (m == 1f) { draw(c); return }
        c.save()
        c.scale(m, m, W / 2f, H / 2f)
        draw(c)
        c.restore()
    }

    private fun dim(c: Canvas, alpha: Float) {
        fill.shader = null
        fill.color = Color.argb((alpha * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
        c.drawRect(-W, -H, 2 * W, 2 * H, fill)
    }

    private fun drawCard(c: Canvas, r: RectF) {
        val rad = 12f * scale
        val bgTop = if (lightTheme) 0xFFF1E3C3.toInt() else 0xFF17305A.toInt()
        val bgBot = if (lightTheme) 0xFFD9C491.toInt() else 0xFF0A1426.toInt()
        val bd1 = if (lightTheme) 0xFF6E5A2E.toInt() else 0xFF3E5C8E.toInt()
        val bd2 = if (lightTheme) 0xFFB79A5A.toInt() else 0xFF6B8FC7.toInt()
        fill.shader = null
        fill.color = Color.argb(if (lightTheme) 120 else 0x88, 0, 0, 0)
        c.drawRoundRect(RectF(r.left + 4f * scale, r.top + 5f * scale, r.right + 4f * scale, r.bottom + 5f * scale), rad, rad, fill)
        fill.shader = LinearGradient(r.left, r.top, r.left, r.bottom,
            intArrayOf(bgTop, bgBot), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, fill)
        fill.shader = null
        stroke.color = bd1
        stroke.strokeWidth = 3f * scale
        c.drawRoundRect(RectF(r.left + 1.5f * scale, r.top + 1.5f * scale, r.right - 1.5f * scale, r.bottom - 1.5f * scale), rad, rad, stroke)
        stroke.color = bd2
        stroke.strokeWidth = 1f * scale
        c.drawRoundRect(RectF(r.left + 5f * scale, r.top + 5f * scale, r.right - 5f * scale, r.bottom - 5f * scale), rad * 0.7f, rad * 0.7f, stroke)
        fill.color = Color.argb(if (lightTheme) 0x44 else 0x1F, 255, 255, 255)
        c.drawRoundRect(RectF(r.left + 8f * scale, r.top + 7f * scale, r.right - 8f * scale, r.top + 15f * scale), 7f * scale, 7f * scale, fill)
        fill.color = 0xFFC9A24A.toInt()
        val stud = 3f * scale
        for (sx in floatArrayOf(r.left + 12f * scale, r.right - 12f * scale)) {
            for (sy in floatArrayOf(r.top + 12f * scale, r.bottom - 12f * scale)) c.drawCircle(sx, sy, stud, fill)
        }
    }

    private fun drawRoundBtnBg(c: Canvas, r: RectF) {
        fill.shader = null
        fill.color = 0xFF1D3557.toInt()
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill)
        stroke.color = 0xFFC9A24A.toInt()
        stroke.strokeWidth = 2f * scale
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, stroke)
        fill.color = 0x22FFFFFF
        c.drawRoundRect(RectF(r.left + r.height() * 0.2f, r.top + r.height() * 0.18f, r.right - r.height() * 0.2f, r.top + r.height() * 0.42f), r.height() / 2, r.height() / 2, fill)
    }

    private fun drawButton(c: Canvas, r: RectF, label: String, style: BtnStyle) {
        val top: Int
        val bot: Int
        val border: Int
        when (style) {
            BtnStyle.PRIMARY -> { top = 0xFF4F86C6.toInt(); bot = 0xFF2A5384.toInt(); border = 0xFFE0A94A.toInt() }
            BtnStyle.WARN -> { top = 0xFFB14A54.toInt(); bot = 0xFF6E232A.toInt(); border = 0xFFE07A5A.toInt() }
            BtnStyle.SECONDARY -> { top = 0xFF33527E.toInt(); bot = 0xFF1B3050.toInt(); border = 0xFF6B8FC7.toInt() }
        }
        fill.shader = LinearGradient(r.left, r.top, r.left, r.bottom, intArrayOf(top, bot), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 8f * scale, 8f * scale, fill)
        fill.shader = null
        fill.color = 0x26FFFFFF
        c.drawRoundRect(RectF(r.left + 4f * scale, r.top + 3f * scale, r.right - 4f * scale, r.top + r.height() * 0.42f), 6f * scale, 6f * scale, fill)
        stroke.color = border
        stroke.strokeWidth = 2f * scale
        c.drawRoundRect(r, 8f * scale, 8f * scale, stroke)
        text.color = 0xFFFFF3D6.toInt()
        text.isFakeBoldText = true
        text.textAlign = Paint.Align.CENTER
        text.textSize = 15f * scale
        c.drawText(label, r.centerX(), r.centerY() + 5f * scale, text)
        text.isFakeBoldText = false
    }

    private fun titleText(c: Canvas, s: String, cx: Float, y: Float, size: Float) {
        titlePaint.textAlign = Paint.Align.CENTER
        titlePaint.textSize = size
        titlePaint.isFakeBoldText = true
        titlePaint.shader = LinearGradient(cx - size * 3, y - size, cx + size * 3, y + size, intArrayOf(0xFFFFD54A.toInt(), 0xFFFF9E3D.toInt()), null, Shader.TileMode.CLAMP)
        c.drawText(s, cx, y, titlePaint)
        titlePaint.shader = null
        titlePaint.isFakeBoldText = false
    }

    private fun drawBar(c: Canvas, r: RectF, frac: Float, color: Int, bg: Int) {
        fill.shader = null
        fill.color = bg
        c.drawRoundRect(r, 3f * scale, 3f * scale, fill)
        if (frac > 0f) {
            fill.color = color
            c.drawRoundRect(RectF(r.left, r.top, r.left + r.width() * frac.coerceIn(0f, 1f), r.bottom), 3f * scale, 3f * scale, fill)
            fill.color = 0x40FFFFFF
            c.drawRoundRect(RectF(r.left + 2f * scale, r.top + 1f * scale, r.left + r.width() * frac.coerceIn(0f, 1f) - 2f * scale, r.top + r.height() * 0.45f), 2f * scale, 2f * scale, fill)
        }
        stroke.color = 0x88000000.toInt()
        stroke.strokeWidth = 1f * scale
        c.drawRoundRect(r, 3f * scale, 3f * scale, stroke)
    }

    // ==================== ВВОД ====================
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (state == State.PLAY) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> { joyOn = true; joyDx = -68f * scale; joyDy = 0f; return true }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> { joyOn = true; joyDx = 68f * scale; joyDy = 0f; return true }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_SPACE -> { jumpQueued = true; return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                joyOn = false; joyDx = 0f; joyDy = 0f
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (state == State.PLAY) playDown(event.x, event.y)
                else uiTap(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                if (state == State.PLAY && joyOn) {
                    val dx = event.x - joyOx
                    val dy = event.y - joyOy
                    val len = hypot(dx, dy)
                    val maxD = 70f * scale
                    if (len > 1f) {
                        val cl = min(len, maxD)
                        joyDx = dx / len * cl
                        joyDy = dy / len * cl
                    }
                } else if (state == State.PLAY && holdActive) {
                    holdSx = event.x
                    holdSy = event.y
                    holdT = 0f
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                joyOn = false
                joyDx = 0f
                joyDy = 0f
                holdActive = false
                holdT = 0f
            }
        }
        return true
    }

    private fun uiTap(x: Float, y: Float) {
        val ux = W / 2f + (x - W / 2f) / uiMult
        val uy = H / 2f + (y - H / 2f) / uiMult
        when (state) {
            State.MENU -> tapMenu(ux, uy)
            State.SETTINGS -> settingsTap(ux, uy)
            State.LEVELS -> levelsTap(ux, uy)
            State.PAUSE -> tapPause(ux, uy)
            State.INVENTORY -> invTap(ux, uy)
            State.CRAFT -> craftTap(ux, uy)
            State.UPGRADE -> upgradeTap(ux, uy)
            State.OVER -> tapOver(ux, uy)
            else -> {
            }
        }
    }

    private fun playDown(x: Float, y: Float) {
        val ux = W / 2f + (x - W / 2f) / uiMult
        val uy = H / 2f + (y - H / 2f) / uiMult
        val l = hudLayout()
        if (l.pause.contains(ux, uy)) { pauseGame(); return }
        if (l.invBtn.contains(ux, uy)) { state = State.INVENTORY; return }
        if (l.craftBtn.contains(ux, uy)) { state = State.CRAFT; return }
        if (l.prokBtn.contains(ux, uy)) { state = State.UPGRADE; return }
        if (l.jump.contains(ux, uy)) { jumpQueued = true; return }
        for (i in 0 until hotbarSize()) if (l.hot[i].contains(ux, uy)) {
            if (penalty > 0f && i < inv.size && isWeapon(inv[i].item)) return
            sel = if (sel == i) -1 else i
            return
        }
        if (!l.joy.contains(ux, uy)) {
            holdActive = true
            holdSx = x
            holdSy = y
            holdT = 0.16f
            tapOnBoard(x, y)
            return
        }
        joyOn = true
        joyOx = ux
        joyOy = uy
        joyDx = 0f
        joyDy = 0f
        moveTgX = -1f
        moveTgY = -1f
    }

    private fun isFishFood(item: Int): Boolean {
        val idx = item - FOOD_BASE
        return idx in 17..20 || idx == 25
    }

    private fun tameCat(c: Cat) {
        c.tame = true
        c.calm = 0f
        c.petRe = 0f
        removeItem(handItem(), 1)
        giveXp(10f)
        msgShow = 2.5f
        msgTitle = "😻 Котик стал твоим другом!"
        msgSub = "Следует за тобой: +1 XP каждые 8 с"
        sound.meow()
        unlockAchievement("tame", "Друг котиков", "Котик приручен")
        dailyTick(2)
        if (cats.count { it.tame } >= 3) grace = max(grace, 120f)
    }

    private fun hotbarSize(): Int = 10

    private fun enterScreen(s: State) {
        state = s
    }

    // ==================== РАСКЛАДКИ ====================
    private data class HudLayout(
        val pause: RectF, val joy: RectF, val invBtn: RectF, val craftBtn: RectF,
        val prokBtn: RectF, val hot: Array<RectF>, val jump: RectF
    )

    private fun hudLayout(): HudLayout {
        val s = scale
        val bot = safeBottom()
        val bw = min(W * 0.23f, 108f * s)
        val bh = 44f * s
        val btnY = bot - 84f * s
        val invBtn = RectF(W / 2f - bw * 1.5f, btnY, W / 2f - bw * 0.5f, btnY + bh)
        val craftBtn = RectF(W / 2f - bw * 0.5f, btnY, W / 2f + bw * 0.5f, btnY + bh)
        val prokBtn = RectF(W / 2f + bw * 0.5f, btnY, W / 2f + bw * 1.5f, btnY + bh)
        val pz = 40f * s
        val pause = RectF(safeRight() - pz, safeTop(), safeRight(), safeTop() + pz)
        val joy = RectF(0f, H * 0.40f, W * 0.44f, H)
        val hot = Array(hotbarSize()) { i ->
            val hs = min(48f * s, (W * 0.52f) / hotbarSize())
            val gap = 6f * s
            RectF(W - (hotbarSize() - i) * (hs + gap), btnY - 10f * s - hs, W - (hotbarSize() - i - 1) * (hs + gap) - gap, btnY - 10f * s)
        }
        // кнопка прыжка (правее над хотбаром), не выше 30% экрана
        val jumpTop = (btnY - 12f * s - 116f * s).coerceAtLeast(H * 0.30f)
        val jump = RectF(safeRight() - 100f * s, jumpTop, safeRight() - 4f * s, jumpTop + 112f * s)
        return HudLayout(pause, joy, invBtn, craftBtn, prokBtn, hot, jump)
    }

    private data class MenuUi(val play: RectF, val worlds: RectF, val settings: RectF, val exit: RectF, val mute: RectF, val titleY: Float, val subY: Float, val infoY: Float)
    private fun menuUi(): MenuUi {
        val s = scale
        val bw = min(W * 0.82f, 330f * s)
        val bh0 = 58f * s
        val gap = 12f * s
        val areaTop = H * 0.20f
        val areaBot = safeBottom() - 108f * s
        val avail = (areaBot - areaTop).coerceAtLeast(4 * 44f * s + 3 * gap)
        val bh = min(bh0, (avail - 3 * gap) / 4f)
        val startY = areaTop + (avail - (4 * bh + 3 * gap)) / 2f
        val play = RectF(W / 2f - bw / 2, startY, W / 2f + bw / 2, startY + bh)
        val worlds = RectF(play.left, play.bottom + gap, play.right, play.bottom + gap + bh)
        val settings = RectF(play.left, worlds.bottom + gap, play.right, worlds.bottom + gap + bh)
        val exit = RectF(play.left, settings.bottom + gap, play.right, settings.bottom + gap + bh)
        val sz = 40f * s
        val mute = RectF(safeRight() - sz, safeTop(), safeRight(), safeTop() + sz)
        val titleY = (safeTop() + H * 0.10f).coerceAtLeast(36f * s)
        val infoY = dailyPanel().top - 40f * s
        return MenuUi(play, worlds, settings, exit, mute, titleY, titleY + 34f * s, infoY)
    }

    private fun settingsCard(): RectF {
        val cw = min(W * 0.92f, 420f * scale)
        val ch = min(H * 0.92f, 680f * scale)
        return RectF(W / 2f - cw / 2, H / 2f - ch / 2, W / 2f + cw / 2, H / 2f + ch / 2)
    }

    private fun levelsCard(): RectF {
        val cw = min(W * 0.94f, 460f * scale)
        val ch = min(H * 0.92f, 640f * scale)
        return RectF(W / 2f - cw / 2, H / 2f - ch / 2, W / 2f + cw / 2, H / 2f + ch / 2)
    }


    // ==================== ОТРИСОВКА МИРА ====================
    private fun drawWorld(c: Canvas) {
        val t = tilePx
        val camX = if (mapW * t <= W) (W - mapW * t) / 2f else (W / 2f - px).coerceIn(-(mapW * t - W), 0f)
        val camY = if (mapH * t <= H) (H - mapH * t) / 2f else (H * 0.55f - py).coerceIn(-(mapH * t - H), 0f)
        val step = (W / t / 2 + 2).toInt()
        val stepY = (H / t / 2 + 2).toInt()
        val pcx = playerCellX()
        val pcy = playerCellY()
        for (cy in (pcy - stepY).coerceAtLeast(0)..(pcy + stepY).coerceAtMost(mapH - 1)) {
            for (cx in (pcx - step).coerceAtLeast(0)..(pcx + step).coerceAtMost(mapW - 1)) {
                val sx = camX + cx * t
                val sy = camY + cy * t
                if (sx > W || sy > H || sx + t < 0 || sy + t < 0) continue
                val b = map[cy][cx]
                if (b != FLOOR) {
                    val tex = tileTex[b]
                    if (tex != null) c.drawBitmap(tex, null, RectF(sx, sy, sx + t, sy + t), fill)
                    else {
                        fill.color = blockColor(b)
                        c.drawRect(sx, sy, sx + t, sy + t, fill)
                    }
                    // трава на поверхности земли (Terraria) + травинки
                    if (b == DIRT && cy > 0 && map[cy - 1][cx] == FLOOR) {
                        fill.color = 0xFF3C9A38.toInt()
                        c.drawRect(sx, sy, sx + t, sy + t * 0.34f, fill)
                        fill.color = 0xFF69D052.toInt()
                        c.drawRect(sx, sy, sx + t, sy + t * 0.14f, fill)
                        val hsh = (cx * 7 + cy * 13) % 9
                        fill.color = 0xFF4FBF44.toInt()
                        repeat(4 + hsh % 3) { k ->
                            val bx = sx + t * (0.14f + 0.7f * k / 5f) + ((hsh - 4) * 0.6f * scale)
                            val bh = t * (0.22f + (hsh % 3) * 0.07f)
                            c.drawRect(bx, sy - bh, bx + 1.7f * scale, sy, fill)
                        }
                    }
                    if (b == WOOD && cy > 0 && map[cy - 1][cx] == FLOOR) {
                        // пиксельная крона дерева (слои-прямоугольники, как в старых играх)
                        val sway = sin(animTime * 1.5f + cx) * 2f * scale
                        val lx = sx + sway
                        val lw = t * 0.32f
                        val odd = ((cx * 7 + cy * 3) % 2) == 1
                        fill.color = 0xFF2E7D32.toInt()
                        c.drawRect(lx - lw * 1.7f, sy - t * 1.62f, lx + lw * 1.7f, sy - t * 1.22f, fill)
                        c.drawRect(lx - lw * (if (odd) 2.0f else 1.45f), sy - t * 1.22f, lx + lw * 1.8f, sy - t * 0.86f, fill)
                        fill.color = 0xFF43A047.toInt()
                        c.drawRect(lx - lw * 1.3f, sy - t * 1.42f, lx + lw * 1.3f, sy - t * 0.98f, fill)
                        fill.color = 0xFF66BB6A.toInt()
                        c.drawRect(lx - lw * 0.85f, sy - t * 1.2f, lx + lw * 0.85f, sy - t * 0.7f, fill)
                    }
                    if (b == CHEST) {
                        fill.shader = RadialGradient(sx + t / 2, sy + t / 2, t * 1.35f, intArrayOf(0x66FFE082.toInt(), 0x26FFD75E.toInt(), 0x00FFD75E.toInt()), null, Shader.TileMode.CLAMP)
                        c.drawCircle(sx + t / 2, sy + t / 2, t * 1.35f, fill)
                        fill.shader = null
                    }
                    if (b == WATER) {
                        // анимированная волна на поверхности воды
                        val ph = sin(animTime * 2.2f + cx * 0.8f) * t * 0.07f
                        fill.color = 0x66BFE6FF.toInt()
                        c.drawRect(sx, sy, sx + t, sy + t * 0.15f + ph, fill)
                        fill.color = 0x338CF0FF.toInt()
                        c.drawRect(sx, sy, sx + t, sy + t * 0.07f + ph * 0.5f, fill)
                    }
                    if (b == PORTAL) {
                        val pm = sin(animTime * 3f + cx * 0.9f) * 0.3f + 1f
                        fill.shader = RadialGradient(sx + t / 2, sy + t / 2, t * 1.3f * pm, intArrayOf(0x88B45AE6.toInt(), 0x22B45AE6.toInt(), 0x00B45AE6.toInt()), null, Shader.TileMode.CLAMP)
                        c.drawCircle(sx + t / 2, sy + t / 2, t * 1.3f * pm, fill)
                        fill.shader = null
                    }
                    if (blockDmg[cy][cx] > 0f) {
                        val frac = (blockDmg[cy][cx] / blockHardness(b)).coerceIn(0f, 1f)
                        fill.color = Color.argb((frac * 140f).toInt().coerceIn(0, 255), 0, 0, 0)
                        c.drawRect(sx, sy, sx + t, sy + t, fill)
                    }
                }
                if (torchGrid[cy][cx]) {
                    val f = sin(animTime * 5f + cx) * 2f * scale
                    val tx = sx + t / 2
                    val ty = sy + t / 2
                    fill.shader = RadialGradient(tx, ty, t * 1.1f, intArrayOf(0x77FFB300.toInt(), 0x26FFB300.toInt(), 0x00FFB300.toInt()), null, Shader.TileMode.CLAMP)
                    c.drawCircle(tx, ty, t * 1.1f, fill)
                    fill.shader = null
                    fill.color = 0xFFFFB300.toInt()
                    c.drawCircle(tx, ty, 7f * scale + f, fill)
                    fill.color = 0xFFFFF59D.toInt()
                    c.drawCircle(tx, ty, 3.5f * scale + f * 0.4f, fill)
                }
            }
        }
        if (isTool(handItem()) && state == State.PLAY) {
            val tcx = (pcx + lookDir).coerceIn(0, mapW - 1)
            if (map[pcy][tcx] != FLOOR) {
                val hx0 = camX + tcx * t
                val hy0 = camY + pcy * t
                fill.shader = null
                fill.color = 0x33FFFFFF.toInt()
                c.drawRect(hx0, hy0, hx0 + t, hy0 + t, fill)
                stroke.color = 0xBBFFFFFF.toInt()
                stroke.strokeWidth = 2f * scale
                c.drawRect(hx0 + 1f, hy0 + 1f, hx0 + t - 1f, hy0 + t - 1f, stroke)
            }
        }
        for (cat in cats) drawCat(c, cat, camX, camY)
        drawPlayer(c, camX, camY)
        drawParticlesWorld(c, camX, camY)
        // темнеет с глубиной, как в пещерах Terraria
        val depthFrac = (py / (mapH * t)).coerceIn(0f, 1f)
        if (depthFrac > 0.35f) {
            fill.shader = null
            fill.color = Color.argb((((depthFrac - 0.35f) / 0.65f) * 120f).toInt().coerceIn(0, 120), 0, 0, 0)
            c.drawRect(0f, 0f, W, H, fill)
        }
        // биомный оттенок (в шахте: лава/лёд/джунгли)
        if (levelKind == 1) {
            val (r, g, b) = when (biome) { 0 -> Triple(255, 90, 30); 1 -> Triple(120, 180, 255); else -> Triple(80, 180, 70) }
            fill.color = Color.argb(34, r, g, b)
            c.drawRect(0f, 0f, W, H, fill)
        }
        // тема мира на поверхности (холод/пустыня)
        if (levelKind == 0 && worldTheme == 1) {
            fill.color = Color.argb(26, 150, 185, 255)
            c.drawRect(0f, 0f, W, H, fill)
        } else if (levelKind == 0 && worldTheme == 2) {
            fill.color = Color.argb(26, 255, 200, 140)
            c.drawRect(0f, 0f, W, H, fill)
        }
        if (weather != 0 && !reduceMotion && depthFrac < 0.45f) drawWeatherFx(c)
        val vg = vignette
        if (vg != null) c.drawRect(0f, 0f, W, H, vg)
    }

    private fun drawWeatherFx(c: Canvas) {
        val s = scale
        val rnd = java.util.Random((animTime * 0.25f).toLong())
        if (weather == 1) {
            fill.color = 0x66D6EFFF.toInt()
            for (i in 0 until 34) {
                val x = (rnd.nextFloat() * W + animTime * 260f * s) % (W + 40f * s) - 20f * s
                val y = (rnd.nextFloat() * H + animTime * 520f * s) % H
                c.drawRect(x, y, x + 1.5f * s, y + 10f * s, fill)
            }
        } else if (weather == 2) {
            fill.color = 0xCCFFFFFF.toInt()
            for (i in 0 until 60) {
                val x = (rnd.nextFloat() * W + animTime * 30f * s) % W
                val y = (rnd.nextFloat() * H + animTime * 70f * s) % H
                c.drawRect(x, y, x + 2f * s, y + 2f * s, fill)
            }
        }
    }

    private fun drawPlayer(c: Canvas, camX: Float, camY: Float) {
        val t = tilePx
        val sx = px + camX
        val sy = py + camY
        val face = if (lookDir >= 0) 1 else -1
        val moveF = abs(joyDx) > 0.1f || moveTgX >= 0f
        val squash = if (moveF) 1f + 0.07f * sin(walkPhase) else 1f + 0.04f * sin(animTime * 1.7f)
        val r = t * 0.46f
        fill.shader = null
        // тень
        fill.color = 0x55000000.toInt()
        c.drawOval(RectF(sx - r, sy + r * 0.5f, sx + r, sy + r * 0.9f), fill)

        val cy = sy - r * (squash - 1f)

        // ушки-плавники (как в первой версии)
        val earL = Path()
        earL.moveTo(sx - r * 0.72f, cy - r * 0.12f)
        earL.lineTo(sx - r * 0.55f, cy - r * 1.05f)
        earL.lineTo(sx - r * 0.02f, cy - r * 0.42f)
        earL.close()
        val earR = Path()
        earR.moveTo(sx + r * 0.72f, cy - r * 0.12f)
        earR.lineTo(sx + r * 0.55f, cy - r * 1.05f)
        earR.lineTo(sx + r * 0.02f, cy - r * 0.42f)
        earR.close()
        fill.color = 0xFF4FB7FF.toInt()
        c.drawPath(earL, fill)
        c.drawPath(earR, fill)

        // круглое голубое тело
        val bodyGrad = LinearGradient(sx, cy - r, sx, cy + r, 0xFFDDF9FF.toInt(), 0xFF4FB7FF.toInt(), Shader.TileMode.CLAMP)
        fill.shader = bodyGrad
        c.drawOval(RectF(sx - r, cy - r, sx + r, cy + r), fill)
        fill.shader = null
        stroke.color = 0x8C0A283C.toInt()
        stroke.strokeWidth = max(2f, r * 0.1f)
        c.drawOval(RectF(sx - r, cy - r, sx + r, cy + r), stroke)

        // глаза — смотрят в сторону движения
        val ex = face * r * 0.22f
        fill.color = 0xFF0A2233.toInt()
        c.drawOval(RectF(sx - r * 0.8f + ex * 0.5f, cy - r * 0.55f, sx - r * 0.3f + ex * 0.5f, cy - r * 0.12f), fill)
        c.drawOval(RectF(sx + r * 0.3f + ex * 0.5f, cy - r * 0.55f, sx + r * 0.8f + ex * 0.5f, cy - r * 0.12f), fill)
        fill.color = 0xE6FFFFFF.toInt()
        c.drawCircle(sx - r * 0.62f + ex * 0.5f, cy - r * 0.44f, r * 0.09f, fill)
        c.drawCircle(sx + r * 0.48f + ex * 0.5f, cy - r * 0.44f, r * 0.09f, fill)

        // румянец
        fill.color = Color.argb(90, 255, 120, 150)
        c.drawOval(RectF(sx - r * 1.02f, cy - r * 0.18f, sx - r * 0.55f, cy + r * 0.04f), fill)
        c.drawOval(RectF(sx + r * 0.55f, cy - r * 0.18f, sx + r * 1.02f, cy + r * 0.04f), fill)

        // розовый шарф
        fill.color = 0xFFFF5470.toInt()
        c.drawRoundRect(RectF(sx - r * 0.75f, cy + r * 0.1f, sx + r * 0.75f, cy + r * 0.52f), r * 0.18f, r * 0.18f, fill)
        val scarf = Path()
        scarf.moveTo(sx - r * 0.32f, cy + r * 0.48f)
        scarf.lineTo(sx - r * 0.75f, cy + r * 1.1f)
        scarf.lineTo(sx - r * 0.15f, cy + r * 0.9f)
        scarf.close()
        fill.color = 0xFFE0486A.toInt()
        c.drawPath(scarf, fill)

        // предмет / размах
        if (mineTick > 0f && sel in 0 until inv.size) {
            val p = (1f - mineTick / 0.35f).coerceIn(0f, 1f)
            val swing = sin(p * Math.PI.toFloat()) * 0.9f
            c.save()
            c.translate(sx + face * r * 1.0f, cy + r * 0.3f)
            c.rotate(face * 60f * swing)
            drawItemIcon(c, face * r * 0.6f, 0f, inv[sel].item)
            c.restore()
        } else if (sel in 0 until inv.size) {
            val hand = inv[sel].item
            if (isWeapon(hand) || isTool(hand) || hand == IT_TORCH || hand == IT_BARR || isConsumable(hand)) {
                drawItemIcon(c, sx + face * r * 1.15f, cy + r * 0.3f, hand)
            }
        }
    }

    private fun drawCat(c: Canvas, cat: Cat, camX: Float, camY: Float) {
        val t = tilePx
        if (catBitmaps.isEmpty()) return
        val bmp = catBitmaps[((cat.hp.toInt() % catBitmaps.size) + catBitmaps.size) % catBitmaps.size]
        val sx = cat.x + camX
        val sy = cat.y + camY
        val mult = if (cat.boss) 1.75f else 1f
        val bob = sin(animTime * 6f + cat.hp) * 3f * scale * (if (cat.boss) 1.2f else 1f)
        fill.shader = null
        fill.color = 0x66000000.toInt()
        c.drawOval(RectF(sx - t * 0.5f * mult, sy + t * 0.42f * mult, sx + t * 0.5f * mult, sy + t * 0.64f * mult), fill)
        fill.color = if (cat.tame) 0x4069F0AE.toInt() else 0x28FFD54A.toInt()
        c.drawCircle(sx, sy + t * 0.05f * mult, t * 0.95f * mult, fill)
        drawSprite(c, bmp, sx, sy - t * 0.06f * mult + bob, t * 1.02f * mult, cat.dir < 0)
        if (cat.boss) {
            val pulse = 0.5f + 0.5f * sin(animTime * 5f)
            stroke.color = Color.argb((100 + 80f * pulse).toInt(), 255, 90, 60)
            stroke.strokeWidth = 3f * scale
            c.drawCircle(sx, sy - t * 0.06f * mult, t * 1.0f * mult, stroke)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 16f * scale
            c.drawText("👑", sx, sy - t * 1.5f * mult + bob, text)
            drawBar(
                c, RectF(sx - t * 0.6f, sy - t * 1.25f * mult, sx + t * 0.6f, sy - t * 1.25f * mult + 5f * scale),
                (cat.hp / (18f + levelIdx * 0.3f)).coerceIn(0f, 1f), 0xFFFF5470.toInt(), 0x66000000.toInt()
            )
        } else if (cat.hp < 3.99f) {
            drawBar(
                c, RectF(sx - t * 0.3f, sy - t * 1.0f, sx + t * 0.3f, sy - t * 1.0f + 4f * scale),
                cat.hp / 4f, 0xFFFF5470.toInt(), 0x66000000.toInt()
            )
        }
    }

    private fun drawSprite(c: Canvas, bmp: Bitmap, cx: Float, cy: Float, targetH: Float, flip: Boolean) {
        val w = bmp.width
        val h = bmp.height
        val th = targetH
        val tw = th * w / h
        val top = cy - th / 2
        val src = android.graphics.Rect(0, 0, w, h)
        if (flip) {
            c.drawBitmap(bmp, src, RectF(cx + tw / 2, top, cx - tw / 2, top + th), fill)
        } else {
            c.drawBitmap(bmp, src, RectF(cx - tw / 2, top, cx + tw / 2, top + th), fill)
        }
    }

    private fun drawParticlesWorld(c: Canvas, camX: Float, camY: Float) {
        fill.shader = null
        for (p in particles) {
            val a = 1f - p.t / p.life
            fill.color = Color.argb((a * 255f).toInt().coerceIn(0, 255), Color.red(p.color), Color.green(p.color), Color.blue(p.color))
            c.drawCircle(p.x + camX, p.y + camY, p.size * a, fill)
        }
    }

    // ==================== HUD ====================
    private fun drawHud(c: Canvas) {
        val s = scale
        val l = hudLayout()
        text.textAlign = Paint.Align.LEFT
        text.color = 0xFFFFFFFF.toInt()
        text.isFakeBoldText = true
        text.textSize = 14f * s
        val hx = safeLeft()
        val hy = safeTop()
        val hxr = safeRight()
        c.drawText("Ур. " + level + "  ●" + points, hx, hy + 16f * s, text)
        text.isFakeBoldText = false
        drawBar(c, RectF(hx, hy + 22f * s, hx + 150f * s, hy + 28f * s), xp / nextNeed, 0xFFB39DDB.toInt(), 0x66000000.toInt())

        drawIcons(c, hx, hy + 38f * s, "♥", "♥♥♥♥♥", hp / maxHp(), if (colorblind) 0xFFFF8A00.toInt() else 0xFFFF5470.toInt())
        drawIcons(c, hx, hy + 58f * s, "🍗", "████████", hunger / maxHunger(), 0xFFFFA726.toInt())

        text.textAlign = Paint.Align.RIGHT
        text.color = 0xFFFFFFFF.toInt()
        text.textSize = 14f * s
        c.drawText((if (levelKind == 0) "Мир " else "Шахта ") + levelIdx, hxr, hy + 16f * s, text)
        val gf = (goal.toFloat() / goalNeed).coerceIn(0f, 1f)
        drawBar(c, RectF(hxr - 150f * s, hy + 22f * s, hxr, hy + 28f * s), gf, 0xFFFFD54A.toInt(), 0x66000000.toInt())
        text.textAlign = Paint.Align.RIGHT
        text.color = 0xFFFFD54A.toInt()
        text.textSize = 12f * s
        c.drawText("Цель: " + goal + "/" + goalNeed, hxr, hy + 42f * s, text)
        text.color = 0x99FFFFFF.toInt()
        c.drawText(worldName, hxr, hy + 58f * s, text)
        if (treasureLeft > 0) {
            text.color = 0xFFFFE082.toInt()
            c.drawText("🎁 Клад ×" + treasureLeft, hxr, hy + 74f * s, text)
        }

        drawMinimap(c, s)
        drawTutorial(c, s)

        if (potionT[0] > 0f || potionT[1] > 0f || potionT[2] > 0f) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 13f * s
            var px0 = 12f * s
            if (potionT[0] > 0f) { text.color = 0xFFB3E5FC.toInt(); c.drawText("⚡ " + ceil(potionT[0]), px0, 92f * s, text); px0 += 86f * s }
            if (potionT[1] > 0f) { text.color = 0xFFFFE082.toInt(); c.drawText("🛡 " + ceil(potionT[1]), px0, 92f * s, text); px0 += 86f * s }
            if (potionT[2] > 0f) { text.color = 0xFFCFD8DC.toInt(); c.drawText("👻 " + ceil(potionT[2]), px0, 92f * s, text) }
        }

        if (grace > 0f) {
            val sec = (grace.toInt() % 60).toString().padStart(2, '0')
            val mm = (grace.toInt() / 60).toString()
            text.textAlign = Paint.Align.CENTER
            text.isFakeBoldText = true
            text.color = 0xFF7BFFB0.toInt()
            text.textSize = 22f * s
            c.drawText("СВОБОДЕН  " + mm + ":" + sec, W / 2f, 92f * s, text)
            text.isFakeBoldText = false
        }

        if (penalty > 0f) {
            text.textAlign = Paint.Align.CENTER
            text.isFakeBoldText = true
            text.color = 0xFFFF5470.toInt()
            text.textSize = 18f * s
            c.drawText("💔 Нельзя бить котиков! -50 HP. Оружие: " + penalty.toInt() + " с", W / 2f, 118f * s, text)
            text.isFakeBoldText = false
        }

        drawCatIndicators(c, s)
        drawJoystick(c, l)
        drawJumpButton(c, l)
        if (sel in 0 until inv.size) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 12f * s
            text.color = 0xFFFFFFFF.toInt()
            val warn = when {
            isFood(inv[sel].item) -> "  [Съесть → в рюкзаке]"
            isPotion(inv[sel].item) -> "  [Выпить → в рюкзаке]"
            isWeapon(inv[sel].item) -> "  ⚠ удар = -50 HP, блок оружия 10с"
            else -> ""
        }
            c.drawText(itemName(inv[sel].item) + warn, W / 2f, l.craftBtn.bottom + 16f * s, text)
        }
        drawHotbar(c, l)
        drawButton(c, l.invBtn, "Сумка", BtnStyle.SECONDARY)
        drawButton(c, l.craftBtn, "Крафт", BtnStyle.SECONDARY)
        drawButton(c, l.prokBtn, "Прокачка", BtnStyle.SECONDARY)
        drawRoundBtnBg(c, l.pause)
        drawPauseIcon(c, l.pause)
    }

    private fun drawIcons(c: Canvas, x: Float, y: Float, icon: String, slots: String, frac: Float, color: Int) {
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * scale
        text.color = 0x22000000.toInt()
        c.drawText(slots, x, y, text)
        text.color = color
        val filled = frac.coerceIn(0f, 1f)
        c.drawText(slots, x, y, text)
        val w = text.measureText(slots)
        fill.shader = null
        fill.color = color
        c.drawRect(x, y - 9f * scale, x + w * filled, y - 4f * scale, fill)
        text.color = 0xFFFFFFFF.toInt()
        c.drawText(icon, x, y - 2f * scale, text)
    }

    private fun drawJoystick(c: Canvas, l: HudLayout) {
        val r = 42f * scale
        val bx = l.joy.left + 74f * scale
        val by = l.joy.bottom - 74f * scale
        fill.shader = null
        fill.color = 0x99264037.toInt()
        c.drawCircle(bx, by, r, fill)
        stroke.color = 0xCCBFEFFF.toInt()
        stroke.strokeWidth = 2.5f * scale
        c.drawCircle(bx, by, r, stroke)
        val kx = bx + joyDx.coerceIn(-r * 0.4f, r * 0.4f)
        val ky = by + joyDy.coerceIn(-r * 0.4f, r * 0.4f)
        fill.color = if (joyOn) 0xCC88FFC2.toInt() else 0x6688FFC2.toInt()
        c.drawCircle(kx, ky, r * 0.55f, fill)
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 1.6f * scale
        c.drawCircle(kx, ky, r * 0.55f, stroke)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 11f * scale
        text.color = 0xB8FFFFFF.toInt()
        text.isFakeBoldText = true
        c.drawText("ДВИЖЕНИЕ", bx, by + r + 22f * scale, text)
        text.isFakeBoldText = false
    }

    private fun drawJumpButton(c: Canvas, l: HudLayout) {
        val s = scale
        fill.shader = null
        fill.color = 0x662E9E5B.toInt()
        stroke.color = 0x99FFFFFF.toInt()
        stroke.strokeWidth = 2f * s
        c.drawRoundRect(l.jump, 20f * s, 20f * s, fill)
        c.drawRoundRect(l.jump, 20f * s, 20f * s, stroke)
        text.textAlign = Paint.Align.CENTER
        text.color = 0xFFFFFFFF.toInt()
        text.isFakeBoldText = true
        text.textSize = 15f * s
        c.drawText("▲", l.jump.centerX(), l.jump.centerY() - 3f * s, text)
        text.textSize = 11f * s
        c.drawText("ПРЫЖОК", l.jump.centerX(), l.jump.centerY() + 15f * s, text)
        text.isFakeBoldText = false
    }

    private fun drawCatIndicators(c: Canvas, s: Float) {
        if (cats.isEmpty()) return
        val t = tilePx
        val camX = if (mapW * t <= W) (W - mapW * t) / 2f else (W / 2f - px).coerceIn(-(mapW * t - W), 0f)
        val camY = if (mapH * t <= H) (H - mapH * t) / 2f else (H * 0.55f - py).coerceIn(-(mapH * t - H), 0f)
        fill.shader = null
        val path = Path()
        for (cat in cats) {
            val sx = cat.x + camX
            if (sx in 0f..W) continue
            val right = sx < 0f
            val ex = if (right) 12f * s else W - 12f * s
            val ey = (cat.y + camY).coerceIn(42f * s, H - 56f * s)
            fill.color = 0xE6FF5A6A.toInt()
            val sz = 12f * s
            path.rewind()
            if (right) {
                path.moveTo(ex - sz, ey - sz); path.lineTo(ex - sz, ey + sz); path.lineTo(ex + sz * 0.55f, ey)
            } else {
                path.moveTo(ex + sz, ey - sz); path.lineTo(ex + sz, ey + sz); path.lineTo(ex - sz * 0.55f, ey)
            }
            path.close()
            c.drawPath(path, fill)
        }
        fill.shader = null
    }

    private fun drawHotbar(c: Canvas, l: HudLayout) {
        val s = scale
        for (i in 0 until hotbarSize()) {
            val r = l.hot[i]
            fill.shader = null
            fill.color = 0xFF0A1526.toInt()
            c.drawRoundRect(r, 5f * s, 5f * s, fill)
            if (sel == i) {
                fill.color = 0x33FFD24A
                c.drawRoundRect(RectF(r.left - 2f * s, r.top - 2f * s, r.right + 2f * s, r.bottom + 2f * s), 7f * s, 7f * s, fill)
            }
            stroke.color = if (sel == i) 0xFFFFD24A.toInt() else 0xFF4A6B9C.toInt()
            stroke.strokeWidth = (if (sel == i) 2.5f else 1.5f) * s
            c.drawRoundRect(r, 5f * s, 5f * s, stroke)
            val idx = i
            if (idx < inv.size) {
                drawItemIcon(c, r.centerX(), r.centerY(), inv[idx].item)
                text.textAlign = Paint.Align.RIGHT
                text.textSize = 10f * s
                text.isFakeBoldText = true
                text.color = 0xFFFFFFFF.toInt()
                c.drawText(inv[idx].count.toString(), r.right - 4f * s, r.bottom - 4f * s, text)
                text.isFakeBoldText = false
            }
        }
    }

    private fun drawItemIcon(c: Canvas, cx: Float, cy: Float, item: Int) {
        val s = scale
        val r = min(21f * s, 21f * s)
        fill.shader = null
        fill.color = 0xFF1E2A23.toInt()
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawRoundRect(rect, 6f * s, 6f * s, fill)
        when {
            item in 1..13 || item == CHEST -> {
                val tex = tileTex[item]
                if (tex != null) {
                    c.drawBitmap(tex, null, RectF(cx - r * 0.9f, cy - r * 0.9f, cx + r * 0.9f, cy + r * 0.9f), fill)
                }
            }
            item == IT_BARR -> {
                stroke.color = 0xFFB08968.toInt()
                stroke.strokeWidth = r * 0.5f
                c.drawLine(cx - r * 0.6f, cy - r * 0.9f, cx - r * 0.6f, cy + r * 0.9f, stroke)
                c.drawLine(cx, cy - r * 0.95f, cx, cy + r * 0.95f, stroke)
                c.drawLine(cx + r * 0.6f, cy - r * 0.9f, cx + r * 0.6f, cy + r * 0.9f, stroke)
            }
            item == IT_TORCH -> {
                stroke.color = 0xFF8D6E63.toInt()
                stroke.strokeWidth = r * 0.28f
                c.drawLine(cx, cy + r * 0.8f, cx, cy - r * 0.35f, stroke)
                fill.color = 0xFFFFB300.toInt()
                c.drawCircle(cx, cy - r * 0.58f, r * 0.44f, fill)
                fill.color = 0xFFFFE082.toInt()
                c.drawCircle(cx, cy - r * 0.58f, r * 0.2f, fill)
            }
            isTool(item) -> drawToolIcon(c, cx, cy, item, r)
            else -> {
                val emo = foodIcon(item)
                text.textAlign = Paint.Align.CENTER
                if (emo.isNotEmpty()) {
                    text.textSize = r * 1.35f
                    text.color = 0xFFFFFFFF.toInt()
                    c.drawText(emo, cx, cy + r * 0.42f, text)
                } else {
                    text.color = if (Color.luminance(itemColor(item)) > 0.5f) 0xFF1A1A1A.toInt() else 0xFFFFFFFF.toInt()
                    text.isFakeBoldText = true
                    text.textSize = r * 0.9f
                    c.drawText(itemGlyph(item), cx, cy + r * 0.38f, text)
                    text.isFakeBoldText = false
                }
            }
        }
        stroke.color = 0x66000000.toInt()
        stroke.strokeWidth = 1.5f * s
        c.drawRoundRect(rect, 6f * s, 6f * s, stroke)
    }

    private fun isTool(i: Int): Boolean = i in 101..135

    private fun toolHeadColor(i: Int): Int = when (toolTier(i)) {
        1 -> 0xFF8D5A27.toInt()
        2 -> 0xFF9E9E9E.toInt()
        3 -> 0xFFC9D2DE.toInt()
        4 -> 0xFFFFD54A.toInt()
        else -> 0xFF67E8F9.toInt()
    }

    private fun foodIcon(item: Int): String {
        val idx = item - FOOD_BASE
        if (idx !in 0..59) return ""
        val icons = arrayOf(
            "🍎", "🍎", "🥩", "🍖", "🍗", "🍞", "🍪", "🥕", "🥔", "🥕",
            "🍉", "🍓", "🍓", "🍄", "🎃", "🍰", "🍲", "🐟", "🐟", "🐟",
            "🐟", "🥩", "🍖", "🍗", "💀", "🐠", "🍹", "🍣", "🍕", "🌯",
            "🍲", "🥟", "🥞", "🧀", "🥛", "🥚", "🥚", "🍳", "🍰", "🍦",
            "🍫", "🍫", "🍬", "🍬", "🍩", "🥐", "🍔", "🍟", "🍿", "🥔",
            "🥜", "🍇", "🍌", "🍊", "🍇", "🍒", "🍓", "🍯", "🧪"
        )
        return icons[idx]
    }

    private fun drawToolIcon(c: Canvas, cx: Float, cy: Float, item: Int, r: Float) {
        val kind = toolKind(item)
        val head = toolHeadColor(item)
        val handle = 0xFF7A4A21.toInt()
        if (kind == 4) {
            fill.color = head
            c.drawRect(cx - r * 0.16f, cy - r, cx + r * 0.16f, cy + r * 0.22f, fill)
            fill.color = 0xFFB8860B.toInt()
            c.drawRect(cx - r * 0.5f, cy + r * 0.22f, cx + r * 0.5f, cy + r * 0.42f, fill)
            fill.color = handle
            c.drawRect(cx - r * 0.14f, cy + r * 0.42f, cx + r * 0.14f, cy + r, fill)
            fill.color = 0xCCFFFFFF.toInt()
            c.drawRect(cx - r * 0.16f, cy - r, cx - r * 0.05f, cy + r * 0.22f, fill)
            return
        }
        c.save()
        c.translate(cx, cy)
        val rot = when (kind) { 1 -> 100f; 3 -> 38f; else -> 0f }
        c.rotate(rot)
        fill.color = handle
        c.drawRect(-r * 0.85f, -r * 0.11f, r * 0.85f, r * 0.11f, fill)
        when (kind) {
            2 -> {
                fill.color = head
                c.drawRect(r * 0.3f, -r * 0.42f, r * 0.85f, r * 0.42f, fill)
            }
            3 -> {
                fill.color = head
                c.drawRect(r * 0.2f, -r * 0.55f, r * 0.62f, 0f, fill)
            }
            else -> {
                fill.color = head
                c.drawRect(r * 0.3f, -r * 0.6f, r * 0.45f, r * 0.6f, fill)
                c.drawRect(r * 0.45f, -r * 0.6f, r * 0.8f, -r * 0.42f, fill)
                c.drawRect(r * 0.45f, r * 0.42f, r * 0.8f, r * 0.6f, fill)
            }
        }
        c.restore()
    }

    private fun drawPauseIcon(c: Canvas, r: RectF) {
        fill.shader = null
        fill.color = 0xFFFFFFFF.toInt()
        val w = r.width() * 0.28f
        val h = r.height() * 0.4f
        c.drawRect(r.centerX() - w - r.width() * 0.06f, r.centerY() - h / 2, r.centerX() - r.width() * 0.06f, r.centerY() + h / 2, fill)
        c.drawRect(r.centerX() + r.width() * 0.06f, r.centerY() - h / 2, r.centerX() + w + r.width() * 0.06f, r.centerY() + h / 2, fill)
    }

    private fun drawSpeaker(c: Canvas, r: RectF, m: Boolean) {
        fill.shader = null
        fill.color = 0xFFFFFFFF.toInt()
        c.drawRect(r.left + r.width() * 0.18f, r.centerY() - r.height() * 0.12f, r.left + r.width() * 0.34f, r.centerY() + r.height() * 0.12f, fill)
        val p = android.graphics.Path()
        p.moveTo(r.left + r.width() * 0.24f, r.centerY() - r.height() * 0.2f)
        p.lineTo(r.left + r.width() * 0.44f, r.centerY() - r.height() * 0.34f)
        p.lineTo(r.left + r.width() * 0.44f, r.centerY() + r.height() * 0.34f)
        p.lineTo(r.left + r.width() * 0.24f, r.centerY() + r.height() * 0.2f)
        p.close()
        c.drawPath(p, fill)
        if (!m) {
            stroke.color = 0xFFFFFFFF.toInt()
            stroke.strokeWidth = 2.5f * scale
            c.drawArc(RectF(r.left + r.width() * 0.3f, r.centerY() - r.height() * 0.35f, r.left + r.width() * 0.62f, r.centerY() + r.height() * 0.35f), -50f, 100f, false, stroke)
        } else {
            stroke.color = 0xFFFF5470.toInt()
            stroke.strokeWidth = 3f * scale
            c.drawLine(r.left + r.width() * 0.45f, r.centerY() - r.height() * 0.3f, r.right - r.width() * 0.15f, r.centerY() + r.height() * 0.3f, stroke)
            c.drawLine(r.left + r.width() * 0.45f, r.centerY() + r.height() * 0.3f, r.right - r.width() * 0.15f, r.centerY() - r.height() * 0.3f, stroke)
        }
    }

    private fun drawBackground(c: Canvas) {
        val t = tilePx
        val camY = if (mapH * t <= H) (H - mapH * t) / 2f else (H * 0.55f - py).coerceIn(-(mapH * t - H), 0f)
        val surfScreenY = camY + surfaceMean * t
        fill.shader = null
        if (surfScreenY > 0f) {
            // небо — пиксельные полосы, день плавно сменяется ночью
            val cycle = (animTime / 150f) * 2f * Math.PI.toFloat()
            val dayMix = ((cos(cycle) + 1f) * 0.5f).toFloat().coerceIn(0f, 1f)
            val nightMix = 1f - dayMix
            val c1 = lerpColor(0xFF6FBEFF.toInt(), 0xFF0F1E3D.toInt(), nightMix)
            val c2 = lerpColor(0xFFA9E0FF.toInt(), 0xFF26365E.toInt(), nightMix)
            val c3 = lerpColor(0xFFE3F6FF.toInt(), 0xFF4A4A6E.toInt(), nightMix)
            val bands = 6
            for (i in 0 until bands) {
                val f = i.toFloat() / (bands - 1)
                fill.color = if (f < 0.4f) lerpColor(c1, c2, f / 0.4f) else lerpColor(c2, c3, (f - 0.4f) / 0.6f)
                c.drawRect(0f, surfScreenY * i / bands, W, surfScreenY * (i + 1) / bands + 1f, fill)
            }
            if (nightMix > 0.45f) {
                val sr = java.util.Random(worldSeed)
                fill.color = Color.argb((70 + (nightMix * 160f).toInt()).coerceIn(0, 255), 235, 235, 255)
                repeat(42) {
                    val stx = sr.nextFloat() * W
                    val sty = sr.nextFloat() * surfScreenY
                    c.drawRect(stx, sty, stx + 1.6f * scale, sty + 1.6f * scale, fill)
                }
            }
            drawMountains(c, surfScreenY, nightMix)
            drawClouds(c, surfScreenY)
            // каменные недра — пиксельные полосы
            val topRock = lerpColor(0xFF4A3626.toInt(), 0xFF2B241C.toInt(), nightMix * 0.6f)
            val botRock = lerpColor(0xFF2B1F16.toInt(), 0xFF18120C.toInt(), nightMix * 0.6f)
            val nB = 8
            for (i in 0 until nB) {
                fill.color = lerpColor(topRock, botRock, i.toFloat() / (nB - 1))
                val y0 = surfScreenY + (H - surfScreenY) * i / nB
                val y1 = surfScreenY + (H - surfScreenY) * (i + 1) / nB
                c.drawRect(0f, y0, W, y1 + 1f, fill)
            }
            fill.shader = null
            drawRockSpeckles(c, surfScreenY)
        } else {
            val nB = 8
            for (i in 0 until nB) {
                fill.color = lerpColor(0xFF33241A.toInt(), 0xFF1A0F0A.toInt(), i.toFloat() / (nB - 1))
                val y0 = H * i / nB
                val y1 = H * (i + 1) / nB
                c.drawRect(0f, y0, W, y1 + 1f, fill)
            }
            fill.shader = null
            drawRockSpeckles(c, 0f)
        }
    }

    private fun drawRockSpeckles(c: Canvas, topY: Float) {
        if (worldSeed == 0L) return
        val rnd = java.util.Random(worldSeed)
        fill.color = 0x16FFFFFF.toInt()
        repeat(70) {
            val fx = rnd.nextFloat() * W
            val fy = topY + rnd.nextFloat() * (H - topY)
            val sz = (2f + rnd.nextFloat() * 4f) * scale
            c.drawRect(fx, fy, fx + sz, fy + sz, fill)
        }
        fill.color = 0x14000000.toInt()
        repeat(70) {
            val fx = rnd.nextFloat() * W
            val fy = topY + rnd.nextFloat() * (H - topY)
            val sz = (2f + rnd.nextFloat() * 4f) * scale
            c.drawRect(fx, fy, fx + sz, fy + sz, fill)
        }
        fill.shader = null
    }

    private fun drawMountains(c: Canvas, surfY: Float, nightMix: Float) {
        if (surfY <= 0f) return
        val far = lerpColor(0xFF9FB6D4.toInt(), 0xFF232C44.toInt(), nightMix)
        val near = lerpColor(0xFF7C94B8.toInt(), 0xFF1A2238.toInt(), nightMix)
        drawMountainLayer(c, surfY, 0.22f, far)
        drawMountainLayer(c, surfY, 0.42f, near)
    }

    private fun drawMountainLayer(c: Canvas, surfY: Float, f: Float, col: Int) {
        val rnd = java.util.Random(worldSeed + (f * 1000f).toLong())
        val span = W + 260f * scale
        val wd = span / 7f
        val bh = (surfY * 0.55f).coerceAtLeast(50f)
        val baseX = W / 2f - px * f
        val peaks = FloatArray(7) { 0.4f + rnd.nextFloat() * 0.6f }
        var x = ((baseX - span) % span).let { if (it < 0f) it + span else it } - span
        fill.color = col
        var i = 0
        while (x < W + span) {
            val h = bh * (0.5f + peaks[i % 7] * 0.5f)
            val path = Path()
            path.moveTo(x - wd, surfY)
            path.lineTo(x - wd * 0.3f, surfY - h * 0.45f)
            path.lineTo(x + wd * 0.18f, surfY - h)
            path.lineTo(x + wd * 0.6f, surfY - h * 0.5f)
            path.lineTo(x + wd, surfY)
            path.close()
            c.drawPath(path, fill)
            x += wd
            i++
        }
    }

    private fun drawClouds(c: Canvas, skyBottom: Float) {
        if (worldSeed == 0L) return
        val rnd = java.util.Random(worldSeed)
        val camBaseX = W / 2f - px * 0.35f
        fill.color = 0x8CFFFFFF.toInt()
        val span = W + 300f
        repeat(7) {
            val wx = rnd.nextFloat() * span
            val y = 24f + rnd.nextFloat() * (skyBottom - 70f).coerceAtLeast(20f)
            var sx = (camBaseX + wx) % span
            if (sx < -150f) sx += span
            val r1 = 25f * scale
            val r2 = 30f * scale
            c.drawOval(RectF(sx - r1, y - r2 * 0.55f, sx + r1, y + r2 * 0.55f), fill)
            c.drawOval(RectF(sx - r1 * 0.55f, y - r2 * 0.95f, sx + r1 * 0.65f, y + r2 * 0.15f), fill)
            c.drawOval(RectF(sx + r1 * 0.3f, y - r2 * 0.7f, sx + r1 * 1.45f, y + r2 * 0.3f), fill)
        }
        fill.shader = null
    }


    // ==================== ЭКРАН МЕНЮ ====================
    private fun drawMenu(c: Canvas) {
        val s = scale
        val l = menuUi()
        val slot = min(W * 0.26f, 130f * s)
        for (i in 0 until 3) {
            val cx = W / 2f + (i - 1) * slot
            val bob = sin(animTime * 2.2f + i * 1.3f) * 8f * s
            val bmp = if (catBitmaps.isEmpty()) null else catBitmaps[(i * 3) % catBitmaps.size]
            if (bmp != null) drawSprite(c, bmp, cx, l.subY - 46f * s + bob, 92f * s, i == 1)
        }
        titleText(c, "Побег от Тилкайо", W / 2f, l.titleY, 34f * s)
        text.textAlign = Paint.Align.CENTER
        text.color = 0xCCEAF7EF.toInt()
        text.textSize = 14f * s
        c.drawText("Выживание • добыча • постройка", W / 2f, l.subY, text)

        drawButton(c, l.play, "Играть", BtnStyle.PRIMARY)
        drawButton(c, l.worlds, "Миры и шахты (500 / 30)", BtnStyle.SECONDARY)
        drawButton(c, l.settings, "Настройки", BtnStyle.SECONDARY)
        drawButton(c, l.exit, "Выход", BtnStyle.SECONDARY)
        drawRoundBtnBg(c, l.mute)
        drawSpeaker(c, l.mute, muted)

        text.textAlign = Paint.Align.CENTER
        text.color = 0x99FFFFFF.toInt()
        text.textSize = 12f * s
        c.drawText("Уровень " + level + "  •  Мир " + bestWorld + "  •  Шахта " + bestMine, W / 2f, l.infoY, text)
        text.color = 0x88E0B84A.toInt()
        c.drawText("🏆 Достижений: " + achCount, W / 2f, l.infoY + 18f * s, text)

        // ежедневное задание
        val dr = dailyPanel()
        drawCard(c, dr)
        dailyClaimRect = null
        text.textAlign = Paint.Align.LEFT
        text.textSize = 12f * s
        text.color = 0xFFFFD54A.toInt()
        c.drawText("📅 Задание дня", dr.left + 12f * s, dr.top + 18f * s, text)
        text.textSize = 10.5f * s
        text.color = 0xFFEAF7EF.toInt()
        c.drawText(dailyDesc(), dr.left + 12f * s, dr.top + 36f * s, text)
        drawBar(c, RectF(dr.left + 12f * s, dr.top + 46f * s, dr.right - 12f * s, dr.top + 52f * s), dailyProg.toFloat() / dailyTarget, 0xFFB45AE6.toInt(), 0x66000000.toInt())
        if (dailyDone) {
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 11f * s
            text.color = 0xFF9FE08A.toInt()
            c.drawText("Сделано ✓", dr.right - 12f * s, dr.top + 26f * s, text)
        } else if (dailyProg >= dailyTarget) {
            val claim = RectF(dr.right - 106f * s, dr.top + 12f * s, dr.right - 8f * s, dr.bottom - 8f * s)
            drawButton(c, claim, "Забрать", BtnStyle.PRIMARY)
            dailyClaimRect = claim
        } else {
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 10f * s
            text.color = 0x99FFFFFF.toInt()
            c.drawText("Награда +" + dailyReward() + " XP", dr.right - 12f * s, dr.top + 28f * s, text)
        }
        if (dailyToastT > 0f) {
            val tw = min(W * 0.92f, 340f * s)
            val tr = RectF(W / 2f - tw / 2, dr.top - 34f * s, W / 2f + tw / 2, dr.top - 8f * s)
            fill.shader = null
            fill.color = 0xE62A4A2E.toInt()
            c.drawRoundRect(tr, 12f * s, 12f * s, fill)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11f * s
            text.color = 0xFFBFEFFF.toInt()
            c.drawText(dailyToasted, tr.centerX(), tr.centerY() + 4f * s, text)
        }
    }

    private fun tapMenu(x: Float, y: Float) {
        val cr = dailyClaimRect
        if (cr != null && cr.contains(x, y)) { dailyClaim(); return }
        val l = menuUi()
        if (l.play.contains(x, y)) { levelKind = 0; levelIdx = worldSel; startLevel() }
        else if (l.worlds.contains(x, y)) { state = State.LEVELS; prevState = State.MENU }
        else if (l.settings.contains(x, y)) { state = State.SETTINGS; prevState = State.MENU }
        else if (l.exit.contains(x, y)) exitApp()
        else if (l.mute.contains(x, y)) toggleMute()
    }

    // ==================== МИРЫ И ШАХТЫ ====================
    private data class LevelsUi(
        val lw: RectF, val rw: RectF, val lm: RectF, val rm: RectF,
        val pw: RectF, val pm: RectF, val back: RectF, val wY: Float, val mY: Float
    )

    private fun levelsUi(): LevelsUi {
        val card = levelsCard()
        val s = scale
        val aw = 46f * s
        val y1 = card.top + 92f * s
        val y2 = card.top + 200f * s
        val lw = RectF(card.left + 20f * s, y1, card.left + 20f * s + aw, y1 + 42f * s)
        val rw = RectF(card.right - 20f * s - aw, y1, card.right - 20f * s, y1 + 42f * s)
        val lm = RectF(card.left + 20f * s, y2, card.left + 20f * s + aw, y2 + 42f * s)
        val rm = RectF(card.right - 20f * s - aw, y2, card.right - 20f * s, y2 + 42f * s)
        val bw = min(card.width() * 0.72f, 230f * s)
        val bh = 48f * s
        val pw = RectF(card.centerX() - bw / 2, card.bottom - 180f * s, card.centerX() + bw / 2, card.bottom - 180f * s + bh)
        val pm = RectF(card.centerX() - bw / 2, card.bottom - 180f * s + bh + 10f * s, card.centerX() + bw / 2, card.bottom - 180f * s + 2 * bh + 10f * s)
        val back = RectF(card.centerX() - bw / 2, card.bottom - 24f * s - bh, card.centerX() + bw / 2, card.bottom - 24f * s)
        return LevelsUi(lw, rw, lm, rm, pw, pm, back, y1, y2)
    }

    private fun drawLevels(c: Canvas) {
        dim(c, 0.55f)
        val card = levelsCard()
        val u = levelsUi()
        drawCard(c, card)
        val s = scale
        titleText(c, "Миры и шахты", W / 2f, card.top + 44f * s, 20f * s)

        text.textAlign = Paint.Align.LEFT
        text.color = 0xFFFFFFFF.toInt()
        text.isFakeBoldText = true
        text.textSize = 15f * s
        c.drawText("🌍 Мир " + worldSel + " / 500", card.left + 80f * s, u.wY + 28f * s, text)
        c.drawText("⛏ Шахта " + mineSel + " / 30", card.left + 80f * s, u.mY + 28f * s, text)
        text.isFakeBoldText = false
        text.textSize = 12f * s
        text.color = 0x99FFFFFF.toInt()
        c.drawText(if (levelKind == 0) "Рекорд: мир " + bestWorld else "Рекорд: шахта " + bestMine, card.left + 80f * s, u.wY + 44f * s, text)
        c.drawText("Чем глубже — тем лучше руды", card.left + 80f * s, u.mY + 44f * s, text)
        text.color = 0xFFFFFFFF.toInt()

        drawRoundBtnBg(c, u.lw); drawRoundBtnBg(c, u.rw); drawRoundBtnBg(c, u.lm); drawRoundBtnBg(c, u.rm)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 16f * s
        c.drawText("◀", u.lw.centerX(), u.lw.centerY() + 6f * s, text)
        c.drawText("▶", u.rw.centerX(), u.rw.centerY() + 6f * s, text)
        c.drawText("◀", u.lm.centerX(), u.lm.centerY() + 6f * s, text)
        c.drawText("▶", u.rm.centerX(), u.rm.centerY() + 6f * s, text)

        drawButton(c, u.pw, "Играть Мир " + worldSel, BtnStyle.PRIMARY)
        drawButton(c, u.pm, "Играть Шахту " + mineSel, BtnStyle.PRIMARY)
        drawButton(c, u.back, "Назад", BtnStyle.SECONDARY)
    }

    private fun levelsTap(x: Float, y: Float) {
        val u = levelsUi()
        if (u.lw.contains(x, y)) { worldSel = if (worldSel == 1) 500 else worldSel - 1 }
        else if (u.rw.contains(x, y)) { worldSel = if (worldSel == 500) 1 else worldSel + 1 }
        else if (u.lm.contains(x, y)) { mineSel = if (mineSel == 1) 30 else mineSel - 1 }
        else if (u.rm.contains(x, y)) { mineSel = if (mineSel == 30) 1 else mineSel + 1 }
        else if (u.pw.contains(x, y)) { levelKind = 0; levelIdx = worldSel; startLevel() }
        else if (u.pm.contains(x, y)) { levelKind = 1; levelIdx = mineSel; startLevel() }
        else if (u.back.contains(x, y)) state = prevState
    }


    // ==================== НАСТРОЙКИ ====================
    private class SettingRow(val label: String, val type: SType, val pref: String = "", val options: Array<String> = emptyArray())

    private fun defaultBool2(key: String): Boolean = when (key) { "vibro", "fps" -> false; else -> true }
    private fun pBool(key: String): Boolean = prefs.getBoolean(key, defaultBool2(key))
    private fun defaultInt2(key: String): Int = when (key) {
        "uiScale" -> 1; "orient" -> 0; "musicVol" -> 70; "sfxVol" -> 80; else -> 0
    }
    private fun pInt(key: String): Int = prefs.getInt(key, defaultInt2(key))

    private fun settingRows(): List<SettingRow> = listOf(
        SettingRow("Музыка", SType.TOGGLE, "musicOn"),
        SettingRow("Громкость музыки", SType.SLIDER, "musicVol"),
        SettingRow("Звуки", SType.TOGGLE, "sfxOn"),
        SettingRow("Громкость звуков", SType.SLIDER, "sfxVol"),
        SettingRow("Размер интерфейса", SType.CYCLER, "uiScale", arrayOf("Мелкий", "Средний", "Крупный")),
        SettingRow("Ориентация", SType.CYCLER, "orient", arrayOf("Авто", "Портрет", "Ландшафт")),
        SettingRow("Частицы", SType.TOGGLE, "particles"),
        SettingRow("Тряска экрана", SType.TOGGLE, "shake"),
        SettingRow("Вибрация", SType.TOGGLE, "vibro"),
        SettingRow("Счётчик FPS", SType.TOGGLE, "fps"),
        SettingRow("Тема интерфейса", SType.CYCLER, "lightTheme", arrayOf("Тёмная", "Светлая")),
        SettingRow("Режим цветов", SType.CYCLER, "colorblind", arrayOf("Обычные", "Для дальтоников")),
        SettingRow("Уменьшить движение", SType.TOGGLE, "noMotion"),
        SettingRow("Погода мира", SType.CYCLER, "worldTheme", arrayOf("Обычно", "Холодно", "Пустыня")),
        SettingRow("Достижения", SType.ACTION, "achievements"),
        SettingRow("Копировать прогресс", SType.ACTION, "export"),
        SettingRow("Сброс прогресса", SType.ACTION, "reset"),
        SettingRow("Назад", SType.ACTION, "back")
    )

    private fun settingValueText(r: SettingRow): String = when (r.type) {
        SType.TOGGLE -> if (pBool(r.pref)) "Вкл" else "Выкл"
        SType.SLIDER -> pInt(r.pref).coerceIn(0, 100).toString() + "%"
        SType.CYCLER -> r.options[pInt(r.pref).coerceIn(0, r.options.size - 1)]
        SType.ACTION -> ""
    }

    private fun settingsRowsArea(): Pair<Float, Float> {
        val card = settingsCard()
        val top = card.top + 62f * scale
        val rowH = (card.bottom - top - 18f * scale) / settingRows().size
        return top to rowH
    }

    private fun drawSettings(c: Canvas) {
        dim(c, 0.55f)
        val card = settingsCard()
        drawCard(c, card)
        titleText(c, "Настройки", W / 2f, card.top + 42f * scale, 20f * scale)
        val s = scale
        if (achOpen) {
            val r = RectF(card.left + 14f * s, card.top + 66f * s, card.right - 14f * s, card.bottom - 74f * s)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 12.5f * s
            text.isFakeBoldText = false
            var yy = r.top + 8f * s
            for ((key, title) in achDefs) {
                val got = prefs.getBoolean("ach_" + key, false)
                text.color = if (got) 0xFFA9E3C4.toInt() else 0x88A0AAB4.toInt()
                c.drawText((if (got) "✓ " else "✗ ") + title, r.left + 6f * s, yy, text)
                yy += 20f * s
            }
            text.color = 0x88CFD8DC.toInt()
            c.drawText("Открыто: " + achCount + " / " + achDefs.size, r.left + 6f * s, yy + 4f * s, text)
            val back = RectF(r.right - 130f * s, card.bottom - 66f * s, r.right, card.bottom - 16f * s)
            achBackRect = back
            drawButton(c, back, "Назад", BtnStyle.SECONDARY)
            return
        }
        achBackRect = null
        val rows = settingRows()
        val (top, rowH) = settingsRowsArea()
        for (i in rows.indices) {
            val r = RectF(card.left + 14f * s, top + i * rowH, card.right - 14f * s, top + (i + 1) * rowH - 3f * s)
            drawSettingRow(c, r, rows[i])
        }
        if (settingsToastT > 0f) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 12f * s
            text.color = 0xFFA9E3C4.toInt()
            c.drawText(settingsToast, W / 2f, card.bottom - 10f * s, text)
        }
    }

    private fun drawSettingRow(c: Canvas, r: RectF, sr: SettingRow) {
        val s = scale
        text.textAlign = Paint.Align.LEFT
        text.textSize = 12.5f * s
        text.isFakeBoldText = false
        text.color = if (sr.type == SType.ACTION) 0xFFA9E3C4.toInt() else 0xFFEAF7EF.toInt()
        stroke.color = 0x14FFFFFF.toInt()
        stroke.strokeWidth = 1f
        c.drawLine(r.left, r.bottom, r.right, r.bottom, stroke)
        when (sr.type) {
            SType.TOGGLE -> {
                c.drawText(sr.label, r.left + 4f * s, r.centerY() + 5f * s, text)
                val on = pBool(sr.pref)
                val pw = 54f * s
                val ph = 28f * s
                val pill = RectF(r.right - pw, r.centerY() - ph / 2, r.right, r.centerY() + ph / 2)
                fill.shader = null
                fill.color = if (on) 0xFF34C759.toInt() else 0xFF3A4A41.toInt()
                c.drawRoundRect(pill, ph / 2, ph / 2, fill)
                val knobX = if (on) pill.right - ph * 0.8f else pill.left + ph * 0.2f
                fill.color = 0xFFFFFFFF.toInt()
                c.drawCircle(knobX, pill.centerY(), ph * 0.3f, fill)
            }
            SType.SLIDER -> {
                val v = pInt(sr.pref).coerceIn(0, 100) / 100f
                c.drawText(sr.label + "  " + (v * 100).toInt() + "%", r.left + 4f * s, r.top + 14f * s, text)
                val track = RectF(r.left + 4f * s, r.top + 20f * s, r.right - 4f * s, r.top + 26f * s)
                fill.shader = null
                fill.color = 0xFF26473A.toInt()
                c.drawRoundRect(track, 3f * s, 3f * s, fill)
                val fillW = track.width() * v
                fill.color = 0xFF4FC98A.toInt()
                c.drawRoundRect(RectF(track.left, track.top, track.left + fillW, track.bottom), 3f * s, 3f * s, fill)
                fill.color = 0xFFFFFFFF.toInt()
                c.drawCircle(track.left + fillW, track.centerY(), 7f * s, fill)
            }
            SType.CYCLER -> {
                c.drawText(sr.label, r.left + 4f * s, r.centerY() + 5f * s, text)
                val txt = settingValueText(sr)
                text.color = 0xFFFFD54A.toInt()
                text.textAlign = Paint.Align.RIGHT
                text.textSize = 12.5f * s
                c.drawText(txt, r.right - 36f * s, r.centerY() + 5f * s, text)
                text.textAlign = Paint.Align.LEFT
                text.color = 0xFFEAF7EF.toInt()
                text.textSize = 15f * s
                c.drawText("◀", r.right - 30f * s, r.centerY() + 5f * s, text)
                c.drawText("▶", r.right - 12f * s, r.centerY() + 5f * s, text)
            }
            SType.ACTION -> {
                text.isFakeBoldText = true
                text.textAlign = Paint.Align.CENTER
                c.drawText(sr.label, W / 2f, r.centerY() + 5f * s, text)
                text.textAlign = Paint.Align.LEFT
                text.isFakeBoldText = false
            }
        }
    }

    private fun settingsTap(x: Float, y: Float) {
        if (achOpen) {
            val br = achBackRect
            if (br != null && br.contains(x, y)) achOpen = false
            return
        }
        val card = settingsCard()
        val (top, rowH) = settingsRowsArea()
        val rows = settingRows()
        val s = scale
        for (i in rows.indices) {
            val r = RectF(card.left + 14f * s, top + i * rowH, card.right - 14f * s, top + (i + 1) * rowH - 3f * s)
            if (r.contains(x, y)) {
                onSettingTap(rows[i], r, x)
                return
            }
        }
    }

    private fun onSettingTap(sr: SettingRow, rect: RectF, x: Float) {
        when (sr.type) {
            SType.TOGGLE -> prefs.edit().putBoolean(sr.pref, !pBool(sr.pref)).apply()
            SType.SLIDER -> {
                val frac = ((x - rect.left) / rect.width()).coerceIn(0f, 1f)
                prefs.edit().putInt(sr.pref, (frac * 100).toInt()).apply()
            }
            SType.CYCLER -> {
                val size = sr.options.size
                val idx = pInt(sr.pref).coerceIn(0, size - 1)
                val step = if (x < rect.centerX()) -1 else 1
                prefs.edit().putInt(sr.pref, ((idx + step) % size + size) % size).apply()
            }
            SType.ACTION -> when (sr.pref) {
                "reset" -> resetProgress()
                "achievements" -> achOpen = true
                "export" -> exportProgress()
                "achback" -> achOpen = false
                "back" -> state = prevState
            }
        }
        applySettings()
    }

    private fun exportProgress() {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
    val stats = StringBuilder()
    stats.append("Tilkayo Run — прогресс\n")
    stats.append("Уровень ").append(level).append(" • XP ").append(xp.toInt()).append("\n")
    stats.append("Рекорды: мир ").append(bestWorld).append(", шахта ").append(bestMine).append("\n")
    stats.append("Достижений: ").append(achCount).append(" / ").append(achDefs.size).append("\n")
    stats.append("Лучшая глубина: ").append(deepest).append(" блоков")
    cm.setPrimaryClip(android.content.ClipData.newPlainText("Tilkayo Run", stats.toString()))
    settingsToast = "Скопировано: " + achCount + " достижений"
    settingsToastT = 3f
    saveProgress()
}

    private fun resetProgress() {
        level = 1
        xp = 0f
        points = 0
        nextNeed = 30f
        for (i in 0..5) upg[i] = 0
        bestWorld = 1
        bestMine = 1
        prefs.edit()
            .putInt("level", 1).putFloat("xp", 0f).putInt("points", 0)
            .putInt("upg0", 0).putInt("upg1", 0).putInt("upg2", 0)
            .putInt("upg3", 0).putInt("upg4", 0).putInt("upg5", 0)
            .putInt("bestWorld", 1).putInt("bestMine", 1)
            .apply()
    }

    private fun applySettings() {
        uiScaleIdx = prefs.getInt("uiScale", 1).coerceIn(0, 2)
        musicOn = prefs.getBoolean("musicOn", true)
        sfxOn = prefs.getBoolean("sfxOn", true)
        musicVol = prefs.getInt("musicVol", 70).coerceIn(0, 100)
        sfxVol = prefs.getInt("sfxVol", 80).coerceIn(0, 100)
        particlesOn = prefs.getBoolean("particles", true)
        shakeOn = prefs.getBoolean("shake", true)
        vibroOn = prefs.getBoolean("vibro", false)
        fpsOn = prefs.getBoolean("fps", false)
        orient = prefs.getInt("orient", 0).coerceIn(0, 2)
        lightTheme = prefs.getBoolean("lightTheme", false)
        colorblind = prefs.getBoolean("colorblind", false)
        reduceMotion = prefs.getBoolean("noMotion", false)
        worldTheme = prefs.getInt("worldTheme", 0).coerceIn(0, 2)
        sound.setMusic(musicOn, musicVol / 100f)
        sound.setSfx(sfxOn, sfxVol / 100f)
        applyOrient()
    }


    // ==================== ИНВЕНТАРЬ ====================
    private var won = false
    private var craftScroll = 0

    private fun invSlotRects(): List<RectF> {
        val card = levelsCard()
        val s = scale
        val cols = 8
        val gap = 6f * s
        val slot = (card.width() - 20f * s - (cols - 1) * gap) / cols
        val x0 = card.left + 10f * s
        val y0 = card.top + 64f * s
        return (0 until 16).map { i ->
            val cx = i % cols
            val cy = i / cols
            RectF(x0 + cx * (slot + gap) / (if (true) 1 else 1), y0 + cy * (slot + gap), x0 + cx * (slot + gap) + slot, y0 + cy * (slot + gap) + slot)
        }
    }

    private fun drawInv(c: Canvas) {
        dim(c, 0.55f)
        val card = levelsCard()
        drawCard(c, card)
        val s = scale
        titleText(c, "Сумка", W / 2f, card.top + 44f * s, 20f * s)
        val slots = invSlotRects()
        for (i in 0 until 16) {
            val r = slots[i]
            fill.shader = null
            fill.color = if (i == sel) 0xFF14305A.toInt() else 0xFF0A1526.toInt()
            c.drawRoundRect(r, 5f * s, 5f * s, fill)
            stroke.color = if (i == sel) 0xFFFFD24A.toInt() else 0xFF4A6B9C.toInt()
            stroke.strokeWidth = (if (i == sel) 2f else 1f) * s
            c.drawRoundRect(r, 5f * s, 5f * s, stroke)
            if (i < inv.size) {
                drawItemIcon(c, r.centerX(), r.centerY(), inv[i].item)
                text.textAlign = Paint.Align.RIGHT
                text.textSize = 9f * s
                text.color = 0xFFFFFFFF.toInt()
                c.drawText(inv[i].count.toString(), r.right - 4f * s, r.bottom - 4f * s, text)
            }
        }
        val y = card.top + 64f * s + 2f * (invSlotRects()[0].height() + 6f * s)
        text.textAlign = Paint.Align.LEFT
        text.color = 0xFFFFFFFF.toInt()
        text.textSize = 13f * s
        if (sel in 0 until inv.size) {
            val it = inv[sel]
            c.drawText(itemName(it.item) + " × " + it.count, card.left + 16f * s, y + 6f * s, text)
            if (isPotion(it.item)) {
                val desc = when (it.item) {
                    POTION_BASE -> "Мгновенно +12 HP"
                    POTION_BASE + 1 -> "Скорость ⏱30с"
                    POTION_BASE + 2 -> "Защита ⏱30с"
                    POTION_BASE + 3 -> "Невидимость ⏱20с"
                    else -> ""
                }
                text.color = 0xFFDDEEFF.toInt()
                text.textSize = 11f * s
                c.drawText(desc, card.left + 16f * s, y + 24f * s, text)
            } else if (isFood(it.item)) {
                val f = foodOf(it.item)
                if (f != null) {
                    text.color = 0x99FFFFFF.toInt()
                    text.textSize = 11f * s
                    c.drawText("Сытость +" + f.hunger + "   Здоровье " + (if (f.heal >= 0) "+" else "") + f.heal, card.left + 16f * s, y + 24f * s, text)
                }
            }
        } else {
            c.drawText("Выбери предмет", card.left + 16f * s, y + 6f * s, text)
        }
        val bw = min(card.width() * 0.3f, 110f * s)
        val bh = 42f * s
        val by = card.bottom - 64f * s
        val eat = RectF(card.left + 16f * s, by, card.left + 16f * s + bw, by + bh)
        val drop = RectF(card.centerX() - bw / 2, by, card.centerX() + bw / 2, by + bh)
        val back = RectF(card.right - 16f * s - bw, by, card.right - 16f * s, by + bh)
        if (sel in 0 until inv.size && isConsumable(inv[sel].item)) drawButton(c, eat, if (isPotion(inv[sel].item)) "Выпить" else "Съесть", BtnStyle.PRIMARY)
        else drawButton(c, eat, "—", BtnStyle.SECONDARY)
        drawButton(c, drop, "Скинуть", BtnStyle.WARN)
        drawButton(c, back, "Назад", BtnStyle.SECONDARY)
        storeRects = InvRects(eat, drop, back, y)
    }

    private class InvRects(val eat: RectF, val drop: RectF, val back: RectF, val infoY: Float)
    private var storeRects: InvRects? = null

    private fun invUi(): InvRects {
        val card = levelsCard()
        val s = scale
        val bw = min(card.width() * 0.3f, 110f * s)
        val bh = 42f * s
        val by = card.bottom - 64f * s
        return InvRects(
            RectF(card.left + 16f * s, by, card.left + 16f * s + bw, by + bh),
            RectF(card.centerX() - bw / 2, by, card.centerX() + bw / 2, by + bh),
            RectF(card.right - 16f * s - bw, by, card.right - 16f * s, by + bh),
            card.top + 64f * s + 2f * (invSlotRects()[0].height() + 6f * s)
        )
    }

    private fun invTap(x: Float, y: Float) {
        val slots = invSlotRects()
        for (i in 0 until 16) if (slots[i].contains(x, y)) {
            if (penalty > 0f && i < inv.size && isWeapon(inv[i].item)) { return }
            sel = if (i < inv.size) i else sel
            return
        }
        val u = invUi()
        if (sel in 0 until inv.size) {
            if (isConsumable(inv[sel].item) && u.eat.contains(x, y)) { eatItem(sel); return }
            if (u.drop.contains(x, y)) { removeItem(inv[sel].item, 1); if (sel >= inv.size) sel = inv.size - 1; return }
        }
        if (u.back.contains(x, y)) {
            state = if (prevState != State.PAUSE) State.PLAY else State.PAUSE
        }
    }

    // ==================== КРАФТ ====================
    private fun craftRowsArea(): Pair<Float, Float> {
        val card = levelsCard()
        val s = scale
        val top = card.top + 74f * s
        val rowH = ((card.bottom - 24f * s) - top) / 5f
        return top to rowH
    }

    private var craftCat = 0

    private fun craftFiltered(): List<Recipe> = if (craftCat == 0) recipes else recipes.filter { r ->
        when (craftCat) {
            1 -> isTool(r.result)
            2 -> isWeapon(r.result)
            3 -> !isTool(r.result) && !isWeapon(r.result) && !isFood(r.result) && !isPotion(r.result)
            4 -> isFood(r.result)
            else -> isPotion(r.result)
        }
    }

    private fun craftChips(): Array<RectF> {
        val card = levelsCard()
        val s = scale
        val gap = 6f * s
        val cw = (card.width() - 24f * s - 5f * gap) / 6f
        return (0 until 6).map { i ->
            RectF(card.left + 12f * s + i * (cw + gap), card.top + 52f * s, card.left + 12f * s + i * (cw + gap) + cw, card.top + 72f * s)
        }.toTypedArray()
    }

    private fun drawCraft(c: Canvas) {
        dim(c, 0.55f)
        val card = levelsCard()
        drawCard(c, card)
        val s = scale
        titleText(c, "Крафт", W / 2f, card.top + 44f * s, 20f * s)
        val filtered = craftFiltered()
        // фильтры-чипы
        val chips = craftChips()
        val chipNames = arrayOf("Все", "Инстр.", "Оружие", "Блоки", "Еда", "Зелья")
        for (ci in chips.indices) {
            val cr = chips[ci]
            drawButton(c, cr, chipNames[ci], if (ci == craftCat) BtnStyle.PRIMARY else BtnStyle.SECONDARY)
        }
        val (top, rowH) = craftRowsArea()
        val pages = maxOf(1, (filtered.size + 4) / 5)
        craftScroll = craftScroll.coerceIn(0, pages - 1)
        for (i in 0 until 5) {
            val idx = craftScroll * 5 + i
            if (idx >= filtered.size) break
            val rp = filtered[idx]
            val r = RectF(card.left + 12f * s, top + i * rowH, card.right - 12f * s, top + (i + 1) * rowH - 4f * s)
            fill.shader = null
            fill.color = 0x55264037.toInt()
            c.drawRoundRect(r, 12f * s, 12f * s, fill)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 13f * s
            text.color = 0xFFFFFFFF.toInt()
            c.drawText(rp.name, r.left + 12f * s, r.top + 16f * s, text)
            text.textSize = 10f * s
            text.color = 0x99FFFFFF.toInt()
            val costTxt = rp.cost.joinToString("  ") { (it, n) -> n.toString() + "× " + itemName(it) }
            c.drawText(costTxt, r.left + 12f * s, r.top + 32f * s, text)
            val can = rp.cost.all { (it, n) -> countItem(it) >= n }
            val cb = RectF(r.right - (60f * s + 8f * s), r.top + 8f * s, r.right - 8f * s, r.bottom - 8f * s)
            drawButton(c, cb, if (can) "✔" else "…", if (can) BtnStyle.PRIMARY else BtnStyle.SECONDARY)
        }
        // пагинация
        text.textAlign = Paint.Align.CENTER
        text.textSize = 12f * s
        text.color = 0xFFFFFFFF.toInt()
        c.drawText("" + (craftScroll + 1) + "/" + pages, W / 2f, card.bottom - 10f * s, text)
        val up = RectF(W / 2f - 90f * s, card.bottom - 22f * s, W / 2f - 30f * s, card.bottom - 2f * s)
        val down = RectF(W / 2f + 30f * s, card.bottom - 22f * s, W / 2f + 90f * s, card.bottom - 2f * s)
        drawRoundBtnBg(c, up); drawRoundBtnBg(c, down)
        c.drawText("▲", up.centerX(), up.centerY() + 5f * s, text)
        c.drawText("▼", down.centerX(), down.centerY() + 5f * s, text)
        storeCraft = CraftRects(up, down)
    }

    private class CraftRects(val up: RectF, val down: RectF)
    private var storeCraft: CraftRects? = null

    private fun craftUi(): CraftRects {
        val card = levelsCard()
        val s = scale
        return CraftRects(
            RectF(W / 2f - 90f * s, card.bottom - 22f * s, W / 2f - 30f * s, card.bottom - 2f * s),
            RectF(W / 2f + 30f * s, card.bottom - 22f * s, W / 2f + 90f * s, card.bottom - 2f * s)
        )
    }

    private fun craftTap(x: Float, y: Float) {
        val card = levelsCard()
        val s = scale
        val chips = craftChips()
        for (ci in chips.indices) {
            if (chips[ci].contains(x, y)) {
                craftCat = if (craftCat == ci) 0 else ci
                craftScroll = 0
                return
            }
        }
        val filtered = craftFiltered()
        val (top, rowH) = craftRowsArea()
        for (i in 0 until 5) {
            val idx = craftScroll * 5 + i
            if (idx >= filtered.size) break
            val r = RectF(card.left + 12f * s, top + i * rowH, card.right - 12f * s, top + (i + 1) * rowH - 4f * s)
            val cb = RectF(r.right - (60f * s + 8f * s), r.top + 8f * s, r.right - 8f * s, r.bottom - 8f * s)
            if (cb.contains(x, y)) { craftRecipe(filtered[idx]); return }
        }
        val u = craftUi()
        val pages = (recipes.size + 4) / 5
        if (u.up.contains(x, y)) craftScroll = (craftScroll - 1 + pages) % pages
        else if (u.down.contains(x, y)) craftScroll = (craftScroll + 1) % pages
        else if (x > card.left && x < card.right && y > top && y < card.bottom - 26f * s) { /* внутри — ничего */ }
        else state = State.PLAY
    }

    // ==================== ПРОКАЧКА ====================
    private fun upgradeRowsArea(): Pair<Float, Float> {
        val card = levelsCard()
        val s = scale
        val top = card.top + 96f * s
        val rowH = ((card.bottom - 26f * s) - top) / 7f
        return top to rowH
    }

    private fun drawUpgrade(c: Canvas) {
        dim(c, 0.55f)
        val card = levelsCard()
        drawCard(c, card)
        val s = scale
        titleText(c, "Прокачка", W / 2f, card.top + 44f * s, 20f * s)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * s
        text.color = 0xFFFFFFFF.toInt()
        c.drawText("Уровень " + level + "   Очков: " + points, card.left + 16f * s, card.top + 70f * s, text)
        drawBar(c, RectF(card.left + 16f * s, card.top + 78f * s, card.left + 200f * s, card.top + 84f * s), xp / nextNeed, 0xFFB39DDB.toInt(), 0x66000000.toInt())
        val names = arrayOf("Здоровье +4", "Скорость +6%", "Сила добычи +10%", "Урон меча +1", "Сытость +2", "Медленный голод", "Броня -5% урона")
        val (top, rowH) = upgradeRowsArea()
        for (i in 0 until 7) {
            val r = RectF(card.left + 12f * s, top + i * rowH, card.right - 12f * s, top + (i + 1) * rowH - 4f * s)
            fill.shader = null
            fill.color = 0x55264037.toInt()
            c.drawRoundRect(r, 12f * s, 12f * s, fill)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 12.5f * s
            text.color = 0xFFFFFFFF.toInt()
            c.drawText(names[i] + "  [" + upg[i] + "]", r.left + 12f * s, r.top + 18f * s, text)
            text.textSize = 10f * s
            text.color = 0x99FFFFFF.toInt()
            c.drawText(upgDesc(i), r.left + 12f * s, r.top + 33f * s, text)
            val cb = RectF(r.right - (46f * s + 8f * s), r.top + 8f * s, r.right - 8f * s, r.bottom - 8f * s)
            drawButton(c, cb, if (points > 0 && upg[i] < 10) "Куп" else "MAX", if (points > 0 && upg[i] < 10) BtnStyle.PRIMARY else BtnStyle.SECONDARY)
        }
        val back = RectF(card.centerX() - 90f * s, card.bottom - 120f * s, card.centerX() + 90f * s, card.bottom - 120f * s + 40f * s)
        drawButton(c, back, "Назад", BtnStyle.SECONDARY)
        storeUpgBack = back
    }

    private fun upgDesc(i: Int): String = when (i) {
        0 -> "Максимум здоровья"
        1 -> "Скорость бега"
        2 -> "Скорость добычи"
        3 -> "Урон по котам"
        4 -> "Максимум сытости"
        5 -> "Голод падает медленнее"
        else -> "Снижает урон от котов"
    }

    private var storeUpgBack: RectF? = null

    private fun upgradeTap(x: Float, y: Float) {
        val (top, rowH) = upgradeRowsArea()
        val card = levelsCard()
        val s = scale
        for (i in 0 until 7) {
            val r = RectF(card.left + 12f * s, top + i * rowH, card.right - 12f * s, top + (i + 1) * rowH - 4f * s)
            val cb = RectF(r.right - (46f * s + 8f * s), r.top + 8f * s, r.right - 8f * s, r.bottom - 8f * s)
            if (cb.contains(x, y) && points > 0 && upg[i] < 10) {
                upg[i]++
                points--
                prefs.edit().putInt("upg$i", upg[i]).apply()
                saveProgress()
                sound.place()
                return
            }
        }
        val back = storeUpgBack
        if (back != null && back.contains(x, y)) state = State.PLAY
    }

    private fun saveProgress() {
        prefs.edit().putInt("level", level).putFloat("xp", xp).putInt("points", points)
        .putFloat("totalXp", totalXp).putInt("foodCount", totalFood).apply()
    }

    // ==================== ПАУЗА / КОНЕЦ ====================
    private fun drawPause(c: Canvas) {
        dim(c, 0.6f)
        val card = levelsCard()
        drawCard(c, card)
        val s = scale
        titleText(c, "Пауза", W / 2f, card.top + 60f * s, 22f * s)
        text.textAlign = Paint.Align.CENTER
        text.color = 0xFFEAF7EF.toInt()
        text.textSize = 13f * s
        c.drawText("Мир/Шахта " + levelIdx + " • Уровень " + level, W / 2f, card.centerY() - 60f * s, text)
        val bw = min(card.width() * 0.7f, 240f * s)
        val bh = 50f * s
        val b1 = RectF(card.centerX() - bw / 2, card.centerY() - 20f * s, card.centerX() + bw / 2, card.centerY() - 20f * s + bh)
        val b2 = RectF(card.centerX() - bw / 2, b1.bottom + 12f * s, card.centerX() + bw / 2, b1.bottom + 12f * s + bh)
        val b3 = RectF(card.centerX() - bw / 2, b2.bottom + 12f * s, card.centerX() + bw / 2, b2.bottom + 12f * s + bh)
        drawButton(c, b1, "Продолжить", BtnStyle.PRIMARY)
        drawButton(c, b2, "Настройки", BtnStyle.SECONDARY)
        drawButton(c, b3, "В меню", BtnStyle.SECONDARY)
        storePause = PauseRects(b1, b2, b3)
    }

    private class PauseRects(val b1: RectF, val b2: RectF, val b3: RectF)
    private var storePause: PauseRects? = null

    private fun pauseUi(): PauseRects {
        val card = levelsCard()
        val s = scale
        val bw = min(card.width() * 0.7f, 240f * s)
        val bh = 50f * s
        val b1 = RectF(card.centerX() - bw / 2, card.centerY() - 20f * s, card.centerX() + bw / 2, card.centerY() - 20f * s + bh)
        val b2 = RectF(card.centerX() - bw / 2, b1.bottom + 12f * s, card.centerX() + bw / 2, b1.bottom + 12f * s + bh)
        val b3 = RectF(card.centerX() - bw / 2, b2.bottom + 12f * s, card.centerX() + bw / 2, b2.bottom + 12f * s + bh)
        return PauseRects(b1, b2, b3)
    }

    private fun tapPause(x: Float, y: Float) {
        val u = pauseUi()
        if (u.b1.contains(x, y)) resumeGame()
        else if (u.b2.contains(x, y)) { prevState = State.PAUSE; state = State.SETTINGS }
        else if (u.b3.contains(x, y)) goMenu()
    }

    private fun drawOver(c: Canvas) {
        dim(c, 0.6f)
        val card = levelsCard()
        drawCard(c, card)
        val s = scale
        titleText(c, if (won) "Уровень пройден!" else "Тебя поймали!", W / 2f, card.top + 60f * s, 22f * s)
        text.textAlign = Paint.Align.CENTER
        text.color = 0xFFEAF7EF.toInt()
        text.textSize = 13f * s
        c.drawText("Время: " + fmt1(gameStartT) + " с", W / 2f, card.centerY() - 82f * s, text)
        c.drawText("Уровень " + level + " • XP " + fmt1(xp), W / 2f, card.centerY() - 58f * s, text)
        c.drawText("Блоков: " + goal + "  •  Руды: " + oreMined, W / 2f, card.centerY() - 34f * s, text)
        c.drawText("Опыт за забег: +" + (xp - runStXp).toInt(), W / 2f, card.centerY() - 10f * s, text)
        val openTxt = if (won) (if (levelKind == 0) "Мир " else "Шахта ") + levelIdx + " открыт!" else ""
        if (openTxt.isNotEmpty()) c.drawText(openTxt, W / 2f, card.centerY() + 14f * s, text)
        val bw = min(card.width() * 0.7f, 240f * s)
        val bh = 50f * s
        val bt = card.centerY() + 46f * s
        val b1 = RectF(card.centerX() - bw / 2, bt, card.centerX() + bw / 2, bt + bh)
        val b2 = RectF(card.centerX() - bw / 2, bt + bh + 12f * s, card.centerX() + bw / 2, bt + bh + 12f * s + bh)
        drawButton(c, b1, "Ещё раз", BtnStyle.PRIMARY)
        drawButton(c, b2, "В меню", BtnStyle.SECONDARY)
        storeOver = OverRects(b1, b2)
    }

    private class OverRects(val b1: RectF, val b2: RectF)
    private var storeOver: OverRects? = null

    private fun tapOver(x: Float, y: Float) {
        val card = levelsCard()
        val s = scale
        val bw = min(card.width() * 0.7f, 240f * s)
        val bh = 50f * s
        val bt = card.centerY() + 44f * s
        val b1 = RectF(card.centerX() - bw / 2, bt, card.centerX() + bw / 2, bt + bh)
        val b2 = RectF(card.centerX() - bw / 2, bt + bh + 12f * s, card.centerX() + bw / 2, bt + bh + 12f * s + bh)
        if (b1.contains(x, y)) startLevel()
        else if (b2.contains(x, y)) goMenu()
    }


    // ==================== УПРАВЛЕНИЕ ====================
    private fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun pauseGame() {
        if (state == State.PLAY) { state = State.PAUSE; lastNano = 0L }
    }

    private fun resumeGame() {
        if (state == State.PAUSE) { state = State.PLAY; lastNano = 0L }
    }

    private fun goMenu() {
        state = State.MENU
        cats.clear()
        particles.clear()
        saveProgress()
    }

    private fun toggleMute() {
        muted = !muted
        sound.applyMute(muted)
        prefs.edit().putBoolean("muted", muted).apply()
    }

    private fun exitApp() {
        saveProgress()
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
            State.PLAY -> { pauseGame(); true }
            State.PAUSE -> { goMenu(); true }
            State.OVER -> { goMenu(); true }
            State.INVENTORY, State.CRAFT, State.UPGRADE -> { state = State.PLAY; true }
            State.SETTINGS -> { state = prevState; true }
            State.LEVELS -> { state = State.MENU; true }
            State.MENU -> false
        }
    }

    // ==================== ЗВУК ====================
    private class SoundFx(private val context: Context) {
        private var pool: SoundPool? = null
        private var bgm: MediaPlayer? = null
        private val ids = HashMap<String, Int>()
        var muted = false
        var musicOn = true
        var sfxOn = true
        var musicVol = 0.7f
        var sfxVol = 0.8f

        private val catSounds = listOf(
            "meow1", "meow2", "meow3", "meow4", "purreow1", "purreow2",
            "purr1", "purr2", "purr3", "beg1", "beg2", "beg3", "eat1", "eat2"
        )

        init {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val p = SoundPool.Builder().setMaxStreams(12).setAudioAttributes(attrs).build()
            pool = p
            val rawNames = listOf("start", "over", "jump", "land", "drip", "catdeath") + catSounds.toList() +
                listOf("hiss1", "hiss2", "hiss3", "hurt1", "hurt2", "hurt3")
            for (n in rawNames) {
                val rid = context.resources.getIdentifier(n, "raw", context.packageName)
                if (rid != 0) ids[n] = p.load(context, rid, 1)
            }
            try {
                bgm = MediaPlayer.create(context, R.raw.bgm)
                bgm?.isLooping = true
                bgm?.setVolume(0f, 0f)
            } catch (e: Exception) {
                bgm = null
            }
        }

        fun refresh() {
            val mVol = if (muted || !musicOn) 0f else (musicVol * 0.7f).coerceIn(0f, 1f)
            try { bgm?.setVolume(mVol, mVol) } catch (e: Exception) {
            }
            try {
                val b = bgm
                val should = !muted && musicOn
                if (b != null) {
                    if (should && !b.isPlaying) b.start()
                    else if (!should && b.isPlaying) b.pause()
                }
            } catch (e: Exception) {
            }
        }

        fun setMusic(on: Boolean, vol: Float) { musicOn = on; musicVol = vol.coerceIn(0f, 1f); refresh() }
        fun setSfx(on: Boolean, vol: Float) { sfxOn = on; sfxVol = vol.coerceIn(0f, 1f) }
        fun startMusic() = refresh()
        fun pauseMusic() {
            try { val b = bgm; if (b != null && b.isPlaying) b.pause() } catch (e: Exception) {
            }
        }
        fun resumeMusic() { if (!muted) refresh() }
        fun applyMute(m: Boolean) { muted = m; refresh() }

        fun start() = play("start", 1f, 1f)
        fun tick() = play("jump", 1.1f + Math.random().toFloat() * 0.2f, 0.35f)
        fun breakBlock(ore: Boolean, soft: Boolean = false, wood: Boolean = false) = when {
            ore -> play("hiss1", 1.22f + Math.random().toFloat() * 0.12f, 0.72f)
            wood -> play("hiss1", 1.45f + Math.random().toFloat() * 0.12f, 0.6f)
            soft -> play("land", 1.12f + Math.random().toFloat() * 0.16f, 0.55f)
            else -> play("hiss1", 0.72f + Math.random().toFloat() * 0.12f, 0.62f)
        }
        fun splash() = play("drip", 1.6f + Math.random().toFloat() * 0.2f, 0.8f)
        fun portal() = play("purreow1", 1.35f, 0.7f)
        fun place() = play("start", 0.8f + Math.random().toFloat() * 0.3f, 0.7f)
        fun eat() = play("eat1", 1f, 0.9f)
        fun catHurt() = play("hurt" + (1 + (Math.random() * 3).toInt()).coerceIn(1, 3), 0.95f + Math.random().toFloat() * 0.15f, 1f)
        fun catDeath() = play("catdeath", 1f, 1f)
        fun ambientDrip() = play("drip", 0.75f + Math.random().toFloat() * 0.55f, 0.45f)
        fun levelUp() = play("meow2", 1.6f, 0.9f)
        fun meow() = play(catSounds[(Math.random() * catSounds.size).toInt().coerceIn(0, catSounds.size - 1)], 1f, 0.8f)
        fun over() = play("over", 1f, 1f)

        private fun rand(): Float = 0.85f + Math.random().toFloat() * 0.3f

        private fun play(name: String, rate: Float, vol: Float) {
            if (muted || !sfxOn) return
            val id = ids[name] ?: return
            try {
                val v = (vol * sfxVol).coerceIn(0f, 1f)
                pool?.play(id, v, v, 1, 0, rate)
            } catch (e: Exception) {
            }
        }

        fun release() {
            try { bgm?.release() } catch (e: Exception) {
            }
            bgm = null
            try { pool?.release() } catch (e: Exception) {
            }
            pool = null
        }
    }
}

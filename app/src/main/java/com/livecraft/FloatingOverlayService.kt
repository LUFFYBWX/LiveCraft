package com.livecraft

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.*
import android.widget.*
import java.net.HttpURLConnection
import java.net.URL

class FloatingOverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: View? = null
    private var floatingText: View? = null
    private var panelGiftIndex = 0
    private val panelHandler = Handler(Looper.getMainLooper())
    private val rotateGift = object : Runnable {
        override fun run() {
            val count = GiftRuleStore.load(this@FloatingOverlayService).size +
                (if (prefs().getBoolean(GameBridgeService.KEY_FOLLOW_ACTION_ENABLED, false)) 1 else 0) +
                (if (prefs().getBoolean(KEY_LIKE_GOAL_ENABLED, true)) 1 else 0)
            if (prefs().getBoolean(KEY_PANEL, false) && count > 1) {
                panelGiftIndex = (panelGiftIndex + 1) % count
                refreshPanel()
            }
            if (prefs().getBoolean(KEY_PANEL, false)) panelHandler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotification()
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("LiveCraft flutuante ativo")
            .setContentText("Controles sobre outros aplicativos")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PANEL_ON -> { prefs().edit().putBoolean(KEY_PANEL, true).apply(); showPanel(); showFloatingText() }
            ACTION_PANEL_OFF -> { prefs().edit().putBoolean(KEY_PANEL, false).putBoolean(KEY_TEXT, false).apply(); removePanel(); removeFloatingText() }
            ACTION_REFRESH -> { if (panel == null && prefs().getBoolean(KEY_PANEL, false)) showPanel() else refreshPanel(); if (prefs().getBoolean(KEY_TEXT, false)) showFloatingText() else removeFloatingText() }
            else -> if (prefs().getBoolean(KEY_PANEL, false)) showPanel()
        }
        if (prefs().getBoolean(KEY_PANEL, false)) startGiftRotation()
        if (prefs().getBoolean(KEY_PANEL, false) && prefs().getBoolean(KEY_TEXT, false)) showFloatingText()
        if (!prefs().getBoolean(KEY_PANEL, false)) removeFloatingText()
        if (!prefs().getBoolean(KEY_PANEL, false)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_STICKY
    }

    private fun prefs() = getSharedPreferences("livecraft", MODE_PRIVATE)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun overlayType() = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

    private fun createNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Controles flutuantes", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun showPanel() {
        if (panel != null) { refreshPanel(); return }
        val view = buildGiftPanel()
        val params = panelParams(view)
        try { windowManager.addView(view, params); panel = view } catch (_: Exception) {}
    }

    private fun panelParams(view: View): WindowManager.LayoutParams {
        val params = WindowManager.LayoutParams(
            dp(300), WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        val fractionX = prefs().getFloat(KEY_PANEL_X, 0.04f).coerceIn(0f, 1f)
        val fractionY = prefs().getFloat(KEY_PANEL_Y, 0.18f).coerceIn(0f, 1f)
        val metrics = resources.displayMetrics
        view.measure(
            View.MeasureSpec.makeMeasureSpec(dp(300), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.AT_MOST)
        )
        val panelHeight = view.measuredHeight
        params.x = ((metrics.widthPixels - dp(300)).coerceAtLeast(0) * fractionX).toInt()
        params.y = ((metrics.heightPixels - panelHeight).coerceAtLeast(0) * fractionY).toInt()
        return params
    }

    private fun buildGiftPanel(): View {
        val rules = GiftRuleStore.load(this)
        val showLikeGoal = prefs().getBoolean(KEY_LIKE_GOAL_ENABLED, true)
        val followEnabled = prefs().getBoolean(GameBridgeService.KEY_FOLLOW_ACTION_ENABLED, false)
        val followType = prefs().getString(GameBridgeService.KEY_FOLLOW_ACTION_TYPE, "SUMMON").orEmpty()
        val followValue = prefs().getString(GameBridgeService.KEY_FOLLOW_ACTION_VALUE, "zombie").orEmpty()
        val followAmount = prefs().getInt(GameBridgeService.KEY_FOLLOW_ACTION_AMOUNT, 1)
        val followRule = if (followEnabled) GiftRule("Seguidor", followType, followValue, followAmount, "👤") else null
        val displayRules = rules + listOfNotNull(followRule)
        val totalEntries = displayRules.size + if (showLikeGoal) 1 else 0
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(11))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xE6222938.toInt(), 0xE6101724.toInt())
            ).apply {
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), 0xAA6D91B8.toInt())
            }
        }

        val isLikeGoal = showLikeGoal && (displayRules.isEmpty() || panelGiftIndex.coerceAtMost(totalEntries - 1) == displayRules.size)
        val rule = if (!isLikeGoal && displayRules.isNotEmpty()) displayRules[panelGiftIndex.coerceAtMost(displayRules.lastIndex)] else null
        val isFollowerEntry = rule?.giftName == "Seguidor"
        val catalogEntry = if (isFollowerEntry) null else rule?.let { GiftRuleStore.giftCatalog(this).firstOrNull { entry -> entry.name.equals(it.giftName, true) } }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(panelText("VITRINE DE PRESENTES", 10f, 0xFF9FC5D9.toInt(), true),
            LinearLayout.LayoutParams(0, -2, 1f))
        val coinLabel = if (isLikeGoal) "META DE LIKES" else if (isFollowerEntry) "NOVO SEGUIDOR" else catalogEntry?.let { "🪙 ${it.coins} moedas" } ?: "PRESENTE"
        val coinChip = TextView(this).apply {
            text = coinLabel
            textSize = 8f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFD98A.toInt())
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                setColor(0x553D5368)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), 0x665F7890)
            }
        }
        header.addView(coinChip)
        outer.addView(header)

        val divider = View(this).apply { setBackgroundColor(0x556D91B8) }
        val dividerParams = LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(7); bottomMargin = dp(8)
        }
        outer.addView(divider, dividerParams)

        val columns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val giftColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val rewardColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        giftColumn.addView(panelText(if (isLikeGoal) "META" else if (isFollowerEntry) "SEGUIDOR" else "PRESENTE", 8f, 0xFF83B8B5.toInt(), true))
        rewardColumn.addView(panelText("RECOMPENSA", 8f, 0xFF83B8B5.toInt(), true))

        if (isLikeGoal) {
            val target = prefs().getInt(GameBridgeService.KEY_LIKE_GOAL_TARGET, GameBridgeService.DEFAULT_LIKE_GOAL_TARGET).coerceIn(1, 1_000_000)
            val actionType = prefs().getString(GameBridgeService.KEY_LIKE_GOAL_ACTION_TYPE, "COMMAND").orEmpty()
            val actionValue = prefs().getString(GameBridgeService.KEY_LIKE_GOAL_ACTION_VALUE, "spawn_zombie").orEmpty()
            val actionName = when (actionType) {
                "SUMMON" -> GiftRuleStore.mobs.firstOrNull { it.second == actionValue }?.first ?: actionValue
                "GIVE" -> GiftRuleStore.items.firstOrNull { it.second == actionValue }?.first ?: actionValue
                "EFFECT" -> GiftRuleStore.effects.firstOrNull { it.second == actionValue }?.first ?: actionValue
                "CUSTOM" -> "Comando personalizado"
                else -> GiftRuleStore.commands.firstOrNull { it.second == actionValue }?.first ?: actionValue
            }
            giftColumn.addView(panelText("❤️", 25f, Color.WHITE, true).apply { setPadding(0, dp(5), 0, dp(3)) })
            giftColumn.addView(panelText("$target likes", 10f, Color.WHITE, true))
            rewardColumn.addView(panelText("✨", 25f, Color.WHITE).apply { setPadding(0, dp(5), 0, dp(3)) })
            rewardColumn.addView(panelText(actionName, 10f, Color.WHITE, true))
        } else if (rule != null) {
            val imageUrl = if (isFollowerEntry) "" else rule.imageUrl.ifBlank { catalogEntry?.imageUrl.orEmpty() }
            if (imageUrl.isNotBlank()) {
                val image = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    tag = imageUrl
                }
                loadImage(imageUrl, image)
                giftColumn.addView(image)
            } else {
                giftColumn.addView(panelText(catalogEntry?.emoji ?: rule.icon, 25f, Color.WHITE).apply {
                    setPadding(0, dp(5), 0, dp(3))
                })
            }
            giftColumn.addView(panelText(if (isFollowerEntry) "Novo seguidor" else rule.giftName, 10f, Color.WHITE, true))
            val action = if (rule.actionType == "MULTI") "Várias ações" else actionName(rule)
            rewardColumn.addView(panelText("✨", 25f, Color.WHITE).apply { setPadding(0, dp(5), 0, dp(3)) })
            rewardColumn.addView(panelText(action, 10f, Color.WHITE, true))
            if (rule.amount > 1) rewardColumn.addView(panelText("×${rule.amount}", 9f, 0xFFB9C9D8.toInt()))
        } else {
            giftColumn.addView(panelText("🎁", 25f, Color.WHITE))
            giftColumn.addView(panelText("Sem presentes", 10f, Color.WHITE))
            rewardColumn.addView(panelText("✨", 25f, Color.WHITE))
            rewardColumn.addView(panelText("Configure uma ação", 10f, Color.WHITE))
        }

        columns.addView(giftColumn, LinearLayout.LayoutParams(0, -2, 1f))
        val arrow = TextView(this).apply {
            text = "➜"
            textSize = 20f
            setTextColor(0xFF69C5D1.toInt())
            gravity = Gravity.CENTER
        }
        columns.addView(arrow, LinearLayout.LayoutParams(dp(32), -1))
        columns.addView(rewardColumn, LinearLayout.LayoutParams(0, -2, 1f))
        outer.addView(columns)
        return outer
    }

    private fun showFloatingText() {
        val value = prefs().getString(KEY_TEXT_VALUE, "").orEmpty().trim()
        if (value.isBlank()) {
            removeFloatingText()
            return
        }
        val size = prefs().getInt(KEY_TEXT_SIZE, 24).coerceIn(12, 72)
        val existing = floatingText as? TextView
        val view = existing ?: TextView(this).apply {
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setShadowLayer(dp(3).toFloat(), 1f, 1f, Color.BLACK)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(0x99000000.toInt())
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.WHITE)
            }
        }
        view.text = value
        view.textSize = size.toFloat()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels, View.MeasureSpec.AT_MOST)
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val metrics = resources.displayMetrics
            val fx = prefs().getFloat(KEY_TEXT_X, .04f).coerceIn(0f, 1f)
            val fy = prefs().getFloat(KEY_TEXT_Y, .04f).coerceIn(0f, 1f)
            x = ((metrics.widthPixels - view.measuredWidth).coerceAtLeast(0) * fx).toInt()
            y = ((metrics.heightPixels - view.measuredHeight).coerceAtLeast(0) * fy).toInt()
        }
        try {
            if (existing != null && existing.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            } else {
                windowManager.addView(view, params)
            }
            floatingText = view
        } catch (_: Exception) {
            // Recover only if the old overlay is no longer attached; don't repeatedly tear it down.
            try {
                if (view.isAttachedToWindow) windowManager.removeView(view)
                windowManager.addView(view, params)
                floatingText = view
            } catch (_: Exception) {
                floatingText = if (view.isAttachedToWindow) view else null
            }
        }
    }

    private fun removeFloatingText() {
        floatingText?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        floatingText = null
    }

    private fun startGiftRotation() {
        panelHandler.removeCallbacks(rotateGift)
        if (prefs().getBoolean(KEY_PANEL, false)) panelHandler.postDelayed(rotateGift, 2000L)
    }

    private fun actionName(rule: GiftRule): String {
        val choices = when (rule.actionType) {
            "SUMMON" -> GiftRuleStore.mobs
            "GIVE" -> GiftRuleStore.items
            "EFFECT" -> GiftRuleStore.effects
            "COMMAND" -> GiftRuleStore.commands
            else -> emptyList()
        }
        val selected = choices.firstOrNull { it.second == rule.value }?.first
        if (!selected.isNullOrBlank()) return selected
        return when (rule.actionType) {
            "CLEAR" -> "🧹 Limpar inventário"
            "KILL" -> "☠️ Eliminar jogador"
            "HEAL" -> "💚 Curar jogador"
            "FEED" -> "🥩 Encher fome"
            "LIGHTNING" -> "⚡ Invocar raio"
            "SOUND" -> "🔊 Tocar som"
            "KIT_NETHERITE" -> "🛡️ Kit de netherita encantado"
            "END" -> "🌌 Teleportar para o End"
            else -> rule.value.ifBlank { GiftRuleStore.actionLabel(rule.actionType) }
        }
    }

    private fun panelText(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun loadImage(url: String, target: ImageView) {
        if (!url.startsWith("https://")) return
        Thread {
            val bitmap = try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 5000; connection.readTimeout = 5000
                connection.inputStream.use { BitmapFactory.decodeStream(it) }.also { connection.disconnect() }
            } catch (_: Exception) { null }
            if (bitmap != null) Handler(Looper.getMainLooper()).post { if (target.tag == url) target.setImageBitmap(bitmap) }
        }.start()
    }

    private fun refreshPanel() {
        if (panel == null) return
        val old = panel!!
        try { windowManager.removeView(old) } catch (_: Exception) {}
        panel = null
        val fresh = buildGiftPanel()
        val params = panelParams(fresh)
        try { windowManager.addView(fresh, params); panel = fresh } catch (_: Exception) {}
    }

    private fun removePanel() {
        panelHandler.removeCallbacks(rotateGift)
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panel = null
    }

    override fun onDestroy() {
        removePanel()
        removeFloatingText()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PANEL_ON = "com.livecraft.overlay.PANEL_ON"
        const val ACTION_PANEL_OFF = "com.livecraft.overlay.PANEL_OFF"
        const val ACTION_REFRESH = "com.livecraft.overlay.REFRESH"
        const val KEY_PANEL = "overlay_panel_enabled"
        const val KEY_LIKE_GOAL_ENABLED = "like_goal_enabled"
        const val KEY_PANEL_X = "overlay_panel_x"
        const val KEY_PANEL_Y = "overlay_panel_y"
        const val KEY_TEXT = "overlay_text_enabled"
        const val KEY_TEXT_VALUE = "overlay_text_value"
        const val KEY_TEXT_SIZE = "overlay_text_size"
        const val KEY_TEXT_X = "overlay_text_x"
        const val KEY_TEXT_Y = "overlay_text_y"
        const val CHANNEL = "livecraft_overlay"
        const val NOTIFICATION_ID = 42
    }
}

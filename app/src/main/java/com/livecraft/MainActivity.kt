package com.livecraft

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private lateinit var minecraftStatus: TextView
    private lateinit var tiktokStatus: TextView
    private lateinit var generalStatus: TextView
    private lateinit var log: TextView
    private lateinit var tiktokUsername: EditText
    private lateinit var mobModeButton: Button
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != GameBridgeService.ACTION_UPDATE) return
            setConnectionState(
                minecraftStatus,
                intent.getBooleanExtra(GameBridgeService.EXTRA_MINECRAFT_CONNECTED, false),
                "Minecraft"
            )
            setConnectionState(
                tiktokStatus,
                intent.getBooleanExtra(GameBridgeService.EXTRA_TIKTOK_CONNECTED, false),
                "TikTok LIVE"
            )
            generalStatus.text = intent.getStringExtra(GameBridgeService.EXTRA_STATUS) ?: "Aguardando..."
            val line = intent.getStringExtra(GameBridgeService.EXTRA_LOG)
            if (!line.isNullOrBlank()) {
                val previous = log.text.toString().lineSequence().take(11).joinToString("\n")
                log.text = "$line\n$previous"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 28)
            setBackgroundColor(Color.BLACK)
        }

        root.addView(label("LIVECRAFT", 28f, Color.WHITE, true))
        root.addView(label("Conecte sua live ao Minecraft Bedrock", 14f, 0xFFCCCCCC.toInt()))
        root.addView(space(20))

        root.addView(sectionTitle("STATUS DAS CONEXÕES"))
        minecraftStatus = connectionRow("Minecraft")
        tiktokStatus = connectionRow("TikTok LIVE")
        root.addView(minecraftStatus)
        root.addView(tiktokStatus)
        root.addView(label("Branco = conectado   •   Cinza = desconectado", 12f, 0xFFAAAAAA.toInt()))
        root.addView(space(14))

        root.addView(sectionTitle("SUA CONTA DO TIKTOK"))
        tiktokUsername = EditText(this).apply {
            hint = "Digite seu usuário, sem @"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF888888.toInt())
            setText(getSharedPreferences("livecraft", MODE_PRIVATE).getString("tiktok_username", "") ?: "")
            background = roundedOutline(16, 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
            setPadding(16, 12, 16, 12)
        }
        root.addView(tiktokUsername)
        root.addView(space(12))

        root.addView(sectionTitle("CONTROLES"))
        root.addView(makeButton("CONFIGURAR PAINEL DE PRESENTES") {
            startActivity(Intent(this, PanelPositionActivity::class.java))
        })
        root.addView(makeButton("PERSONALIZAR PRESENTES") {
            startActivity(Intent(this, GiftRulesActivity::class.java))
        })
        root.addView(makeButton("CONFIGURAR AÇÃO DE SEGUIDOR") {
            configureFollowerAction()
        })
        root.addView(makeButton("CONFIGURAR META DE LIKES ❤️") {
            startActivity(Intent(this, LikeGoalActivity::class.java))
        })

        mobModeButton = makeButton(
            if (getSharedPreferences("livecraft", MODE_PRIVATE).getBoolean(GameBridgeService.KEY_MOB_MODE_ENABLED, false))
                "DESATIVAR MODO MOBS" else "ATIVAR MODO MOBS"
        ) {
            val prefs = getSharedPreferences("livecraft", MODE_PRIVATE)
            val enabled = !prefs.getBoolean(GameBridgeService.KEY_MOB_MODE_ENABLED, false)
            prefs.edit().putBoolean(GameBridgeService.KEY_MOB_MODE_ENABLED, enabled).apply()
            mobModeButton.text = if (enabled) "DESATIVAR MODO MOBS" else "ATIVAR MODO MOBS"
            generalStatus.text = if (enabled)
                "Modo Mobs ativado. O último mob comentado será invocado após o delay configurado."
            else "Modo Mobs desativado."
        }
        root.addView(mobModeButton)
        root.addView(label("Delay do Modo Mobs (segundos)", 14f, Color.WHITE))
        val mobDelayInput = EditText(this).apply {
            hint = "1 a 60 segundos"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF888888.toInt())
            setText(getSharedPreferences("livecraft", MODE_PRIVATE)
                .getInt(GameBridgeService.KEY_MOB_DELAY_SECONDS, GameBridgeService.DEFAULT_MOB_DELAY_SECONDS).toString())
            background = roundedOutline(16, Color.BLACK, Color.WHITE)
            setPadding(16, 12, 16, 12)
        }
        root.addView(mobDelayInput)
        root.addView(makeButton("SALVAR DELAY") {
            val seconds = mobDelayInput.text.toString().toIntOrNull()
            if (seconds == null || seconds !in 1..60) {
                generalStatus.text = "Delay inválido. Escolha entre 1 e 60 segundos."
            } else {
                getSharedPreferences("livecraft", MODE_PRIVATE).edit()
                    .putInt(GameBridgeService.KEY_MOB_DELAY_SECONDS, seconds).apply()
                generalStatus.text = "Delay do Modo Mobs salvo: $seconds segundos."
            }
        })
        root.addView(makeButton("SALVAR USUÁRIO") {
            val username = tiktokUsername.text.toString().trim().removePrefix("@").trim()
            if (username.isBlank()) {
                generalStatus.text = "Digite seu usuário do TikTok antes de salvar."
            } else {
                getSharedPreferences("livecraft", MODE_PRIVATE).edit().putString("tiktok_username", username).apply()
                generalStatus.text = "Usuário configurado: @$username. Agora você pode conectar à LIVE."
            }
        })
        root.addView(makeButton("CONECTAR À LIVE") {
            requestNotificationPermissionIfNeeded()
            val username = tiktokUsername.text.toString().trim().removePrefix("@").trim()
            if (username.isBlank()) {
                generalStatus.text = "Digite seu usuário do TikTok antes de conectar."
            } else {
                getSharedPreferences("livecraft", MODE_PRIVATE).edit().putString("tiktok_username", username).apply()
                val i = Intent(this, GameBridgeService::class.java).setAction(GameBridgeService.ACTION_START_TIKTOK)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
                generalStatus.text = "Procurando a LIVE de @$username..."
            }
        })
        root.addView(makeButton("CONECTAR AO MINECRAFT") {
            requestNotificationPermissionIfNeeded()
            val i = Intent(this, GameBridgeService::class.java).setAction(GameBridgeService.ACTION_START_MINECRAFT)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            generalStatus.text = "Iniciando servidor local do Minecraft..."
        })
        root.addView(makeButton("DESCONECTAR DA LIVE") {
            startService(Intent(this, GameBridgeService::class.java).setAction(GameBridgeService.ACTION_STOP_TIKTOK))
            generalStatus.text = "Encerrando conexão com o TikTok..."
        })
        root.addView(makeButton("DESCONECTAR DO MINECRAFT") {
            startService(Intent(this, GameBridgeService::class.java).setAction(GameBridgeService.ACTION_STOP_MINECRAFT))
            generalStatus.text = "Encerrando conexão com o Minecraft..."
        })
        root.addView(makeButton("PARAR TUDO") {
            startService(Intent(this, GameBridgeService::class.java).setAction(GameBridgeService.ACTION_STOP))
            generalStatus.text = "Desligando todas as conexões..."
        })
        root.addView(space(16))

        root.addView(sectionTitle("COMO CONECTAR O MINECRAFT"))
        root.addView(label(
            "1. Abra seu mundo com cheats ativados.\\n2. Nas configurações, desative “Conectar somente a WebSockets confiáveis”.\\n3. Abra o chat e digite:\\n/connect 127.0.0.1:8765\\n4. Volte aqui e confira se Minecraft ficou conectado.",
            14f, 0xFFDDDDDD.toInt()
        ))
        root.addView(space(14))

        root.addView(sectionTitle("MENSAGEM DO LIVECRAFT"))
        val lastCheckpoint = getSharedPreferences("livecraft", MODE_PRIVATE)
            .getString("native_checkpoint", null)
        generalStatus = label(
            lastCheckpoint?.let { "Última etapa registrada: $it" } ?: "Aguardando você iniciar.",
            14f, Color.WHITE
        ).apply {
            background = roundedOutline(16, 0xFF000000.toInt(), 0xFF555555.toInt())
            setPadding(16, 14, 16, 14)
        }
        root.addView(generalStatus)
        root.addView(space(14))

        root.addView(sectionTitle("ÚLTIMOS EVENTOS"))
        log = label("Nenhum evento recebido ainda.", 12f, 0xFFBBBBBB.toInt()).apply {
            background = roundedOutline(16, 0xFF000000.toInt(), 0xFF555555.toInt())
            setPadding(16, 14, 16, 14)
        }
        root.addView(log)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(root)
        })
    }

    private fun configureFollowerAction() {
        val prefs = getSharedPreferences("livecraft", MODE_PRIVATE)
        val types = GiftRuleStore.ACTION_TYPES.filterNot { it == "SOUND" || it == "MULTI" }
        fun options(type: String): List<Pair<String, String>> = when (type) {
            "SUMMON" -> GiftRuleStore.mobs
            "GIVE" -> GiftRuleStore.items
            "EFFECT" -> GiftRuleStore.effects
            "COMMAND" -> GiftRuleStore.commands
            else -> emptyList()
        }
        fun label(type: String): String = when (type) {
            "SUMMON" -> "Invocar mob"
            "GIVE" -> "Dar item"
            "EFFECT" -> "Aplicar efeito"
            "COMMAND" -> "Comando pronto"
            "END" -> "Teleportar para o End"
            "CLEAR" -> "Limpar inventário"
            "KILL" -> "Eliminar jogador"
            "HEAL" -> "Curar jogador"
            "FEED" -> "Encher fome"
            "LIGHTNING" -> "Invocar raio"
            "KIT_NETHERITE" -> "Kit de netherita"
            else -> type
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 16, 20, 12)
            setBackgroundColor(Color.BLACK)
        }
        val enabled = CheckBox(this).apply {
            text = "Ativar ação quando alguém seguir"
            textSize = 15f
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            isChecked = prefs.getBoolean(GameBridgeService.KEY_FOLLOW_ACTION_ENABLED, false)
            setPadding(12, 12, 12, 12)
            background = roundedOutline(12, 0xFF171717.toInt(), 0xFFFFFFFF.toInt())
        }
        val action = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, types.map { label(it) })
            setSelection(types.indexOf(prefs.getString(GameBridgeService.KEY_FOLLOW_ACTION_TYPE, "SUMMON")).coerceAtLeast(0))
            background = roundedOutline(12, 0xFF171717.toInt(), 0xFFFFFFFF.toInt())
            minimumHeight = (52 * resources.displayMetrics.density).toInt()
            setPadding(12, 8, 12, 8)
            setPopupBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF202020.toInt()))
        }
        val choice = Spinner(this).apply {
            background = roundedOutline(12, 0xFF171717.toInt(), 0xFFFFFFFF.toInt())
            minimumHeight = (52 * resources.displayMetrics.density).toInt()
            setPadding(12, 8, 12, 8)
            setPopupBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF202020.toInt()))
        }
        val amount = EditText(this).apply {
            hint = "Quantidade / nível"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(0xFFAAAAAA.toInt())
            background = roundedOutline(12, 0xFF171717.toInt(), 0xFFFFFFFF.toInt())
            minimumHeight = (52 * resources.displayMetrics.density).toInt()
            setPadding(14, 10, 14, 10)
            setText(prefs.getInt(GameBridgeService.KEY_FOLLOW_ACTION_AMOUNT, 1).toString())
        }
        fun refresh(selected: String?) {
            val type = types[action.selectedItemPosition]
            val opts = options(type)
            choice.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opts.map { it.first })
            choice.setSelection(opts.indexOfFirst { it.second == selected }.coerceAtLeast(0))
            choice.visibility = if (opts.isEmpty()) View.GONE else View.VISIBLE
            amount.visibility = if (type in listOf("SUMMON", "GIVE", "EFFECT")) View.VISIBLE else View.GONE
        }
        action.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val oldType = prefs.getString(GameBridgeService.KEY_FOLLOW_ACTION_TYPE, "SUMMON")
                val oldValue = prefs.getString(GameBridgeService.KEY_FOLLOW_ACTION_VALUE, "zombie")
                refresh(if (oldType == types[position]) oldValue else null)
            }
        }
        form.addView(enabled)
        form.addView(space(16))
        form.addView(label("1. TIPO DE AÇÃO", 13f, 0xFFDDDDDD.toInt(), true))
        form.addView(space(6))
        form.addView(action)
        form.addView(space(16))
        form.addView(label("2. ESCOLHA O ALVO / ITEM", 13f, 0xFFDDDDDD.toInt(), true))
        form.addView(space(6))
        form.addView(choice)
        form.addView(space(12))
        form.addView(amount)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Ação de seguidor")
            .setView(form)
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("SALVAR") { _, _ ->
                val type = types[action.selectedItemPosition]
                val value = options(type).getOrNull(choice.selectedItemPosition)?.second.orEmpty()
                if (type in listOf("SUMMON", "GIVE", "EFFECT", "COMMAND") && value.isBlank()) {
                    generalStatus.text = "Escolha uma ação para os novos seguidores."
                    return@setPositiveButton
                }
                prefs.edit()
                    .putBoolean(GameBridgeService.KEY_FOLLOW_ACTION_ENABLED, enabled.isChecked)
                    .putString(GameBridgeService.KEY_FOLLOW_ACTION_TYPE, type)
                    .putString(GameBridgeService.KEY_FOLLOW_ACTION_VALUE, value)
                    .putInt(GameBridgeService.KEY_FOLLOW_ACTION_AMOUNT, amount.text.toString().toIntOrNull()?.coerceIn(1, 256) ?: 1)
                    .apply()
                generalStatus.text = if (enabled.isChecked) "Ação de seguidor ativada." else "Ação de seguidor desativada."
            }
            .create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(roundedOutline(18, Color.BLACK, 0xFFFFFFFF.toInt()))
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.WHITE)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(0xFFCCCCCC.toInt())
        }
        dialog.show()
    }

    private fun startOverlayService(action: String) {
        val intent = Intent(this, FloatingOverlayService::class.java).setAction(action)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun roundedOutline(radiusDp: Int, fill: Int, stroke: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radiusDp * resources.displayMetrics.density
            setStroke((1 * resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
        }

    private fun connectionRow(name: String): TextView = TextView(this).apply {
        text = "✕  $name: DESCONECTADO"
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(0xFFAAAAAA.toInt())
        background = roundedOutline(16, Color.BLACK, Color.WHITE)
        setPadding(16, 16, 16, 16)
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = 10
        layoutParams = params
    }

    private fun setConnectionState(view: TextView, connected: Boolean, name: String) {
        view.text = if (connected) "✓  $name: CONECTADO" else "✕  $name: DESCONECTADO"
        view.setTextColor(if (connected) Color.WHITE else 0xFFAAAAAA.toInt())
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = textValue
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 4, 0, 4)
        }

    private fun sectionTitle(value: String): TextView = label(value, 13f, Color.WHITE, true).apply {
        setPadding(0, 10, 0, 8)
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, height)
    }

    private fun makeButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedOutline(24, Color.BLACK, Color.WHITE)
            setPadding(16, 12, 16, 12)
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            params.bottomMargin = 10
            layoutParams = params
            setOnClickListener { action() }
        }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(GameBridgeService.ACTION_UPDATE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(receiver, filter)
        receiverRegistered = true
        GameBridgeService.publishCurrentState(this)
    }

    override fun onStop() {
        if (receiverRegistered) unregisterReceiver(receiver)
        receiverRegistered = false
        super.onStop()
    }
}

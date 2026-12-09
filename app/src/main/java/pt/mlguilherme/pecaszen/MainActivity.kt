package pt.mlguilherme.pecaszen

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity(), GameView.Listener {

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val THEME = android.R.style.Theme_Material_Light_Dialog_Alert
        private const val CONTINUE_PRICE = 60
        private const val PACK_PRICE = 400
        private val GREEN = Color.rgb(67, 160, 71)
        private val BLUE = Color.rgb(30, 136, 229)
        private val ORANGE = Color.rgb(251, 140, 0)
        private val PURPLE = Color.rgb(142, 36, 170)
        private val TEAL = Color.rgb(0, 137, 123)
        private val PINK = Color.rgb(216, 27, 96)
        private val GREY = Color.rgb(97, 97, 97)
        private val DARK = Color.argb(110, 0, 0, 0)
    }

    private lateinit var prog: Progress
    private var inMenu = true
    private var gameView: GameView? = null
    private var coinsLabel: TextView? = null
    private val boosterButtons = HashMap<Booster, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prog = Progress(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showMenu()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (inMenu) super.onBackPressed() else showMenu()
    }

    // ---------- UI helpers ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun label(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (color == Color.WHITE) setShadowLayer(4f, 0f, 2f, Color.argb(130, 0, 0, 0))
    }

    private fun button(t: String, color: Int, size: Float = 18f, onClick: () -> Unit) = Button(this).apply {
        text = t
        textSize = size
        isAllCaps = false
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(color)
        stateListAnimator = null
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setOnClickListener { onClick() }
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(20), dp(24), dp(20), dp(24))
    }

    private fun LinearLayout.addFull(v: View, top: Int = 12) =
        addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) })

    private fun setScreen(content: View, dest: Destination, menu: Boolean) {
        inMenu = menu
        gameView = null
        setContentView(ScrollView(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(dest.top, dest.bottom))
            isFillViewport = true
            addView(content)
        })
    }

    private fun alert(title: String, msg: String, onOk: () -> Unit = {}) {
        AlertDialog.Builder(this, THEME)
            .setTitle(title)
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ -> onOk() }
            .show()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ---------- Menu ----------

    private fun showMenu() {
        checkTournamentRollover()
        val level = prog.level
        val dest = Destinations.forLevel(level)
        val col = column()
        col.addFull(label(dest.emoji, 64f), 16)
        col.addFull(label("Peças Zen", 40f, bold = true), 0)
        col.addFull(label("📍 ${dest.name}", 20f), 6)
        col.addFull(label("⭐ ${prog.stars}     🪙 ${prog.coins}", 20f, bold = true), 8)
        col.addFull(button("▶  Jogar nível $level", GREEN, 24f) { showGame() }, 28)
        if (prog.lastDaily != Tournament.today()) {
            col.addFull(button("🎁  Prémio diário", PINK) { claimDaily() })
        }
        col.addFull(button("🗺  Viagem pelo mundo", BLUE) { showMap() })
        col.addFull(button("🏆  Torneio semanal", ORANGE) { showTournament() })
        col.addFull(button("🛒  Loja de boosters", PURPLE) { showShop() })
        col.addFull(button("❓  Como jogar", TEAL) { showHelp() })
        col.addFull(button(if (prog.vibrate) "📳  Vibração: ligada" else "📴  Vibração: desligada", GREY) {
            prog.vibrate = !prog.vibrate
            showMenu()
        })
        setScreen(col, dest, true)
    }

    private fun claimDaily() {
        if (prog.lastDaily == Tournament.today()) return
        prog.lastDaily = Tournament.today()
        val b = Booster.values().random()
        prog.coins += 50
        prog.setBoosters(b, prog.boosters(b) + 1)
        alert("🎁 Prémio diário", "+50 🪙 e +1 ${b.emoji} ${b.title}!\nVolta amanhã para mais.") { showMenu() }
    }

    private fun showHelp() {
        alert(
            "Como jogar",
            "• Toca nas peças para as mover para a barra em baixo.\n" +
                "• Junta 3 peças iguais na barra e elas desaparecem.\n" +
                "• Só podes tocar em peças que não estejam tapadas (as escuras estão tapadas).\n" +
                "• Se a barra encher (7 peças), perdes.\n" +
                "• Limpa o tabuleiro todo para ganhar!\n\n" +
                "Boosters:\n↶ Desfazer – devolve a última peça ao tabuleiro.\n" +
                "💡 Dica – mostra peças que podes juntar.\n" +
                "🔀 Baralhar – mistura as peças do tabuleiro.\n\n" +
                "Menos boosters = mais estrelas ⭐ e pontos de torneio.\n" +
                "A cada 10 níveis há um nível difícil 🔥 com o dobro das moedas."
        )
    }

    // ---------- Game ----------

    private fun showGame() {
        val level = prog.level
        val dest = Destinations.forLevel(level)
        val board = LevelGenerator.generate(level)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(dest.top, dest.bottom))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(2))
        }
        bar.addView(button("✕", DARK, 18f) { showMenu() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        bar.addView(label("Nível $level", 24f, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        val coins = label("🪙 ${prog.coins}", 18f, bold = true)
        coinsLabel = coins
        bar.addView(coins, LinearLayout.LayoutParams(WRAP, WRAP))
        root.addView(bar, MATCH, WRAP)
        val sub = "${dest.emoji} ${dest.name}" + if (board.hard) "  •  🔥 Nível difícil" else ""
        root.addView(label(sub, 15f), MATCH, WRAP)

        val gv = GameView(this).apply {
            vibrate = prog.vibrate
            listener = this@MainActivity
        }
        root.addView(gv, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val boosters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(2), dp(8), dp(14))
        }
        boosterButtons.clear()
        for (b in Booster.values()) {
            val btn = button("", DARK, 14f) { useBooster(b) }
            boosterButtons[b] = btn
            boosters.addView(btn, LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }
        root.addView(boosters, MATCH, WRAP)

        setContentView(root)
        inMenu = false
        gameView = gv
        refreshHud()
        gv.start(board)
    }

    private fun refreshHud() {
        coinsLabel?.text = "🪙 ${prog.coins}"
        for ((b, btn) in boosterButtons) {
            val n = prog.boosters(b)
            btn.text = "${b.emoji} ${b.title}\n" + if (n > 0) "x$n" else "+ ${b.price} 🪙"
        }
    }

    private fun buy(b: Booster): Boolean {
        if (prog.coins < b.price) {
            toast("Moedas insuficientes")
            return false
        }
        prog.coins -= b.price
        prog.setBoosters(b, prog.boosters(b) + 1)
        return true
    }

    private fun useBooster(b: Booster) {
        val gv = gameView ?: return
        if (gv.locked) return
        val n = prog.boosters(b)
        if (n <= 0) {
            AlertDialog.Builder(this, THEME)
                .setTitle("${b.emoji} ${b.title}")
                .setMessage("Já não tens ${b.title}. Comprar 1 por ${b.price} 🪙?\n(Tens ${prog.coins} 🪙)")
                .setPositiveButton("Comprar") { _, _ -> if (buy(b)) refreshHud() }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        val ok = when (b) {
            Booster.UNDO -> gv.undo()
            Booster.HINT -> gv.hint()
            Booster.SHUFFLE -> gv.shuffle()
        }
        if (ok) {
            prog.setBoosters(b, n - 1)
            gv.boostersUsed++
            refreshHud()
        } else {
            toast("Agora não dá para usar ${b.title}")
        }
    }

    override fun onWin() {
        val gv = gameView ?: return
        val level = prog.level
        val hard = LevelGenerator.params(level).hard
        val stars = when (gv.boostersUsed) {
            0 -> 3
            1, 2 -> 2
            else -> 1
        }
        var coins = minOf(10 + level / 20, 40) + stars * 2
        if (hard) coins *= 2
        val points = 10 + stars * 5 + if (hard) 20 else 0
        prog.coins += coins
        prog.stars += stars
        prog.tPoints += points
        val last = level >= LevelGenerator.MAX_LEVEL
        if (!last) prog.level = level + 1
        refreshHud()

        val msg = StringBuilder("${"⭐".repeat(stars)}\n\n+$coins 🪙     +$points pontos de torneio")
        if (last) {
            msg.append("\n\n🎉 Completaste todos os ${LevelGenerator.MAX_LEVEL} níveis! És um mestre Zen!")
        } else if (Destinations.index(level + 1) != Destinations.index(level)) {
            val d = Destinations.forLevel(level + 1)
            msg.append("\n\n✈ Novo destino desbloqueado: ${d.emoji} ${d.name}!")
        }
        val builder = AlertDialog.Builder(this, THEME)
            .setTitle("Nível $level concluído!")
            .setMessage(msg)
            .setCancelable(false)
            .setNegativeButton("Menu") { _, _ -> showMenu() }
        if (!last) builder.setPositiveButton("Seguinte ▶") { _, _ -> showGame() }
        builder.show()
    }

    override fun onLose() {
        val gv = gameView ?: return
        val builder = AlertDialog.Builder(this, THEME)
            .setTitle("Barra cheia! 😢")
            .setMessage("Não há espaço para mais peças.\n\nPor $CONTINUE_PRICE 🪙 podes continuar: as últimas 3 peças voltam ao tabuleiro.\n(Tens ${prog.coins} 🪙)")
            .setCancelable(false)
            .setNeutralButton("Repetir") { _, _ -> showGame() }
            .setNegativeButton("Menu") { _, _ -> showMenu() }
        if (prog.coins >= CONTINUE_PRICE) {
            builder.setPositiveButton("Continuar") { _, _ ->
                prog.coins -= CONTINUE_PRICE
                gv.continueAfterLose()
                refreshHud()
            }
        }
        builder.show()
    }

    // ---------- Map ----------

    private fun showMap() {
        val level = prog.level
        val round = Destinations.round(level)
        val col = column()
        col.addFull(label("🗺 Viagem pelo mundo", 30f, bold = true), 0)
        col.addFull(label("Volta ao mundo ${round + 1} de ${Destinations.ROUNDS}", 18f), 4)
        Destinations.ALL.forEachIndexed { i, d ->
            val first = round * Destinations.PER_ROUND + i * Destinations.LEVELS_PER + 1
            val lastLevel = first + Destinations.LEVELS_PER - 1
            val status = when {
                level > lastLevel -> "✅"
                level >= first -> "📍"
                else -> "🔒"
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(d.top, d.bottom)).apply {
                    cornerRadius = dp(16).toFloat()
                }
                setPadding(dp(14), dp(10), dp(14), dp(10))
                alpha = if (status == "🔒") 0.55f else 1f
            }
            row.addView(label(d.emoji, 30f), LinearLayout.LayoutParams(dp(56), WRAP))
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(label(d.name, 18f, bold = true).apply { gravity = Gravity.START })
            info.addView(label("Níveis $first–$lastLevel", 14f).apply { gravity = Gravity.START })
            row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(label(status, 24f))
            if (status == "📍") row.setOnClickListener { showGame() }
            col.addFull(row, 10)
        }
        col.addFull(button("⬅  Voltar", GREY) { showMenu() }, 20)
        setScreen(col, Destinations.forLevel(level), false)
    }

    // ---------- Tournament ----------

    private fun checkTournamentRollover() {
        val week = Tournament.week()
        if (prog.tWeek == week) return
        val old = prog.tWeek
        val pts = prog.tPoints
        prog.tWeek = week
        prog.tPoints = 0
        if (old > 0 && pts > 0) {
            val rank = Tournament.standings(old, 1.0, pts).indexOfFirst { it.first == Tournament.PLAYER } + 1
            val reward = Tournament.reward(rank)
            prog.coins += reward
            alert("🏆 Torneio terminado", "Ficaste em ${rank}º lugar com $pts pontos!\nPrémio: +$reward 🪙") { showMenu() }
        }
    }

    private fun showTournament() {
        checkTournamentRollover()
        val list = Tournament.standings(Tournament.week(), Tournament.progress(), prog.tPoints)
        val rank = list.indexOfFirst { it.first == Tournament.PLAYER } + 1
        val left = Tournament.msLeft()
        val col = column()
        col.addFull(label("🏆 Torneio semanal", 30f, bold = true), 0)
        col.addFull(label("Termina em ${left / 86_400_000L}d ${(left / 3_600_000L) % 24}h", 16f), 4)
        col.addFull(label("A tua posição: ${rank}º  •  ${prog.tPoints} pts", 20f, bold = true), 10)
        col.addFull(label("Completa níveis para ganhar pontos.\nPrémios: 1º 500🪙 • 2º–3º 250🪙 • até 10º 100🪙 • restantes 25🪙", 14f), 6)
        list.forEachIndexed { i, (name, pts) ->
            val medal = when (i) {
                0 -> "🥇"
                1 -> "🥈"
                2 -> "🥉"
                else -> "${i + 1}."
            }
            val me = name == Tournament.PLAYER
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(if (me) Color.argb(200, 255, 193, 7) else Color.argb(70, 0, 0, 0), 12)
                setPadding(dp(14), dp(8), dp(14), dp(8))
            }
            row.addView(label(medal, 18f, bold = true), LinearLayout.LayoutParams(dp(48), WRAP))
            row.addView(label(name, 18f, bold = me).apply { gravity = Gravity.START }, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(label("$pts", 18f, bold = true))
            col.addFull(row, 6)
        }
        col.addFull(button("▶  Jogar nível ${prog.level}", GREEN) { showGame() }, 20)
        col.addFull(button("⬅  Voltar", GREY) { showMenu() })
        setScreen(col, Destinations.forLevel(prog.level), false)
    }

    // ---------- Shop ----------

    private fun showShop() {
        val col = column()
        col.addFull(label("🛒 Loja de boosters", 30f, bold = true), 0)
        col.addFull(label("🪙 ${prog.coins}", 24f, bold = true), 8)
        col.addFull(label("Ganha moedas completando níveis, no prémio diário e no torneio.", 14f), 4)
        val desc = mapOf(
            Booster.UNDO to "Devolve a última peça ao tabuleiro",
            Booster.HINT to "Mostra peças que podes juntar",
            Booster.SHUFFLE to "Mistura as peças do tabuleiro"
        )
        for (b in Booster.values()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Color.argb(80, 0, 0, 0))
                setPadding(dp(14), dp(10), dp(10), dp(10))
            }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(label("${b.emoji} ${b.title}  (tens ${prog.boosters(b)})", 18f, bold = true).apply { gravity = Gravity.START })
            info.addView(label(desc.getValue(b), 13f).apply { gravity = Gravity.START })
            row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(button("${b.price} 🪙", GREEN, 16f) { if (buy(b)) showShop() })
            col.addFull(row, 12)
        }
        col.addFull(button("🎁  Pacote: 3 de cada — $PACK_PRICE 🪙", PURPLE) {
            if (prog.coins < PACK_PRICE) {
                toast("Moedas insuficientes")
            } else {
                prog.coins -= PACK_PRICE
                for (b in Booster.values()) prog.setBoosters(b, prog.boosters(b) + 3)
                showShop()
            }
        }, 20)
        col.addFull(button("⬅  Voltar", GREY) { showMenu() })
        setScreen(col, Destinations.forLevel(prog.level), false)
    }
}

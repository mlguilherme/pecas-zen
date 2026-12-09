package pt.mlguilherme.pecaszen

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity(), GameView.Listener {

    private enum class Screen { TITLE, MAP, GAME }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val CONTINUE_PRICE = 60
        private const val PACK_PRICE = 400
        private val GREEN = intArrayOf(Color.rgb(120, 230, 150), Color.rgb(30, 150, 90))
        private val TEAL = intArrayOf(Color.rgb(110, 220, 200), Color.rgb(15, 125, 110))
        private val ORANGE = intArrayOf(Color.rgb(255, 205, 70), Color.rgb(240, 120, 0))
        private val BLUE = intArrayOf(Color.rgb(110, 190, 255), Color.rgb(30, 100, 210))
        private val PURPLE = intArrayOf(Color.rgb(190, 140, 255), Color.rgb(105, 55, 190))
        private val PINK = intArrayOf(Color.rgb(255, 140, 190), Color.rgb(215, 40, 120))
        private val GREY = intArrayOf(Color.rgb(200, 195, 185), Color.rgb(125, 118, 108))
        private val TEXT_DARK = Color.rgb(80, 50, 20)
    }

    private lateinit var prog: Progress
    private lateinit var sound: Sound
    private lateinit var root: FrameLayout
    private var screen = Screen.TITLE
    private var game: GameView? = null
    private var level = 1
    private var popup: View? = null
    private var popupCancel: (() -> Unit)? = null
    private var coinsView: TextView? = null
    private var starsView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prog = Progress(this)
        sound = Sound(this, prog)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = FrameLayout(this)
        setContentView(root)
        showTitle()
        checkTournamentRollover()
    }

    override fun onResume() {
        super.onResume()
        immersive()
        sound.startMusic()
    }

    override fun onPause() {
        super.onPause()
        sound.stopMusic()
        if (screen == Screen.GAME && popup == null) onPauseTap()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    @Suppress("DEPRECATION")
    private fun immersive() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val cancel = popupCancel
        when {
            popup != null -> cancel?.invoke()
            screen == Screen.GAME -> onPauseTap()
            screen == Screen.MAP -> showTitle()
            else -> super.onBackPressed()
        }
    }

    // ---------------- UI helpers ----------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = true) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (color == Color.WHITE) setShadowLayer(6f, 0f, 3f, Color.argb(150, 10, 60, 50))
    }

    private fun gradient(colors: IntArray, radius: Int, stroke: Int = Color.WHITE) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(3), stroke)
        }

    private fun button(s: String, colors: IntArray, size: Float = 20f, onClick: () -> Unit) = text(s, size).apply {
        background = gradient(colors, 26)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        isClickable = true
        setOnClickListener {
            sound.play(Sfx.CLICK)
            animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).withEndAction {
                animate().scaleX(1f).scaleY(1f).setDuration(90).start()
            }.start()
            onClick()
        }
    }

    private fun LinearLayout.add(v: View, top: Int = 10, width: Int = MATCH) =
        addView(v, LinearLayout.LayoutParams(width, WRAP).apply { topMargin = dp(top) })

    private fun tileIcon(type: Int, size: Int) = ImageView(this).apply {
        setImageBitmap(Art.tile(type, dp(size)))
    }

    private fun showPopup(title: String, cancel: (() -> Unit)?, build: (LinearLayout) -> Unit) {
        closePopup()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(160, 5, 30, 30))
            isClickable = true
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = gradient(intArrayOf(Color.rgb(255, 251, 240), Color.rgb(240, 224, 190)), 28, Color.rgb(160, 115, 60))
            setPadding(dp(20), dp(14), dp(20), dp(20))
            isClickable = true
        }
        val ribbon = text(title, 26f).apply {
            background = gradient(TEAL, 20)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        panel.add(ribbon, 0)
        build(panel)
        val width = minOf(resources.displayMetrics.widthPixels * 88 / 100, dp(400))
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(panel)
        }
        overlay.addView(scroll, FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER))
        if (cancel != null) overlay.setOnClickListener { cancel() }
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        panel.scaleX = 0.6f
        panel.scaleY = 0.6f
        panel.alpha = 0f
        panel.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280).setInterpolator(OvershootInterpolator(1.6f)).start()
        popup = overlay
        popupCancel = cancel
    }

    private fun closePopup() {
        popup?.let { root.removeView(it) }
        popup = null
        popupCancel = null
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun refreshTop() {
        coinsView?.text = "🪙 ${prog.coins}"
        starsView?.text = "⭐ ${prog.stars}"
    }

    private fun starsRow(n: Int, size: Float) = text("★".repeat(n) + "☆".repeat(3 - n), size, Color.rgb(255, 180, 0))

    // ---------------- ecrãs ----------------

    private fun showTitle() {
        closePopup()
        screen = Screen.TITLE
        game = null
        root.removeAllViews()
        root.addView(TitleView(this), FrameLayout.LayoutParams(MATCH, MATCH))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(40), 0, dp(40), dp(50))
        }
        col.add(button("▶  Jogar", GREEN, 30f) { showMap() }, 0)
        if (prog.lastDaily != Tournament.today()) col.add(button("🎁  Prémio diário", PINK) { claimDaily() }, 14)
        col.add(button("🏆  Torneio semanal", ORANGE) { showTournament() }, 14)
        col.add(button("⚙  Definições", PURPLE) { showSettings() }, 14)
        root.addView(col, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
    }

    private fun showMap() {
        closePopup()
        screen = Screen.MAP
        game = null
        root.removeAllViews()
        val map = MapView(this, prog)
        map.onLevel = { n -> showLevelIntro(n) }
        root.addView(map, FrameLayout.LayoutParams(MATCH, MATCH))
        map.focus(prog.level)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(6))
        }
        fun chip() = text("", 16f).apply {
            background = gradient(intArrayOf(Color.argb(210, 30, 120, 105), Color.argb(210, 10, 70, 60)), 18)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        val stars = chip()
        val coins = chip()
        starsView = stars
        coinsView = coins
        top.addView(stars)
        top.addView(coins, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) })
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        fun round(s: String, colors: IntArray, onClick: () -> Unit) = button(s, colors, 20f, onClick).apply {
            setPadding(0, 0, 0, 0)
        }
        val daily = prog.lastDaily != Tournament.today()
        val giftBtn = round("🎁", if (daily) PINK else GREY) { claimDaily() }
        top.addView(giftBtn, LinearLayout.LayoutParams(dp(46), dp(46)))
        top.addView(round("🏆", ORANGE) { showTournament() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginStart = dp(5) })
        top.addView(round("🛒", BLUE) { showShop() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginStart = dp(5) })
        top.addView(round("⚙", PURPLE) { showSettings() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginStart = dp(5) })
        root.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        if (daily) {
            ValueAnimator.ofFloat(1f, 1.15f, 1f).apply {
                duration = 900
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    giftBtn.scaleX = it.animatedValue as Float
                    giftBtn.scaleY = it.animatedValue as Float
                }
                giftBtn.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {}
                    override fun onViewDetachedFromWindow(v: View) = cancel()
                })
                start()
            }
        }

        val play = button("▶  Jogar nível ${prog.level}", GREEN, 22f) { showLevelIntro(prog.level) }
        root.addView(play, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(24) })
        refreshTop()
    }

    private fun showLevelIntro(n: Int) {
        val p0 = LevelGenerator.params(n)
        val d = Destinations.forLevel(n)
        showPopup("Nível $n", { closePopup() }) { p ->
            p.add(text("${d.emoji}  ${d.name}", 18f, TEXT_DARK), 8)
            p.add(starsRow(prog.levelStars(n), 34f), 4)
            if (p0.hard) {
                p.add(text("🔥 Nível difícil — o dobro das moedas!", 16f, Color.rgb(220, 90, 20)), 6)
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            val r = kotlin.random.Random(n)
            repeat(3) { row.addView(tileIcon(r.nextInt(Emojis.ALL.size), 44)) }
            p.add(row, 10)
            p.add(text("Junta 3 peças iguais e limpa o tabuleiro!", 17f, TEXT_DARK), 6)
            p.add(text("${p0.triples * 3} peças  •  ${p0.layers} ${if (p0.layers == 1) "camada" else "camadas"}", 14f, TEXT_DARK, false), 4)
            p.add(text("Sem boosters = ⭐⭐⭐", 13f, TEXT_DARK, false), 4)
            p.add(button("Jogar!", GREEN, 26f) { showGame(n) }, 16)
        }
    }

    private fun showGame(n: Int) {
        closePopup()
        screen = Screen.GAME
        level = n
        root.removeAllViews()
        val gv = GameView(this, sound, prog, n, Destinations.forLevel(n))
        gv.listener = this
        game = gv
        root.addView(gv, FrameLayout.LayoutParams(MATCH, MATCH))
        gv.start(LevelGenerator.generate(n))
    }

    // ---------------- callbacks do jogo ----------------

    override fun onWin() {
        val gv = game ?: return
        val stars = when (gv.boostersUsed) {
            0 -> 3
            1, 2 -> 2
            else -> 1
        }
        val first = level == prog.level
        val hard = LevelGenerator.params(level).hard
        var coins = minOf(10 + level / 20, 40) + stars * 2
        if (hard) coins *= 2
        var points = 10 + stars * 5 + if (hard) 20 else 0
        if (!first) {
            coins /= 2
            points /= 2
        }
        val old = prog.levelStars(level)
        if (stars > old) {
            prog.stars += stars - old
            prog.setLevelStars(level, stars)
        }
        prog.coins += coins
        prog.tPoints += points
        val last = level >= LevelGenerator.MAX_LEVEL
        if (first && !last) prog.level = level + 1

        showPopup("Nível concluído!", null) { p ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            val starViews = (0 until 3).map { text("★", 56f, Color.rgb(215, 200, 180)) }
            starViews.forEach { row.addView(it, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(4); marginEnd = dp(4) }) }
            p.add(row, 8)
            for (k in 0 until stars) {
                root.postDelayed({
                    val v = starViews[k]
                    v.setTextColor(Color.rgb(255, 190, 0))
                    v.scaleX = 2f
                    v.scaleY = 2f
                    v.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(OvershootInterpolator(3f)).start()
                    sound.play(Sfx.STAR, 1f + k * 0.12f)
                }, 450L + k * 380L)
            }
            val coinsView = text("+0 🪙", 26f, TEXT_DARK)
            p.add(coinsView, 6)
            ValueAnimator.ofInt(0, coins).apply {
                duration = 900
                startDelay = 400
                addUpdateListener { coinsView.text = "+${it.animatedValue} 🪙" }
                start()
            }
            root.postDelayed({ sound.play(Sfx.COIN) }, 1300)
            p.add(text("+$points pontos de torneio 🏆", 16f, TEXT_DARK, false), 4)
            if (last && first) {
                p.add(text("🎉 Completaste todos os ${LevelGenerator.MAX_LEVEL} níveis! És um mestre Zen!", 18f, Color.rgb(20, 120, 100)), 10)
            } else if (first && Destinations.index(level + 1) != Destinations.index(level)) {
                val d = Destinations.forLevel(level + 1)
                p.add(text("✈ Novo destino: ${d.emoji} ${d.name}!", 18f, Color.rgb(20, 120, 100)), 10)
            }
            if (level < LevelGenerator.MAX_LEVEL) {
                p.add(button("Seguinte ▶", GREEN, 24f) {
                    showMap()
                    showLevelIntro(level + 1)
                }, 16)
            }
            p.add(button("🗺  Mapa", BLUE, 18f) { showMap() }, 10)
        }
    }

    override fun onLose() {
        val gv = game ?: return
        gv.paused = true
        showPopup("Barra cheia!", null) { p ->
            p.add(text("😢", 52f), 6)
            p.add(text("Não há espaço para mais peças.", 18f, TEXT_DARK), 6)
            p.add(text("Continua: as últimas 3 peças voltam ao tabuleiro.", 14f, TEXT_DARK, false), 4)
            p.add(button("➕ Continuar por $CONTINUE_PRICE 🪙", GREEN, 18f) {
                if (prog.coins >= CONTINUE_PRICE) {
                    prog.coins -= CONTINUE_PRICE
                    closePopup()
                    gv.paused = false
                    gv.continueAfterLose()
                } else toast("Moedas insuficientes (tens ${prog.coins})")
            }, 14)
            p.add(button("↻  Tentar de novo", ORANGE, 18f) { showGame(level) }, 10)
            p.add(button("Desistir", GREY, 18f) { showMap() }, 10)
        }
    }

    override fun onPauseTap() {
        val gv = game ?: return
        if (popup != null) return
        gv.paused = true
        val resume = {
            closePopup()
            gv.paused = false
        }
        showPopup("Pausa", resume) { p ->
            p.add(text("Nível $level", 18f, TEXT_DARK), 6)
            addToggles(p)
            p.add(button("▶  Continuar", GREEN, 22f) { resume() }, 14)
            p.add(button("↻  Recomeçar", ORANGE, 18f) { showGame(level) }, 10)
            p.add(button("🗺  Sair para o mapa", BLUE, 18f) { showMap() }, 10)
        }
    }

    override fun onBoosterTap(b: Booster) {
        val gv = game ?: return
        if (gv.locked) return
        val n = prog.boosters(b)
        if (n > 0) {
            val ok = when (b) {
                Booster.UNDO -> gv.undo()
                Booster.HINT -> gv.hint()
                Booster.SHUFFLE -> gv.shuffle()
            }
            if (ok) {
                prog.setBoosters(b, n - 1)
                gv.boostersUsed++
            } else toast("Agora não dá para usar ${b.title}")
            return
        }
        gv.paused = true
        val resume = {
            closePopup()
            gv.paused = false
        }
        showPopup("${b.emoji} ${b.title}", resume) { p ->
            p.add(text(desc(b), 16f, TEXT_DARK, false), 8)
            p.add(text("Tens ${prog.coins} 🪙", 16f, TEXT_DARK), 8)
            p.add(button("Comprar por ${b.price} 🪙", GREEN, 20f) {
                if (buy(b)) resume()
            }, 12)
            p.add(button("Cancelar", GREY, 18f) { resume() }, 10)
        }
    }

    private fun desc(b: Booster) = when (b) {
        Booster.UNDO -> "Devolve a última peça ao tabuleiro."
        Booster.HINT -> "Mostra peças que podes juntar."
        Booster.SHUFFLE -> "Mistura as peças do tabuleiro."
    }

    private fun buy(b: Booster): Boolean {
        if (prog.coins < b.price) {
            toast("Moedas insuficientes")
            return false
        }
        prog.coins -= b.price
        prog.setBoosters(b, prog.boosters(b) + 1)
        sound.play(Sfx.COIN)
        return true
    }

    // ---------------- prémio, torneio, loja, definições ----------------

    private fun claimDaily() {
        if (prog.lastDaily == Tournament.today()) {
            showPopup("🎁 Prémio diário", { closePopup() }) { p ->
                p.add(text("Já recebeste o prémio de hoje.\nVolta amanhã!", 17f, TEXT_DARK), 10)
                p.add(button("OK", GREY, 18f) { closePopup() }, 14)
            }
            return
        }
        prog.lastDaily = Tournament.today()
        val b = Booster.values().random()
        prog.coins += 50
        prog.setBoosters(b, prog.boosters(b) + 1)
        sound.play(Sfx.WIN)
        val back = { if (screen == Screen.MAP) showMap() else showTitle() }
        showPopup("🎁 Prémio diário", back) { p ->
            p.add(text("🎉", 52f), 6)
            p.add(text("+50 🪙", 26f, TEXT_DARK), 6)
            p.add(text("+1 ${b.emoji} ${b.title}", 20f, TEXT_DARK), 4)
            p.add(text("Volta amanhã para mais.", 14f, TEXT_DARK, false), 8)
            p.add(button("Obrigado!", GREEN, 20f) { back() }, 14)
        }
    }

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
            showPopup("🏆 Torneio terminado", { closePopup() }) { p ->
                p.add(text("Ficaste em ${rank}º lugar com $pts pontos!", 18f, TEXT_DARK), 10)
                p.add(text("Prémio: +$reward 🪙", 22f, TEXT_DARK), 8)
                p.add(button("Boa!", GREEN, 20f) { closePopup(); refreshTop() }, 14)
            }
        }
    }

    private fun showTournament() {
        checkTournamentRollover()
        if (popup != null) return
        val list = Tournament.standings(Tournament.week(), Tournament.progress(), prog.tPoints)
        val rank = list.indexOfFirst { it.first == Tournament.PLAYER } + 1
        val left = Tournament.msLeft()
        showPopup("🏆 Torneio", { closePopup() }) { p ->
            p.add(text("Termina em ${left / 86_400_000L}d ${(left / 3_600_000L) % 24}h", 14f, TEXT_DARK, false), 6)
            p.add(text("A tua posição: ${rank}º  •  ${prog.tPoints} pts", 19f, TEXT_DARK), 6)
            p.add(text("Prémios: 1º 500🪙 • 2º–3º 250🪙 • até 10º 100🪙 • restantes 25🪙", 12f, TEXT_DARK, false), 4)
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
                    background = if (me) gradient(ORANGE, 14) else gradient(intArrayOf(Color.rgb(255, 255, 250), Color.rgb(245, 235, 212)), 14, Color.rgb(215, 190, 150))
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                }
                val color = if (me) Color.WHITE else TEXT_DARK
                row.addView(text(medal, 16f, color), LinearLayout.LayoutParams(dp(40), WRAP))
                row.addView(text(name, 16f, color, me).apply { gravity = Gravity.START }, LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(text("$pts", 16f, color))
                p.add(row, 5)
            }
            p.add(button("Fechar", GREY, 18f) { closePopup() }, 14)
        }
    }

    private fun showShop() {
        showPopup("Loja", { closePopup(); refreshTop() }) { p ->
            p.add(text("Tens ${prog.coins} 🪙", 20f, TEXT_DARK), 8)
            p.add(text("Ganha moedas a passar níveis, no prémio diário e no torneio.", 13f, TEXT_DARK, false), 2)
            for (b in Booster.values()) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = gradient(intArrayOf(Color.rgb(255, 255, 250), Color.rgb(245, 235, 212)), 16, Color.rgb(215, 190, 150))
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }
                val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                info.addView(text("${b.emoji} ${b.title} (${prog.boosters(b)})", 17f, TEXT_DARK).apply { gravity = Gravity.START })
                info.addView(text(desc(b), 12f, TEXT_DARK, false).apply { gravity = Gravity.START })
                row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(button("${b.price}🪙", GREEN, 16f) {
                    if (buy(b)) showShop()
                }.apply { setPadding(dp(10), dp(8), dp(10), dp(8)) })
                p.add(row, 10)
            }
            p.add(button("🎁 Pacote: 3 de cada — $PACK_PRICE 🪙", PURPLE, 17f) {
                if (prog.coins >= PACK_PRICE) {
                    prog.coins -= PACK_PRICE
                    Booster.values().forEach { prog.setBoosters(it, prog.boosters(it) + 3) }
                    sound.play(Sfx.COIN)
                    showShop()
                } else toast("Moedas insuficientes")
            }, 14)
            p.add(button("Fechar", GREY, 18f) { closePopup(); refreshTop() }, 10)
        }
    }

    private fun addToggles(p: LinearLayout) {
        fun label(name: String, on: Boolean) = "$name: ${if (on) "Ligado" else "Desligado"}"
        p.add(button(label("🔊 Som", prog.sound), PURPLE, 17f) {}.also { v ->
            v.setOnClickListener {
                prog.sound = !prog.sound
                v.text = label("🔊 Som", prog.sound)
                sound.play(Sfx.CLICK)
            }
        }, 10)
        p.add(button(label("🎵 Música", prog.music), PURPLE, 17f) {}.also { v ->
            v.setOnClickListener {
                prog.music = !prog.music
                v.text = label("🎵 Música", prog.music)
                sound.refreshMusic()
            }
        }, 8)
        p.add(button(label("📳 Vibração", prog.vibrate), PURPLE, 17f) {}.also { v ->
            v.setOnClickListener {
                prog.vibrate = !prog.vibrate
                v.text = label("📳 Vibração", prog.vibrate)
            }
        }, 8)
    }

    private fun showSettings() {
        showPopup("Definições", { closePopup() }) { p ->
            addToggles(p)
            p.add(button("❓ Como jogar", BLUE, 17f) { showHelp() }, 14)
            p.add(text("Peças Zen 1.1 — joga totalmente offline.", 12f, TEXT_DARK, false), 12)
            p.add(button("Fechar", GREY, 18f) { closePopup() }, 10)
        }
    }

    private fun showHelp() {
        showPopup("Como jogar", { closePopup() }) { p ->
            val rows = listOf(
                0 to "Toca numa peça livre para a levar para a barra em baixo.",
                12 to "Junta 3 peças iguais na barra e elas desaparecem.",
                20 to "As peças escuras estão tapadas: liberta-as primeiro.",
                33 to "Se a barra encher (7 peças), perdes. Limpa o tabuleiro para ganhar!"
            )
            for ((type, s) in rows) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(tileIcon(type, 44))
                row.addView(text(s, 14f, TEXT_DARK, false).apply { gravity = Gravity.START; setPadding(dp(8), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
                p.add(row, 8)
            }
            p.add(text("Boosters: ↶ Desfazer, 💡 Dica e 🔀 Baralhar. Menos boosters = mais estrelas ⭐ e pontos de torneio. A cada 10 níveis há um nível difícil 🔥 com o dobro das moedas.", 14f, TEXT_DARK, false), 10)
            p.add(button("Percebi!", GREEN, 20f) { closePopup() }, 14)
        }
    }
}

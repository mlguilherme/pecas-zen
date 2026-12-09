package pt.mlguilherme.pecaszen

import android.content.Context
import android.graphics.Color
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

class Tile(val id: Int, val x: Int, val y: Int, val layer: Int) {
    var type = 0
    var removed = false
}

// Coordinates are in half-tile units: a tile spans [x, x+2) x [y, y+2).
fun overlaps(a: Tile, b: Tile) = abs(a.x - b.x) < 2 && abs(a.y - b.y) < 2

class Board(val tiles: List<Tile>, val hard: Boolean) {
    fun active() = tiles.filter { !it.removed }
    fun isFree(t: Tile) = tiles.none { !it.removed && it.layer > t.layer && overlaps(it, t) }
    fun cleared() = tiles.all { it.removed }
}

object Emojis {
    val ALL = arrayOf(
        "🍎", "🍌", "🍇", "🍓", "🍒", "🍑", "🍍", "🥝", "🍋", "🍉", "🥥", "🍐",
        "🍰", "🧁", "🍩", "🍪", "🎂", "🍫", "🍭", "🍬",
        "🐶", "🐱", "🐰", "🦊", "🐼", "🐨", "🐸", "🐵", "🐧", "🦁", "🐯", "🐮",
        "🌸", "🌻", "⭐", "🍀", "🎈", "🎁", "⚽", "🎵"
    )
}

object LevelGenerator {
    const val MAX_LEVEL = 10000
    private const val MAX_X = 12
    private const val MAX_Y = 16

    class Params(val triples: Int, val types: Int, val layers: Int, val hard: Boolean)

    fun params(level: Int): Params {
        val hard = level >= 10 && level % 10 == 0
        var triples = if (level <= 45) 4 + (level - 1) / 2 else 22 + Random(level).nextInt(9)
        if (hard) triples += 4
        val types = minOf(3 + (level - 1) / 3, 16, triples)
        val layers = minOf(1 + (level + 1) / 4, 6)
        return Params(triples, types, layers, hard)
    }

    fun generate(level: Int): Board {
        val p = params(level)
        val rnd = Random(level * 7919L + 13L)
        val target = p.triples * 3
        val ax = 0.5 + rnd.nextDouble()
        val ay = 0.5 + rnd.nextDouble()
        val placed = ArrayList<Tile>()
        val weights = (0 until p.layers).map { (p.layers - it + 1).toDouble() }
        val wsum = weights.sum()
        var carry = 0
        for (l in 0 until p.layers) {
            val quota = (target * weights[l] / wsum).roundToInt() + carry
            carry = quota - fillLayer(l, quota, placed, rnd, ax, ay)
        }
        for (l in 0 until p.layers) {
            if (placed.size >= target) break
            fillLayer(l, target - placed.size, placed, rnd, ax, ay)
        }
        var total = minOf(placed.size, target)
        total -= total % 3
        while (placed.size > total) {
            val top = placed.maxOf { it.layer }
            val cands = placed.filter { it.layer == top }
            placed.remove(cands[rnd.nextInt(cands.size)])
        }
        val tiles = placed.mapIndexed { i, t -> Tile(i, t.x, t.y, t.layer) }

        val pool = Emojis.ALL.indices.shuffled(rnd).take(p.types)
        val triples = (0 until tiles.size / 3).map { pool[it % pool.size] }.shuffled(rnd)
        val seq = ArrayList<Int>()
        val mix = minOf(level / 80.0, 0.6)
        var i = 0
        while (i < triples.size) {
            if (i + 1 < triples.size && rnd.nextDouble() < mix) {
                seq.addAll((List(3) { triples[i] } + List(3) { triples[i + 1] }).shuffled(rnd))
                i += 2
            } else {
                repeat(3) { seq.add(triples[i]) }
                i++
            }
        }
        assignSolvable(tiles, seq, rnd)
        return Board(tiles, p.hard)
    }

    /** Assigns [seq] along a valid removal order, so the board is always solvable. */
    fun assignSolvable(tiles: List<Tile>, seq: List<Int>, rnd: Random) {
        val remaining = tiles.toMutableList()
        var k = 0
        while (remaining.isNotEmpty()) {
            val free = remaining.filter { t -> remaining.none { it.layer > t.layer && overlaps(it, t) } }
            val pick = free[rnd.nextInt(free.size)]
            remaining.remove(pick)
            pick.type = seq[k++]
        }
    }

    private fun fillLayer(
        l: Int, quota: Int, placed: MutableList<Tile>, rnd: Random, ax: Double, ay: Double
    ): Int {
        if (quota <= 0) return 0
        val o = l % 2
        val cands = ArrayList<Pair<Int, Int>>()
        var y = o
        while (y <= MAX_Y - o) {
            var x = o
            while (x <= MAX_X - x) {
                if (canPlace(l, x, y, placed) && canPlace(l, MAX_X - x, y, placed)) cands.add(x to y)
                x += 2
            }
            y += 2
        }
        val scored = cands.map { (x, y) ->
            val d = abs(x + 1 - 7) * ax + abs(y + 1 - 9) * ay
            Triple(x, y, d * (0.7 + 0.6 * rnd.nextDouble()))
        }.sortedBy { it.third }
        var added = 0
        for ((x, y) in scored) {
            if (added >= quota) break
            placed.add(Tile(0, x, y, l))
            added++
            val mx = MAX_X - x
            if (mx != x) {
                placed.add(Tile(0, mx, y, l))
                added++
            }
        }
        return added
    }

    private fun canPlace(l: Int, x: Int, y: Int, placed: List<Tile>): Boolean {
        val probe = Tile(0, x, y, l)
        if (placed.any { it.layer == l && overlaps(it, probe) }) return false
        return l == 0 || placed.any { it.layer == l - 1 && overlaps(it, probe) }
    }
}

class Destination(val name: String, val emoji: String, val top: Int, val bottom: Int)

object Destinations {
    const val LEVELS_PER = 25
    private val DATA = listOf(
        "Lisboa" to "🚋", "Porto" to "🍷", "Madrid" to "💃", "Barcelona" to "⛪", "Paris" to "🗼",
        "Londres" to "🎡", "Amesterdão" to "🌷", "Berlim" to "🐻", "Praga" to "🏰", "Viena" to "🎻",
        "Roma" to "🏛️", "Veneza" to "🛶", "Atenas" to "🏺", "Istambul" to "🕌", "Cairo" to "🐪",
        "Marraquexe" to "🌴", "Cidade do Cabo" to "🐧", "Nairobi" to "🦒", "Dubai" to "🏙️", "Mumbai" to "🐘",
        "Banguecoque" to "🛕", "Singapura" to "🦁", "Bali" to "🌺", "Pequim" to "🏯", "Seul" to "🏮",
        "Tóquio" to "🗻", "Sydney" to "🦘", "Auckland" to "🥝", "Honolulu" to "🏄", "São Francisco" to "🌉",
        "Las Vegas" to "🎰", "Nova Iorque" to "🗽", "Toronto" to "🍁", "Cidade do México" to "🌮", "Havana" to "🚗",
        "Machu Picchu" to "🦙", "Rio de Janeiro" to "🏖️", "Buenos Aires" to "💃", "Patagónia" to "🏔️", "Reiquiavique" to "🌋"
    )
    val ALL = DATA.mapIndexed { i, (name, emoji) ->
        val h = (i * 137f) % 360f
        Destination(
            name, emoji,
            Color.HSVToColor(floatArrayOf(h, 0.35f, 0.95f)),
            Color.HSVToColor(floatArrayOf((h + 30f) % 360f, 0.6f, 0.7f))
        )
    }
    val PER_ROUND = LEVELS_PER * ALL.size
    val ROUNDS = LevelGenerator.MAX_LEVEL / PER_ROUND

    fun index(level: Int) = ((level - 1) / LEVELS_PER) % ALL.size
    fun forLevel(level: Int) = ALL[index(level)]
    fun round(level: Int) = (level - 1) / PER_ROUND
}

object Tournament {
    const val PLAYER = "Tu"
    private const val DAY = 86_400_000L
    private const val WEEK = 7 * DAY
    private val BOTS = listOf(
        "Ana", "Bruno", "Carla", "Diogo", "Eva", "Filipe", "Gabriela", "Hugo", "Inês", "João",
        "Kátia", "Luís", "Marta", "Nuno", "Olga", "Pedro", "Rita", "Sara", "Tiago", "Vera",
        "Rui", "Joana", "Miguel", "Sofia", "André", "Beatriz", "Ricardo", "Leonor", "Tomás"
    )

    fun localNow(): Long {
        val now = System.currentTimeMillis()
        return now + TimeZone.getDefault().getOffset(now)
    }

    fun today() = localNow() / DAY
    fun week() = localNow() / WEEK
    fun progress() = (localNow() % WEEK).toDouble() / WEEK
    fun msLeft() = WEEK - localNow() % WEEK

    fun standings(week: Long, progress: Double, playerPoints: Int): List<Pair<String, Int>> {
        val bots = BOTS.mapIndexed { i, name ->
            val r = Random(week * 1000 + i)
            name to ((60 + r.nextInt(1200)) * progress).toInt()
        }
        return (bots + (PLAYER to playerPoints)).sortedByDescending { it.second }
    }

    fun reward(rank: Int) = when {
        rank == 1 -> 500
        rank <= 3 -> 250
        rank <= 10 -> 100
        else -> 25
    }
}

enum class Booster(val key: String, val emoji: String, val title: String, val price: Int) {
    UNDO("undo", "↶", "Desfazer", 50),
    HINT("hint", "💡", "Dica", 40),
    SHUFFLE("shuffle", "🔀", "Baralhar", 60)
}

class Progress(ctx: Context) {
    private val p = ctx.getSharedPreferences("pecas_zen", Context.MODE_PRIVATE)

    private fun int(k: String, d: Int) = p.getInt(k, d)
    private fun put(k: String, v: Int) = p.edit().putInt(k, v).apply()

    var level: Int
        get() = int("level", 1)
        set(v) = put("level", v)
    var coins: Int
        get() = int("coins", 100)
        set(v) = put("coins", v)
    var stars: Int
        get() = int("stars", 0)
        set(v) = put("stars", v)
    var tPoints: Int
        get() = int("t_points", 0)
        set(v) = put("t_points", v)
    var tWeek: Long
        get() = p.getLong("t_week", 0L)
        set(v) = p.edit().putLong("t_week", v).apply()
    var lastDaily: Long
        get() = p.getLong("last_daily", -1L)
        set(v) = p.edit().putLong("last_daily", v).apply()
    var vibrate: Boolean
        get() = p.getBoolean("vibrate", true)
        set(v) = p.edit().putBoolean("vibrate", v).apply()
    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    var music: Boolean
        get() = p.getBoolean("music", true)
        set(v) = p.edit().putBoolean("music", v).apply()

    fun boosters(b: Booster) = int("b_${b.key}", 3)
    fun setBoosters(b: Booster, v: Int) = put("b_${b.key}", v)
    fun levelStars(n: Int) = int("ls_$n", 0)
    fun setLevelStars(n: Int, v: Int) = put("ls_$n", v)
}

package pt.mlguilherme.pecaszen

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx { CLICK, TICK, MATCH, INVALID, UNDO, HINT, SHUFFLE, WARN, WIN, LOSE, STAR, COIN, FANFARE }

class Sound(private val ctx: Context, private val prog: Progress) {
    private val rate = 22050
    private val pool = SoundPool.Builder()
        .setMaxStreams(10)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val ids = HashMap<Sfx, Int>()
    private var music: MediaPlayer? = null
    private var musicFile: File? = null
    private var wantMusic = false

    init {
        Thread {
            for (s in Sfx.values()) {
                val f = File(ctx.filesDir, "sfx_v2_${s.name.lowercase()}.wav")
                if (!f.exists()) writeWav(f, synth(s))
                val id = pool.load(f.path, 1)
                synchronized(ids) { ids[s] = id }
            }
            val m = File(ctx.filesDir, "music_v1.wav")
            if (!m.exists()) writeWav(m, music())
            synchronized(this) {
                musicFile = m
                if (wantMusic) startMusicLocked()
            }
        }.start()
    }

    fun play(s: Sfx, pitch: Float = 1f, vol: Float = 1f) {
        if (!prog.sound) return
        val id = synchronized(ids) { ids[s] } ?: return
        pool.play(id, vol, vol, 1, 0, pitch.coerceIn(0.5f, 2f))
    }

    @Synchronized
    fun startMusic() {
        wantMusic = true
        if (prog.music) startMusicLocked()
    }

    @Synchronized
    fun stopMusic() {
        wantMusic = false
        music?.release()
        music = null
    }

    @Synchronized
    fun refreshMusic() {
        if (prog.music && wantMusic) startMusicLocked() else {
            music?.release()
            music = null
        }
    }

    private fun startMusicLocked() {
        if (music != null || !prog.music) return
        val f = musicFile ?: return
        try {
            music = MediaPlayer().apply {
                setDataSource(f.path)
                isLooping = true
                setVolume(0.35f, 0.35f)
                prepare()
                start()
            }
        } catch (e: Exception) {
            music = null
        }
    }

    // ---------------- síntese ----------------

    private fun buf(sec: Double) = DoubleArray((sec * rate).toInt())

    private fun tone(
        out: DoubleArray, start: Double, dur: Double, f0: Double, f1: Double, vol: Double,
        wave: Int = 0, decay: Double = 6.0, attack: Double = 0.004
    ) {
        val s0 = (start * rate).toInt()
        val n = (dur * rate).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val idx = s0 + i
            if (idx >= out.size) break
            val t = i.toDouble() / n
            val f = f0 * (f1 / f0).pow(t)
            phase += 2 * PI * f / rate
            val x = when (wave) {
                1 -> 2 / PI * kotlin.math.asin(sin(phase))         // triângulo
                2 -> ((phase / PI) % 2.0) - 1.0                     // serra
                else -> sin(phase)
            }
            val env = minOf(1.0, i / (rate * attack)) * exp(-decay * t)
            out[idx] += x * env * vol
        }
    }

    private fun noise(out: DoubleArray, start: Double, dur: Double, vol: Double, decay: Double, smooth: Double) {
        val r = Random(3)
        val s0 = (start * rate).toInt()
        val n = (dur * rate).toInt()
        var y = 0.0
        for (i in 0 until n) {
            val idx = s0 + i
            if (idx >= out.size) break
            y += (r.nextDouble() * 2 - 1 - y) * smooth
            val t = i.toDouble() / n
            out[idx] += y * vol * exp(-decay * t) * minOf(1.0, i / (rate * 0.01))
        }
    }

    private fun note(n: Int) = 440.0 * 2.0.pow((n - 69) / 12.0)

    /** Bell-like tone (inharmonic partials), the core of the "zen" sound. */
    private fun bell(out: DoubleArray, start: Double, m: Int, vol: Double, dur: Double = 0.8) {
        val f = note(m)
        tone(out, start, dur, f, f, vol, 0, 4.0)
        tone(out, start, dur * 0.6, f * 2.76, f * 2.76, vol * 0.25, 0, 7.0)
        tone(out, start, dur * 0.35, f * 5.4, f * 5.4, vol * 0.1, 0, 9.0)
    }

    private fun synth(s: Sfx): DoubleArray = when (s) {
        Sfx.CLICK -> buf(0.05).also { tone(it, 0.0, 0.04, 1300.0, 900.0, 0.4, 0, 8.0) }
        Sfx.TICK -> buf(0.03).also { tone(it, 0.0, 0.02, 2200.0, 2000.0, 0.35, 1, 6.0) }
        Sfx.MATCH -> buf(0.9).also {
            bell(it, 0.0, 79, 0.4)
            bell(it, 0.06, 84, 0.3)
            bell(it, 0.12, 88, 0.22, 0.7)
        }
        Sfx.INVALID -> buf(0.14).also { tone(it, 0.0, 0.12, 200.0, 160.0, 0.45, 1, 6.0) }
        Sfx.UNDO -> buf(0.25).also { tone(it, 0.0, 0.22, 900.0, 380.0, 0.35, 0, 4.0); noise(it, 0.0, 0.2, 0.15, 4.0, 0.15) }
        Sfx.HINT -> buf(0.6).also {
            listOf(91, 95, 98, 103).forEachIndexed { k, m -> tone(it, k * 0.06, 0.3, note(m), note(m), 0.22, 0, 6.0) }
        }
        Sfx.SHUFFLE -> buf(0.5).also {
            noise(it, 0.0, 0.45, 0.4, 3.0, 0.1)
            for (k in 0 until 6) tone(it, k * 0.06, 0.05, 900.0 + k * 90, 700.0 + k * 90, 0.15, 1, 10.0)
        }
        Sfx.WARN -> buf(0.35).also { tone(it, 0.0, 0.14, 660.0, 650.0, 0.3, 1, 3.0); tone(it, 0.17, 0.14, 660.0, 650.0, 0.3, 1, 3.0) }
        Sfx.WIN -> buf(1.6).also {
            listOf(72, 74, 76, 79, 81, 84).forEachIndexed { k, m -> bell(it, k * 0.09, m, 0.3, 0.6) }
            for (m in listOf(72, 76, 79, 84)) tone(it, 0.6, 1.0, note(m), note(m), 0.14, 1, 2.5)
        }
        Sfx.LOSE -> buf(1.0).also {
            listOf(69, 67, 64, 62).forEachIndexed { k, m -> tone(it, k * 0.2, 0.35, note(m), note(m) * 0.985, 0.35, 1, 3.0) }
        }
        Sfx.STAR -> buf(0.6).also { tone(it, 0.0, 0.55, 1568.0, 1568.0, 0.35, 0, 5.0); tone(it, 0.0, 0.55, 2093.0, 2093.0, 0.2, 0, 6.0) }
        Sfx.COIN -> buf(0.4).also { tone(it, 0.0, 0.1, 988.0, 988.0, 0.35, 0, 4.0); tone(it, 0.08, 0.3, 1319.0, 1319.0, 0.35, 0, 4.0) }
        Sfx.FANFARE -> buf(1.2).also {
            listOf(79, 84, 88, 91, 96).forEachIndexed { k, m -> bell(it, k * 0.08, m, 0.22, 0.7) }
            noise(it, 0.0, 1.0, 0.06, 2.0, 0.95)
        }
    }

    private fun music(): DoubleArray {
        val beat = 60.0 / 76
        val bars = 8
        val out = buf(beat * 4 * bars)
        val chords = listOf(listOf(57, 60, 64), listOf(53, 57, 60), listOf(48, 52, 55), listOf(55, 59, 62))
        val pent = listOf(69, 72, 74, 76, 79, 81, 84)
        val r = Random(21)
        for (bar in 0 until bars) {
            val ch = chords[bar % 4]
            val t0 = bar * 4 * beat
            // pad suave
            for (m in ch) tone(out, t0, beat * 4.2, note(m), note(m), 0.07, 0, 1.2, 0.5)
            tone(out, t0, beat * 4, note(ch[0] - 12), note(ch[0] - 12), 0.22, 0, 2.0, 0.05)
            // koto: arpejo lento
            for (e in 0 until 4) {
                val m = ch[e % 3] + 12
                tone(out, t0 + e * beat + beat / 2, beat * 0.8, note(m), note(m), 0.06, 1, 6.0)
            }
            // melodia pentatónica esparsa
            for (q in 0 until 4) {
                if (r.nextDouble() < 0.45) continue
                val m = pent[r.nextInt(pent.size)]
                bell(out, t0 + q * beat, m, 0.1, beat * 1.6)
            }
            // vento
            noise(out, t0, beat * 4, 0.025, 0.5, 0.02)
        }
        return out
    }

    private fun writeWav(f: File, data: DoubleArray) {
        val peak = data.maxOfOrNull { kotlin.math.abs(it) }?.coerceAtLeast(1e-6) ?: 1.0
        val g = 0.85 / peak
        val bytes = ByteBuffer.allocate(44 + data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()); bytes.putInt(36 + data.size * 2); bytes.put("WAVE".toByteArray())
        bytes.put("fmt ".toByteArray()); bytes.putInt(16); bytes.putShort(1); bytes.putShort(1)
        bytes.putInt(rate); bytes.putInt(rate * 2); bytes.putShort(2); bytes.putShort(16)
        bytes.put("data".toByteArray()); bytes.putInt(data.size * 2)
        for (x in data) bytes.putShort((x * g * 32767).toInt().coerceIn(-32768, 32767).toShort())
        val tmp = File(f.path + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes.array()) }
        tmp.renameTo(f)
    }
}

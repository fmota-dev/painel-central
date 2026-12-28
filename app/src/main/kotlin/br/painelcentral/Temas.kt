package br.painelcentral

import android.content.Context
import android.os.SystemClock
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.pow

/** Cores de uma tela, em ARGB. O fundo é um degradê de [topo] a [base]. */
data class Tema(
    val topo: Int,
    val base: Int,
    val destaque: Int,
    val texto: Int,
    val apoio: Int,
    /** Texto ou ícone sobre o destaque. */
    val sobreDestaque: Int,
    private val areaPropria: Int? = null,
) {
    /** Área levemente separada do fundo: branca nos temas escuros, escura no claro. */
    val area: Int get() = areaPropria ?: (texto and 0xFFFFFF) or 0x14000000
}

enum class TemaPronto(val nome: String, val tema: Tema) {
    PETROLEO("Petróleo", Tema(0xFF0B5560.toInt(), 0xFF04222A.toInt(), 0xFF4FE0E6.toInt(), 0xFFF1FAFB.toInt(), 0xFFA9CDD2.toInt(), 0xFF04222A.toInt())),
    AZUL("Azul G8", Tema(0xFF10264A.toInt(), 0xFF050B18.toInt(), 0xFF5AA8FF.toInt(), 0xFFF2F7FF.toInt(), 0xFFA9BDDB.toInt(), 0xFF050B18.toInt())),
    TYPE_R("Type R", Tema(0xFF3A1115.toInt(), 0xFF120506.toInt(), 0xFFFF5A52.toInt(), 0xFFFFF5F4.toInt(), 0xFFDBB3B1.toInt(), 0xFF120506.toInt())),
    GRAFITE("Grafite", Tema(0xFF2B2E33.toInt(), 0xFF101215.toInt(), 0xFFF0B35A.toInt(), 0xFFF7F5F1.toInt(), 0xFFB9BABD.toInt(), 0xFF101215.toInt())),
    DIA("Dia", Tema(0xFFF3F7F7.toInt(), 0xFFCFDDDF.toInt(), 0xFF0A6B78.toInt(), 0xFF0D2A30.toInt(), 0xFF3F5E64.toInt(), 0xFFFFFFFF.toInt())),
}

/** Em que hora um tema vale. [SEMPRE] é a escolha feita com o automático desligado. */
enum class Quando { SEMPRE, DIA, NOITE }

/** Cores, sem depender do Android. */
object RegrasTema {
    fun quando(automatico: Boolean, noite: Boolean) = when {
        !automatico -> Quando.SEMPRE
        noite -> Quando.NOITE
        else -> Quando.DIA
    }

    /** Só o matiz é livre; brilho e saturação são fixos para o texto continuar legível em qualquer cor. */
    fun proprio(matizFundo: Int, matizDestaque: Int): Tema {
        val base = hsl(matizFundo, 0.65f, 0.08f)
        return Tema(
            topo = hsl(matizFundo, 0.60f, 0.18f),
            base = base,
            destaque = hsl(matizDestaque, 0.85f, 0.73f),
            texto = 0xFFF5FAFB.toInt(),
            apoio = hsl(matizFundo, 0.25f, 0.80f),
            sobreDestaque = base,
        )
    }

    fun hsl(matiz: Int, saturacao: Float, brilho: Float): Int {
        val croma = (1 - abs(2 * brilho - 1)) * saturacao
        val setor = Math.floorMod(matiz, 360) / 60f
        val meio = croma * (1 - abs(setor % 2 - 1))
        val (r, g, b) = when (setor.toInt()) {
            0 -> Triple(croma, meio, 0f)
            1 -> Triple(meio, croma, 0f)
            2 -> Triple(0f, croma, meio)
            3 -> Triple(0f, meio, croma)
            4 -> Triple(meio, 0f, croma)
            else -> Triple(croma, 0f, meio)
        }
        val soma = brilho - croma / 2
        fun canal(v: Float) = ((v + soma) * 255 + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (canal(r) shl 16) or (canal(g) shl 8) or canal(b)
    }

    /** Contraste entre duas cores opacas, de 1 a 21 (WCAG). */
    fun contraste(a: Int, b: Int): Double {
        val (claro, escuro) = listOf(luminancia(a), luminancia(b)).sortedDescending()
        return (claro + 0.05) / (escuro + 0.05)
    }

    private fun luminancia(cor: Int): Double {
        fun canal(deslocamento: Int): Double {
            val v = ((cor shr deslocamento) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * canal(16) + 0.7152 * canal(8) + 0.0722 * canal(0)
    }
}

/** Tema em uso, guardado no celular. [pronto] nulo é a cor própria. */
object TemaAtual {
    private const val NOME = "tema"
    private const val FUNDO = "temaFundo"
    private const val DESTAQUE = "temaDestaque"
    private const val PROPRIO = "PROPRIO"

    private const val AUTOMATICO = "temaAutomatico"
    private const val VALIDADE_MS = 60_000L

    /** Os temas de dia e de noite, trocáveis na tela de temas. */
    private val padrao = mapOf(Quando.SEMPRE to TemaPronto.PETROLEO, Quando.DIA to TemaPronto.DIA, Quando.NOITE to TemaPronto.AZUL)
    private val escolhas = padrao.toMutableMap<Quando, TemaPronto?>()

    /** Troca sozinho entre o tema do dia e o da noite. */
    var automatico = true
        private set
    private var noite = false
    private var vistaEm: Long? = null

    var matizFundo = 188
        private set
    var matizDestaque = 182
        private set

    val emUso get() = RegrasTema.quando(automatico, noite)
    val cores: Tema get() = cores(emUso)
    fun pronto(quando: Quando) = escolhas[quando]
    fun cores(quando: Quando): Tema = pronto(quando)?.tema ?: RegrasTema.proprio(matizFundo, matizDestaque)

    /** Confere se é dia ou noite, no máximo uma vez por minuto. */
    fun olharHora(contexto: Context) {
        val agora = SystemClock.elapsedRealtime()
        if (vistaEm?.let { agora - it < VALIDADE_MS } == true) return
        vistaEm = agora
        noite = RegrasSol.noite(System.currentTimeMillis(), Velocidade.lugar(contexto), TimeZone.getDefault())
    }

    fun carregar(contexto: Context) {
        val salvo = preferencias(contexto)
        automatico = salvo.getBoolean(AUTOMATICO, true)
        for (quando in Quando.entries) {
            val nome = salvo.getString(chave(quando), null)
            escolhas[quando] = if (nome == PROPRIO) null else TemaPronto.entries.find { it.name == nome } ?: padrao[quando]
        }
        matizFundo = salvo.getInt(FUNDO, matizFundo).coerceIn(0, 360)
        matizDestaque = salvo.getInt(DESTAQUE, matizDestaque).coerceIn(0, 360)
    }

    fun escolher(contexto: Context, quando: Quando, novo: TemaPronto?) {
        escolhas[quando] = novo
        salvar(contexto)
    }

    fun mudarAutomatico(contexto: Context, ligado: Boolean) {
        automatico = ligado
        salvar(contexto)
    }

    /** A cor própria é uma só, para o dia e para a noite. */
    fun criar(contexto: Context, quando: Quando, fundo: Int, destaque: Int) {
        matizFundo = fundo.coerceIn(0, 360)
        matizDestaque = destaque.coerceIn(0, 360)
        escolher(contexto, quando, null)
    }

    private fun salvar(contexto: Context) = preferencias(contexto).edit().apply {
        for ((quando, tema) in escolhas) putString(chave(quando), tema?.name ?: PROPRIO)
        putBoolean(AUTOMATICO, automatico).putInt(FUNDO, matizFundo).putInt(DESTAQUE, matizDestaque)
    }.apply()

    private fun chave(quando: Quando) = if (quando == Quando.SEMPRE) NOME else NOME + quando.name

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}

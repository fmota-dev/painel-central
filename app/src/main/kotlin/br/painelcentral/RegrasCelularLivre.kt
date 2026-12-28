package br.painelcentral

/** Aparelho de toque ligado ao celular, com o alcance de cada eixo como ele o declara. */
data class AparelhoDeToque(val caminho: String, val x: IntRange, val y: IntRange)

enum class AcaoDoDedo { DESCEU, MOVEU, SUBIU, CANCELOU }

/** O dedo na central, em partes da largura e da altura do aparelho, ainda sem o giro. */
data class PontoLido(val acao: AcaoDoDedo, val x: Float, val y: Float)

/**
 * O toque da central lido direto do aparelho dela, sem passar pelo Android: é o que deixa o celular livre para outros
 * apps. Sem depender do Android, para ter teste.
 */
object RegrasCelularLivre {
    /** De quanto em quanto tentar tomar o toque enquanto a trava está de pé. */
    const val TENTAR_MS = 1000L

    /**
     * Tirado o cabo, o toque some um instante antes de o app notar que a central saiu: até aqui, a perda dele pode ser
     * isso, e o painel não vem cobrir o app da pessoa.
     */
    const val PODE_SER_O_CABO_MS = 700L

    /**
     * Se o ajudante traz de volta, assim que a tela da central acaba, o app que a pessoa usava. O painel que reabre
     * depois de um reinício fica: é na frente que ele abre o USB. E, com o cabo ligado, é ele que segura o toque.
     */
    fun devolverFrente(painelNaFrente: Boolean, caboSegue: Boolean, appMorreu: Boolean) =
        !caboSegue && !(painelNaFrente && appMorreu)

    /** Livre de novo, o app anotado só volta por cima do que caiu da central: outro, a pessoa abriu depois. */
    fun devolverDepois(naFrente: Int?, anotado: Int, daCentral: Set<Int>) = naFrente == anotado || naFrente in daCentral

    /** O cabo leva o ajudante junto no Xiaomi: aí quem devolve a frente é o app. Vivo, ele mesmo devolve. */
    fun appDevolve(caboDeVolta: Boolean, ajudanteVivo: Boolean) = !caboDeVolta && !ajudanteVivo

    /** Os apps da central caem no celular cerca de 0,1 s depois de a tela dela acabar, e aparecem em mais 0,3 s. */
    const val APPS_CAIREM_MS = 400L
    const val TELA_ACABAR_MS = 3000L

    /** De quanto em quanto conferir se a tela do celular já devia ter apagado. */
    const val CONFERIR_TELA_MS = 3000L

    /**
     * Se já é hora de apagar a tela do celular, pelo texto de `dumpsys power`. O app aberto na central, como o Waze em
     * rota, pede a tela acesa, e no Android 13 o pedido vale também para a do celular. [livreHa] é há quanto tempo o
     * celular ficou livre: o tempo parado de antes não conta.
     */
    fun horaDeApagar(texto: String, livreHa: Long): Boolean {
        val prazo = Regex("""\nScreen off timeout: (\d+) ms""").find(texto)?.groupValues?.get(1)?.toLong() ?: return false
        val parado = Regex("""displayGroupId=0\n(?:(?! *displayGroupId)[^\n]*\n)*? *lastUserActivityTime=\d+ \((\d+) ms ago\)""")
            .find(texto)?.groupValues?.get(1)?.toLong() ?: return false
        if ("mStayOn=true" in texto || minOf(parado, livreHa) < prazo) return false
        val travas = texto.substringAfter("\nWake Locks: size=", "").substringBefore("\n\n").lines().map(String::trim)
        return travas.none { t ->
            TRAVAS_DE_TELA.any(t::startsWith) && "'WindowManager" !in t && "'$TRAVA_DA_CENTRAL'" !in t
        }
    }

    /** Uma janela à mostra no celular pede a tela acesa, como a de um vídeo. O texto é o de `dumpsys window windows`. */
    fun pedeAcesa(janelas: String) = janelas.split(Regex("""\n  Window #\d+ """)).any {
        Regex("""mDisplayId=0\b""") in it && "KEEP_SCREEN_ON" in it && "isOnScreen=true" in it
    }

    const val TRAVA_DA_CENTRAL = "painelcentral:central"
    private val TRAVAS_DE_TELA = listOf("SCREEN_", "FULL_", "PROXIMITY_")

    /**
     * O aparelho da central no texto de `dumpsys input`: externo, de toque e fora do Bluetooth, porque o som do carro
     * também se apresenta como teclado com toque. Nulo se não houver exatamente um: tomar o errado deixaria a pessoa
     * sem ele.
     */
    fun daCentral(texto: String): AparelhoDeToque? {
        val leitor = texto.indexOf("Input Reader State").takeIf { it >= 0 } ?: return null
        val achados = APARELHO.findAll(texto.substring(0, leitor)).filter {
            if (it.groupValues[4] == BLUETOOTH) return@filter false
            val classes = it.groupValues[2].split('|').map(String::trim)
            "EXTERNAL" in classes && ("TOUCH" in classes || "TOUCH_MT" in classes)
        }.toList()
        val achado = achados.singleOrNull() ?: return null
        val (x, y) = eixos(texto.substring(leitor), achado.groupValues[1]) ?: return null
        return AparelhoDeToque(achado.groupValues[3], x, y)
    }

    /** [numero] é o de quem lê o aparelho; o do Android, no título do trecho, pode ser outro. */
    private fun eixos(leitor: String, numero: String): Pair<IntRange, IntRange>? {
        val trecho = leitor.split(TITULO).firstOrNull { t ->
            LIDOS.find(t)?.groupValues?.get(1)?.trim()?.split(Regex("""[\s,]+"""))?.contains(numero) == true
        } ?: return null
        val e = EIXOS.find(trecho)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
        return (e[0]..e[1] to e[2]..e[3]).takeIf { e[1] > e[0] && e[3] > e[2] }
    }

    /**
     * O lugar na imagem deitada, em partes dela. A central gira o toque pela posição do celular que lhe foi informada,
     * [giro] em quartos de volta, e quem desfaz a conta é o Android; lido direto, cabe ao app.
     */
    fun girar(x: Float, y: Float, giro: Int): Pair<Float, Float> = when (giro) {
        1 -> y to 1 - x
        2 -> 1 - x to 1 - y
        3 -> 1 - y to x
        else -> x to y
    }

    /**
     * O tipo das janelas sobre os outros apps, na tela de número [tela]; nulo é a do celular. Os Ajustes do Android, e
     * qualquer app que peça, escondem as sobrepostas de todas as telas: aberto no celular, tiraria da central a ligação,
     * a mensagem e o botão de volta. As de apresentação, que só a tela virtual aceita, ficam.
     */
    fun tipoDeJanela(tela: Int?) = if (tela == null || tela == 0) SOBREPOSTA else APRESENTACAO

    /** `TYPE_APPLICATION_OVERLAY`. */
    private const val SOBREPOSTA = 2038

    /** `TYPE_PRESENTATION`, fora do SDK; é o que o Android usa para `Presentation`. */
    private const val APRESENTACAO = 2037

    private val APARELHO = Regex("""\n    (-?\d+): [^\n]*\n\s+Classes: ([^\n]*)\n\s+Path: (/dev/input/event\d+)(?:(?:\n {6}[^\n]*)*?\n {6}Identifier: bus=(0x\w+))?""")
    private const val BLUETOOTH = "0x0005"
    private val TITULO = Regex("""\n  Device -?\d+: """)
    private val LIDOS = Regex("""EventHub Devices: \[([^\]]*)]""")
    private val EIXOS = Regex("""Raw Touch Axes:\s*\n\s*X: min=(-?\d+), max=(-?\d+)[^\n]*\n\s*Y: min=(-?\d+), max=(-?\d+)""")
}

/** Percebe que o app da tela do mapa saiu dela: aberto no celular, ele deixa ali a última imagem, parada. */
class VigiaDoMapa {
    private var teve = false
    private var vazias = 0

    /** [comApp] é nulo quando não deu para saber. Duas leituras vazias seguidas, porque a troca de tela tem um meio. */
    fun saiu(comApp: Boolean?): Boolean {
        when (comApp) {
            null -> return false
            true -> {
                teve = true
                vazias = 0
            }
            false -> if (teve) vazias++
        }
        return vazias >= 2
    }
}

/** Junta os eventos do aparelho num gesto de um dedo só, que é o que a central manda. */
class LeitorDeToque(private val aparelho: AparelhoDeToque) {
    private var x: Int? = null
    private var y: Int? = null
    private var dedo = false
    private var descido = false
    private var primeiro = true

    /** Um evento lido; devolve o que o dedo fez quando o aparelho fecha o conjunto. */
    fun ler(tipo: Int, codigo: Int, valor: Int): PontoLido? {
        when (tipo) {
            TECLA -> if (codigo == TOQUE) dedo = valor != 0
            EIXO -> when (codigo) {
                VAGA -> primeiro = valor == 0
                X, X_MULTI -> if (primeiro) x = valor
                Y, Y_MULTI -> if (primeiro) y = valor
                NUMERO_DO_DEDO -> if (primeiro) dedo = valor >= 0
            }
            FIM -> return if (codigo == PERDEU) cancelar().also { dedo = false } else if (codigo == CONJUNTO) fechar() else null
        }
        return null
    }

    /** O aparelho sumiu ou perdeu eventos: o gesto não pode ficar preso. */
    fun cancelar(): PontoLido? {
        if (!descido) return null
        descido = false
        return ponto(AcaoDoDedo.CANCELOU)
    }

    private fun fechar(): PontoLido? {
        // O aparelho só manda o eixo que mudou: antes de conhecer os dois não há onde tocar.
        if (x == null || y == null) return null
        val acao = when {
            dedo && descido -> AcaoDoDedo.MOVEU
            dedo -> AcaoDoDedo.DESCEU
            descido -> AcaoDoDedo.SUBIU
            else -> return null
        }
        descido = dedo
        return ponto(acao)
    }

    private fun ponto(acao: AcaoDoDedo) = PontoLido(acao, parte(x!!, aparelho.x), parte(y!!, aparelho.y))

    /** A mesma conta do Android, que inclui o último valor no alcance. */
    private fun parte(valor: Int, alcance: IntRange) =
        ((valor - alcance.first).toFloat() / (alcance.last - alcance.first + 1)).coerceIn(0f, 1f)

    private companion object {
        const val FIM = 0
        const val CONJUNTO = 0
        const val PERDEU = 3
        const val TECLA = 1
        const val TOQUE = 330
        const val EIXO = 3
        const val X = 0
        const val Y = 1
        const val VAGA = 47
        const val X_MULTI = 53
        const val Y_MULTI = 54
        const val NUMERO_DO_DEDO = 57
    }
}

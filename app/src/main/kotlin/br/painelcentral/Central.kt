package br.painelcentral

import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/** Conexão USB com a central, no modo acessório do Android. */
object Central : Dialogo.Eventos {
    private const val TAMANHO_LEITURA = 64 * 1024

    private class Conexao(val descritor: ParcelFileDescriptor) {
        val entrada = FileInputStream(descritor.fileDescriptor)
        val saida = FileOutputStream(descritor.fileDescriptor)
    }

    private val travaEscrita = Any()

    @Volatile
    private var conexao: Conexao? = null

    /** Último vídeo pedido pela central; null enquanto ela não pedir. */
    @Volatile
    var pedido: PedidoVideo? = null
        private set

    /** Tela de verdade do celular, deitada. */
    @Volatile
    var telaReal = TelaInformada(1, 1)
        private set

    /** Tela informada na conexão atual ou na última. */
    @Volatile
    var tela = TelaInformada(1, 1)
        private set

    /** Na tela cheia, quantos pontos da esquerda da tela vão para a central; nulo quando vai a tela toda. */
    @Volatile
    var parte: Int? = null
        private set

    /** Vídeo pedido, quando a central mostra a tela virtual; o celular só recebe o toque. */
    @Volatile
    var virtual: PedidoVideo? = null
        private set

    /** Quantas vezes o cabo conectou, para saber quando a conexão é outra. */
    @Volatile
    var conexoes = 0
        private set

    /** A central está mostrando outra coisa, como a câmera de ré. */
    @Volatile
    var pausada = false
        private set

    /** A central perdeu a sequência: mandar uma imagem completa. */
    @Volatile
    var querImagemCompleta = false

    val conectada: Boolean get() = conexao != null

    /** Aberta, mas a central não falou: só recolocar o cabo resolve. */
    @Volatile
    var muda = false
        private set

    @Volatile
    private var recebeu = false

    @Volatile
    private var caiuEm: Long? = null

    /** Há quanto tempo a última conexão caiu; nulo se nenhuma caiu desde que o app abriu. */
    val desdeQueda get() = caiuEm?.let { SystemClock.elapsedRealtime() - it }

    /** Chamado quando uma conexão acaba, de qualquer thread. */
    @Volatile
    var aoCair: (() -> Unit)? = null

    /** Chamado, fora da thread da tela, quando a central recebe a imagem e não a mostra. */
    @Volatile
    var aoNaoMostrar: (() -> Unit)? = null

    @Volatile
    private var inicio: InicioDaCentral? = null

    fun ehCentral(a: UsbAccessory) = a.manufacturer == "AMirroring" && a.model == "com.mirror.hsn"

    @Synchronized
    fun abrir(
        usb: UsbManager, acessorio: UsbAccessory, real: TelaInformada, aoPrender: (semCabo: Boolean) -> Unit, escolher: () -> Cheia,
    ): Boolean {
        if (conectada) return true
        val descritor = try {
            usb.openAccessory(acessorio)
        } catch (e: RuntimeException) {
            Registro.anotar("Erro ao abrir o USB: $e")
            null
        }
        if (descritor == null) {
            Registro.anotar("USB não abriu. O Hi-Link ou outro app pode estar usando a central.")
            return false
        }
        val nova = Conexao(descritor)
        pedido = null
        pausada = false
        querImagemCompleta = false
        telaReal = real
        parte = null
        virtual = null
        muda = false
        recebeu = false
        conexoes++
        inicio = InicioDaCentral(SystemClock.elapsedRealtime())
        conexao = nova
        Registro.anotar("USB aberto: ${acessorio.manufacturer} / ${acessorio.model} / ${acessorio.version}")
        val dialogo = Dialogo({ informar(it, escolher) }, ::enviar, this)
        Thread({ ler(nova, dialogo) }, "central-leitura").start()
        Thread({ vigiar(nova, usb, aoPrender) }, "central-vigia").start()
        return true
    }

    /** Aberta na hora errada, a leitura não acaba nem com o cabo fora: sem isto o app seguiria preso nela. */
    /** Início do envio em curso; nulo quando não há nenhum. */
    @Volatile
    private var enviandoDesde: Long? = null

    private inline fun escrevendo(escrever: () -> Unit) {
        val desde = SystemClock.elapsedRealtime()
        enviandoDesde = desde
        try {
            escrever()
        } finally {
            enviandoDesde = null
            inicio?.enviou(SystemClock.elapsedRealtime() - desde)
        }
    }

    /** O envio em curso não termina mais. */
    private fun envioPreso() = RegrasCabo.presa(enviandoDesde?.let { SystemClock.elapsedRealtime() - it }).also {
        if (it) Registro.anotar("A central parou de receber de vez")
    }

    private fun vigiarInicio() {
        val agora = SystemClock.elapsedRealtime()
        if (inicio?.naoMostra(agora, enviandoDesde?.let { agora - it }) != true) return
        inicio = null
        Registro.anotar("A central ainda estava iniciando e não mostra a imagem")
        aoNaoMostrar?.invoke()
    }

    private fun vigiar(c: Conexao, usb: UsbManager, aoPrender: (semCabo: Boolean) -> Unit) {
        val inicio = SystemClock.elapsedRealtime()
        var ausente = 0
        while (conexao === c) {
            SystemClock.sleep(1000)
            if (conexao !== c) return
            vigiarInicio()
            ausente = if (usb.accessoryList.isNullOrEmpty()) ausente + 1 else 0
            if (ausente >= 2) {
                Registro.anotar("O cabo saiu e a conexão não percebeu")
                return aoPrender(true)
            }
            if (!muda && envioPreso()) {
                muda = true
                aoPrender(false)
            }
            if (!muda && RegrasCabo.muda(SystemClock.elapsedRealtime() - inicio, recebeu)) {
                Registro.anotar("USB aberto, mas a central não respondeu")
                muda = true
                aoPrender(false)
            }
        }
    }

    /** Larga a conexão sem esperar a leitura, que pode estar presa. */
    fun abandonar() {
        conexao?.let(::fechar)
    }

    private fun informar(pedido: PedidoVideo, escolher: () -> Cheia): TelaInformada {
        val largura = RegrasJanela.largura(telaReal, pedido)
        val cheia = if (largura == null) Cheia.NAO else escolher()
        parte = if (cheia == Cheia.JANELA) largura else null
        virtual = if (cheia == Cheia.VIRTUAL) pedido else null
        return RegrasToque.informada(telaReal, if (cheia == Cheia.NAO) null else largura).also { tela = it }
    }

    private fun ler(c: Conexao, dialogo: Dialogo) {
        val dados = ByteArray(TAMANHO_LEITURA)
        try {
            while (conexao === c) {
                val n = c.entrada.read(dados)
                if (n < 0) break
                recebeu = true
                inicio?.respondeu(SystemClock.elapsedRealtime())
                muda = false
                dialogo.receber(dados, n)
            }
        } catch (e: IOException) {
            Registro.anotar("Cabo encerrado: ${e.message}")
        } finally {
            fechar(c)
        }
    }

    @Throws(IOException::class)
    fun enviar(dados: ByteArray) {
        val c = conexao ?: throw IOException("central desconectada")
        synchronized(travaEscrita) { escrevendo { c.saida.write(dados) } }
    }

    @Synchronized
    private fun fechar(c: Conexao) {
        if (conexao !== c) return
        conexao = null
        caiuEm = SystemClock.elapsedRealtime()
        muda = false
        pedido = null
        parte = null
        virtual = null
        runCatching { c.descritor.close() }
        Registro.anotar("Central desconectada")
        aoCair?.invoke()
    }

    override fun aoPedirVideo(pedido: PedidoVideo) {
        pausada = false
        querImagemCompleta = true
        this.pedido = pedido
    }

    override fun aoPausar(pausado: Boolean) {
        if (pausado != pausada) Registro.anotar(if (pausado) "Central pausou o vídeo" else "Central retomou o vídeo")
        if (!pausado) querImagemCompleta = true
        pausada = pausado
    }

    override fun aoRegistrar(texto: String) = Registro.anotar(texto)
}

package br.painelcentral

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.Executors

/** Acesso separado do da música, desligado até a pessoa pedir: só ele recebe notificações, e só as do WhatsApp contam. */
class LeitorMensagens : NotificationListenerService() {
    override fun onListenerConnected() {
        Mensagens.leitor = this
        Mensagens.lerAsQueEsperam()
    }

    override fun onListenerDisconnected() {
        if (Mensagens.leitor === this) Mensagens.leitor = null
        if (!Mensagens.permitido(this)) Mensagens.desligar()
    }

    override fun onNotificationPosted(nova: StatusBarNotification) = Mensagens.chegou(nova)
    override fun onNotificationRemoved(saiu: StatusBarNotification) = Mensagens.saiu(saiu)
}

enum class EstadoResposta(val texto: String) {
    ENTREGUE("Entregue ao WhatsApp"),
    ENVIADA("Enviada"),
    FALHOU("Não foi enviada"),
}

/** Mensagens que chegam com o painel em tela cheia na central. Nada é gravado. Usar só na thread principal. */
object Mensagens {
    var leitor: LeitorMensagens? = null
    private var caixa: CaixaMensagens? = null

    /** A central mostra o painel em tela cheia. Sem ela, a [caixa] pode estar só esperando o cabo voltar. */
    private var naTela = false
    private val principal = Handler(Looper.getMainLooper())
    private val apagar = Runnable { esquecer() }
    private var soltaEm = 0L

    /** A última notificação de cada conversa: é dela que sai a resposta. */
    private val notificacoes = mutableMapOf<String, StatusBarNotification>()

    /** Chamado quando chega ou sai mensagem; verdadeiro se há uma nova. */
    var aoMudar: ((Boolean) -> Unit)? = null

    /** A conversa desta chave foi tocada na lista. */
    var aoAbrir: ((String) -> Unit)? = null

    /** A lista está na tela da central: a cópia do diagnóstico para. */
    var listaAberta = false
        set(valor) {
            if (field == valor) return
            field = valor
            aoMudar?.invoke(false)
        }

    var aberta: Conversa? = null
        private set
    var pendente: RespostaPendente? = null
        private set

    /** O que aconteceu com a última resposta do cartão aberto. */
    var resposta: EstadoResposta? = null
        private set
    private var fraseEntregue: String? = null

    /** Chegaram com o cartão aberto, e a pessoa ainda não tocou nele depois disso. */
    private var semVer = emptySet<Marca>()

    /** Última chegada com a central mostrando a tela do próprio celular, onde o Android mostra o aviso dele. */
    private var chegouSemTela: Long? = null

    val pendentes get() = caixa?.takeIf { naTela }?.pendentes.orEmpty()
    val lista get() = caixa?.takeIf { naTela }?.lista.orEmpty()

    /** Ler as mensagens de uma notificação só existe do Android 11 em diante. */
    val existe get() = Build.VERSION.SDK_INT >= 30

    fun permitido(contexto: Context) = Build.VERSION.SDK_INT >= 30 &&
        contexto.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(componente(contexto))

    fun componente(contexto: Context) = ComponentName(contexto, LeitorMensagens::class.java)

    /** A tela cheia começou: só vale o que chegar daqui em diante, ou desde antes de uma queda curta do cabo. */
    fun comecar() {
        if (naTela) return
        naTela = true
        principal.removeCallbacks(apagar)
        pedidos = 0
        parado = null
        // O relógio de [apagar] para com o celular dormindo.
        if (caixa != null && !RegrasMensagens.quedaCurta(soltaEm, SystemClock.elapsedRealtime())) esquecer()
        if (caixa != null) return
        caixa = CaixaMensagens(System.currentTimeMillis())
        marcarAntigas()
    }

    /** A central saiu: as conversas esperam um pouco ela voltar, sem aparecer em lugar nenhum. */
    fun soltar() {
        if (!naTela) return
        devolver()
        naTela = false
        soltaEm = SystemClock.elapsedRealtime()
        listaAberta = false
        principal.postDelayed(apagar, RegrasMensagens.QUEDA_MS)
    }

    fun marcarAntigas() {
        val atual = caixa ?: return
        for (antiga in runCatching { leitor?.activeNotifications }.getOrNull().orEmpty()) ler(antiga)?.let { atual.jaEstava(it, antiga.postTime) }
    }

    /** O leitor ligou com o cabo já conectado: o que chegou enquanto ele estava parado ainda avisa. */
    fun lerAsQueEsperam() {
        if (caixa == null) return
        marcarAntigas()
        runCatching { leitor?.activeNotifications }.getOrNull().orEmpty().sortedBy { it.postTime }.forEach(::chegou)
    }

    /** Desde quando o leitor está parado, ou o último pedido para ligá-lo. */
    private var parado: Long? = null
    private var pedidos = 0

    /** Ligar e desligar o acesso, um de cada vez e na ordem: senão religar poderia desfazer o "desligar" da pessoa. */
    private val fila = Executors.newSingleThreadExecutor()

    @Volatile
    private var desligadoPelaPessoa = false

    /** A pessoa mudou o acesso nos Ajustes. [aoAcabar] vem fora da thread da tela. */
    fun mudarAcesso(ligar: Boolean, aoAcabar: (aceito: Boolean) -> Unit) {
        desligadoPelaPessoa = !ligar
        fila.execute {
            val deu = Ajudante.acessoMensagens(ligar)
            if (!deu) desligadoPelaPessoa = false
            aoAcabar(deu)
        }
    }

    /**
     * Reiniciado o app, a MIUI recusa ligar o leitor, e o acesso segue "permitido" sem receber nada. Permitir de novo,
     * pelo ajudante e com o app aberto, o liga.
     */
    fun religarSeFaltar(contexto: Context, agora: Long, aoPedir: (aceito: Boolean) -> Unit) {
        if (leitor != null) {
            parado = null
            return
        }
        val desde = parado ?: agora.also { parado = it }
        if (!RegrasMensagens.religar(agora, desde, pedidos)) return
        parado = agora
        if (desligadoPelaPessoa || !permitido(contexto)) return
        pedidos++
        fila.execute { if (!desligadoPelaPessoa) aoPedir(Ajudante.acessoMensagens(true)) }
    }

    /** O acesso foi desligado: nada do que esperava continua à mostra. */
    fun desligar() {
        if (caixa == null) return
        fechar()
        notificacoes.clear()
        caixa = if (naTela) CaixaMensagens(System.currentTimeMillis()) else null
        aoMudar?.invoke(false)
    }

    private fun esquecer() {
        fechar()
        caixa = null
        notificacoes.clear()
    }

    fun chegou(nova: StatusBarNotification) {
        if (nova.packageName != RegrasMensagens.PACOTE) return
        if (!naTela) {
            chegouSemTela = SystemClock.uptimeMillis()
            aoMudar?.invoke(false)
        }
        val atual = caixa ?: return
        val aviso = ler(nova) ?: return
        notificacoes[aviso.chave] = nova
        val daAberta = aberta?.chave == aviso.chave
        val temNova = atual.chegou(aviso)
        if (daAberta) acompanhar(aviso, temNova)
        if (naTela) aoMudar?.invoke(temNova)
    }

    private fun acompanhar(aviso: AvisoLido, temNova: Boolean) {
        val antes = aberta ?: return
        val mais = if (temNova) caixa?.ver(aviso.chave)?.mensagens.orEmpty() else emptyList()
        val depois = RegrasMensagens.atualizar(antes, aviso)
        aberta = depois.copy(mensagens = depois.mensagens + mais)
        semVer = semVer + mais.map { it.marca }
        semNotificacao = false
        if (fraseEntregue?.let { RegrasMensagens.confirma(aviso, it) } == true) resposta = EstadoResposta.ENVIADA
    }

    fun saiu(antiga: StatusBarNotification) {
        if (aberta?.chave == antiga.key) {
            semVer = emptySet()
            if (aberta?.inteira == true) semNotificacao = true
        }
        if (caixa?.saiu(antiga.key) == true) aoMudar?.invoke(false)
    }

    /** O Android mostra o aviso do WhatsApp na tela do celular por alguns segundos, e no modo com faixas a central a mostra. */
    fun avisoDoAndroidNaCentral(agora: Long) = chegouSemTela?.let { agora - it < AVISO_DO_ANDROID_MS } == true

    /** Pela lista vem a conversa pedida, inteira; pelo aviso, sem [chave], o que falta ver da que chegou por último. */
    fun abrir(chave: String? = null): Conversa? {
        val qual = chave ?: pendentes.firstOrNull()?.chave ?: return null
        fechar()
        aberta = caixa?.ver(qual, inteira = chave != null)
        semNotificacao = chave != null && !noCelular(chave)
        return aberta
    }

    /** Aberta pela lista, e a notificação já saiu do celular ou saiu com o cartão aberto: não se responde mais por ela. */
    private var semNotificacao = false

    private fun noCelular(chave: String) = runCatching { leitor?.activeNotifications }.getOrNull().orEmpty().any { it.key == chave }

    /** Fechar também cancela a resposta que ainda não saiu. */
    fun fechar() {
        cancelar()
        aberta = null
        resposta = null
        fraseEntregue = null
        semVer = emptySet()
    }

    /** A pessoa tocou no cartão: o que ele mostra foi visto. */
    fun tocado() {
        semVer = emptySet()
    }

    /** Fecha sem a pessoa pedir. */
    fun devolver() {
        aberta?.let {
            val voltam = RegrasMensagens.voltam(it, semVer)
            if (voltam.isNotEmpty()) caixa?.devolver(it.copy(mensagens = voltam))
        }
        fechar()
    }

    fun podeResponder() = !semNotificacao && aberta?.let { acaoDe(it) } != null

    fun responder(frase: String) {
        val conversa = aberta ?: return
        if (pendente != null) return
        resposta = null
        fraseEntregue = null
        pendente = RespostaPendente(conversa.chave, frase, SystemClock.uptimeMillis())
    }

    fun cancelar() {
        pendente?.cancelar()
        pendente = null
    }

    /** Manda a resposta quando o tempo de cancelar acaba; verdadeiro se ela saiu agora. */
    fun passo(contexto: Context, agora: Long): Boolean {
        val vez = pendente ?: return false
        if (!vez.sair(agora)) return false
        pendente = null
        val conversa = aberta?.takeIf { it.chave == vez.chave }
        val deu = conversa != null && mandar(contexto, conversa, vez.frase)
        if (deu) {
            fraseEntregue = vez.frase
        }
        resposta = if (deu) EstadoResposta.ENTREGUE else EstadoResposta.FALHOU
        return true
    }

    private fun mandar(contexto: Context, conversa: Conversa, frase: String): Boolean {
        if (semNotificacao) return false
        val acao = acaoDe(conversa) ?: return false
        val campos = acao.remoteInputs
        val textos = Bundle().apply { campos.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, frase) } }
        val dados = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        RemoteInput.addResultsToIntent(campos, dados, textos)
        if (Build.VERSION.SDK_INT >= 28) RemoteInput.setResultsSource(dados, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return try {
            acao.actionIntent.send(contexto, 0, dados)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    /** A notificação guardada por esta chave precisa ainda ser da pessoa que o cartão mostra. */
    private fun acaoDe(conversa: Conversa): Notification.Action? {
        val guardada = notificacoes[conversa.chave] ?: return null
        val nome = ler(guardada)?.linhas?.mapNotNull { it.quem }?.distinct()?.singleOrNull()
        if (nome?.trim() != conversa.nome) return null
        return guardada.notification.actions?.firstOrNull { acao -> acao.remoteInputs?.any { it.allowFreeFormInput } == true }
    }

    @Suppress("DEPRECATION")
    private fun ler(lida: StatusBarNotification): AvisoLido? {
        if (lida.packageName != RegrasMensagens.PACOTE || Build.VERSION.SDK_INT < 30) return null
        val extras = lida.notification.extras
        val cruas = extras.getParcelableArray(Notification.EXTRA_MESSAGES) as Array<Parcelable>? ?: return null
        val eu = extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
        val avisos = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
        return AvisoLido(
            chave = lida.key,
            pacote = lida.packageName,
            grupo = if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) {
                extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
            } else {
                null
            },
            tituloDaConversa = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            resumo = lida.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            continua = lida.notification.flags and avisos != 0 || lida.notification.category == Notification.CATEGORY_CALL,
            linhas = Notification.MessagingStyle.Message.getMessagesFromBundleArray(cruas).map {
                val quem = it.senderPerson?.takeUnless { p -> eu != null && p.name?.toString() == eu.name?.toString() }
                LinhaLida(quem?.name?.toString(), it.text?.toString().orEmpty(), it.timestamp, it.dataMimeType, it.dataUri?.toString())
            },
        )
    }

    private const val AVISO_DO_ANDROID_MS = 10_000L
}

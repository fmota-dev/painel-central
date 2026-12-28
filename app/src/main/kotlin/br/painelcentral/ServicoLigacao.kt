package br.painelcentral

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import java.util.Locale
import kotlin.concurrent.thread

/**
 * O Android liga este serviço a cada chamada do telefone, com a permissão que só o PC dá. Ele só repassa às
 * [Ligacoes]; o app de telefone do celular continua no comando do resto.
 */
class ServicoLigacao : InCallService() {
    override fun onCreate() {
        super.onCreate()
        Ligacoes.servico = this
    }

    override fun onCallAdded(chamada: Call) = Ligacoes.chegou(chamada)
    override fun onCallRemoved(chamada: Call) = Ligacoes.saiu(chamada)

    @Deprecated("O substituto só existe do Android 14 em diante")
    override fun onCallAudioStateChanged(som: CallAudioState) = Ligacoes.mudouSom(som.route == CallAudioState.ROUTE_SPEAKER)

    @Suppress("DEPRECATION")
    fun som(vivaVoz: Boolean) =
        setAudioRoute(if (vivaVoz) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)

    override fun onDestroy() {
        if (Ligacoes.servico === this) Ligacoes.acabou()
        super.onDestroy()
    }
}

/** Chamadas do telefone agora, e o que a faixa pode fazer com cada uma. Usar só na thread principal. */
object Ligacoes {
    private class Viva(val id: Int, val chamada: Call) {
        var nome: String? = null
        var procurado = false

        /** Som escolhido ao atender: o Android só o aceita com a chamada ativa. */
        var vivaVozAoAtender: Boolean? = null
    }

    private val vivas = mutableListOf<Viva>()
    private var proxima = 1
    private val principal = Handler(Looper.getMainLooper())

    var servico: ServicoLigacao? = null
    var vivaVoz = false
        private set
    private var ligadoPorNos = false

    /** Chamado quando uma chamada chega, muda ou acaba, e quando o som muda. */
    var aoMudar: (() -> Unit)? = null

    private val ouvinte = object : Call.Callback() {
        override fun onStateChanged(chamada: Call, estado: Int) {
            vivas.find { it.chamada === chamada }?.let(::aplicarSom)
            avisar()
        }

        override fun onDetailsChanged(chamada: Call, detalhes: Call.Details) = avisar()
        override fun onParentChanged(chamada: Call, conferencia: Call?) = avisar()
    }

    fun chegou(chamada: Call) {
        vivas += Viva(proxima++, chamada)
        chamada.registerCallback(ouvinte)
        avisar()
    }

    fun saiu(chamada: Call) {
        chamada.unregisterCallback(ouvinte)
        vivas.removeAll { it.chamada === chamada }
        avisar()
    }

    fun mudouSom(novo: Boolean) {
        vivaVoz = novo
        avisar()
    }

    fun acabou() {
        servico = null
        vivas.clear()
        vivaVoz = false
        ligadoPorNos = false
        avisar()
    }

    private fun avisar() {
        aoMudar?.invoke()
    }

    /** A chamada que a faixa deve mostrar. */
    fun daFaixa() = RegrasLigacao.escolher(vivas.mapNotNull(::ver))

    private fun ver(viva: Viva): Chamada? {
        val detalhes = viva.chamada.details ?: return null
        val deOutroApp = detalhes.hasProperty(Call.Details.PROPERTY_SELF_MANAGED)
        if (!RegrasLigacao.conta(deOutroApp, viva.chamada.parent != null)) return null
        return Chamada(viva.id, estado(viva.chamada) ?: return null, numero(detalhes), viva.nome)
    }

    @Suppress("DEPRECATION") // O substituto só existe do Android 12 em diante.
    private fun estado(chamada: Call) = when (chamada.state) {
        Call.STATE_RINGING -> EstadoChamada.TOCANDO
        Call.STATE_CONNECTING, Call.STATE_DIALING -> EstadoChamada.CHAMANDO
        Call.STATE_ACTIVE -> EstadoChamada.ATIVA
        Call.STATE_HOLDING -> EstadoChamada.ESPERA
        else -> null
    }

    private fun numero(detalhes: Call.Details): String? {
        if (detalhes.handlePresentation != TelecomManager.PRESENTATION_ALLOWED) return null
        val cru = detalhes.handle?.schemeSpecificPart?.takeIf(String::isNotBlank) ?: return null
        return PhoneNumberUtils.formatNumber(cru, Locale.getDefault().country) ?: cru
    }

    /** O Android não manda o nome dos contatos; o ajudante o acha pelo número. Sem resposta, fica o número. */
    fun procurarNomes() {
        if (!Ajudante.vivo) return
        for (viva in vivas) {
            if (viva.procurado) continue
            viva.procurado = true
            val numero = viva.chamada.details?.let(::numero) ?: continue
            thread(name = "ligacao-nome") {
                val nome = Ajudante.nome(numero) ?: return@thread
                principal.post {
                    viva.nome = nome
                    avisar()
                }
            }
        }
    }

    /** Age só sobre a chamada que estava escrita na faixa. */
    fun agir(id: Int, botao: BotaoLigacao) {
        val viva = vivas.find { it.id == id } ?: return
        when (botao) {
            BotaoLigacao.ATENDER_VIVA_VOZ -> atender(viva, true)
            BotaoLigacao.ATENDER_NO_CELULAR -> atender(viva, false)
            BotaoLigacao.RECUSAR -> viva.chamada.reject(false, null)
            BotaoLigacao.VIVA_VOZ -> pedirSom(!vivaVoz)
            BotaoLigacao.RETOMAR -> viva.chamada.unhold()
            BotaoLigacao.DESLIGAR -> viva.chamada.disconnect()
        }
    }

    private fun atender(viva: Viva, vivaVoz: Boolean) {
        viva.vivaVozAoAtender = vivaVoz
        viva.chamada.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    private fun aplicarSom(viva: Viva) {
        val escolhido = viva.vivaVozAoAtender ?: return
        if (estado(viva.chamada) != EstadoChamada.ATIVA) return
        viva.vivaVozAoAtender = null
        pedirSom(escolhido)
    }

    private fun pedirSom(comVivaVoz: Boolean) {
        ligadoPorNos = comVivaVoz
        servico?.som(comVivaVoz)
    }

    /** O cabo saiu: a ligação segue no ouvido, no celular, tenha o viva-voz sido ligado aqui ou no Telefone. */
    fun largarSom() {
        for (viva in vivas) if (viva.vivaVozAoAtender == true) viva.vivaVozAoAtender = false
        if (vivaVoz || ligadoPorNos) pedirSom(false)
    }

    /**
     * Se o app cai ou reinicia numa chamada, o Android não volta a ligar o serviço até a próxima. Desligar e ligar o
     * serviço no próprio app o convence a entregar as chamadas de novo.
     */
    fun religarSeFaltar(contexto: Context) {
        val som = contexto.getSystemService(AudioManager::class.java)
        // Um tempo para a chamada que acabou de chegar vir pelo caminho normal.
        principal.postDelayed({
            if (servico == null && RegrasLigacao.emChamada(som.mode)) {
                habilitar(contexto, false)
                principal.postDelayed({ habilitar(contexto, true) }, ESPERA_RELIGAR_MS)
            }
        }, ESPERA_RELIGAR_MS)
    }

    /** O app pode ter morrido com o serviço desligado por [religarSeFaltar]: sem isto, nenhuma ligação apareceria mais. */
    fun habilitar(contexto: Context) = habilitar(contexto, true)

    private fun habilitar(contexto: Context, sim: Boolean) {
        val qual = ComponentName(contexto, ServicoLigacao::class.java)
        val estado = if (sim) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val pacotes = contexto.packageManager
        if (pacotes.getComponentEnabledSetting(qual) == estado) return
        pacotes.setComponentEnabledSetting(qual, estado, PackageManager.DONT_KILL_APP)
    }

    private const val ESPERA_RELIGAR_MS = 1000L
}

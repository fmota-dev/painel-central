package br.painelcentral

/** App que atende ao pedido de câmera. */
data class AppCamera(val pacote: String, val tela: String, val veioComOCelular: Boolean)

/** Quando abrir e quando dar por fechada a câmera do celular, sem depender do Android. */
object RegrasCamera {
    /** Perguntas de permissão da própria câmera, no Android comum e na MIUI. */
    private val PERGUNTAS = setOf(
        "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.lbe.security.miui",
    )

    /** Com mais de uma instalada, o Android perguntaria qual abrir: vale a que veio com o celular. */
    fun escolher(apps: List<AppCamera>) = apps.firstOrNull { it.veioComOCelular } ?: apps.firstOrNull()

    /** O toque da central chega à mesma tela do celular, e nunca é para o botão desenhado nela. */
    fun noBotao(daCentral: Boolean, botao: Caixa?, x: Float, y: Float) = !daCentral && botao?.contem(x, y) == true

    fun ehPergunta(pacote: String?) = pacote in PERGUNTAS
}

/** Acompanha a câmera aberta. Um por abertura. */
class VigiaCamera(private val camera: String, private val painel: String, private val aberta: Long) {
    private var apareceu = false
    private var foraSeguidas = 0

    /** Verdadeiro quando é hora de devolver a trava. [naFrente] nulo é leitura que falhou. */
    fun acabou(agora: Long, naFrente: String?): Boolean {
        if (naFrente == camera) {
            apareceu = true
            foraSeguidas = 0
            return false
        }
        if (RegrasCamera.ehPergunta(naFrente)) {
            foraSeguidas = 0
            return false
        }
        // Antes de a câmera aparecer quem está na frente é o painel; outro app ali é a pessoa que já saiu dela.
        if (!apareceu && (naFrente == null || naFrente == painel)) return agora - aberta >= ABRIR_MS
        // Uma leitura só pode cair no meio de uma troca de tela da própria câmera.
        return ++foraSeguidas >= FORA
    }

    companion object {
        const val PASSO_MS = 500L
        const val ABRIR_MS = 5_000L
        private const val FORA = 2
    }
}

package br.painelcentral

import android.content.Context

/** Cores de lataria. O tom da tela é aproximado: tinta metálica não tem valor oficial em RGB. */
enum class CorCarro(val nome: String, val cor: Int) {
    /** A cor inicial. */
    DOURADO("Dourado Poente", 0xFF938A78.toInt()),
    BRANCO("Branco", 0xFFDFE4E9.toInt()),
    PRATA("Prata", 0xFFA9B1B9.toInt()),
    CINZA("Cinza", 0xFF666E77.toInt()),
    PRETO("Preto", 0xFF33373D.toInt()),
    VERMELHO("Vermelho", 0xFFB3232C.toInt()),
    AZUL("Azul", 0xFF2C5FA5.toInt());

    companion object {
        /** Lataria de cor própria: só o matiz é livre, para o carro continuar visível em qualquer tema. */
        fun propria(matiz: Int) = RegrasTema.hsl(matiz, 0.5f, 0.5f)

        /** Cor gravada no celular; sem nada gravado, ou com um nome desconhecido, o dourado. Nulo é a cor própria. */
        fun gravada(nome: String?): CorCarro? = if (nome == PROPRIA) null else entries.find { it.name == nome } ?: DOURADO

        const val PROPRIA = "PROPRIA"
    }
}

/** Cor do carro em uso, guardada no celular e independente do tema. [pronta] nula é a cor própria. */
object CarroAtual {
    private const val NOME = "carro"
    private const val MATIZ = "carroMatiz"
    private const val ANIMACOES = "animacoes"

    var pronta: CorCarro? = CorCarro.DOURADO
        private set
    var matiz = 150
        private set

    /** A pista corre com a velocidade na tela inicial da central. */
    var animado = true
        private set

    val cor: Int get() = pronta?.cor ?: CorCarro.propria(matiz)

    fun carregar(contexto: Context) {
        val salvo = preferencias(contexto)
        pronta = CorCarro.gravada(salvo.getString(NOME, null))
        matiz = salvo.getInt(MATIZ, matiz).coerceIn(0, 360)
        animado = salvo.getBoolean(ANIMACOES, true)
    }

    fun animar(contexto: Context, sim: Boolean) {
        animado = sim
        preferencias(contexto).edit().putBoolean(ANIMACOES, sim).apply()
    }

    fun escolher(contexto: Context, nova: CorCarro?) {
        pronta = nova
        preferencias(contexto).edit().putString(NOME, nova?.name ?: CorCarro.PROPRIA).putInt(MATIZ, matiz).apply()
    }

    fun criar(contexto: Context, novoMatiz: Int) {
        matiz = novoMatiz.coerceIn(0, 360)
        escolher(contexto, null)
    }

    /** O carro, de costas; vidro, lanternas, rodas e placa ficam como são em qualquer cor. */
    fun desenho(contexto: Context, lataria: Int = cor) = CarroGirado(contexto, lataria)

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}

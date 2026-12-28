package br.painelcentral

import android.content.Context

/** Os lugares que o mapa sem rota pode mostrar. [especies] são os nomes deles no mapa do celular; [um] serve ao que não tem nome. */
enum class TipoNoMapa(val nome: String, val um: String, val icone: Int, val cor: Int, vararg val especies: String) {
    POSTOS("Postos", "Posto", R.drawable.lugar_posto, 0xFFC2410C.toInt(), "fuel"),
    HOSPITAIS("Hospitais", "Hospital", R.drawable.lugar_hospital, 0xFFC81E3A.toInt(), "hospital"),
    FARMACIAS("Farmácias", "Farmácia", R.drawable.lugar_farmacia, 0xFF15803D.toInt(), "pharmacy"),
    SHOPPINGS("Shoppings", "Shopping", R.drawable.lugar_shopping, 0xFFBE185D.toInt(), "mall"),
    MERCADOS("Mercados", "Mercado", R.drawable.lugar_mercado, 0xFF0F766E.toInt(), "supermarket"),
    POLICIA("Polícia", "Polícia", R.drawable.lugar_policia, 0xFF1E40AF.toInt(), "police"),
    RESTAURANTES("Restaurantes", "Restaurante", R.drawable.lugar_restaurante, 0xFF92400E.toInt(), "restaurant", "fast_food"),
    BANCOS("Bancos", "Banco", R.drawable.lugar_banco, 0xFF475569.toInt(), "bank"),
    HOTEIS("Hotéis", "Hotel", R.drawable.lugar_hotel, 0xFF6D28D9.toInt(), "hotel");

    val imagem get() = "lugar-$name"

    companion object {
        val DE_INICIO = setOf(POSTOS, HOSPITAIS, SHOPPINGS)

        /** O mapa traz alguns shoppings como prédio comercial: nestas espécies, é o nome que diz se é shopping. */
        val PREDIOS = listOf("commercial", "retail", "yes")
        const val NOME_DE_SHOPPING = "Shopping"

        fun de(especie: String?, nome: String? = null) =
            if (especie in PREDIOS && nome?.contains(NOME_DE_SHOPPING) == true) SHOPPINGS else entries.find { especie in it.especies }

        /** Nulo é quem nunca escolheu; vazio, quem escolheu nenhum. */
        fun ler(texto: String?) = if (texto == null) DE_INICIO else texto.split(',').mapNotNull { nome -> entries.find { it.name == nome } }.toSet()
        fun texto(quais: Set<TipoNoMapa>) = quais.joinToString(",") { it.name }
    }
}

/** Um ícone do mapa em que a pessoa tocou ou, sem [tipo], o ponto em que ela segurou o dedo. */
data class LugarNoMapa(val tipo: TipoNoMapa?, val nome: String, val lugar: Lugar) {
    fun detalhe(daqui: Lugar?) = listOfNotNull(tipo?.um ?: "Ponto no mapa".takeIf { daqui == null }, daqui?.let { "${TextosGps.quilometros(Terra.metros(it, lugar))} km" }).joinToString(" · ")
}

/** O que a pessoa marcou na legenda. */
class LegendaGuardada(contexto: Context) {
    private val preferencias = contexto.getSharedPreferences("gps", Context.MODE_PRIVATE)
    var quais = TipoNoMapa.ler(preferencias.getString(LEGENDA, null))
        private set

    fun alternar(tipo: TipoNoMapa) {
        quais = if (tipo in quais) quais - tipo else quais + tipo
        preferencias.edit().putString(LEGENDA, TipoNoMapa.texto(quais)).apply()
    }

    private companion object {
        const val LEGENDA = "legenda"
    }
}

package br.painelcentral

import java.io.File

/** Cores e camadas do mapa do GPS, nas medidas do desenho aprovado. Os dados são do Protomaps, sobre o OpenStreetMap. */
object EstiloMapa {
    const val ROTA = "rota"
    const val OUTRA = "outra"
    const val LENTO = "lento"
    const val COR_LENTO = "#f29a1f"
    const val COR_PARADO = "#e5342b"
    const val PARTIDA = "partida"
    const val CHEGADA = "chegada"
    const val PARADAS = "paradas"
    const val LUGARES = "lugares"
    const val AVISOS = "avisos"
    const val RADAR = "aviso-radar"
    const val LOMBADA = "aviso-lombada"

    /** A espécie de cada lugar, com a regra de [TipoNoMapa.de]. */
    private val especie = """["case",["all",["match",["get","kind"],[${TipoNoMapa.PREDIOS.joinToString(",") { "\"$it\"" }}],true,false],""" +
        """["in","${TipoNoMapa.NOME_DE_SHOPPING}",["coalesce",["get","name"],""]]],"${TipoNoMapa.SHOPPINGS.especies[0]}",["to-string",["get","kind"]]]"""

    /** Os ícones dos lugares: de mais longe, eles se amontoariam. Começa escondida; a tela diz quais e quando. */
    private val lugares = """{"id":"$LUGARES","type":"symbol","source":"mapa","source-layer":"pois","minzoom":14,"layout":{"visibility":"none","icon-padding":4,""" +
        """"icon-image":["match",$especie,${TipoNoMapa.entries.joinToString(",") { t -> t.especies.joinToString(",", "[", "]") { "\"$it\"" } + ",\"${t.imagem}\"" }},""]}}"""

    fun quais(tipos: Set<TipoNoMapa>) = tipos.flatMap { it.especies.toList() }.joinToString(",", """["match",$especie,[""", """],true,false]""") { "\"$it\"" }

    private class Cores(val fundo: String, val agua: String, val verde: String, val rua: String, val bordaRua: String, val avenida: String, val bordaAvenida: String, val nome: String, val halo: String, val bordaRota: String, val outra: String)

    /**
     * Os matizes do tema claro do Waze, mais escuros: os tons dele, medidos nos prints da loja, ficaram esbranquiçados na tela do
     * carro (2026-12-26). A borda não aparece, como lá.
     */
    private val DIA = Cores("#e6e9ee", "#7ad3f0", "#9be3b9", "#adb2bb", "#e6e9ee", "#7f8692", "#e6e9ee", "#1f2428", "#f4f6f8", "#1f1a4d", "#8a7bdb")
    private const val ROTA_DIA = "#5133d1"
    private const val ROTA_NOITE = "#5aa8ff"

    /** À noite, a cor do tema; se ela puxa para o vermelho ou o laranja, azul, porque pareceria trânsito parado ou lento. */
    fun corDaRota(claro: Boolean, destaque: Int) = when {
        claro -> ROTA_DIA
        destaque shr 16 and 0xFF > destaque and 0xFF -> ROTA_NOITE
        else -> cor(destaque)
    }

    private val NOITE = Cores("#0a1526", "#0b3d66", "#14402f", "#31456a", "#0a1526", "#486188", "#0a1526", "#f2f7ff", "#0a1526", "#04101f", "#7f93b5")

    private fun largura(de: Double, ate: Int) = """["interpolate",["exponential",1.6],["zoom"],10,$de,18,$ate]"""

    /**
     * Em metros quase fixos em qualquer zoom. Com a mão única a 6 m, as duas mãos de uma avenida aparecem separadas em 9 de
     * cada 10 quilômetros de uma capital brasileira: elas ficam de 7 a 15 m uma da outra (medido no OpenStreetMap).
     */
    private fun larguraAvenida(dupla: Int, unica: Int) =
        """["interpolate",["exponential",2],["zoom"],10,1,18,["match",["get","oneway"],"yes",$unica,$dupla]]"""
    private const val PEQUENAS = """["match",["get","kind"],["minor_road","other"],true,false]"""
    private const val GRANDES = """["match",["get","kind"],["highway","major_road"],true,false]"""

    /** A faixa de ônibus corre por dentro da avenida, e o nome dela escondia o da rua em que se está. */
    private fun semOnibus(quais: String) = """["all",$quais,["!",["in","Exclusivo de Ônibus",["coalesce",["get","name"],""]]]]"""
    /** Quanto a beirada de cada linha se desfaz, em pontos do desenho: sem isto, com o mapa inclinado, ela fica em degraus. */
    private const val SUAVE = 0.8
    private const val PONTAS = """"layout":{"line-cap":"round","line-join":"round"}"""

    private fun via(id: String, quais: String, cor: String, largura: String, desde: Int = 0) =
        """{"id":"$id","type":"line","source":"mapa","source-layer":"roads","minzoom":$desde,"filter":$quais,$PONTAS,"paint":{"line-color":"$cor","line-width":$largura,"line-blur":$SUAVE}}"""

    private fun linha(id: String, fonte: String, cor: String, largura: String) =
        """{"id":"$id","type":"line","source":"$fonte",$PONTAS,"paint":{"line-color":$cor,"line-width":$largura,"line-blur":$SUAVE}}"""

    private fun nomes(id: String, camada: String, quais: String, tamanho: Int, letra: String, naLinha: Boolean, desde: Int, ate: Int, c: Cores): String {
        val lugar = if (naLinha) """"symbol-placement":"line","symbol-spacing":420,"text-max-angle":30,""" else ""
        return """{"id":"$id","type":"symbol","source":"mapa","source-layer":"$camada","minzoom":$desde,"maxzoom":$ate,"filter":$quais,""" +
            """"layout":{$lugar"text-field":["get","name"],"text-font":["$letra"],"text-size":$tamanho},""" +
            """"paint":{"text-color":"${c.nome}","text-halo-color":"${c.halo}","text-halo-width":3,"text-halo-blur":1}}"""
    }

    private fun vazia(nome: String) = """"$nome":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}"""

    fun cor(argb: Int) = "#%06x".format(argb and 0xFFFFFF)

    /** [texto] e [placa] são as cores do tema; a imagem [CHEGADA] é posta no mapa por quem o monta. */
    fun json(mapa: File, claro: Boolean, destaque: Int, texto: Int, placa: Int): String {
        val c = if (claro) DIA else NOITE
        val camadas = listOf(
            """{"id":"fundo","type":"background","paint":{"background-color":"${c.fundo}"}}""",
            """{"id":"verde","type":"fill","source":"mapa","source-layer":"landuse","filter":["match",["get","kind"],["park","forest","wood","grass","nature_reserve"],true,false],"paint":{"fill-color":"${c.verde}"}}""",
            """{"id":"agua","type":"fill","source":"mapa","source-layer":"water","paint":{"fill-color":"${c.agua}"}}""",
            via("borda-rua", PEQUENAS, c.bordaRua, largura(.5, 16), 13), via("borda-avenida", GRANDES, c.bordaAvenida, larguraAvenida(36, 21)),
            via("rua", PEQUENAS, c.rua, largura(.3, 13), 13), via("avenida", GRANDES, c.avenida, larguraAvenida(32, 19)),
            linha(OUTRA, OUTRA, "\"${c.outra}\"", "9"),
            linha("borda-rota", ROTA, "\"${c.bordaRota}\"", largura(8.0, 26)), linha(ROTA, ROTA, "\"${corDaRota(claro, destaque)}\"", largura(5.5, 19)),
            linha(LENTO, LENTO, """["get","cor"]""", largura(5.5, 19)),
            nomes("nome-avenida", "roads", semOnibus(GRANDES), 25, "Noto Sans Medium", true, 12, 24, c),
            nomes("nome-rua", "roads", semOnibus(PEQUENAS), 21, "Noto Sans Regular", true, 16, 24, c),
            nomes("nome-bairro", "places", """["has","name"]""", 22, "Noto Sans Regular", false, 0, 15, c),
            lugares,
            """{"id":"$AVISOS","type":"symbol","source":"$AVISOS","minzoom":14.5,"layout":{"icon-image":["get","figura"],"icon-allow-overlap":true,"icon-ignore-placement":true}}""",
            """{"id":"$PARTIDA","type":"circle","source":"$PARTIDA","paint":{"circle-radius":9,"circle-color":"${cor(placa)}","circle-stroke-width":5,"circle-stroke-color":"${cor(texto)}"}}""",
            """{"id":"$PARADAS","type":"circle","source":"$PARADAS","paint":{"circle-radius":19,"circle-color":"${cor(texto)}","circle-stroke-width":3,"circle-stroke-color":"${cor(placa)}"}}""",
            """{"id":"numero-parada","type":"symbol","source":"$PARADAS","layout":{"text-field":["get","n"],"text-font":["Noto Sans Medium"],"text-size":25,"text-allow-overlap":true,"text-ignore-placement":true},"paint":{"text-color":"${cor(placa)}"}}""",
            """{"id":"$CHEGADA","type":"symbol","source":"$CHEGADA","layout":{"icon-image":"$CHEGADA","icon-anchor":"bottom","icon-allow-overlap":true,"icon-ignore-placement":true}}""",
        )
        return """{"version":8,"glyphs":"asset://fontes/{fontstack}/{range}.pbf","sources":{""" +
            """"mapa":{"type":"vector","url":"pmtiles://file://${mapa.path}"},${vazia(ROTA)},${vazia(OUTRA)},${vazia(LENTO)},${vazia(PARTIDA)},${vazia(CHEGADA)},${vazia(PARADAS)},${vazia(AVISOS)}},""" +
            """"layers":[${camadas.joinToString(",")}]}"""
    }

    fun ponto(lugar: Lugar?) = """{"type":"FeatureCollection","features":[""" +
        (if (lugar == null) "" else """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${lugar.longitude},${lugar.latitude}]}}""") + "]}"

    fun avisos(quais: List<AvisoNaVia>) = quais.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") {
        """{"type":"Feature","properties":{"figura":"${if (it.tipo == TipoDeAviso.RADAR) RADAR else LOMBADA}"},"geometry":{"type":"Point","coordinates":[${it.lugar.longitude},${it.lugar.latitude}]}}"""
    }

    /** Cada parada com o número dela na ordem que falta. */
    fun paradas(quais: List<Lugar>) = quais.withIndex().joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") { (i, l) ->
        """{"type":"Feature","properties":{"n":"${i + 1}"},"geometry":{"type":"Point","coordinates":[${l.longitude},${l.latitude}]}}"""
    }

    /** Linhas para uma fonte do mapa, cada uma com a cor que tiver. */
    fun linhas(quais: List<Pair<List<Lugar>, String?>>) = quais.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") { (pontos, cor) ->
        val propriedades = if (cor == null) "{}" else """{"cor":"$cor"}"""
        """{"type":"Feature","properties":$propriedades,"geometry":{"type":"LineString","coordinates":[""" +
            pontos.joinToString(",") { "[${it.longitude},${it.latitude}]" } + "]}}"
    }
}

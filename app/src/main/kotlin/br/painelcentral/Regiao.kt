package br.painelcentral

/**
 * O que muda de cidade para cidade. Os pontos são de São Paulo e servem só à viagem simulada (Ajustes > Diagnóstico) e à escala do
 * mapa: troque-os por lugares públicos da região do mapa que você gerar (`docs/GPS.md`). Todos precisam estar perto de uma rua.
 */
object Regiao {
    /** Onde a viagem simulada começa. A latitude dá também a escala do mapa. */
    val PARTIDA = Lugar(-23.5614, -46.6559)
    val DESTINO = LugarSalvo("Aeroporto", Lugar(-23.6273, -46.6566))

    /** Por onde passa o outro caminho da simulação. Só vale com a partida ao norte dele e o destino ao sul. */
    val DESVIO = Lugar(-23.5893, -46.6346)

    val CASA = Lugar(-23.5505, -46.6333)
    val TRABALHO = Lugar(-23.5874, -46.6576)
    val FAVORITO_1 = Lugar(-23.5733, -46.6417)
    val FAVORITO_2 = Lugar(-23.5987, -46.6612)
    val RECENTE = LugarSalvo("Parque", Lugar(-23.5715, -46.6300))

    /** Resultados inventados da busca, em ordem qualquer: a tela os ordena pela distância. */
    val FARMACIAS = listOf(
        Triple("Farmácia Exemplo", "Avenida Paulista · Bela Vista", Lugar(-23.5650, -46.6520)),
        Triple("Drogaria Modelo", "Rua Vergueiro · Vila Mariana", Lugar(-23.5850, -46.6390)),
        Triple("Farmácia Teste 24 horas", "Moema · São Paulo", Lugar(-23.6010, -46.6650)),
        Triple("Farmácia Amostra", "Rua da Consolação · Consolação", Lugar(-23.5530, -46.6570)),
        Triple("Drogaria Ensaio", "Avenida Ibirapuera · Moema", Lugar(-23.6070, -46.6630)),
    )
}

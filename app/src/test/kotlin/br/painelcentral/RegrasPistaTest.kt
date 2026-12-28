package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasPistaTest {
    private val passo = RegrasPista.PASSO_MS / 1000f

    @Test
    fun `no maximo 15 imagens por segundo`() = assertTrue(1000 / RegrasPista.PASSO_MS.toFloat() <= 15)

    @Test
    fun `parada nao anda, e quanto mais rapido o carro mais a pista corre`() {
        assertEquals(0f, RegrasPista.avanco(0f, passo), 0f)
        assertTrue(RegrasPista.avanco(20f, passo) > 0)
        assertTrue(RegrasPista.avanco(100f, passo) > 1.5f * RegrasPista.avanco(40f, passo))
        assertTrue(RegrasPista.avanco(180f, passo) > RegrasPista.avanco(100f, passo))
    }

    /** Com meio vão ou mais entre duas imagens, o olho vê a faixa voltar. */
    @Test
    fun `as faixas nunca parecem andar para tras`() {
        for (kmh in 0..250) for (atraso in listOf(passo, 0.1f, 0.2f)) assertTrue(RegrasPista.avanco(kmh.toFloat(), atraso) < 0.5f)
    }

    @Test
    fun `as faixas vem na direcao de quem olha`() {
        val m = RegrasPista.medidas(RegrasMedidas.cheia(Tamanhos()), false)
        val antes = RegrasPista.faixas(m, 0.2f)
        val depois = RegrasPista.faixas(m, 0.3f)
        val meio = antes.first { it.first > 300 }
        assertTrue(depois.any { it.first > meio.first && it.first < meio.first + 40 })
        // A volta da fase não pode dar tranco: 1 e 0 são o mesmo desenho.
        assertEquals(RegrasPista.faixas(m, 0f).map { it.first.toInt() }, RegrasPista.faixas(m, 0.99999f).map { it.first.toInt() })
    }

    @Test
    fun `de 180 a zero a pista para em ate 2 segundos`() {
        var kmh = 180f
        var tempo = 0f
        while (kmh > 0) {
            kmh = RegrasPista.aproximar(kmh, 0f, passo, 3.2f, 0.4f)
            tempo += passo
        }
        assertTrue("$tempo", tempo <= 2f)
    }

    @Test
    fun `a lanterna acende com queda de 3 ou mais de uma medida para a outra`() {
        val f = RegrasPista.Freio()
        fun medir(kmh: Int?, em: Long) = f.medir(kmh, em).let { f.aceso }
        assertFalse(medir(60, 1))
        assertFalse(medir(58, 2))
        assertTrue(medir(55, 3))
        assertTrue("a mesma medida lida de novo não apaga", medir(55, 3))
        assertFalse(medir(55, 4))
        assertTrue(medir(40, 5))
        assertFalse("sem medida, apagada", medir(null, 5))
        assertFalse("voltar de sem medida não é freada", medir(10, 9))
    }

    @Test
    fun `so anima com a tela inicial na frente e a imagem indo para a central`() {
        assertTrue(RegrasPista.anima(naFrente = true, enviando = true, pausada = false, engasgou = false))
        assertFalse(RegrasPista.anima(naFrente = false, enviando = true, pausada = false, engasgou = false))
        assertFalse(RegrasPista.anima(naFrente = true, enviando = false, pausada = false, engasgou = false))
        assertFalse(RegrasPista.anima(naFrente = true, enviando = true, pausada = true, engasgou = false))
        assertFalse(RegrasPista.anima(naFrente = true, enviando = true, pausada = false, engasgou = true))
    }

    private fun enviou(conexao: Int, inicio: Long, fim: Long = inicio + 5) =
        AnimacaoCarro.enviou(conexao, inicio, fim, RitmoImagemCompleta.engasgou(fim - inicio))

    @Test
    fun `o engasgo para a animacao so naquela conexao, e so se a pista se movia`() {
        enviou(7, 10_000)
        AnimacaoCarro.moveu(19_950)
        assertFalse("a pista já estava parada", enviou(7, 20_000, 20_700))
        assertFalse(AnimacaoCarro.engasgada(7))
        AnimacaoCarro.moveu(21_400)
        assertFalse("0,5 s ainda não é engasgo", enviou(7, 21_000, 21_500))
        AnimacaoCarro.moveu(22_100)
        assertTrue("parou no meio do envio, por um toque: conta", enviou(7, 22_000, 22_501))
        AnimacaoCarro.moveu(23_400)
        assertFalse("avisa uma vez só", enviou(7, 23_000, 23_700))
        assertTrue(AnimacaoCarro.engasgada(7))
        assertFalse(AnimacaoCarro.engasgada(8))
    }

    @Test
    fun `quem sai no meio da entrada volta com o carro inteiro`() {
        AnimacaoCarro.saiu(50)
        enviou(50, 9_995)
        assertTrue("sair antes de a imagem chegar não gasta a entrada", AnimacaoCarro.segundosDeEntrada(50, 10_500) < 0)
        AnimacaoCarro.saiu(50)
        assertEquals(Entrada.COMPLETA, RegrasPista.entrada(AnimacaoCarro.segundosDeEntrada(50, 11_100)))
        assertTrue("a próxima conexão tem a dela", AnimacaoCarro.segundosDeEntrada(51, 11_100) < 0)
    }

    @Test
    fun `na entrada as lanternas vem antes do carro, e a pista por ultimo`() {
        val nada = RegrasPista.entrada(-1f)
        assertEquals(Entrada(0f, 0f, 0f, 1f), nada)
        RegrasPista.entrada(0.3f).let { assertTrue(it.lanternas == 1f && it.carro == 0f && it.pista == 0f) }
        RegrasPista.entrada(0.9f).let { assertTrue(it.carro > 0.7f && it.pista < 0.1f) }
        assertEquals(Entrada.COMPLETA, RegrasPista.entrada(1.6f))
        assertTrue(RegrasPista.entrada(1.59f).let { it.carro == 1f && it.pista > 0.99f && it.lanternas < 0.01f })
    }

    @Test
    fun `a entrada conta da chegada da imagem na central, uma vez por conexao`() {
        assertTrue("sem imagem, espera", AnimacaoCarro.segundosDeEntrada(20, 99_000) < 0)
        enviou(20, 9_995)
        assertTrue(AnimacaoCarro.mostrando(20))
        assertFalse(AnimacaoCarro.mostrando(21))
        assertTrue(AnimacaoCarro.segundosDeEntrada(20, 10_900) < 0)
        assertEquals(0.5f, AnimacaoCarro.segundosDeEntrada(20, 11_500), 0.001f)
        enviou(20, 12_000)
        assertEquals("as imagens seguintes não recomeçam", 2f, AnimacaoCarro.segundosDeEntrada(20, 13_000), 0.001f)
        assertTrue("outra conexão, outra entrada", AnimacaoCarro.segundosDeEntrada(21, 13_000) < 0)
    }

    @Test
    fun `central que prende o comeco da imagem so adia a entrada`() {
        enviou(30, 9_995)
        AnimacaoCarro.moveu(13_000)
        assertFalse(enviou(30, 10_500, 14_000))
        assertFalse(AnimacaoCarro.engasgada(30))
        assertTrue(AnimacaoCarro.segundosDeEntrada(30, 14_900) < 0)
        assertEquals(0.5f, AnimacaoCarro.segundosDeEntrada(30, 15_500), 0.001f)
    }

    @Test
    fun `engasgo no meio da entrada deixa o carro inteiro`() {
        enviou(40, 9_995)
        AnimacaoCarro.moveu(11_200)
        assertTrue(enviou(40, 11_100, 11_700))
        assertEquals(Entrada.COMPLETA, RegrasPista.entrada(AnimacaoCarro.segundosDeEntrada(40, 11_700)))
    }

    @Test
    fun `em nenhum tamanho a pista entra no volume, na musica, no aviso ou na barra`() {
        val passos = Tamanhos.MENOR..Tamanhos.MAIOR step 5
        for (v in passos) for (c in passos) for (mu in passos) for (b in passos) {
            val m = RegrasMedidas.cheia(Tamanhos(v, c, mu, b))
            for (aviso in listOf(false, true)) {
                val p = RegrasPista.medidas(m, aviso)
                val onde = "$v $c $mu $b aviso=$aviso"
                assertTrue(onde, p.topo >= m.visor.base && p.fim > p.topo && p.abertura > RegrasPista.LINHA)
                assertTrue(onde, p.fim <= if (aviso) m.aviso.y else m.altura - m.barra)
                for (y in listOf(m.volume.base, m.controles.base)) {
                    val borda = p.lado(y.toFloat()) + p.meiaLinha(y.toFloat())
                    assertTrue("$onde y=$y $borda", 500 - borda >= m.volume.direita - 0.01f && 500 + borda <= m.controles.x + 0.01f)
                }
            }
        }
    }

    @Test
    fun `no tamanho ideal a pista e a da previa`() {
        val p = RegrasPista.medidas(RegrasMedidas.cheia(Tamanhos()), false)
        assertEquals(224f, p.topo, 0f)
        assertEquals(466f, p.fim, 0f)
        assertEquals(100f, p.horizonte, 0f)
        assertEquals(0.557f, p.abertura, 0.004f)
    }
}

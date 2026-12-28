package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasMensagensTest {
    private fun de(quem: String?, texto: String, hora: Long, mime: String? = null) = LinhaLida(quem, texto, hora, mime)

    private fun aviso(
        vararg linhas: LinhaLida, chave: String = "k", pacote: String = "com.whatsapp", grupo: Boolean? = false,
        titulo: String? = null, resumo: Boolean = false, continua: Boolean = false,
    ) = AvisoLido(chave, pacote, grupo, titulo, resumo, continua, linhas.toList())

    private fun conta(aviso: AvisoLido) = RegrasMensagens.conversa(aviso) { true } != null

    @Test
    fun `so conta conversa de uma pessoa salva, no WhatsApp`() {
        val oi = de("Mãe", "oi", 10)
        assertTrue(conta(aviso(oi)))
        assertFalse("outro app", conta(aviso(oi, pacote = "com.instagram")))
        assertFalse("grupo", conta(aviso(oi, grupo = true)))
        assertFalse("não diz se é grupo", conta(aviso(oi, grupo = null)))
        assertFalse("título de grupo", conta(aviso(oi, titulo = "Família")))
        assertTrue("título com o nome da pessoa", conta(aviso(oi, titulo = "Mãe")))
        assertFalse("duas pessoas", conta(aviso(oi, de("Tia", "oi", 11))))
        assertFalse("resumo", conta(aviso(oi, resumo = true)))
        assertFalse("chamada", conta(aviso(oi, continua = true)))
        assertFalse("sem linhas", conta(aviso()))
    }

    @Test
    fun `numero que nao esta nos contatos nao avisa`() {
        for (nome in listOf("+55 84 99999-0000", "84999990000", "~ Loja", "+Vendas")) assertFalse(nome, conta(aviso(de(nome, "oi", 10))))
        assertTrue(conta(aviso(de("Ana 2", "oi", 10))))
    }

    @Test
    fun `a propria resposta nao avisa`() {
        assertFalse(conta(aviso(de("Mãe", "oi", 10), de(null, "Chego já", 11))))
        assertTrue(conta(aviso(de("Mãe", "oi", 10), de(null, "Chego já", 11), de("Mãe", "tá", 12))))
    }

    @Test
    fun `reconhece foto e audio, com a duracao`() {
        val c = RegrasMensagens.conversa(
            aviso(de("Mãe", "📷 Foto", 1), de("Mãe", "olha", 2, "image/jpeg"), de("Mãe", "🎤 Mensagem de voz (1:05)", 3), de("Mãe", "às 10:30", 4)),
        ) { true }!!
        assertEquals(listOf(TipoMensagem.FOTO, TipoMensagem.FOTO, TipoMensagem.AUDIO, TipoMensagem.TEXTO), c.mensagens.map { it.tipo })
        assertEquals(listOf(null, null, 65, null), c.mensagens.map { it.duracaoS })
    }

    @Test
    fun `o que ja estava no celular e a notificacao repetida nao avisam`() {
        val hora = 100 * 60_000L
        val caixa = CaixaMensagens(conectou = hora)
        caixa.jaEstava(aviso(de("Mãe", "antiga", hora - 1)), postada = hora - 1)
        assertFalse(caixa.chegou(aviso(de("Mãe", "antiga", hora - 1))))
        assertTrue(caixa.chegou(aviso(de("Mãe", "antiga", hora - 1), de("Mãe", "nova", hora + 1))))
        assertEquals(listOf("nova"), caixa.pendentes.single().mensagens.map { it.texto })
        assertFalse(caixa.chegou(aviso(de("Mãe", "antiga", hora - 1), de("Mãe", "nova", hora + 1))))
        assertFalse("de horas antes", caixa.chegou(aviso(de("Ana", "ontem", hora - 90 * 60_000L), chave = "a")))
        assertTrue("mandada antes, chegou agora", caixa.chegou(aviso(de("Ana", "sem sinal", hora - 5 * 60_000L), chave = "a")))
    }

    @Test
    fun `depois de vista, so a proxima mensagem avisa, mesmo na mesma hora`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "um", 10)))
        assertEquals("um", caixa.ver("k")!!.mensagens.single().texto)
        assertTrue(caixa.pendentes.isEmpty())
        assertFalse(caixa.chegou(aviso(de("Mãe", "um", 10))))
        assertTrue(caixa.chegou(aviso(de("Mãe", "um", 10), de("Mãe", "dois", 10))))
        assertEquals("dois", caixa.ver("k")!!.mensagens.single().texto)
        assertFalse("apagada depois de vista", caixa.chegou(aviso(de("Mãe", "um", 10), de("Mãe", "Mensagem apagada", 10))))
    }

    @Test
    fun `a lista nova vale no lugar da anterior`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "um", 10), de("Mãe", "dois", 20)))
        assertFalse(caixa.chegou(aviso(de("Mãe", "Mensagem apagada", 10), de("Mãe", "dois", 20))))
        assertEquals(listOf("Mensagem apagada", "dois"), caixa.pendentes.single().mensagens.map { it.texto })
        assertFalse(caixa.chegou(aviso(de("Mãe", "dois", 20), de(null, "respondi no celular", 30))))
        assertTrue(caixa.pendentes.isEmpty())
    }

    @Test
    fun `o cartao aberto troca a apagada e guarda o que a notificacao ja nao traz`() {
        val aberta = RegrasMensagens.conversa(aviso(de("Mãe", "um", 10), de("Mãe", "dois", 20))) { true }!!
        val depois = RegrasMensagens.atualizar(aberta, aviso(de("Mãe", "Mensagem apagada", 20)))
        assertEquals(listOf("um", "Mensagem apagada"), depois.mensagens.map { it.texto })
    }

    @Test
    fun `a ultima a chegar vem primeiro, e a lida no celular sai`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "a", 10), chave = "m"))
        caixa.chegou(aviso(de("Ana", "b", 11), chave = "a"))
        caixa.chegou(aviso(de("Mãe", "a", 10), de("Mãe", "c", 12), chave = "m"))
        assertEquals(listOf("Mãe", "Ana"), caixa.pendentes.map { it.nome })
        assertTrue(caixa.saiu("m"))
        assertEquals(listOf("Ana"), caixa.pendentes.map { it.nome })
    }

    @Test
    fun `cartao tirado pela ligacao volta a esperar`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "um", 10)))
        val aberta = caixa.ver("k")!!
        caixa.devolver(aberta)
        assertEquals(listOf(aberta), caixa.pendentes)
        assertFalse("não é nova", caixa.chegou(aviso(de("Mãe", "um", 10))))
        assertEquals(listOf(aberta), caixa.pendentes)
    }

    @Test
    fun `o cartao cabe na tela, longe do botao da central, e as frases cabem nele`() {
        for (dividida in listOf(false, true)) {
            val lugar = RegrasMensagens.lugar(cartao = true, dividida)
            assertTrue(lugar.direita <= 1000 && lugar.base <= 600)
            assertFalse(lugar.cobre(RegrasMedidas.BOTAO_DA_CENTRAL))
            val botoes = RegrasMensagens.botoes(dividida)
            assertEquals(3, botoes.size)
            assertTrue(botoes.all { it.direita <= lugar.w && it.base <= lugar.h })
            assertTrue(botoes.zipWithNext().none { (a, b) -> a.cobre(b) })
        }
    }

    @Test
    fun `so diz enviada quando a notificacao volta com a resposta`() {
        assertTrue(RegrasMensagens.confirma(aviso(de("Mãe", "oi", 10), de(null, "Chego já", 11)), "Chego já"))
        assertFalse(RegrasMensagens.confirma(aviso(de("Mãe", "Chego já", 10)), "Chego já"))
        assertFalse(RegrasMensagens.confirma(aviso(de(null, "Chego já", 10), de("Mãe", "ok", 11)), "Chego já"))
    }

    @Test
    fun `a resposta sai uma vez, depois de 3 s, e nunca se cancelada`() {
        val sai = RespostaPendente("k", "Chego já", 1_000)
        assertFalse(sai.sair(3_999))
        assertTrue(sai.sair(4_000))
        assertFalse(sai.sair(4_500))
        val cancelada = RespostaPendente("k", "Chego já", 1_000).apply { cancelar() }
        assertFalse(cancelada.sair(9_000))
    }

    @Test
    fun `foto so com o carro parado e medido`() {
        assertTrue(RegrasMensagens.podeVerFoto(0))
        assertFalse(RegrasMensagens.podeVerFoto(5))
        assertFalse(RegrasMensagens.podeVerFoto(null))
    }

    @Test
    fun `audio so pelo unico arquivo com o horario e a duracao`() {
        val hora = 1_000_000L
        val audio = Mensagem("🎤 0:12", hora, TipoMensagem.AUDIO, 12, Marca(hora, 0))
        val certo = ArquivoZap("a", hora + 3_000, 12_400)
        val doGrupo = ArquivoZap("b", hora + 2_000, 40_000)
        assertEquals(certo, RegrasMensagens.audio(listOf(doGrupo, certo), audio))
        assertNull("só o do grupo baixou", RegrasMensagens.audio(listOf(doGrupo), audio))
        assertNull("fora do horário", RegrasMensagens.audio(listOf(certo.copy(modificado = hora - 60_000)), audio))
        assertNull("dois iguais", RegrasMensagens.audio(listOf(certo, certo.copy(caminho = "c")), audio))
        assertNull("aviso sem duração", RegrasMensagens.audio(listOf(certo), audio.copy(duracaoS = null)))
    }

    @Test
    fun `a foto so vem do endereco da propria mensagem`() {
        val c = RegrasMensagens.conversa(aviso(de("Mãe", "📷 Foto", 1), LinhaLida("Mãe", "olha", 2, "image/jpeg", "content://x"))) { true }!!
        assertEquals(listOf(null, "content://x"), c.mensagens.map { it.foto })
    }

    @Test
    fun `audio quase do mesmo tamanho nao serve, nem com um arquivo ilegivel por perto`() {
        val hora = 1_000_000L
        val audio = Mensagem("🎤 0:12", hora, TipoMensagem.AUDIO, 12, Marca(hora, 0))
        fun acha(vararg ms: Long) = RegrasMensagens.audio(ms.mapIndexed { i, d -> ArquivoZap("$i", hora, d) }, audio)?.duracaoMs
        assertNull("o de outra conversa", acha(13_900))
        assertNull(acha(11_400))
        assertEquals(11_600L, acha(11_600))
        assertEquals(12_999L, acha(12_999))
        assertNull("o certo pode ser o que ainda baixa", acha(12_300, 0))
    }

    @Test
    fun `texto que comeca com o microfone continua texto`() {
        fun tipo(texto: String) = RegrasMensagens.conversa(aviso(de("Mãe", texto, 1))) { true }!!.mensagens.single().tipo
        assertEquals(TipoMensagem.TEXTO, tipo("🎤 hoje tem karaokê, vem"))
        assertEquals(TipoMensagem.TEXTO, tipo("🎤 karaokê às 10:30"))
        for (audio in listOf("🎤 Mensagem de voz (0:12)", "🎤 0:12", "🎤 Áudio", "🎤")) assertEquals(audio, TipoMensagem.AUDIO, tipo(audio))
    }

    @Test
    fun `so volta a esperar o que chegou depois do ultimo toque no cartao`() {
        val c = RegrasMensagens.conversa(aviso(de("Mãe", "vista", 1), de("Mãe", "chegou depois", 2))) { true }!!
        assertEquals(listOf("chegou depois"), RegrasMensagens.voltam(c, setOf(Marca(2, 0))).map { it.texto })
        assertTrue(RegrasMensagens.voltam(c, emptySet()).isEmpty())
    }

    @Test
    fun `a lista atravessa uma queda de menos de 2 min`() {
        assertTrue(RegrasMensagens.quedaCurta(saiu = 1_000, agora = 120_999))
        assertFalse(RegrasMensagens.quedaCurta(saiu = 1_000, agora = 121_000))
    }

    @Test
    fun `quem mandou comeca oculto e so aparece na conversa pedida`() {
        assertEquals("Mensagem no WhatsApp", RegrasMensagens.noAviso("m", "Mãe", revelada = null))
        assertEquals("Mensagem de Mãe", RegrasMensagens.noAviso("m", "Mãe", revelada = "m"))
        assertEquals("outra pessoa", "Mensagem no WhatsApp", RegrasMensagens.noAviso("a", "Ana", revelada = "m"))
    }

    @Test
    fun `quem voltou ao aviso depois de outra pessoa volta oculto`() {
        assertEquals("m", RegrasMensagens.segueRevelada("m", naFrente = "m"))
        val depoisDaAna = RegrasMensagens.segueRevelada("m", naFrente = "a")
        assertNull(RegrasMensagens.segueRevelada(depoisDaAna, naFrente = "m"))
    }

    @Test
    fun `leitor parado e religado sem insistir para sempre`() {
        assertFalse("o Android ainda pode ligar sozinho", RegrasMensagens.religar(agora = 12_900, desde = 10_000, pedidos = 0))
        assertTrue(RegrasMensagens.religar(agora = 13_000, desde = 10_000, pedidos = 0))
        assertTrue(RegrasMensagens.religar(agora = 13_000, desde = 10_000, pedidos = 4))
        assertFalse(RegrasMensagens.religar(agora = 13_000, desde = 10_000, pedidos = 5))
    }

    @Test
    fun `mandada antes do cabo e chegada depois, com o leitor parado, ainda avisa`() {
        val cabo = 10 * 3_600_000L
        fun avisa(vararg linhas: LinhaLida, postada: Long): Boolean {
            val caixa = CaixaMensagens(cabo)
            caixa.jaEstava(aviso(*linhas), postada)
            return caixa.chegou(aviso(*linhas))
        }
        assertTrue(avisa(de("Mãe", "sem sinal", cabo - 300_000), postada = cabo + 2_000))
        assertFalse("já estava lá", avisa(de("Mãe", "vista", cabo - 300_000), postada = cabo - 299_000))
        assertFalse("na dúvida, calado", avisa(de("Mãe", "a", cabo - 300_000), de("Mãe", "b", cabo - 200_000), postada = cabo + 2_000))
    }

    @Test
    fun `os botoes do aviso cabem nele sem se cobrir`() {
        for (dividida in listOf(false, true)) {
            val aviso = RegrasMensagens.lugar(cartao = false, dividida)
            val (olho, fechar) = RegrasMensagens.botoesDoAviso(dividida)
            for (b in listOf(olho, fechar)) assertTrue(b.x >= 0 && b.y >= 0 && b.direita <= aviso.w && b.base <= aviso.h)
            assertTrue(olho.direita <= fechar.x || olho.base <= fechar.y)
        }
    }

    @Test
    fun `a mensagem vem antes do aviso do som`() {
        fun toque(mensagens: Int) = RegrasPainel.aviso(EstadoPainel.ENVIANDO, false, SituacaoSom.NAO_CONECTOU, mensagens = mensagens)?.toque
        assertEquals(ToqueAviso.MENSAGENS, toque(1))
        assertEquals(ToqueAviso.CONECTAR_SOM, toque(0))
    }

    private fun CaixaMensagens.linhas() = lista.map { Triple(it.nome, it.quantas, it.novas) }

    @Test
    fun `a lista tem uma linha por pessoa, a mais recente em cima`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "a", 2016), chave = "m"))
        caixa.chegou(aviso(de("Tia", "b", 2017), chave = "t"))
        caixa.chegou(aviso(de("Mãe", "a", 2016), de("Mãe", "c", 2018), chave = "m"))
        caixa.chegou(aviso(de("Ana", "oi", 2019), grupo = true, chave = "g"))
        assertEquals(listOf(LinhaDaLista("m", "Mãe", 2018, 2, 2), LinhaDaLista("t", "Tia", 2017, 1, 1)), caixa.lista)
    }

    @Test
    fun `a vista fica na lista, no lugar dela, sem avisar de novo`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "um", 10), chave = "m"))
        caixa.chegou(aviso(de("Tia", "oi", 11), chave = "t"))
        caixa.ver("m", inteira = true)
        assertEquals(listOf(Triple("Tia", 1, 1), Triple("Mãe", 1, 0)), caixa.linhas())
        assertEquals(listOf("Tia"), caixa.pendentes.map { it.nome })
        assertFalse("respondida pela central", caixa.chegou(aviso(de("Mãe", "um", 10), de(null, "Chego já", 12), chave = "m")))
        assertFalse("nada a tirar do aviso", caixa.saiu("m"))
        assertEquals(listOf(Triple("Tia", 1, 1), Triple("Mãe", 1, 0)), caixa.linhas())
    }

    @Test
    fun `quem escreve de novo volta ao topo, com as anteriores junto`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "um", 10), de("Mãe", "dois", 11), chave = "m"))
        caixa.ver("m")
        caixa.chegou(aviso(de("Tia", "oi", 12), chave = "t"))
        assertTrue("só a nova na notificação", caixa.chegou(aviso(de("Mãe", "três", 13), chave = "m")))
        assertEquals(listOf(Triple("Mãe", 3, 1), Triple("Tia", 1, 1)), caixa.linhas())
        assertEquals("o aviso mostra só o que falta ver", listOf("três"), caixa.pendentes.first().mensagens.map { it.texto })
        assertEquals(listOf("um", "dois", "três"), caixa.ver("m", inteira = true)!!.mensagens.map { it.texto })
    }

    @Test
    fun `a nao vista sai quando some do celular, e a ja vista da mesma pessoa fica`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Tia", "apagada antes de ver", 10), chave = "t"))
        assertTrue(caixa.saiu("t"))
        assertTrue(caixa.lista.isEmpty())
        caixa.chegou(aviso(de("Mãe", "vista", 10), chave = "m"))
        caixa.ver("m")
        caixa.chegou(aviso(de("Mãe", "vista", 10), de("Mãe", "nova", 11), chave = "m"))
        assertFalse("respondida no celular", caixa.chegou(aviso(de("Mãe", "nova", 11), de(null, "ok", 12), chave = "m")))
        assertEquals(listOf(Triple("Mãe", 1, 0)), caixa.linhas())
        assertEquals("vista", caixa.ver("m", inteira = true)!!.mensagens.single().texto)
    }

    @Test
    fun `aberta e tirada pela ligacao, a vista nao volta a avisar, e a que chegou no cartao sim`() {
        val caixa = CaixaMensagens(0)
        fun ligacao(aberta: Conversa, semVer: Set<Marca>) = caixa.devolver(aberta.copy(mensagens = RegrasMensagens.voltam(aberta, semVer)))
        caixa.chegou(aviso(de("Mãe", "um", 10)))
        ligacao(caixa.ver("k", inteira = true)!!, emptySet())
        assertTrue(caixa.pendentes.isEmpty())
        assertEquals(listOf(Triple("Mãe", 1, 0)), caixa.linhas())
        caixa.chegou(aviso(de("Mãe", "um", 10), de("Mãe", "dois", 11)))
        ligacao(caixa.ver("k", inteira = true)!!, semVer = setOf(Marca(11, 0)))
        assertEquals(listOf("dois"), caixa.pendentes.single().mensagens.map { it.texto })
        assertEquals(listOf(Triple("Mãe", 2, 1)), caixa.linhas())
    }

    @Test
    fun `a mesma notificacao com outro nome nao junta duas pessoas`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(de("Mãe", "um", 10)))
        caixa.ver("k")
        caixa.chegou(aviso(de("Tia", "oi", 11)))
        assertEquals(listOf(Triple("Tia", 1, 1)), caixa.linhas())
    }

    @Test
    fun `o cartao mostra as 20 ultimas pela lista e as 3 ultimas pelo aviso`() {
        val caixa = CaixaMensagens(0)
        caixa.chegou(aviso(*(1L..25L).map { de("Mãe", "$it", it) }.toTypedArray()))
        assertEquals(listOf("23", "24", "25"), RegrasMensagens.noCartao(caixa.pendentes.single()).map { it.texto })
        assertEquals((6..25).map { "$it" }, RegrasMensagens.noCartao(caixa.ver("k", inteira = true)!!).map { it.texto })
    }

    @Test
    fun `na lista o nome so aparece com o olho`() {
        assertEquals("Mensagem no WhatsApp", RegrasMensagens.naLista("Mãe", nomesAMostra = false))
        assertEquals("Mãe", RegrasMensagens.naLista("Mãe", nomesAMostra = true))
        assertEquals("20:18 · 2 mensagens · 1 nova", RegrasMensagens.detalheNaLista("20:18", 2, 1))
        assertEquals("20:18 · 3 mensagens · 2 novas", RegrasMensagens.detalheNaLista("20:18", 3, 2))
        assertEquals("20:18 · 2 mensagens novas", RegrasMensagens.detalheNaLista("20:18", 2, 2))
        assertEquals("20:18 · 1 mensagem nova", RegrasMensagens.detalheNaLista("20:18", 1, 1))
        assertEquals("20:17 · 1 mensagem", RegrasMensagens.detalheNaLista("20:17", 1, 0))
    }

    @Test
    fun `vistas todas, o aviso de rever so aparece sem outro no lugar`() {
        fun aviso(som: SituacaoSom?, mensagens: Int, vistas: Boolean) =
            RegrasPainel.aviso(EstadoPainel.ENVIANDO, false, som, mensagens = mensagens, vistas = vistas)
        assertEquals(Aviso("Mensagens\nToque para rever", ToqueAviso.MENSAGENS), aviso(null, 0, vistas = true))
        assertEquals(ToqueAviso.CONECTAR_SOM, aviso(SituacaoSom.NAO_CONECTOU, 0, vistas = true)?.toque)
        assertEquals("Mensagem no WhatsApp\nToque para ver", aviso(null, 1, vistas = true)?.texto)
        assertNull(aviso(null, 0, vistas = false))
    }
}

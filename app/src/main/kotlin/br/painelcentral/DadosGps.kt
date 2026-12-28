package br.painelcentral

import android.content.Context
import java.io.File
import org.json.JSONException
import org.json.JSONObject

/** O que o PC já pôs no celular para o GPS. */
data class SituacaoDados(val mapaERotas: Boolean, val voz: Boolean)

/** Confere os arquivos com a lista que o PC deixou junto. Sem Android. */
object RegrasDados {
    const val MAPA = "mapa.pmtiles"
    const val ROTAS = "rotas.tar"
    const val VOZ = "kokoro/"

    /** [lista] é o `dados.json`, com o tamanho de cada arquivo; [tamanho] é nulo para o que não existe. */
    fun conferir(lista: String?, tamanho: (String) -> Long?): SituacaoDados {
        val arquivos = try {
            lista?.let { JSONObject(it).getJSONObject("arquivos") }
        } catch (_: JSONException) {
            null
        } ?: return SituacaoDados(mapaERotas = false, voz = false)
        fun certo(nome: String) = arquivos.has(nome) && arquivos.getLong(nome) == tamanho(nome)
        val daVoz = arquivos.keys().asSequence().filter { it.startsWith(VOZ) }.toList()
        return SituacaoDados(certo(MAPA) && certo(ROTAS), daVoz.isNotEmpty() && daVoz.all(::certo))
    }
}

/** Pasta que o PC preenche por adb. Desinstalar o app a apaga; atualizar, não. */
class DadosGps(contexto: Context) {
    val pasta: File? = contexto.getExternalFilesDir(null)?.let { File(it, "gps") }

    /** Nula se a voz não foi instalada inteira: aí só as frases gravadas falam. */
    fun pastaDaVoz(): File? = pasta?.takeIf { conferir().voz }?.let { File(it, "kokoro") }

    fun conferir(): SituacaoDados {
        val lista = runCatching { File(pasta, "dados.json").readText() }.getOrNull()
        return RegrasDados.conferir(lista) { nome -> File(pasta, nome).takeIf { it.isFile && it.canRead() }?.length() }
    }
}

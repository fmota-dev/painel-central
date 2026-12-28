package br.painelcentral

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** O que a rota faz sem o cabo: cala na hora e espera 10 min por ele. O relógio é o que não para. */
class EsperaCabo {
    private var caiu: Long? = null
    val emPausa get() = caiu != null

    enum class Passo { SEGUE, CAIU, ESPERA, ACABOU }

    /** Rota começada só no celular não tem cabo a esperar. */
    private var teveCabo = false

    fun passo(conectada: Boolean, agora: Long): Passo {
        if (conectada) teveCabo = true
        if (conectada || !teveCabo) {
            caiu = null
            return Passo.SEGUE
        }
        val desde = caiu
        if (desde == null) {
            caiu = agora
            return Passo.CAIU
        }
        return if (agora - desde >= LIMITE_MS) Passo.ACABOU else Passo.ESPERA
    }

    /** A rota de antes de o app se reiniciar tinha cabo. */
    fun retomando() {
        teveCabo = true
    }

    fun esquecer() {
        caiu = null
        teveCabo = false
    }

    companion object {
        const val LIMITE_MS = 10 * 60_000L
    }
}

/** A rota em andamento, para o app que se reiniciou no meio dela. [visto] é a hora do dia em que ela ainda corria com o cabo. */
data class ViagemGuardada(val alvos: List<LugarSalvo>, val visto: Long) {
    fun vale(agora: Long) = alvos.isNotEmpty() && agora - visto in 0 until EsperaCabo.LIMITE_MS

    fun texto(): String {
        val lista = JSONArray()
        for (a in alvos) {
            val o = JSONObject().put("nome", a.nome)
            a.lugar?.let { o.put("lat", it.latitude).put("lon", it.longitude) }
            a.codigo?.let { o.put("codigo", it) }
            lista.put(o)
        }
        return JSONObject().put("visto", visto).put("alvos", lista).toString()
    }

    companion object {
        /** A posição que veio da busca não pode ser guardada (AD-004): dela fica só o código. */
        fun alvo(d: Destino) = LugarSalvo(d.nome, d.lugar.takeIf { d.proprio || d.codigo == null }, d.codigo)

        fun ler(texto: String?): ViagemGuardada? = try {
            texto?.let(::JSONObject)?.let { o ->
                val lista = o.getJSONArray("alvos")
                ViagemGuardada(
                    List(lista.length()) { i ->
                        val a = lista.getJSONObject(i)
                        val lugar = if (a.has("lat")) Lugar(a.getDouble("lat"), a.getDouble("lon")) else null
                        LugarSalvo(a.getString("nome"), lugar, if (a.has("codigo")) a.getString("codigo") else null)
                    },
                    o.getLong("visto"),
                )
            }
        } catch (_: JSONException) {
            null
        }
    }
}

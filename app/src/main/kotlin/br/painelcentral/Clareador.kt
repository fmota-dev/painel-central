package br.painelcentral

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.FutureTask

/**
 * Recebe a tela capturada em [entrada], ajusta brilho, contraste e cor na placa gráfica e desenha em [saida] (o codificador).
 * Da imagem capturada, de [larguraCaptura], só vai a parte esquerda, de [largura].
 */
class Clareador(
    private val saida: Surface, private val largura: Int, private val altura: Int, private val larguraCaptura: Int = largura,
) {
    private val thread = HandlerThread("espelho-clareador").apply { start() }
    private val fila = Handler(thread.looper)
    private val tela = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var contexto = EGL14.EGL_NO_CONTEXT
    private var alvo = EGL14.EGL_NO_SURFACE
    private var programa = 0
    private lateinit var textura: SurfaceTexture
    private val matriz = FloatArray(16)
    private var temImagem = false
    private val limite = LimiteQuadros(QUADROS_POR_SEGUNDO)
    private var desenhoAgendado = false

    lateinit var entrada: Surface
        private set

    init {
        try {
            naThread { preparar() }
        } catch (e: Exception) {
            fechar()
            throw IllegalStateException("clareador não iniciou", e)
        }
        Clareamento.aoMudar = ::redesenhar
    }

    /** Repete a última imagem: sem quadro novo o codificador não produz nada, nem a imagem completa pedida. */
    fun redesenhar() {
        fila.post { if (temImagem) desenharNoRitmo() }
    }

    private fun desenharNoRitmo() {
        if (desenhoAgendado) return
        val espera = limite.espera(SystemClock.uptimeMillis())
        if (espera == 0L) {
            desenhar()
        } else {
            desenhoAgendado = true
            fila.postDelayed({ desenhoAgendado = false; desenhar() }, espera)
        }
    }

    fun fechar() {
        Clareamento.aoMudar = null
        runCatching { naThread { liberar() } }
        thread.quitSafely()
    }

    private fun naThread(acao: () -> Unit) {
        FutureTask(acao, Unit).also { fila.post(it) }.get()
    }

    private fun preparar() {
        val versao = IntArray(2)
        check(EGL14.eglInitialize(tela, versao, 0, versao, 1)) { "eglInitialize" }
        val atributos = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val total = IntArray(1)
        check(EGL14.eglChooseConfig(tela, atributos, 0, configs, 0, 1, total, 0) && total[0] > 0) { "eglChooseConfig" }
        contexto = EGL14.eglCreateContext(
            tela, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        alvo = EGL14.eglCreateWindowSurface(tela, configs[0], saida, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(tela, alvo, alvo, contexto)) { "eglMakeCurrent" }

        programa = GLES20.glCreateProgram()
        GLES20.glAttachShader(programa, compilar(GLES20.GL_VERTEX_SHADER, VERTICES))
        GLES20.glAttachShader(programa, compilar(GLES20.GL_FRAGMENT_SHADER, CORES))
        GLES20.glLinkProgram(programa)
        val estado = IntArray(1)
        GLES20.glGetProgramiv(programa, GLES20.GL_LINK_STATUS, estado, 0)
        check(estado[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(programa) }

        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        for (filtro in listOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) {
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, filtro, GLES20.GL_LINEAR)
        }
        textura = SurfaceTexture(ids[0]).apply {
            setDefaultBufferSize(larguraCaptura, altura)
            setOnFrameAvailableListener({
                // O aviso de uma imagem pode já estar na fila quando tudo é desfeito, e ler dela derruba o app.
                if (liberado) return@setOnFrameAvailableListener
                it.updateTexImage()
                it.getTransformMatrix(matriz)
                temImagem = true
                desenharNoRitmo()
            }, fila)
        }
        entrada = Surface(textura)
    }

    private fun desenhar() {
        limite.desenhado(SystemClock.uptimeMillis())
        GLES20.glViewport(0, 0, largura, altura)
        GLES20.glUseProgram(programa)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programa, "matriz"), 1, false, matriz, 0)
        val brilho = Clareamento.nivel(AjusteImagem.BRILHO)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programa, "expoente"), Clareamento.expoente(brilho, Clareamento.nivel(AjusteImagem.CONTRASTE)))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programa, "luz"), Clareamento.luz(brilho))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programa, "saturacao"), Clareamento.saturacao(Clareamento.nivel(AjusteImagem.COR)))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programa, "parte"), largura / larguraCaptura.toFloat())
        val canto = GLES20.glGetAttribLocation(programa, "canto")
        GLES20.glEnableVertexAttribArray(canto)
        GLES20.glVertexAttribPointer(canto, 2, GLES20.GL_FLOAT, false, 0, CANTOS)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        copiarParaDiagnostico()
        EGLExt.eglPresentationTimeANDROID(tela, alvo, System.nanoTime())
        EGL14.eglSwapBuffers(tela, alvo)
    }

    private val copiarDepois = Runnable { redesenhar() }

    /** Cópia exata do que vai para a central, brilho incluído, só com o diagnóstico ligado. */
    private fun copiarParaDiagnostico() {
        if (!DiagnosticoAoVivo.ligado || !DiagnosticoAoVivo.imagemLivre(SystemClock.uptimeMillis())) return
        fila.removeCallbacks(copiarDepois)
        if (!DiagnosticoAoVivo.querImagem(SystemClock.uptimeMillis())) {
            // Sem isto, a última mudança antes de a tela ficar parada nunca seria copiada.
            fila.postDelayed(copiarDepois, COPIA_PENDENTE_MS)
            return
        }
        val pontos = ByteBuffer.allocateDirect(largura * altura * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, 0, largura, altura, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pontos)
        DiagnosticoAoVivo.mandarImagem(pontos, largura, altura)
    }

    private fun compilar(tipo: Int, codigo: String): Int {
        val shader = GLES20.glCreateShader(tipo)
        GLES20.glShaderSource(shader, codigo)
        GLES20.glCompileShader(shader)
        val estado = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, estado, 0)
        check(estado[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
        return shader
    }

    private var liberado = false

    private fun liberar() {
        liberado = true
        fila.removeCallbacksAndMessages(null)
        if (::entrada.isInitialized) entrada.release()
        if (::textura.isInitialized) textura.release()
        EGL14.eglMakeCurrent(tela, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (alvo != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(tela, alvo)
        if (contexto != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(tela, contexto)
        EGL14.eglReleaseThread()
    }

    private companion object {
        const val QUADROS_POR_SEGUNDO = 30
        const val COPIA_PENDENTE_MS = 2100L
        val CANTOS = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }
        const val VERTICES = """
            attribute vec2 canto;
            uniform mat4 matriz;
            uniform float parte;
            varying vec2 ponto;
            void main() {
                gl_Position = vec4(canto, 0.0, 1.0);
                ponto = (matriz * vec4((canto * 0.5 + 0.5) * vec2(parte, 1.0), 0.0, 1.0)).xy;
            }"""
        const val CORES = """#extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES imagem;
            uniform float expoente;
            uniform float luz;
            uniform float saturacao;
            varying vec2 ponto;
            void main() {
                vec3 c = luz * pow(texture2D(imagem, ponto).rgb, vec3(expoente));
                float cinza = dot(c, vec3(0.299, 0.587, 0.114));
                gl_FragColor = vec4(clamp(mix(vec3(cinza), c, saturacao), 0.0, 1.0), 1.0);
            }"""
    }
}

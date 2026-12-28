"""Troca, numa cópia do app, o cabo USB por uma central simulada. Chamado por montar-copia.sh; nunca rodar no projeto."""
import sys

b = sys.argv[1] + '/app/src/main/kotlin/br/painelcentral/'
def ed(p,ts):
    s=open(b+p,encoding='utf-8').read().replace('\r\n','\n')
    for x,y in ts:
        assert s.count(x)==1,(p,x); s=s.replace(x,y)
    open(b+p,'w',encoding='utf-8',newline='\n').write(s)
ed('Central.kt',[('    val conectada: Boolean get() = conexao != null\n','''    val conectada: Boolean get() = simulada

    @Volatile private var simulada = false
    private var video: FileOutputStream? = null
    private var preso: java.io.File? = null
    fun simular(contexto: android.content.Context) {
        val cabo = java.io.File(contexto.filesDir, "cabo")
        if (video != null) return
        video = FileOutputStream(java.io.File(contexto.filesDir, "video.h264"))
        preso = java.io.File(contexto.filesDir, "preso")
        Thread {
            while (true) {
                if (!muda && envioPreso()) { muda = true; Reinicio.porConexaoPresa(contexto, false) }
                if (cabo.exists() && !simulada) { telaReal = TelaInformada(2400, 1080); conexoes++; simulada = true; Thread.sleep(1000); if (java.io.File(contexto.filesDir, "mudo").exists()) { Registro.anotar("Cabo simulado mudo"); Thread.sleep(4000); muda = true; Reinicio.porConexaoPresa(contexto, semCabo = !cabo.exists()); while (cabo.exists()) Thread.sleep(300); muda = false; simulada = false; continue }; val p = PedidoVideo(1000, 600, 6_000_000); informar(p) { JanelaCheia.escolher(contexto) }; aoPedirVideo(p); Registro.anotar("Cabo simulado, informado $tela virtual $virtual") }
                if (!cabo.exists() && simulada) { simulada = false; pedido = null; parte = null; virtual = null; Registro.anotar("Cabo simulado retirado") }
                Thread.sleep(300)
            }
        }.start()
    }
'''),('''        val c = conexao ?: throw IOException("central desconectada")
        synchronized(travaEscrita) { escrevendo { c.saida.write(dados) } }''','''        if (!simulada) throw IOException("central desconectada")
        if (preso?.exists() == true) escrevendo { Thread.sleep(600_000) }
        if (java.io.File(preso!!.parentFile, "lento").delete()) escrevendo { Thread.sleep(700) }
        val d = dados.copyOf(); for (i in 32 until 64) d[i] = (d[i].toInt() xor dados[16 + ((i - 4) and 3)].toInt()).toByte()
        if (d.size > 64) video?.write(d, 32, d.size - 32)''')])
ed('TelaPainel.kt',[('    private fun intencaoDe(atalho: Atalho): Intent? {\n','    private fun intencaoDe(atalho: Atalho): Intent? {\n        if (atalho == Atalho.WAZE || atalho == Atalho.MAPS) return Intent(this, Mapa::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)\n'),('        CarroAtual.carregar(applicationContext)\n','        CarroAtual.carregar(applicationContext)\n        Central.simular(applicationContext)\n')])
open(b+'Retrato.kt','w').write('''package br.painelcentral
class Retrato : android.app.Activity() {
    override fun onCreate(e: android.os.Bundle?) { super.onCreate(e); window.setHideOverlayWindows(true)
        setContentView(android.widget.Button(this).apply { text = "em pe"; setOnClickListener { text = "tocado" } }) }
}
''')
open(b+'Janelinha.kt','w').write('''package br.painelcentral
class Janelinha : android.app.Activity() {
    private val auto get() = intent.getBooleanExtra("auto", false)
    override fun onCreate(e: android.os.Bundle?) { super.onCreate(e); setContentView(android.widget.Button(this).apply { text = "mapa" })
        if (auto) setPictureInPictureParams(android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(true).build()) }
    override fun onUserLeaveHint() { Registro.anotar("Janelinha: saida pelo usuario"); if (!auto) Registro.anotar("Janelinha: entrou=" + enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().build())) }
    override fun onPictureInPictureModeChanged(p: Boolean, c: android.content.res.Configuration) { Registro.anotar("Janelinha: pequena=$p") }
}
''')
open(b+'Mapa.kt','w').write('''package br.painelcentral
/** Mapa de mentira: grade, tamanho da tela e o que os dedos fizeram. A contagem prova que nao foi reaberto. */
class Mapa : android.app.Activity() {
    private var toques = 0
    private var escala = 1f
    private var fim = ""
    /** Como o Maps em rota: ao sair, vira janelinha. */
    override fun onUserLeaveHint() { if (java.io.File(filesDir, "rota").exists()) enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().build()) }
    override fun onCreate(e: android.os.Bundle?) { super.onCreate(e); setContentView(object : android.view.View(this) {
        val zoom = android.view.ScaleGestureDetector(context, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: android.view.ScaleGestureDetector): Boolean { escala *= d.scaleFactor; return true } })
        val p = android.graphics.Paint().apply { textSize = 26f; strokeWidth = 2f }
        override fun onTouchEvent(v: android.view.MotionEvent): Boolean { zoom.onTouchEvent(v)
            if (v.actionMasked == 0) toques++
            if (v.actionMasked != 2) fim += " ${v.actionMasked}:${v.x.toInt()},${v.y.toInt()}"
            fim = fim.takeLast(90); invalidate(); return true }
        override fun onDraw(c: android.graphics.Canvas) { c.drawColor(0xFFDDE6DD.toInt()); p.color = 0xFF889988.toInt()
            for (i in 0..40) { c.drawLine(i * 50f * escala, 0f, i * 50f * escala, height.toFloat(), p); c.drawLine(0f, i * 50f * escala, width.toFloat(), i * 50f * escala, p) }
            p.color = 0xFF000000.toInt(); c.drawText("mapa ${width}x$height toques $toques", 20f, 60f, p); c.drawText("zoom " + "%.2f".format(escala), 20f, 100f, p); c.drawText(fim, 20f, 140f, p) }
    }) }
}
''')
mm=sys.argv[1] + '/app/src/main/AndroidManifest.xml'; x=open(mm,encoding='utf-8').read(); x=x.replace('</application>','<activity android:name=".Janelinha" android:exported="true" android:taskAffinity="mapa.teste" android:supportsPictureInPicture="true" android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation" /><activity android:name=".Mapa" android:exported="true" android:supportsPictureInPicture="true" android:taskAffinity="mapa.falso" android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density" /><activity android:name=".Retrato" android:exported="true" android:screenOrientation="portrait" /></application>').replace('<application','<uses-permission android:name="android.permission.HIDE_OVERLAY_WINDOWS" /><application android:usesCleartextTraffic="true"',1); open(mm,'w',encoding='utf-8').write(x)
ed('Musica.kt',[('enum class ComandoMusica','private val capasFalsas = HashMap<Long, Bitmap>()\n\nenum class ComandoMusica'),('        val atual = atual() ?: return EstadoMusica(','        val falsa = java.io.File(contexto.filesDir, "musica")\n        if (falsa.exists()) {\n            val foto = java.io.File(contexto.filesDir, "capa.jpg")\n            val imagem = if (foto.exists()) capasFalsas.getOrPut(foto.length()) { android.graphics.BitmapFactory.decodeFile(foto.path) } else null\n            return EstadoMusica(true, falsa.readText().trim(), "Artista de teste", imagem, SystemClock.elapsedRealtime() % 252_000, 252_000)\n        }\n        val atual = atual() ?: return EstadoMusica(')])
ed('Volume.kt',[('fun temBluetooth(contexto: Context) = ','fun temBluetooth(contexto: Context) = java.io.File(contexto.filesDir, "som").exists() || ')])
# O emulador nao tem Bluetooth: os pareados e a resposta vem de arquivos, e cada pedido fica anotado.
ed('ProcessoAjudante.kt',[('        val radio = bluetooth ?: return PedidosAjudante.SOM_RECUSADO\n','        java.io.File("/data/local/tmp/bt-pedidos").appendText("$endereco ligar=$ligar\\n")\n        java.io.File("/data/local/tmp/bt-resposta").takeIf { it.exists() }?.let { return it.readText().trim().toInt() }\n        val radio = bluetooth ?: return PedidosAjudante.SOM_RECUSADO\n'),
('        val radio = bluetooth?.takeIf { it.isEnabled } ?: return null\n','        java.io.File("/data/local/tmp/bt-pareados").takeIf { it.exists() }?.let { f -> return f.readLines().filter { it.isNotBlank() }.map { val (e, n, c) = it.split("|"); AparelhoSom(e, n, c == "1") } }\n        val radio = bluetooth?.takeIf { it.isEnabled } ?: return null\n')])
# No emulador todo toque parece do dedo: com o arquivo "dacentral", passa por toque da central.
ed('CamadaToque.kt',[('evento.device?.isExternal == true\n','(evento.device?.isExternal == true || java.io.File("/data/data/br.painelcentral/files/dacentral").exists())\n')])
# WhatsApp de mentira: a propria copia posta as notificacoes, com resposta, foto e audio.
ed('RegrasMensagens.kt',[('const val PACOTE = "com.whatsapp"','const val PACOTE = "br.painelcentral"')])
open(b+'Zap.kt','w',encoding='utf-8').write('''package br.painelcentral
import android.app.*
import android.content.*
import android.net.Uri
import android.os.ParcelFileDescriptor
/** am broadcast -n br.painelcentral/.Zap --es quem Mae --es texto oi [--ez grupo true] [--ez foto true] [--ei troca N] [--ez apaga true] */
class Zap : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val quem = i.getStringExtra("quem")!!
        val gerente = c.getSystemService(NotificationManager::class.java)
        gerente.createNotificationChannel(NotificationChannel("zap", "zap", NotificationManager.IMPORTANCE_HIGH))
        if (i.getBooleanExtra("apaga", false)) { gerente.cancel(quem, 1); return }
        val linhas = conversas.getOrPut(quem) { mutableListOf() }
        val resposta = RemoteInput.getResultsFromIntent(i)?.getCharSequence("r")?.toString()
        if (resposta != null) {
            java.io.File(c.filesDir, "respostas").appendText("$quem|$resposta\\n")
            if (java.io.File(c.filesDir, "calado").exists()) return
            linhas += Linha(null, resposta, System.currentTimeMillis(), false)
        } else {
            val nova = Linha(i.getStringExtra("de") ?: quem, i.getStringExtra("texto") ?: "", System.currentTimeMillis() - 1000L * i.getIntExtra("atras", 0), i.getBooleanExtra("foto", false))
            val troca = i.getIntExtra("troca", -1)
            if (troca >= 0) linhas[troca] = nova.copy(hora = linhas[troca].hora) else linhas += nova
        }
        val estilo = Notification.MessagingStyle(Person.Builder().setName("Eu").build()).setGroupConversation(i.getBooleanExtra("grupo", false))
        if (i.getBooleanExtra("grupo", false)) estilo.setConversationTitle(quem)
        for (l in linhas) estilo.addMessage(Notification.MessagingStyle.Message(l.texto, l.hora, l.de?.let { Person.Builder().setName(it).build() }).apply {
            if (l.foto) setData("image/jpeg", Uri.parse("content://br.painelcentral.zap.fotos/foto.jpg")) })
        val volta = PendingIntent.getBroadcast(c, quem.hashCode(), Intent(c, Zap::class.java).putExtra("quem", quem), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val acao = Notification.Action.Builder(null, "Responder", volta).addRemoteInput(RemoteInput.Builder("r").build()).build()
        gerente.notify(quem, 1, Notification.Builder(c, "zap").setSmallIcon(R.drawable.nota).setStyle(estilo).addAction(acao).build())
        if (i.getBooleanExtra("morta", false)) volta.cancel()
    }
    data class Linha(val de: String?, val texto: String, val hora: Long, val foto: Boolean)
    companion object { val conversas = mutableMapOf<String, MutableList<Linha>>() }
}
class ZapFotos : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(u: Uri, m: String) = ParcelFileDescriptor.open(java.io.File(context!!.filesDir, "foto.jpg"), ParcelFileDescriptor.MODE_READ_ONLY)!!
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(u: Uri) = "image/jpeg"
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
''')
x=open(mm,encoding='utf-8').read(); x=x.replace('</application>','<receiver android:name=".Zap" android:exported="true" /><provider android:name=".ZapFotos" android:authorities="br.painelcentral.zap.fotos" android:exported="false" android:grantUriPermissions="true" /></application>').replace('<application','<uses-permission android:name="android.permission.POST_NOTIFICATIONS" /><application',1); open(mm,'w',encoding='utf-8').write(x)
ed('Volume.kt',[('fun atual(contexto: Context) = som(contexto).getStreamVolume(AudioManager.STREAM_MUSIC)','fun atual(contexto: Context) = java.io.File(contexto.filesDir, "volume").takeIf { it.exists() }?.readText()?.trim()?.toInt()\n        ?: som(contexto).getStreamVolume(AudioManager.STREAM_MUSIC)')])
# Varredura dos toques (varrer-toques.py): com o arquivo "toques", todo botao so anota que foi tocado; "vista" troca de tela.
open(b+'Varredura.kt','w',encoding='utf-8').write('''package br.painelcentral
import android.graphics.Rect
import android.view.*
import android.view.inspector.WindowInspector
object Varredura {
    var trocar: ((Vista) -> Unit)? = null
    private val feitas = java.util.WeakHashMap<View, Boolean>()
    private var ligada = false
    fun ligar(c: android.content.Context) { if (ligada) return; ligada = true; val h = android.os.Handler(android.os.Looper.getMainLooper())
        h.post(object : Runnable { override fun run() { runCatching { passo(c) }.onFailure { java.io.File(c.filesDir, "toques-erro").writeText(it.stackTraceToString()) }; h.postDelayed(this, 100) } }) }
    private fun nome(v: View): String = v.contentDescription?.toString() ?: (v as? android.widget.TextView)?.text?.toString() ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).map { nome(g.getChildAt(it)) }.filter { it.isNotBlank() }.joinToString("/") }.orEmpty()
    private fun folhas(v: View, s: MutableList<View>) { if (v.visibility != View.VISIBLE) return; if (v.hasOnClickListeners() || v is android.widget.SeekBar) s += v; if (v is ViewGroup) for (i in 0 until v.childCount) folhas(v.getChildAt(i), s) }
    private fun dono(v: View, x: Int, y: Int): View? { val r = Rect(); if (v.visibility != View.VISIBLE || !v.getGlobalVisibleRect(r)) return null
        val o = IntArray(2); v.getLocationInWindow(o); if (!Rect(o[0], o[1], o[0] + v.width, o[1] + v.height).contains(x, y)) return null
        if (v is ViewGroup) for (i in v.childCount - 1 downTo 0) dono(v.getChildAt(i), x, y)?.let { return it }
        return v.takeIf { it.isClickable || it is SurfaceView || it is android.widget.SeekBar } }
    private fun textos(v: View, s: MutableList<String>) { if (v.visibility != View.VISIBLE) return; if (v is ViewGroup) for (i in 0 until v.childCount) textos(v.getChildAt(i), s)
        val l = (v as? android.widget.TextView)?.layout ?: return; val t = l.text
        for (i in 0 until l.lineCount) { val f = l.getLineEnd(i)
            if (i < l.lineCount - 1 && f in 1 until t.length && t[f - 1].isLetter() && t[f].isLetter()) s += "TEXTO|palavra quebrada|" + t.toString().replace(Char(10), ' ')
            if (l.getEllipsisCount(i) > 0) s += "TEXTO|cortado|" + v.text.toString().replace(Char(10), ' ') } }
    private fun passo(c: android.content.Context) {
        val pasta = c.filesDir; val f = java.io.File(pasta, "vista"); if (f.exists() && trocar != null) { val qual = f.readText().trim(); f.delete(); trocar!!(Vista.valueOf(qual)) }
        if (!java.io.File(pasta, "toques").exists()) return
        val linhas = mutableListOf<String>()
        for (raiz in WindowInspector.getGlobalWindowViews()) { val tela = raiz.display?.displayId ?: continue; if (tela == 0) continue
            val onde = IntArray(2); raiz.getLocationOnScreen(onde); val s = mutableListOf<View>(); folhas(raiz, s)
            for (v in s) { val r = Rect(); if (!v.getGlobalVisibleRect(r)) { linhas += "FORA|${nome(v)}"; continue }
                val o = IntArray(2); v.getLocationInWindow(o); var meus = 0
                for (i in 1..5) for (j in 1..5) if (dono(raiz, r.left + r.width() * i / 6, r.top + r.height() * j / 6) === v) meus++
                val n = nome(v).replace("|", " ").replace(Char(10), ' '); val real = v.width * v.height; val pct = if (real == 0) 0 else 100 * r.width() * r.height() / real
                linhas += "$tela|${onde[0] + r.left},${onde[1] + r.top},${r.width()},${r.height()}|$meus|$pct|${if (v.isEnabled) v.javaClass.simpleName else "desligado"}|$n"
                if (v !is android.widget.SeekBar && feitas.put(v, true) == null) v.setOnClickListener { java.io.File(pasta, "tocados.txt").appendText("$n${Char(10)}") } } }
        for (raiz in WindowInspector.getGlobalWindowViews()) if ((raiz.display?.displayId ?: 0) != 0) textos(raiz, linhas)
        java.io.File(pasta, "toques.txt").writeText(linhas.joinToString("${Char(10)}"))
    }
}
''')
ed('TelaPainel.kt',[('        Central.simular(applicationContext)\n','        Central.simular(applicationContext)\n        Varredura.ligar(applicationContext)\n        if (naCentral) Varredura.trocar = ::trocarVista\n')])

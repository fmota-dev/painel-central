package br.painelcentral

import android.annotation.SuppressLint
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.Closeable
import java.io.IOException
import java.math.BigInteger
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

/** Este celular ainda não autorizou a chave do painel na depuração. */
class SemAutorizacao : IOException("depuração não autorizada")

/** Conversa com a depuração deste mesmo celular, como o adb do PC faz. Só liga para o próprio aparelho. */
class ClienteAdb private constructor(private var ligacao: Socket) : Closeable {
    private fun enviar(comando: Int, arg0: Int, arg1: Int, conteudo: ByteArray = ByteArray(0)) =
        ligacao.getOutputStream().run {
            write(MensagemAdb(comando, arg0, arg1, conteudo).bytes())
            flush()
        }

    private fun ler() = MensagemAdb.ler(ligacao.getInputStream())

    private fun entrar(pedirAutorizacao: Boolean) {
        enviar(MensagemAdb.CONECTAR, VERSAO, MensagemAdb.MAXIMO, "host::\u0000".toByteArray())
        var assinou = false
        while (true) {
            val m = ler()
            when (m.comando) {
                MensagemAdb.CONECTAR -> return
                MensagemAdb.CIFRAR -> {
                    enviar(MensagemAdb.CIFRAR, VERSAO_CIFRA, 0)
                    ligacao = Chave.cifrar(ligacao)
                }

                MensagemAdb.AUTENTICAR -> {
                    if (m.arg0 != DESAFIO) throw IOException("autenticação desconhecida")
                    if (!assinou) {
                        assinou = true
                        enviar(MensagemAdb.AUTENTICAR, ASSINATURA, 0, Chave.assinar(m.conteudo))
                    } else {
                        // Mandar a chave abre uma pergunta na tela: só quando a pessoa pediu.
                        if (!pedirAutorizacao) throw SemAutorizacao()
                        ligacao.soTimeout = ESPERA_PESSOA_MS
                        enviar(MensagemAdb.AUTENTICAR, CHAVE_PUBLICA, 0, Chave.publica())
                    }
                }

                else -> throw IOException("resposta inesperada")
            }
        }
    }

    /** Pede [servico] e espera ele terminar. */
    fun executar(servico: String) {
        enviar(MensagemAdb.ABRIR, 1, 0, "$servico\u0000".toByteArray())
        var aceito = false
        while (true) {
            val m = try {
                ler()
            } catch (e: java.io.EOFException) {
                // tcpip: a depuração reinicia e derruba a conversa.
                return
            }
            when (m.comando) {
                MensagemAdb.PRONTO -> aceito = true
                MensagemAdb.ESCREVER -> enviar(MensagemAdb.PRONTO, 1, m.arg0)
                MensagemAdb.FECHAR -> if (aceito) return else throw IOException("a depuração recusou o pedido")
            }
        }
    }

    override fun close() = ligacao.close()

    companion object {
        private const val VERSAO = 0x01000001
        private const val VERSAO_CIFRA = 0x01000000
        private const val DESAFIO = 1
        private const val ASSINATURA = 2
        private const val CHAVE_PUBLICA = 3
        private const val ESPERA_MS = 3000
        private const val ESPERA_PESSOA_MS = 30_000

        fun abrir(porta: Int, pedirAutorizacao: Boolean = false): ClienteAdb {
            val ligacao = Socket()
            try {
                ligacao.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), porta), 300)
                ligacao.soTimeout = ESPERA_MS
                ligacao.tcpNoDelay = true
                return ClienteAdb(ligacao).apply { entrar(pedirAutorizacao) }
            } catch (e: Exception) {
                ligacao.close()
                throw e
            }
        }
    }

    /** Fica no cofre do Android: nem o próprio app consegue lê-la. */
    private object Chave {
        private const val NOME = "depuracao"
        private const val COFRE = "AndroidKeyStore"

        private val guardada: KeyStore.PrivateKeyEntry by lazy {
            val cofre = KeyStore.getInstance(COFRE).apply { load(null) }
            if (!cofre.containsAlias(NOME)) criar()
            cofre.getEntry(NOME, null) as KeyStore.PrivateKeyEntry
        }

        private fun criar() {
            val usos = KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, COFRE).run {
                initialize(
                    KeyGenParameterSpec.Builder(NOME, usos).setKeySize(2048)
                        .setCertificateSubject(X500Principal("CN=painel-central"))
                        .setCertificateSerialNumber(BigInteger.ONE)
                        // Sem resumo e sem preenchimento: quem os faz é a cifra da conexão, como a documentação pede.
                        .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
                generateKeyPair()
            }
        }

        fun assinar(desafio: ByteArray): ByteArray = Signature.getInstance("NONEwithRSA").run {
            initSign(guardada.privateKey)
            update(RegrasAdb.paraAssinar(desafio))
            sign()
        }

        fun publica(): ByteArray {
            val chave = guardada.certificate.publicKey as RSAPublicKey
            return RegrasAdb.chavePublica(chave.modulus, chave.publicExponent, "painel-central")
        }

        fun cifrar(aberta: Socket): Socket {
            val contexto = SSLContext.getInstance("TLSv1.3")
            contexto.init(arrayOf(Apresentacao), arrayOf(MesmoAparelho), null)
            val cifrada = contexto.socketFactory.createSocket(aberta, "localhost", aberta.port, true) as SSLSocket
            cifrada.useClientMode = true
            cifrada.startHandshake()
            return cifrada
        }

        private object Apresentacao : X509ExtendedKeyManager() {
            override fun chooseClientAlias(tipos: Array<String>?, emissores: Array<Principal>?, s: Socket?) = NOME
            override fun chooseEngineClientAlias(tipos: Array<String>?, emissores: Array<Principal>?, e: SSLEngine?) = NOME
            override fun getClientAliases(tipo: String?, emissores: Array<Principal>?) = arrayOf(NOME)
            override fun getCertificateChain(nome: String?) = arrayOf(guardada.certificate as X509Certificate)
            override fun getPrivateKey(nome: String?): PrivateKey = guardada.privateKey
            override fun chooseServerAlias(tipo: String?, emissores: Array<Principal>?, s: Socket?): String? = null
            override fun getServerAliases(tipo: String?, emissores: Array<Principal>?): Array<String>? = null
        }

        /** A depuração usa um certificado sem emissor, criado na hora; a conversa não sai do aparelho. */
        @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
        private object MesmoAparelho : X509TrustManager {
            override fun checkClientTrusted(cadeia: Array<X509Certificate>?, tipo: String?) = Unit
            override fun checkServerTrusted(cadeia: Array<X509Certificate>?, tipo: String?) = Unit
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
    }
}

package br.painelcentral

import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import javax.crypto.Cipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasAdbTest {
    @Test
    fun `mensagem tem o cabecalho do protocolo`() {
        val esperado = byteArrayOf(
            0x43, 0x4e, 0x58, 0x4e, 1, 0, 0, 1, 0, 0, 4, 0, 3, 0, 0, 0, 0x7f, 1, 0, 0,
            0xbc.toByte(), 0xb1.toByte(), 0xa7.toByte(), 0xb1.toByte(), 0x7f, 1, 0xff.toByte(),
        )
        assertArrayEquals(
            esperado, MensagemAdb(MensagemAdb.CONECTAR, 0x01000001, 256 * 1024, byteArrayOf(0x7f, 1, -1)).bytes(),
        )
        val lida = MensagemAdb.ler(ByteArrayInputStream(esperado))
        assertEquals(listOf(MensagemAdb.CONECTAR, 0x01000001, 256 * 1024), listOf(lida.comando, lida.arg0, lida.arg1))
        assertArrayEquals(byteArrayOf(0x7f, 1, -1), lida.conteudo)
    }

    @Test
    fun `outro servico na porta e recusado`() {
        assertThrows(IOException::class.java) { MensagemAdb.ler(ByteArrayInputStream("HTTP/1.1 400 Bad Request\r\n\r\n".toByteArray())) }
        val enorme = MensagemAdb(MensagemAdb.ESCREVER, 1, 1).bytes().also { it[15] = 0x7f }
        assertThrows(IOException::class.java) { MensagemAdb.ler(ByteArrayInputStream(enorme)) }
        assertThrows(EOFException::class.java) { MensagemAdb.ler(ByteArrayInputStream(ByteArray(10))) }
    }

    /** Chave descartável feita por `adb keygen`: o texto tem de sair igual ao do arquivo .pub. */
    @Test
    fun `chave publica sai como a do adb`() {
        val modulo = BigInteger(
            "D707AA9383C6662BDFC15767FC9F099233497C3D39792F667BCDD89577F8B299CDFFB587AB1A5AC0D54D455A55BF4EE3325D" +
                "CFEAF21432370F8BDE9438448321DD51E6BBE3F157BAE6BCC261D959F3A22F9637CAE480BE2CD6907434B4456BF1373C7681" +
                "A09D92524ABE9BF59BFAB4BDF6BECF4015933CD519C5EC4C1D8E935763918BADB0CE554E9B2DD1390E39E6DE9AC55BB513C9" +
                "B39D9D547EB831FA76183E3B73739A7339C0C11C2136F2BC6EFD7BBDA7195180DAC385DF0A35E8D79136A43C054E3F3017DF" +
                "FD1B22129C59340EA840502B98B1FEFA21AF124B03E662785F1DA202641D920C027639A9E6E67BDC1C93448105F21A01E15A" +
                "95E7E50A88FD",
            16,
        )
        val texto = String(RegrasAdb.chavePublica(modulo, BigInteger.valueOf(65537), "painel"))
        assertEquals(
            "QAAAAKsrBE39iArl55Va4QEa8gWBRJMc3Hvm5qk5dgIMkh1kAqIdX3hi5gNLEq8h+v6xmCtQQKgONFmcEiIb/d8XMD9OBTykNpHX" +
                "6DUK34XD2oBRGae9e/1uvPI2IRzBwDlzmnNzOz4YdvoxuH5UnZ2zyRO1W8Wa3uY5DjnRLZtOVc6wrYuRY1eTjh1M7MUZ1TyTFUDP" +
                "vva9tPqb9Zu+SlKSnaCBdjw38WtFtDR0kNYsvoDkyjeWL6LzWdlhwrzmulfx47vmUd0hg0Q4lN6LDzcyFPLqz10y406/VVpFTdXA" +
                "Whqrh7X/zZmy+HeV2M17Zi95OT18STOSCZ/8Z1fB3ytmxoOTqgfXAdr4TNKkBJnwN8Q1VH6le+zhnFfnAPWFLbwO63gV9nwUuxFv" +
                "xxra4qAmO07Q8+7n/IIEO6m4r1ipNUuJ3+eBxiBYpSpbA+9gw0GOx64K4/hzSz9YgNK0DK7W7Sds/rZfO7vLtB7Q/vbFiK8VkPjI" +
                "2W+Qc3+D2la+xyDBkek44mxIR1SLB5o6YQNZpU4MGzvgDSZFVWh5Px7N8N0wh8IWvRPVFpXKEagOMVc+W5w/98Ava/7z+0qdQx7h" +
                "oMPl2ZoZ7aWXgR0Cr+nYZzl5D4sfOLzEAKkwrIJEqkIVD1JuaxG2mci4OD1LTcahFNixq5XtYDrEeiGv6kb+T8B2kXE+hgEAAQA= painel\u0000",
            texto,
        )
    }

    /** O adbd confere com RSA_verify de SHA-1, tomando o desafio como o resumo. */
    @Test
    fun `desafio assinado e o que a depuracao confere`() {
        val chaves = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val texto = "qualquer".toByteArray()
        val desafio = java.security.MessageDigest.getInstance("SHA-1").digest(texto)
        val assinatura = Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
            init(Cipher.ENCRYPT_MODE, chaves.private)
            doFinal(RegrasAdb.paraAssinar(desafio))
        }
        val confere = Signature.getInstance("SHA1withRSA").run {
            initVerify(chaves.public)
            update(texto)
            verify(assinatura)
        }
        assertEquals(true, confere)
        assertThrows(IOException::class.java) { RegrasAdb.paraAssinar(ByteArray(300)) }
    }

    @Test
    fun `comando so aceita um caminho de apk`() {
        val apk = "/data/app/~~ZTu3vh6bfu4r3KUGFDx7JA==/br.painelcentral-HliB4l8xW-U5S9S1zIXtwA==/base.apk"
        assertEquals(true, "CLASSPATH=$apk setsid app_process" in RegrasAdb.comandoLigar(apk))
        for (ruim in listOf("", "/a.apk; reboot", "/a b.apk", "\$(id)")) {
            assertThrows(IllegalArgumentException::class.java) { RegrasAdb.comandoLigar(ruim) }
        }
    }

    @Test
    fun `insiste quando a depuracao recusa ou demora, e nao quando falta autorizacao`() {
        assertTrue(RegrasAdb.valeInsistir(java.net.ConnectException()))
        assertTrue(RegrasAdb.valeInsistir(java.net.SocketTimeoutException()))
        assertFalse(RegrasAdb.valeInsistir(SemAutorizacao()))
        assertFalse(RegrasAdb.valeInsistir(java.io.IOException("a depuração recusou o pedido")))
    }
}

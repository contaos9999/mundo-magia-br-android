package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class BackupCipherTest {
 @Test fun encryptRoundTripTamperAndWrongPassword(){
    val p="senha de teste local".toCharArray();val data="perfis fictícios".toByteArray()
    val a=BackupCipher.encrypt(data,p);val b=BackupCipher.encrypt(data,p)
    assertFalse(a.contentEquals(b));assertFalse(a.contentEquals(data))
    assertContentEquals(data,BackupCipher.decrypt(a,p))
    assertFails{BackupCipher.decrypt(a,"senha errada longa".toCharArray())}
    assertFails{BackupCipher.decrypt(a.copyOf().also{it[it.lastIndex]=(it.last().toInt() xor 1).toByte()},p)}
    assertFails{BackupCipher.decrypt(a.copyOf(20),p)}
    assertFails{BackupCipher.encrypt(data,"curta".toCharArray())}
    p.fill('\u0000')
 }
}

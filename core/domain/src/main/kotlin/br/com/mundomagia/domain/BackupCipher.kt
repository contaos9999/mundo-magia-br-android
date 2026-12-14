package br.com.mundomagia.domain

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Authenticated encrypted portable backup; format version 1. */
object BackupCipher {
    const val MAX_PAYLOAD=2*1024*1024
    const val MAX_FILE=MAX_PAYLOAD+64
    private val magic=byteArrayOf(77,77,66,1)
    private val random=SecureRandom()
    private fun key(password:CharArray,salt:ByteArray):ByteArray {
        require(password.size in 12..128){"Use senha de 12 a 128 caracteres"}
        val spec=PBEKeySpec(password,salt,210000,256)
        return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
    }
    fun encrypt(plain:ByteArray,password:CharArray):ByteArray {
        require(plain.isNotEmpty() && plain.size<=MAX_PAYLOAD)
        val salt=ByteArray(16).also(random::nextBytes);val iv=ByteArray(12).also(random::nextBytes)
        val header=magic+salt+iv;val k=key(password,salt)
        try{
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(k,"AES"),GCMParameterSpec(128,iv));cipher.updateAAD(header)
            return header+cipher.doFinal(plain)
        }finally{k.fill(0)}
    }
    fun decrypt(file:ByteArray,password:CharArray):ByteArray {
        require(file.size in 49..MAX_FILE && file.copyOfRange(0,4).contentEquals(magic)){"Formato inválido"}
        val header=file.copyOfRange(0,32);val salt=header.copyOfRange(4,20);val iv=header.copyOfRange(20,32)
        val k=key(password,salt)
        try{
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(k,"AES"),GCMParameterSpec(128,iv));cipher.updateAAD(header)
            return cipher.doFinal(file,32,file.size-32).also{require(it.isNotEmpty()&&it.size<=MAX_PAYLOAD)}
        }finally{k.fill(0)}
    }
}

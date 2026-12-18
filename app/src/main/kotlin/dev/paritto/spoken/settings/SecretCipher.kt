package dev.paritto.spoken.settings

interface SecretCipher {
    fun encrypt(plain: String): String

    /** 復号できなければ例外を投げる */
    fun decrypt(encoded: String): String
}

package com.prg.inventorypro.utils

import android.util.Base64
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.DESKeySpec
import javax.crypto.spec.IvParameterSpec

object CryptoHelper {
    fun encryptPassword(password: String, useDefaultBase64: Boolean = true): String {
        return try {
            val keyBytes = Constants.DES_KEY_STRING.substring(0, 8).toByteArray(StandardCharsets.UTF_8)
            val keySpec = DESKeySpec(keyBytes)
            val key = SecretKeyFactory.getInstance("DES").generateSecret(keySpec)
            val iv = IvParameterSpec(keyBytes)
            val cipher = Cipher.getInstance("DES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, key, iv)
            val encoded = cipher.doFinal(password.toByteArray(StandardCharsets.UTF_8))
            val flag = if (useDefaultBase64) Base64.DEFAULT else Base64.NO_WRAP
            Base64.encodeToString(encoded, flag)
        } catch (e: Exception) {
            password
        }
    }
}

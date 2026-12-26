package io.github.vikramma27.railcomet.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Encryption for everything private. The master key lives in the phone's own key store and cannot be copied out of it. */
object Vault {
    private const val ALIAS = "railcomet"
    private val rnd = SecureRandom()
    fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }

    private fun master(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    fun seal(key: SecretKey, data: ByteArray): ByteArray { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key); return byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(data) }
    fun open(key: SecretKey, box: ByteArray): ByteArray { val n = box[0].toInt(); val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, box, 1, n)); return c.doFinal(box, 1 + n, box.size - 1 - n) }

    /** A random secret made once and kept wrapped by the master key. Null when an old one can no longer be opened. */
    @Synchronized fun secret(ctx: Context, name: String): ByteArray? {
        val p = ctx.getSharedPreferences("wrapped", Context.MODE_PRIVATE); val had = p.getString(name, null)
        if (had != null) return runCatching { open(master(), Base64.decode(had, Base64.NO_WRAP)) }.getOrNull()
        val s = random(32); p.edit().putString(name, Base64.encodeToString(seal(master(), s), Base64.NO_WRAP)).commit(); return s
    }
    fun forget(ctx: Context, name: String) { ctx.getSharedPreferences("wrapped", Context.MODE_PRIVATE).edit().remove(name).commit() }

    // Ticket PDFs and ID copies.
    private fun fileKey(ctx: Context) = SecretKeySpec(secret(ctx, "files") ?: error("files key lost"), "AES")
    private fun dir(ctx: Context) = File(ctx.filesDir, "vault").apply { mkdirs() }
    fun save(ctx: Context, id: String, data: ByteArray) { val f = File(dir(ctx), id); val part = File(dir(ctx), "$id.part"); part.writeBytes(seal(fileKey(ctx), data)); if (!part.renameTo(f)) { f.delete(); part.renameTo(f) } }
    fun load(ctx: Context, id: String): ByteArray? = runCatching { open(fileKey(ctx), File(dir(ctx), id).readBytes()) }.getOrNull()
    fun drop(ctx: Context, id: String) { File(dir(ctx), id).delete() }
    fun wipe(ctx: Context) { dir(ctx).deleteRecursively() }

    // The backup file: only the owner's password opens it.
    private const val ROUNDS = 600_000
    private fun fromPassword(pw: CharArray, salt: ByteArray) = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw, salt, ROUNDS, 256)).encoded, "AES")
    private val MARK = "RCB1".toByteArray()
    fun pack(data: ByteArray, pw: CharArray): ByteArray { val salt = random(16); return MARK + salt + seal(fromPassword(pw, salt), data) }
    /** Null when the password is wrong or the file is damaged. */
    fun unpack(file: ByteArray, pw: CharArray): ByteArray? { if (file.size < 40 || !file.copyOf(4).contentEquals(MARK)) return null; return runCatching { open(fromPassword(pw, file.copyOfRange(4, 20)), file.copyOfRange(20, file.size)) }.getOrNull() }
}

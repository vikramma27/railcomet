package io.github.vikramma27.railcomet.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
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

    /** Reads the master key and never makes one. A test can put a key store that does not answer in its place. */
    @Volatile var kept: () -> SecretKey? = { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(ALIAS, null) as? SecretKey }
    private fun make(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
        init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
    }.generateKey()
    fun seal(key: SecretKey, data: ByteArray): ByteArray { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key); return byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(data) }
    fun open(key: SecretKey, box: ByteArray): ByteArray { val n = box[0].toInt(); val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, box, 1, n)); return c.doFinal(box, 1 + n, box.size - 1 - n) }

    /** What became of a saved secret. Busy means that the key store did not answer properly, which passes. Only Gone is final. */
    sealed interface Look { class Here(val key: ByteArray) : Look; data object Gone : Look; data object Busy : Look }
    /** A random secret made once and kept wrapped by the master key. */
    @Synchronized fun look(ctx: Context, name: String): Look {
        val p = ctx.getSharedPreferences("wrapped", Context.MODE_PRIVATE); val had = p.getString(name, null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull()?.takeIf { b -> b.size > 28 } ?: return Look.Gone }
        return try {
            val key = kept()
            if (had != null) { if (key == null) Look.Gone else Look.Here(open(key, had)) }
            // A new master key replaces the old one for good, so it is made only while nothing depends on an old one.
            else if (key == null && p.all.isNotEmpty()) Look.Busy
            else { val s = random(32); if (p.edit().putString(name, Base64.encodeToString(seal(key ?: make(), s), Base64.NO_WRAP)).commit()) Look.Here(s) else Look.Busy }
        } catch (e: Exception) {
            Log.w("Railcomet", "key store: ${e.javaClass.simpleName}")
            if (generateSequence<Throwable>(e) { it.cause }.take(6).any { it is KeyPermanentlyInvalidatedException || it is AEADBadTagException }) Look.Gone else Look.Busy
        }
    }
    fun forget(ctx: Context, name: String) { ctx.getSharedPreferences("wrapped", Context.MODE_PRIVATE).edit().remove(name).commit() }

    // Ticket PDFs and ID copies.
    private fun fileKey(ctx: Context): SecretKey { repeat(5) { val r = look(ctx, "files"); if (r is Look.Here) return SecretKeySpec(r.key, "AES"); Thread.sleep(200) }; error("The key for files cannot be read") }
    private fun dir(ctx: Context) = File(ctx.filesDir, "vault").apply { mkdirs() }
    fun save(ctx: Context, id: String, data: ByteArray) { Repo.disk(); val f = File(dir(ctx), id); val part = File(dir(ctx), "$id.part"); part.writeBytes(seal(fileKey(ctx), data)); if (!part.renameTo(f)) { f.delete(); part.renameTo(f) } }
    fun load(ctx: Context, id: String): ByteArray? = runCatching { open(fileKey(ctx), File(dir(ctx), id).readBytes()) }.getOrNull()
    fun drop(ctx: Context, id: String) { File(dir(ctx), id).delete() }
    /** Deletes ticket papers of more than a day ago whose names do not stand in [known]. */
    fun stray(ctx: Context, known: String) { dir(ctx).listFiles().orEmpty().filter { it.name.startsWith("pdf-") && System.currentTimeMillis() - it.lastModified() > 86_400_000 && it.name !in known }.forEach { it.delete() } }
    fun wipe(ctx: Context) { dir(ctx).deleteRecursively() }

    // The backup file: only the owner's password opens it.
    private const val ROUNDS = 600_000
    private fun fromPassword(pw: CharArray, salt: ByteArray) = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw, salt, ROUNDS, 256)).encoded, "AES")
    /** A random key of 32 bytes cannot be guessed, so the many rounds that protect a password would only cost battery. */
    private fun fromRandom(key: CharArray, salt: ByteArray) = SecretKeySpec(javax.crypto.Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt, "HmacSHA256")) }.doFinal(String(key).toByteArray()), "AES")
    private val MARK = "RCB1".toByteArray(); private val QUICK = "RCB2".toByteArray()
    /** [random] only for a key from [random] itself, never for something a person thought of. */
    fun pack(data: ByteArray, pw: CharArray, random: Boolean = false): ByteArray { val salt = random(16); return (if (random) QUICK else MARK) + salt + seal(if (random) fromRandom(pw, salt) else fromPassword(pw, salt), data) }
    /** Null when the password is wrong or the file is damaged. */
    fun unpack(file: ByteArray, pw: CharArray): ByteArray? { if (file.size < 40) return null; val quick = file.copyOf(4).contentEquals(QUICK); if (!quick && !file.copyOf(4).contentEquals(MARK)) return null; val salt = file.copyOfRange(4, 20); return runCatching { open(if (quick) fromRandom(pw, salt) else fromPassword(pw, salt), file.copyOfRange(20, file.size)) }.getOrNull() }
}

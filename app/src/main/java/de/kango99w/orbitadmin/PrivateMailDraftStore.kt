package de.kango99w.orbitadmin

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Explicitly saved text only; never includes attachments, cookies, passwords or handoff tokens. */
data class PrivateMailDraft(
    val from: String, val to: String, val cc: String, val bcc: String,
    val subject: String, val text: String, val schedule: String, val requestId: String
) {
    fun valid(): Boolean = from in NativePrivateMailClient.SENDERS &&
        to.length <= 1200 && cc.length <= 1000 && bcc.length <= 1000 &&
        subject.length <= 200 && text.length <= 20000 && schedule.length <= 40 &&
        try { UUID.fromString(requestId).toString() == requestId } catch (_: Exception) { false }
    fun nonEmpty(): Boolean = listOf(to, cc, bcc, subject, text, schedule).any { it.isNotBlank() }
}

class PrivateMailDraftStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "orbit-private-drafts")
    private var writeEpoch = 0L
    @Synchronized fun epoch() = writeEpoch
    @Synchronized fun invalidate() { writeEpoch++ }
    companion object {
        private const val ALIAS = "orbit_private_draft_aes_gcm_v1"
        private const val MAX_BYTES = 150_000
        private const val MAX_AGE = 30L * 24 * 60 * 60 * 1000
        fun validOwner(owner: String) = owner.matches(Regex("^[A-Za-z0-9_.-]{1,32}$"))
    }
    private fun aad(owner: String) = ("orbit-private-draft-v1:" + owner).toByteArray(Charsets.UTF_8)
    private fun file(owner: String): AtomicFile {
        require(validOwner(owner))
        val name = MessageDigest.getInstance("SHA-256").digest(aad(owner))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return AtomicFile(File(directory, name + ".draft"))
    }
    private fun secret(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    @Synchronized fun save(owner: String, draft: PrivateMailDraft, expectedEpoch: Long): Boolean {
        if (expectedEpoch != writeEpoch || !validOwner(owner) || !draft.valid() || !draft.nonEmpty()) return false
        return try {
            val payload = JSONObject().put("v", 1).put("saved", System.currentTimeMillis())
                .put("from", draft.from).put("to", draft.to).put("cc", draft.cc)
                .put("bcc", draft.bcc).put("subject", draft.subject).put("text", draft.text)
                .put("schedule", draft.schedule).put("request", draft.requestId)
                .toString().toByteArray(Charsets.UTF_8)
            if (payload.size > MAX_BYTES) return false
            if (!directory.isDirectory && !directory.mkdirs()) return false
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secret(true) ?: return false)
            cipher.updateAAD(aad(owner))
            val encrypted = try { cipher.doFinal(payload) } finally { payload.fill(0) }
            if (cipher.iv.size != 12) return false
            val target = file(owner)
            val out = target.startWrite()
            try {
                out.write(cipher.iv)
                out.write(encrypted)
                target.finishWrite(out)
                true
            } catch (_: Exception) {
                target.failWrite(out)
                false
            }
        } catch (_: Exception) { false }
    }

    @Synchronized fun load(owner: String): PrivateMailDraft? {
        if (!validOwner(owner)) return null
        return try {
            val raw = file(owner).openRead().use { input ->
                val buffer = ByteArray(MAX_BYTES + 29)
                var n = 0
                while (n < buffer.size) {
                    val read = input.read(buffer, n, buffer.size - n)
                    if (read < 0) break
                    n += read
                }
                if (n !in 29..(MAX_BYTES + 28)) return null
                buffer.copyOf(n)
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret(false) ?: return null,
                GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            cipher.updateAAD(aad(owner))
            val plaintext = cipher.doFinal(raw, 12, raw.size - 12)
            val obj = try { JSONObject(String(plaintext, Charsets.UTF_8)) }
                finally { plaintext.fill(0) }
            val age = System.currentTimeMillis() - obj.getLong("saved")
            if (obj.getInt("v") != 1 || age !in 0..MAX_AGE) return null
            PrivateMailDraft(obj.getString("from"), obj.getString("to"), obj.getString("cc"),
                obj.getString("bcc"), obj.getString("subject"), obj.getString("text"),
                obj.getString("schedule"), obj.getString("request")).takeIf { it.valid() && it.nonEmpty() }
        } catch (_: Exception) { null }
    }

    @Synchronized fun delete(owner: String, expectedEpoch: Long): Boolean {
        if (expectedEpoch != writeEpoch) return false
        return try {
        val target = file(owner)
        target.delete()
        !target.baseFile.exists() && !File(target.baseFile.path + ".bak").exists() &&
            !File(target.baseFile.path + ".new").exists()
        } catch (_: Exception) { false }
    }

    /** Remove key and all encrypted slots on explicit local data erasure. */
    @Synchronized fun clearAll(): Boolean {
        writeEpoch++
        val keyRemoved = try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            ks.deleteEntry(ALIAS)
            !ks.containsAlias(ALIAS)
        } catch (_: Exception) { false }
        val filesRemoved = try { !directory.exists() || directory.deleteRecursively() }
            catch (_: Exception) { false }
        return keyRemoved && filesRemoved
    }
}

package com.example.data.sources.usb

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JCA cryptographic primitives required for reading APFS (Encrypted) and Windows
 * BitLocker / BitLocker To Go USB disks in userspace without native `.so` dependencies.
 */
object DiskCryptoEngine {

    /**
     * Computes Apple APFS Fletcher-64 checksum over `block[8..block.size)` and compares it
     * against the 64-bit little-endian checksum stored in `block[0..7]`.
     */
    fun verifyApfsFletcher64(block: ByteArray): Boolean {
        if (block.size < 16 || (block.size % 4) != 0) return false
        val stored = readLeLong(block, 0)
        return computeApfsFletcher64(block) == stored
    }

    fun computeApfsFletcher64(block: ByteArray): Long {
        var sum1 = 0L
        var sum2 = 0L
        val mod = 0xFFFFFFFFL
        var i = 8
        while (i + 4 <= block.size) {
            val word = readLeUInt(block, i)
            sum1 = (sum1 + word) % mod
            sum2 = (sum2 + sum1) % mod
            i += 4
        }
        val check1 = mod - ((sum1 + sum2) % mod)
        val check2 = mod - ((sum1 + check1) % mod)
        return (check2 shl 32) or (check1 and 0xFFFFFFFFL)
    }

    /**
     * PBKDF2-HMAC-SHA256 key derivation (used by APFS password keybags).
     */
    fun pbkdf2HmacSha256(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyLengthBytes * 8)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun sha256(vararg chunks: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        chunks.forEach { md.update(it) }
        return md.digest()
    }

    /**
     * RFC 3394 AES Key Unwrap (supports 128-bit and 256-bit KEK).
     * Returns unwrapped key bytes if the 64-bit integrity check value (`0xA6A6A6A6A6A6A6A6`) matches,
     * or `null` if the password/KEK is incorrect.
     */
    fun aesKeyUnwrapRfc3394(kek: ByteArray, wrapped: ByteArray): ByteArray? {
        if (wrapped.size < 24 || (wrapped.size % 8) != 0) return null
        val n = (wrapped.size / 8) - 1
        val a = wrapped.copyOfRange(0, 8)
        val r = Array(n) { idx -> wrapped.copyOfRange((idx + 1) * 8, (idx + 2) * 8) }

        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"))
        val block = ByteArray(16)

        for (j in 5 downTo 0) {
            for (i in n downTo 1) {
                val t = (n.toLong() * j.toLong()) + i.toLong()
                System.arraycopy(a, 0, block, 0, 8)
                // XOR big-endian 64-bit counter t into A
                for (b in 0 until 8) {
                    block[7 - b] = (block[7 - b].toInt() xor ((t ushr (b * 8)) and 0xFFL).toInt()).toByte()
                }
                System.arraycopy(r[i - 1], 0, block, 8, 8)
                val dec = cipher.doFinal(block)
                System.arraycopy(dec, 0, a, 0, 8)
                System.arraycopy(dec, 8, r[i - 1], 0, 8)
            }
        }

        // Verify RFC 3394 default IV: 0xA6 repeated 8 times
        var diff = 0
        for (b in 0 until 8) {
            diff = diff or ((a[b].toInt() and 0xFF) xor 0xA6)
        }
        if (diff != 0) return null

        val out = ByteArray(n * 8)
        for (i in 0 until n) {
            System.arraycopy(r[i], 0, out, i * 8, 8)
        }
        return out
    }

    /**
     * RFC 3394 AES Key Wrap (useful for unit test round-trip verification).
     */
    fun aesKeyWrapRfc3394(kek: ByteArray, plaintext: ByteArray): ByteArray {
        require(plaintext.size >= 16 && plaintext.size % 8 == 0)
        val n = plaintext.size / 8
        val a = ByteArray(8) { 0xA6.toByte() }
        val r = Array(n) { idx -> plaintext.copyOfRange(idx * 8, (idx + 1) * 8) }

        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"))
        val block = ByteArray(16)

        for (j in 0..5) {
            for (i in 1..n) {
                System.arraycopy(a, 0, block, 0, 8)
                System.arraycopy(r[i - 1], 0, block, 8, 8)
                val enc = cipher.doFinal(block)
                System.arraycopy(enc, 0, a, 0, 8)
                val t = (n.toLong() * j.toLong()) + i.toLong()
                for (b in 0 until 8) {
                    a[7 - b] = (a[7 - b].toInt() xor ((t ushr (b * 8)) and 0xFFL).toInt()).toByte()
                }
                System.arraycopy(enc, 8, r[i - 1], 0, 8)
            }
        }

        val out = ByteArray((n + 1) * 8)
        System.arraycopy(a, 0, out, 0, 8)
        for (i in 0 until n) {
            System.arraycopy(r[i], 0, out, (i + 1) * 8, 8)
        }
        return out
    }

    /**
     * IEEE P1619 AES-XTS decryption of a single data unit (e.g., 512-byte sector).
     * Supports AES-128-XTS (16-byte key1 + 16-byte key2) and AES-256-XTS (32-byte key1 + 32-byte key2).
     * `tweakValue` is encoded as a 128-bit little-endian integer.
     */
    fun aesXtsDecryptUnit(
        key1: ByteArray,
        key2: ByteArray,
        tweakValue: Long,
        ciphertext: ByteArray,
        offset: Int = 0,
        length: Int = ciphertext.size - offset
    ): ByteArray {
        val encTweakCipher = Cipher.getInstance("AES/ECB/NoPadding")
        encTweakCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key2, "AES"))
        val decDataCipher = Cipher.getInstance("AES/ECB/NoPadding")
        decDataCipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key1, "AES"))
        return aesXtsDecryptUnitWithCiphers(decDataCipher, encTweakCipher, tweakValue, ciphertext, offset, length)
    }

    fun aesXtsDecryptUnitWithCiphers(
        decDataCipher: Cipher,
        encTweakCipher: Cipher,
        tweakValue: Long,
        ciphertext: ByteArray,
        offset: Int = 0,
        length: Int = ciphertext.size - offset
    ): ByteArray {
        require(length >= 16 && length % 16 == 0) { "XTS unit length must be a multiple of 16 bytes" }
        val tweakBytes = ByteArray(16)
        writeLeLong(tweakBytes, 0, tweakValue)
        val t = encTweakCipher.doFinal(tweakBytes)

        val out = ByteArray(length)
        val buf = ByteArray(16)
        var pos = 0
        while (pos < length) {
            for (i in 0 until 16) {
                buf[i] = (ciphertext[offset + pos + i].toInt() xor t[i].toInt()).toByte()
            }
            val dec = decDataCipher.doFinal(buf)
            for (i in 0 until 16) {
                out[pos + i] = (dec[i].toInt() xor t[i].toInt()).toByte()
            }
            gf128MulAlpha(t)
            pos += 16
        }
        return out
    }

    /**
     * IEEE P1619 AES-XTS encryption (for unit test verification).
     */
    fun aesXtsEncryptUnit(
        key1: ByteArray,
        key2: ByteArray,
        tweakValue: Long,
        plaintext: ByteArray
    ): ByteArray {
        require(plaintext.size >= 16 && plaintext.size % 16 == 0)
        val encTweakCipher = Cipher.getInstance("AES/ECB/NoPadding")
        encTweakCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key2, "AES"))
        val encDataCipher = Cipher.getInstance("AES/ECB/NoPadding")
        encDataCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key1, "AES"))

        val tweakBytes = ByteArray(16)
        writeLeLong(tweakBytes, 0, tweakValue)
        val t = encTweakCipher.doFinal(tweakBytes)

        val out = ByteArray(plaintext.size)
        val buf = ByteArray(16)
        var pos = 0
        while (pos < plaintext.size) {
            for (i in 0 until 16) {
                buf[i] = (plaintext[pos + i].toInt() xor t[i].toInt()).toByte()
            }
            val enc = encDataCipher.doFinal(buf)
            for (i in 0 until 16) {
                out[pos + i] = (enc[i].toInt() xor t[i].toInt()).toByte()
            }
            gf128MulAlpha(t)
            pos += 16
        }
        return out
    }

    /** Multiplies a 128-bit little-endian GF(2^128) element by x mod (x^128 + x^7 + x^2 + x + 1). */
    private fun gf128MulAlpha(t: ByteArray) {
        var carry = 0
        for (i in 0 until 16) {
            val v = t[i].toInt() and 0xFF
            val nextCarry = (v ushr 7) and 1
            t[i] = (((v shl 1) or carry) and 0xFF).toByte()
            carry = nextCarry
        }
        if (carry != 0) {
            t[0] = (t[0].toInt() xor 0x87).toByte()
        }
    }

    /**
     * BitLocker key stretching: chains SHA-256 for 1,048,576 (`0x100000`) iterations over the
     * 88-byte structure `[prevHash(32) | initialHash(32) | salt(16) | counterLE(8)]`.
     */
    fun bitLockerStretchHash(
        initialHash32: ByteArray,
        salt16: ByteArray,
        iterations: Int = 0x100000
    ): ByteArray {
        require(initialHash32.size == 32 && salt16.size == 16)
        val md = MessageDigest.getInstance("SHA-256")
        val state = ByteArray(88)
        System.arraycopy(initialHash32, 0, state, 32, 32)
        System.arraycopy(salt16, 0, state, 64, 16)
        val digestBuf = ByteArray(32)

        for (i in 0 until iterations) {
            writeLeLong(state, 80, i.toLong())
            md.update(state, 0, 88)
            md.digest(digestBuf, 0, 32)
            System.arraycopy(digestBuf, 0, state, 0, 32)
        }
        return state.copyOfRange(0, 32)
    }

    /**
     * Derives the 32-byte BitLocker initial hash from a user password:
     * `SHA256(SHA256(UTF16_LE(password)))`.
     */
    fun bitLockerPasswordInitialHash(password: String): ByteArray {
        val utf16Le = password.toByteArray(Charsets.UTF_16LE)
        return sha256(sha256(utf16Le))
    }

    /**
     * Parses a 48-digit BitLocker Recovery Password (`XXXXXX-XXXXXX-...`, 8 groups of 6 digits),
     * verifies every group's divisibility by 11, converts each group `g / 11` to uint16 LE (16 bytes),
     * and returns `SHA256(key16)`. Returns `null` if the string is not a valid 48-digit recovery key.
     */
    fun bitLockerRecoveryPasswordInitialHash(recoveryPassword: String): ByteArray? {
        val digitsOnly = recoveryPassword.filter { it.isDigit() }
        if (digitsOnly.length != 48) return null
        val raw16 = ByteArray(16)
        for (group in 0 until 8) {
            val part = digitsOnly.substring(group * 6, (group + 1) * 6).toIntOrNull() ?: return null
            if (part % 11 != 0) return null
            val v = part / 11
            if (v > 0xFFFF) return null
            raw16[group * 2] = (v and 0xFF).toByte()
            raw16[group * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return sha256(raw16)
    }

    /**
     * NIST SP 800-38C AES-CCM decryption (12-byte nonce, 16-byte MAC, zero AAD) used by BitLocker
     * to unwrap VMK and FVEK metadata datums (`L = 15 - 12 = 3`, `M = 16`).
     * Returns decrypted plaintext if MAC verifies, or `null` on authentication failure.
     */
    fun aesCcmDecrypt(
        key: ByteArray,
        nonce12: ByteArray,
        ciphertext: ByteArray,
        mac16: ByteArray
    ): ByteArray? {
        if (nonce12.size != 12 || mac16.size != 16) return null
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))

        val q = 3 // 15 - nonce.size (12)
        val ctrBlock = ByteArray(16)
        ctrBlock[0] = (q - 1).toByte() // Flags for CTR: L' = q - 1 = 2
        System.arraycopy(nonce12, 0, ctrBlock, 1, 12)

        // S_0 = E(K, A_0) masks the MAC
        val s0 = cipher.doFinal(ctrBlock)
        val expectedT = ByteArray(16)
        for (i in 0 until 16) {
            expectedT[i] = (mac16[i].toInt() xor s0[i].toInt()).toByte()
        }

        // Decrypt ciphertext with CTR blocks A_1, A_2, ...
        val plaintext = ByteArray(ciphertext.size)
        var counter = 1
        var offset = 0
        while (offset < ciphertext.size) {
            ctrBlock[13] = ((counter ushr 16) and 0xFF).toByte()
            ctrBlock[14] = ((counter ushr 8) and 0xFF).toByte()
            ctrBlock[15] = (counter and 0xFF).toByte()
            val keystream = cipher.doFinal(ctrBlock)
            val take = minOf(16, ciphertext.size - offset)
            for (i in 0 until take) {
                plaintext[offset + i] = (ciphertext[offset + i].toInt() xor keystream[i].toInt()).toByte()
            }
            offset += take
            counter++
        }

        // Compute CBC-MAC over B_0 || plaintext
        val b0 = ByteArray(16)
        // Flags: Reserved(0) | Adata(0) | ((t-2)/2 << 3) | (q - 1)
        // For t=16, (16-2)/2 = 7 => 7 << 3 = 0x38; q-1 = 2 => 0x3A
        b0[0] = 0x3A.toByte()
        System.arraycopy(nonce12, 0, b0, 1, 12)
        val msgLen = plaintext.size
        b0[13] = ((msgLen ushr 16) and 0xFF).toByte()
        b0[14] = ((msgLen ushr 8) and 0xFF).toByte()
        b0[15] = (msgLen and 0xFF).toByte()

        var x = cipher.doFinal(b0)
        offset = 0
        val block = ByteArray(16)
        while (offset < plaintext.size) {
            block.fill(0)
            val take = minOf(16, plaintext.size - offset)
            System.arraycopy(plaintext, offset, block, 0, take)
            for (i in 0 until 16) {
                block[i] = (block[i].toInt() xor x[i].toInt()).toByte()
            }
            x = cipher.doFinal(block)
            offset += take
        }

        var diff = 0
        for (i in 0 until 16) {
            diff = diff or (x[i].toInt() xor expectedT[i].toInt())
        }
        return if (diff == 0) plaintext else null
    }

    /**
     * NIST SP 800-38C AES-CCM encryption (for unit test round-trip verification).
     */
    fun aesCcmEncrypt(
        key: ByteArray,
        nonce12: ByteArray,
        plaintext: ByteArray
    ): Pair<ByteArray, ByteArray> {
        require(nonce12.size == 12)
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))

        val b0 = ByteArray(16)
        b0[0] = 0x3A.toByte()
        System.arraycopy(nonce12, 0, b0, 1, 12)
        b0[13] = ((plaintext.size ushr 16) and 0xFF).toByte()
        b0[14] = ((plaintext.size ushr 8) and 0xFF).toByte()
        b0[15] = (plaintext.size and 0xFF).toByte()

        var x = cipher.doFinal(b0)
        var offset = 0
        val block = ByteArray(16)
        while (offset < plaintext.size) {
            block.fill(0)
            val take = minOf(16, plaintext.size - offset)
            System.arraycopy(plaintext, offset, block, 0, take)
            for (i in 0 until 16) {
                block[i] = (block[i].toInt() xor x[i].toInt()).toByte()
            }
            x = cipher.doFinal(block)
            offset += take
        }

        val ctrBlock = ByteArray(16)
        ctrBlock[0] = 0x02.toByte()
        System.arraycopy(nonce12, 0, ctrBlock, 1, 12)
        val s0 = cipher.doFinal(ctrBlock)
        val mac = ByteArray(16) { i -> (x[i].toInt() xor s0[i].toInt()).toByte() }

        val ciphertext = ByteArray(plaintext.size)
        var counter = 1
        offset = 0
        while (offset < plaintext.size) {
            ctrBlock[13] = ((counter ushr 16) and 0xFF).toByte()
            ctrBlock[14] = ((counter ushr 8) and 0xFF).toByte()
            ctrBlock[15] = (counter and 0xFF).toByte()
            val ks = cipher.doFinal(ctrBlock)
            val take = minOf(16, plaintext.size - offset)
            for (i in 0 until take) {
                ciphertext[offset + i] = (plaintext[offset + i].toInt() xor ks[i].toInt()).toByte()
            }
            offset += take
            counter++
        }
        return ciphertext to mac
    }

    /**
     * BitLocker AES-CBC sector decryption where IV = `AES_ECB(fvek, sectorByteOffsetLE_16bytes)`.
     */
    fun bitLockerCbcDecryptSector(
        fvek: ByteArray,
        sectorByteOffset: Long,
        ciphertext: ByteArray
    ): ByteArray {
        val keySpec = SecretKeySpec(fvek, "AES")
        val ivInput = ByteArray(16)
        writeLeLong(ivInput, 0, sectorByteOffset)
        val ecb = Cipher.getInstance("AES/ECB/NoPadding")
        ecb.init(Cipher.ENCRYPT_MODE, keySpec)
        val iv = ecb.doFinal(ivInput)

        val cbc = Cipher.getInstance("AES/CBC/NoPadding")
        cbc.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(iv))
        return cbc.doFinal(ciphertext)
    }

    /**
     * Inverse Elephant Diffuser (BitLocker legacy AES-CBC + Diffuser mode).
     * Applies 3 rounds of inverse Diffuser B followed by 5 rounds of inverse Diffuser A,
     * then XORs the 32-byte sector key stream derived from `sectorByteOffset`.
     */
    fun bitLockerElephantDecryptSector(
        fvek: ByteArray,
        diffuserKey: ByteArray,
        sectorByteOffset: Long,
        ciphertext: ByteArray
    ): ByteArray {
        val afterCbc = bitLockerCbcDecryptSector(fvek, sectorByteOffset, ciphertext)
        val words = IntArray(afterCbc.size / 4) { idx ->
            readLeInt(afterCbc, idx * 4)
        }
        val n = words.size

        // Inverse Cycle B (3 rounds): Ra = [0, 10, 0, 25]
        repeat(3) {
            for (i in 0 until n) {
                val r = when (i and 3) {
                    1 -> 10
                    3 -> 25
                    else -> 0
                }
                val prev2 = words[(i - 2 + n) % n]
                val prev5 = words[(i - 5 + n) % n]
                words[i] = words[i] + (prev2 xor Integer.rotateLeft(prev5, r))
            }
        }
        // Inverse Cycle A (5 rounds): Rb = [0, 13, 0, 9]
        repeat(5) {
            for (i in 0 until n) {
                val r = when (i and 3) {
                    1 -> 13
                    3 -> 9
                    else -> 0
                }
                val prev2 = words[(i - 2 + n) % n]
                val prev5 = words[(i - 5 + n) % n]
                words[i] = words[i] + (prev2 xor Integer.rotateLeft(prev5, r))
            }
        }

        val out = ByteArray(afterCbc.size)
        for (i in words.indices) {
            writeLeInt(out, i * 4, words[i])
        }

        // XOR sector key: AES-256-ECB(diffuserKey, [offsetLE(8)|0..0]) || AES-256-ECB(diffuserKey, [offsetLE(8)|0..0xFF..])
        val keySpec = SecretKeySpec(diffuserKey, "AES")
        val ecb = Cipher.getInstance("AES/ECB/NoPadding")
        ecb.init(Cipher.ENCRYPT_MODE, keySpec)
        val blk1 = ByteArray(16)
        writeLeLong(blk1, 0, sectorByteOffset)
        val blk2 = blk1.copyOf()
        blk2[15] = 0xFF.toByte()
        val sk1 = ecb.doFinal(blk1)
        val sk2 = ecb.doFinal(blk2)
        val sectorKey = sk1 + sk2
        for (i in out.indices) {
            out[i] = (out[i].toInt() xor sectorKey[i % 32].toInt()).toByte()
        }
        return out
    }

    fun readLeUShort(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun readLeInt(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    fun readLeUInt(data: ByteArray, offset: Int): Long {
        return readLeInt(data, offset).toLong() and 0xFFFFFFFFL
    }

    fun readLeLong(data: ByteArray, offset: Int): Long {
        return ByteBuffer.wrap(data, offset, 8).order(ByteOrder.LITTLE_ENDIAN).long
    }

    fun writeLeInt(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    fun writeLeLong(data: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            data[offset + i] = ((value ushr (i * 8)) and 0xFFL).toByte()
        }
    }
}

package com.example.data.sources.usb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiskCryptoEngineTest {

    @Test
    fun rfc3394_officialAes128VectorAndWrongKeyRejection() {
        // RFC 3394 Section 4.1: Wrap 128 bits of Key Data with a 128-bit KEK
        val kek = hex("000102030405060708090A0B0C0D0E0F")
        val keyData = hex("00112233445566778899AABBCCDDEEFF")
        val expectedCipher = hex("1FA68B0A8112B447AEF34BD8FB5A7B829D3E862371D2CFE5")

        val wrapped = DiskCryptoEngine.aesKeyWrapRfc3394(kek, keyData)
        assertArrayEquals(expectedCipher, wrapped)

        val unwrapped = DiskCryptoEngine.aesKeyUnwrapRfc3394(kek, expectedCipher)
        assertArrayEquals(keyData, unwrapped)

        val wrongKek = kek.copyOf().apply { this[0] = (this[0].toInt() xor 0xFF).toByte() }
        assertNull(DiskCryptoEngine.aesKeyUnwrapRfc3394(wrongKek, expectedCipher))
    }

    @Test
    fun rfc3394_officialAes256Vector() {
        // RFC 3394 Section 4.6: Wrap 256 bits of Key Data with a 256-bit KEK (APFS VEK/KEK size)
        val kek = hex("000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F")
        val keyData = hex("00112233445566778899AABBCCDDEEFF000102030405060708090A0B0C0D0E0F")
        val expectedCipher = hex("28C9F404C4B810F4CBCCB35CFB87F8263F5786E2D80ED326CBC7F0E71A99F43BFB988B9B7A02DD21")

        val wrapped = DiskCryptoEngine.aesKeyWrapRfc3394(kek, keyData)
        assertArrayEquals(expectedCipher, wrapped)

        val unwrapped = DiskCryptoEngine.aesKeyUnwrapRfc3394(kek, expectedCipher)
        assertArrayEquals(keyData, unwrapped)
    }

    @Test
    fun aesXts128And256_sectorRoundTripAndTweakSensitivity() {
        val k1 = ByteArray(16) { (it + 1).toByte() }
        val k2 = ByteArray(16) { (it + 33).toByte() }
        val sector = ByteArray(512) { ((it * 31) and 0xFF).toByte() }

        val enc = DiskCryptoEngine.aesXtsEncryptUnit(k1, k2, tweakValue = 42L, plaintext = sector)
        assertFalse(sector.contentEquals(enc))

        val dec = DiskCryptoEngine.aesXtsDecryptUnit(k1, k2, tweakValue = 42L, ciphertext = enc)
        assertArrayEquals(sector, dec)

        val wrongTweakDec = DiskCryptoEngine.aesXtsDecryptUnit(k1, k2, tweakValue = 43L, ciphertext = enc)
        assertFalse(sector.contentEquals(wrongTweakDec))

        // AES-256-XTS (BitLocker XTS-256)
        val k1_256 = ByteArray(32) { (it + 5).toByte() }
        val k2_256 = ByteArray(32) { (it + 77).toByte() }
        val enc256 = DiskCryptoEngine.aesXtsEncryptUnit(k1_256, k2_256, tweakValue = 1024L, plaintext = sector)
        val dec256 = DiskCryptoEngine.aesXtsDecryptUnit(k1_256, k2_256, tweakValue = 1024L, ciphertext = enc256)
        assertArrayEquals(sector, dec256)
    }

    @Test
    fun aesCcm256_roundTripAndMacTamperRejection() {
        val key = ByteArray(32) { (it * 7).toByte() }
        val nonce = ByteArray(12) { (it + 10).toByte() }
        val plaintext = ByteArray(44) { (it * 3).toByte() }

        val (ciphertext, mac) = DiskCryptoEngine.aesCcmEncrypt(key, nonce, plaintext)
        val decrypted = DiskCryptoEngine.aesCcmDecrypt(key, nonce, ciphertext, mac)
        assertArrayEquals(plaintext, decrypted)

        // Tamper 1 bit in MAC -> must fail authentication
        val badMac = mac.copyOf().apply { this[0] = (this[0].toInt() xor 0x01).toByte() }
        assertNull(DiskCryptoEngine.aesCcmDecrypt(key, nonce, ciphertext, badMac))
    }

    @Test
    fun apfsFletcher64_verifiesValidBlockAndRejectsCorruption() {
        val block = ByteArray(4096) { ((it * 17) and 0xFF).toByte() }
        val cksum = DiskCryptoEngine.computeApfsFletcher64(block)
        DiskCryptoEngine.writeLeLong(block, 0, cksum)
        assertTrue(DiskCryptoEngine.verifyApfsFletcher64(block))

        block[512] = (block[512].toInt() xor 0x80).toByte()
        assertFalse(DiskCryptoEngine.verifyApfsFletcher64(block))
    }

    @Test
    fun apfsDerParser_extractsNestedTags() {
        // SEQUENCE (29 = 0x1D bytes) { [3] 0x11223344, [4] 0x0186A0 (100000), [5] 16-byte salt }
        val der = hex("301D83041122334484030186A08510000102030405060708090A0B0C0D0E0F")
        assertArrayEquals(hex("11223344"), ApfsEncryptedVolume.extractDerTagBytes(der, 0x83))
        assertArrayEquals(hex("0186A0"), ApfsEncryptedVolume.extractDerTagBytes(der, 0x84))
        assertEquals(16, ApfsEncryptedVolume.extractDerTagBytes(der, 0x85)?.size)
    }

    @Test
    fun bitLockerRecoveryPassword_validatesDivisibleBy11Groups() {
        // 8 groups of 6 digits each divisible by 11 (e.g. 000011 -> 1)
        val validKey = "000011-000022-000033-000044-000055-000066-000077-000088"
        val hash = DiskCryptoEngine.bitLockerRecoveryPasswordInitialHash(validKey)
        assertNotNull(hash)
        assertEquals(32, hash!!.size)

        val invalidKey = "000012-000022-000033-000044-000055-000066-000077-000088"
        assertNull(DiskCryptoEngine.bitLockerRecoveryPasswordInitialHash(invalidKey))
    }

    @Test
    fun apfsSuperblockEncryptionFlag_readsOffset264NotOffset56() {
        val apsb = ByteArray(1024)
        // Offset 56 = apfs_incompatible_features (APFS_INCOMPAT_CASE_INSENSITIVE = 0x1)
        DiskCryptoEngine.writeLeLong(apsb, 56, 0x01L)
        // Offset 264 (0x108) = apfs_fs_flags (APFS_FS_ONEKEY = 0x08, APFS_FS_UNENCRYPTED = 0 -> ENCRYPTED)
        DiskCryptoEngine.writeLeLong(apsb, 264, 0x08L)
        assertTrue(ApfsEncryptedVolume.isVolumeEncryptedFromApsb(apsb))

        // Now set APFS_FS_UNENCRYPTED (bit 0) at offset 264 -> UNENCRYPTED
        DiskCryptoEngine.writeLeLong(apsb, 264, 0x01L)
        assertFalse(ApfsEncryptedVolume.isVolumeEncryptedFromApsb(apsb))
    }

    @Test
    fun apfsDirRecKeyName_parsesHashedAndUnhashedKeys() {
        val nameBytes = "Video.mp4\u0000".toByteArray(Charsets.UTF_8)

        // Case-insensitive j_drec_hashed_key_t: 8-byte hdr + 4-byte (len | hash<<10) + name
        val hashedKey = ByteArray(12 + nameBytes.size)
        val lenAndHash = nameBytes.size or (0x12345 shl 10)
        hashedKey[8] = (lenAndHash and 0xFF).toByte()
        hashedKey[9] = ((lenAndHash ushr 8) and 0xFF).toByte()
        hashedKey[10] = ((lenAndHash ushr 16) and 0xFF).toByte()
        hashedKey[11] = ((lenAndHash ushr 24) and 0xFF).toByte()
        System.arraycopy(nameBytes, 0, hashedKey, 12, nameBytes.size)
        assertEquals("Video.mp4", ApfsEncryptedVolume.parseDirRecKeyName(hashedKey, preferHashed = true))

        // Case-sensitive j_drec_key_t: 8-byte hdr + 2-byte len + name
        val unhashedKey = ByteArray(10 + nameBytes.size)
        unhashedKey[8] = (nameBytes.size and 0xFF).toByte()
        unhashedKey[9] = ((nameBytes.size ushr 8) and 0xFF).toByte()
        System.arraycopy(nameBytes, 0, unhashedKey, 10, nameBytes.size)
        assertEquals("Video.mp4", ApfsEncryptedVolume.parseDirRecKeyName(unhashedKey, preferHashed = false))
    }

    @Test
    fun ieeeP1619_officialAes128XtsVector1() {
        // IEEE P1619-2007 Annex B Vector 1: Key = 00..00 (32 bytes), i = 0, PTX = 00..00 (32 bytes)
        val k1 = ByteArray(16)
        val k2 = ByteArray(16)
        val plaintext = ByteArray(32)
        val expectedCipher = hex(
            "917CF69EBD68B2EC9B9FE9A3EADDA692" +
                "CD43D2F59598ED858C02C2652FBF922E"
        )
        // Verify our decrypt matches official IEEE P1619 ciphertext -> all-zero plaintext
        val decrypted = DiskCryptoEngine.aesXtsDecryptUnit(k1, k2, tweakValue = 0L, ciphertext = expectedCipher)
        assertArrayEquals(plaintext, decrypted)
        val encrypted = DiskCryptoEngine.aesXtsEncryptUnit(k1, k2, tweakValue = 0L, plaintext = plaintext)
        assertArrayEquals(expectedCipher, encrypted)
    }

    @Test
    fun apfsKeybagParser_alignsMultiEntriesTo16ByteBoundaries() {
        // Build a synthetic 4096-byte APFS Container Keybag block with 2 entries:
        // Entry 0 at offset 48: tag = 3 (UNLOCK_RECORDS), keyLen = 16 -> ends at 48+24+16 = 88 -> padded to 96!
        // Entry 1 at offset 96: tag = 2 (VOLUME_KEY), keyLen = 20 -> ends at 96+24+20 = 140
        val kb = ByteArray(4096)
        // kb_locker_t at offset 32: kl_version = 2, kl_nkeys = 2
        kb[32] = 2; kb[33] = 0
        kb[34] = 2; kb[35] = 0

        val volUuid = ByteArray(16) { (0xA0 + it).toByte() }
        val prangePayload = ByteArray(16) { (0x10 + it).toByte() }
        val vekPayload = ByteArray(20) { (0x50 + it).toByte() }

        // Entry 0 at 48
        System.arraycopy(volUuid, 0, kb, 48, 16)
        kb[64] = 3; kb[65] = 0 // ke_tag = 3
        kb[66] = 16; kb[67] = 0 // ke_keylen = 16
        System.arraycopy(prangePayload, 0, kb, 72, 16)

        // Entry 1 MUST sit at 96 (16-byte aligned after 88)
        System.arraycopy(volUuid, 0, kb, 96, 16)
        kb[112] = 2; kb[113] = 0 // ke_tag = 2
        kb[114] = 20; kb[115] = 0 // ke_keylen = 20
        System.arraycopy(vekPayload, 0, kb, 120, 20)

        val entries = ApfsEncryptedVolume.parseKeybagEntries(kb)
        assertEquals(2, entries.size)
        assertEquals(3, entries[0].tag)
        assertArrayEquals(volUuid, entries[0].uuid)
        assertArrayEquals(prangePayload, entries[0].data)

        assertEquals(2, entries[1].tag)
        assertArrayEquals(volUuid, entries[1].uuid)
        assertArrayEquals(vekPayload, entries[1].data)
    }

    private fun hex(s: String): ByteArray {
        return ByteArray(s.length / 2) { i ->
            s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

package com.candidate_manager.integration.calendar;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

@Component
@RequiredArgsConstructor
class TokenCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_LENGTH_BYTES = 32;
    private static final int NONCE_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final MicrosoftProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();

    String encrypt(String plainText) {
        byte[] nonce = new byte[NONCE_LENGTH_BYTES];
        secureRandom.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + cipherText.length)
                    .put(nonce).put(cipherText).array());
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot encrypt the calendar token", failure);
        }
    }

    String decrypt(String encrypted) {
        byte[] nonceAndCipherText = Base64.getDecoder().decode(encrypted);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_LENGTH_BITS, nonceAndCipherText, 0, NONCE_LENGTH_BYTES));
            byte[] plainText = cipher.doFinal(nonceAndCipherText, NONCE_LENGTH_BYTES, nonceAndCipherText.length - NONCE_LENGTH_BYTES);
            return new String(plainText, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot decrypt the calendar token", failure);
        }
    }

    private SecretKeySpec key() {
        byte[] key = Base64.getDecoder().decode(properties.tokenEncryptionKey());
        if (key.length != KEY_LENGTH_BYTES) {
            throw new IllegalStateException("microsoft.token-encryption-key must be %d bytes in Base64".formatted(KEY_LENGTH_BYTES));
        }
        return new SecretKeySpec(key, "AES");
    }
}

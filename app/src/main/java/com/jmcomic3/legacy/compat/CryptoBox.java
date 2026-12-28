package com.jmcomic3.legacy.compat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Low level crypto helpers kept in Java for API 19 compatibility and so the
 * Kotlin data layer never has to touch javax.crypto directly.
 */
public final class CryptoBox {

    private CryptoBox() {
    }

    public static String md5Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            char[] out = new char[bytes.length * 2];
            final char[] hex = "0123456789abcdef".toCharArray();
            for (int i = 0; i < bytes.length; i++) {
                int v = bytes[i] & 0xFF;
                out[i * 2] = hex[v >>> 4];
                out[i * 2 + 1] = hex[v & 0x0F];
            }
            return new String(out);
        } catch (Exception e) {
            throw new IllegalStateException("MD5 is not available", e);
        }
    }

    /**
     * Decrypts an AES-256/ECB/PKCS7 payload. {@code keyText} is the 32 byte
     * hex string produced by {@link #md5Hex(String)}.
     */
    public static String aesEcbDecrypt(String base64Payload, String keyText) throws Exception {
        byte[] cipherBytes = decodeBase64Lenient(base64Payload);
        byte[] keyBytes = keyText.getBytes(StandardCharsets.UTF_8);
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"));
        byte[] plain = cipher.doFinal(cipherBytes);
        return new String(plain, StandardCharsets.UTF_8);
    }

    /**
     * Android's Base64.DEFAULT tolerates whitespace, but the bootstrap text
     * file occasionally carries a BOM or stray characters; strip anything that
     * is not part of the base64 alphabet first.
     */
    public static byte[] decodeBase64Lenient(String text) {
        if (text == null) {
            return new byte[0];
        }
        StringBuilder clean = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '+' || c == '/' || c == '=') {
                clean.append(c);
            }
        }
        return android.util.Base64.decode(clean.toString(), android.util.Base64.DEFAULT);
    }
}

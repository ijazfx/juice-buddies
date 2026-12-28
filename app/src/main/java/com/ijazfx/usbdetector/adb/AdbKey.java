package com.ijazfx.usbdetector.adb;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;

/** RSA-2048 identity the target device remembers after "Always allow". */
public final class AdbKey {
    private static final int KEY_BYTES = 256;
    private static final byte[] SHA1_DIGEST_INFO = {
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private final RSAPrivateCrtKey key;

    private AdbKey(RSAPrivateCrtKey key) {
        this.key = key;
    }

    public static AdbKey generate() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(KEY_BYTES * 8);
        return new AdbKey((RSAPrivateCrtKey) generator.generateKeyPair().getPrivate());
    }

    public static AdbKey loadOrCreate(File file) throws IOException, GeneralSecurityException {
        if (file.exists()) {
            try {
                byte[] encoded = Files.readAllBytes(file.toPath());
                return new AdbKey((RSAPrivateCrtKey) KeyFactory.getInstance("RSA")
                        .generatePrivate(new PKCS8EncodedKeySpec(encoded)));
            } catch (GeneralSecurityException corrupt) {
                // Fall through; the user just has to authorise the new key.
            }
        }
        AdbKey created = generate();
        Files.write(file.toPath(), created.key.getEncoded());
        return created;
    }

    /** PKCS#1 v1.5 signature that treats the 20-byte token as an already computed SHA-1 digest. */
    public byte[] sign(byte[] token) throws GeneralSecurityException {
        byte[] block = new byte[KEY_BYTES];
        Arrays.fill(block, (byte) 0xff);
        block[0] = 0;
        block[1] = 1;
        int tokenAt = KEY_BYTES - token.length;
        int infoAt = tokenAt - SHA1_DIGEST_INFO.length;
        block[infoAt - 1] = 0;
        System.arraycopy(SHA1_DIGEST_INFO, 0, block, infoAt, SHA1_DIGEST_INFO.length);
        System.arraycopy(token, 0, block, tokenAt, token.length);
        Cipher cipher = Cipher.getInstance("RSA/ECB/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        return cipher.doFinal(block);
    }

    /** Android's RSAPublicKey struct, base64 encoded, followed by a label and NUL. */
    public byte[] publicKeyPayload(String label) {
        BigInteger n = key.getModulus();
        BigInteger word = BigInteger.ONE.shiftLeft(32);
        ByteBuffer struct = ByteBuffer.allocate(4 + 4 + KEY_BYTES * 2 + 4).order(ByteOrder.LITTLE_ENDIAN);
        struct.putInt(KEY_BYTES / 4);
        struct.putInt(n.mod(word).modInverse(word).negate().intValue());
        struct.put(littleEndian(n));
        struct.put(littleEndian(BigInteger.ONE.shiftLeft(KEY_BYTES * 16).mod(n)));
        struct.putInt(key.getPublicExponent().intValue());
        String text = Base64.getEncoder().encodeToString(struct.array()) + " " + label + "\0";
        return text.getBytes(StandardCharsets.UTF_8);
    }


    private static byte[] littleEndian(BigInteger value) {
        byte[] big = value.toByteArray();
        byte[] little = new byte[KEY_BYTES];
        for (int i = 0; i < KEY_BYTES && i < big.length; i++) little[i] = big[big.length - 1 - i];
        return little;
    }
}

package org.ikasan.testharness.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** ENC(...) values, as Ikasan modules encrypt their properties (jasypt-spring-boot's asymmetric encryptor). */
class EncryptionTest
{
    @TempDir
    Path dir;

    /** A key pair as PEM files, as openssl genpkey / rsa -pubout write them: [private, public]. */
    static Path[] keyPair(Path dir) throws Exception
    {
        Files.createDirectories(dir);
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        Base64.Encoder pem = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII));
        Path privateKey = dir.resolve("harness.pem");
        Path publicKey = dir.resolve("harness_pub.pem");
        Files.writeString(privateKey, "-----BEGIN PRIVATE KEY-----\n" + pem.encodeToString(pair.getPrivate().getEncoded())
            + "\n-----END PRIVATE KEY-----\n");
        Files.writeString(publicKey, "-----BEGIN PUBLIC KEY-----\n" + pem.encodeToString(pair.getPublic().getEncoded())
            + "\n-----END PUBLIC KEY-----\n");
        return new Path[]{privateKey, publicKey};
    }

    @Test
    void aValueEncryptedWithThePublicKeyIsDecryptedWithThePrivateKey() throws Exception
    {
        Path[] keys = keyPair(dir);
        String encrypted = Encryption.encrypt("pässword with spaces", keys[1]);
        assertThat(encrypted).startsWith("ENC(").endsWith(")").doesNotContain("password");
        assertThat(Encryption.isEncrypted(encrypted)).isTrue();
        assertThat(Encryption.decrypt(encrypted, keys[0])).isEqualTo("pässword with spaces");
    }

    /**
     * The format of jasypt-spring-boot's SimpleAsymmetricStringEncryptor, which Ikasan modules use: Base64 of the
     * UTF-8 text encrypted with Cipher "RSA". A value made that way, outside this class, is read.
     */
    @Test
    void aValueInTheIkasanModulesFormatIsRead() throws Exception
    {
        Path[] keys = keyPair(dir);
        Cipher cipher = Cipher.getInstance("RSA");
        cipher.init(Cipher.ENCRYPT_MODE, Encryption.publicKey(keys[1]));
        String module = "ENC(" + Base64.getEncoder().encodeToString(cipher.doFinal("sa".getBytes(StandardCharsets.UTF_8))) + ")";
        assertThat(Encryption.decrypt(module, keys[0])).isEqualTo("sa");
    }

    @Test
    void onlyEncValuesAreEncrypted()
    {
        assertThat(Encryption.isEncrypted("plain")).isFalse();
        assertThat(Encryption.isEncrypted("ENC(abc)")).isTrue();
        assertThat(Encryption.isEncrypted(null)).isFalse();
    }

    @Test
    void aKeyInTheOldRsaFormSaysHowToConvertIt() throws Exception
    {
        Path old = dir.resolve("old.pem");
        Files.writeString(old, "-----BEGIN RSA PRIVATE KEY-----\nAAAA\n-----END RSA PRIVATE KEY-----\n");
        assertThatThrownBy(() -> Encryption.decrypt("ENC(AAAA)", old)).hasMessageContaining("openssl pkcs8 -topk8");
    }
}

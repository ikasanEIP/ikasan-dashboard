package org.ikasan.testharness.config;

import javax.crypto.Cipher;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Encrypted setting values, as Ikasan modules encrypt their properties (the Ikasan developer guide, "Encrypting Clear
 * Text Passwords": jasypt-spring-boot's asymmetric encryptor). A value is written {@code ENC(<base64>)}: the UTF-8 text
 * encrypted with an RSA public key (PKCS#1 padding) and Base64 encoded. It is decrypted with the private key, a PEM file
 * in PKCS#8 form ({@code -----BEGIN PRIVATE KEY-----}, as {@code openssl genpkey -algorithm RSA} writes it). Values
 * encrypted for an Ikasan module with the same key pair are read here unchanged, and the other way round.
 */
public final class Encryption
{
    private static final Pattern ENCRYPTED = Pattern.compile("^\\s*ENC\\((.*)\\)\\s*$", Pattern.DOTALL);

    private Encryption()
    {
    }

    /** Whether the value is an encrypted one, {@code ENC(...)}. */
    public static boolean isEncrypted(String value)
    {
        return value != null && ENCRYPTED.matcher(value).matches();
    }

    /** The clear text of an {@code ENC(...)} value, decrypted with the private key PEM file. */
    public static String decrypt(String value, Path privateKeyPem)
    {
        Matcher m = ENCRYPTED.matcher(value);
        if (!m.matches())
        {
            throw new IllegalArgumentException("not an ENC(...) value");
        }
        try
        {
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.DECRYPT_MODE, privateKey(privateKeyPem));
            return new String(cipher.doFinal(Base64.getDecoder().decode(m.group(1).strip())), StandardCharsets.UTF_8);
        }
        catch (GeneralSecurityException | IllegalArgumentException e)
        {
            // never the value itself in a message
            throw new IllegalStateException("cannot decrypt an ENC(...) setting with the private key " + privateKeyPem
                + ": it was encrypted with another key pair, or is not whole (" + e.getClass().getSimpleName() + ")", e);
        }
    }

    /** The {@code ENC(...)} value of a clear text, encrypted with the public key PEM file. */
    public static String encrypt(String clearText, Path publicKeyPem)
    {
        try
        {
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.ENCRYPT_MODE, publicKey(publicKeyPem));
            return "ENC(" + Base64.getEncoder().encodeToString(cipher.doFinal(clearText.getBytes(StandardCharsets.UTF_8))) + ")";
        }
        catch (GeneralSecurityException e)
        {
            throw new IllegalStateException("cannot encrypt with the public key " + publicKeyPem + ": " + e.getMessage(), e);
        }
    }

    static PrivateKey privateKey(Path pem) throws GeneralSecurityException
    {
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(
            pem(pem, "PRIVATE KEY", "a private key in PKCS#8 form (-----BEGIN PRIVATE KEY-----, as openssl genpkey writes "
                + "it; convert an RSA PRIVATE KEY with: openssl pkcs8 -topk8 -nocrypt -in old.pem -out new.pem)")));
    }

    static PublicKey publicKey(Path pem) throws GeneralSecurityException
    {
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(
            pem(pem, "PUBLIC KEY", "a public key (-----BEGIN PUBLIC KEY-----, as openssl rsa -pubout writes it)")));
    }

    private static byte[] pem(Path file, String label, String expected)
    {
        String text;
        try
        {
            text = Files.readString(file);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("cannot read the key " + file + ": " + e.getMessage(), e);
        }
        String begin = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        int from = text.indexOf(begin);
        int to = text.indexOf(end);
        if (from < 0 || to < from)
        {
            throw new IllegalStateException(file + " is not " + expected);
        }
        return Base64.getMimeDecoder().decode(text.substring(from + begin.length(), to));
    }

    /** A path as settings give it: {@code ~} is the user's home. */
    public static Path path(String setting)
    {
        return Path.of(setting.startsWith("~") ? System.getProperty("user.home") + setting.substring(1) : setting);
    }
}

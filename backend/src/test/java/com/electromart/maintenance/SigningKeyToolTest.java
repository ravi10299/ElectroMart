package com.electromart.maintenance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SigningKeyToolTest {
    @TempDir Path temporary;

    @Test
    void generatedPemKeysInteroperateWithJcaSignaturesAndHavePrivatePermissions() throws Exception {
        Path directory = temporary.resolve("generated");
        SigningKeyTool.generate(directory);
        Path privatePath = directory.resolve("private.pem");
        Path publicPath = directory.resolve("public.pem");
        var factory = KeyFactory.getInstance("RSA");
        RSAPrivateKey privateKey = (RSAPrivateKey) factory.generatePrivate(new PKCS8EncodedKeySpec(
                decodePem(privatePath, "PRIVATE KEY")));
        RSAPublicKey publicKey = (RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(
                decodePem(publicPath, "PUBLIC KEY")));
        assertThat(privateKey.getModulus().bitLength()).isEqualTo(3072);
        assertThat(publicKey.getModulus()).isEqualTo(privateKey.getModulus());

        byte[] message = "ElectroMart generated-key test".getBytes(StandardCharsets.UTF_8);
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(message);
        byte[] signature = signer.sign();
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update(message);
        assertThat(verifier.verify(signature)).isTrue();
        message[0] ^= 1;
        verifier.initVerify(publicKey);
        verifier.update(message);
        assertThat(verifier.verify(signature)).isFalse();

        if (Files.getFileAttributeView(privatePath, PosixFileAttributeView.class) != null) {
            assertThat(Files.getPosixFilePermissions(privatePath))
                    .isEqualTo(PosixFilePermissions.fromString("rw-------"));
            assertThat(Files.getPosixFilePermissions(directory))
                    .isEqualTo(PosixFilePermissions.fromString("rwx------"));
        }
        else {
            assertOnlyOwnerReceivesAllowEntries(privatePath);
            assertOnlyOwnerReceivesAllowEntries(directory);
        }
    }

    @Test
    void repeatInvocationPreservesBothExistingKeysExactly() throws Exception {
        Path directory = temporary.resolve("preserved");
        SigningKeyTool.generate(directory);
        byte[] privateBefore = Files.readAllBytes(directory.resolve("private.pem"));
        byte[] publicBefore = Files.readAllBytes(directory.resolve("public.pem"));
        SigningKeyTool.generate(directory);
        // Boolean comparisons prevent a failed assertion from dumping a private key.
        assertThat(Arrays.equals(privateBefore, Files.readAllBytes(directory.resolve("private.pem")))).isTrue();
        assertThat(Arrays.equals(publicBefore, Files.readAllBytes(directory.resolve("public.pem")))).isTrue();
    }

    @Test
    void incompletePairsDoNotReplaceOrDeleteTheSurvivingKey() throws Exception {
        Path source = temporary.resolve("complete-source");
        SigningKeyTool.generate(source);
        for (String surviving : new String[] {"private.pem", "public.pem"}) {
            Path directory = Files.createDirectory(temporary.resolve("only-" + surviving));
            byte[] before = Files.readAllBytes(source.resolve(surviving));
            Files.write(directory.resolve(surviving), before);
            assertThatThrownBy(() -> SigningKeyTool.generate(directory)).isInstanceOf(IOException.class);
            assertThat(Arrays.equals(before, Files.readAllBytes(directory.resolve(surviving)))).isTrue();
            String missing = surviving.equals("private.pem") ? "public.pem" : "private.pem";
            assertThat(Files.exists(directory.resolve(missing))).isFalse();
        }
    }

    @Test
    void existingKeySymlinkCannotRedirectPermissionChangesToAnotherFile() throws Exception {
        Path target = Files.writeString(temporary.resolve("unrelated-file"), "unrelated fixture data");
        Path directory = Files.createDirectory(temporary.resolve("symlink-case"));
        try {
            Files.createSymbolicLink(directory.resolve("private.pem"), target);
        }
        catch (IOException | UnsupportedOperationException unsupported) {
            assumeTrue(false, "Symbolic links are unavailable in this test environment.");
        }
        Files.writeString(directory.resolve("public.pem"), "unrelated public fixture");
        var posix = Files.getFileAttributeView(target, PosixFileAttributeView.class);
        var permissions = posix == null ? null : Files.getPosixFilePermissions(target);
        assertThatThrownBy(() -> SigningKeyTool.generate(directory)).isInstanceOf(IOException.class);
        assertThat(Files.readString(target)).isEqualTo("unrelated fixture data");
        if (permissions != null) assertThat(Files.getPosixFilePermissions(target)).isEqualTo(permissions);
    }

    private static byte[] decodePem(Path file, String type) throws IOException {
        String text = Files.readString(file, StandardCharsets.US_ASCII)
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "");
        return Base64.getMimeDecoder().decode(text);
    }

    private static void assertOnlyOwnerReceivesAllowEntries(Path path) throws IOException {
        var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
        assertThat(acl).as("A non-POSIX filesystem must expose protected ACLs").isNotNull();
        var owner = Files.getOwner(path);
        var grants = acl.getAcl().stream().filter(entry -> entry.type() == AclEntryType.ALLOW).toList();
        // Windows can report inherited duplicates; authority matters, not ACE count.
        assertThat(grants).isNotEmpty().allSatisfy(entry -> assertThat(entry.principal()).isEqualTo(owner));
    }
}

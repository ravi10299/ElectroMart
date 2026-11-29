package com.electromart.maintenance;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;

/** Explicit offline command; never silently replaces a signing key. */
public final class SigningKeyTool {
    private SigningKeyTool() {}
    public static void generate(Path directory) throws Exception {
        Files.createDirectories(directory);
        if (Files.isSymbolicLink(directory)) throw new IOException("Choose a dedicated real key directory.");
        protect(directory, true);
        Path lockPath = directory.resolve(".key-generation.lock");
        requireRegularIfPresent(lockPath);
        try (var channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                var lock = channel.tryLock()) {
            protect(lockPath, false);
            if (lock == null) throw new IOException("Another key generation command is running.");
            Path privatePath = directory.resolve("private.pem");
            Path publicPath = directory.resolve("public.pem");
            requireRegularIfPresent(privatePath);
            requireRegularIfPresent(publicPath);
            if (Files.exists(privatePath) || Files.exists(publicPath)) {
                if (Files.exists(privatePath) && Files.exists(publicPath)) {
                    protect(privatePath, false); protect(publicPath, false);
                    System.out.println("Existing signing key pair preserved.");
                    return;
                }
                throw new IOException("An incomplete key pair already exists. Inspect the key directory before proceeding.");
            }
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(3072);
            var pair = generator.generateKeyPair();
            boolean wrotePrivate = false;
            boolean wrotePublic = false;
            try {
                Files.writeString(privatePath, pem("PRIVATE KEY", pair.getPrivate().getEncoded()), StandardOpenOption.CREATE_NEW);
                wrotePrivate = true;
                protect(privatePath, false);
                Files.writeString(publicPath, pem("PUBLIC KEY", pair.getPublic().getEncoded()), StandardOpenOption.CREATE_NEW);
                wrotePublic = true;
                protect(publicPath, false);
            } catch (Exception exception) {
                if (wrotePrivate) Files.deleteIfExists(privatePath);
                if (wrotePublic) Files.deleteIfExists(publicPath);
                throw exception;
            }
            System.out.println("RSA 3072-bit signing key pair created in the protected external directory.");
        }
    }
    private static String pem(String type, byte[] value) {
        return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(value)
                + "\n-----END " + type + "-----\n";
    }
    private static void protect(Path path, boolean directory) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
            return;
        }
        var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
        if (acl == null) throw new IOException("The filesystem cannot protect signing-key permissions.");
        var builder = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(path))
                .setPermissions(EnumSet.allOf(AclEntryPermission.class));
        if (directory) builder.setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT);
        acl.setAcl(List.of(builder.build()));
    }
    private static void requireRegularIfPresent(Path path) throws IOException {
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Signing-key paths must be regular files, without symbolic links.");
    }
}

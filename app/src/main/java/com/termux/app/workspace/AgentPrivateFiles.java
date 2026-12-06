package com.termux.app.workspace;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/** Apply the final private mode in one operation, including on upgrade. */
final class AgentPrivateFiles {
    private static final Set<PosixFilePermission> DIRECTORY_MODE = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE_MODE = PosixFilePermissions.fromString("rw-------");

    private AgentPrivateFiles() {}

    static void directory(File directory) throws IOException {
        Path path = directory.toPath();
        if (Files.isSymbolicLink(path)) throw new IOException("UNSAFE_DIRECTORY");
        Files.createDirectories(path);
        Files.setPosixFilePermissions(path, DIRECTORY_MODE);
    }

    static void protect(File file) throws IOException {
        Files.setPosixFilePermissions(file.toPath(), FILE_MODE);
    }
}

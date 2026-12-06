package com.termux.app.workspace;

import android.content.Context;
import android.content.ContextWrapper;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Exercises actual packaged asset extraction and rc generation without launching a process. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class AgentLaunchExtractionRegressionTest {
    @Test public void instructionsRecoverInaccessibleDirectoriesWithoutReplacingExistingFiles() throws Exception {
        String configured = System.getenv("FORK_TEST_TMPDIR");
        Path parent = new File(configured == null || configured.isEmpty() ? System.getProperty("java.io.tmpdir") : configured).toPath();
        org.junit.Assume.assumeTrue(Files.getFileStore(parent).supportsFileAttributeView("posix"));
        Path files = Files.createTempDirectory(parent, "agent-permissions-");
        Context context = new ContextWrapper(RuntimeEnvironment.application) {
            @Override public File getFilesDir() { return files.toFile(); }
        };
        Path root = CodexSessionShell.socketDirectory(files.toFile()).toPath();
        Path folder = root.resolve(AgentInstructions.FOLDER);
        Files.createDirectories(folder);
        Path existing = folder.resolve("agent-instructions.py");
        byte[] content = "existing instructions\n".getBytes(StandardCharsets.UTF_8);
        Files.write(existing, content);
        Set<PosixFilePermission> none = PosixFilePermissions.fromString("---------");
        Set<PosixFilePermission> privateDirectory = PosixFilePermissions.fromString("rwx------");
        Files.setPosixFilePermissions(folder, none);
        Files.setPosixFilePermissions(root, none);
        try {
            AgentInstructions.prepare(context);
            assertEquals(privateDirectory, Files.getPosixFilePermissions(root));
            assertEquals(privateDirectory, Files.getPosixFilePermissions(folder));
            assertArrayEquals(content, Files.readAllBytes(existing));
        } finally {
            Files.setPosixFilePermissions(root, privateDirectory);
            Files.setPosixFilePermissions(folder, privateDirectory);
        }

        Path otherFiles = Files.createTempDirectory(parent, "agent-link-");
        Path external = Files.createTempDirectory(parent, "agent-external-");
        Path marker = external.resolve("marker");
        Files.write(marker, content);
        Files.createSymbolicLink(CodexSessionShell.socketDirectory(otherFiles.toFile()).toPath(), external);
        Context linkedContext = new ContextWrapper(RuntimeEnvironment.application) {
            @Override public File getFilesDir() { return otherFiles.toFile(); }
        };
        try {
            AgentInstructions.prepare(linkedContext);
            fail("A symlinked private directory must be rejected");
        } catch (java.io.IOException expected) {
            assertArrayEquals(content, Files.readAllBytes(marker));
            assertFalse(Files.exists(external.resolve(AgentInstructions.FOLDER)));
        }
        Path thirdFiles = Files.createTempDirectory(parent, "agent-folder-link-");
        Path thirdRoot = CodexSessionShell.socketDirectory(thirdFiles.toFile()).toPath();
        Files.createDirectory(thirdRoot);
        Files.createSymbolicLink(thirdRoot.resolve(AgentInstructions.FOLDER), external);
        Context folderLinkContext = new ContextWrapper(RuntimeEnvironment.application) {
            @Override public File getFilesDir() { return thirdFiles.toFile(); }
        };
        try {
            AgentInstructions.prepare(folderLinkContext);
            fail("A symlinked instructions folder must be rejected");
        } catch (java.io.IOException expected) {
            assertArrayEquals(content, Files.readAllBytes(marker));
            assertFalse(Files.exists(external.resolve("agent-instructions.py")));
        }
    }

}

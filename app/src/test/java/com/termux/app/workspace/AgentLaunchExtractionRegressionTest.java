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

    @Test public void extractAndPrepareFreshAndSavedAgents() throws Exception {
        String configured = System.getenv("FORK_TEST_TMPDIR");
        File parent = new File(configured == null || configured.isEmpty() ? System.getProperty("java.io.tmpdir") : configured);
        assertTrue(parent.isDirectory());
        File files = new File(parent, UUID.randomUUID().toString().substring(0, 6));
        assertTrue(files.mkdir());
        Path setup = Files.createDirectory(AgentPreparation.directory(files).toPath());
        Files.setPosixFilePermissions(setup, PosixFilePermissions.fromString("---------"));
        Context context = new ContextWrapper(RuntimeEnvironment.application) {
            @Override public File getFilesDir() { return files; }
        };
        for (String agent : new String[]{"codex", "claude", "gemini", "antigravity", "opencode"}) {
            for (boolean saved : new boolean[]{false, true}) {
                WorkspaceStore.Session p = new WorkspaceStore.Session();
                p.environment = agent.equals("codex") ? "codex" : "ubuntu";
                p.codexEnvironment = "ubuntu-ai";
                p.saved = saved;
                if (agent.equals("claude")) { p.claudeAgent=true; if(saved) p.claudeChat="id"; }
                if (agent.equals("gemini") || agent.equals("antigravity")) {
                    p.geminiAgent=true; p.geminiAuth=agent.equals("antigravity") ? "antigravity" : "api";
                    if(saved) p.geminiChat="id";
                }
                if (agent.equals("opencode")) { p.aiAgent="opencode"; if(saved) p.aiChat="resume"; }
                if (agent.equals("codex") && saved) { p.codexChat="id"; p.codexThread=UUID.randomUUID().toString(); }
                try {
                    AgentPreparation.prepare(context);
                    assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(setup));
                    if(p.geminiAgent || p.claudeAgent) AgentInstructions.prepare(context);
                    if(p.geminiAgent) GeminiCli.prepare(context,p);
                    if(p.claudeAgent) ClaudeCode.prepare(context);
                    if(p.aiAgent.equals("opencode")) { AiAgents.prepare(context); AiAgents.prepareLaunch(p); }
                    if(p.environment.equals("codex")) { CodexSessionShell.prepareBridge(context); CodexChatControl.prepare(context,p); }
                    File rc=SessionShell.prepare(files,p);
                    assertTrue(rc.isFile());
                    assertTrue(Files.size(rc.toPath()) > 0);
                    assertTrue(new File(SessionShell.directory(files,p.id),"ubuntu-bashrc").isFile());
                } catch (Exception e) {
                    throw new AssertionError(agent + " saved=" + saved + " extraction/preparation failed", e);
                }
            }
        }
    }
}

package com.termux.app.workspace;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

public class AgentStopEvidenceTest {
    @Test public void onlyExactReceiptConfirmsTheCapturedHelper() throws Exception {
        File dir=Files.createTempDirectory("provider-receipt").toFile();
        File a=new File(dir,"a.sock"),b=new File(dir,"b.sock");
        File receipt=new File(b.getAbsolutePath()+".helper-exited");
        assertFalse(AgentStopEvidence.confirmed(a));assertFalse(AgentStopEvidence.confirmed(b));
        Files.write(receipt.toPath(),new byte[]{'x','x'});assertFalse(AgentStopEvidence.confirmed(b));
        Files.write(receipt.toPath(),new byte[]{'x'});assertTrue(AgentStopEvidence.confirmed(b));assertFalse(AgentStopEvidence.confirmed(a));
    }
}

package com.termux.app.workspace;

import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,application=android.app.Application.class)
public class CodexRunEvidenceTest {
 static class FakeProc implements CodexRunEvidence.Proc {
  String namespace="pid:[123]",start="100";boolean gone,denied,esrch=true;
  public String namespace()throws Exception{if(denied)throw new IOException();return namespace;}
  public String stat(int pid)throws Exception{if(gone)throw new FileNotFoundException();return "7 (test (name)) S 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 "+start+" 0";}
  public boolean absent(int pid){return gone;}
  public boolean noSuchProcess(int pid){return esrch;}
 }
 @Test public void onlySameNamespaceAndConfirmedAbsentOrReusedChildAllowRecovery()throws Exception{
  File dir=org.robolectric.RuntimeEnvironment.application.getCacheDir();File socket=new File(dir,"evidence-fixture.sock"),receipt=new File(socket+".v4-child.json");
  try(FileOutputStream out=new FileOutputStream(receipt)){out.write("{\"schema\":1,\"pid\":7,\"start\":\"100\",\"pidNamespace\":\"pid:[123]\"}".getBytes(StandardCharsets.UTF_8));}
  FakeProc proc=new FakeProc();assertFalse(CodexRunEvidence.departed(socket,proc));proc.start="101";assertTrue(CodexRunEvidence.departed(socket,proc));proc.start="100";proc.gone=true;proc.esrch=false;assertFalse(CodexRunEvidence.departed(socket,proc));proc.esrch=true;assertTrue(CodexRunEvidence.departed(socket,proc));proc.namespace="pid:[456]";assertFalse(CodexRunEvidence.departed(socket,proc));proc.namespace="pid:[123]";proc.denied=true;assertFalse(CodexRunEvidence.departed(socket,proc));
  try(FileOutputStream out=new FileOutputStream(receipt)){out.write("{}".getBytes(StandardCharsets.UTF_8));}proc.denied=false;assertFalse(CodexRunEvidence.departed(socket,proc));
 }
 @Test public void exclusiveStartGateAllowsOnlyTheFirstClaim()throws Exception{
  File socket=new File(org.robolectric.RuntimeEnvironment.application.getCacheDir(),"start-gate.sock");
  java.util.concurrent.atomic.AtomicBoolean claimed=new java.util.concurrent.atomic.AtomicBoolean();CodexRunEvidence.StartGate gate=file->claimed.compareAndSet(false,true);
  assertTrue(CodexRunEvidence.cancelNeverStarted(socket,gate));assertFalse(CodexRunEvidence.cancelNeverStarted(socket,gate));
  claimed.set(true);assertFalse(CodexRunEvidence.cancelNeverStarted(socket,gate));
  assertFalse(CodexRunEvidence.cancelNeverStarted(socket,file->{throw new IOException("unavailable");}));
 }
}

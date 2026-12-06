package com.termux.app.workspace;

import android.app.*;
import android.content.Context;
import android.widget.LinearLayout;
import com.termux.R;
import com.termux.app.*;
import com.termux.app.terminal.TermuxTerminalSessionClient;
import com.termux.shared.models.ExecutionCommand;
import com.termux.shared.shell.TermuxSession;
import com.termux.terminal.TerminalSession;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Real saved-card navigation and close confirmation; external processes and signals are inert. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=Application.class,shadows={WorkspaceAgentPeerChatTest.ActivityFake.class,WorkspaceAgentPeerChatTest.ServiceFake.class,WorkspaceAgentPeerChatTest.ClientFake.class,WorkspaceAgentPeerChatTest.TerminalFake.class,WorkspaceAgentPeerChatTest.PreparationFake.class,WorkspaceAgentPeerChatTest.ShellFake.class,WorkspaceAgentPeerChatTest.InstructionsFake.class,WorkspaceAgentPeerChatTest.ClaudeFake.class,WorkspaceAgentPeerChatTest.GeminiFake.class,WorkspaceAgentPeerChatTest.GeminiControlFake.class,WorkspaceAgentPeerChatTest.AiFake.class,WorkspaceAgentPeerChatTest.EvidenceFake.class,WorkspaceAgentPeerChatTest.CliFake.class})
public class WorkspaceAgentPeerChatTest {
 static TermuxActivity activity;static List<String> stops=Collections.synchronizedList(new ArrayList<>()),signals=Collections.synchronizedList(new ArrayList<>());static Map<String,String> receipts=new ConcurrentHashMap<>();static Set<String> ended=ConcurrentHashMap.newKeySet();static volatile boolean loseReply;
 static void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}static Object get(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
 static void stop(String run)throws IOException{stops.add(run);if(loseReply)throw new IOException("fixture lost response");receipts.put(run,"x");}
 @Implements(TermuxActivity.class) public static class ActivityFake extends org.robolectric.shadows.ShadowActivity {@Implementation protected void prepareWorkspaceBootstrap(Runnable ready){ready.run();}}
 @Implements(TermuxService.class) public static class ServiceFake extends org.robolectric.shadows.ShadowService {@RealObject TermuxService real;@Implementation protected TermuxSession createTermuxSession(String exe,String[] args,String stdin,String dir,boolean failsafe,String name){try{TerminalSession t=new TerminalSession("inert","inert",new String[0],new String[0],null,null);t.mSessionName=name;Constructor<TermuxSession> c=TermuxSession.class.getDeclaredConstructor(TerminalSession.class,ExecutionCommand.class,TermuxSession.TermuxSessionClient.class,boolean.class);c.setAccessible(true);TermuxSession result=c.newInstance(t,new ExecutionCommand(),real,false);real.getTermuxSessions().add(result);activity.termuxSessionListNotifyUpdated();return result;}catch(Exception e){throw new AssertionError(e);}}@Implementation protected void onTermuxSessionExited(TermuxSession s){real.getTermuxSessions().remove(s);activity.termuxSessionListNotifyUpdated();}}
 @Implements(TermuxTerminalSessionClient.class) public static class ClientFake {@Implementation protected void setCurrentSession(TerminalSession t){activity.getTerminalView().mTermSession=t;}}
 @Implements(TerminalSession.class) public static class TerminalFake {@RealObject TerminalSession real;@Implementation protected boolean isRunning(){return !ended.contains(real.mHandle);}@Implementation protected int getPid(){return 12345;}@Implementation protected int getExitStatus(){return 0;}@Implementation protected TerminalSession.ProcessCheck checkFinishOwner(){return TerminalSession.ProcessCheck.RUNNING;}@Implementation protected TerminalSession.FinishResult requestFinish(){signals.add(real.mHandle);ended.add(real.mHandle);return TerminalSession.FinishResult.SUBMITTED;}@Implementation protected void finishIfRunning(){throw new AssertionError("unexpected raw signal");}}
 @Implements(AgentPreparation.class) public static class PreparationFake {@Implementation protected static void beforeLaunch(Activity a,WorkspaceStore.Session p,Consumer<Boolean> done){done.accept(false);}@Implementation protected static boolean supports(WorkspaceStore.Session p){return false;}}
 @Implements(SessionShell.class) public static class ShellFake {@Implementation protected static File prepare(File files,WorkspaceStore.Session p,String ask,String socket){return new File(files,"inert-rc");}}
 @Implements(AgentInstructions.class) public static class InstructionsFake {@Implementation protected static void prepare(Context c){}}
 @Implements(ClaudeCode.class) public static class ClaudeFake {@Implementation protected static void prepare(Context c){}@Implementation protected static void stop(Context c,String run,String env)throws IOException{WorkspaceAgentPeerChatTest.stop(run);}}
 @Implements(GeminiCli.class) public static class GeminiFake {@Implementation protected static void prepare(Context c,WorkspaceStore.Session p){}@Implementation protected static void stop(Context c,String run,String env)throws IOException{WorkspaceAgentPeerChatTest.stop(run);}}
 @Implements(GeminiLiveControl.class) public static class GeminiControlFake {@Implementation protected static JSONObject request(File files,String run,JSONObject q)throws Exception{if(!"stop".equals(q.optString("op")))throw new IOException("fixture only supports stop");WorkspaceAgentPeerChatTest.stop(run);return new JSONObject().put("ok",true).put("stopConfirmed",true);}}
 @Implements(AiAgents.class) public static class AiFake {@Implementation protected static void prepare(Context c){}@Implementation protected static JSONObject call(Context c,String connection,WorkspaceStore.Session p,JSONObject q)throws Exception{if(!"stop".equals(q.optString("op")))throw new IOException("fixture only supports stop");WorkspaceAgentPeerChatTest.stop(p.aiSocketId);return new JSONObject().put("ok",true).put("stopConfirmed",true);}}
 @Implements(AgentStopEvidence.class) public static class EvidenceFake {static String id(File f){String n=f.getName();return n.substring(0,n.length()-5);}@Implementation protected static boolean confirmed(File f){return "x".equals(receipts.get(id(f)));}@Implementation protected static boolean await(File f){return "x".equals(receipts.get(id(f)));}@Implementation protected static boolean cancelNeverStarted(File f){return false;}}
 @Implements(AgentCliUpdate.class) public static class CliFake {@Implementation protected static AgentCliUpdate.Target capture(WorkspaceStore.Session p){return null;}}
 private static String run(WorkspaceStore.Session p){return p.claudeAgent?p.claudeSocketId:p.geminiAgent?p.geminiSocketId:p.aiSocketId;}
 private static void waitFor(java.util.function.BooleanSupplier ready)throws Exception{for(int i=0;i<300&&!ready.getAsBoolean();i++){idle();Thread.sleep(5);}idle();}
 private static void close(WorkspaceController ui,TerminalSession target)throws Exception{assertTrue(ui.closeCapturedTerminal(target));org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();idle();}
 @Test public void savedCardsAndCloseRemainScopedForEveryLocalProvider()throws Exception{
  for(String kind:new String[]{"claude","gemini","antigravity","opencode"})runCase(kind,false);
 }
 @Test public void lostReplyFinishesOnlyVerifiedOwnerWithoutRepeatingStop()throws Exception{runCase("claude",true);}
 private void runCase(String kind,boolean lost)throws Exception{
  stops.clear();signals.clear();receipts.clear();ended.clear();loseReply=false;activity=Robolectric.buildActivity(TermuxActivity.class).get();activity.setTheme(R.style.Theme_Termux_Black);activity.setContentView(R.layout.activity_termux);set(activity,"mTerminalView",activity.findViewById(R.id.terminal_view));set(activity,"mTermuxTerminalSessionClient",new TermuxTerminalSessionClient(activity));
  WorkspaceController ui=new WorkspaceController(activity);set(activity,"mWorkspace",ui);TermuxService service=new TermuxService();set(activity,"mTermuxService",service);WorkspaceStore store=(WorkspaceStore)get(ui,"store");store.sessions.clear();WorkspaceStore.Session a=new WorkspaceStore.Session(),b=new WorkspaceStore.Session();a.name="A";b.name="B";a.saved=b.saved=true;a.environment=b.environment="ubuntu";a.codexEnvironment=b.codexEnvironment="ubuntu-ai";a.directory=b.directory="/fixture";
  if(kind.equals("claude"))a.claudeAgent=b.claudeAgent=true;else if(kind.equals("opencode"))a.aiAgent=b.aiAgent="opencode";else{a.geminiAgent=b.geminiAgent=true;a.geminiAuth=b.geminiAuth=kind.equals("antigravity")?GeminiCli.ANTIGRAVITY:"api";}
  store.sessions.add(a);store.sessions.add(b);
  try{Method card=WorkspaceController.class.getDeclaredMethod("sessionCard",LinearLayout.class,WorkspaceStore.Session.class);card.setAccessible(true);LinearLayout cards=new LinearLayout(activity);card.invoke(ui,cards,a);cards.getChildAt(0).performClick();idle();TerminalSession first=activity.getCurrentSession();assertNotNull(kind,first);String aRun=run(a),aHandle=a.handle;card.invoke(ui,cards,b);cards.getChildAt(1).performClick();idle();TerminalSession second=activity.getCurrentSession();assertNotNull(kind,second);String bRun=run(b),bNative=b.claudeThread;assertNotSame(first,second);assertNotEquals(aRun,bRun);assertEquals(aHandle,a.handle);assertTrue(first.matchesWorkspaceRun(a.id,aRun));assertTrue(second.matchesWorkspaceRun(b.id,bRun));assertTrue(stops.isEmpty());assertTrue(signals.isEmpty());cards.getChildAt(0).performClick();idle();assertSame(first,activity.getCurrentSession());assertTrue(stops.isEmpty());
   // The inert service has allocated a terminal but the provider has not opened a conversation.
   assertEquals("new", b.claudeAgent ? b.claudeChat : b.geminiAgent ? b.geminiChat : b.aiChat);
   loseReply=lost;close(ui,second);waitFor(()->!stops.isEmpty());assertEquals(Collections.singletonList(bRun),stops);assertTrue(first.isRunning());assertFalse(signals.contains(aHandle));
   waitFor(()->!signals.isEmpty());
   assertEquals(Collections.singletonList(second.mHandle),signals);assertTrue(ui.onFinished(second));idle();assertEquals(1,service.getTermuxSessionsSize());assertEquals("",b.handle);assertSame(first,activity.getCurrentSession());assertTrue(first.isRunning());assertEquals(aHandle,a.handle);assertTrue(first.matchesWorkspaceRun(a.id,aRun));if(lost){assertTrue(b.saved);assertEquals(bNative,b.claudeThread);assertFalse(ui.closeCapturedTerminal(second));idle();assertEquals(Collections.singletonList(bRun),stops);assertEquals(Collections.singletonList(second.mHandle),signals);}

  }finally{ui.close();}
 }
}

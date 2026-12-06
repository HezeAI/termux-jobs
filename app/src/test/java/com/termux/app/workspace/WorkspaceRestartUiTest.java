package com.termux.app.workspace;
import android.app.*;import com.termux.R;import com.termux.app.*;import com.termux.terminal.TerminalSession;import com.termux.shared.shell.TermuxSession;import com.termux.shared.models.ExecutionCommand;import java.lang.reflect.*;import java.util.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.shadows.ShadowAlertDialog;import static org.junit.Assert.*;
/** Native finish is intercepted: this fixture cannot signal a process or create a PTY. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,application=Application.class,shadows={WorkspaceRestartUiTest.FakeTerminal.class,WorkspaceRestartUiTest.NoClaudeStop.class,WorkspaceRestartUiTest.NoGeminiStop.class,WorkspaceRestartUiTest.NoCodexStop.class,WorkspaceRestartUiTest.NoOpenCodeStop.class,WorkspaceRestartUiTest.FakeStopReceipt.class})
public class WorkspaceRestartUiTest {
 @Implements(value=TerminalSession.class,isInAndroidSdk=false) public static class FakeTerminal {
  @org.robolectric.annotation.RealObject TerminalSession real;
  @Implementation protected int getPid(){return 12345;}
  @Implementation protected boolean isRunning(){return !ended.contains(real.mHandle);}
  @Implementation protected boolean hasWorkspaceRunBinding(){return boundCodex.contains(real.mHandle);}
  @Implementation protected TerminalSession.ProcessCheck checkFinishOwner(){attempts.add(real.mHandle);return refused.contains(real.mHandle)?TerminalSession.ProcessCheck.REFUSED:TerminalSession.ProcessCheck.RUNNING;}
  @Implementation protected TerminalSession.FinishResult requestFinish(){if(refused.contains(real.mHandle))return TerminalSession.FinishResult.REFUSED;finished.add(real.mHandle);return TerminalSession.FinishResult.SUBMITTED;}
 }
 @Implements(value=ClaudeCode.class,isInAndroidSdk=false) public static class NoClaudeStop {@Implementation protected static void stop(android.content.Context context,String run,String environment)throws Exception{assertTrue(ClaudeCode.validThread(run));providerStops.add(run);if(!providerConfirmed)throw new java.io.IOException("synthetic unconfirmed helper");}}
 @Implements(value=GeminiCli.class,isInAndroidSdk=false) public static class NoGeminiStop {@Implementation protected static void stop(android.content.Context context,String run,String environment){assertTrue(GeminiCli.validThread(run));providerStops.add(run);}}
 @Implements(value=CodexRpc.class,isInAndroidSdk=false) public static class NoCodexStop {@Implementation protected static boolean requestOwnedStop(java.io.File files,WorkspaceStore.Session profile){String captured=profile.codexSocketId;markers.add(captured);if(gate!=null)try{gate.await(2,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();return false;}return ack;}@Implementation protected static java.util.function.BooleanSupplier ownedStopConfirmed(java.io.File files,WorkspaceStore.Session profile){String captured=profile.codexSocketId;return ()->{markers.add(captured);if(gate!=null)try{gate.await(2,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();return false;}return ack;};} @Implementation protected static boolean stopConfirmed(java.io.File files,WorkspaceStore.Session profile){return ack;} @Implementation protected static boolean cancelNeverStarted(java.io.File files,WorkspaceStore.Session profile){claims++;return claimAllowed;}}
 @Implements(value=AiAgents.class,isInAndroidSdk=false) public static class NoOpenCodeStop {@Implementation protected static org.json.JSONObject call(android.content.Context context,String connection,WorkspaceStore.Session profile,org.json.JSONObject request)throws Exception{assertEquals("stop",request.getString("op"));providerStops.add(profile.id);return new org.json.JSONObject().put("ok",true).put("stopConfirmed",providerConfirmed);}}
 static final List<String> providerStops=Collections.synchronizedList(new ArrayList<>());static volatile boolean providerConfirmed=true;
 @Implements(value=AgentStopEvidence.class,isInAndroidSdk=false) public static class FakeStopReceipt {@Implementation protected static boolean await(java.io.File path){return providerConfirmed;}}
 static Set<String> ended=new HashSet<>(),refused=new HashSet<>(),boundCodex=new HashSet<>();static List<String> finished=new ArrayList<>(),attempts=new ArrayList<>(),markers=Collections.synchronizedList(new ArrayList<>());static volatile boolean ack,claimAllowed;static int claims;static volatile java.util.concurrent.CountDownLatch gate;TermuxActivity a;WorkspaceController ui;WorkspaceStore store;WorkspaceStore.Session p,peer;TerminalSession terminal,other;
 static void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
 static Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 @Test public void modernProviderCannotStopPeerThroughStaleHandle()throws Exception{
  p.environment="ubuntu";p.claudeAgent=true;p.agentStopV1=true;p.handle=other.mHandle;
  providerStops.clear();finished.clear();attempts.clear();
  Method finish=WorkspaceController.class.getDeclaredMethod("finishWorkspaceSession",TerminalSession.class);finish.setAccessible(true);finish.invoke(ui,other);
  Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
  assertTrue(providerStops.isEmpty());assertTrue(finished.isEmpty());assertTrue(attempts.isEmpty());assertTrue(other.isRunning());assertEquals(other.mHandle,peer.handle);
 }
 @Test public void duplicateLiveProviderEndpointRefusesAllStopDispatch()throws Exception{
  p.environment=peer.environment="ubuntu";p.claudeAgent=peer.claudeAgent=true;p.agentStopV1=peer.agentStopV1=true;p.claudeSocketId=peer.claudeSocketId=p.codexSocketId;boundCodex.add(terminal.mHandle);
  TerminalSession duplicate=new TerminalSession("inert","inert",new String[0],new String[0],null,null);duplicate.bindWorkspaceRun(peer.id,peer.claudeSocketId);boundCodex.add(duplicate.mHandle);peer.handle=duplicate.mHandle;
  Constructor<TermuxSession> ctor=TermuxSession.class.getDeclaredConstructor(TerminalSession.class,ExecutionCommand.class,TermuxSession.TermuxSessionClient.class,boolean.class);ctor.setAccessible(true);a.getTermuxService().getTermuxSessions().add(ctor.newInstance(duplicate,new ExecutionCommand(),null,false));
  Method finish=WorkspaceController.class.getDeclaredMethod("finishWorkspaceSession",TerminalSession.class);finish.setAccessible(true);finish.invoke(ui,terminal);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
  assertTrue("duplicate endpoint must not send a provider stop: "+providerStops,providerStops.isEmpty());
  assertTrue("duplicate endpoint must not preflight a PTY stop: "+attempts,attempts.isEmpty());
  assertTrue("duplicate endpoint must not finish a PTY: "+finished,finished.isEmpty());
  assertTrue("duplicate endpoint must not write a stop marker: "+markers,markers.isEmpty());
  assertTrue("peer terminal remains running",duplicate.isRunning());
 }
 @Test public void endedSavedProviderWithoutReceiptIsNotRunning()throws Exception{
  WorkspaceLanguage.select(a,"en");p.environment="ubuntu";p.claudeAgent=true;p.agentStopV1=true;p.saved=true;p.claudeSocketId=p.codexSocketId;boundCodex.add(terminal.mHandle);ended.add(terminal.mHandle);
  Method make=WorkspaceController.class.getDeclaredMethod("createSidebar");make.setAccessible(true);WorkspaceSidebar sidebar=(WorkspaceSidebar)make.invoke(ui);android.view.ViewGroup frame=sidebar.body.findViewWithTag("sidebar-session-"+p.id);assertNotNull(frame);android.view.View label=((android.view.ViewGroup)frame.getChildAt(0)).getChildAt(0);assertTrue(label.getContentDescription().toString().endsWith("Not running"));sidebar.refreshSessions();assertNotNull(frame.getParent());assertTrue(finished.isEmpty());
 }
 @Test public void providerNonAcknowledgementStillFinishesOnlyVerifiedTerminal()throws Exception{
  p.claudeAgent=true;p.environment="ubuntu";p.claudeChat="id";p.claudeThread="12345678-1234-1234-1234-123456789012";providerConfirmed=false;final int[] launched={0};ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launched[0]++;};ui.chatSnapshot=captured->new org.json.JSONObject().put("nativeChat",true).put("session",p.claudeThread);
  ask().getButton(-1).performClick();for(int n=0;n<200&&finished.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals(Collections.singletonList(p.claudeSocketId),providerStops);assertEquals(Collections.singletonList(terminal.mHandle),finished);assertFalse(finished.contains(other.mHandle));assertTrue(other.isRunning());
  ended.add(terminal.mHandle);ui.onFinished(terminal);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(1,launched[0]);assertSame(other,a.getCurrentSession());assertEquals(1,providerStops.size());
 }
 @Test public void geminiAndAntigravitySameThreadAreDifferentOwners()throws Exception{
  p.environment=peer.environment="ubuntu";p.geminiAgent=peer.geminiAgent=true;p.geminiAuth="api";peer.geminiAuth=GeminiCli.ANTIGRAVITY;p.codexEnvironment=peer.codexEnvironment="ubuntu-ai";p.geminiChat=peer.geminiChat="id";p.geminiThread=peer.geminiThread="12345678-1234-1234-1234-123456789012";
  Method check=WorkspaceController.class.getDeclaredMethod("rejectOccupiedChat",WorkspaceStore.Session.class);check.setAccessible(true);
  assertFalse("different providers may use the same thread ID",(Boolean)check.invoke(ui,p));
  peer.geminiAuth="api";
  assertTrue("same-provider live thread must remain occupied",(Boolean)check.invoke(ui,p));
  assertTrue("occupancy checks must not dispatch provider stops: "+providerStops,providerStops.isEmpty());
  assertTrue("occupancy checks must not finish terminals: "+finished,finished.isEmpty());
  assertTrue("occupancy checks must not write stop markers: "+markers,markers.isEmpty());
  assertTrue("occupancy checks must not preflight PTY stops: "+attempts,attempts.isEmpty());
 }
 @Before public void setup()throws Exception{
  ended.clear();refused.clear();boundCodex.clear();finished.clear();attempts.clear();markers.clear();providerStops.clear();providerConfirmed=true;ack=true;claimAllowed=false;claims=0;gate=null;a=Robolectric.buildActivity(TermuxActivity.class).get();a.setTheme(R.style.Theme_Termux_Black);a.setContentView(R.layout.activity_termux);set(a,"mTerminalView",a.findViewById(R.id.terminal_view));ui=new WorkspaceController(a);store=(WorkspaceStore)get(ui,"store");store.sessions.clear();TermuxService service=new TermuxService();set(a,"mTermuxService",service);
  Constructor<TermuxSession> c=TermuxSession.class.getDeclaredConstructor(TerminalSession.class,ExecutionCommand.class,TermuxSession.TermuxSessionClient.class,boolean.class);c.setAccessible(true);
  terminal=new TerminalSession("fixture","fixture",new String[0],new String[0],null,null);other=new TerminalSession("fixture","fixture",new String[0],new String[0],null,null);
  for(TerminalSession t:new TerminalSession[]{terminal,other}){service.getTermuxSessions().add(c.newInstance(t,new ExecutionCommand(),null,false));WorkspaceStore.Session s=new WorkspaceStore.Session();s.saved=true;s.handle=t.mHandle;store.sessions.add(s);t.bindWorkspaceRun(s.id,s.codexSocketId);}p=store.sessions.get(0);peer=store.sessions.get(1);p.claudeSocketId=p.geminiSocketId=p.aiSocketId=p.codexSocketId;peer.claudeSocketId=peer.geminiSocketId=peer.aiSocketId=peer.codexSocketId;a.getTerminalView().mTermSession=other;
 }
 @After public void close(){AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();if(d!=null)d.dismiss();ui.close();}
 AlertDialog ask()throws Exception{Method m=WorkspaceController.class.getDeclaredMethod("restartSession",WorkspaceStore.Session.class);m.setAccessible(true);m.invoke(ui,p);return ShadowAlertDialog.getLatestAlertDialog();}
 @Test public void sidebarDisclosureTracksSelectedTerminalForAllAgentsWithoutActions()throws Exception{
  java.lang.reflect.Method menu=WorkspaceController.class.getDeclaredMethod("createSidebar");menu.setAccessible(true);
  for(String agent:new String[]{"terminal","codex","claude","gemini","opencode"}){
   p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.aiAgent=agent.equals("opencode")?"opencode":"";a.getTerminalView().mTermSession=terminal;
   WorkspaceSidebar sidebar=(WorkspaceSidebar)menu.invoke(ui);android.widget.LinearLayout frame=sidebar.body.findViewWithTag("sidebar-session-"+p.id),otherFrame=sidebar.body.findViewWithTag("sidebar-session-"+peer.id);
   assertEquals(android.view.View.VISIBLE,frame.getChildAt(1).getVisibility());assertEquals(android.view.View.GONE,otherFrame.getChildAt(1).getVisibility());assertSame(terminal,a.getCurrentSession());assertEquals(2,store.sessions.size());assertTrue(finished.isEmpty());
   a.getTerminalView().mTermSession=other;WorkspaceSidebar next=(WorkspaceSidebar)menu.invoke(ui);frame=next.body.findViewWithTag("sidebar-session-"+p.id);otherFrame=next.body.findViewWithTag("sidebar-session-"+peer.id);assertEquals(android.view.View.GONE,frame.getChildAt(1).getVisibility());assertEquals(android.view.View.VISIBLE,otherFrame.getChildAt(1).getVisibility());assertSame(other,a.getCurrentSession());assertTrue(finished.isEmpty());
  }
 }
 @Test public void savedAndRunningStatesAreIndependentForAllAgentsAndBothLanguages()throws Exception{
  Method menu=WorkspaceController.class.getDeclaredMethod("createSidebar");menu.setAccessible(true);
  for(String language:new String[]{"ru","en"})for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   WorkspaceLanguage.select(a,language);p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.aiAgent=agent.equals("opencode")?"opencode":"";p.directory="/fixture/project";p.saved=true;p.handle=terminal.mHandle;
   WorkspaceSidebar sidebar=(WorkspaceSidebar)menu.invoke(ui);android.widget.LinearLayout frame=sidebar.body.findViewWithTag("sidebar-session-"+p.id);android.view.View label=((android.view.ViewGroup)frame.getChildAt(0)).getChildAt(0);
   String[] lines=label.getContentDescription().toString().split("\n");String badge=language.equals("ru")?"Сохранён":"Saved";assertTrue(lines[0].contains(badge));assertFalse(lines[1].contains(badge));assertTrue(lines[1].contains(p.directory));assertTrue(lines[1].endsWith(language.equals("ru")?"Запущен":"Running"));
   p.handle="missing";sidebar.refreshSessions();assertTrue(label.getContentDescription().toString().endsWith(language.equals("ru")?"Не запущен":"Not running"));assertNotNull(frame.getParent());
   p.handle=terminal.mHandle;p.saved=false;sidebar.refreshSessions();assertFalse(label.getContentDescription().toString().contains(badge));assertNotNull(frame.getParent());
   p.handle="missing";sidebar.refreshSessions();assertNull(frame.getParent());assertTrue(finished.isEmpty());
  }
 }
 @Test public void unsaveRemovesStoppedRowAfterPersistenceButRetainsRunningRow()throws Exception{
  Method menu=WorkspaceController.class.getDeclaredMethod("createSidebar");menu.setAccessible(true);Method unsave=WorkspaceController.class.getDeclaredMethod("unsaveSession",WorkspaceStore.Session.class);unsave.setAccessible(true);
  for(boolean running:new boolean[]{false,true}){
   p.handle=running?terminal.mHandle:"missing";p.saved=true;p.claudeAgent=true;p.environment="ubuntu";WorkspaceSidebar sidebar=(WorkspaceSidebar)menu.invoke(ui);android.view.View frame=sidebar.body.findViewWithTag("sidebar-session-"+p.id);unsave.invoke(ui,p);
   for(int n=0;n<200;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();if(!running&&frame.getParent()==null)break;Thread.sleep(5);}
   assertFalse(p.saved);assertEquals(running,frame.getParent()!=null);assertTrue(store.sessions.contains(p));assertTrue(finished.isEmpty());
  }
 }
 @Test public void failedSaveBeforeAgentCloseNeverSignalsAndRestoresSavedFlag()throws Exception{
  p.environment="ubuntu";p.claudeAgent=true;p.saved=false;
  Method close=WorkspaceController.class.getDeclaredMethod("closeSession",WorkspaceStore.Session.class);close.setAccessible(true);close.invoke(ui,p);AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertFalse(dialog.getButton(-2).getText().toString().contains("preset"));set(store,"writable",false);Method finish=WorkspaceController.class.getDeclaredMethod("finishClose",WorkspaceStore.Session.class,TerminalSession.class,boolean.class);finish.setAccessible(true);finish.invoke(ui,p,terminal,true);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertTrue(finished.isEmpty());assertFalse(p.saved);assertSame(p,store.sessions.get(0));assertSame(peer,store.sessions.get(1));
 }
 @Test public void saveAndCloseBindsNativeConversationBeforePersistingAndStopsOnlyOwner()throws Exception{
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   finished.clear();((Set<?>)get(ui,"pendingCloses")).clear();p.saved=false;p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.aiAgent=agent.equals("opencode")?"opencode":"";String id=agent.equals("opencode")?"sesFixture123":"12345678-1234-1234-1234-123456789012";
   ui.chatSnapshot=captured->{assertEquals(p.id,captured.id);return new org.json.JSONObject().put("nativeChat",true).put("session",id);};
   Method close=WorkspaceController.class.getDeclaredMethod("closeSession",WorkspaceStore.Session.class);close.setAccessible(true);close.invoke(ui,p);ShadowAlertDialog.getLatestAlertDialog().getButton(-2).performClick();
   for(int n=0;n<200&&finished.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals("agent="+agent+" saved="+p.saved+" writable="+store.isWritable()+" toast="+org.robolectric.shadows.ShadowToast.getTextOfLatestToast()+" binding="+get(ui,"saveBinding")+" saving="+get(ui,"closeSaving"),Collections.singletonList(terminal.mHandle),finished);assertTrue(p.saved);assertEquals(id,p.environment.equals("codex")?p.codexThread:p.claudeAgent?p.claudeThread:p.geminiAgent?p.geminiThread:p.aiSavedThread);assertEquals(2,store.sessions.size());assertSame(other,a.getCurrentSession());
  }
 }
 @Test public void headerTitleDoesNotOpenDrawerAndAgentRestartIsOnlyInHeader()throws Exception{
  p.environment="ubuntu";p.claudeAgent=true;a.getTerminalView().mTermSession=terminal;
  Method header=WorkspaceController.class.getDeclaredMethod("renderHeader");header.setAccessible(true);java.lang.reflect.Field screen=WorkspaceController.class.getDeclaredField("screen");screen.setAccessible(true);Object terminalScreen=java.lang.Enum.valueOf((Class)screen.getType(),"TERMINAL");screen.set(ui,terminalScreen);header.invoke(ui);
  android.view.ViewGroup heading=(android.view.ViewGroup)get(ui,"header");android.view.ViewGroup top=(android.view.ViewGroup)heading.getChildAt(0);assertFalse(top.getChildAt(1).hasOnClickListeners());assertNotNull(heading.findViewWithTag("workspace-header-restart"));assertTrue(finished.isEmpty());
 }
 @Test public void endedAgentStillShowsHeaderRestartButton()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";a.getTerminalView().mTermSession=terminal;ended.add(terminal.mHandle);
  Method header=WorkspaceController.class.getDeclaredMethod("renderHeader");header.setAccessible(true);header.invoke(ui);android.view.ViewGroup heading=(android.view.ViewGroup)get(ui,"header");assertNotNull(heading.findViewWithTag("workspace-header-restart"));assertTrue(finished.isEmpty());
 }
 @Test public void libraryWindowsKeepCurrentSessionAndSeparateTheirLists()throws Exception{
  Method open=WorkspaceController.class.getDeclaredMethod("openLibraryWindow",int.class);open.setAccessible(true);Object screen=get(ui,"screen");
  for(int section:new int[]{-1,0,1,2}){
   open.invoke(ui,section);AlertDialog window=ShadowAlertDialog.getLatestAlertDialog();assertTrue(window.isShowing());assertEquals(android.view.Gravity.CENTER,window.getWindow().getAttributes().gravity);assertNotNull(window.findViewById(android.R.id.content).findViewWithTag("library-sheet-content"));assertSame(other,a.getCurrentSession());assertSame(screen,get(ui,"screen"));assertTrue(finished.isEmpty());
   android.view.View content=(android.view.View)get(ui,"libraryContent");assertTrue(content.getLayoutParams().height>0);assertTrue(content.getLayoutParams().height<a.getResources().getDisplayMetrics().heightPixels);
   assertEquals(section,((Integer)get(ui,"libraryWindowSection")).intValue());if(section==0){Method close=WorkspaceController.class.getDeclaredMethod("closeLibraryWindow");close.setAccessible(true);close.invoke(ui);assertNull(get(ui,"libraryWindow"));}window.cancel();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertNull(get(ui,"libraryWindow"));assertSame(other,a.getCurrentSession());
  }
 }
 @Test public void sessionSettingsReturnsToSameSidebarWithoutChangingSelectedTerminal()throws Exception{
  WorkspaceLanguage.select(a,"en");Method menu=WorkspaceController.class.getDeclaredMethod("createSidebar");menu.setAccessible(true);WorkspaceSidebar sidebar=(WorkspaceSidebar)menu.invoke(ui);sidebar.show();
  android.widget.LinearLayout frame=sidebar.body.findViewWithTag("sidebar-session-"+p.id);android.widget.LinearLayout actions=(android.widget.LinearLayout)frame.getChildAt(1);((android.view.ViewGroup)frame.getChildAt(0)).getChildAt(0).performClick();
  android.view.ViewGroup management=actions.findViewWithTag("sidebar-group-items-session-management");assertNotNull(management);for(int i=0;i<management.getChildCount();i++){android.view.View item=management.getChildAt(i);if(item instanceof android.widget.TextView&&((android.widget.TextView)item).getText().toString().equals("Session settings")){item.performClick();break;}}
  AlertDialog settings=ShadowAlertDialog.getLatestAlertDialog();assertTrue(settings.isShowing());assertTrue(sidebar.dialog.isShowing());assertSame(other,a.getCurrentSession());settings.cancel();assertTrue(sidebar.dialog.isShowing());assertSame(frame,sidebar.body.findViewWithTag("sidebar-session-"+p.id));assertEquals(android.view.View.VISIBLE,actions.getVisibility());assertSame(other,a.getCurrentSession());assertTrue(finished.isEmpty());
 }
 @Test public void cancelAndStaleConfirmationDoNotStopAnyRun()throws Exception{AlertDialog d=ask();d.cancel();assertTrue(finished.isEmpty());d=ask();p.handle="changed";d.getButton(-1).performClick();assertTrue(finished.isEmpty());assertTrue(((Map<?,?>)get(ui,"pendingRestarts")).isEmpty());assertSame(other,a.getCurrentSession());}
 @Test public void codexCloseFailsClosedOnRefusalStaleOrAmbiguousOwnershipAndCanRetry()throws Exception{
  p.environment=peer.environment="codex";String own=p.codexSocketId,peerRun=peer.codexSocketId;assertNotEquals(own,peerRun);
  Method finish=WorkspaceController.class.getDeclaredMethod("finishClose",WorkspaceStore.Session.class,TerminalSession.class,boolean.class,boolean.class);finish.setAccessible(true);
  refused.add(terminal.mHandle);finish.invoke(ui,p,terminal,true,true);assertEquals(Collections.singletonList(terminal.mHandle),attempts);assertTrue(finished.isEmpty());assertTrue(markers.isEmpty());assertTrue(((Set<?>)get(ui,"pendingCloses")).isEmpty());assertSame(other,a.getCurrentSession());
  refused.clear();attempts.clear();peer.codexSocketId=own;finish.invoke(ui,p,terminal,true,true);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());assertTrue(((Set<?>)get(ui,"pendingCloses")).isEmpty());
  peer.codexSocketId=peerRun;peer.handle=terminal.mHandle;finish.invoke(ui,p,terminal,true,true);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());assertTrue(((Set<?>)get(ui,"pendingCloses")).isEmpty());
  peer.handle=other.mHandle;p.handle="stale";Method request=WorkspaceController.class.getDeclaredMethod("finishWorkspaceSession",TerminalSession.class);request.setAccessible(true);request.invoke(ui,terminal);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());
  p.handle=terminal.mHandle;p.codexSocketId=java.util.UUID.randomUUID().toString();finish.invoke(ui,p,terminal,true,true);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());p.codexSocketId=own;
  boundCodex.add(terminal.mHandle);p.environment="ubuntu";p.claudeAgent=true;p.claudeSocketId=java.util.UUID.randomUUID().toString();finish.invoke(ui,p,terminal,true,true);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());p.claudeSocketId=own;p.claudeAgent=false;p.environment="codex";
  p.handle=terminal.mHandle;finish.invoke(ui,p,terminal,true,true);for(int n=0;n<200&&finished.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}
  assertEquals(Collections.singletonList(terminal.mHandle),finished);assertEquals(Collections.singletonList(own),markers);assertFalse(markers.contains(peerRun));assertSame(other,a.getCurrentSession());
 }
 @Test public void stalePeerHandleDoesNotVetoTheImmutableOwner()throws Exception{
  p.environment=peer.environment="codex";
  boundCodex.add(terminal.mHandle);boundCodex.add(other.mHandle);
  peer.handle=terminal.mHandle;
  Method target=WorkspaceController.class.getDeclaredMethod("uniqueStopTarget",WorkspaceStore.Session.class,TerminalSession.class);
  target.setAccessible(true);
  assertTrue((boolean)target.invoke(ui,p,terminal));
  assertFalse((boolean)target.invoke(ui,peer,terminal));
  peer.codexSocketId=p.codexSocketId;
  assertTrue((boolean)target.invoke(ui,p,terminal));
  Method finish=WorkspaceController.class.getDeclaredMethod("finishWorkspaceSession",TerminalSession.class);
  finish.setAccessible(true);finish.invoke(ui,terminal);
  assertEquals(Collections.singletonList(terminal.mHandle),finished);
  assertTrue(markers.isEmpty());
 }
 @Test public void existingConversationPreflightRejectsOnlyAnotherLiveMatchingRun()throws Exception{
  p.environment=peer.environment="codex";p.codexEnvironment=peer.codexEnvironment="ubuntu";p.codexChat=peer.codexChat="id";p.codexThread=peer.codexThread="12345678-1234-1234-1234-123456789012";
  Method check=WorkspaceController.class.getDeclaredMethod("rejectOccupiedChat",WorkspaceStore.Session.class);check.setAccessible(true);
  assertTrue((Boolean)check.invoke(ui,p));ask().getButton(-1).performClick();assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());
  p.codexChat="new";assertFalse((Boolean)check.invoke(ui,p));p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789013";assertFalse((Boolean)check.invoke(ui,p));
  p.codexThread=peer.codexThread;p.codexEnvironment="termux";assertFalse((Boolean)check.invoke(ui,p));p.codexEnvironment="ubuntu";ended.add(other.mHandle);assertFalse((Boolean)check.invoke(ui,p));assertSame(other,a.getCurrentSession());assertTrue(attempts.isEmpty());
  boundCodex.add(other.mHandle);ack=false;assertFalse((Boolean)check.invoke(ui,p));p.codexThread="12345678-1234-1234-1234-123456789013";assertFalse((Boolean)check.invoke(ui,p));p.codexThread=peer.codexThread;ack=true;assertFalse((Boolean)check.invoke(ui,p));
 }
 @Test public void liveHandleCollisionRecoversVerifiedOwnersWithoutStoppingEither()throws Exception{
  p.environment=peer.environment="codex";boundCodex.add(terminal.mHandle);boundCodex.add(other.mHandle);String own=terminal.mHandle;p.handle=other.mHandle;
  Method resolve=WorkspaceController.class.getDeclaredMethod("profileFor",TerminalSession.class);resolve.setAccessible(true);assertSame(peer,resolve.invoke(ui,other));assertNull(resolve.invoke(ui,terminal));ui.refresh();assertEquals(own,p.handle);assertEquals(other.mHandle,peer.handle);assertSame(p,resolve.invoke(ui,terminal));assertSame(peer,resolve.invoke(ui,other));assertTrue(markers.isEmpty());assertTrue(finished.isEmpty());
 }
 @Test public void endedCodexCanBeRemovedWithoutHistoricalReceipt()throws Exception{
  p.environment="codex";p.codexRunV4=true;boundCodex.add(terminal.mHandle);ended.add(terminal.mHandle);ack=false;
  assertTrue(ui.mayRemoveFinishedSession(terminal));assertTrue(finished.isEmpty());assertTrue(markers.isEmpty());assertSame(other,a.getCurrentSession());
 }
 @Test public void missingSavedOwnerDoesNotReserveConversationWithoutLivePty()throws Exception{
  p.environment=peer.environment="codex";p.codexChat=peer.codexChat="id";p.codexThread=peer.codexThread="12345678-1234-1234-1234-123456789012";p.saved=true;p.codexRunV4=true;p.handle="lost-pty";ack=false;
  Method check=WorkspaceController.class.getDeclaredMethod("rejectOccupiedChat",WorkspaceStore.Session.class);check.setAccessible(true);assertFalse((Boolean)check.invoke(ui,peer));ui.refresh();assertTrue(store.sessions.contains(p));assertTrue(markers.isEmpty());assertTrue(finished.isEmpty());assertSame(other,a.getCurrentSession());
 }
 @Test public void closeCannotOverlapPendingRestartOrSnapshot()throws Exception{
  p.environment="codex";Method close=WorkspaceController.class.getDeclaredMethod("finishClose",WorkspaceStore.Session.class,TerminalSession.class,boolean.class,boolean.class);close.setAccessible(true);
  ((Map<String,WorkspaceStore.Session>)get(ui,"pendingRestarts")).put(terminal.mHandle,p);close.invoke(ui,p,terminal,true,true);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());((Map<?,?>)get(ui,"pendingRestarts")).clear();
  ((Set<String>)get(ui,"restartPreparing")).add(p.id);close.invoke(ui,p,terminal,true,true);assertTrue(attempts.isEmpty());assertTrue(markers.isEmpty());assertSame(other,a.getCurrentSession());
 }
 @Test public void restartContinuesOnceCapturedPtyExitsWithoutWaitingForOldReceipt()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";gate=new java.util.concurrent.CountDownLatch(1);final int[] launched={0};ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launched[0]++;};ui.chatSnapshot=captured->new org.json.JSONObject().put("nativeChat",true).put("session",p.codexThread);
  try{ask().getButton(-1).performClick();for(int n=0;n<200&&markers.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals(1,markers.size());ended.add(terminal.mHandle);ui.onFinished(terminal);
   for(int n=0;n<200&&launched[0]==0;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals("PTY exit permits restart while receipt is pending",1,launched[0]);assertSame(other,a.getCurrentSession());assertEquals(Collections.singletonList(p.codexSocketId),markers);
   gate.countDown();for(int n=0;n<20;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals("late receipt must not launch twice",1,launched[0]);assertTrue(other.isRunning());
  }finally{gate.countDown();}
 }
 @Test public void failedHelperAckStillFinishesOnlyVerifiedPtyAndRestartFollowsExit()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";ack=false;final int[] launched={0};ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launched[0]++;};ui.chatSnapshot=captured->new org.json.JSONObject().put("nativeChat",true).put("session",p.codexThread);
  ask().getButton(-1).performClick();for(int n=0;n<200&&finished.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals(Collections.singletonList(p.codexSocketId),markers);assertEquals(Collections.singletonList(terminal.mHandle),finished);assertFalse(finished.contains(other.mHandle));assertTrue(other.isRunning());
  ended.add(terminal.mHandle);ui.onFinished(terminal);for(int n=0;n<100&&launched[0]==0;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals(1,launched[0]);assertSame(other,a.getCurrentSession());assertEquals(1,markers.size());assertEquals(1,finished.size());
 }
 @Test public void failedHelperAckCannotFinishIfPtyOwnershipBecomesUnverified()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";ack=false;gate=new java.util.concurrent.CountDownLatch(1);ui.chatSnapshot=captured->new org.json.JSONObject().put("nativeChat",true).put("session",p.codexThread);
  try{ask().getButton(-1).performClick();for(int n=0;n<200&&markers.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertEquals(Collections.singletonList(p.codexSocketId),markers);refused.add(terminal.mHandle);gate.countDown();for(int n=0;n<100;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}assertTrue("reverification failure must prevent any PTY finish",finished.isEmpty());assertFalse(markers.contains(peer.codexSocketId));assertTrue(other.isRunning());assertSame(other,a.getCurrentSession());}finally{gate.countDown();}
 }
 @Test public void endedSavedCodexRestartsWithoutClaimingOldReceipt()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";boundCodex.add(terminal.mHandle);ended.add(terminal.mHandle);ack=false;final int[] launched={0};
  ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launched[0]++;};ask().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
  assertEquals(1,launched[0]);assertEquals(0,claims);assertTrue(markers.isEmpty());assertTrue(finished.isEmpty());assertSame(other,a.getCurrentSession());
 }
 @Test public void absentSavedPtyDoesNotReserveAnyProviderThread()throws Exception{
  Method occupied=WorkspaceController.class.getDeclaredMethod("chatOccupied",String.class,String.class,String.class,String.class);occupied.setAccessible(true);ack=false;providerConfirmed=false;p.saved=true;p.handle="historical-unavailable-pty";
  for(String agent:new String[]{"codex","claude","gemini","antigravity","opencode"}){
   p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini")||agent.equals("antigravity");p.geminiAuth=agent.equals("antigravity")?GeminiCli.ANTIGRAVITY:"api";p.aiAgent=agent.equals("opencode")?"opencode":"";p.codexRunV4=agent.equals("codex");p.agentStopV1=!agent.equals("codex");p.codexEnvironment=agent.equals("antigravity")?"ubuntu-ai":"ubuntu";
   String id=agent.equals("opencode")?"sesFixture123":"12345678-1234-1234-1234-123456789012";p.codexThread=p.claudeThread=p.geminiThread=id;p.aiThread=p.aiSavedThread=id;
   String name=agent.equals("antigravity")?"gemini":agent,connection=agent.equals("opencode")?p.aiConnection:agent.equals("antigravity")?GeminiCli.ANTIGRAVITY:"api";
   assertFalse(agent,(Boolean)occupied.invoke(ui,name,p.codexEnvironment,connection,id));assertTrue(finished.isEmpty());assertTrue(providerStops.isEmpty());assertTrue(markers.isEmpty());assertSame(other,a.getCurrentSession());
  }
 }
 @Test public void endedSavedChatsReopenWithoutOldHelperReceiptForAllProviders()throws Exception{
  final int[] launched={0};ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launched[0]++;};ui.chatSnapshot=captured->{throw new AssertionError("An ended PTY needs no live snapshot");};boundCodex.add(terminal.mHandle);ended.add(terminal.mHandle);ack=false;providerConfirmed=false;
  for(String agent:new String[]{"codex","claude","gemini","antigravity","opencode"}){
   p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini")||agent.equals("antigravity");p.geminiAuth=agent.equals("antigravity")?GeminiCli.ANTIGRAVITY:"api";p.aiAgent=agent.equals("opencode")?"opencode":"";p.codexRunV4=agent.equals("codex");p.agentStopV1=!agent.equals("codex");p.codexEnvironment=agent.equals("antigravity")?"ubuntu-ai":"ubuntu";
   p.claudeSocketId=p.geminiSocketId=p.aiSocketId=p.codexSocketId;p.codexThread=p.claudeThread=p.geminiThread="12345678-1234-1234-1234-123456789012";p.codexChat=p.claudeChat=p.geminiChat="id";p.aiThread=p.aiSavedThread="sesFixture123";p.aiChat="resume";
   int before=launched[0];ask().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(agent,before+1,launched[0]);assertSame(other,a.getCurrentSession());assertTrue(other.isRunning());assertTrue(finished.isEmpty());assertTrue(markers.isEmpty());assertTrue(providerStops.isEmpty());
  }
 }
 @Test public void missingServiceShowsUnknownAndRebindRecoversOnlyMatchingLiveCodexOwner()throws Exception{
  WorkspaceLanguage.select(a,"en");p.environment=peer.environment="codex";boundCodex.add(terminal.mHandle);boundCodex.add(other.mHandle);p.saved=false;String old=p.handle;p.handle="stale-handle";
  TermuxService service=a.getTermuxService();set(a,"mTermuxService",null);ui.refresh();Method make=WorkspaceController.class.getDeclaredMethod("createSidebar");make.setAccessible(true);WorkspaceSidebar sidebar=(WorkspaceSidebar)make.invoke(ui);android.view.View frame=sidebar.body.findViewWithTag("sidebar-session-"+p.id);assertNotNull(frame);android.view.View label=((android.view.ViewGroup)((android.view.ViewGroup)frame).getChildAt(0)).getChildAt(0);assertTrue(label.getContentDescription().toString().endsWith("Status unknown"));sidebar.refreshSessions();assertNotNull(frame.getParent());
  set(a,"mTermuxService",service);ui.refresh();assertEquals(old,p.handle);assertEquals(other.mHandle,peer.handle);assertEquals(2,store.sessions.size());assertTrue(finished.isEmpty());assertTrue(markers.isEmpty());assertSame(other,a.getCurrentSession());
 }
 @Test public void confirmationStopsOnlyCapturedTerminalAndRetainsBothRecords()throws Exception{ask().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(Collections.singletonList(terminal.mHandle),finished);assertSame(p,((Map<?,?>)get(ui,"pendingRestarts")).get(terminal.mHandle));assertEquals(2,store.sessions.size());assertSame(other,a.getCurrentSession());assertSame(peer,store.sessions.get(1));ask().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(1,finished.size());}
 @Test public void disconnectedAgentRestartsFromRecordedIdOnlyOnceAndKeepsPeerAndFiles()throws Exception{
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   finished.clear();((Map<?,?>)get(ui,"pendingRestarts")).clear();p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.aiAgent=agent.equals("opencode")?"opencode":"";
   String id=agent.equals("opencode")?"sesFixture123":"12345678-1234-1234-1234-123456789012";p.codexThread=p.claudeThread=p.geminiThread=id;p.aiThread=p.aiSavedThread=id;
   p.codexChat=p.claudeChat=p.geminiChat="id";p.aiChat="resume";
   java.io.File file=new java.io.File(SessionShell.directory(a.getFilesDir(),p.id),"attachment.txt");file.getParentFile().mkdirs();java.nio.file.Files.write(file.toPath(),"keep attachment/history".getBytes());
   ui.chatSnapshot=captured->{assertEquals(p.id,captured.id);throw new java.io.IOException("fixture connection failure");};
   AlertDialog first=ask(),second=ask();first.getButton(-1).performClick();second.getButton(-1).performClick();
   for(int n=0;n<300&&finished.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}
   assertEquals(agent,Collections.singletonList(terminal.mHandle),finished);assertSame(p,((Map<?,?>)get(ui,"pendingRestarts")).get(terminal.mHandle));assertEquals(2,store.sessions.size());assertTrue(p.saved);assertSame(other,a.getCurrentSession());assertEquals("keep attachment/history",new String(java.nio.file.Files.readAllBytes(file.toPath())));
  }
 }
 @Test public void missingLocalAndRemoteIdNeverStopsAnotherOrInventsConversation()throws Exception{
  p.environment="codex";p.codexThread="";ui.chatSnapshot=captured->{throw new java.io.IOException("offline");};ask().getButton(-1).performClick();
  for(int n=0;n<100;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}
  assertTrue(finished.isEmpty());assertTrue(((Map<?,?>)get(ui,"pendingRestarts")).isEmpty());assertEquals("",p.codexThread);assertEquals(2,store.sessions.size());
 }
 @Test public void endedChatCanRetryFailedLaunchAndStaleConfirmationCannotLaunchTwice()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";ended.add(terminal.mHandle);final int[] launches={0};
  ui.chatSnapshot=captured->{throw new AssertionError("ended run does not need transport");};
  ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launches[0]++;};
  ask().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(1,launches[0]);assertEquals(terminal.mHandle,p.handle);assertEquals(2,store.sessions.size());
  ui.restartEnded=(profile,old)->{launches[0]++;profile.handle="replacement-run";};AlertDialog first=ask(),stale=ask();first.getButton(-1).performClick();stale.getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(2,launches[0]);assertTrue(finished.isEmpty());assertSame(other,a.getCurrentSession());assertEquals("12345678-1234-1234-1234-123456789012",p.codexThread);
 }
 @Test public void processEndingDuringSnapshotStillUsesTheSameRestartPath()throws Exception{
  p.environment="codex";p.codexChat="id";p.codexThread="12345678-1234-1234-1234-123456789012";final int[] launches={0};
  ui.chatSnapshot=captured->{ended.add(terminal.mHandle);throw new java.io.IOException("run ended");};ui.restartEnded=(profile,old)->{assertSame(p,profile);assertSame(terminal,old);launches[0]++;};
  ask().getButton(-1).performClick();for(int n=0;n<200&&launches[0]==0;n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}
  assertEquals(1,launches[0]);assertTrue(finished.isEmpty());assertTrue(((Map<?,?>)get(ui,"pendingRestarts")).isEmpty());assertSame(other,a.getCurrentSession());
 }
 @Test public void baseRestartKeepsTheSameProtectedRecord()throws Exception{p.id=WorkspaceStore.BASE_TERMINAL_ID;ask().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertSame(p,((Map<?,?>)get(ui,"pendingRestarts")).get(terminal.mHandle));assertEquals(2,store.sessions.size());assertSame(p,store.sessions.get(0));assertEquals(Collections.singletonList(terminal.mHandle),finished);}
 @Test public void baseHasNoSessionSettingsAndSidebarLibrariesKeepDisclosure()throws Exception{p.id=WorkspaceStore.BASE_TERMINAL_ID;a.getTerminalView().mTermSession=terminal;Method make=WorkspaceController.class.getDeclaredMethod("createSidebar");make.setAccessible(true);WorkspaceSidebar sidebar=(WorkspaceSidebar)make.invoke(ui);sidebar.show();android.widget.LinearLayout base=sidebar.body.findViewWithTag("sidebar-session-"+p.id),actions=(android.widget.LinearLayout)base.getChildAt(1);for(int i=0;i<actions.getChildCount();i++)if(actions.getChildAt(i) instanceof android.widget.TextView)assertNotEquals("Настройки сессии",((android.widget.TextView)actions.getChildAt(i)).getText().toString());for(int section=-1;section<3;section++){Method open=WorkspaceController.class.getDeclaredMethod("openLibraryWindow",int.class);open.setAccessible(true);open.invoke(ui,section);assertTrue(sidebar.dialog.isShowing());assertEquals(android.view.View.VISIBLE,actions.getVisibility());AlertDialog window=ShadowAlertDialog.getLatestAlertDialog();assertEquals(android.view.Gravity.CENTER,window.getWindow().getAttributes().gravity);assertEquals(0,window.getWindow().getAttributes().flags&android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);window.cancel();assertTrue(sidebar.dialog.isShowing());assertEquals(android.view.View.VISIBLE,actions.getVisibility());}assertTrue(finished.isEmpty());}

 @Test public void savedAgentCloseNoCancelsYesRetainsProfileAndHistoryForEveryAgent()throws Exception{
  WorkspaceLanguage.select(a,"ru");Method ask=WorkspaceController.class.getDeclaredMethod("closeSession",WorkspaceStore.Session.class);ask.setAccessible(true);
  Method retire=WorkspaceController.class.getDeclaredMethod("retireProfile",WorkspaceStore.Session.class);retire.setAccessible(true);
  java.io.File history=new java.io.File(SessionShell.directory(a.getFilesDir(),p.id),"transcript.txt");history.getParentFile().mkdirs();java.nio.file.Files.write(history.toPath(),"fixture conversation".getBytes(java.nio.charset.StandardCharsets.UTF_8));
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   finished.clear();providerStops.clear();providerConfirmed=true;((Set<?>)get(ui,"pendingCloses")).clear();p.handle=terminal.mHandle;p.saved=true;p.keepHistory=false;p.name="Saved fixture";p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.aiAgent=agent.equals("opencode")?"opencode":"";
   p.codexChat=p.claudeChat=p.geminiChat="id";p.codexThread=p.claudeThread=p.geminiThread="12345678-1234-1234-1234-123456789012";p.aiSavedThread="sesFixture123";
   ui.chatSnapshot=captured->{throw new AssertionError("Saved close must not rebind history");};
   ask.invoke(ui,p);AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertEquals("Нет",d.getButton(-2).getText().toString());assertEquals("Да",d.getButton(-1).getText().toString());d.getButton(-2).performClick();assertTrue(finished.isEmpty());assertTrue(p.saved);assertEquals(terminal.mHandle,p.handle);
   ask.invoke(ui,p);d=ShadowAlertDialog.getLatestAlertDialog();d.getButton(-1).performClick();
   for(int n=0;n<200&&finished.isEmpty();n++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);}
   assertEquals(Collections.singletonList(terminal.mHandle),finished);assertFalse(finished.contains(other.mHandle));assertEquals(other.mHandle,peer.handle);assertTrue(other.isRunning());if(agent.equals("claude"))assertEquals(Collections.singletonList(p.claudeSocketId),providerStops);if(agent.equals("gemini"))assertEquals(Collections.singletonList(p.geminiSocketId),providerStops);if(agent.equals("opencode"))assertEquals(Collections.singletonList(p.id),providerStops);retire.invoke(ui,p);store.awaitWrites();
   assertTrue(p.saved);assertTrue(p.keepHistory);assertTrue(store.sessions.contains(p));assertEquals("",p.handle);assertEquals("fixture conversation",new String(java.nio.file.Files.readAllBytes(history.toPath()),java.nio.charset.StandardCharsets.UTF_8));assertTrue(store.sessions.contains(peer));
   WorkspaceStore reopened=new WorkspaceStore(a,message->fail(message));try{WorkspaceStore.Session restored=reopened.sessions.stream().filter(x->x.id.equals(p.id)).findFirst().get();assertTrue(restored.saved);assertTrue(restored.keepHistory);assertEquals(p.codexThread,restored.codexThread);assertEquals(p.claudeThread,restored.claudeThread);assertEquals(p.geminiThread,restored.geminiThread);assertEquals(p.aiSavedThread,restored.aiSavedThread);}finally{reopened.close();}
  }
 }
 static android.widget.TextView findText(android.view.View root,String value){if(root instanceof android.widget.TextView&&value.equals(((android.widget.TextView)root).getText().toString()))return (android.widget.TextView)root;if(root instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)root;for(int i=0;i<group.getChildCount();i++){android.widget.TextView found=findText(group.getChildAt(i),value);if(found!=null)return found;}}return null;}
 @Test public void inputHistoryClearIsVisibleConfirmsAndOnlyClearsRecentEntries()throws Exception{
  WorkspaceLanguage.select(a,"ru");WorkspaceStore.Command command=new WorkspaceStore.Command();command.name="Keep command";command.command="echo keep";store.commands.add(command);WorkspaceStore.Alias alias=new WorkspaceStore.Alias();alias.name="keep_alias";alias.command="pwd";store.aliases.add(alias);WorkspaceStore.Note note=new WorkspaceStore.Note();note.name="Keep note";note.text="keep body";store.notes.add(note);store.recordCommand("fixture terminal input");store.recordCommand("fixture agent input");org.json.JSONObject before=store.encode();
  Method open=WorkspaceController.class.getDeclaredMethod("openLibraryWindow",int.class);open.setAccessible(true);open.invoke(ui,-1);
  android.view.View content=(android.view.View)get(ui,"libraryContent");android.view.View clear=content.findViewWithTag("input-history-clear");assertNotNull(clear);assertTrue(clear.isEnabled());
  android.view.ViewGroup clearRow=(android.view.ViewGroup)clear.getParent();int rowWidth=Math.round(300*a.getResources().getDisplayMetrics().density);clearRow.measure(android.view.View.MeasureSpec.makeMeasureSpec(rowWidth,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));clearRow.layout(0,0,rowWidth,clearRow.getMeasuredHeight());assertEquals(rowWidth,clear.getRight());assertTrue(clear.getWidth()<rowWidth/2);
  android.view.View description=content.findViewWithTag("input-history-description");assertSame(clearRow,description.getParent());assertTrue(description.getRight()<=clear.getLeft());assertTrue(Math.abs((description.getTop()+description.getBottom())-(clear.getTop()+clear.getBottom()))<=2);
  android.widget.TextView title=ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView().findViewWithTag("agent-create-title");assertEquals(android.view.Gravity.CENTER,title.getGravity());

  clear.performClick();ShadowAlertDialog.getLatestAlertDialog().getButton(-2).performClick();assertEquals(2,store.recentCommands.size());
  clear.performClick();ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();store.awaitWrites();assertTrue(store.recentCommands.isEmpty());content=(android.view.View)get(ui,"libraryContent");assertFalse(content.findViewWithTag("input-history-clear").isEnabled());assertNotNull(findText(content,"История пока пуста"));assertNotNull(findText(content,"0 / 50"));
  org.json.JSONObject after=store.encode();before.remove("recentCommands");after.remove("recentCommands");assertEquals(before.toString(),after.toString());assertTrue(finished.isEmpty());
 }

 @Test public void renamedProfilesRefreshInPlaceWithoutCollapsingSidebar()throws Exception{
  WorkspaceLanguage.select(a,"ru");Method make=WorkspaceController.class.getDeclaredMethod("createSidebar");make.setAccessible(true);
  for(String agent:new String[]{"codex","claude","gemini","opencode","terminal"}){
   p.name="Old name";p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.aiAgent=agent.equals("opencode")?"opencode":"";WorkspaceSidebar menu=(WorkspaceSidebar)make.invoke(ui);menu.show();
   android.widget.LinearLayout frame=menu.body.findViewWithTag("sidebar-session-"+p.id);android.view.ViewGroup heading=(android.view.ViewGroup)frame.getChildAt(0);android.view.View branch=frame.getChildAt(1);heading.getChildAt(0).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   p.name="New "+agent;menu.refreshSessions();assertSame(frame,menu.body.findViewWithTag("sidebar-session-"+p.id));assertEquals(android.view.View.VISIBLE,branch.getVisibility());assertTrue(((android.widget.TextView)frame.findViewWithTag("sidebar-session-title")).getText().toString().startsWith(p.name));assertEquals("Меню: "+p.name,heading.getChildAt(1).getContentDescription().toString());assertSame(other,a.getCurrentSession());assertTrue(finished.isEmpty());menu.dispose();
  }
 }
 @Test public void libraryTitlesAreCenteredForHistoryCommandsAliasesAndNotes()throws Exception{
  Method open=WorkspaceController.class.getDeclaredMethod("openLibraryWindow",int.class);open.setAccessible(true);
  for(int section=-1;section<=2;section++){open.invoke(ui,section);AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();android.widget.TextView title=d.getWindow().getDecorView().findViewWithTag("agent-create-title");assertEquals(android.view.Gravity.CENTER,title.getGravity());android.view.ViewGroup row=(android.view.ViewGroup)title.getParent();int width=Math.round(280*a.getResources().getDisplayMetrics().density);row.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));row.layout(0,0,width,row.getMeasuredHeight());assertEquals(width,title.getLeft()+title.getRight());d.dismiss();}
 }

}

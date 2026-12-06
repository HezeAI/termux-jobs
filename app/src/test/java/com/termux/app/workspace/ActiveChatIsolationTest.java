package com.termux.app.workspace;

import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import com.termux.app.TermuxService;
import com.termux.terminal.TerminalSession;
import com.termux.shared.models.ExecutionCommand;
import com.termux.shared.shell.TermuxSession;
import java.lang.reflect.*;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

/** Synthetic terminals: no process is started and no signal is sent. */
public class ActiveChatIsolationTest extends AgentSettingsPresentationTest {
 static EditText findEdit(View v, String value){
  if(v instanceof EditText && ((EditText)v).getText().toString().equals(value))return (EditText)v;
  if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){EditText found=findEdit(((ViewGroup)v).getChildAt(i),value);if(found!=null)return found;}
  return null;
 }
 static class HeldExecutor extends AbstractExecutorService {
  int submitted;boolean stopped;
  public void execute(Runnable r){submitted++;}
  public void shutdown(){stopped=true;}
  public List<Runnable> shutdownNow(){stopped=true;return Collections.emptyList();}
  public boolean isShutdown(){return stopped;}
  public boolean isTerminated(){return stopped;}
  public boolean awaitTermination(long timeout,TimeUnit unit){return stopped;}
 }
 @Test public void discoveredCodexBindingAllowsRenameButChangedDirectoryNeedsVerification() throws Exception {
  Field sf=WorkspaceController.class.getDeclaredField("store");sf.setAccessible(true);WorkspaceStore store=(WorkspaceStore)sf.get(controller);
  Field rf=WorkspaceController.class.getDeclaredField("codexReader");rf.setAccessible(true);java.util.concurrent.ExecutorService old=(java.util.concurrent.ExecutorService)rf.get(controller);HeldExecutor held=new HeldExecutor();rf.set(controller,held);old.shutdown();
  WorkspaceStore.Session p=profile("codex");store.sessions.clear();store.sessions.add(p);open(p,false);
  CodexStatus status=new CodexStatus();status.thread="thread-X";status.cwd=p.directory;assertTrue(CodexProjects.bind(p,status));
  EditText name=findEdit(editor.getWindow().getDecorView(),"codex");assertNotNull(name);name.setText("renamed");editor.getButton(-1).performClick();store.awaitWrites();idle();
  assertEquals("renamed",p.name);assertEquals("thread-X",p.codexThread);assertEquals(0,held.submitted);
  open(p,false);((EditText)tag("session-working-directory")).setText("/root/different");editor.getButton(-1).performClick();idle();
  assertEquals(1,held.submitted);assertEquals("/root/project",p.directory);assertEquals("thread-X",p.codexThread);
  ShadowAlertDialog.getLatestAlertDialog().cancel();editor.cancel();idle();
 }
 @Test public void activeChatCannotBeReplacedByNewAndKeepsReservation() throws Exception {
  Field sf=WorkspaceController.class.getDeclaredField("store");sf.setAccessible(true);WorkspaceStore store=(WorkspaceStore)sf.get(controller);
  Field serviceField=activity.getClass().getDeclaredField("mTermuxService");serviceField.setAccessible(true);
  Constructor<TermuxSession> ctor=TermuxSession.class.getDeclaredConstructor(TerminalSession.class,ExecutionCommand.class,TermuxSession.TermuxSessionClient.class,boolean.class);ctor.setAccessible(true);
  Method occupied=WorkspaceController.class.getDeclaredMethod("chatOccupied",String.class,String.class,String.class,String.class);occupied.setAccessible(true);
  for(String agent:new String[]{"codex","opencode"}){
   WorkspaceStore.Session p=profile(agent);p.codexChat="id";p.codexThread="thread-X";p.codexSourceDirectory=p.directory;p.aiChat="resume";p.aiThread="sesX";p.aiSavedThread="sesX";
   TerminalSession terminal=new TerminalSession("/fixture/no-executable","/fixture",new String[0],new String[0],null,null);p.handle=terminal.mHandle;
   TermuxService service=new TermuxService();service.getTermuxSessions().add(ctor.newInstance(terminal,new ExecutionCommand(),null,false));serviceField.set(activity,service);store.sessions.clear();store.sessions.add(p);
   open(p,false);tag(agent+"-chat-choice").performClick();AlertDialog chooser=ShadowAlertDialog.getLatestAlertDialog();chooser.getListView().performItemClick(null,0,0);editor.getButton(-1).performClick();idle();
   assertTrue(editor.isShowing());assertEquals("thread-X",p.codexThread);assertEquals("sesX",p.aiSavedThread);
   String id=agent.equals("codex")?"thread-X":"sesX";assertTrue((Boolean)occupied.invoke(controller,agent,p.codexEnvironment,p.aiConnection,id));
   assertFalse((Boolean)occupied.invoke(controller,agent.equals("codex")?"opencode":"codex",p.codexEnvironment,p.aiConnection,id));
   assertTrue(WorkspaceRestart.bindRecorded(p));assertEquals(id,agent.equals("codex")?p.codexThread:p.aiSavedThread);
   editor.cancel();idle();assertEquals("thread-X",p.codexThread);assertEquals("sesX",p.aiSavedThread);
   if(agent.equals("opencode")){
    open(p,false);tag("opencode-chat-choice").performClick();chooser=ShadowAlertDialog.getLatestAlertDialog();chooser.getListView().performItemClick(null,2,2);idle();
    AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();EditText input=findEdit(picker.getWindow().getDecorView(),"sesX");assertNotNull(input);input.setText("sesY");picker.getButton(-1).performClick();
    assertTrue("picker accepted Y",((TextView)tag("opencode-chat-choice")).getText().toString().contains("sesY"));
    assertTrue("synthetic terminal still running",terminal.isRunning());
    assertTrue("X still reserved before saving",(Boolean)occupied.invoke(controller,agent,p.codexEnvironment,p.aiConnection,"sesX"));
    editor.getButton(-1).performClick();idle();
    assertTrue("saved-ID attempt keeps editor open",editor.isShowing());
    assertEquals("sesX",p.aiSavedThread);
    assertTrue("original ID remains reserved",(Boolean)occupied.invoke(controller,agent,p.codexEnvironment,p.aiConnection,"sesX"));
    assertTrue("recorded-ID fallback succeeds",WorkspaceRestart.bindRecorded(p));
    assertEquals("sesX",p.aiThread);editor.cancel();idle();
   }
   open(p,false);EditText name=findEdit(editor.getWindow().getDecorView(),agent);assertNotNull(name);name.setText(agent+" renamed");editor.getButton(-1).performClick();store.awaitWrites();idle();assertEquals(agent+" renamed",p.name);assertEquals(id,agent.equals("codex")?p.codexThread:p.aiSavedThread);
  }
 }
}

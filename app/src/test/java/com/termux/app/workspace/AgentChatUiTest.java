package com.termux.app.workspace;
import android.app.Application;
import android.os.Looper;
import android.widget.FrameLayout;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.view.TerminalView;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,application=Application.class)
public class AgentChatUiTest {
 private boolean hasText(android.view.View v,String text){if(v instanceof android.widget.TextView&&((android.widget.TextView)v).getText().toString().equals(text))return true;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(hasText(g.getChildAt(i),text))return true;}return false;}
 private TermuxActivity activity()throws Exception{TermuxActivity a=Robolectric.buildActivity(TermuxActivity.class).get();a.setTheme(R.style.Theme_Termux_Black);FrameLayout host=new FrameLayout(a);host.setId(R.id.workspace_terminal_surface);TerminalView t=new TerminalView(a,null);host.addView(t);Field f=TermuxActivity.class.getDeclaredField("mTerminalView");f.setAccessible(true);f.set(a,t);com.termux.shared.terminal.io.extrakeys.ExtraKeysView keys=new com.termux.shared.terminal.io.extrakeys.ExtraKeysView(a,null);host.addView(keys);a.setExtraKeysView(keys);keys.setVisibility(android.view.View.GONE);android.widget.RelativeLayout root=new android.widget.RelativeLayout(a);root.setId(R.id.activity_termux_root_relative_layout);root.addView(host,new android.widget.RelativeLayout.LayoutParams(-1,-1));a.setContentView(root);return a;}
 private AgentTerminalScreen screen(TermuxActivity a){return a.findViewById(R.id.activity_termux_root_relative_layout).findViewWithTag("agent-terminal-screen");}
 private android.widget.EditText input(android.view.View v){if(v instanceof android.widget.EditText)return (android.widget.EditText)v;if(v instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)v).getChildCount();i++){android.widget.EditText x=input(((android.view.ViewGroup)v).getChildAt(i));if(x!=null)return x;}return null;}
 private android.view.View send(android.view.View v){if("Send to active terminal".contentEquals(v.getContentDescription()==null?"":v.getContentDescription())||"Отправить в активный терминал".contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;if(v instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)v).getChildCount();i++){android.view.View x=send(((android.view.ViewGroup)v).getChildAt(i));if(x!=null)return x;}return null;}
 private android.widget.Switch switchKeys(android.view.View v){android.view.View x=findText(v,"Extra keys");if(x==null)x=findText(v,"Дополнительные клавши");if(x==null)x=findText(v,"Дополнительные клавиши");return (android.widget.Switch)x;}
 private void nativeTerminal(AgentChatUi ui)throws Exception{java.lang.reflect.Method m=AgentChatUi.class.getDeclaredMethod("nativeTerminal");m.setAccessible(true);m.invoke(ui);}
 private WorkspaceStore.Session profile(){WorkspaceStore.Session s=new WorkspaceStore.Session();s.aiAgent="opencode";s.aiThread="ses_test";return s;}
 private JSONObject result()throws Exception{return new JSONObject().put("ok",true).put("nativeChat",true).put("rows",new JSONArray()).put("forms",new JSONArray());}
 private void drain()throws Exception{Thread.sleep(30);Shadows.shadowOf(Looper.getMainLooper()).idle();}
 @Test public void openReasoningOffersPagerWhenLiveRowBecomesTruncatedEvenDuringSelection()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();AtomicInteger reads=new AtomicInteger();
  AtomicInteger lastOffset=new AtomicInteger(-1);
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(owner,q)->{
   if(q.optString("op").equals("chat-detail")){
    lastOffset.set(q.optInt("offset"));
    int call=reads.incrementAndGet();
    String chunk=call==1?"complete reasoning":call==2?"complete reasoning with more":call==3?"different thought, same size":call==4?"original first page":"replacement summary";
    return new JSONObject().put("ok",true).put("body",chunk).put("next",call==4?chunk.length():JSONObject.NULL);
   }
   return result().put("session",p.aiThread).put("connected",true);
  });
  try{
   ui.sync();for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());
   JSONObject row=new JSONObject().put("key","thought").put("kind","reasoning").put("message","m").put("part","reasoning").put("body","short thought").put("more",false);
   java.lang.reflect.Method open=AgentChatUi.class.getDeclaredMethod("details",JSONObject.class);open.setAccessible(true);open.invoke(ui,row);
   android.widget.TextView body=org.robolectric.util.ReflectionHelpers.getField(ui,"thinkingBody");android.widget.ScrollView scroll=org.robolectric.util.ReflectionHelpers.getField(ui,"thinkingScroll");
   android.widget.TextView more=(android.widget.TextView)((android.view.ViewGroup)scroll.getParent()).getChildAt(1);assertEquals(android.view.View.GONE,more.getVisibility());
   android.text.Selection.setSelection((android.text.Spannable)body.getText(),0,3);
   java.util.Map<String,JSONObject> rows=org.robolectric.util.ReflectionHelpers.getField(ui,"rows");rows.put("thought",new JSONObject(row.toString()).put("more",true).put("body","complete").put("bodyLength","complete reasoning".length()));
   java.lang.reflect.Method refresh=AgentChatUi.class.getDeclaredMethod("refreshThinkingDetails");refresh.setAccessible(true);refresh.invoke(ui);
   assertEquals(android.view.View.VISIBLE,more.getVisibility());assertEquals("short thought",body.getText().toString());assertEquals(0,body.getSelectionStart());assertEquals(3,body.getSelectionEnd());
   more.performClick();for(int i=0;i<30&&reads.get()==0;i++)drain();for(int i=0;i<30&&more.getVisibility()!=android.view.View.GONE;i++)drain();assertEquals(1,reads.get());assertEquals(android.view.View.GONE,more.getVisibility());
   refresh.invoke(ui);assertEquals("same truncated snapshot must not re-open completed pagination",android.view.View.GONE,more.getVisibility());
   rows.get("thought").put("bodyLength","complete reasoning with more".length());
   refresh.invoke(ui);assertEquals("new content should be available even when both snapshots are truncated",android.view.View.VISIBLE,more.getVisibility());
   more.performClick();for(int i=0;i<30&&more.getVisibility()!=android.view.View.GONE;i++)drain();
   assertEquals(2,reads.get());assertEquals("complete reasoning with more",body.getText().toString());
   rows.get("thought").put("body","different");
   refresh.invoke(ui);assertEquals("a different truncated prefix should be available at the same full length",android.view.View.VISIBLE,more.getVisibility());
   more.performClick();for(int i=0;i<30&&more.getVisibility()!=android.view.View.GONE;i++)drain();
   assertEquals(3,reads.get());assertEquals("different thought, same size",body.getText().toString());
   rows.get("thought").put("body","original").put("bodyLength",42);
   refresh.invoke(ui);more.performClick();
   for(int i=0;i<30&&(!more.isEnabled()||reads.get()<4);i++)drain();
   assertEquals("original first page",body.getText().toString());
   rows.get("thought").put("body","replacement").put("bodyLength","replacement summary".length());
   more.performClick();for(int i=0;i<30&&more.getVisibility()!=android.view.View.GONE;i++)drain();
   assertEquals(5,reads.get());assertEquals(0,lastOffset.get());assertEquals("replacement summary",body.getText().toString());
   org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().dismiss();refresh.invoke(ui);assertEquals(android.view.View.GONE,more.getVisibility());
  }finally{ui.close();}
 }
 @Test public void reconnectIsOwnedByChatSurvivesCacheAndSteeringAckDoesNotHideIt()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile(),second=profile();second.id="healthy-peer";AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean recovering=new AtomicBoolean(true),hold=new AtomicBoolean(false);CountDownLatch release=new CountDownLatch(1);
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{if(q.optString("op").equals("chat-send"))return new JSONObject().put("ok",true).put("accepted",true).put("delivery","current");if(hold.get())release.await(2,TimeUnit.SECONDS);return result().put("connected",true).put("busy",true).put("session",p.id).put("stopToken","turn-"+p.id).put("modelConnection",p.id.equals(first.id)&&recovering.get()?new JSONObject().put("state","retrying").put("turn","turn-"+p.id).put("attempt",1).put("limit",5).put("reason","synthetic reset"):JSONObject.NULL);});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();AgentChatView chat=(AgentChatView)((FrameLayout)a.findViewById(R.id.workspace_terminal_surface)).getChildAt(2);assertTrue(chat.status.getText().toString().contains("1/5"));AtomicInteger accepted=new AtomicInteger();ui.send("clarification",accepted::incrementAndGet);for(int i=0;i<30&&accepted.get()==0;i++)drain();assertEquals(1,accepted.get());assertEquals(android.view.View.VISIBLE,chat.status.getVisibility());
   selected.set(second);ui.sync();assertEquals(android.view.View.GONE,chat.status.getVisibility());for(int i=0;i<10;i++)drain();hold.set(true);selected.set(first);ui.sync();assertEquals(android.view.View.VISIBLE,chat.status.getVisibility());assertTrue(chat.status.getText().toString().contains("1/5"));assertTrue(ui.working());
   recovering.set(false);hold.set(false);release.countDown();Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));for(int i=0;i<30&&chat.status.getVisibility()!=android.view.View.GONE;i++)drain();assertEquals(android.view.View.GONE,chat.status.getVisibility());
  }finally{release.countDown();ui.close();}
 }
 @Test public void codexDeliveryCaptionBelongsToExactMessageAndSuccessfulFooterDisappears()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile(),second=profile();first.aiAgent=second.aiAgent="";first.environment=second.environment="codex";second.id="second-codex";java.io.File marker=CodexChatControl.marker(a.getFilesDir(),first),other=CodexChatControl.marker(a.getFilesDir(),second);marker.getParentFile().mkdirs();marker.createNewFile();other.getParentFile().mkdirs();other.createNewFile();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);java.util.Map<String,JSONArray> messages=new java.util.concurrent.ConcurrentHashMap<>();AtomicInteger count=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{if(q.optString("op").equals("chat-send")){JSONObject receipt=new JSONObject().put("ok",true).put("accepted",true).put("delivery","current").put("clientId",q.getString("id"));JSONArray rows=messages.computeIfAbsent(p.id,k->new JSONArray());synchronized(rows){rows.put(new JSONObject().put("kind","user").put("key",q.getString("id")).put("message",q.getString("id")).put("body",q.getString("text")).put("deliveryReceipt",receipt));}return receipt;}return result().put("session",p.id).put("connected",true).put("busy",true).put("stopToken","turn").put("rows",messages.getOrDefault(p.id,new JSONArray()));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();AgentChatView chat=(AgentChatView)((FrameLayout)a.findViewById(R.id.workspace_terminal_surface)).getChildAt(2);for(int n=1;n<=2;n++){ui.send("same text",count::incrementAndGet);for(int i=0;i<30&&count.get()<n;i++)drain();}for(int i=0;i<10;i++)drain();assertEquals(2,count.get());assertEquals(android.view.View.GONE,chat.connection.getVisibility());JSONArray rows=messages.get(first.id);assertNotEquals(rows.getJSONObject(0).getString("key"),rows.getJSONObject(1).getString("key"));
   android.view.View caption=chat.findViewWithTag("delivery-"+rows.getJSONObject(0).getString("key"));assertNotNull(caption);caption.performClick();android.app.AlertDialog details=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(hasText(details.getWindow().getDecorView(),new AgentMessageDelivery(rows.getJSONObject(0).getJSONObject("deliveryReceipt")).notice(WorkspaceLanguage.code(a).equals("ru"))));details.dismiss();selected.set(second);ui.sync();assertNull(chat.findViewWithTag(caption.getTag()));for(int i=0;i<5;i++)drain();selected.set(first);ui.sync();assertNotNull(chat.findViewWithTag(caption.getTag()));assertEquals(android.view.View.GONE,chat.connection.getVisibility());
  }finally{ui.close();marker.delete();other.delete();}
 }
 @Test public void sessionSwitchRestoresItsOwnChatScaleWithoutRestartingTheChat()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile(),second=profile();first.chatScale=75;second.chatScale=125;AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->result());
  try{ui.sync();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertEquals(75,chat.scalePercent());selected.set(second);ui.sync();assertEquals(125,chat.scalePercent());selected.set(first);ui.sync();assertEquals(75,chat.scalePercent());first.chatScale=50;ui.applyPresentationScale();assertEquals(50,chat.scalePercent());assertSame(chat,host.getChildAt(host.getChildCount()-1));assertEquals(125,second.chatScale);}finally{ui.close();}
 }
 @Test public void composerGeometryAndDraftScaleOnlyForChatAndRestoreForTerminalAndClose()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session agent=profile(),local=new WorkspaceStore.Session();agent.chatScale=75;AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(agent);AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->result());android.widget.LinearLayout line=new android.widget.LinearLayout(a);android.widget.EditText composer=new android.widget.EditText(a);composer.setTextSize(20);composer.setText("draft");composer.setSelection(3);line.addView(composer);android.widget.TextView send=new android.widget.TextView(a);line.addView(send,new android.widget.LinearLayout.LayoutParams(48,48));((FrameLayout)a.findViewById(R.id.workspace_terminal_surface)).addView(line);ui.composer(composer,line);float base=composer.getTextSize();
  try{ui.sync();assertEquals(base*.75,composer.getTextSize(),.01);assertEquals(36,send.getLayoutParams().height);assertEquals("draft",composer.getText().toString());assertEquals(3,composer.getSelectionStart());selected.set(local);ui.sync();assertEquals(base,composer.getTextSize(),.01);assertEquals(48,send.getLayoutParams().height);selected.set(agent);ui.sync();assertEquals(base*.75,composer.getTextSize(),.01);}finally{ui.close();}assertEquals(base,composer.getTextSize(),.01);assertEquals(48,send.getLayoutParams().height);
 }
 @Test public void pollingDoesNotUncoverTerminalBehindAnExternalDesktop()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session local=profile();local.aiAgent="";AtomicBoolean desktop=new AtomicBoolean(true);
  AgentChatUi ui=new AgentChatUi(a,()->local,()->true,(p,q)->result());
  try{ui.externalDisplay(desktop::get);ui.sync();assertEquals(android.view.View.INVISIBLE,a.getTerminalView().getVisibility());
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));assertEquals(android.view.View.INVISIBLE,a.getTerminalView().getVisibility());
   desktop.set(false);ui.sync();assertEquals(android.view.View.VISIBLE,a.getTerminalView().getVisibility());
  }finally{ui.close();}
 }
 @Test public void lateSnapshotCannotReplaceAnotherSessionsScreen()throws Exception{
  TermuxActivity a=activity();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(profile());CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{entered.countDown();release.await(2,TimeUnit.SECONDS);return result();});
  try{Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(entered.await(2,TimeUnit.SECONDS));assertEquals(android.view.View.INVISIBLE,a.getTerminalView().getVisibility());WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();release.countDown();for(int i=0;i<8;i++)drain();assertFalse(ui.showing());}finally{release.countDown();ui.close();}
 }
 @Test public void nativeComposerSendsThroughApiAndAcknowledgesOnlyAfterSuccess()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();AtomicInteger sends=new AtomicInteger(),ack=new AtomicInteger();AtomicReference<String> sent=new AtomicReference<>();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("chat-send")){sends.incrementAndGet();assertEquals("message",q.optString("kind"));sent.set(q.optString("text"));return new JSONObject().put("ok",true).put("accepted",true);}return result();});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());ui.send("hello",ack::incrementAndGet);for(int i=0;i<30&&ack.get()==0;i++)drain();assertEquals(1,sends.get());assertEquals(1,ack.get());assertEquals("hello",sent.get());}finally{ui.close();}
 }
 @Test public void terminalScreenTemporarilyEnablesKeyboardAndRestoresParent()throws Exception{
  TermuxActivity a=activity();a.getWindowManager().addView(a.getWindow().getDecorView(),new android.view.WindowManager.LayoutParams(-1,-1));WorkspaceStore.Session selected=profile();AtomicInteger closedNative=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("terminal-close"))closedNative.incrementAndGet();return result();});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();a.getTerminalView().setSoftKeyboardInputEnabled(false);ui.terminal();
   AgentTerminalScreen dialog=screen(a);
   assertNotNull(dialog);assertTrue(dialog.isShowing());assertEquals(0,a.getWindow().getAttributes().flags & (android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE));assertEquals(15,a.getExtraKeysView().getChildCount());assertNotNull(dialog.findViewWithTag("agent-terminal-return"));assertFalse(hasText(dialog,"Enter"));send(dialog).performClick();assertTrue(dialog.isShowing());assertTrue(a.getTerminalView().isSoftKeyboardInputEnabled());android.view.MotionEvent tap=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_UP,10,10,0);new com.termux.app.terminal.TermuxTerminalViewClient(a,null).onTerminalMouseTap(tap);drain();tap.recycle();assertTrue(org.robolectric.Shadows.shadowOf((android.view.inputmethod.InputMethodManager)a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).isSoftInputVisible());assertEquals(-1,dialog.getLayoutParams().width);assertEquals(-1,dialog.getLayoutParams().height);assertEquals(android.view.View.GONE,a.getExtraKeysView().getVisibility());switchKeys(dialog).performClick();assertEquals(android.view.View.VISIBLE,a.getExtraKeysView().getVisibility());assertNotSame(a.findViewById(R.id.workspace_terminal_surface),a.getExtraKeysView().getParent());dialog.dismiss();for(int i=0;i<10&&closedNative.get()==0;i++)drain();
   assertFalse(a.getTerminalView().isSoftKeyboardInputEnabled());assertSame(a.findViewById(R.id.workspace_terminal_surface),a.getTerminalView().getParent());assertEquals(0,closedNative.get());assertSame(a.findViewById(R.id.workspace_terminal_surface),a.getExtraKeysView().getParent());assertEquals(android.view.View.GONE,a.getExtraKeysView().getVisibility());
  }finally{ui.close();a.getWindowManager().removeViewImmediate(a.getWindow().getDecorView());}
 }

 @Test public void agentChatHasNoShellComposerAndOrdinaryMessagesKeepMessageKind()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();AtomicReference<String> kind=new AtomicReference<>();AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("chat-send")){kind.set(q.optString("kind"));return new JSONObject().put("ok",true).put("accepted",true);}return result();});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertFalse(hasText(chat,"Shell"));assertFalse(hasText(chat,"Команда без модели…"));assertNull(chat.folder.getParent());assertSame(chat.folder,ui.attachmentButton());ui.send("ordinary message",()->{});for(int i=0;i<30&&kind.get()==null;i++)drain();assertEquals("message",kind.get());}finally{ui.close();}
 }
 @Test public void legacySessionRevealsTerminalOnlyAfterStatusConfirmsIt()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("chat-snapshot"))throw new java.io.IOException("Unsupported legacy operation");return new JSONObject().put("ok",true).put("nativeChat",false);});
  try{ui.sync();assertEquals(android.view.View.INVISIBLE,a.getTerminalView().getVisibility());for(int i=0;i<30&&a.getTerminalView().getVisibility()!=android.view.View.VISIBLE;i++)drain();assertEquals(android.view.View.VISIBLE,a.getTerminalView().getVisibility());assertFalse(ui.showing());}finally{ui.close();}
 }

 @Test public void chatExtraKeysToggleAndRestoreTheirNativeOwnerOnSessionSwitch()throws Exception{
  TermuxActivity a=activity();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(profile());AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->result());
  try{for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(a.getExtraKeysView().getExtraKeysViewClient() instanceof ChatExtraKeys);assertFalse(ui.extraKeysVisible());ui.toggleExtraKeys();assertTrue(ui.extraKeysVisible());assertNotSame(a.findViewById(R.id.workspace_terminal_surface),a.getExtraKeysView().getParent());ui.toggleExtraKeys();assertSame(a.findViewById(R.id.workspace_terminal_surface),a.getExtraKeysView().getParent());ui.toggleExtraKeys();WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();assertSame(a.findViewById(R.id.workspace_terminal_surface),a.getExtraKeysView().getParent());assertNull(a.getExtraKeysView().getExtraKeysViewClient());assertEquals(android.view.View.GONE,a.getExtraKeysView().getVisibility());}finally{ui.close();}
 }

 @Test public void connectingFailureAndRecoveryAppearInsideTranscript()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();AtomicBoolean fail=new AtomicBoolean(true);CountDownLatch release=new CountDownLatch(1);
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{release.await(2,TimeUnit.SECONDS);if(fail.get())throw new java.io.IOException("Unavailable");return result().put("connected",true);});
  try{ui.sync();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertSame(chat.requests,chat.connection.getParent());assertEquals(android.view.View.VISIBLE,chat.connection.getVisibility());assertTrue(chat.connection.getText().toString().contains("Подключение")||chat.connection.getText().toString().contains("Connecting"));ui.send("keep this draft",()->fail("Must not acknowledge before connecting"));assertTrue(ui.handlesComposer());release.countDown();
   for(int i=0;i<30&&!chat.connection.getText().toString().contains("Retrying")&&!chat.connection.getText().toString().contains("Повторяем");i++)drain();assertTrue(chat.connection.getText().toString().contains("No connection")||chat.connection.getText().toString().contains("Нет связи"));assertEquals(android.view.View.INVISIBLE,a.getTerminalView().getVisibility());
   fail.set(false);for(int i=0;i<30&&!chat.connection.getText().toString().contains("Send a message")&&!chat.connection.getText().toString().contains("Напишите сообщение");i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));drain();}assertTrue(ui.showing());assertEquals(android.view.View.VISIBLE,chat.connection.getVisibility());assertTrue(chat.connection.getText().toString().contains("Send a message")||chat.connection.getText().toString().contains("Напишите сообщение"));
  }finally{release.countDown();ui.close();}
 }

 @Test public void geminiUsesItsOwnRunAndSessionForApiSendsAndPrefix()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();selected.aiAgent="";selected.geminiAgent=true;AtomicInteger accepted=new AtomicInteger();AtomicReference<String> sentSession=new AtomicReference<>();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{assertTrue(p.geminiAgent);assertEquals(selected.geminiSocketId,p.geminiSocketId);if(q.optString("op").equals("chat-send")){sentSession.set(q.optString("session"));assertEquals("message",q.optString("kind"));return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session",selected.geminiThread).put("connected",true).put("rows",new JSONArray().put(new JSONObject().put("key","answer").put("message","msg_answer").put("part","text").put("kind","text").put("body","native answer")));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.structured());assertEquals("Gemini",ui.name());FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat,"Gemini"));assertTrue(hasText(chat,"native answer"));ui.send("hello",accepted::incrementAndGet);for(int i=0;i<30&&accepted.get()==0;i++)drain();assertEquals(1,accepted.get());assertEquals(selected.geminiThread,sentSession.get());}finally{ui.close();}
 }
 @Test public void geminiNativeWindowClosesWithoutStoppingItsRun()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();selected.aiAgent="";selected.geminiAgent=true;java.util.List<String> operations=new java.util.concurrent.CopyOnWriteArrayList<>();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{operations.add(q.optString("op"));return result().put("session",selected.geminiThread).put("connected",true);});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();ui.terminal();AgentTerminalScreen dialog=screen(a);assertNotNull(dialog);assertTrue(dialog.isShowing());assertFalse(hasText(dialog,"Esc"));assertFalse(hasText(dialog,"Enter"));send(dialog).performClick();assertTrue(dialog.isShowing());dialog.findViewWithTag("agent-terminal-return").performClick();for(int i=0;i<20&&!operations.contains("terminal-close");i++)drain();assertFalse(operations.contains("terminal-open"));assertFalse(operations.contains("terminal-close"));assertFalse(operations.contains("terminal-exit"));assertFalse(operations.contains("stop"));assertTrue(ui.showing());}finally{ui.close();}
 }

 @Test public void geminiResumeDropsOldAcknowledgementAndUsesNewSessionToken()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();selected.aiAgent="";selected.geminiAgent=true;AtomicReference<String> token=new AtomicReference<>(selected.geminiThread);CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger accepted=new AtomicInteger();java.util.List<String> ids=new java.util.concurrent.CopyOnWriteArrayList<>();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("chat-send")){ids.add(q.optString("id"));if(q.optString("session").equals(selected.geminiThread)){entered.countDown();release.await(3,TimeUnit.SECONDS);}else assertEquals(token.get(),q.optString("session"));return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session",token.get()).put("connected",true);});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();ui.send("same draft",accepted::incrementAndGet);assertTrue(entered.await(2,TimeUnit.SECONDS));token.set(java.util.UUID.randomUUID().toString());Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));for(int i=0;i<10;i++)drain();release.countDown();for(int i=0;i<10;i++)drain();assertEquals(0,accepted.get());ui.send("same draft",accepted::incrementAndGet);for(int i=0;i<30&&accepted.get()==0;i++)drain();assertEquals(1,accepted.get());assertEquals(2,ids.size());assertNotEquals(ids.get(0),ids.get(1));}finally{release.countDown();ui.close();}
 }

 @Test public void geminiNativeClearRemovesCachedTranscriptRows()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();selected.aiAgent="";selected.geminiAgent=true;AtomicBoolean cleared=new AtomicBoolean();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{JSONObject r=result().put("session",selected.geminiThread).put("connected",true).put("knownMessages",new JSONArray());if(!cleared.get()){r.put("knownMessages",new JSONArray().put("msg_old"));r.put("rows",new JSONArray().put(new JSONObject().put("key","old").put("message","msg_old").put("part","text").put("kind","text").put("body","old native reply")));}return r;});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat,"old native reply"));cleared.set(true);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));for(int i=0;i<30&&hasText(chat,"old native reply");i++)drain();assertFalse(hasText(chat,"old native reply"));}finally{ui.close();}
 }

 @Test public void nativeWindowsBuildLargeKeysWhenHiddenPagerHasNotCreatedThem()throws Exception{
  for(boolean gemini:new boolean[]{false,true}){
   TermuxActivity a=activity();a.setExtraKeysView(null);WorkspaceStore.Session selected=profile();selected.geminiAgent=gemini;if(gemini)selected.aiAgent="";
   AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->result().put("session",selected.geminiThread).put("connected",true));
   try{for(int i=0;i<30&&!ui.showing();i++)drain();assertNull(a.getExtraKeysView());ui.terminal();AgentTerminalScreen dialog=screen(a);assertNotNull(dialog);assertTrue(dialog.isShowing());com.termux.shared.terminal.io.extrakeys.ExtraKeysView keys=a.getExtraKeysView();assertNotNull(keys);assertEquals(15,keys.getChildCount());assertEquals(2,keys.getRowCount());assertTrue(keys.getExtraKeysViewClient() instanceof com.termux.app.terminal.io.TermuxTerminalExtraKeys);assertTrue(hasText(keys,"ESC"));assertTrue(hasText(keys,"CTRL"));assertTrue(hasText(keys,"ALT"));assertTrue(hasText(keys,"↑"));assertTrue(hasText(keys,"↓"));assertTrue(hasText(keys,"←"));assertTrue(hasText(keys,"→"));assertEquals(android.view.View.GONE,keys.getVisibility());switchKeys(dialog).performClick();assertEquals(android.view.View.VISIBLE,keys.getVisibility());assertTrue(keys.getLayoutParams().height>=Math.round(80*a.getResources().getDisplayMetrics().density));assertFalse(hasText(dialog,"Esc"));assertFalse(hasText(dialog,"Enter"));dialog.findViewWithTag("agent-terminal-return").performClick();for(int i=0;i<20&&a.getExtraKeysView()!=null;i++)drain();assertNull(a.getExtraKeysView());assertTrue(ui.showing());}finally{ui.close();}
  }
 }

 @Test public void robotWindowOpensBeforeEitherChatTransportConnects()throws Exception{
  for(boolean gemini:new boolean[]{false,true}){
   TermuxActivity a=activity();a.setExtraKeysView(null);WorkspaceStore.Session selected=profile();selected.geminiAgent=gemini;if(gemini)selected.aiAgent="";CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
   AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("terminal-open")){entered.countDown();release.await(2,TimeUnit.SECONDS);}throw new java.io.IOException("No bridge");});
   try{ui.sync();assertTrue(ui.terminalAvailable());assertFalse(ui.structured());nativeTerminal(ui);AgentTerminalScreen dialog=screen(a);assertNotNull(dialog);assertTrue(dialog.isShowing());assertEquals(15,a.getExtraKeysView().getChildCount());assertTrue(entered.await(2,TimeUnit.SECONDS));release.countDown();for(int i=0;i<10;i++)drain();assertTrue(dialog.isShowing());assertTrue(hasText(dialog,"The control channel is not available yet. The current session terminal is shown below: check agent startup or sign-in.")||hasText(dialog,"Канал управления пока недоступен. Ниже — терминал текущей сессии: проверьте запуск агента или вход."));dialog.findViewWithTag("agent-terminal-return").performClick();for(int i=0;i<20&&a.getExtraKeysView()!=null;i++)drain();assertNull(a.getExtraKeysView());}finally{release.countDown();ui.close();}
  }
 }
 @Test public void rejectedSendNoticeSurvivesPollingAndDoesNotResendAutomatically()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();AtomicBoolean reject=new AtomicBoolean(true);AtomicInteger sends=new AtomicInteger(),ack=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("chat-send")){sends.incrementAndGet();if(reject.get())throw new java.io.IOException("not ready");return new JSONObject().put("ok",true).put("accepted",true);}return result().put("connected",true);});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);ui.send("draft",ack::incrementAndGet);for(int i=0;i<30&&!chat.connection.getText().toString().contains("не подтверждена")&&!chat.connection.getText().toString().contains("Delivery unconfirmed");i++)drain();String notice=chat.connection.getText().toString();assertTrue(notice.contains("не подтверждена")||notice.contains("Delivery unconfirmed"));Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));for(int i=0;i<8;i++)drain();assertEquals(notice,chat.connection.getText().toString());assertEquals(1,sends.get());assertEquals(0,ack.get());reject.set(false);ui.send("draft",ack::incrementAndGet);for(int i=0;i<30&&ack.get()==0;i++)drain();assertEquals(2,sends.get());assertEquals(1,ack.get());}finally{ui.close();}
 }

 @Test public void returningToEitherAgentRestoresItsRowsImmediatelyWithoutWaitingForTransport()throws Exception{
  for(boolean gemini:new boolean[]{false,true}){
   TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.geminiAgent=gemini;if(gemini)first.aiAgent="";AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean block=new AtomicBoolean();CountDownLatch release=new CountDownLatch(1);
   AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{if(block.get())release.await(3,TimeUnit.SECONDS);return result().put("session",first.geminiThread).put("connected",true).put("rows",new JSONArray().put(new JSONObject().put("key","owned").put("message","msg_owned").put("part","text").put("kind","text").put("body","cached reply")));});
   try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);String text="cached reply";assertTrue(hasText(chat,text));block.set(true);WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();assertFalse(ui.showing());selected.set(first);ui.sync();assertTrue(ui.showing());assertTrue(hasText(chat,text));assertFalse(chat.connection.getText().toString().contains("Подключение…"));assertFalse(chat.connection.getText().toString().equals("Connecting…"));}finally{release.countDown();ui.close();}
  }
 }
 @Test public void cachedRowsNeverRestoreOldPermissionButtons()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean block=new AtomicBoolean();CountDownLatch release=new CountDownLatch(1);
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{if(block.get())release.await(3,TimeUnit.SECONDS);return result().put("connected",true).put("permission",new JSONObject().put("id","old_request").put("title","permission sentinel").put("body","old permission"));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat.requests,"permission sentinel\nold permission"));block.set(true);WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();selected.set(first);ui.sync();assertTrue(ui.showing());assertFalse(hasText(chat.requests,"permission sentinel\nold permission"));}finally{release.countDown();ui.close();}
 }
 @Test public void upperTabNavigationKeepsSameChatViewsAndDoesNotIssueStop()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();AtomicBoolean visible=new AtomicBoolean(true);java.util.List<String> operations=new java.util.concurrent.CopyOnWriteArrayList<>();
  AgentChatUi ui=new AgentChatUi(a,()->first,visible::get,(p,q)->{operations.add(q.optString("op"));return result().put("connected",true).put("rows",new JSONArray().put(new JSONObject().put("key","same").put("message","msg_same").put("part","text").put("kind","text").put("body","same row")));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);android.view.View row=chat.timeline.getChildAt(1);visible.set(false);ui.sync();int before=operations.size();Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));for(int i=0;i<5;i++)drain();assertEquals(before,operations.size());visible.set(true);ui.sync();assertTrue(ui.showing());assertSame(row,chat.timeline.getChildAt(1));assertFalse(operations.contains("stop"));assertFalse(operations.contains("terminal-open"));assertFalse(operations.contains("terminal-close"));}finally{ui.close();}
 }

 @Test public void refreshedGeminiSessionInvalidatesRestoredOldChat()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.aiAgent="";first.geminiAgent=true;AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicReference<String> token=new AtomicReference<>(first.geminiThread);
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->result().put("session",token.get()).put("connected",true).put("rows",new JSONArray().put(new JSONObject().put("key",token.get()).put("message",token.get()).put("part","text").put("kind","text").put("body",token.get().equals(first.geminiThread)?"old cached chat":"new actual chat"))));
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat,"old cached chat"));WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();token.set(java.util.UUID.randomUUID().toString());selected.set(first);ui.sync();assertTrue(hasText(chat,"old cached chat"));Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));for(int i=0;i<30&&!hasText(chat,"new actual chat");i++)drain();assertTrue(hasText(chat,"new actual chat"));assertFalse(hasText(chat,"old cached chat"));}finally{ui.close();}
 }

 @Test public void claudeUsesItsOwnRunSessionAndPermissionNonce()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.aiAgent="";first.claudeAgent=true;AtomicReference<JSONObject> answer=new AtomicReference<>();
  AgentChatUi ui=new AgentChatUi(a,()->first,()->true,(p,q)->{assertTrue(p.claudeAgent);assertEquals(first.claudeSocketId,p.claudeSocketId);if(q.optString("op").equals("answer")){answer.set(q);return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session",first.claudeThread).put("connected",true).put("rows",new JSONArray().put(new JSONObject().put("key","claude").put("message","msg_claude").put("part","text").put("kind","text").put("body","native Claude answer"))).put("permission",new JSONObject().put("id","owned_permission").put("nonce","owned_nonce").put("title","Write").put("body","native input"));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();assertEquals("Claude",ui.name());FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat,"Claude"));assertTrue(hasText(chat,"native Claude answer"));android.view.View button=findText(chat.requests,"Yes, once");if(button==null)button=findText(chat.requests,"Да, разово");assertNotNull(button);button.performClick();for(int i=0;i<30&&answer.get()==null;i++)drain();assertNotNull(answer.get());assertEquals(first.claudeThread,answer.get().optString("session"));assertEquals("owned_nonce",answer.get().optString("nonce"));assertEquals("proceed_once",answer.get().optString("outcome"));}finally{ui.close();}
 }
 private android.view.View findText(android.view.View v,String text){if(v instanceof android.widget.TextView&&((android.widget.TextView)v).getText().toString().equals(text))return v;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.view.View found=findText(g.getChildAt(i),text);if(found!=null)return found;}}return null;}
 @Test public void fourAgentScreensOnlyChangePresentationAndKeepDrafts()throws Exception{
  for(String kind:new String[]{"codex","claude","gemini","opencode"}){
   TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent=kind.equals("opencode")?kind:"";p.environment=kind.equals("codex")?"codex":"ubuntu";p.claudeAgent=kind.equals("claude");p.geminiAgent=kind.equals("gemini");p.name="Owned "+kind;p.directory="/project/long path";
   java.io.File marker=CodexChatControl.marker(a.getFilesDir(),p);if(kind.equals("codex")){marker.getParentFile().mkdirs();marker.createNewFile();}
   java.util.List<String> ops=new java.util.concurrent.CopyOnWriteArrayList<>();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(p);AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(owner,q)->{ops.add(q.optString("op"));return result().put("connected",true).put("busy",true).put("session",owner.id);});
   try{ui.sync();ui.terminal();AgentTerminalScreen screen=screen(a);assertTrue(screen.isShowing());assertFalse(hasText(screen,p.name));assertFalse(hasText(screen,p.directory));assertNull(findText(screen,"Enter"));assertNull(findText(screen,"Minimize"));assertSame(screen,a.getTerminalView().getRootView().findViewWithTag("agent-terminal-screen"));
    android.widget.EditText draft=input(screen);draft.setText("unsent command");switchKeys(screen).performClick();screen.findViewWithTag("agent-terminal-return").performClick();assertFalse(screen.isShowing());Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));assertSame(a.findViewById(R.id.workspace_terminal_surface),a.getTerminalView().getParent());
    ui.terminal();screen=screen(a);assertEquals("unsent command",input(screen).getText().toString());assertTrue(switchKeys(screen).isChecked());selected.set(new WorkspaceStore.Session());ui.sync();assertFalse(screen.isShowing());for(int n=0;n<4;n++)drain();
    for(String op:ops)assertFalse(kind+" unexpected transition: "+op,java.util.Arrays.asList("terminal-open","terminal-close","terminal-exit","stop","chat-interrupt","chat-send").contains(op));
   }finally{ui.close();if(kind.equals("codex"))marker.delete();}
  }
 }
 @Test public void explicitNativeHandoffStillReportsBusyWithoutInterrupting()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent="";p.claudeAgent=true;java.util.List<String> ops=new java.util.concurrent.CopyOnWriteArrayList<>();AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(owner,q)->{ops.add(q.optString("op"));return q.optString("op").equals("terminal-open")?new JSONObject().put("ok",true).put("terminalReady",false).put("terminalNotice","Native handoff waits"):result();});
  try{nativeTerminal(ui);AgentTerminalScreen screen=screen(a);for(int n=0;n<30&&!hasText(screen,"Native handoff waits");n++)drain();assertTrue(hasText(screen,"Native handoff waits"));screen.findViewWithTag("agent-terminal-return").performClick();for(int n=0;n<10;n++)drain();assertFalse(ops.contains("terminal-exit"));assertFalse(ops.contains("stop"));assertFalse(ops.contains("chat-interrupt"));}finally{ui.close();}
 }
 @Test public void claudeCachedChatAndSendUseClaudeThreadAfterReturningFromGemini()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.aiAgent="";first.claudeAgent=true;AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicInteger sent=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{if(q.optString("op").equals("chat-send")){assertTrue(p.claudeAgent);assertEquals(first.claudeThread,q.optString("session"));sent.incrementAndGet();return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session",p.claudeAgent?p.claudeThread:p.geminiThread).put("connected",true).put("rows",new JSONArray().put(new JSONObject().put("key","answer").put("message","msg_a").put("part","text").put("kind","text").put("body",p.claudeAgent?"Claude cache":"Gemini cache")));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);WorkspaceStore.Session other=profile();other.aiAgent="";other.geminiAgent=true;selected.set(other);ui.sync();selected.set(first);ui.sync();assertTrue(hasText(chat,"Claude cache"));ui.send("hello",()->{});for(int i=0;i<30&&sent.get()==0;i++)drain();assertEquals(1,sent.get());}finally{ui.close();}
 }

 @Test public void overlappingPagesKeepFragmentsInChronologicalOrder()throws Exception{
  LinkedHashMap<String,JSONObject> newer=new LinkedHashMap<>(),older=new LinkedHashMap<>();
  JSONObject live=new JSONObject().put("body","current authoritative content");
  for(String key:new String[]{"shared","new"})newer.put(key,key.equals("shared")?live:new JSONObject());
  for(String key:new String[]{"old","shared","fragment"})older.put(key,new JSONObject());
  LinkedHashMap<String,JSONObject> merged=AgentChatUi.mergeOrderedHistory(newer,older);
  assertEquals(Arrays.asList("old","shared","fragment","new"),new ArrayList<>(merged.keySet()));
  assertSame(live,merged.get("shared"));
 }
 @Test public void previousClickDuringPollIsQueuedAndCodexCacheStillReopensImmediately()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.aiAgent="";first.environment="codex";first.codexEnvironment="ubuntu";
  java.io.File marker=CodexChatControl.marker(a.getFilesDir(),first);marker.getParentFile().mkdirs();marker.createNewFile();
  AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean hold=new AtomicBoolean();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger previous=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{
   boolean old=q.has("cursor");if(!old&&hold.get()){entered.countDown();release.await(3,TimeUnit.SECONDS);}if(old){assertEquals("page-1",q.getString("cursor"));previous.incrementAndGet();}
   String id=old?"old":"new";
   return result().put("connected",true).put("session","thread-fixture").put("partialHistory",true).put("knownMessages",new JSONArray().put(id)).put("older",old?JSONObject.NULL:"page-1").put("rows",new JSONArray().put(new JSONObject().put("key",id).put("message",id).put("kind","text").put("body",id+" reply")));
  });
  try{
   for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat,"new reply"));
   hold.set(true);java.lang.reflect.Method load=AgentChatUi.class.getDeclaredMethod("load",boolean.class);load.setAccessible(true);load.invoke(ui,false);assertTrue(entered.await(2,TimeUnit.SECONDS));chat.older.performClick();assertFalse(chat.older.isEnabled());assertEquals(0,previous.get());hold.set(false);release.countDown();
   for(int i=0;i<40&&!hasText(chat,"old reply");i++)drain();assertEquals(1,previous.get());assertTrue(hasText(chat,"old reply"));assertTrue(hasText(chat,"new reply"));assertEquals(android.view.View.GONE,chat.older.getVisibility());
   load.invoke(ui,false);for(int i=0;i<8;i++)drain();assertTrue(hasText(chat,"old reply"));assertEquals(android.view.View.GONE,chat.older.getVisibility());
   WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();assertFalse(ui.showing());selected.set(first);ui.sync();assertTrue(ui.showing());assertTrue(hasText(chat,"old reply"));assertTrue(hasText(chat,"new reply"));assertEquals(android.view.View.GONE,chat.older.getVisibility());
  }finally{release.countDown();ui.close();marker.delete();}
 }
 @Test public void claudePreviousClickDuringPollAndCachedHistoryUseTheSameComponents()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.aiAgent="";first.environment="ubuntu";first.claudeAgent=true;first.codexEnvironment="ubuntu-ai";
  java.io.File marker=CodexChatControl.marker(a.getFilesDir(),first);marker.getParentFile().mkdirs();marker.createNewFile();
  AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean hold=new AtomicBoolean();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger previous=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{
   boolean old=q.has("cursor");if(!old&&hold.get()){entered.countDown();release.await(3,TimeUnit.SECONDS);}if(old){assertEquals("page-1",q.getString("cursor"));previous.incrementAndGet();}
   String id=old?"old":"new";
   return result().put("connected",true).put("session","thread-fixture").put("partialHistory",true).put("knownMessages",new JSONArray().put(id)).put("older",old?JSONObject.NULL:"page-1").put("rows",new JSONArray().put(new JSONObject().put("key",id).put("message",id).put("kind","text").put("body",id+" reply")));
  });
  try{
   for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(hasText(chat,"new reply"));
   hold.set(true);java.lang.reflect.Method load=AgentChatUi.class.getDeclaredMethod("load",boolean.class);load.setAccessible(true);load.invoke(ui,false);assertTrue(entered.await(2,TimeUnit.SECONDS));chat.older.performClick();assertFalse(chat.older.isEnabled());assertEquals(0,previous.get());hold.set(false);release.countDown();
   for(int i=0;i<40&&!hasText(chat,"old reply");i++)drain();assertEquals(1,previous.get());assertTrue(hasText(chat,"old reply"));assertTrue(hasText(chat,"new reply"));assertEquals(android.view.View.GONE,chat.older.getVisibility());
   load.invoke(ui,false);for(int i=0;i<8;i++)drain();assertTrue(hasText(chat,"old reply"));assertEquals(android.view.View.GONE,chat.older.getVisibility());
   WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();assertFalse(ui.showing());selected.set(first);ui.sync();assertTrue(ui.showing());assertTrue(hasText(chat,"old reply"));assertTrue(hasText(chat,"new reply"));assertEquals(android.view.View.GONE,chat.older.getVisibility());
  }finally{release.countDown();ui.close();marker.delete();}
 }
 @Test public void partialMessagePagesSurviveFreshSnapshotsForCodexAndClaude()throws Exception{
  // This fixture has no attached window; frame timing is covered by AgentTextRevealTest.
  java.lang.reflect.Method scale=android.animation.ValueAnimator.class.getDeclaredMethod("setDurationScale",float.class);scale.setAccessible(true);scale.invoke(null,0f);
  try{for(boolean claude:new boolean[]{false,true}){
   TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.aiAgent="";first.environment=claude?"ubuntu":"codex";first.claudeAgent=claude;first.codexEnvironment="ubuntu-ai";java.io.File marker=CodexChatControl.marker(a.getFilesDir(),first);marker.getParentFile().mkdirs();marker.createNewFile();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean finalNative=new AtomicBoolean();
   AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->{boolean old=q.has("cursor");JSONArray rows=new JSONArray();if(old)rows.put(new JSONObject().put("key","early").put("message","same").put("kind","text").put("body","earlier part"));else rows.put(new JSONObject().put("key","tail").put("message","same").put("kind","text").put("body","latest part"));
    if(!old)rows.put(new JSONObject().put("key",finalNative.get()?"native":"stream").put("message",finalNative.get()?"native-id":"provisional-id").put("kind","text").put("body",finalNative.get()?"final answer":"streaming"));
    return result().put("session","fixture-thread").put("connected",true).put("partialHistory",true).put("partialMessages",new JSONArray().put("same")).put("replacedMessages",finalNative.get()?new JSONArray().put("provisional-id"):new JSONArray()).put("knownMessages",new JSONArray().put("same")).put("older",old?JSONObject.NULL:"previous").put("rows",rows);
   });
   try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);chat.older.performClick();for(int i=0;i<30&&!hasText(chat,"earlier part");i++)drain();assertTrue(hasText(chat,"earlier part"));
    java.lang.reflect.Method load=AgentChatUi.class.getDeclaredMethod("load",boolean.class);load.setAccessible(true);finalNative.set(true);load.invoke(ui,false);for(int i=0;i<10;i++)drain();Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));assertTrue(hasText(chat,"earlier part"));assertTrue(hasText(chat,"latest part"));assertFalse(hasText(chat,"streaming"));assertTrue(hasText(chat,"final answer"));
    WorkspaceStore.Session other=profile();other.aiAgent="";selected.set(other);ui.sync();selected.set(first);ui.sync();assertTrue(hasText(chat,"earlier part"));
   }finally{ui.close();marker.delete();a.finish();}
  }}finally{scale.invoke(null,1f);}
 }
 @Test public void failedOlderRequestKeepsChatAndAllowsRetry()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();AtomicInteger tries=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.has("cursor")&&tries.incrementAndGet()==1)throw new java.io.IOException("history failed");return result().put("connected",true).put("older",q.has("cursor")?JSONObject.NULL:"page").put("rows",new JSONArray().put(new JSONObject().put("key",q.has("cursor")?"old":"new").put("message",q.has("cursor")?"old":"new").put("kind","text").put("body",q.has("cursor")?"old":"new")));});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);chat.older.performClick();for(int i=0;i<30&&!chat.older.isEnabled();i++)drain();assertTrue(ui.showing());assertTrue(chat.older.isEnabled());assertTrue(hasText(chat,"new"));chat.older.performClick();for(int i=0;i<30&&!hasText(chat,"old");i++)drain();assertEquals(2,tries.get());assertTrue(hasText(chat,"old"));}finally{ui.close();}
 }
 @Test public void sharedToolbarCannotReappearInAnAlreadyVisibleChat()throws Exception{
  TermuxActivity a=activity();androidx.viewpager.widget.ViewPager pager=new androidx.viewpager.widget.ViewPager(a);pager.setId(R.id.terminal_toolbar_view_pager);((FrameLayout)a.findViewById(R.id.workspace_terminal_surface)).addView(pager);WorkspaceStore.Session p=profile();AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->result());
  try{for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());for(int i=0;i<3;i++){a.getTerminalToolbarViewPager().setVisibility(android.view.View.VISIBLE);ui.sync();assertEquals(android.view.View.GONE,a.getTerminalToolbarViewPager().getVisibility());}}
  finally{ui.close();}
 }
 @Test public void chatExtraKeyStateDoesNotTransferBetweenAgentSessions()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session first=profile(),second=profile();second.id="another-agent";java.util.concurrent.atomic.AtomicReference<WorkspaceStore.Session> selected=new java.util.concurrent.atomic.AtomicReference<>(first);AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(p,q)->result());
  try{for(int i=0;i<30&&!ui.showing();i++)drain();ui.toggleExtraKeys();assertTrue(ui.extraKeysVisible());selected.set(second);ui.sync();assertFalse(ui.extraKeysVisible());for(int i=0;i<30&&!ui.showing();i++)drain();assertFalse(ui.extraKeysVisible());selected.set(first);ui.sync();assertTrue(ui.extraKeysVisible());}
  finally{ui.close();}
 }

 @Test public void codexImageOnlyDraftUsesAttachmentIdsAndClearsOnlyOnAcknowledgement()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent="";p.environment="codex";p.codexEnvironment="ubuntu-ai";java.io.File marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();AtomicReference<JSONObject> request=new AtomicReference<>();AtomicInteger ack=new AtomicInteger();AtomicBoolean accept=new AtomicBoolean(false);
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("chat-send")){request.set(q);return new JSONObject().put("ok",accept.get()).put("accepted",accept.get());}return result().put("session","image-thread").put("connected",true).put("attachmentsSupported",true);});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();Field managerField=AgentChatUi.class.getDeclaredField("attachments");managerField.setAccessible(true);ChatAttachmentUi manager=(ChatAttachmentUi)managerField.get(ui);Field ownerField=ChatAttachmentUi.class.getDeclaredField("owner");ownerField.setAccessible(true);Field draftsField=ChatAttachmentUi.class.getDeclaredField("drafts");draftsField.setAccessible(true);
   @SuppressWarnings("unchecked") java.util.Map<String,java.util.List<JSONObject>> drafts=(java.util.Map<String,java.util.List<JSONObject>>)draftsField.get(manager);drafts.put((String)ownerField.get(manager),new java.util.ArrayList<>(java.util.Arrays.asList(new JSONObject().put("id","aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa").put("name","image.png").put("type","image"))));assertTrue(ui.hasAttachments());
   ui.send("",ack::incrementAndGet);for(int i=0;i<30&&request.get()==null;i++)drain();assertEquals("message",request.get().getString("kind"));assertEquals("",request.get().getString("text"));assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",request.get().getJSONArray("attachments").getJSONObject(0).getString("id"));for(int i=0;i<3;i++)drain();assertEquals(0,ack.get());assertTrue(ui.hasAttachments());
   accept.set(true);ui.send("",ack::incrementAndGet);for(int i=0;i<30&&ack.get()==0;i++)drain();assertEquals(1,ack.get());assertFalse(ui.hasAttachments());
  }finally{ui.close();marker.delete();}
 }

 @Test public void loadedLandscapeAttachmentViewerWrapsContentInsteadOfFixedScreenHeight()throws Exception{
  TermuxActivity a=activity();AgentChatView view=new AgentChatView(a,r->{},()->{},()->{},()->{},()->{});ChatAttachmentUi attachments=new ChatAttachmentUi(a,view);WorkspaceStore.Session p=profile();p.environment="codex";attachments.sync("preview-test",p,true);
  String id="cccccccccccccccccccccccccccccccc";java.io.File dir=new java.io.File(ChatAttachments.root(a),id);assertTrue(dir.mkdirs()||dir.isDirectory());java.io.File file=new java.io.File(dir,"original.png");android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(800,400,android.graphics.Bitmap.Config.ARGB_8888);try(java.io.OutputStream out=new java.io.FileOutputStream(file)){assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out));}
  try{attachments.open(new JSONObject().put("type","image").put("name","wide.png").put("path",ChatAttachments.GUEST+id+"/original.png"));android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();for(int i=0;i<80&&!dialog.getButton(-1).isEnabled();i++)drain();assertTrue(dialog.getButton(-1).isEnabled());assertEquals(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,dialog.getWindow().getAttributes().height);android.widget.ImageView image=previewImage(dialog.getWindow().getDecorView());assertNotNull(image);assertTrue(image.getLayoutParams().height<a.getResources().getDisplayMetrics().heightPixels/2);assertEquals(2.0,(double)image.getLayoutParams().width/image.getLayoutParams().height,.02);
  }finally{attachments.close();ChatAttachments.delete(dir);}
 }
 private android.widget.ImageView previewImage(android.view.View v){if(v instanceof android.widget.ImageView&&((android.widget.ImageView)v).getDrawable() instanceof android.graphics.drawable.BitmapDrawable)return (android.widget.ImageView)v;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.widget.ImageView found=previewImage(g.getChildAt(i));if(found!=null)return found;}}return null;}

 @Test public void apkPreviewShowsHashAndExplicitInstallWithoutStartingAnActivity()throws Exception{
  TermuxActivity a=activity();AgentChatView view=new AgentChatView(a,r->{},()->{},()->{},()->{},()->{});ChatAttachmentUi attachments=new ChatAttachmentUi(a,view);WorkspaceStore.Session p=profile();p.environment="codex";attachments.sync("apk-preview",p,true);
  String path="/tmp/test-build.apk",cacheKey="apk-test";java.io.File dir=new java.io.File(a.getCacheDir(),"chat-apk-artifacts");dir.mkdirs();java.io.File file=new java.io.File(dir,ChatAttachments.hash(ProjectFiles.environment(p)+"\0"+cacheKey+"\0"+path)+".apk");java.nio.file.Files.write(file.toPath(),"abc".getBytes(java.nio.charset.StandardCharsets.UTF_8));
  try{attachments.open(new JSONObject().put("type","apk").put("name","test-build.apk").put("path",path).put("cacheKey",cacheKey));android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();for(int i=0;i<80&&!dialog.getButton(-1).isEnabled();i++)drain();assertTrue(dialog.getButton(-1).isEnabled());assertTrue(hasText(dialog.getWindow().getDecorView(),"Install")||hasText(dialog.getWindow().getDecorView(),"Установить"));assertNull(Shadows.shadowOf(a).getNextStartedActivity());assertEquals(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,dialog.getWindow().getAttributes().height);
   assertEquals(android.view.View.GONE,dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).getVisibility());
   assertTrue(dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).isEnabled());assertTrue(dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).getText().toString().contains("Download"));
   String install=dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).getText().toString();assertTrue(install.equals("Install")||install.equals("Установить"));
   android.view.MotionEvent outside=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_OUTSIDE,-10,-10,0);try{assertTrue(dialog.onTouchEvent(outside));assertFalse(dialog.isShowing());}finally{outside.recycle();}
  }finally{attachments.close();file.delete();}
 }

 @Test public void attachmentOnlySendsAreAvailableForAllThreeOtherAgents()throws Exception{
  for(String agent:new String[]{"gemini","claude","opencode"}){
   TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent=agent.equals("opencode")?agent:"";p.geminiAgent=agent.equals("gemini");p.claudeAgent=agent.equals("claude");p.environment="ubuntu";
   AtomicReference<JSONObject> sent=new AtomicReference<>();AtomicInteger ack=new AtomicInteger();AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("chat-send")){sent.set(q);return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session","owned-"+agent).put("connected",true).put("attachmentsSupported",true);});
   try{for(int i=0;i<40&&!ui.showing();i++)drain();Field field=AgentChatUi.class.getDeclaredField("attachments");field.setAccessible(true);ChatAttachmentUi manager=(ChatAttachmentUi)field.get(ui);Field owner=ChatAttachmentUi.class.getDeclaredField("owner");owner.setAccessible(true);Field drafts=ChatAttachmentUi.class.getDeclaredField("drafts");drafts.setAccessible(true);java.util.Map<String,java.util.List<JSONObject>> map=(java.util.Map<String,java.util.List<JSONObject>>)drafts.get(manager);map.put((String)owner.get(manager),new java.util.ArrayList<>(java.util.Arrays.asList(new JSONObject().put("id","ffffffffffffffffffffffffffffffff").put("name","archive.zip").put("type","binary"))));
    ui.send("",ack::incrementAndGet);for(int i=0;i<40&&ack.get()==0;i++)drain();assertEquals(agent,1,ack.get());assertEquals("owned-"+agent,sent.get().getString("session"));assertEquals(1,sent.get().getJSONArray("attachments").length());assertFalse(ui.hasAttachments());FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertEquals(android.view.View.VISIBLE,chat.folder.getVisibility());
   }finally{ui.close();}
  }
 }
 @Test public void codexLoginButtonOpensTerminalAndSuccessfulLoginReturnsToChat()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent="";p.environment="codex";p.codexEnvironment="ubuntu-ai";java.io.File marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();AtomicBoolean signed=new AtomicBoolean(false);AtomicInteger opened=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("terminal-open")){opened.incrementAndGet();return new JSONObject().put("ok",true).put("terminalReady",true);}return result().put("session",signed.get()?"signed-thread":"").put("connected",signed.get()).put("authRequired",!signed.get());});
  try{for(int i=0;i<40&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(chat.connection.isClickable());assertTrue(chat.connection.getText().toString().contains("Codex"));chat.connection.performClick();AgentTerminalScreen dialog=screen(a);for(int i=0;i<40&&opened.get()==0;i++)drain();assertEquals(1,opened.get());assertTrue(dialog.isShowing());signed.set(true);for(int i=0;i<40&&dialog.isShowing();i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));drain();}assertFalse(dialog.isShowing());assertTrue(ui.showing());
  }finally{ui.close();marker.delete();}
 }

 private android.view.View findText(android.view.View v,String ru,String en){if(v instanceof android.widget.TextView){String text=((android.widget.TextView)v).getText().toString();if(text.equals(ru)||text.equals(en))return v;}if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.view.View hit=findText(g.getChildAt(i),ru,en);if(hit!=null)return hit;}}return null;}
 @Test public void interruptConfirmationCannotFollowTheProfileIntoANewRunOfTheSameChat()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session selected=profile();selected.aiSocketId=java.util.UUID.randomUUID().toString();AtomicInteger interrupts=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,()->selected,()->true,(p,q)->{if(q.optString("op").equals("chat-interrupt")){assertEquals("ses_same",q.optString("session"));interrupts.incrementAndGet();}return result().put("session","ses_same").put("connected",true).put("directShell",true).put("busy",true).put("stopToken","owned-request");});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());java.lang.reflect.Method interrupt=AgentChatUi.class.getDeclaredMethod("interrupt");interrupt.setAccessible(true);interrupt.invoke(ui);android.app.AlertDialog stale=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertNotNull(stale);
   selected.aiSocketId=java.util.UUID.randomUUID().toString();ui.sync();Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));for(int i=0;i<30&&!ui.showing();i++)drain();assertTrue(ui.showing());stale.getButton(-2).performClick();for(int i=0;i<8;i++)drain();assertEquals("old confirmation must not interrupt the replacement run",0,interrupts.get());
   reload(ui);interrupt.invoke(ui);org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-2).performClick();for(int i=0;i<30&&interrupts.get()==0;i++)drain();assertEquals(1,interrupts.get());
  }finally{ui.close();}
 }
 @Test public void failedPermissionReplyCanBeRetriedForEachAgentWithoutLosingThePrompt()throws Exception{
  for(String agent:new String[]{"opencode","gemini","claude","codex"}){
   TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent=agent.equals("opencode")?"opencode":"";p.geminiAgent=agent.equals("gemini");p.claudeAgent=agent.equals("claude");p.environment=agent.equals("codex")?"codex":"ubuntu";p.codexEnvironment="ubuntu-ai";
   java.io.File marker=agent.equals("codex")?CodexChatControl.marker(a.getFilesDir(),p):null;if(marker!=null){marker.getParentFile().mkdirs();marker.createNewFile();}
   AtomicInteger attempts=new AtomicInteger();AtomicBoolean pending=new AtomicBoolean(true);
   JSONObject permission=new JSONObject().put("id","per_fixture").put("nonce","owned-nonce").put("title","Read").put("body","synthetic file");
   AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("answer")){assertEquals("per_fixture",q.optString("id"));assertEquals("proceed_once",q.optString("outcome"));if(attempts.incrementAndGet()==1)throw new java.io.IOException("synthetic dropped reply");pending.set(false);return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session","native-"+agent).put("connected",true).put("permission",pending.get()?permission:JSONObject.NULL);});
   try{for(int i=0;i<40&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);
    android.view.View yes=findText(chat.requests,"Да, разово","Yes, once"),no=findText(chat.requests,"Нет","No");assertNotNull(agent,yes);yes.performClick();for(int i=0;i<40&&attempts.get()==0;i++)drain();for(int i=0;i<4;i++)drain();
    assertEquals(agent,1,attempts.get());assertTrue(agent+": approval must be retryable after transport failure",yes.isEnabled());assertTrue(agent,no.isEnabled());assertTrue(pending.get());
    yes.performClick();for(int i=0;i<40&&pending.get();i++)drain();assertEquals(agent,2,attempts.get());assertFalse(agent,pending.get());
   }finally{ui.close();if(marker!=null)marker.delete();}
  }
 }

 @Test public void openCodeFormReplyUsesResolvedConversationAndKeepsAnswerOnFailure()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();AtomicInteger attempts=new AtomicInteger();AtomicBoolean pending=new AtomicBoolean(true);
  JSONObject form=new JSONObject().put("id","frm_fixture").put("nonce","form-nonce").put("title","Choose fixture option").put("fields",new JSONArray().put(new JSONObject().put("key","approve").put("type","boolean").put("default",true)));
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("chat-form")){assertEquals("ses_resolved",q.optString("session"));assertEquals("form-nonce",q.optString("nonce"));assertTrue(q.getJSONObject("answer").getBoolean("approve"));if(attempts.incrementAndGet()==1)return new JSONObject().put("ok",false);pending.set(false);return new JSONObject().put("ok",true).put("accepted",true);}return result().put("session","ses_resolved").put("connected",true).put("forms",pending.get()?new JSONArray().put(form):new JSONArray());});
  try{for(int i=0;i<40&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);android.view.View button=findText(chat.requests,"Choose fixture option ▾","Choose fixture option ▾");assertNotNull(button);button.performClick();android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(dialog.isShowing());dialog.getButton(-1).performClick();for(int i=0;i<40&&attempts.get()==0;i++)drain();for(int i=0;i<4;i++)drain();assertEquals(1,attempts.get());assertTrue(dialog.isShowing());dialog.getButton(-1).performClick();for(int i=0;i<40&&dialog.isShowing();i++)drain();assertEquals(2,attempts.get());assertFalse(dialog.isShowing());assertFalse(pending.get());}finally{ui.close();}
 }

 private void reload(AgentChatUi ui)throws Exception{java.lang.reflect.Method m=AgentChatUi.class.getDeclaredMethod("load",boolean.class);m.setAccessible(true);m.invoke(ui,false);for(int i=0;i<8;i++)drain();}
 @Test public void fourAgentsKeepTerminalAttentionAfterMinimizeAndReopen()throws Exception{
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent=agent.equals("opencode")?agent:"";p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");p.codexEnvironment="ubuntu-ai";
   java.io.File marker=null;if(agent.equals("codex")){marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();}
   AtomicBoolean needs=new AtomicBoolean(true);AtomicInteger interrupts=new AtomicInteger();
   AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("chat-interrupt"))interrupts.incrementAndGet();return result().put("session","attention-"+agent).put("connected",true).put("busy",false).put("needsTerminal",needs.get());});
   try{for(int n=0;n<40&&!ui.requiresTerminal();n++)drain();assertTrue(agent,ui.requiresTerminal());assertEquals(AgentIndicatorState.State.WAITING,ui.indicatorState());Field border=AgentChatUi.class.getDeclaredField("terminalAttentionBorder");border.setAccessible(true);
    ui.terminal();AgentTerminalScreen first=screen(a);WorkspaceTransferBorder old=(WorkspaceTransferBorder)border.get(ui);assertTrue(old.active());first.dismiss();drain();assertFalse(old.active());assertTrue(ui.requiresTerminal());
    ui.terminal();AgentTerminalScreen second=screen(a);assertTrue(((WorkspaceTransferBorder)border.get(ui)).active());needs.set(false);reload(ui);assertFalse(((WorkspaceTransferBorder)border.get(ui)).active());second.dismiss();drain();assertEquals(0,interrupts.get());
   }finally{ui.close();if(marker!=null)marker.delete();}
  }
 }

 @Test public void stopVisibilityFollowsCancellableRequestNotConnectionForAllAgents()throws Exception{
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent=agent.equals("opencode")?agent:"";p.environment=agent.equals("codex")?"codex":"ubuntu";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(p);java.io.File marker=null;if(agent.equals("codex")){marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();}
   AtomicInteger phase=new AtomicInteger();AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(profile,q)->{int n=phase.get();assertEquals("chat-snapshot",q.optString("op"));return result().put("session",p.id).put("connected",true).put("busy",n>=1&&n<=4).put("stopToken",n>=2&&n<=4?"request":"").put("needsTerminal",n==3).put("modelConnection",n==4?new JSONObject().put("state","retrying").put("turn","request"):JSONObject.NULL).put("error",n==6?"final failure":"");});
   try{for(int n=0;n<30&&!ui.showing();n++)drain();assertFalse(agent,ui.canShowStop());for(int n=1;n<=6;n++){phase.set(n);reload(ui);assertEquals(agent+" phase "+n,n>=2&&n<=4,ui.canShowStop());}phase.set(2);reload(ui);assertTrue(ui.canShowStop());selected.set(new WorkspaceStore.Session());assertFalse(ui.canShowStop());ui.sync();assertFalse(ui.canShowStop());}finally{ui.close();if(marker!=null)marker.delete();}
  }
 }
 @Test public void stopConfirmationIsScopedCancelableAndNeverTargetsTheNextRequest()throws Exception{
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   TermuxActivity a=activity();WorkspaceLanguage.select(a,"en");WorkspaceLanguage.apply(a);WorkspaceStore.Session p=profile();p.aiAgent=agent.equals("opencode")?agent:"";p.environment=agent.equals("codex")?"codex":"ubuntu";p.codexEnvironment="ubuntu-ai";p.claudeAgent=agent.equals("claude");p.geminiAgent=agent.equals("gemini");AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(p);java.io.File marker=null;if(agent.equals("codex")){marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();}
   AtomicBoolean busy=new AtomicBoolean(true);AtomicReference<String> token=new AtomicReference<>("request-A");AtomicInteger stops=new AtomicInteger();
   AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(profile,q)->{if(q.optString("op").equals("chat-interrupt")){assertEquals(p.id,profile.id);assertEquals("session-"+agent,q.optString("session"));if(!token.get().equals(q.optString("stopToken")))return new JSONObject().put("ok",false).put("error","STALE_REQUEST");stops.incrementAndGet();busy.set(false);return new JSONObject().put("ok",true);}return result().put("session","session-"+agent).put("connected",true).put("busy",busy.get()).put("stopToken",busy.get()?token.get():"");});
   try{for(int n=0;n<40&&!ui.canInterrupt();n++)drain();assertTrue(agent,ui.canInterrupt());
    ui.stopCurrent();android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(dialog.isShowing());assertEquals("Yes",dialog.getButton(-2).getText().toString());assertEquals("No",dialog.getButton(-1).getText().toString());ui.stopCurrent();assertSame(dialog,org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());assertEquals(0,stops.get());dialog.getButton(-1).performClick();drain();assertEquals(0,stops.get());
    ui.stopCurrent();dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();dialog.cancel();drain();assertEquals(0,stops.get());
    ui.stopCurrent();dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();busy.set(false);reload(ui);assertFalse(dialog.isShowing());dialog.getButton(-2).performClick();drain();assertEquals(0,stops.get());
    busy.set(true);token.set("request-B");reload(ui);ui.stopCurrent();dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();token.set("request-C");dialog.getButton(-2).performClick();for(int n=0;n<8;n++)drain();assertEquals("stale backend token",0,stops.get());
    reload(ui);ui.stopCurrent();dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();selected.set(new WorkspaceStore.Session());ui.sync();dialog.getButton(-2).performClick();drain();assertEquals(0,stops.get());
    selected.set(p);ui.sync();reload(ui);for(int n=0;n<40&&!ui.canInterrupt();n++)drain();ui.stopCurrent();dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();dialog.getButton(-2).performClick();for(int n=0;n<40&&stops.get()==0;n++)drain();assertEquals(agent,1,stops.get());reload(ui);assertFalse(ui.canShowStop());assertFalse(ui.canInterrupt());ui.stopCurrent();assertEquals(1,stops.get());
   }finally{ui.close();if(marker!=null)marker.delete();}
  }
 }

 @Test public void theSameOpenActionDialogStreamsAndFinishesForAllFourProviders()throws Exception{
  for(String provider:new String[]{"codex","claude","gemini","opencode"}){
   TermuxActivity a=activity();WorkspaceLanguage.select(a,"en");WorkspaceStore.Session p=profile();p.aiAgent="";p.codexSocketId="live_dialog_run";
   if(provider.equals("codex")){p.environment="codex";java.io.File marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();java.nio.file.Files.write(marker.toPath(),new byte[]{1});}
   else if(provider.equals("claude"))p.claudeAgent=true;else if(provider.equals("gemini"))p.geminiAgent=true;else p.aiAgent="opencode";
   AtomicInteger phase=new AtomicInteger();AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(selected,q)->{String body="/bin/bash -lc test\n"+(phase.get()==0?"first output":"first output\nfinished output");JSONObject row=new JSONObject().put("key","action").put("message","m").put("part","command").put("kind","tool").put("toolType","Bash").put("title","Shell").put("actionType","shell").put("command","/bin/bash -lc test").put("body",body).put("bodyLength",body.length()).put("status",phase.get()==0?"inProgress":"completed");return result().put("session","active_session").put("connected",true).put("busy",phase.get()==0).put("rows",new JSONArray().put(row));});
   try{ui.sync();for(int i=0;i<35&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);AgentCompactActionView card=awaitTimelineAction(chat,AgentCompactActionView.class);assertTrue(card.item.performClick());android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(dialog.isShowing());assertTrue(hasText(dialog.getWindow().getDecorView(),"Running…\nExit code not supplied."));assertTrue(hasText(dialog.getWindow().getDecorView(),"/bin/bash -lc test\nfirst output"));
    phase.set(1);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));for(int i=0;i<35&&!hasText(dialog.getWindow().getDecorView(),"Completed\nExit code not supplied.");i++)drain();assertTrue(provider,dialog.isShowing());assertTrue(provider,hasText(dialog.getWindow().getDecorView(),"Completed\nExit code not supplied."));assertTrue(provider,hasText(dialog.getWindow().getDecorView(),"/bin/bash -lc test\nfirst output\nfinished output"));
   }finally{ui.close();}
  }
 }

 @Test public void openLongRunningOutputRefreshesItsTailAndDismissalStopsDetailReads()throws Exception{
  TermuxActivity a=activity();WorkspaceLanguage.select(a,"en");WorkspaceStore.Session p=profile();AtomicInteger phase=new AtomicInteger(),detailReads=new AtomicInteger();AtomicInteger offset=new AtomicInteger(-1);
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(selected,q)->{String full="x".repeat(40000)+"\nlatest-"+phase.get()+"!".repeat(phase.get());if(q.optString("op").equals("chat-detail")){detailReads.incrementAndGet();offset.set(q.optInt("offset"));int start=q.optInt("offset"),end=Math.min(full.length(),start+24000);return new JSONObject().put("ok",true).put("body",full.substring(start,end)).put("next",end<full.length()?end:JSONObject.NULL);}JSONObject row=new JSONObject().put("key","long-action").put("message","m").put("part","command").put("kind","tool").put("toolType","Bash").put("actionType","shell").put("command","long build").put("body",full.substring(0,12000)).put("bodyLength",full.length()).put("more",true).put("status","inProgress");return result().put("session",p.aiThread).put("connected",true).put("busy",true).put("rows",new JSONArray().put(row));});
  try{ui.sync();for(int i=0;i<40&&!ui.showing();i++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);AgentCompactActionView card=awaitTimelineAction(chat,AgentCompactActionView.class);assertTrue(card.item.performClick());android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();for(int i=0;i<35&&detailReads.get()==0;i++)drain();assertTrue(offset.get()>0);phase.set(1);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));for(int i=0;i<35&&detailReads.get()<2;i++)drain();assertTrue(detailReads.get()>=2);android.view.View full=findText(dialog.getWindow().getDecorView(),"Полный вывод","Full output");assertNotNull(full);full.performClick();int readBefore=detailReads.get();for(int i=0;i<35&&detailReads.get()==readBefore;i++)drain();for(int i=0;i<4;i++)drain();android.view.View more=findText(dialog.getWindow().getDecorView(),"Далее","More");assertNotNull(more);int pageBefore=detailReads.get();more.performClick();for(int i=0;i<35&&detailReads.get()==pageBefore;i++)drain();for(int i=0;i<4;i++)drain();int afterFull=detailReads.get();phase.set(2);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));for(int i=0;i<35&&detailReads.get()==afterFull;i++)drain();assertTrue("Live detail must resume after the full page",detailReads.get()>afterFull);dialog.dismiss();int before=detailReads.get();phase.set(2);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));for(int i=0;i<5;i++)drain();assertEquals(before,detailReads.get());
  }finally{ui.close();}
 }
 private android.app.AlertDialog currentActionDialog() {
  android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
  assertNotNull(dialog);
  assertTrue(dialog.isShowing());
  assertEquals(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, dialog.getWindow().getAttributes().height);
  return dialog;
 }
 private void dismissActionDialogOutside(android.app.AlertDialog dialog) {
  android.view.MotionEvent outside = android.view.MotionEvent.obtain(
    0, 0, android.view.MotionEvent.ACTION_OUTSIDE, -20, -20, 0);
  try {
   assertTrue(dialog.onTouchEvent(outside));
   assertFalse(dialog.isShowing());
  } finally {
   outside.recycle();
  }
 }
 private void assertActionDetailControls(android.app.AlertDialog dialog) {
  assertEquals(android.view.Gravity.CENTER, dialog.getWindow().getAttributes().gravity);
  assertEquals(android.view.View.VISIBLE, dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).getVisibility());
  assertEquals(android.view.View.VISIBLE, dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).getVisibility());
  assertNotNull(findText(dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL), "Копировать", "Copy"));
  assertNotNull(findText(dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE), "Закрыть", "Close"));
 }
 private JSONObject imageActionRow(WorkspaceStore.Session profile) throws JSONException {
  return new JSONObject().put("key","image-action").put("message","image-action").put("part","image")
    .put("kind","tool").put("toolType","imageView").put("status","completed").put("body","image event")
    .put("actionPreview",new JSONObject().put("kind","image").put("image",
      new JSONObject().put("type","image").put("path",ChatAttachments.prefix(profile)+"no-such-preview.png")
        .put("name","preview.png")));
 }
 @Test public void imageActionExpandsAndOpensViewerThatClosesOutside()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();JSONObject row=imageActionRow(p);
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(selected,q)->result().put("session",p.aiThread)
    .put("connected",true).put("rows",new JSONArray().put(row)));
  try {
   ui.sync();
   AgentChatView chat=org.robolectric.util.ReflectionHelpers.getField(ui,"view");
   AgentImageActionView image=awaitTimelineAction(chat,AgentImageActionView.class);
   assertEquals(android.view.View.GONE, image.image.getVisibility());
   assertTrue(image.heading.performClick());
   assertEquals(android.view.View.VISIBLE, image.image.getVisibility());
   assertTrue(image.image.performClick());
   android.app.AlertDialog dialog=currentActionDialog();
   assertTrue(hasText(dialog.getWindow().getDecorView(),"preview.png"));
   android.widget.Button back=dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE);
   assertTrue(back==null||back.getVisibility()!=android.view.View.VISIBLE);
   dismissActionDialogOutside(dialog);
   assertTrue(image.heading.performClick());
   assertEquals(android.view.View.GONE,image.image.getVisibility());
  }finally{ui.close();}
 }
 @Test public void fileChangeDialogShowsExpandableDiffAndClosesOutside()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();JSONObject row=new JSONObject().put("key","file-action").put("message","m").put("part","files").put("kind","tool").put("toolType","fileChange").put("status","completed").put("body","[]").put("actionPreview",new JSONObject().put("kind","files").put("count",1).put("files",new JSONArray().put(new JSONObject().put("path","main.py").put("operation","modified").put("diff","-old\n+new\n"))));
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(selected,q)->result().put("session",p.aiThread).put("connected",true).put("rows",new JSONArray().put(row)));
  try {
   ui.sync();
   AgentChatView chat=org.robolectric.util.ReflectionHelpers.getField(ui,"view");
   AgentCompactActionView card=awaitTimelineAction(chat,AgentCompactActionView.class);
   assertTrue(card.item.performClick());
   android.app.AlertDialog dialog=currentActionDialog();
   assertActionDetailControls(dialog);
   android.view.View decor=dialog.getWindow().getDecorView();
   android.view.View file=decor.findViewWithTag("action-file:main.py");
   assertNotNull(file);
   android.view.View diff=findText(decor,"-old\n+new\n");
   assertNotNull(diff);
   assertEquals(android.view.View.GONE,diff.getVisibility());
   assertTrue(file.performClick());
   assertEquals(android.view.View.VISIBLE,diff.getVisibility());
   dismissActionDialogOutside(dialog);
  }finally{ui.close();}
 }
 @Test public void codexContextCompactionOpensRecordedTextWithoutFetchingDetails()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.environment="codex";p.aiAgent="";p.codexSocketId="compact_context_run";
  java.io.File marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();java.nio.file.Files.write(marker.toPath(),new byte[]{1});
  String message="Контекст чата сокращён штатным Codex.";JSONObject row=new JSONObject().put("key","context-action").put("message","m").put("part","context").put("kind","tool").put("toolType","contextCompaction").put("title","Codex").put("status","completed").put("body",message);
  AtomicInteger detailReads=new AtomicInteger();AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(selected,q)->{if(q.optString("op").equals("chat-detail"))detailReads.incrementAndGet();return result().put("session","compact_session").put("connected",true).put("rows",new JSONArray().put(row));});
  try {
   ui.sync();
   AgentChatView chat=org.robolectric.util.ReflectionHelpers.getField(ui,"view");
   AgentStandaloneActionView card=awaitTimelineAction(chat,AgentStandaloneActionView.class);
   assertTrue(card.performClick());
   android.app.AlertDialog dialog=currentActionDialog();
   assertActionDetailControls(dialog);
   android.widget.TextView output=dialog.getWindow().getDecorView().findViewWithTag("agent-action-output");
   assertNotNull(output);
   assertEquals(android.view.View.VISIBLE,output.getVisibility());
   assertEquals(message,output.getText().toString());
   drain();
   assertEquals(0,detailReads.get());
   dismissActionDialogOutside(dialog);
  }finally{ui.close();marker.delete();}
 }
 @Test public void capturedSubagentDetailsRefreshAndPageOnlyTheirParentRow()throws Exception{
  for(String provider:new String[]{"claude","antigravity"}){
   TermuxActivity a=activity();
   WorkspaceStore.Session p=profile();p.aiAgent="";p.environment="ubuntu";
   p.claudeAgent=provider.equals("claude");p.geminiAgent=!p.claudeAgent;
   if(p.geminiAgent)p.geminiAuth=GeminiCli.ANTIGRAVITY;
   String session="parent-"+provider;
   JSONObject event=new JSONObject().put("key","launch").put("message","parent-message")
     .put("part","tool:confirmed-parent-call").put("kind","tool").put("toolType","collabAgentToolCall")
     .put("toolName","spawnAgent").put("status","inProgress");
   JSONObject data=new JSONObject().put("sourceHistoryAvailable",false).put("prompt","Initial recorded task");
   AtomicReference<JSONObject> live=new AtomicReference<>(new JSONObject(event.toString()).put("body",data.toString()));
   List<JSONObject> requests=new CopyOnWriteArrayList<>();
   AtomicBoolean failNext=new AtomicBoolean(true),holdPage=new AtomicBoolean();
   CountDownLatch pageEntered=new CountDownLatch(1),releasePage=new CountDownLatch(1);
   String recorded=data.put("prompt","Paged captured task").toString();
   AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(selected,q)->{
    if(q.optString("op").equals("chat-detail")){
     requests.add(q);
     if(failNext.getAndSet(false))return new JSONObject().put("ok",false);
     if(holdPage.get()){pageEntered.countDown();releasePage.await(3,TimeUnit.SECONDS);}
     int offset=q.getInt("offset"),end=Math.min(recorded.length(),offset+35);
     return new JSONObject().put("ok",true).put("body",recorded.substring(offset,end))
       .put("next",end==recorded.length()?JSONObject.NULL:end);
    }
    return result().put("session",session).put("connected",true).put("rows",new JSONArray().put(live.get()));
   });
   try{
    ui.sync();
    AgentChatView chat=org.robolectric.util.ReflectionHelpers.getField(ui,"view");
    assertTrue(awaitTimelineAction(chat,AgentStandaloneActionView.class).performClick());
    android.app.AlertDialog dialog=currentActionDialog();
    android.widget.TextView output=dialog.getWindow().getDecorView().findViewWithTag("agent-action-output");
    assertTrue(provider,output.getText().toString().contains("Initial recorded task"));
    assertTrue(provider,requests.isEmpty());
    live.set(new JSONObject(event.toString()).put("body",recorded.substring(0,20))
      .put("bodyLength",recorded.length()).put("more",true));
    reload(ui);
    android.view.View retry=findText(dialog.getWindow().getDecorView(),"Повторить загрузку","Retry loading");
    for(int i=0;i<35&&retry==null;i++){
     drain();
     retry=findText(dialog.getWindow().getDecorView(),"Повторить загрузку","Retry loading");
    }
    assertNotNull(provider,retry);
    reload(ui);
    assertEquals(1,requests.size());
    assertTrue(retry.performClick());
    for(int i=0;i<35&&!output.getText().toString().contains("Paged captured task");i++)drain();
    assertTrue(provider,output.getText().toString().contains("Paged captured task"));
    assertTrue(provider,requests.size()>1);
    for(JSONObject request:requests){
     assertEquals(session,request.getString("session"));
     assertEquals("parent-message",request.getString("message"));
     assertEquals("tool:confirmed-parent-call",request.getString("part"));
     assertFalse(request.has("subagent"));
    }
    int reads=requests.size();
    live.set(new JSONObject(event.toString()).put("status","completed")
      .put("body",data.put("prompt","Final recorded task").toString()));
    reload(ui);
    assertTrue(provider,output.getText().toString().contains("Final recorded task"));
    assertFalse(output.getText().toString().contains("Paged captured task"));
    assertEquals(reads,requests.size());
    assertSame(dialog,currentActionDialog());
    holdPage.set(true);
    live.set(new JSONObject(event.toString()).put("body",recorded.substring(0,18))
      .put("bodyLength",recorded.length()).put("more",true));
    reload(ui);
    assertTrue(pageEntered.await(2,TimeUnit.SECONDS));
    dialog.dismiss();
    drain();
    releasePage.countDown();
    reload(ui);
    assertEquals("Dismissing an open dialog stops subsequent detail pages",reads+1,requests.size());
   }finally{releasePage.countDown();ui.close();}
  }
 }


 @Test public void successEnvelopeWithoutAdmissionNeverClearsComposer()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();AtomicInteger ack=new AtomicInteger(),sends=new AtomicInteger();
  AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("chat-send")){sends.incrementAndGet();return new JSONObject().put("ok",true);}return result().put("connected",true);});
  try{for(int i=0;i<30&&!ui.showing();i++)drain();ui.send("must stay",ack::incrementAndGet);for(int i=0;i<10;i++)drain();assertEquals(1,sends.get());assertEquals(0,ack.get());}finally{ui.close();}
 }

 @Test public void refusalAndUnconfirmedDeliveryKeepAttachmentsForEveryAgent()throws Exception{
  for(String agent:new String[]{"codex","gemini","claude","opencode"})for(String delivery:new String[]{"rejected","unconfirmed"}){
   TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent=agent.equals("opencode")?agent:"";p.geminiAgent=agent.equals("gemini");p.claudeAgent=agent.equals("claude");p.environment=agent.equals("codex")?"codex":"ubuntu";p.codexEnvironment="ubuntu-ai";
   java.io.File marker=null;if(agent.equals("codex")){marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();}
   AtomicInteger ack=new AtomicInteger(),sends=new AtomicInteger();AgentChatUi ui=new AgentChatUi(a,()->p,()->true,(profile,q)->{if(q.optString("op").equals("chat-send")){sends.incrementAndGet();return new JSONObject().put("ok",false).put("delivery",delivery);}return result().put("session","owned-refusal-"+agent).put("connected",true).put("attachmentsSupported",true);});
   try{for(int n=0;n<40&&!ui.showing();n++)drain();assertTrue(agent,ui.showing());Field field=AgentChatUi.class.getDeclaredField("attachments");field.setAccessible(true);ChatAttachmentUi manager=(ChatAttachmentUi)field.get(ui);Field owner=ChatAttachmentUi.class.getDeclaredField("owner");owner.setAccessible(true);Field drafts=ChatAttachmentUi.class.getDeclaredField("drafts");drafts.setAccessible(true);java.util.Map<String,java.util.List<JSONObject>> map=(java.util.Map<String,java.util.List<JSONObject>>)drafts.get(manager);map.put((String)owner.get(manager),new java.util.ArrayList<>(java.util.Arrays.asList(new JSONObject().put("id","eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee").put("type","binary").put("name","kept.zip"))));
    ui.send("kept text",ack::incrementAndGet);for(int n=0;n<8;n++)drain();assertEquals(agent,1,sends.get());assertEquals(agent,0,ack.get());assertTrue(agent,ui.hasAttachments());
    FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);assertTrue(chat.connection.getText().length()>0);
   }finally{ui.close();if(marker!=null)marker.delete();}
  }
 }

 @Test public void codexQuestionUsesItsReplyChannelWhileSendIsStillPendingAndKeepsDraftOnFailure()throws Exception{
  TermuxActivity a=activity();WorkspaceStore.Session p=profile();p.aiAgent="";p.environment="codex";p.codexEnvironment="ubuntu-ai";java.io.File marker=CodexChatControl.marker(a.getFilesDir(),p);marker.getParentFile().mkdirs();marker.createNewFile();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(p);
  AtomicInteger replies=new AtomicInteger();AtomicBoolean pending=new AtomicBoolean(true);CountDownLatch sending=new CountDownLatch(1),release=new CountDownLatch(1),replyEntered=new CountDownLatch(1),replyRelease=new CountDownLatch(1);
  JSONObject form=new JSONObject().put("id","question-owned").put("nonce","native-nonce").put("title","Question").put("fields",new JSONArray().put(new JSONObject().put("key","choice").put("title","Choose carefully").put("type","string").put("custom",true).put("options",new JSONArray().put(new JSONObject().put("label","First").put("value","A")).put(new JSONObject().put("label","Second").put("value","B")))));
  AgentChatUi ui=new AgentChatUi(a,selected::get,()->true,(profile,q)->{
   if(q.optString("op").equals("chat-send")){sending.countDown();release.await(4,TimeUnit.SECONDS);return new JSONObject().put("ok",true).put("accepted",true);}
   if(q.optString("op").equals("chat-form")){assertEquals("owned-session",q.optString("session"));assertEquals("question-owned",q.optString("id"));assertEquals("native-nonce",q.optString("nonce"));assertEquals("custom exact answer",q.getJSONObject("answer").getString("choice"));if(replies.incrementAndGet()==1){replyEntered.countDown();replyRelease.await(4,TimeUnit.SECONDS);return new JSONObject().put("ok",false).put("error","FORM_UNCONFIRMED");}pending.set(false);return new JSONObject().put("ok",true).put("accepted",true);}
   return result().put("session","owned-session").put("connected",true).put("busy",true).put("forms",pending.get()?new JSONArray().put(form):new JSONArray());
  });
  try{for(int n=0;n<40&&!ui.showing();n++)drain();FrameLayout host=a.findViewById(R.id.workspace_terminal_surface);AgentChatView chat=(AgentChatView)host.getChildAt(host.getChildCount()-1);android.view.View card=chat.requests.findViewWithTag("codex-question-question-owned");assertNotNull(card);android.widget.RadioButton option=card.findViewWithTag("question-option-choice-0");assertFalse(option.isChecked());card.findViewWithTag("question-send").performClick();drain();assertEquals(0,replies.get());
   ((android.widget.RadioButton)card.findViewWithTag("question-option-choice-1")).performClick();android.widget.EditText custom=card.findViewWithTag("question-custom-choice");custom.setText("custom exact answer");assertFalse(option.isChecked());
   selected.set(new WorkspaceStore.Session());ui.sync();selected.set(p);ui.sync();reload(ui);for(int n=0;n<20;n++)drain();card=chat.requests.findViewWithTag("codex-question-question-owned");assertEquals("custom exact answer",((android.widget.EditText)card.findViewWithTag("question-custom-choice")).getText().toString());
   ui.send("held request",()->{});assertTrue(sending.await(2,TimeUnit.SECONDS));card.findViewWithTag("question-send").performClick();for(int n=0;n<30&&replies.get()==0;n++)drain();assertEquals("question reply must not wait for send executor",1,replies.get());assertTrue(replyEntered.await(1,TimeUnit.SECONDS));selected.set(new WorkspaceStore.Session());ui.sync();selected.set(p);ui.sync();replyRelease.countDown();for(int n=0;n<8;n++)drain();reload(ui);card=chat.requests.findViewWithTag("codex-question-question-owned");assertNotNull(card);assertEquals("custom exact answer",((android.widget.EditText)card.findViewWithTag("question-custom-choice")).getText().toString());assertTrue(card.findViewWithTag("question-send").isEnabled());
   card.findViewWithTag("question-send").performClick();for(int n=0;n<30&&replies.get()<2;n++)drain();assertEquals(2,replies.get());reload(ui);card.findViewWithTag("question-send").performClick();drain();assertEquals("late button cannot answer a different question",2,replies.get());
  }finally{replyRelease.countDown();release.countDown();ui.close();marker.delete();}
 }

 private <T extends android.view.View> T awaitTimelineAction(AgentChatView chat, Class<T> type)throws Exception {
  for(int attempt=0;attempt<40;attempt++){
   for(int i=0;i<chat.timeline.getChildCount();i++){
    android.view.View row=chat.timeline.getChildAt(i);
    if(type.isInstance(row))return type.cast(row);
   }
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(250));
   drain();
  }
  fail("Scheduled snapshot did not render "+type.getSimpleName());
  return null;
 }
 private void layoutTimeline(AgentChatView chat){for(int i=0;i<3;i++){android.view.View host=(android.view.View)chat.getParent();host.measure(android.view.View.MeasureSpec.makeMeasureSpec(400,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(500,android.view.View.MeasureSpec.EXACTLY));host.layout(0,0,400,500);chat.scroll.getViewTreeObserver().dispatchOnPreDraw();Shadows.shadowOf(Looper.getMainLooper()).idle();}}
 private void readTimelineAt(AgentChatView chat,int y){long t=android.os.SystemClock.uptimeMillis();for(int action:new int[]{android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_CANCEL}){android.view.MotionEvent e=android.view.MotionEvent.obtain(t,t,action,10,10,0);chat.scroll.dispatchTouchEvent(e);e.recycle();if(action==android.view.MotionEvent.ACTION_DOWN)chat.scroll.scrollTo(0,y);}}
 @Test public void imageExpansionAndReadingPositionFollowEachChatThroughSwitchPagingAndReopen()throws Exception{
  for(String agent:new String[]{"codex","claude","gemini","opencode"}){
   TermuxActivity a=activity();WorkspaceStore.Session first=profile();first.environment=agent.equals("codex")?"codex":"ubuntu";first.codexEnvironment="ubuntu-ai";first.aiAgent=agent.equals("opencode")?agent:"";first.claudeAgent=agent.equals("claude");first.geminiAgent=agent.equals("gemini");WorkspaceStore.Session second=first.copy();second.id="separate-"+agent;
   java.io.File marker=CodexChatControl.marker(a.getFilesDir(),first),peer=CodexChatControl.marker(a.getFilesDir(),second);marker.getParentFile().mkdirs();marker.createNewFile();peer.getParentFile().mkdirs();peer.createNewFile();AtomicReference<WorkspaceStore.Session> selected=new AtomicReference<>(first);AtomicBoolean visible=new AtomicBoolean(true);AtomicInteger modelOps=new AtomicInteger(),previous=new AtomicInteger();
   AgentChatUi ui=new AgentChatUi(a,selected::get,visible::get,(p,q)->{
    if(q.optString("op").equals("chat-send")||q.optString("op").contains("compact")){modelOps.incrementAndGet();throw new AssertionError("Timeline must not invoke the model");}
    boolean old=q.has("cursor");if(old)previous.incrementAndGet();JSONArray rows=new JSONArray();if(old)rows.put(new JSONObject().put("key","earlier").put("message","earlier").put("kind","text").put("body","older native message"));else{
     for(int n=0;n<25;n++)rows.put(new JSONObject().put("key","m"+n).put("message","m"+n).put("kind","text").put("body","Synthetic history "+n+"\nsecond line\nthird line"));
     rows.put(new JSONObject().put("key","read").put("message","read").put("kind","tool").put("toolName","Read").put("toolPath","/synthetic/Native.java").put("status","completed").put("body","native event"));rows.put(new JSONObject().put("key","cmd").put("message","cmd").put("kind","tool").put("actionType","shell").put("command","synthetic command").put("status","running").put("body","native output"));rows.put(imageActionRow(p));}
    return result().put("connected",true).put("session",p.id).put("rows",rows).put("partialHistory",true).put("older",old?JSONObject.NULL:"previous");
   });
   try{
    ui.sync();
    AgentChatView chat=org.robolectric.util.ReflectionHelpers.getField(ui,"view");
    AgentImageActionView image=awaitTimelineAction(chat,AgentImageActionView.class);
    int imageIndex=chat.timeline.indexOfChild(image);
    assertTrue(chat.timeline.getChildAt(imageIndex-2) instanceof AgentCompactActionView);
    assertTrue(chat.timeline.getChildAt(imageIndex-1) instanceof AgentCompactActionView);
    assertEquals(android.view.View.GONE,image.image.getVisibility());
    assertTrue(image.heading.performClick());
    layoutTimeline(chat);
    readTimelineAt(chat,200);
    AgentChatView.Position firstPosition=chat.position();
    assertFalse(agent,firstPosition.bottom);
    assertNotNull(firstPosition.anchor);

    selected.set(second);
    ui.sync();
    assertEquals("The other chat starts collapsed",android.view.View.GONE,awaitTimelineAction(chat,AgentImageActionView.class).image.getVisibility());
    layoutTimeline(chat);
    readTimelineAt(chat,400);
    AgentChatView.Position secondPosition=chat.position();
    assertFalse(secondPosition.bottom);
    assertNotNull(secondPosition.anchor);
    assertNotEquals(firstPosition.y,secondPosition.y);

    selected.set(first);
    ui.sync();
    image=awaitTimelineAction(chat,AgentImageActionView.class);
    layoutTimeline(chat);
    assertEquals(agent,android.view.View.VISIBLE,image.image.getVisibility());
    assertEquals(firstPosition.anchor,chat.position().anchor);
    assertEquals(firstPosition.offset,chat.position().offset);

    chat.older.performClick();
    for(int i=0;i<60&&!hasText(chat,"older native message");i++)drain();
    assertEquals(1,previous.get());
    assertTrue(hasText(chat,"older native message"));
    layoutTimeline(chat);
    assertEquals(firstPosition.anchor,chat.position().anchor);
    assertEquals(firstPosition.offset,chat.position().offset);
    image=awaitTimelineAction(chat,AgentImageActionView.class);
    assertEquals(android.view.View.VISIBLE,image.image.getVisibility());
    assertTrue(image.heading.performClick());
    visible.set(false);
    ui.sync();
    visible.set(true);
    ui.sync();
    assertEquals(android.view.View.GONE,awaitTimelineAction(chat,AgentImageActionView.class).image.getVisibility());

    selected.set(second);
    ui.sync();
    image=awaitTimelineAction(chat,AgentImageActionView.class);
    layoutTimeline(chat);
    assertEquals(secondPosition.anchor,chat.position().anchor);
    assertEquals(secondPosition.offset,chat.position().offset);
    assertEquals(android.view.View.GONE,image.image.getVisibility());
    assertEquals(0,modelOps.get());
   }finally{ui.close();marker.delete();peer.delete();}
  }
 }

}

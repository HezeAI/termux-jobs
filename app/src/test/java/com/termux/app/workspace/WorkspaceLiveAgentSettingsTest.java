package com.termux.app.workspace;

import android.app.Application;
import com.termux.terminal.TerminalSession;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,application=Application.class)
public class WorkspaceLiveAgentSettingsTest {
 @Test public void liveBoundAgentCanKeepItsTypeButCannotBecomeAnotherProvider(){
  WorkspaceStore.Session p=new WorkspaceStore.Session();p.environment="codex";
  TerminalSession t=new TerminalSession("inert","inert",new String[0],new String[0],null,null);t.bindWorkspaceRun(p.id,p.codexSocketId);
  assertFalse(WorkspaceController.liveAgentChangeBlocked(p,t,"codex"));
  assertTrue(WorkspaceController.liveAgentChangeBlocked(p,t,""));
  assertTrue(WorkspaceController.liveAgentChangeBlocked(p,t,"claude"));
  assertTrue(t.cancelBeforeStart());assertFalse(WorkspaceController.liveAgentChangeBlocked(p,t,"claude"));
 }
}

package com.termux.app.terminal;

import android.app.Application;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.shared.models.ExecutionCommand;
import com.termux.shared.shell.TermuxSession;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Inert sessions: no PTYs, processes, finish calls or signal APIs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, shadows = FinishedSessionSelectionTest.FakeService.class)
public class FinishedSessionSelectionTest {
    @Implements(TermuxService.class)
    public static class FakeService {
        final List<TermuxSession> sessions = new ArrayList<>();
        Runnable callback;
        boolean refuseRemoval;
        @Implementation protected int getIndexOfSession(TerminalSession terminal) {
            for (int i = 0; i < sessions.size(); i++)
                if (sessions.get(i).getTerminalSession() == terminal) return i;
            return -1;
        }
        @Implementation protected int removeTermuxSession(TerminalSession terminal) {
            int index = getIndexOfSession(terminal);
            if (index >= 0 && !refuseRemoval) {
                sessions.remove(index);
                if (callback != null) callback.run();
            }
            return index;
        }
        @Implementation protected int getTermuxSessionsSize() { return sessions.size(); }
        @Implementation protected TermuxSession getTermuxSession(int index) {
            return index >= 0 && index < sessions.size() ? sessions.get(index) : null;
        }
        void add(TerminalSession terminal) throws Exception {
            Constructor<TermuxSession> constructor = TermuxSession.class.getDeclaredConstructor(
                TerminalSession.class, ExecutionCommand.class, TermuxSession.TermuxSessionClient.class, boolean.class);
            constructor.setAccessible(true);
            sessions.add(constructor.newInstance(terminal, new ExecutionCommand(), null, false));
        }
    }
    private static class TestClient extends TermuxTerminalSessionClient {
        private final TerminalView view;
        int switches;
        TestClient(TermuxActivity activity, TerminalView view) { super(activity); this.view = view; }
        @Override public void setCurrentSession(TerminalSession session) { switches++; view.mTermSession = session; }
    }
    private TermuxActivity activity;
    private FakeService service;
    private TerminalView view;
    private TestClient client;
    private TerminalSession base, a, b, c;
    @Implements(value=TerminalSession.class,isInAndroidSdk=false)
    public static class SignalFreeTerminal {
        int finishes;
        @Implementation protected void finishIfRunning(){finishes++;}
        @Implementation protected boolean isRunning(){return true;}
    }
    @Test @Config(shadows={FakeService.class,SignalFreeTerminal.class}) public void capturedKillDialogCannotRetargetSelectedPeer() throws Exception {
        TerminalSession first=session(),peer=session();
        SignalFreeTerminal firstShadow=Shadow.extract(first),peerShadow=Shadow.extract(peer);
        service.add(first);service.add(peer);view.mTermSession=first;
        android.view.MenuItem item=new android.widget.PopupMenu(activity,view).getMenu().add(0,4,0,"kill");
        java.util.Map<android.view.MenuItem,TerminalSession> owners=ReflectionHelpers.getField(activity,"mContextKillOwners");
        owners.put(item,first);view.mTermSession=peer;
        assertTrue(activity.onContextItemSelected(item));
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(1,firstShadow.finishes);assertEquals(0,peerShadow.finishes);
        owners.put(item,first);assertTrue(activity.onContextItemSelected(item));
        service.removeTermuxSession(first);
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(1,firstShadow.finishes);assertEquals(0,peerShadow.finishes);
    }
    private TerminalSession session() { return new TerminalSession("unused", "unused", new String[0], new String[0], 2000, null); }

    @Before public void setup() throws Exception {
        activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setTheme(R.style.Theme_Termux_Black);
        activity.setContentView(R.layout.activity_termux);
        view = activity.findViewById(R.id.terminal_view);
        ReflectionHelpers.setField(activity, "mTerminalView", view);
        TermuxService realService = new TermuxService();
        service = Shadow.extract(realService);
        ReflectionHelpers.setField(activity, "mTermuxService", realService);
        client = new TestClient(activity, view);
        base = session(); a = session(); b = session(); c = session();
        service.add(base); service.add(a); service.add(b); service.add(c);
        view.mTermSession = c;
    }
    @Test public void backgroundRemovalPreservesSelectionDespiteSynchronousCallback() {
        service.callback = () -> view.mTermSession = b;
        client.removeFinishedSession(a);
        assertSame(c, activity.getCurrentSession());
        assertEquals(1, client.switches);
        assertEquals(3, service.getTermuxSessionsSize());
        assertEquals(2, service.getIndexOfSession(c));
    }
    @Test public void backgroundRemovalDoesNotSwitchWhenCallbackKeepsSelection() {
        client.removeFinishedSession(a);
        assertSame(c, activity.getCurrentSession());
        assertEquals(0, client.switches);
    }
    @Test public void selectedRemovalUsesAdjacentSession() {
        view.mTermSession = a;
        client.removeFinishedSession(a);
        assertSame(b, activity.getCurrentSession());
    }
    @Test public void selectedLastRemovalUsesPreviousSession() {
        client.removeFinishedSession(c);
        assertSame(b, activity.getCurrentSession());
    }
    @Test public void unknownOrNotRemovedSessionDoesNotChangeSelection() {
        client.removeFinishedSession(session());
        service.refuseRemoval = true;
        client.removeFinishedSession(a);
        assertSame(c, activity.getCurrentSession());
        assertEquals(0, client.switches);
        assertEquals(4, service.getTermuxSessionsSize());
    }
    @Test public void lastRemovalFinishesActivity() {
        service.sessions.clear();
        try { service.add(c); } catch (Exception e) { throw new AssertionError(e); }
        client.removeFinishedSession(c);
        assertTrue(activity.isFinishing());
    }
}

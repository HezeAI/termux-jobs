package com.termux.app.workspace;
import org.json.JSONObject;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.Editable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.shell.TermuxSession;
import com.termux.shared.termux.TermuxConstants;
import com.termux.terminal.TerminalSession;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native workspace shell around the original TerminalView and foreground service. */
public final class WorkspaceController {
    private static final int ACCENT = 0xffecece5, TEXT = 0xfff0f0ee, MUTED = 0xffa5a5a2;
    private static final int PANEL = 0xff232426, BORDER = 0xff393a3c;
    private enum Screen { HOME, SESSIONS, COMMANDS, TERMINAL, SERVERS, SETTINGS }
    private final TermuxActivity activity;
    java.util.function.Consumer<WorkspaceStore.Session> agentResourcesOpener;
    private final WorkspaceStore store;
    private final WorkspaceServers servers;
    private final LinearLayout header, navigation, tabs, inputRow, codexStatus;
    private final EditText terminalInput;
    private AgentComposerControls composerControls;
    private LinearLayout commandResults, noteResults;
    private String terminalInputHandle;
    private final java.util.Map<String, InputDraft> terminalDrafts = new java.util.HashMap<>();
    private final java.util.Map<String,int[]> terminalInputModes=new java.util.HashMap<>();
    private static final class InputDraft {
        final String text; final int start, end;
        InputDraft(EditText input) {
            text=input.getText().toString(); start=input.getSelectionStart(); end=input.getSelectionEnd();
        }
    }
    private final FrameLayout content;
    private final Drawable pageBackground;
    private final List<WorkspacePackages> packageBrowsers=new ArrayList<>();
    private final List<WorkspaceFileBrowser> fileBrowsers=new ArrayList<>();
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final android.os.Handler codexHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final ExecutorService codexReader = Executors.newSingleThreadExecutor();
    private WorkspaceActivityLine activityLine;
    private AgentStopButton agentStop;
    private WorkspaceTransferBorder transferBorder,agentTerminalBorder;
    private boolean wasAgentChat;
    private boolean activityStopped;
    private void updateTransferBorder(){if(transferBorder!=null)transferBorder.active(!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible()&&servers.transfersActive());boolean attention=!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible()&&agentChatUi!=null&&agentChatUi.requiresTerminal();if(agentTerminalBorder!=null)agentTerminalBorder.active(attention);}
    private final SessionOutputActivity outputSignal=new SessionOutputActivity();
    public void onTerminalRedrawInteraction(){TerminalSession session=activity.getCurrentSession();if(session!=null)outputSignal.resize(session.mHandle,android.os.SystemClock.uptimeMillis());if(glassBackdrop()==activity.getTerminalView())glass.requestRender();updateActivityLine();}
    public void onTerminalViewportChanged(){outputSignal.viewport(android.os.SystemClock.uptimeMillis());updateActivityLine();}
    private boolean activityProbePending,foregroundCommand;private String activityProbeHandle="";
    private final Runnable activityPoll=new Runnable(){public void run(){
        if(closed||activityStopped)return;updateActivityLine();updateDesktopProgramsBorder();updateComposerLimits();
        TerminalSession session=activity.getCurrentSession();WorkspaceStore.Session profile=session==null?null:profileFor(session);
        boolean shell=profile==null||(!profile.environment.equals("ssh")&&!profile.environment.equals("codex")&&!profile.claudeAgent&&!profile.geminiAgent&&profile.aiAgent.isEmpty());
        if(screen==Screen.TERMINAL&&activity.isVisible()&&session!=null&&session.isRunning()&&shell&&!activityProbePending){
            activityProbePending=true;final String handle=session.mHandle;final int pid=session.getPid();
            reader.execute(()->{boolean busy=SessionActivitySignal.busy(pid);activity.runOnUiThread(()->{activityProbePending=false;if(closed)return;TerminalSession current=activity.getCurrentSession();if(current==session&&current.getPid()==pid){activityProbeHandle=handle;foregroundCommand=busy;updateActivityLine();}});});
        }
        codexHandler.postDelayed(this,700);
    }};
    public void onSessionOutput(TerminalSession session){
        if(closed||session==null)return;outputSignal.output(session.mHandle,android.os.SystemClock.uptimeMillis());if(session==activity.getCurrentSession()&&glassBackdrop()==activity.getTerminalView())glass.requestRender();updateActivityLine();
    }
    private void updateActivityLine(){
        if(activityLine==null)return;updateTransferBorder();TerminalSession session=activity.getCurrentSession();boolean active=false;
        if(!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible()&&session!=null&&session.isRunning()){
            active=outputSignal.active(session.mHandle,android.os.SystemClock.uptimeMillis());
            if(agentChatUi!=null&&agentChatUi.working())active=true;
            WorkspaceStore.Session profile=profileFor(session);
            boolean shell=profile==null||(!profile.environment.equals("ssh")&&!profile.environment.equals("codex")&&!profile.claudeAgent&&!profile.geminiAgent&&profile.aiAgent.isEmpty());
            if(shell&&activityProbeHandle.equals(session.mHandle))active|=foregroundCommand;
            CodexStatus status=profile==null?null:codexStatuses.get(profile.id);
            if(status!=null&&status.error.isEmpty()&&System.currentTimeMillis()-status.updated<2500&&status.state.equals("active"))active=true;
        }
        if(composerControls!=null)composerControls.stopAvailable(agentChatUi!=null&&agentChatUi.canShowStop());
        boolean agent=agentStop!=null&&agentStop.getVisibility()==View.VISIBLE&&agentChatUi!=null;
        if(agent){
            boolean enabled=agentChatUi.canInterrupt();if(agentStop.isEnabled()!=enabled)agentStop.setEnabled(enabled);
            AgentIndicatorState.State state=agentChatUi.indicatorState();agentStop.indicator(agentChatUi.name(),state);
            String explanation=AgentIndicatorState.label(state,WorkspaceLanguage.code(activity).equals("ru"));
            agentStop.setContentDescription(tr("Остановить ","Stop ")+agentChatUi.name()+" · "+explanation);
            if(android.os.Build.VERSION.SDK_INT>=26)agentStop.setTooltipText(explanation);
            active=!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible()&&agentStop.animated();
        }
        activityLine.working(active);
    }
    private GeminiLiveUi geminiLiveUi;
    private ClaudeLiveUi claudeLiveUi;
    private AgentReceiptsUi agentReceiptsUi;
    private AgentChatUi agentChatUi;
    private AgentChatHeaderOverlay agentHeaderOverlay;
    private WorkspaceDesktops desktopUi;
    private DesktopSessionBar desktopSessionBar;
    private void updateDesktopProgramsBorder(){if(desktopSessionBar!=null)desktopSessionBar.working(!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible()&&desktopUi!=null&&desktopUi.programsInstalling());}
    private EnvironmentSetup environmentSetup;
    private AgentEnvironmentManager agentEnvironments;
    private final AgentCliUpdateUi cliUpdate;
    private final GeminiInputDispatch geminiInputDispatch=new GeminiInputDispatch();
    private boolean codexLoading;
    private int codexApplyGeneration;
    private final java.util.Map<String,String[]> codexConfirmedChoices=new java.util.HashMap<>();
    private AlertDialog codexApplyDialog;
    private final java.util.Map<String, CodexStatus> codexStatuses = new java.util.HashMap<>();
    private final Runnable codexPoll = new Runnable() { public void run() {
        if (closed) return;
        WorkspaceStore.Session profile = currentCodex();
        if (screen == Screen.TERMINAL && profile != null) {
            loadCodexStatus(profile, null);
        }
        codexHandler.postDelayed(this, 30000);
    }};
    private WorkspaceSidebar sidebar;
    private final WorkspaceGlass glass;
    private int librarySection; // 0 commands, 1 aliases, 2 notes
    private Screen screen = Screen.TERMINAL;
    private boolean selectBaseOnStart=true;
    private final String[] libraryQueries={"","",""};
    public void initialNavigation(boolean ordinaryLaunch){selectBaseOnStart=ordinaryLaunch;}
    private String query = "", journalQuery = "", commandCategory = "", noteCategory = "";
    private boolean noteFavorites, favorites, savedOnly, closed, creating, baseCreating;
    private boolean aliasesSelected,aliasFavorites;
    private String aliasCategory="";
    private static final java.util.concurrent.atomic.AtomicBoolean ALIAS_BUSY=WorkspaceAliases.BUSY;
    private long lastBaseRestart, baseStartedAt;
    private int baseRestartFailures;
    private int toolbarVisibility = View.GONE;
    private boolean interactiveInput;
    private TextView desktopInputButton,desktopKeysButton;
    private float swipeStart;
    private final Set<String> pendingCloses = new java.util.HashSet<>();
    private final Set<String> stoppingHandles = new java.util.HashSet<>();
    private final Set<String> unstartedOnLoad = new java.util.HashSet<>();
    private final java.util.Map<String, WorkspaceStore.Session> pendingRestarts = new java.util.HashMap<>();

    private final java.util.Map<String, char[]> pendingSshPasswords = new java.util.HashMap<>();
    public WorkspaceController(TermuxActivity activity) {
        this.activity = activity;
        glass = new WorkspaceGlass(activity, this::glassBackdrop);
        cliUpdate = new AgentCliUpdateUi(activity);
        agentResourcesOpener=source->AgentSessionResourcesUi.showProject(activity,source);
        environmentSetup=new EnvironmentSetup(activity);
        prepareKeyboardWindow();
        store = new WorkspaceStore(activity, message -> activity.showToast(message, true));
        for(WorkspaceStore.Session p:store.sessions)if(!WorkspaceStore.isBase(p)&&!p.saved&&p.handle.isEmpty())unstartedOnLoad.add(p.id);
        agentEnvironments=new AgentEnvironmentManager(activity,store,alias->{for(WorkspaceStore.Session p:store.sessions){TerminalSession t=liveFor(p);if(alias.equals(AgentEnvironments.scope(p))&&t!=null&&t.isRunning())return true;}return false;});
        environmentSetup.removal=(choice,refresh)->agentEnvironments.remove(choice,refresh);
        agentEnvironments.prepareTools=environmentSetup::prepareOperationTools;
        claudeLiveUi=new ClaudeLiveUi(activity,()->{TerminalSession t=activity.getCurrentSession();WorkspaceStore.Session p=t==null?null:profileFor(t);return t!=null&&t.isRunning()&&p!=null&&p.claudeAgent?p:null;},()->!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible(),(p,run,model,mode)->{if(store.sessions.contains(p)&&run.equals(p.claudeSocketId)){p.claudeModel=model;ClaudePermissions.select(p,mode);store.save();}});
        geminiLiveUi=new GeminiLiveUi(activity,()->{TerminalSession t=activity.getCurrentSession();WorkspaceStore.Session p=t==null?null:profileFor(t);return t!=null&&t.isRunning()&&p!=null&&p.geminiAgent&&!GeminiCli.antigravity(p)?p:null;},()->!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible(),(profile,run,before,mode)->store.applyGeminiMode(profile,run,before,mode));
        claudeLiveUi.effortApplied((p,value)->{if(store.sessions.contains(p)){p.claudeEffort=value;store.save();}});
        geminiLiveUi.thinkingApplied((p,value)->{if(store.sessions.contains(p)){p.geminiThinking=value;store.save();}});
        agentReceiptsUi=new AgentReceiptsUi(activity,()->{TerminalSession t=activity.getCurrentSession();return t!=null&&t.isRunning()?profileFor(t):null;},()->!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible()&&(agentChatUi==null||!agentChatUi.showing()));
        activity.getTerminalView().setTranscriptTapListener(line->agentReceiptsUi.tap(line));
        servers = new WorkspaceServers(activity, (name, command) -> {
            WorkspaceStore.Session s = new WorkspaceStore.Session(); s.name = name + " · SSH";
            s.environment = "termux"; s.directory = TermuxConstants.TERMUX_HOME_DIR_PATH;
            s.startup = command; launchNew(s, true);
        });
        interactiveInput = activity.getSharedPreferences("workspace-input", Context.MODE_PRIVATE)
            .getBoolean("interactive-input", false);
        activity.getTerminalView().setSoftKeyboardInputEnabled(interactiveInput);
        servers.transferListener(this::updateTransferBorder);
        header = activity.findViewById(R.id.workspace_header);
        navigation = activity.findViewById(R.id.workspace_navigation);
        tabs = activity.findViewById(R.id.workspace_tabs);
        codexStatus = activity.findViewById(R.id.workspace_codex_status);
        activityLine=activity.findViewById(R.id.workspace_session_activity);
        content = activity.findViewById(R.id.workspace_content);
        pageBackground = content.getBackground();
        inputRow = activity.findViewById(R.id.workspace_input);
        inputRow.setPadding(dp(12), dp(6), dp(12), dp(6));
        terminalInput = field(WorkspaceText.tr("Введите команду…"), "", true);
        terminalInput.setTypeface(Typeface.MONOSPACE); terminalInput.setTextSize(12);
        terminalInput.setMinLines(1); terminalInput.setMinHeight(dp(48));
        terminalInput.setHorizontallyScrolling(false);
        terminalInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NONE
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        inputRow.addView(terminalInput, new LinearLayout.LayoutParams(0, -2, 1));
        TextView commands = button("★", false, this::chooseInputCommand);
        commands.setTextColor(ACCENT); commands.setTextSize(22);
        commands.setContentDescription(WorkspaceText.tr("Вставить сохранённую команду"));
        LinearLayout.LayoutParams commandsParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        commandsParams.setMarginEnd(dp(8)); inputRow.addView(commands, 0, commandsParams);
        TextView send = button("▷", true, this::sendInput); send.setContentDescription(WorkspaceText.tr("Отправить в активный терминал"));
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(dp(48), dp(48)); sendParams.setMarginStart(dp(8)); inputRow.addView(send, sendParams);
        activity.getWindow().setStatusBarColor(WorkspaceDialogs.BG);
        activity.getWindow().setNavigationBarColor(WorkspaceDialogs.BG);
        tabs.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) swipeStart = event.getX();
            if (event.getAction() == MotionEvent.ACTION_UP && Math.abs(event.getX() - swipeStart) > dp(64)) {
                activity.getTermuxTerminalSessionClient().switchToSession(event.getX() < swipeStart);
                v.performClick(); return true;
            }
            return true;
        });
        toolbarVisibility = activity.getTerminalToolbarViewPager().getVisibility();
        agentChatUi=new AgentChatUi(activity,()->{TerminalSession t=activity.getCurrentSession();return t!=null&&t.isRunning()?profileFor(t):null;},()->!closed&&!activityStopped&&screen==Screen.TERMINAL&&activity.isVisible());
        agentChatUi.terminalLibrary=(section,input)->{final String handle=terminalInputHandle;chooseInputCommand(section,value->{if(java.util.Objects.equals(handle,terminalInputHandle)&&input.isAttachedToWindow()){input.setText(value);input.setSelection(input.length());}},true);};
        geminiLiveUi.chatPresentation(this::previewChatScale,store::save);claudeLiveUi.chatPresentation(this::previewChatScale,store::save);
        geminiLiveUi.permissionVisibility(()->!agentChatUi.showing());agentChatUi.composer(terminalInput,terminalInput);agentChatUi.terminalLimits(this::populateComposerLimits);
        composerControls=new AgentComposerControls(activity,inputRow,terminalInput,commands,send,agentChatUi.attachmentButton());
        agentStop=new AgentStopButton(activity);agentStop.compact(true);agentStop.setTag("agent-stop");agentStop.setOnClickListener(v->{if(agentChatUi!=null)agentChatUi.stopCurrent();updateActivityLine();});
        composerControls.actions(codexStatus,agentStop,()->agentChatUi.showQueue(),this::chooseInputCommand,on->{setInteractiveInput(on);},on->{boolean shown=activity.getTerminalToolbarViewPager().getVisibility()==View.VISIBLE;if(on!=shown)activity.toggleTerminalToolbar();toolbarVisibility=activity.getTerminalToolbarViewPager().getVisibility();updateAgentComposer();});

        composerControls.overlay(activity.findViewById(R.id.drawer_layout),this::composerViewport);
        activity.getTerminalToolbarViewPager().addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->composerViewport(inputRow.getVisibility()==View.VISIBLE?inputRow.getHeight():0));
        agentHeaderOverlay=new AgentChatHeaderOverlay(activity.findViewById(R.id.drawer_layout),activity.findViewById(R.id.workspace_terminal_tools),activityLine,header,R.id.workspace_header,pixels->{if(agentChatUi!=null)agentChatUi.headerInset(pixels);updateTerminalHeaderInset(pixels);});
        agentChatUi.onVisibilityChanged(()->{updateAgentComposer();boolean chat=agentChatUi.keepsChatPresentation();boolean focus=chat&&!wasAgentChat;wasAgentChat=chat;terminalInput.setHint(chat?tr("Сообщение ","Message ")+agentChatUi.name()+"…":WorkspaceText.tr("Введите команду…"));activity.getTerminalToolbarViewPager().setVisibility(screen==Screen.TERMINAL&&!activityStopped&&!chat?toolbarVisibility:View.GONE);if(focus)leaveAgentInputIdle();renderHeader();renderTabs();});
        desktopUi=new WorkspaceDesktops(activity,()->{TerminalSession t=activity.getCurrentSession();return t!=null&&t.isRunning()?profileFor(t):null;},()->!closed&&!activityStopped&&screen==Screen.TERMINAL,inputRow,()->{renderCodexStatus();renderHeader();updateAgentComposer();if(sidebar!=null)sidebar.refreshSessions();},()->{
            boolean terminal=screen==Screen.TERMINAL&&!activityStopped;
            activity.getTerminalView().setVisibility(terminal?View.VISIBLE:View.INVISIBLE);
            activity.getTerminalView().setWorkspaceTerminalVisible(terminal);
            inputRow.setVisibility(terminal?View.VISIBLE:View.GONE);
            activity.getTerminalToolbarViewPager().setVisibility(terminal?toolbarVisibility:View.GONE);
            if(agentChatUi!=null)agentChatUi.sync();
        });
        desktopUi.onKeyboardChanged(()->{updateAgentComposer();updateDesktopInputButton();});
        agentChatUi.externalDisplay(()->desktopUi!=null&&desktopUi.hasSurface());
        show(Screen.TERMINAL, false);
        reader.execute(() -> {
            try { RetiredModelData.clean(activity.getApplicationContext()); }
            catch (java.io.IOException | SecurityException failure) { activity.runOnUiThread(() -> {
                if (!closed) activity.showToast(tr("Не удалось полностью удалить данные локальных ИИ. Повторите запуск после освобождения файлов.","Could not fully remove retired local-model data. Reopen after releasing the files."), true);
            }); }
        });
        codexHandler.postDelayed(codexPoll, 1000);
    }
    public void onStop(){glass.pause(true);geminiInputDispatch.cancel();activityStopped=true;activity.getTerminalView().setWorkspaceTerminalVisible(false);geminiLiveUi.syncPermissionVisibility();agentReceiptsUi.syncVisibility();if(transferBorder!=null)transferBorder.active(false);if(agentTerminalBorder!=null)agentTerminalBorder.active(false);if(desktopSessionBar!=null)desktopSessionBar.working(false);codexHandler.removeCallbacks(activityPoll);if(activityLine!=null)activityLine.working(false);WorkspaceUpdates.background(activity);servers.pause();if(agentChatUi!=null)agentChatUi.sync();if(desktopUi!=null)desktopUi.sync();}
    public void onResume(){glass.pause(false);activityStopped=false;updateDesktopProgramsBorder();activity.getTerminalView().setWorkspaceTerminalVisible(screen==Screen.TERMINAL);updateTransferBorder();codexHandler.removeCallbacks(activityPoll);codexHandler.post(activityPoll);servers.resume();if(agentChatUi!=null)agentChatUi.sync();if(desktopUi!=null)desktopUi.sync();WorkspaceUpdates.automatic(activity,()->{if(!closed)renderHeader();});}
    public void refreshLanguage() {
        terminalInput.setHint(WorkspaceText.tr("Введите команду…"));
        if(composerControls!=null)composerControls.labels();
        renderHeader(); renderNavigation(); renderTabs(); renderContent(); renderCodexStatus();
    }
    private int dp(float value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(activity); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(activity); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private TextView text(String value, int size, int color) {
        TextView t = new TextView(activity); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setFontFeatureSettings("kern"); return t;
    }
    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke); return d;
    }
    private TextView button(String label, boolean active, Runnable click) {
        TextView b = new WorkspaceIconButton(activity);b.setText(label);b.setTextSize(13);b.setTextColor(active?WorkspaceDialogs.BG:TEXT);
        b.setGravity(Gravity.CENTER); b.setPadding(dp(13), dp(8), dp(13), dp(8)); b.setMinHeight(dp(48));
        b.setBackground(WorkspaceRipple.background(activity,shape(active ? ACCENT : PANEL, active ? ACCENT : BORDER, 12),12));
        int icon = iconFor(label.split("\n", 2)[0]);
        if (icon != 0) {

            if (label.contains("\n")) {
                b.setText(label.substring(label.indexOf('\n') + 1));
                b.setCompoundDrawables(null, WorkspaceIconButton.menuTile(activity,icon,24,16), null, null); b.setCompoundDrawablePadding(dp(4));
            } else {
                WorkspaceIconButton iconButton = (WorkspaceIconButton)b;
                if (active) iconButton.setIcon(activity.getDrawable(icon).mutate(), dp(20));
                else iconButton.setGlyph(icon,20);
                b.setContentDescription(label);
                b.setMinWidth(dp(48));
            }
        }
        b.setOnClickListener(v -> click.run()); return b;
    }
    private int iconFor(String label) {
        switch (label) {
            case "⌂": return R.drawable.workspace_home;
            case "▤": return R.drawable.workspace_sessions;
            case ">_": return R.drawable.workspace_commands;
            case "▣": return R.drawable.workspace_terminal;
            case "⌕": return R.drawable.workspace_search;
            case "+": return R.drawable.workspace_plus;
            case "★": return R.drawable.workspace_star;
            case "▱": return R.drawable.workspace_folder;
            case "📦": return R.drawable.workspace_packages;
            case "▷": return R.drawable.workspace_play;
            case "⋮": return R.drawable.workspace_more;
            case "⚙": return R.drawable.workspace_settings;
            case "◎": return R.drawable.workspace_language;
            case "⌖": return R.drawable.workspace_interactive_input;
            case "⌨": return R.drawable.workspace_extra_keys;
            case "›": return R.drawable.workspace_next;
            default: return 0;
        }
    }
    private void tintButton(TextView button, int color) {
        button.setTextColor(color);
        for (android.graphics.drawable.Drawable d : button.getCompoundDrawables()) if (d != null) d.setTint(color);
    }
    private void section(LinearLayout parent, String title, String action, Runnable click) {
        LinearLayout r = row(); r.setPadding(0, dp(22), 0, dp(10)); r.setMinimumHeight(dp(80));
        TextView t = text(title, 17, TEXT); t.setTypeface(null, Typeface.BOLD);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) { TextView a = button(action, false, click); a.setTextColor(ACCENT); r.addView(a); }
        parent.addView(r);
    }
    private View glassBackdrop() {
        if (screen!=Screen.TERMINAL || (desktopUi!=null && desktopUi.showing())) return null;
        return agentChatUi==null?activity.getTerminalView():agentChatUi.glassBackdrop();
    }
    private void show(Screen target, boolean animate) {
        closeLibraryWindow();
        for(WorkspaceFileBrowser browser:new ArrayList<>(fileBrowsers))if(!browser.leavePageForNavigation())return;
        glass.navigate(screen==Screen.TERMINAL,target==Screen.TERMINAL);
        if(target!=Screen.TERMINAL)activity.getTerminalView().setWorkspaceTerminalVisible(false);
        if(screen!=target)onTerminalViewportChanged();
        if (screen == Screen.TERMINAL && target != Screen.TERMINAL && (desktopUi==null||!desktopUi.showing()) && (agentChatUi==null||!agentChatUi.showing())) {
            toolbarVisibility = activity.getTerminalToolbarViewPager().getVisibility();
        }
        if (screen != target) {
            View focused = activity.getCurrentFocus();
            if (focused != null) ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(focused.getWindowToken(), 0);
            header.setFocusableInTouchMode(true); header.requestFocus();
        }
        screen = target;
        servers.visibility(screen == Screen.SERVERS);
        android.widget.RelativeLayout.LayoutParams contentParams=(android.widget.RelativeLayout.LayoutParams)content.getLayoutParams();
        contentParams.addRule(android.widget.RelativeLayout.BELOW,R.id.workspace_header);content.setLayoutParams(contentParams);
        boolean terminal = screen == Screen.TERMINAL;
        activity.getDrawer().setVisibility(terminal ? View.VISIBLE : View.INVISIBLE);
        activity.getTerminalToolbarViewPager().setVisibility(terminal ? toolbarVisibility : View.GONE);
        activity.findViewById(R.id.workspace_tab_scroll).setVisibility(View.GONE);
        content.setVisibility(terminal ? View.GONE : View.VISIBLE);
        View page = (View) content.getParent();
        if (screen == Screen.SETTINGS) {
            content.setBackground(null);
            WorkspaceGlass.surface(page, WorkspaceGlass.Kind.FLUTED, 0);
        } else {
            if (WorkspaceGlass.hasSurface(page)) WorkspaceGlass.surface(page, null, 0);
            if (content.getBackground() == null) content.setBackground(pageBackground);
            WorkspaceGlass.surface(content, terminal ? null : WorkspaceGlass.menuKind(activity), 0);
        }
        inputRow.setVisibility(terminal ? View.VISIBLE : View.GONE);
        terminalInput.setHint(WorkspaceText.tr("Введите команду…"));
        renderHeader(); renderNavigation(); renderTabs(); renderContent(); renderCodexStatus();
        content.animate().cancel();content.setAlpha(1);
        if (animate && !terminal && android.animation.ValueAnimator.areAnimatorsEnabled()) { content.setAlpha(0); content.animate().alpha(1).setDuration(180).start(); }
        activity.getTerminalView().setWorkspaceTerminalVisible(terminal && !activityStopped);
        if (terminal) activity.getTerminalView().requestFocus();
        if(agentChatUi!=null)agentChatUi.sync();if(desktopUi!=null)desktopUi.sync();
        if(terminal&&agentChatUi!=null&&agentChatUi.showing())leaveAgentInputIdle();
        if(terminal&&desktopUi!=null){TerminalSession selected=activity.getCurrentSession();WorkspaceStore.Session p=selected==null?null:profileFor(selected);if(p!=null&&!isAgent(p))desktopUi.observeExisting(p);}
    }
    private void applyHeaderSurface(){if(header==null)return;boolean desktop=screen==Screen.TERMINAL&&desktopUi!=null&&desktopUi.showing();header.setBackgroundColor(desktop?android.graphics.Color.BLACK:(screen==Screen.TERMINAL||screen==Screen.SETTINGS)?android.graphics.Color.TRANSPARENT:WorkspaceDialogs.BG);if(screen==Screen.TERMINAL&&!desktop)activity.findViewById(R.id.workspace_terminal_tools).setBackground(null);}
    private void updateTerminalHeaderInset(int pixels){if(agentChatUi!=null&&agentChatUi.terminalVisible())return;boolean plain=screen==Screen.TERMINAL&&(desktopUi==null||!desktopUi.showing())&&(agentChatUi==null||!agentChatUi.handlesComposer());activity.getTerminalView().setHeaderTopInset(plain?pixels:0);}
    private void composerViewport(int pixels){
        boolean agent=agentChatUi!=null&&agentChatUi.keepsChatPresentation();
        if(agentChatUi!=null)agentChatUi.composerInset(agent?pixels:0);
        if(!agent&&(agentChatUi==null||!agentChatUi.terminalVisible())&&(desktopUi==null||!desktopUi.showing())){
            View keys=activity.getTerminalToolbarViewPager();int extra=keys.getVisibility()==View.VISIBLE?keys.getHeight():0;
            activity.getTerminalView().setComposerBottomInset(pixels+extra);
        }
    }
    private void updateDesktopInputButton() {
        if(screen!=Screen.TERMINAL||desktopInputButton==null)return;
        if(agentChatUi!=null&&agentChatUi.handlesComposer()&&(desktopUi==null||!desktopUi.showing())){desktopInputButton.setEnabled(false);desktopInputButton.setSelected(false);desktopInputButton.setAlpha(.4f);return;}
        desktopInputButton.setEnabled(true);desktopInputButton.setAlpha(1f);
        boolean active=desktopUi!=null&&desktopUi.showing()?desktopUi.keyboardEnabled():interactiveInput;
        if(desktopKeysButton!=null&&desktopUi!=null&&desktopUi.showing()){
            boolean keys=desktopUi.extraKeysVisible();
            if(desktopKeysButton.isSelected()!=keys){desktopKeysButton.setSelected(keys);WorkspaceDialogs.headerState(desktopKeysButton,keys);}
        }
        if(desktopInputButton.isSelected()==active)return;
        desktopInputButton.setSelected(active);WorkspaceDialogs.headerState(desktopInputButton,active);
    }
    private void renderHeader() {

        desktopInputButton=null;desktopKeysButton=null;
        if(agentTerminalBorder!=null)agentTerminalBorder.active(false);agentTerminalBorder=null;
        if(navigation.getParent()!=null)((ViewGroup)navigation.getParent()).removeView(navigation);
        TerminalSession current=activity.getCurrentSession();WorkspaceStore.Session profile=current==null?null:profileFor(current);
        boolean terminalScreen=screen==Screen.TERMINAL;
        boolean desktop=terminalScreen&&desktopUi!=null&&desktopUi.showing();
        boolean floatingChat=terminalScreen&&isAgent(profile)&&agentChatUi!=null&&agentChatUi.handlesComposer();
        activity.getWindow().setStatusBarColor(android.graphics.Color.BLACK);
        activity.getWindow().getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility()&~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        header.removeAllViews();header.setPadding(dp(terminalScreen?10:14),dp(14),dp(terminalScreen?10:14),dp(13));
        LinearLayout top=row();top.setBaselineAligned(false);
        WorkspaceIconButton menu=WorkspaceDialogs.headerButton(activity,R.drawable.workspace_menu,tr("Открыть меню","Open menu"),this::showSidebar);menu.setTag("workspace-menu");if(!terminalScreen)menu.setTile(R.drawable.workspace_menu,32);if(!terminalScreen)menu.setBackground(WorkspaceRipple.background(activity,null,12));top.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(48)));
        if (screen == Screen.SETTINGS) {
            LinearLayout labels = column();
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
            labelParams.setMarginStart(dp(10));
            TextView title = WorkspaceSettingsPage.text(activity, tr("Общие настройки","General settings"), 26, TEXT);
            title.setTypeface(null, Typeface.BOLD);
            labels.addView(title);
            labels.addView(WorkspaceSettingsPage.text(activity,
                tr("Оформление, агенты, окружения и данные","Appearance, agents, environments and data"), 12.8f, MUTED));
            top.addView(labels, labelParams);
        } else if(!terminalScreen){TextView title=text(screen==Screen.COMMANDS?(librarySection==2?tr("Заметки","Notes"):librarySection==1?"Aliases":tr("Команды","Commands")):screen==Screen.SERVERS?tr("Серверы","Servers"):tr("История поля ввода","Input history"),16,TEXT);title.setPadding(dp(10),0,0,0);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));}else{
            top.addView(new View(activity),new LinearLayout.LayoutParams(0,1,1));
            if(desktop){desktopInputButton=WorkspaceDialogs.headerButton(activity,R.drawable.workspace_interactive_input,tr("Интерактивный ввод","Interactive input"),()->desktopUi.keyboard());desktopInputButton.setTag("workspace-header-input");desktopKeysButton=WorkspaceDialogs.headerButton(activity,R.drawable.workspace_extra_keys,tr("Дополнительные клавиши","Extra keys"),()->desktopUi.extraKeys());desktopKeysButton.setTag("workspace-header-keys");WorkspaceDialogs.headerState(desktopInputButton,desktopUi.keyboardEnabled());WorkspaceDialogs.headerState(desktopKeysButton,desktopUi.extraKeysVisible());top.addView(desktopInputButton,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout.LayoutParams keys=new LinearLayout.LayoutParams(dp(48),dp(48));keys.leftMargin=dp(6);top.addView(desktopKeysButton,keys);top.addView(new View(activity),new LinearLayout.LayoutParams(0,1,1));}
            if(profile!=null){boolean agent=isAgent(profile);if(!desktop&&(current.isRunning()||agent)){WorkspaceIconButton restart=WorkspaceDialogs.headerButton(activity,R.drawable.workspace_server_refresh,agent?tr("Перезапустить чат","Restart chat"):tr("Перезапустить сессию","Restart session"),()->{});restart.setTag("workspace-header-restart");restart.setOnClickListener(v->restartSession(profile,v));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(48),dp(48));rp.rightMargin=dp(6);top.addView(restart,rp);}
                String label=agent?tr("Терминал","Terminal"):desktop?tr("Вернуться в терминал","Return to terminal"):desktopUi!=null&&desktopUi.running(profile)?tr("Вернуться на рабочий стол","Return to desktop"):tr("Перейти в рабочий стол X11","Switch to X11 desktop");WorkspaceIconButton toggle=WorkspaceDialogs.headerButton(activity,agent||desktop?R.drawable.workspace_terminal:R.drawable.workspace_desktop,label,()->{if(agent){if(agentChatUi!=null)agentChatUi.terminal();}else if(desktopUi!=null)desktopUi.toggle();});toggle.setTag("workspace-header-terminal");if(floatingChat){toggle.setIcon(activity.getDrawable(R.drawable.sidebar_phosphor_terminal_window),dp(21));toggle.setTextColor(0xff9be3bc);}top.addView(toggle,new LinearLayout.LayoutParams(dp(48),dp(48)));
                if(agent){agentTerminalBorder=new WorkspaceTransferBorder(activity.getResources().getDisplayMetrics().density,true);WorkspaceDialogs.headerAttention(toggle,agentTerminalBorder);updateTransferBorder();}
            }
        }
        header.addView(top,new LinearLayout.LayoutParams(-1,-2));applyHeaderSurface();
        if(screen==Screen.TERMINAL&&isAgent(profile)&&agentChatUi!=null&&agentChatUi.requiresTerminal()){
            TextView notice=text(agentChatUi.authenticationRequired()?tr("Перейдите в терминал, чтобы авторизовать агента","Open the terminal to authorize the agent"):tr("Требуется действие в терминале этого чата","Action required in this chat’s terminal"),11,MUTED);notice.setTag("agent-terminal-attention");if(floatingChat)notice.setBackground(shape(PANEL,BORDER,10));notice.setPadding(dp(10),0,dp(10),dp(6));header.addView(notice,new LinearLayout.LayoutParams(-1,-2));
        }
        if (screen == Screen.COMMANDS || screen == Screen.SESSIONS) {
            LinearLayout tools = row(); tools.setPadding(dp(8), dp(26), dp(8), dp(6));
            if (screen == Screen.SESSIONS) {
                TextView sectionTitle = text(WorkspaceText.tr("Сессии"), 17, TEXT); sectionTitle.setTypeface(null, Typeface.BOLD);
                tools.addView(sectionTitle, new LinearLayout.LayoutParams(0, -2, 1));
            }
            if (screen == Screen.COMMANDS) {
                EditText search = field(librarySection==2?tr("Поиск заметок","Search notes"):librarySection==1?tr("Поиск aliases","Search aliases"):tr("Поиск команд","Search commands"), query, false);
                search.setContentDescription(tr("Поиск в библиотеке","Search library")); search.setTextSize(13);
                search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
                android.graphics.drawable.Drawable icon = WorkspaceIconButton.menuTile(activity,R.drawable.workspace_search,24,16);
                search.setCompoundDrawables(icon, null, null, null); search.setCompoundDrawablePadding(dp(6));
                LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(0, -2, 1);
                search.setMinHeight(dp(48)); tools.addView(search, searchParams);
                search.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        query = s.toString(); renderLibraryResults();
                    }
                    public void afterTextChanged(Editable s) {}
                });
                search.setOnEditorActionListener((v, actionId, event) -> {
                    if (actionId != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
                    ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(search.getWindowToken(), 0);
                    return true;
                });
            }
            TextView add = button("+", true, () -> { if (screen == Screen.COMMANDS) newLibraryEntry(); else editSession(null); });
            add.setContentDescription(screen == Screen.COMMANDS ? WorkspaceText.tr("Новая команда") : WorkspaceText.tr("Новая сессия"));
            if (screen == Screen.SESSIONS) tools.addView(add, new LinearLayout.LayoutParams(dp(48), dp(48)));
            header.addView(tools);
        }
        if(agentHeaderOverlay!=null)agentHeaderOverlay.present(terminalScreen&&!desktop);applyHeaderSurface();
    }
    private String currentDirectory() {
        TerminalSession s = activity.getCurrentSession();
        return s == null ? WorkspaceText.tr("Нет активной сессии") : compact(s.getCwd());
    }
    private String compact(String path) {
        if (path == null || path.isEmpty()) return "~";
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        return path.equals(home) || path.startsWith(home + "/") ? "~" + path.substring(home.length()) : path;
    }
    private static boolean isAgent(WorkspaceStore.Session p){return p!=null&&(p.environment.equals("codex")||p.claudeAgent||p.geminiAgent||!p.aiAgent.isEmpty());}
    static boolean liveAgentChangeBlocked(WorkspaceStore.Session profile,TerminalSession terminal,String nextAgent){return profile!=null&&terminal!=null&&terminal.isRunning()&&terminal.hasWorkspaceRunBinding()&&!AgentPreparation.agent(profile).equals(nextAgent);}
    private void selectedAction(WorkspaceStore.Session owner,Runnable action){
        if(!store.sessions.contains(owner)){activity.showToast(tr("Сессия недоступна","Session unavailable"),true);return;}
        TerminalSession terminal=liveFor(owner);
        if(terminal==null||!terminal.isRunning()){activity.showToast(tr("Сначала откройте эту сессию","Open this session first"),true);return;}
        activity.getTermuxTerminalSessionClient().setCurrentSession(terminal);show(Screen.TERMINAL,false);action.run();
    }
    private void unsaveSession(WorkspaceStore.Session owner){
        if(WorkspaceStore.isBase(owner)||!store.sessions.contains(owner)||!store.isWritable())return;
        boolean wasSaved=owner.saved;owner.saved=false;
        store.save(()->{if(sidebar!=null)sidebar.refreshSessions();activity.showToast(tr("Удалено из сохранённых. История сохранена.","Removed from saved. History retained."),false);},()->{owner.saved=wasSaved;if(sidebar!=null)sidebar.refreshSessions();activity.showToast(tr("Не удалось сохранить изменение","Could not save the change"),true);});
    }
    private void sidebarAction(WorkspaceSidebar menu,LinearLayout parent,String title,int icon,Runnable action){menu.action(parent,title,icon,action);}
    private TextView sidebarTransition(WorkspaceSidebar menu,LinearLayout parent,String title,int icon,Runnable action){return menu.action(parent,title,icon,()->{menu.dismiss();action.run();});}
    private void showSidebar(){
        if(sidebar!=null&&sidebar.suspended()){sidebar.reopen();return;}
        if(sidebar!=null&&sidebar.dialog.isShowing()){sidebar.dismiss();return;}
        createSidebar().show();
        if(desktopUi!=null)for(WorkspaceStore.Session p:sortedSessions())if(!isAgent(p))desktopUi.observeExisting(p);
    }
    private WorkspaceSidebar createSidebar(){
        WorkspaceSidebar menu=new WorkspaceSidebar(activity);sidebar=menu;
        for(boolean agent:new boolean[]{false,true}){
            menu.section(agent?"agents":"terminals",agent?tr("Чаты агентов","Agent chats"):tr("Терминальные сессии","Terminal sessions"),agent?R.drawable.sidebar_phosphor_robot:R.drawable.sidebar_phosphor_terminal_window);
            List<WorkspaceStore.Session> profiles=new ArrayList<>(sortedSessions());profiles.sort((a,b)->Boolean.compare(WorkspaceStore.isBase(b),WorkspaceStore.isBase(a)));
            for(WorkspaceStore.Session p:profiles){
                if(isAgent(p)!=agent||(!WorkspaceStore.isBase(p)&&!p.saved&&liveFor(p)==null&&(activity.getTermuxService()!=null||p.handle.isEmpty())))continue;
                TerminalSession live=liveFor(p);boolean active=screen==Screen.TERMINAL&&(desktopUi==null||!desktopUi.showing())&&live!=null&&live==activity.getCurrentSession();
                java.util.function.Supplier<String> subtitle=()->(agent?AgentPreparation.agent(p):ProjectFiles.environmentLabel(p))+" · "+compact(p.directory);
                LinearLayout actions=menu.session(p.id,()->p.name,subtitle,WorkspaceStore.isBase(p),p.saved,active,agent,()->{TerminalSession running=liveFor(p);return running!=null&&running.isRunning();},()->{TerminalSession terminal=liveFor(p);return activity.getTermuxService()==null || terminal!=null && terminal.isProcessStatusUnknown();},()->p.saved,()->saveSessionProfile(p),()->unsaveSession(p),()->closeSession(p));
                sidebarTransition(menu,actions,agent?(live!=null&&live.isRunning()&&!active?tr("Вернуться в этот чат","Return to this chat"):tr("Открыть чат","Open chat")):(active&&desktopUi!=null&&desktopUi.showing()?tr("Вернуться в терминал","Return to terminal"):tr("Открыть терминал","Open terminal")),agent?R.drawable.sidebar_phosphor_chat:R.drawable.sidebar_phosphor_terminal_window,()->{if(!agent&&desktopUi!=null)desktopUi.terminal(p);launch(p);});
                if(agent){
                    LinearLayout project=menu.group(actions,tr("Проект","Project"),"project");
                    sidebarAction(menu,project,tr("Файлы и изменения проекта","Project files and changes"),R.drawable.sidebar_phosphor_folder_open,()->showProjectFiles(p,menu));
                    if(!AgentSessionResourcesUi.menuLabel(p).isEmpty()){WorkspaceStore.Session source=p.copy();sidebarAction(menu,project,AgentSessionResourcesUi.menuLabel(source),R.drawable.sidebar_phosphor_book_open_text,()->agentResourcesOpener.accept(source));}
                    sidebarAction(menu,project,tr("Навыки агента","Agent skills"),R.drawable.sidebar_phosphor_sparkle,()->AgentSkillsUi.showForSession(activity,p));
                    LinearLayout management=menu.group(actions,tr("Управление чатом","Chat management"),"chat-management");
                    sidebarAction(menu,management,tr("Лимиты и контекст","Limits and context"),R.drawable.sidebar_phosphor_gauge,()->{TerminalSession running=liveFor(p);if(running==null||!running.isRunning())AgentOfflineData.showLimits(activity,p);else selectedAction(p,()->showAgentLimits(p));});
                    sidebarAction(menu,management,tr("Права и подтверждения","Permissions and approvals"),R.drawable.sidebar_phosphor_shield_check,()->showAgentPermissions(p));
                    if(AgentCliUpdate.capture(p)!=null){
                        String label=cliUpdate.label();
                        TextView update=menu.action(management,label,R.drawable.sidebar_phosphor_download_simple,()->{
                            AgentCliUpdate.Target target=AgentCliUpdate.capture(p);
                            if(target!=null&&!closed&&store.sessions.contains(p))
                                cliUpdate.show(target,()->!closed&&store.sessions.contains(p)&&target.matches(p));
                        });
                        update.setTag("sidebar-cli-update-"+p.id);
                        menu.track(()->{
                            if(!cliUpdate.hasRunUpdate(p)){update.setText(label);return;}
                            android.text.SpannableString title=new android.text.SpannableString(label+"  new");
                            title.setSpan(new android.text.style.ForegroundColorSpan(0xff79b8ff),title.length()-3,title.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            update.setText(title);
                        });
                    }
                    sidebarAction(menu,management,tr("Настройки сессии","Session settings"),R.drawable.sidebar_phosphor_sliders_horizontal,()->editSession(p));
                }else{
                    if(desktopUi!=null){
                        TextView openDesktop=sidebarTransition(menu,actions,tr("Открыть рабочий стол","Open desktop"),R.drawable.sidebar_phosphor_desktop,()->selectedAction(p,()->desktopUi.openExisting()));
                        menu.track(()->openDesktop.setVisibility(liveFor(p)!=null&&liveFor(p).isRunning()&&desktopUi.running(p)&&!(liveFor(p)==activity.getCurrentSession()&&desktopUi.showing())?View.VISIBLE:View.GONE));
                        TextView stop=menu.action(actions,tr("Остановить рабочий стол","Stop desktop"),R.drawable.sidebar_phosphor_stop_circle,()->desktopUi.stopDesktop(p));
                        stop.setTag("sidebar-desktop-stop-"+p.id);DesktopStopAction stopAction=new DesktopStopAction(stop);
                        menu.track(()->stopAction.update(desktopUi.stopping(p),desktopUi.usesDesktop(p),desktopUi.owns(p),desktopUi.ownerCount(p)));
                    }
                    LinearLayout environment=menu.group(actions,tr("Окружение","Environment"),"environment");
                    sidebarAction(menu,environment,tr("Файлы окружения","Environment files"),R.drawable.sidebar_phosphor_folder_open,()->showFileBrowser(p,p.directory,null));
                    sidebarAction(menu,environment,tr("Программы","Programs"),R.drawable.sidebar_phosphor_squares_four,()->selectedAction(p,()->desktopUi.openPrograms()));
                    sidebarAction(menu,environment,tr("Пакеты окружения","Environment packages"),R.drawable.sidebar_phosphor_package,()->showPackages(p));
                    sidebarAction(menu,environment,tr("Документация окружения","Environment documentation"),R.drawable.sidebar_phosphor_book_open,()->WorkspaceDocumentationUi.environment(activity,ProjectFiles.environment(p)));
                    LinearLayout management=menu.group(actions,tr("Управление сессией","Session management"),"session-management");
                    if(!WorkspaceStore.isBase(p))sidebarAction(menu,management,tr("Настройки сессии","Session settings"),R.drawable.sidebar_phosphor_sliders_horizontal,()->editSession(p));
                    sidebarAction(menu,management,tr("Настройки рабочего стола","Desktop settings"),R.drawable.sidebar_phosphor_gear,()->selectedAction(p,()->desktopUi.menu()));
                    if(SessionShell.hasCancellableStartup(p))sidebarAction(menu,management,WorkspaceText.tr("Отменить команды запуска"),R.drawable.sidebar_phosphor_x_circle,()->confirmCancelStartup(p));
                }
            }
            menu.action(agent?tr("Создать чат","Create chat"):tr("Создать сессию","Create session"),R.drawable.sidebar_phosphor_plus_circle,()->{if(agent)createAgentChat();else editSession(null);});
        }
        menu.section("servers",tr("Серверы","Servers"),R.drawable.workspace_server_info);menu.action(tr("Сервер + Agent","Server + Agent"),R.drawable.workspace_terminal,()->show(Screen.SERVERS,true));
        for(java.util.Map.Entry<String,String> entry:servers.sidebarEntries().entrySet())menu.action(entry.getValue(),R.drawable.workspace_terminal,()->{show(Screen.SERVERS,true);servers.openProfile(entry.getKey());});
        menu.action(tr("Создать SSH • сервер","Create SSH • server"),R.drawable.workspace_plus,()->editSession(null,true,"ssh","codex"));
        menu.section("app",tr("Приложение","Application"),R.drawable.sidebar_phosphor_app_window);
        menu.overlayAction(tr("История поля ввода","Input history"),R.drawable.sidebar_phosphor_clock_counter_clockwise,()->openLibraryWindow(-1));
        menu.overlayAction(tr("Команды","Commands"),R.drawable.sidebar_phosphor_terminal_window,()->openLibrary(0));
        menu.overlayAction("Aliases",R.drawable.sidebar_phosphor_code,()->openLibrary(1));
        menu.overlayAction(tr("Заметки","Notes"),R.drawable.sidebar_phosphor_note,()->openLibrary(2));
        menu.action("Arch Wiki",R.drawable.sidebar_phosphor_globe,()->WorkspaceDocumentationUi.wiki(activity));
        menu.action(tr("Общие настройки","General settings"),R.drawable.sidebar_phosphor_gear,this::globalSettings);
        menu.action(tr("Проверить обновление приложения","Check app update"),R.drawable.sidebar_phosphor_arrows_clockwise,()->WorkspaceUpdates.check(activity));
        menu.action(tr("О приложении","About"),R.drawable.sidebar_phosphor_info,()->activity.startActivity(new android.content.Intent(activity,SettingsActivity.class)));
        menu.footer(com.termux.BuildConfig.VERSION_NAME);return menu;
    }
    private AlertDialog libraryWindow;
    private FrameLayout libraryContent;
    private WorkspaceGlass.Kind libraryGlass;
    private int libraryWindowSection=-2;
    private void openLibrary(int section){openLibraryWindow(section);}
    private void openLibraryWindow(int section){
        closeLibraryWindow();
        libraryGlass=WorkspaceGlass.menuKind(activity);
        libraryWindowSection=section;if(section>=0){librarySection=section;aliasesSelected=section==1;query=libraryQueries[section];}
        libraryContent=new FrameLayout(activity);libraryContent.setTag("library-sheet-content");
        String title=section<0?tr("История поля ввода","Input history"):section==2?tr("Заметки","Notes"):section==1?"Aliases":tr("Команды","Commands");
        AlertDialog dialog=WorkspaceDialogs.builder(activity).setView(libraryContent).create();libraryWindow=dialog;
        AgentLaunchForm.title(dialog,title,false,true);dialog.setOnDismissListener(d->libraryClosed(dialog));
        WorkspaceDialogs.centerLibrary(dialog);renderLibraryWindow();libraryContent.setMinimumHeight(libraryHeight());dialog.show();WorkspaceDialogs.editorWindow(dialog);resizeLibraryWindow();
        dialog.getWindow().getDecorView().addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->resizeLibraryWindow());
    }
    private void showLibraryEditor(AlertDialog dialog){if(libraryWindow!=null)WorkspaceDialogs.centerLibrary(dialog);dialog.show();WorkspaceDialogs.editorWindow(dialog);}
    private void closeLibraryWindow(){AlertDialog old=libraryWindow;if(old==null)return;libraryClosed(old);old.dismiss();}
    private void libraryClosed(AlertDialog dialog){if(libraryWindow!=dialog)return;if(libraryWindowSection>=0)libraryQueries[libraryWindowSection]=query;libraryWindow=null;libraryContent=null;libraryWindowSection=-2;libraryGlass=null;commandResults=null;noteResults=null;}
    private int libraryHeight(){android.graphics.Rect frame=new android.graphics.Rect();activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(frame);int available=frame.height()>0?frame.height():activity.getResources().getDisplayMetrics().heightPixels;return Math.max(dp(160),Math.min(Math.round(activity.getResources().getDisplayMetrics().heightPixels*.7f),available-dp(100)));}
    private void resizeLibraryWindow(){if(libraryWindow==null||libraryContent==null)return;int height=libraryHeight();if(libraryContent.getMinimumHeight()!=height)libraryContent.setMinimumHeight(height);ViewGroup.LayoutParams p=libraryContent.getLayoutParams();if(p!=null&&p.height!=height){p.height=height;libraryContent.setLayoutParams(p);}}
    private void renderLibraryWindow(){
        if(libraryContent==null)return;libraryContent.removeAllViews();commandResults=null;noteResults=null;
        LinearLayout body=column();body.setPadding(dp(16),0,dp(16),dp(12));AdaptiveWorkspaceLayout viewport=new AdaptiveWorkspaceLayout(activity);viewport.addView(body);libraryContent.addView(viewport,new FrameLayout.LayoutParams(-1,-1));
        if(libraryWindowSection<0){home(body);return;}
        EditText search=field(librarySection==2?tr("Поиск заметок","Search notes"):librarySection==1?tr("Поиск aliases","Search aliases"):tr("Поиск команд","Search commands"),query,false);search.setMinHeight(dp(48));search.setContentDescription(tr("Поиск в библиотеке","Search library"));body.addView(search);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();libraryQueries[librarySection]=query;renderLibraryResults();}});commands(body);
    }
    private void renderNavigation() {
        navigation.removeAllViews();navigation.setVisibility(View.GONE);
    }

    private List<TermuxSession> live() {
        TermuxService service = activity.getTermuxService();
        return service == null ? Collections.emptyList() : new ArrayList<>(service.getTermuxSessions());
    }
    private TerminalSession liveFor(WorkspaceStore.Session profile) {
        for (TermuxSession t : live()) {TerminalSession terminal=t.getTerminalSession();if (terminal.mHandle.equals(profile.handle)&&((!profile.agentStopV1&&!profile.codexRunV4&&!terminal.hasWorkspaceRunBinding())||terminal.matchesWorkspaceRun(profile.id,workspaceRunId(profile)))) return terminal;}
        return null;
    }
    private static String workspaceRunId(WorkspaceStore.Session p){return p.geminiAgent?p.geminiSocketId:p.claudeAgent?p.claudeSocketId:p.aiAgent.equals("opencode")?p.aiSocketId:p.codexSocketId;}
    private File providerSocket(WorkspaceStore.Session p){return p.geminiAgent?new File(GeminiCli.directory(activity.getFilesDir()),p.geminiSocketId+".sock"):p.claudeAgent?new File(ClaudeCode.directory(activity.getFilesDir()),p.claudeSocketId+".sock"):p.aiAgent.equals("opencode")?AiAgents.socket(activity.getFilesDir(),p):null;}
    private WorkspaceStore.Session profileFor(TerminalSession terminal){
        if(terminal==null)return null;
        if(!terminal.hasWorkspaceRunBinding()){WorkspaceStore.Session legacy=null;for(WorkspaceStore.Session candidate:store.sessions)if(!candidate.agentStopV1&&!candidate.codexRunV4&&terminal.mHandle.equals(candidate.handle)){if(legacy!=null)return null;legacy=candidate;}return legacy;}
        WorkspaceStore.Session found=null;
        for(WorkspaceStore.Session candidate:store.sessions)if(terminal.mHandle.equals(candidate.handle)&&terminal.matchesWorkspaceRun(candidate.id,workspaceRunId(candidate))){if(found!=null)return null;found=candidate;}
        return found;
    }
    private void leaveAgentInputIdle() {
        // Navigation must not activate either input. Explicit taps and the
        // interactive-input button still request focus normally.
        terminalInput.clearFocus();
        header.setFocusableInTouchMode(true);header.requestFocus();
        ((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE))
            .hideSoftInputFromWindow(terminalInput.getWindowToken(),0);
    }
    private void syncTerminalInput() {
        TerminalSession current=activity.getCurrentSession();
        String handle=current==null?null:current.mHandle;
        if(!java.util.Objects.equals(handle,terminalInputHandle)) {
            geminiInputDispatch.cancel();
            if(terminalInputHandle!=null){terminalDrafts.put(terminalInputHandle,new InputDraft(terminalInput));terminalInputModes.put(terminalInputHandle,new int[]{interactiveInput?1:0,toolbarVisibility});}
            terminalInputHandle=handle;
            int[] mode=terminalInputModes.get(handle);
            if(mode!=null){interactiveInput=mode[0]!=0;toolbarVisibility=mode[1];activity.getTerminalView().setSoftKeyboardInputEnabled(interactiveInput);if(screen==Screen.TERMINAL&&(desktopUi==null||!desktopUi.showing()))activity.getTerminalToolbarViewPager().setVisibility(toolbarVisibility);}
            WorkspaceStore.Session selected=profileFor(current);
            if(selected!=null&&(selected.environment.equals("codex")||selected.claudeAgent||selected.geminiAgent||!selected.aiAgent.isEmpty()))leaveAgentInputIdle();
            InputDraft draft=terminalDrafts.get(handle);
            terminalInput.clearComposingText();terminalInput.setText(draft==null?"":draft.text);
            if(draft!=null) terminalInput.setSelection(Math.max(0,Math.min(draft.start,terminalInput.length())),Math.max(0,Math.min(draft.end,terminalInput.length())));
        } else {updateAgentComposer();return;}
        updateAgentComposer();
        if(activity.getTermuxService()!=null) {
            Set<String> handles=new java.util.HashSet<>();
            for(TermuxSession session:live()) handles.add(session.getTerminalSession().mHandle);
            terminalDrafts.keySet().retainAll(handles);terminalInputModes.keySet().retainAll(handles);
        }
        if(terminalInput.hasFocus())((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(terminalInput);
    }
    private void renderTabs() {
        glass.synchronizeBackdrop();
        if(sidebar!=null)sidebar.refreshSessions();
        for(WorkspaceFileBrowser b:new ArrayList<>(fileBrowsers))if(b.projectPanel!=null&&!b.projectPanel.owns())b.close();
        syncTerminalInput();if(agentChatUi!=null)agentChatUi.sync();if(desktopUi!=null)desktopUi.sync(); updateActivityLine(); renderCodexStatus(); tabs.removeAllViews();
        activity.findViewById(R.id.workspace_tab_scroll).setVisibility(View.GONE);
        boolean chat=agentChatUi!=null&&agentChatUi.terminalAvailable();
        activity.findViewById(R.id.workspace_terminal_tools).setVisibility(View.GONE);
        activityLine.stopTarget(chat?agentStop:null);updateAgentComposer();updateActivityLine();

    }
    static void configureAgentOutput(TerminalSession session,WorkspaceStore.Session profile) {
        boolean framed=profile!=null&&(profile.geminiAgent||profile.aiAgent.equals("opencode"));
        session.setPreserveTranscriptScroll(framed);
        session.setSynchronizedFramesEnabled(framed);
        session.setStableResizeEnabled(profile!=null&&profile.aiAgent.equals("opencode"));
    }
    static int sessionIcon(WorkspaceStore.Session p){return p!=null&&(p.environment.equals("codex")||p.claudeAgent||p.geminiAgent||!p.aiAgent.isEmpty())?R.drawable.workspace_ai_agent:R.drawable.workspace_terminal;}
    private TextView sessionStackItem(String label,boolean active,int icon,Runnable click){
        TextView item=new TextView(activity);item.setText(label);item.setTextSize(14);item.setTextColor(active?WorkspaceDialogs.BG:TEXT);item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);item.setPadding(dp(13),dp(8),dp(13),dp(8));item.setMinHeight(dp(48));item.setMaxLines(3);item.setEllipsize(TextUtils.TruncateAt.END);item.setSelected(active);
        item.setBackground(WorkspaceRipple.background(activity,shape(active?ACCENT:PANEL,active?ACCENT:BORDER,12),12));
        Drawable image=WorkspaceIconButton.menuTile(activity,icon,28,18);item.setCompoundDrawables(image,null,null,null);item.setCompoundDrawablePadding(dp(8));item.setOnClickListener(v->click.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);item.setLayoutParams(lp);return item;
    }
    private TextView sessionSettingsButton(String title,boolean active,Runnable click){
        TextView settings=button("",false,click);settings.setMinHeight(0);settings.setMinWidth(0);settings.setPadding(dp(8),dp(8),dp(8),dp(8));
        ((WorkspaceIconButton)settings).setTile(R.drawable.workspace_settings,26);
        settings.setBackground(WorkspaceRipple.background(activity,shape(Color.TRANSPARENT,Color.TRANSPARENT,12),12));settings.setContentDescription(tr("Меню сессии: ","Session menu: ")+title);return settings;
    }
    private android.widget.PopupWindow showSessionStack(View anchor) {
        LinearLayout body=column();body.setPadding(dp(8),dp(8),dp(8),dp(8));body.setBackground(shape(PANEL,BORDER,14));
        TextView heading=text(WorkspaceText.tr("Открытые сессии"),14,TEXT);heading.setPadding(dp(6),dp(4),dp(6),dp(10));
        ScrollView scroll=new ScrollView(activity);LinearLayout list=column();scroll.addView(list);
        android.widget.PopupWindow popup=new android.widget.PopupWindow(body,Math.min(dp(340),activity.getResources().getDisplayMetrics().widthPixels-dp(24)),-2,true);
        popup.setBackgroundDrawable(shape(PANEL,BORDER,14));popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        TextView create=sessionStackItem(WorkspaceText.tr("Создать новую сессию"),false,R.drawable.workspace_plus,()->{popup.dismiss();editSession(null);});
        create.setContentDescription(WorkspaceText.tr("Создать новую сессию"));create.setTag("session-stack-create");list.addView(create);
        list.addView(heading);
        for(TermuxSession ts:live()) {
            TerminalSession terminal=ts.getTerminalSession();WorkspaceStore.Session profile=profileFor(terminal);
            String title=terminal.mSessionName==null?"Bash":terminal.mSessionName;
            String info=profile==null?"":ProjectFiles.environmentLabel(profile)+" · "+compact(profile.directory);
            boolean active=activity.getCurrentSession()==terminal;
            TextView item=sessionStackItem(title+(active?"  ✓":"")+"\n"+info,active,sessionIcon(profile),()->{popup.dismiss();activity.getTermuxTerminalSessionClient().setCurrentSession(terminal);show(Screen.TERMINAL,false);});
            item.setTag("session-stack-"+terminal.mHandle);item.setContentDescription(WorkspaceText.tr("Сессия ")+title+" · "+info);
            FrameLayout frame=new FrameLayout(activity);frame.setLayoutParams(item.getLayoutParams());item.setPadding(item.getPaddingLeft(),item.getPaddingTop(),dp(52),item.getPaddingBottom());frame.addView(item,new FrameLayout.LayoutParams(-1,-2));
            TextView settings=sessionSettingsButton(title,active,()->{popup.dismiss();if(profile!=null)sessionMenu(profile,true);});settings.setTag("session-stack-settings-"+terminal.mHandle);settings.setEnabled(profile!=null);
            frame.addView(settings,new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.END|Gravity.CENTER_VERTICAL));list.addView(frame);
        }

        if(live().isEmpty())list.addView(text(WorkspaceText.tr("Нет открытых сессий. Создайте новую сессию."),13,MUTED));
        body.addView(scroll,new LinearLayout.LayoutParams(-1,Math.min(dp(360),Math.max(dp(140),dp(86)+(live().size())*dp(76)))));
        body.addView(text(tr("Шестерёнка — меню сессии","Gear — session menu"),12,MUTED));
        View cancel=tabs.findViewWithTag("cancel-startup");if(cancel!=null){cancel.setVisibility(View.INVISIBLE);popup.setOnDismissListener(()->cancel.setVisibility(View.VISIBLE));}
        popup.showAsDropDown(anchor,0,dp(4));return popup;
    }
    private void showCurrentPackages() {

        TerminalSession terminal=activity.getCurrentSession();WorkspaceStore.Session profile=terminal==null?null:profileFor(terminal);
        if(profile==null){activity.showToast(WorkspaceText.tr("Сначала откройте сессию"),false);return;}
        showPackages(profile);
    }
    private void showProjectFiles(){showProjectFiles(null);}
    private void showProjectFiles(WorkspaceSidebar origin) {

        TerminalSession terminal=activity.getCurrentSession();WorkspaceStore.Session profile=terminal==null?null:profileFor(terminal);
        if(profile==null){activity.showToast(WorkspaceText.tr("Сначала откройте сессию"),false);return;}
        showProjectFiles(profile,origin);
    }
    private void showProjectFiles(WorkspaceStore.Session profile,WorkspaceSidebar origin){
        TerminalSession terminal=liveFor(profile);
        String directory=profile.directory;
        if(profile.environment.equals("codex")&&terminal!=null&&terminal.isRunning()){
            CodexStatus status=codexStatuses.get(profile.id);
            if(status!=null&&status.error.isEmpty()&&status.cwd.startsWith("/"))directory=status.cwd;
            else activity.showToast(tr("Каталог действующего процесса не подтверждён. Открывается каталог из настроек следующего запуска.","The running process directory is unconfirmed. Opening the next-launch directory."),true);
        }
        if(isAgent(profile)){
            WorkspaceFileBrowser browser=new WorkspaceFileBrowser(activity,profile,directory,null);
            browser.projectPanel=new AgentProjectPanel(activity,profile,directory,terminal!=null&&terminal==activity.getCurrentSession()&&agentChatUi!=null&&agentChatUi.showing()?agentChatUi.projectSource():new OfflineProjectChat(activity,profile));
            browser.setOnClosed(()->{fileBrowsers.remove(browser);if(origin!=null)origin.resume();});fileBrowsers.add(browser);if(origin!=null)origin.suspend();try{browser.show();}catch(RuntimeException failed){browser.close();throw failed;}
        }else showFileBrowser(profile,directory,null);
    }
    private void showFileBrowser(WorkspaceStore.Session profile,String path,WorkspaceFileBrowser.DirectoryChoice choice){
        WorkspaceFileBrowser browser=new WorkspaceFileBrowser(activity,profile,path,choice);browser.setOnClosed(()->fileBrowsers.remove(browser));fileBrowsers.add(browser);browser.show();
    }
    private void renderContent() {
        if(libraryWindow!=null){renderLibraryWindow();return;}
        if (screen == Screen.TERMINAL) {
            content.setVisibility(View.GONE);activity.getDrawer().setVisibility(View.VISIBLE);
            return;
        }
        commandResults = null; noteResults = null;
        content.removeAllViews();
        LinearLayout body = column(); body.setPadding(dp(16), 0, dp(16), dp(12));
        if (screen == Screen.SERVERS) {
            content.addView(body, new FrameLayout.LayoutParams(-1,-1)); servers.attach(body); return;
        }
        if (screen == Screen.HOME || screen == Screen.COMMANDS) {
            AdaptiveWorkspaceLayout viewport = new AdaptiveWorkspaceLayout(activity);
            viewport.setContentDescription(WorkspaceText.tr("Адаптивная область списков"));
            viewport.addView(body); content.addView(viewport, new android.widget.FrameLayout.LayoutParams(-1, -1));
            if (screen == Screen.HOME) home(body); else commands(body);
        } else {
            ScrollView scroll = new ScrollView(activity); scroll.setFillViewport(true);
            if (screen == Screen.SETTINGS) scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(body); content.addView(scroll);
            if(screen==Screen.SETTINGS)settingsPage(body);else sessions(body);
        }
    }

    private void home(LinearLayout body) {
        TextView clear = button(WorkspaceText.tr("Очистить"), false, () -> {
            if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Журнал недоступен для записи"), true); return; }
            confirm(tr("Очистить историю поля ввода?", "Clear input history?"), () -> { store.clearRecentCommands(); renderContent(); });
        });
        clear.setTag("input-history-clear");clear.setEnabled(!store.recentCommands.isEmpty());
        clear.setAlpha(clear.isEnabled()?1f:.5f);clear.setTextColor(ACCENT);
        // Keep the explanation and compact clear action in one vertically centered row.
        LinearLayout historyActions=row();historyActions.setPadding(0,0,0,dp(10));historyActions.setMinimumHeight(dp(58));
        TextView historyDescription=text(tr("История отправки в терминал и чат агента","History of submissions to the terminal and agent chat"),13,MUTED);historyDescription.setTag("input-history-description");historyDescription.setPadding(0,0,dp(8),0);
        historyActions.addView(historyDescription,new LinearLayout.LayoutParams(0,-2,1));
        historyActions.addView(clear,new LinearLayout.LayoutParams(-2,-2));body.addView(historyActions);
        EditText search = field(WorkspaceText.tr("Поиск по журналу"), journalQuery, false);
        search.setContentDescription(WorkspaceText.tr("Поиск по журналу"));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, -2);
        search.setMinHeight(dp(48)); searchParams.setMargins(0, 0, 0, dp(12)); body.addView(search, searchParams);
        ScrollView journal = new WorkspacePanelScrollView(activity);
        journal.setBackground(shape(PANEL, BORDER, 16)); journal.setClipToOutline(true);
        journal.setContentDescription(WorkspaceText.tr("Журнал последних 50 команд"));
        LinearLayout entries = column(); entries.setPadding(dp(12), dp(12), dp(12), dp(12));
        journal.addView(entries); body.addView(journal, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView count = text("", 11, MUTED); count.setPadding(0, dp(8), 0, 0); body.addView(count);
        renderJournal(entries, count);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int after) {
                journalQuery = s.toString(); renderJournal(entries, count); journal.scrollTo(0, 0);
            }
            public void afterTextChanged(Editable s) {}
        });
    }
    private void renderJournal(LinearLayout entries, TextView count) {
        entries.removeAllViews(); int shown = 0;
        if (store.recentCommands.isEmpty()) {
            entries.addView(text(tr("История пока пуста","History is empty"), 16, TEXT));
            TextView hint = text(tr("Здесь появятся записи, отправленные из поля ввода в терминал или чат агента","Entries sent from the input field to the terminal or agent chat will appear here"), 13, MUTED);
            hint.setPadding(0, dp(8), 0, 0); entries.addView(hint);
        }
        for (WorkspaceStore.RecentCommand recent : store.recentCommands) {
            if (!recent.command.toLowerCase(java.util.Locale.ROOT).contains(journalQuery.toLowerCase(java.util.Locale.ROOT))) continue;
            shown++;
            LinearLayout card = card(entries); card.setBackground(shape(WorkspaceDialogs.BG, BORDER, 12));
            LinearLayout labels = column(); TextView entry = text(recent.command, 13, TEXT);
            entry.setTypeface(Typeface.MONOSPACE); labels.addView(entry);
            String time = recent.sentAt > 0 ? new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date(recent.sentAt)) : WorkspaceText.tr("Ранее");
            TextView timestamp = text(time, 11, MUTED); timestamp.setPadding(0, dp(6), 0, 0); labels.addView(timestamp);
            Runnable insert = () -> recentMenu(recent);
            entry.setOnClickListener(v -> insert.run());
            labels.setOnClickListener(v -> insert.run()); card.setOnClickListener(v -> insert.run());
            card.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        }
        if (shown == 0 && !store.recentCommands.isEmpty()) entries.addView(text(WorkspaceText.tr("Ничего не найдено"), 14, MUTED));
        count.setText(store.recentCommands.size() + " / " + WorkspaceStore.MAX_RECENT_COMMANDS
            + (journalQuery.isEmpty() ? "" : WorkspaceText.tr(" · найдено: ") + shown));
    }
    private void recentMenu(WorkspaceStore.RecentCommand recent) {
        hideDialogKeyboard();
        LinearLayout body = previewBody(recent.command, true);
        TextView time = text(recent.sentAt > 0 ? new java.text.SimpleDateFormat("dd.MM · HH:mm", java.util.Locale.getDefault())
            .format(new java.util.Date(recent.sentAt)) : WorkspaceText.tr("Ранее"), 12, MUTED);
        time.setPadding(0, 0, 0, dp(10)); body.addView(time, 0);
        AlertDialog dialog = WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Недавняя команда"))
            .setView(formScroll(body)).setPositiveButton(WorkspaceText.tr("Закрыть"), null).create();
        previewAction(body, WorkspaceText.tr("Вставить в терминал"), R.drawable.workspace_commands, () -> {
            dialog.dismiss(); WorkspaceStore.Command command = new WorkspaceStore.Command(); command.command = recent.command; insertCommand(command);
        });
        previewAction(body, WorkspaceText.tr("Сохранить в команды"), R.drawable.workspace_save, () -> { dialog.dismiss(); editCommand(null, recent.command); });
        previewAction(body, WorkspaceText.tr("Скопировать"), R.drawable.workspace_copy, () -> {
            ((android.content.ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(android.content.ClipData.newPlainText(WorkspaceText.tr("Команда"), recent.command));
            dialog.dismiss(); activity.showToast(WorkspaceText.tr("Команда скопирована"), false);
        });
        dialog.show();
    }
    private void hideDialogKeyboard() {
        ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
            .hideSoftInputFromWindow(content.getWindowToken(), 0);
    }
    private LinearLayout previewBody(String value, boolean code) {
        return previewBody(value, code, false);
    }
    private LinearLayout previewBody(String value, boolean code, boolean glass) {
        LinearLayout body = column(); ScrollView pane = new ScrollView(activity); pane.setFillViewport(true);
        pane.setContentDescription(code ? WorkspaceText.tr("Полный текст команды") : WorkspaceText.tr("Полный текст заметки"));
        pane.setBackground(shape(glass ? 0x66232426 : 0xff232426, BORDER, 12)); pane.setClipToOutline(true);
        TextView full = text(value, 14, TEXT); full.setPadding(dp(14), dp(14), dp(14), dp(14));
        full.setTextIsSelectable(true); if (code) full.setTypeface(Typeface.MONOSPACE);
        pane.addView(full); pane.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(event.getActionMasked() != MotionEvent.ACTION_UP
                && event.getActionMasked() != MotionEvent.ACTION_CANCEL); return false;
        });
        int available = activity.getResources().getDisplayMetrics().heightPixels;
        int height = Math.min(dp(240), Math.max(dp(96), available / 3));
        body.addView(pane, new LinearLayout.LayoutParams(-1, height)); return body;
    }
    private void previewAction(LinearLayout body, String label, int icon, Runnable click) {
        TextView action = WorkspaceDialogs.action(activity, label, icon);
        boolean fromSidebar=libraryGlass==WorkspaceGlass.Kind.FLUTED||WorkspaceGlass.menuKind(activity)==WorkspaceGlass.Kind.FLUTED;
        action.setOnClickListener(v -> {if(fromSidebar)WorkspaceGlass.fromSidebar(activity,click);else click.run();}); LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(10); body.addView(action, params);
    }
    private void previewMetadata(LinearLayout body, String category, boolean favorite) {
        TextView label = text(category + (favorite ? "   ★" : ""), 12, favorite ? ACCENT : MUTED);
        label.setPadding(0, 0, 0, dp(12)); body.addView(label, 0);
    }
    private void openCommand(WorkspaceStore.Command command) {
        hideDialogKeyboard(); LinearLayout body = previewBody(command.command, true);
        previewMetadata(body, command.category, command.favorite);
        AlertDialog dialog = WorkspaceDialogs.builder(activity).glass(libraryGlass).setTitle(command.name)
            .setView(formScroll(body)).setPositiveButton(WorkspaceText.tr("Закрыть"), null).create();
        previewAction(body, WorkspaceText.tr("Вставить в терминал"), R.drawable.workspace_commands, () -> { dialog.dismiss(); insertCommand(command); });
        previewAction(body,command.favorite?WorkspaceText.tr("Убрать из избранного"):WorkspaceText.tr("В избранное"),R.drawable.workspace_star,()->{
            if(!store.isWritable()){activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"),true);return;}command.favorite=!command.favorite;store.save();dialog.dismiss();renderContent();
        });
        previewAction(body,WorkspaceText.tr("Редактировать"),R.drawable.workspace_edit,()->{dialog.dismiss();editCommand(command);});
        previewAction(body,WorkspaceText.tr("Удалить"),R.drawable.workspace_delete,()->{
            if(!store.isWritable()){activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"),true);return;}dialog.dismiss();confirm(WorkspaceText.tr("Удалить команду «")+command.name+"»?",()->{store.commands.remove(command);store.save();renderContent();});
        });
        dialog.show();
    }
    private void chips(LinearLayout body, String[] options, String selected, java.util.function.Consumer<String> click) {
        HorizontalScrollView scroller = new HorizontalScrollView(activity); scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout items = row(); items.setPadding(0, dp(10), 0, dp(10));
        for (String option : options) {
            TextView chip = button(option, option.equals(selected), () -> click.accept(option));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMarginEnd(dp(8)); items.addView(chip, lp);
        }
        scroller.addView(items); body.addView(scroller);
    }
    private void searchSummary(LinearLayout body) {
        if (!query.isEmpty()) body.addView(button(WorkspaceText.tr("Поиск: ") + query + "  ×", false, () -> { query = ""; renderContent(); }));
    }
    private void commands(LinearLayout body) {
        if (!commandCategory.isEmpty() && !commandCategories().contains(commandCategory)) commandCategory = "";
        if (!noteCategory.isEmpty() && !noteCategories().contains(noteCategory)) noteCategory = "";
        if(!aliasCategory.isEmpty()&&!aliasCategories().contains(aliasCategory))aliasCategory="";
        commandResults=column();noteResults=column();
        if(librarySection==2){libraryFilters(body,true);noteResults=libraryPanel(body,WorkspaceText.tr("Список сохранённых заметок"));}
        else{aliasLibraryFilters(body);commandResults=libraryPanel(body,librarySection==1?tr("Список сохранённых aliases","Saved aliases list"):WorkspaceText.tr("Список сохранённых команд"));}
        renderLibraryResults();
    }
    private void renderLibraryResults() {
        if ((screen != Screen.COMMANDS && libraryWindowSection<0) || commandResults == null || noteResults == null) return;
        commandResults.removeAllViews(); noteResults.removeAllViews();
        int count = 0;
        if(librarySection==1){
            for(WorkspaceStore.Alias a:store.aliases)if((!aliasFavorites||a.favorite)&&(aliasCategory.isEmpty()||aliasCategory.equals(a.category))&&matches(a.name+" "+a.command+" "+a.category+" "+WorkspaceAliases.label(a.environment))){aliasCard(commandResults,a);count++;}
            if(count==0)empty(commandResults,tr("Aliases пока нет","No aliases yet"),tr("Нажмите +, чтобы создать alias, или измените фильтры.","Tap + to create an alias, or change the filters."));
        }else if(librarySection==0){
        for (WorkspaceStore.Command c : store.commands) {
            if ((!favorites || c.favorite) && (commandCategory.isEmpty() || commandCategory.equals(c.category))
                && matches(c.name + " " + c.command + " " + c.category)) { commandCard(commandResults, c); count++; }
        }
        if (count == 0) empty(commandResults, WorkspaceText.tr("Команд пока нет"), WorkspaceText.tr("Нажмите +, чтобы сохранить команду, или измените фильтры."));
        }
        count = 0;
        if(librarySection==2){for (WorkspaceStore.Note n : store.notes) {
            if ((!noteFavorites || n.favorite) && (noteCategory.isEmpty() || noteCategory.equals(n.category))
                && matches(n.name + " " + n.text + " " + n.category)) { noteCard(noteResults, n); count++; }
        }
        if (count == 0) empty(noteResults, WorkspaceText.tr("Заметок пока нет"), WorkspaceText.tr("Нажмите +, чтобы сохранить заметку, или измените фильтры."));}
    }
    private void libraryFilters(LinearLayout body, boolean notes) {
        if(!notes){aliasLibraryFilters(body);return;}
        LinearLayout line = row(); line.setPadding(0, dp(10), 0, dp(10));
        line.setContentDescription(notes ? WorkspaceText.tr("Фильтры заметок") : WorkspaceText.tr("Фильтры команд"));
        LinearLayout items = row();
        String all = notes ? WorkspaceText.tr("Все заметки") : WorkspaceText.tr("Все команды");
        for (String option : new String[]{all, WorkspaceText.tr("Избранное")}) {
            boolean active = (notes ? noteCategory : commandCategory).isEmpty() && (notes ? noteFavorites : favorites) == option.equals(WorkspaceText.tr("Избранное"));
            TextView chip = button(option, active, () -> {
                if (notes) { noteFavorites = option.equals(WorkspaceText.tr("Избранное")); noteCategory = ""; } else { favorites = option.equals(WorkspaceText.tr("Избранное")); commandCategory = ""; } renderContent();
            });
            chip.setSelected(active);
            compactFilter(chip);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1); params.setMarginEnd(dp(4)); items.addView(chip, params);
        }
        String selected = notes ? noteCategory : commandCategory;
        TextView category = button((selected.isEmpty() ? WorkspaceText.tr("Категории") : selected) + " ▾", !selected.isEmpty(), () -> {
            if (notes) chooseNoteCategory(); else chooseCommandCategory();
        });
        category.setContentDescription(notes ? WorkspaceText.tr("Фильтр категорий заметок") : WorkspaceText.tr("Фильтр категорий команд"));
        category.setSelected(!selected.isEmpty());
        compactFilter(category);
        items.addView(category, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(items, new LinearLayout.LayoutParams(0, -2, 1));
        TextView add = button("+", true, () -> { if (notes) editNote(null); else editCommand(null); });
        add.setContentDescription(notes ? WorkspaceText.tr("Новая заметка") : WorkspaceText.tr("Новая команда"));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(48), dp(48)); params.setMarginStart(dp(8));
        line.addView(add, params); body.addView(line);
    }
    private void newLibraryEntry(){if(librarySection==2)editNote(null);else if(librarySection==1)editAlias(null);else editCommand(null);}
    private void aliasLibraryFilters(LinearLayout body){
        boolean alias=librarySection==1;String selected=alias?aliasCategory:commandCategory;boolean favorite=alias?aliasFavorites:favorites;
        LinearLayout line=row();line.setPadding(0,dp(10),0,dp(10));line.setContentDescription(alias?tr("Фильтры aliases","Alias filters"):WorkspaceText.tr("Фильтры команд"));
        TextView all=button(alias?tr("Все Alias","All aliases"):WorkspaceText.tr("Все команды"),selected.isEmpty()&&!favorite,()->{if(alias){aliasCategory="";aliasFavorites=false;}else{commandCategory="";favorites=false;}renderContent();});
        TextView fav=button(WorkspaceText.tr("Избранное"),favorite,()->{if(alias){aliasCategory="";aliasFavorites=true;}else{commandCategory="";favorites=true;}renderContent();});
        TextView category=button((selected.isEmpty()?WorkspaceText.tr("Категории"):selected)+" ▾",!selected.isEmpty(),this::chooseLibraryCategory);category.setContentDescription(alias?tr("Категории aliases","Alias categories"):WorkspaceText.tr("Фильтр категорий команд"));
        for(TextView v:new TextView[]{all,fav,category}){compactFilter(v);line.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
        all.setSelected(selected.isEmpty()&&!favorite);fav.setSelected(favorite);category.setSelected(!selected.isEmpty());
        TextView add=button("+",true,this::newLibraryEntry);add.setContentDescription(alias?tr("Новый alias","New alias"):WorkspaceText.tr("Новая команда"));line.addView(add,new LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(line);
    }
    private List<String> aliasCategories(){Set<String> names=new LinkedHashSet<>();for(WorkspaceStore.Alias a:store.aliases)if(!a.category.isEmpty())names.add(a.category);return new ArrayList<>(names);}
    private void chooseLibraryCategory(){
        final boolean alias=librarySection==1;List<String> categories=alias?aliasCategories():commandCategories();List<String> labels=new ArrayList<>();labels.add(WorkspaceText.tr("Все категории"));labels.addAll(categories);
        WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Категории")).setItems(labels.toArray(new String[0]),(d,i)->{String value=i==0?"":labels.get(i);if(alias){aliasCategory=value;aliasFavorites=false;}else{commandCategory=value;favorites=false;}renderContent();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
    }
    private void aliasCard(LinearLayout parent,WorkspaceStore.Alias a){
        LinearLayout card=card(parent);card.setBackground(shape(WorkspaceDialogs.BG,BORDER,12));cardLabels(card,a.name,a.command,WorkspaceAliases.label(a.environment)+" · "+a.category+(a.favorite?"  ★":""),false);
        ((TextView)card.getChildAt(0)).setText("≋");card.setContentDescription("Alias "+a.name);card.setOnClickListener(v->openAlias(a,null));
    }
    private void openAlias(WorkspaceStore.Alias a,Runnable back){
        hideDialogKeyboard();LinearLayout body=previewBody(a.command,true);previewMetadata(body,WorkspaceAliases.label(a.environment)+" · "+a.category,a.favorite);
        body.addView(text(tr("Будет автоматически доступен в новых терминальных сессиях выбранного окружения.","Automatically available in new terminal sessions of the selected environment."),12,MUTED));
        AlertDialog dialog=WorkspaceDialogs.builder(activity).setTitle(a.name).setView(formScroll(body)).setPositiveButton(WorkspaceText.tr(back==null?"Закрыть":"Назад"),(d,w)->{if(back!=null)back.run();}).create();
        dialog.setOnCancelListener(d->{if(back!=null)back.run();});
        previewAction(body,WorkspaceText.tr("Вставить в сессию"),R.drawable.workspace_commands,()->{dialog.dismiss();insertAlias(a);});
        previewAction(body,a.favorite?WorkspaceText.tr("Убрать из избранного"):WorkspaceText.tr("В избранное"),R.drawable.workspace_star,()->{if(!store.isWritable()||ALIAS_BUSY.get())return;a.favorite=!a.favorite;store.save();dialog.dismiss();renderContent();});
        previewAction(body,WorkspaceText.tr("Редактировать"),R.drawable.workspace_edit,()->{dialog.dismiss();editAlias(a);});
        previewAction(body,WorkspaceText.tr("Удалить"),R.drawable.workspace_delete,()->{dialog.dismiss();confirm(tr("Удалить alias «","Delete alias “")+a.name+"»?\n\n"+(a.environment.equals("termux")?tr("Перезапустите вкладку после удаления Alias","Restart the tab after deleting the alias"):tr("Alias будет удалён из окружения. Чтобы он перестал работать в уже открытом терминале, закройте эту сессию и откройте её заново.","The alias will be removed from the environment. To stop using the already loaded alias in an open terminal, close that session and open it again.")),()->changeAlias(a,null,null,null));});dialog.show();
    }
    private void insertAlias(WorkspaceStore.Alias a){
        TerminalSession current=activity.getCurrentSession();WorkspaceStore.Session profile=current==null?null:profileFor(current);
        String env=profile==null?"termux":!WorkspaceEnvironments.alias(profile).isEmpty()?WorkspaceEnvironments.alias(profile):profile.environment.equals("legacy")?"termux":profile.environment;
        if(profile!=null&&!AgentPreparation.agent(profile).isEmpty()||!a.environment.equals(env)||current==null||!current.isRunning()){
            activity.showToast(tr("Выберите работающую терминальную сессию окружения ","Select a running terminal session in ")+WorkspaceAliases.label(a.environment),true);return;}
        WorkspaceStore.Command value=new WorkspaceStore.Command();value.command=a.name;insertIntoCurrent(value);
    }
    private void editAlias(WorkspaceStore.Alias existing){
        if(!store.isWritable()||ALIAS_BUSY.get()){activity.showToast(tr("Сохранение aliases пока недоступно","Alias changes are currently unavailable"),true);return;}
        WorkspaceStore.Alias draft=existing==null?new WorkspaceStore.Alias():existing.copy();if(existing==null)draft.category=WorkspaceText.tr("Общее");
        List<WorkspaceEnvironments.Choice> choices=WorkspaceAliases.installed(WorkspaceEnvironments.choices());
        LinearLayout form=column();EditText name=labeled(form,tr("Имя","Name"),draft.name,false);name.setContentDescription(tr("Имя alias","Alias name"));
        EditText command=labeled(form,WorkspaceText.tr("Команда"),draft.command,true);
        form.addView(text(tr("Окружение","Environment"),12,MUTED));TextView environment=button(WorkspaceAliases.label(draft.environment)+" ▾",false,()->{});form.addView(environment);
        TextView termuxHint=text(tr("Перезапустите вкладку для добавления Alias","Restart the tab to load the alias"),12,MUTED);form.addView(termuxHint);termuxHint.setVisibility(draft.environment.equals("termux")?View.VISIBLE:View.GONE);
        environment.setOnClickListener(v->{String[] labels=new String[choices.size()];int selected=-1;for(int i=0;i<labels.length;i++){WorkspaceEnvironments.Choice c=choices.get(i);labels[i]=c.label;if((c.alias.isEmpty()?"termux":c.alias).equals(draft.environment))selected=i;}
            WorkspaceDialogs.builder(activity).setTitle(tr("Окружение","Environment")).setSingleChoiceItems(labels,selected,(d,w)->{WorkspaceEnvironments.Choice c=choices.get(w);draft.environment=c.alias.isEmpty()?"termux":c.alias;environment.setText(c.label+" ▾");termuxHint.setVisibility(draft.environment.equals("termux")?View.VISIBLE:View.GONE);d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show();});
        EditText category=categoryField(form,draft.category,aliasCategories());
        CheckBox favorite=new CheckBox(activity);favorite.setText(WorkspaceText.tr("Добавить в избранное"));favorite.setTextColor(TEXT);favorite.setChecked(draft.favorite);form.addView(favorite);
        form.addView(text(tr("Будет автоматически доступен в новых терминальных сессиях выбранного окружения.","Automatically available in new terminal sessions of the selected environment."),12,MUTED));
        AlertDialog dialog=WorkspaceDialogs.builder(activity).setTitle(existing==null?tr("Новый alias","New alias"):tr("Редактировать alias","Edit alias")).setView(formScroll(form)).setPositiveButton(WorkspaceText.tr("Сохранить"),null).setNegativeButton(WorkspaceText.tr("Отмена"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{draft.favorite=favorite.isChecked();draft.name=name.getText().toString().trim();draft.command=command.getText().toString();draft.category=category.getText().toString().trim();if(draft.category.isEmpty())draft.category=WorkspaceText.tr("Общее");
            if(!WorkspaceAliases.validName(draft.name)){name.setError(tr("Имя: латинская буква или _, затем буквы, цифры, _ или -. До 64 символов.","Start with a letter or _, then letters, digits, _ or -. Up to 64 characters."));return;}
            if(!WorkspaceAliases.valid(draft)){command.setError(tr("Введите команду до 16 384 символов без NUL и CR.","Enter a command up to 16,384 characters without NUL or CR."));return;}
            WorkspaceStore.Alias collision=null;for(WorkspaceStore.Alias a:store.aliases)if(a!=existing&&a.environment.equals(draft.environment)&&a.name.equals(draft.name))collision=a;
            final WorkspaceStore.Alias replace=collision;Runnable save=()->changeAlias(existing,draft.copy(),replace,dialog);
            if(replace!=null)confirm(tr("Заменить существующий alias «","Replace existing alias “")+draft.name+"»?",save);else save.run();}));showLibraryEditor(dialog);
    }
    private void changeAlias(WorkspaceStore.Alias before,WorkspaceStore.Alias after,WorkspaceStore.Alias collision,AlertDialog editor){
        if(!store.isWritable()||!ALIAS_BUSY.compareAndSet(false,true))return;
        AlertDialog progress=WorkspaceDialogs.builder(activity).setMessage(after==null?tr("Удаление alias из окружения…","Removing alias from the environment…"):tr("Сохранение alias в окружении…","Saving alias in the environment…")).create();progress.setCancelable(false);progress.setCanceledOnTouchOutside(false);progress.show();
        reader.execute(()->{Exception failure=null;try{
            WorkspaceAliases.change(before,after,collision,(value,delete)->WorkspaceAliases.apply(activity,value,delete,""));
        }catch(Exception error){failure=error;}
        final Exception result=failure;activity.runOnUiThread(()->{ALIAS_BUSY.set(false);if(progress.isShowing())progress.dismiss();
            if(result!=null){if(!closed)WorkspaceDialogs.builder(activity).setTitle(after==null?tr("Alias не удалён","Alias was not removed"):tr("Alias не сохранён","Alias was not saved")).setMessage(tr("Проверьте наличие окружения, свободное место и права на файлы оболочки. Форма сохранена. Код: ","Check the environment, free storage and shell-file permissions. Your draft is retained. Code: ")+result.getMessage()).setPositiveButton("OK",null).show();return;}
            WorkspaceStore target=closed?new WorkspaceStore(activity,message->{}):store;
            if(before!=null)target.aliases.removeIf(a->a.id.equals(before.id));if(collision!=null)target.aliases.removeIf(a->a.id.equals(collision.id));if(after!=null)target.aliases.add(after);
            Runnable saved=()->{if(!closed){aliasesSelected=true;renderContent();boolean termux=(after==null?before:after).environment.equals("termux");activity.showToast(after==null?termux?tr("Перезапустите вкладку после удаления Alias","Restart the tab after deleting the alias"):tr("Alias удалён. Открытую сессию нужно закрыть и открыть заново.","Alias removed. Close and reopen any session that already loaded it."):termux?tr("Перезапустите вкладку для добавления Alias","Restart the tab to load the alias"):tr("Сохранено. Изменения доступны в новых сессиях окружения.","Saved. Changes are available in new environment sessions."),true);}};
            if(closed){target.save();target.close();}
            else if(editor!=null)saveForm(editor,editor.getWindow().getDecorView(),saved);
            else target.save(saved,()->activity.showToast(tr("Изменение в окружении выполнено, но библиотека не записана. Повторите сохранение; проверьте свободное место.","The environment change completed, but the library was not written. Retry saving; check free space."),true));
        });});
    }
    private void compactFilter(TextView filter) {
        filter.setPadding(dp(4), dp(8), dp(4), dp(8));
        filter.setMinWidth(0); filter.setMaxLines(2);
        filter.setEllipsize(TextUtils.TruncateAt.END);
    }
    private LinearLayout libraryPanel(LinearLayout body, String description) {
        ScrollView panel = new WorkspacePanelScrollView(activity);
        panel.setBackground(shape(PANEL, BORDER, 16)); panel.setClipToOutline(true); panel.setContentDescription(description);
        LinearLayout entries = column(); entries.setPadding(dp(12), dp(12), dp(12), dp(12));
        panel.addView(entries); body.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1)); return entries;
    }
    private List<String> noteCategories() {
        Set<String> names = new LinkedHashSet<>();
        for (WorkspaceStore.Note note : store.notes) if (!note.category.isEmpty()) names.add(note.category);
        return new ArrayList<>(names);
    }
    private void chooseNoteCategory() {
        List<String> categories = noteCategories();
        List<String> labels = new ArrayList<>(); labels.add(WorkspaceText.tr("Все категории")); labels.addAll(categories);
        int selected = noteCategory.isEmpty() ? 0 : categories.indexOf(noteCategory) + 1;
        WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Категории заметок"))
            .setSingleChoiceItems(labels.toArray(new String[0]), Math.max(0, selected), (dialog, which) -> {
                noteCategory = which == 0 ? "" : categories.get(which - 1); noteFavorites = false; dialog.dismiss(); renderContent();
            }).setNegativeButton(WorkspaceText.tr("Отмена"), null).show();
    }
    private void noteCard(LinearLayout parent, WorkspaceStore.Note note) {
        LinearLayout card = card(parent); card.setBackground(shape(WorkspaceDialogs.BG, BORDER, 12));
        cardLabels(card, note.name, note.text, note.category + (note.favorite ? "  ★" : ""), false);
        ((TextView) card.getChildAt(0)).setText("≡");
        card.setContentDescription(WorkspaceText.tr("Заметка ") + note.name); card.setOnClickListener(v -> openNote(note));

    }
    private void openNote(WorkspaceStore.Note note) {
        hideDialogKeyboard();LinearLayout body=previewBody(note.text,false);previewMetadata(body,note.category,note.favorite);
        AlertDialog dialog=WorkspaceDialogs.builder(activity).setTitle(note.name).setView(formScroll(body)).setPositiveButton(WorkspaceText.tr("Закрыть"),null).create();
        previewAction(body,note.favorite?WorkspaceText.tr("Убрать из избранного"):WorkspaceText.tr("В избранное"),R.drawable.workspace_star,()->{
            if(!store.isWritable()){activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"),true);return;}note.favorite=!note.favorite;store.save();dialog.dismiss();renderContent();
        });
        previewAction(body,WorkspaceText.tr("Редактировать"),R.drawable.workspace_edit,()->{dialog.dismiss();editNote(note);});
        previewAction(body,WorkspaceText.tr("Удалить"),R.drawable.workspace_delete,()->{
            if(!store.isWritable()){activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"),true);return;}dialog.dismiss();confirm(WorkspaceText.tr("Удалить заметку «")+note.name+"»?",()->{store.notes.remove(note);store.save();renderContent();});
        });dialog.show();
    }
    // Disable a form only while its immutable snapshot is awaiting the FIFO disk writer.
    // Failure keeps the live editor and its exact field values available for retry/copy.
    private void saveForm(AlertDialog dialog,View form,Runnable saved){
        if(Boolean.TRUE.equals(form.getTag(com.termux.R.id.workspace_save_pending)))return;
        form.setTag(com.termux.R.id.workspace_save_pending,Boolean.TRUE);
        java.util.IdentityHashMap<View,Boolean> enabled=new java.util.IdentityHashMap<>();
        java.util.ArrayList<View> pending=new java.util.ArrayList<>();pending.add(form);
        for(int i=0;i<pending.size();i++){View view=pending.get(i);enabled.put(view,view.isEnabled());view.setEnabled(false);if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int n=0;n<group.getChildCount();n++)pending.add(group.getChildAt(n));}}
        for(int button:new int[]{-1,-2,-3})if(dialog.getButton(button)!=null){View v=dialog.getButton(button);if(!enabled.containsKey(v))enabled.put(v,v.isEnabled());v.setEnabled(false);}
        dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false);
        store.save(()->{form.setTag(com.termux.R.id.workspace_save_pending,null);dialog.dismiss();saved.run();},()->{
            form.setTag(com.termux.R.id.workspace_save_pending,null);for(java.util.Map.Entry<View,Boolean> entry:enabled.entrySet())entry.getKey().setEnabled(entry.getValue());
            dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(true);
            if(!closed&&dialog.isShowing())WorkspaceDialogs.builder(activity).setTitle(tr("Не сохранено","Not saved")).setMessage(tr("Запись не подтверждена. Черновик остался в форме. Проверьте свободное место и доступ к хранилищу; затем повторите сохранение. До подтверждения не закрывайте форму.","The write was not confirmed. Your draft remains in the form. Check free space and storage access, then retry saving. Keep the form open until confirmed.")).setPositiveButton("OK",null).show();
        });
    }
    private void editNote(WorkspaceStore.Note existing) { editNote(existing, ""); }
    private void editNote(WorkspaceStore.Note existing, String initialText) {
        if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
        WorkspaceStore.Note draft = existing == null ? new WorkspaceStore.Note() : existing;
        if (existing == null) draft.text = initialText;
        LinearLayout form = column(); EditText name = labeled(form, WorkspaceText.tr("Название"), draft.name, false);
        EditText text = labeled(form, WorkspaceText.tr("Текст заметки"), draft.text, true);
        EditText category = categoryField(form,draft.category,noteCategories());
        CheckBox favorite = new CheckBox(activity); favorite.setText(WorkspaceText.tr("Добавить в избранное")); favorite.setTextColor(TEXT);
        favorite.setChecked(draft.favorite); form.addView(favorite);
        AlertDialog dialog = WorkspaceDialogs.builder(activity).setTitle(existing == null ? WorkspaceText.tr("Новая заметка") : WorkspaceText.tr("Редактировать заметку"))
            .setView(formScroll(form)).setPositiveButton(WorkspaceText.tr("Сохранить"), null).setNegativeButton(WorkspaceText.tr("Отмена"), null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (name.getText().toString().trim().isEmpty()) { name.setError(WorkspaceText.tr("Укажите название")); return; }
            if (text.getText().toString().trim().isEmpty()) { text.setError(WorkspaceText.tr("Укажите текст")); return; }
            draft.name = name.getText().toString().trim(); draft.text = text.getText().toString();
            draft.category = category.getText().toString().trim(); if (draft.category.isEmpty()) draft.category = WorkspaceText.tr("Общее");
            draft.favorite = favorite.isChecked(); if (existing == null && !store.notes.contains(draft)) store.notes.add(draft);
            saveForm(dialog,form,this::renderContent);
        })); showLibraryEditor(dialog);
    }
    private List<String> commandCategories() {
        Set<String> names = new LinkedHashSet<>();
        for (WorkspaceStore.Command command : store.commands) if (!command.category.isEmpty()) names.add(command.category);
        return new ArrayList<>(names);
    }
    private void chooseCommandCategory() {
        List<String> categories = commandCategories();
        List<String> labels = new ArrayList<>(); labels.add(WorkspaceText.tr("Все категории")); labels.addAll(categories);
        int selected = commandCategory.isEmpty() ? 0 : categories.indexOf(commandCategory) + 1;
        WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Категории команд"))
            .setSingleChoiceItems(labels.toArray(new String[0]), Math.max(0, selected), (dialog, which) -> {
                commandCategory = which == 0 ? "" : categories.get(which - 1); favorites = false;
                dialog.dismiss(); renderContent();
            }).setNegativeButton(WorkspaceText.tr("Отмена"), null).show();
    }
    private boolean matches(String value) { return value.toLowerCase(java.util.Locale.ROOT).contains(query.toLowerCase(java.util.Locale.ROOT)); }
    private List<WorkspaceStore.Session> sortedSessions() {
        List<WorkspaceStore.Session> result = new ArrayList<>(store.sessions);
        result.sort((a, b) -> Long.compare(b.updated, a.updated)); return result;
    }
    private void sessions(LinearLayout body) {
        chips(body, new String[]{WorkspaceText.tr("Активные"), WorkspaceText.tr("Пресеты")}, savedOnly ? WorkspaceText.tr("Пресеты") : WorkspaceText.tr("Активные"), value -> { savedOnly = value.equals(WorkspaceText.tr("Пресеты")); renderContent(); });
        searchSummary(body); int count = 0;
        for (WorkspaceStore.Session s : sortedSessions()) {
            if ((savedOnly ? s.saved : liveFor(s) != null) && matches(s.name + " " + s.directory + " " + android.text.TextUtils.join(" ", s.startupCommands()))) { sessionCard(body, s); count++; }
        }
        if (count == 0) empty(body, savedOnly ? WorkspaceText.tr("Пресетов запуска нет") : WorkspaceText.tr("Нет активных сессий"), WorkspaceText.tr("Создайте сессию или запустите сохранённую."));
        body.addView(button(WorkspaceText.tr("+  Новая сессия"), true, () -> editSession(null)));
    }
    private void empty(LinearLayout parent, String title, String subtitle) {
        LinearLayout card = column(); card.setPadding(dp(18), dp(24), dp(18), dp(24)); card.setBackground(shape(PANEL, BORDER, 16));
        card.addView(text(title, 16, TEXT)); TextView sub = text(subtitle, 13, MUTED); sub.setPadding(0, dp(8), 0, 0); card.addView(sub); parent.addView(card);
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = row(); card.setPadding(dp(12), dp(12), dp(8), dp(12)); card.setBackground(shape(PANEL, BORDER, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, dp(8)); parent.addView(card, lp); return card;
    }
    private void cardLabels(LinearLayout card, String title, String subtitle, String status, boolean terminal) {
        TextView icon = text(terminal ? ">_" : "$", 18, ACCENT); icon.setGravity(Gravity.CENTER); icon.setTypeface(Typeface.MONOSPACE);
        icon.setBackground(shape(WorkspaceDialogs.SURFACE, WorkspaceDialogs.LINE, 10)); LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(42), dp(48)); ilp.setMarginEnd(dp(12)); card.addView(icon, ilp);
        LinearLayout labels = column(); TextView name = text(title, 15, TEXT); name.setTypeface(null, Typeface.BOLD); name.setSingleLine(); name.setEllipsize(TextUtils.TruncateAt.END); labels.addView(name);
        TextView sub = text(subtitle, 11, MUTED); sub.setSingleLine(); sub.setEllipsize(TextUtils.TruncateAt.MIDDLE); sub.setPadding(0, dp(4), 0, dp(4)); labels.addView(sub);
        TextView state = text(status, 10, terminal ? ACCENT : MUTED); labels.addView(state);
        card.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void commandCard(LinearLayout parent, WorkspaceStore.Command c) {
        LinearLayout card = card(parent); card.setBackground(shape(WorkspaceDialogs.BG, BORDER, 12));
        cardLabels(card, c.name, c.command, c.category + (c.favorite ? "  ★" : ""), false);
        card.setOnClickListener(v -> openCommand(c));
        card.setContentDescription(WorkspaceText.tr("Команда ")+c.name);
    }
    private void sessionCard(LinearLayout parent, WorkspaceStore.Session s) {
        TerminalSession running = liveFor(s); boolean active = running != null && running.isRunning();
        LinearLayout card = card(parent); cardLabels(card, s.name, s.startupCommands().isEmpty() ? compact(s.directory) : android.text.TextUtils.join(" → ", s.startupCommands()), active ? WorkspaceText.tr("● Активна") : running != null ? WorkspaceText.tr("Завершена") : WorkspaceText.tr("Сохранена"), true);
        if (screen == Screen.HOME) card.setBackground(shape(WorkspaceDialogs.BG, BORDER, 12));
        card.setOnClickListener(v -> openSavedSession(s));
        TextView run = button(active ? "›" : "▷", false, () -> openSavedSession(s)); run.setContentDescription(active ? WorkspaceText.tr("Открыть ") + s.name : WorkspaceText.tr("Запустить ") + s.name); card.addView(run,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView more = button("⋮", false, () -> sessionMenu(s)); more.setContentDescription(WorkspaceText.tr("Действия с сессией ") + s.name); LinearLayout.LayoutParams moreParams=new LinearLayout.LayoutParams(dp(48),dp(48)); moreParams.setMarginStart(dp(8)); card.addView(more,moreParams);
    }
    private void openSavedSession(WorkspaceStore.Session profile) {
        if(!profile.environment.equals("codex")||liveFor(profile)!=null&&liveFor(profile).isRunning()){launch(profile);return;}
        LinearLayout body=column();body.addView(text(WorkspaceText.tr("Папка: ")+profile.directory,14,TEXT));body.addView(text(WorkspaceText.tr("Среда: ")+ProjectFiles.environmentLabel(profile),13,MUTED));
        body.addView(text(WorkspaceText.tr("Чат: ")+(profile.codexThreadName.isEmpty()?WorkspaceText.tr("Новый чат"):profile.codexThreadName),14,TEXT));
        body.addView(text(WorkspaceText.tr("Новый чат не заменяет прежнюю историю. Сохранение — по вашему выбору."),12,MUTED));
        WorkspaceDialogs.builder(activity).setTitle(profile.name).setView(body)
            .setPositiveButton(profile.codexChat.equals("id")?WorkspaceText.tr("Продолжить чат"):WorkspaceText.tr("Начать чат"),(d,w)->launch(profile))
            .setNeutralButton(WorkspaceText.tr("Новый чат"),(d,w)->{WorkspaceStore.Session next=profile.copy();next.name=profile.name;next.codexChat="new";next.codexThread="";next.codexThreadName="";next.codexSourceDirectory="";next.saved=false;next.initializeProjectGit=ProjectFiles.startsNewProjectGit(next);launchNew(next,true);})
            .setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
    }
    private void search() {
        EditText input = field(WorkspaceText.tr("Название, команда или каталог"), query, false);
        WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Поиск")).setView(input)
            .setPositiveButton(WorkspaceText.tr("Найти"), (d, which) -> { query = input.getText().toString().trim(); renderContent(); })
            .setNegativeButton(WorkspaceText.tr("Отмена"), null).show();
    }
    private EditText field(String hint, String value, boolean multiline) {
        EditText e = new EditText(activity); e.setHint(hint); e.setText(value); e.setTextColor(TEXT); e.setHintTextColor(MUTED); e.setTextSize(14);
        e.setPadding(dp(12), dp(10), dp(12), dp(10)); e.setBackground(shape(PANEL, BORDER, 10));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        WorkspaceDialogs.firstTouchEditor(e,this::prepareKeyboardWindow);
        e.setSingleLine(!multiline); if (multiline) { e.setMinLines(2); e.setMaxLines(6); e.setGravity(Gravity.TOP); }
        return e;
    }
    private EditText labeled(LinearLayout form, String label, String value, boolean multiline) {
        TextView title = text(label, 12, MUTED); title.setPadding(0, dp(12), 0, dp(6)); form.addView(title);
        EditText e = field(label, value, multiline); form.addView(e, new LinearLayout.LayoutParams(-1, -2)); return e;
    }
    private EditText categoryField(LinearLayout form,String value,List<String> categories){
        TextView title=text(WorkspaceText.tr("Категория"),12,MUTED);title.setPadding(0,dp(12),0,dp(6));form.addView(title);
        android.widget.AutoCompleteTextView input=new android.widget.AutoCompleteTextView(activity);input.setTextColor(TEXT);input.setHintTextColor(MUTED);input.setTextSize(14);input.setSingleLine(true);input.setThreshold(1);
        input.setPadding(dp(12),dp(10),dp(12),dp(10));input.setBackground(shape(PANEL,BORDER,10));input.setDropDownBackgroundDrawable(shape(PANEL,BORDER,10));
        input.setAdapter(new android.widget.ArrayAdapter<String>(activity,android.R.layout.simple_dropdown_item_1line,categories){
            @Override public View getView(int position,View recycled,ViewGroup parent){TextView row=(TextView)super.getView(position,recycled,parent);row.setTextColor(TEXT);return row;}
        });input.setText(value,false);input.setHint(WorkspaceText.tr("Категория"));input.setOnClickListener(v->{if(!categories.isEmpty())input.showDropDown();});
        LinearLayout line=row();line.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        TextView choose=button("▾",false,()->{
            input.dismissDropDown();((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);
            AlertDialog.Builder picker=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Выбрать категорию"));
            if(categories.isEmpty())picker.setMessage(WorkspaceText.tr("Категорий пока нет. Введите новую в поле."));
            else picker.setItems(categories.toArray(new String[0]),(dialog,index)->{input.setText(categories.get(index),false);input.setSelection(input.length());});
            picker.setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
        });choose.setContentDescription(WorkspaceText.tr("Выбрать категорию"));LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(48),dp(48));params.setMarginStart(dp(8));line.addView(choose,params);form.addView(line,new LinearLayout.LayoutParams(-1,-2));return input;
    }
    private ScrollView formScroll(LinearLayout form) {
        form.setPadding(dp(20), dp(4), dp(20), dp(18)); ScrollView scroll = new ScrollView(activity); scroll.addView(form); return scroll;
    }
    private void editCommand(WorkspaceStore.Command existing) {
        editCommand(existing, "");
    }
    private void editCommand(WorkspaceStore.Command existing, String initialCommand) {
        if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
        WorkspaceStore.Command draft = existing == null ? new WorkspaceStore.Command() : existing;
        if (existing == null) draft.command = initialCommand;
        LinearLayout form = column(); EditText name = labeled(form, WorkspaceText.tr("Название"), draft.name, false);
        EditText command = labeled(form, WorkspaceText.tr("Команда"), draft.command, true);
        EditText categoryInput = categoryField(form,draft.category,commandCategories());
        CheckBox favorite = new CheckBox(activity); favorite.setText(WorkspaceText.tr("Добавить в избранное")); favorite.setTextColor(TEXT); favorite.setChecked(draft.favorite); form.addView(favorite);
        AlertDialog dialog = WorkspaceDialogs.builder(activity).setTitle(existing == null ? WorkspaceText.tr("Новая команда") : WorkspaceText.tr("Редактировать команду"))
            .setView(formScroll(form)).setPositiveButton(WorkspaceText.tr("Сохранить"), null).setNegativeButton(WorkspaceText.tr("Отмена"), null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (name.getText().toString().trim().isEmpty()) { name.setError(WorkspaceText.tr("Укажите название")); return; }
            if (command.getText().toString().trim().isEmpty()) { command.setError(WorkspaceText.tr("Укажите команду")); return; }
            draft.name = name.getText().toString().trim(); draft.command = command.getText().toString();
            draft.category = categoryInput.getText().toString().trim(); if (draft.category.isEmpty()) draft.category = WorkspaceText.tr("Общее");
            draft.favorite = favorite.isChecked();
            if (existing == null && !store.commands.contains(draft)) store.commands.add(draft); saveForm(dialog,form,this::renderContent);
        })); showLibraryEditor(dialog);
    }
    private static String directoryInput(EditText field) {
        String path = field.getText().toString();
        // Keep spaces in path components. An empty or space-only field still means home.
        return path.trim().isEmpty() && path.indexOf('\0') < 0 && !path.contains("\n") && !path.contains("\r") ? "" : path;
    }
    private boolean validDirectoryInput(EditText field, String value) {
        if (value.indexOf('\0') >= 0 || value.contains("\n") || value.contains("\r")) { field.setError(WorkspaceText.tr("Некорректный каталог")); return false; }
        if (!value.isEmpty() && !value.startsWith("/") && !value.equals("~") && !value.startsWith("~/")) {
            field.setError(WorkspaceText.tr("Используйте абсолютный путь или ~/каталог")); return false;
        }
        return true;
    }
    private static WorkspaceStore.Session agentQueryProfile(String env){WorkspaceStore.Session p=new WorkspaceStore.Session();p.codexEnvironment=env;return p;}
    private void unavailableAgentScope(LinearLayout parent){
        LinearLayout form=column();form.setTag("agent-unavailable-scope");parent.addView(form);
        CheckBox scope=new CheckBox(activity);scope.setText(tr("Работать только в пределах проекта · недоступно","Work only within the project · unavailable"));scope.setTextColor(MUTED);scope.setEnabled(false);scope.setChecked(false);form.addView(scope);
        form.addView(text(tr("Для этого агента ограничение папкой не реализовано в нашей среде Android/proot. Рабочий каталог не является защитной границей; действуют штатные права агента.","Project-folder enforcement is not implemented for this agent in our Android/proot environment. The working directory is not a security boundary; native agent permissions apply."),12,MUTED));
    }
    private void editSession(WorkspaceStore.Session existing) { editSession(existing, true); }
    private void editSession(WorkspaceStore.Session existing,boolean launchAfterSave){editSession(existing,launchAfterSave,"termux","codex");}
    private String newChatTitle(String agent){String name=agent.equals("opencode")?"OpenCode":agent.equals("claude")?"Claude":agent.equals("gemini")?"Gemini · Antigravity CLI":"Codex";return tr("Новый чат (","New chat (")+name+")";}
    private AlertDialog agentChooser;
    private void createAgentChat(){
        String[] agents={"Codex","Claude","Gemini","OpenCode"};LinearLayout list=new LinearLayout(activity);list.setOrientation(LinearLayout.VERTICAL);list.setTag("agent-chooser-list");
        AlertDialog chooser=WorkspaceDialogs.builder(activity).setView(list).create();agentChooser=chooser;AgentLaunchForm.creationTitle(chooser,tr("Выберите агента","Choose an agent"),false);
        for(String agent:agents){TextView choice=WorkspaceDialogs.action(activity,agent.equals("Gemini")?"Gemini · Antigravity CLI":agent,0);choice.setGravity(Gravity.CENTER);list.addView(choice);choice.setOnClickListener(v->{if(!choice.isEnabled())return;for(int i=0;i<list.getChildCount();i++)list.getChildAt(i).setEnabled(false);editSession(null,true,"codex",agent.toLowerCase(java.util.Locale.ROOT));});}
        chooser.setOnDismissListener(d->{if(agentChooser==chooser)agentChooser=null;});AgentLaunchForm.compactChooser(chooser);chooser.show();AgentLaunchForm.compactChooser(chooser);
    }

    private void editSession(WorkspaceStore.Session existing, boolean launchAfterSave,String initialEnvironment,String initialAgent) {

        if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
        WorkspaceStore.Session draft = existing == null ? WorkspaceStore.newProfile() : existing;
        final String editorRunSocket=draft.codexSocketId, editorRunHandle=draft.handle;
        if(existing!=null&&draft.environment.equals("codex")&&draft.codexEnvironment.equals("termux"))
            activity.showToast(tr("Старый профиль Codex сохраняет Termux, авторизацию и историю. Для Ubuntu создайте новую сессию.","This legacy Codex profile keeps Termux, authentication and history. Create a new session for Ubuntu."),true);
        LinearLayout form = column(); if(draft.restoreReview)form.addView(text(WorkspaceLanguage.code(activity).equals("ru")?"Импортированный пресет: проверьте среду, команды и пути. Отдельное восстановленное окружение доступно своим пресетом запуска. Сохраните настройки перед запуском.":"Imported preset: review environment, commands and paths. A separate restored environment has its own launch preset. Save settings before launching.",14,MUTED)); EditText name = labeled(form, WorkspaceText.tr("Название сессии"), existing == null ? "" : draft.name, false);
        EditText directory = labeled(form, WorkspaceText.tr("Рабочий каталог"), existing == null ? initialEnvironment.equals("codex")?"/root":TermuxConstants.TERMUX_HOME_DIR_PATH : draft.directory, false);
        directory.setTag("session-working-directory");
        String[] chosenEnvironment = {existing == null ? initialEnvironment : (draft.aiAgent.equals("opencode") || draft.claudeAgent || draft.geminiAgent) ? "codex" : draft.environment.equals("legacy")?"termux":!draft.prootAlias.isEmpty()?"proot:"+draft.prootAlias:draft.environment};
        String[] codexEnvironment={AgentEnvironments.editorUbuntu(existing)};
        String[] chosenAgent={existing==null?initialAgent:draft.geminiAgent?"gemini":draft.claudeAgent?"claude":draft.aiAgent.equals("opencode")?"opencode":"codex"};
        TextView chooseDirectory=button("▱",false,()->{});
        chooseDirectory.setContentDescription(WorkspaceText.tr("Выбрать рабочий каталог"));
        form.removeView(directory);LinearLayout directoryRow=new LinearLayout(activity);directoryRow.setGravity(Gravity.CENTER_VERTICAL);directoryRow.addView(directory,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams folderParams=new LinearLayout.LayoutParams(dp(44),dp(44));folderParams.setMarginStart(dp(8));chooseDirectory.setText("");((WorkspaceIconButton)chooseDirectory).setTile(R.drawable.workspace_folder,28);chooseDirectory.setPadding(dp(11),dp(11),dp(11),dp(11));chooseDirectory.setBackground(WorkspaceRipple.background(activity,null,22));directoryRow.addView(chooseDirectory,folderParams);form.addView(directoryRow);

        boolean[] editorOpen={true};
        String[] environments = {"local", "ssh", "codex"};
        String[] environmentNames = {tr("Окружения Termux","Termux environments"), WorkspaceText.tr("SSH · сервер"), "AI Agents"};
        LinearLayout localFields=column();
        TextView localEnvironment=button("",false,()->{});localEnvironment.setContentDescription(tr("Окружение","Environment"));localFields.addView(localEnvironment);
        TextView environmentLogin=text("",13,MUTED);environmentLogin.setContentDescription("Environment login command");environmentLogin.setTextIsSelectable(true);localFields.addView(environmentLogin);
        TextView environment = button("", false, () -> {});
        environment.setTag("session-launch-environment");environment.setContentDescription(WorkspaceText.tr("Среда запуска"));
        TextView environmentCheck=button(tr("Проверка среды запуска","Launch environment check"),false,()->{});environmentCheck.setTag("agent-environment-check");
        Runnable[] resetEnvironmentCheck={()->{environmentCheck.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,0,0);}};
        LinearLayout sshFields = column();
        EditText sshHost = labeled(sshFields, WorkspaceText.tr("Адрес сервера"), draft.sshHost, false);
        EditText sshUser = labeled(sshFields, WorkspaceText.tr("Пользователь"), draft.sshUser, false);
        EditText sshPort = labeled(sshFields, WorkspaceText.tr("Порт"), Integer.toString(draft.sshPort), false);
        sshPort.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        String[] authModes = {"auto", "key", "password"};
        String[] authNames = {WorkspaceText.tr("Автоматически"), WorkspaceText.tr("Файл SSH-ключа"), WorkspaceText.tr("По паролю")};
        String[] chosenAuth = {draft.sshAuth};
        TextView auth = button("", false, () -> {}); auth.setContentDescription(WorkspaceText.tr("Авторизация SSH")); sshFields.addView(auth);
        LinearLayout keyFields = column(); sshFields.addView(keyFields);
        EditText identity = labeled(keyFields, WorkspaceText.tr("Файл SSH-ключа"), draft.sshIdentity, false);
        identity.setContentDescription(WorkspaceText.tr("Файл SSH-ключа"));
        keyFields.addView(button(WorkspaceText.tr("Выбрать ключ"), false, () -> chooseSshKey(identity)));
        LinearLayout passwordFields = column(); sshFields.addView(passwordFields);
        EditText password = labeled(passwordFields, WorkspaceText.tr("Пароль"), "", false); password.setContentDescription(WorkspaceText.tr("Пароль SSH"));
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false); password.setLongClickable(false);
        if (!draft.sshEncryptedPassword.isEmpty()) password.setHint(WorkspaceText.tr("Сохранён; оставьте пустым, чтобы не менять"));
        CheckBox showPassword = new CheckBox(activity); showPassword.setText(WorkspaceText.tr("Показать пароль")); showPassword.setTextColor(TEXT);
        showPassword.setOnCheckedChangeListener((b, checked) -> {
            password.setTransformationMethod(checked ? null : android.text.method.PasswordTransformationMethod.getInstance());
            password.setSelection(password.length());
        }); passwordFields.addView(showPassword);
        CheckBox rememberPassword = new CheckBox(activity); rememberPassword.setText(WorkspaceText.tr("Запомнить пароль")); rememberPassword.setTextColor(TEXT);
        rememberPassword.setChecked(!draft.sshEncryptedPassword.isEmpty()); passwordFields.addView(rememberPassword);
        passwordFields.addView(text(WorkspaceText.tr("Сохранение через Android Keystore. После удаления приложения пароль потребуется ввести заново."), 12, MUTED));
        Runnable updateAuth = () -> {
            auth.setText(WorkspaceText.tr("Авторизация: ") + authNames[Math.max(0, java.util.Arrays.asList(authModes).indexOf(chosenAuth[0]))]);
            keyFields.setVisibility(chosenAuth[0].equals("key") ? View.VISIBLE : View.GONE);
            passwordFields.setVisibility(chosenAuth[0].equals("password") ? View.VISIBLE : View.GONE);
        }; updateAuth.run();
        auth.setOnClickListener(v -> WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Авторизация SSH"))
            .setSingleChoiceItems(authNames, java.util.Arrays.asList(authModes).indexOf(chosenAuth[0]), (d, which) -> {
                chosenAuth[0] = authModes[which]; updateAuth.run(); d.dismiss();
            }).setNegativeButton(WorkspaceText.tr("Отмена"), null).show());
        android.widget.CheckBox sshKeepOpen = new android.widget.CheckBox(activity);
        sshKeepOpen.setText(WorkspaceText.tr("Оставить подключение открытым")); sshKeepOpen.setTextColor(TEXT);
        sshKeepOpen.setChecked(draft.sshKeepOpen); sshFields.addView(sshKeepOpen);
        LinearLayout agentFields=column();agentFields.addView(text(tr("Права среды не дают root Android. Сохранённые настройки применяются при следующем запуске агента; текущий чат не перезапускается.","Environment permissions do not grant Android root. Saved settings apply on the next agent launch; the current chat is not restarted."),12,MUTED));
        TextView agentLocation=text("",12,MUTED);agentLocation.setTag("agent-location-summary");agentFields.addView(agentLocation);
        Runnable updateAgentLocation=()->agentLocation.setText(tr("Агент: ","Agent: ")+(chosenAgent[0].equals("codex")?"Codex":chosenAgent[0].equals("gemini")?"Gemini CLI":chosenAgent[0].equals("claude")?"Claude Code":"OpenCode")+" · "+AgentEnvironments.label(codexEnvironment[0])+"\n"+tr("Рабочая папка: ","Working folder: ")+(directory.getText().toString().isEmpty()?tr("домашняя папка среды","environment home"):directory.getText().toString()));
        directory.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){updateAgentLocation.run();}public void afterTextChanged(Editable s){}});
        TextView agentButton=button("",false,()->{});agentButton.setTag("agent-selector");agentFields.addView(agentButton);
        LinearLayout geminiFields=column();agentFields.addView(geminiFields);
        boolean savedGemini=existing!=null&&existing.geminiAgent;
        String[] geminiModel={savedGemini?draft.geminiModel:""},geminiMode={savedGemini?draft.geminiMode:"default"};
        String[] geminiChat={savedGemini?draft.geminiChat:"new"},geminiThread={draft.geminiThread};
        String[] geminiAuth={savedGemini?draft.geminiAuth:GeminiCli.ANTIGRAVITY};
        LinearLayout geminiKeyFields=column();geminiKeyFields.setTag("gemini-api-key-fields");geminiFields.addView(geminiKeyFields);
        String[] geminiStoredKey={draft.geminiEncryptedKey};
        EditText geminiApiKey=field(draft.geminiEncryptedKey.isEmpty()?tr("Gemini API-ключ (необязательно)","Gemini API key (optional)"):tr("Ключ сохранён · введите новый для замены","Key saved · enter a replacement"),"",false);geminiApiKey.setTag("gemini-api-key");geminiApiKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);geminiApiKey.setSaveEnabled(false);geminiApiKey.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);geminiKeyFields.addView(geminiApiKey);
        geminiKeyFields.addView(text(tr("Если ключ не указан и ранее не сохранён, при запуске Gemini предложит ввести его в терминальном окне — откройте его кнопкой робота. Пустое поле сохраняет уже заданный ключ, новый ключ заменяет его. Ключ защищён Android Keystore и применяется при следующем запуске.","If no key is entered or saved, Gemini will offer key entry in the terminal at launch — open it with the robot button. Empty keeps an existing key; a new key replaces it. Android Keystore protects the key; changes apply at the next launch."),12,MUTED));
        TextView clearGeminiKey=button(tr("Удалить сохранённый ключ","Remove saved key"),false,()->{});geminiKeyFields.addView(clearGeminiKey);clearGeminiKey.setVisibility(geminiStoredKey[0].isEmpty()?View.GONE:View.VISIBLE);clearGeminiKey.setOnClickListener(v->{geminiStoredKey[0]="";geminiApiKey.setText("");geminiApiKey.setHint(tr("Gemini API-ключ (необязательно)","Gemini API key (optional)"));clearGeminiKey.setVisibility(View.GONE);});
        TextView geminiAuthButton=button("",false,()->{});geminiFields.addView(geminiAuthButton);
        TextView geminiAuthDescription=text("",12,MUTED);geminiFields.addView(geminiAuthDescription);
        LinearLayout geminiCloudFields=column();geminiFields.addView(geminiCloudFields);
        geminiCloudFields.addView(text(tr("Проект Google Cloud — облачный ID, не рабочая папка","Google Cloud project — cloud ID, not a working folder"),12,MUTED));
        VertexConnection.applyDefaults(activity,draft);
        EditText geminiCloudProject=field(tr("ID проекта Google Cloud (если используется)","Google Cloud project ID (if used)"),draft.geminiCloudProject,false);geminiCloudProject.setTag("gemini-cloud-project");geminiCloudFields.addView(geminiCloudProject);
        geminiCloudFields.addView(text(tr("Регион Vertex AI","Vertex AI location"),12,MUTED));
        EditText geminiCloudLocation=field(tr("Например: global или us-central1","For example: global or us-central1"),draft.geminiCloudLocation,false);geminiCloudLocation.setTag("gemini-cloud-location");geminiCloudLocation.setFocusable(false);geminiCloudLocation.setCursorVisible(false);geminiCloudLocation.setOnClickListener(v->GeminiAuthUi.location(activity,geminiCloudLocation.getText().toString(),value->geminiCloudLocation.setText(value)));geminiCloudFields.addView(geminiCloudLocation);
        geminiCloudFields.addView(text(tr("Обычно укажите ID облачного проекта и регион; в Ubuntu должны быть настроены Google Cloud ADC или сервисный аккаунт. Для Vertex Express используется отдельный GOOGLE_API_KEY. Пустые поля сохраняют параметры окружения; ключи здесь не вводятся. Подключение само не создаёт облачный проект и не настраивает оплату.","Normally enter your cloud project ID and location; Google Cloud ADC or a service account must be configured in Ubuntu. Vertex Express uses a separate GOOGLE_API_KEY. Empty fields preserve environment settings; do not enter keys here. Connecting does not create a cloud project or configure billing."),12,MUTED));
        TextView geminiModelButton=button("",false,()->{});geminiFields.addView(geminiModelButton);
        TextView geminiModeButton=button("",false,()->{});geminiFields.addView(geminiModeButton);
        TextView geminiChatButton=button("",false,()->{});geminiFields.addView(geminiChatButton);
        String[] geminiModes=GeminiRightsUi.MODES;
        String[] geminiModeNames={GeminiRightsUi.label("default"),GeminiRightsUi.label("auto_edit"),GeminiRightsUi.label("plan")};
        String[] geminiModeDescriptions={WorkspaceText.tr("Gemini запрашивает разрешения на действия в терминале."),WorkspaceText.tr("Gemini автоматически разрешает инструменты редактирования; остальные действия требуют подтверждения."),WorkspaceText.tr("Анализ и план без выполнения изменений. Это режим Gemini, а не системная песочница.")};
        TextView geminiAccessDetails=text("",12,MUTED);geminiFields.addView(geminiAccessDetails);unavailableAgentScope(geminiFields);
        String[] geminiTitle={""};
        Runnable updateGemini=()->{
            resetEnvironmentCheck[0].run();
            boolean agy=GeminiCli.ANTIGRAVITY.equals(geminiAuth[0]);
            geminiKeyFields.setVisibility(geminiAuth[0].equals("api")?View.VISIBLE:View.GONE);
            geminiAuthButton.setVisibility(savedGemini&&!agy?View.VISIBLE:View.GONE);
            geminiAuthButton.setText(WorkspaceText.tr("Вход Gemini: ")+GeminiAuthUi.label(activity,geminiAuth[0]));
            geminiAuthDescription.setText(agy?tr("Antigravity CLI · Ubuntu AI. При запуске приложение подготовит CLI. Если понадобится вход Google, откройте терминал справа в чате.",
                "Antigravity CLI · Ubuntu AI. The app prepares the CLI at launch. If Google sign-in is needed, open the terminal on the right of the chat.")
                :tr("Сохранённое подключение: ","Saved connection: ")+GeminiAuthUi.label(activity,geminiAuth[0]));
            geminiCloudFields.setVisibility(geminiAuth[0].equals("vertex")?View.VISIBLE:View.GONE);
            geminiModelButton.setVisibility(agy?View.GONE:View.VISIBLE);
            geminiModeButton.setVisibility(agy?View.GONE:View.VISIBLE);
            geminiAccessDetails.setVisibility(agy?View.GONE:View.VISIBLE);
            geminiChatButton.setVisibility(agy?View.GONE:View.VISIBLE);
            if(geminiAuth[0].equals("vertex")&&geminiCloudProject.getText().toString().isEmpty()){WorkspaceStore.Session defaults=new WorkspaceStore.Session();defaults.geminiAgent=true;defaults.geminiAuth="vertex";VertexConnection.applyDefaults(activity,defaults);if(!defaults.geminiCloudProject.isEmpty()){geminiCloudProject.setText(defaults.geminiCloudProject);geminiCloudLocation.setText(defaults.geminiCloudLocation);}}
            geminiModelButton.setText(WorkspaceText.tr("Модель: ")+(geminiModel[0].isEmpty()?WorkspaceText.tr("По умолчанию"):geminiModel[0]));
            geminiModeButton.setText(tr("Режим прав: ","Permission mode: ")+geminiModeNames[java.util.Arrays.asList(geminiModes).indexOf(geminiMode[0])]);
            geminiAccessDetails.setText(geminiModeDescriptions[java.util.Arrays.asList(geminiModes).indexOf(geminiMode[0])]);
            geminiChatButton.setText(WorkspaceText.tr("Чат: ")+(geminiChat[0].equals("new")?WorkspaceText.tr("Новый чат"):geminiChat[0].equals("choose")?WorkspaceText.tr("Выбрать чат"):(geminiTitle[0].isEmpty()?geminiThread[0]:geminiTitle[0])));
        };updateGemini.run();
        geminiAuthButton.setOnClickListener(v->GeminiAuthUi.choose(activity,geminiAuth[0],value->{geminiAuth[0]=value;updateGemini.run();}));
        geminiModelButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(WorkspaceText.tr("Модель Gemini CLI"))
            .setSingleChoiceItems(new String[]{WorkspaceText.tr("По умолчанию"),"Auto","Flash","Pro"},java.util.Arrays.asList("","auto","flash","pro").indexOf(geminiModel[0]),(d,w)->{geminiModel[0]=new String[]{"","auto","flash","pro"}[w];updateGemini.run();d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        geminiModeButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Доступ Gemini CLI"))
            .setSingleChoiceItems(new String[]{geminiModeNames[0]+"\n"+geminiModeDescriptions[0],geminiModeNames[1]+"\n"+geminiModeDescriptions[1],geminiModeNames[2]+"\n"+geminiModeDescriptions[2]},java.util.Arrays.asList(geminiModes).indexOf(geminiMode[0]),(d,w)->{geminiMode[0]=geminiModes[w];updateGemini.run();d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        geminiChatButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Чат Gemini CLI"))
            .setItems(new String[]{WorkspaceText.tr("Новый чат"),WorkspaceText.tr("Выбрать чат"),WorkspaceText.tr("Ввести ID чата")},(d,w)->{
                if(w==0){geminiChat[0]="new";geminiThread[0]=java.util.UUID.randomUUID().toString();geminiTitle[0]="";updateGemini.run();return;}
                if(w==1){String env=codexEnvironment[0],cwd=directoryInput(directory);chooseNativeChat("gemini",env,cwd,geminiAuth[0],(id,title)->{if(!editorOpen[0]||!env.equals(codexEnvironment[0])||!cwd.equals(directoryInput(directory)))return;geminiThread[0]=id;geminiTitle[0]=title;geminiChat[0]="id";updateGemini.run();});return;}
                EditText id=field(WorkspaceText.tr("ID чата Gemini CLI"),geminiChat[0].equals("id")?geminiThread[0]:"",false);
                AlertDialog picker=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("ID чата Gemini CLI")).setView(id).setPositiveButton(WorkspaceText.tr("Выбрать"),null).setNegativeButton(WorkspaceText.tr("Отмена"),null).create();
                picker.setOnShowListener(x->picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(y->{String value=id.getText().toString().trim();if(!GeminiCli.validThread(value)){id.setError(WorkspaceText.tr("Некорректный ID"));return;}geminiThread[0]=value;geminiTitle[0]="";geminiChat[0]="id";updateGemini.run();picker.dismiss();}));picker.show();
            }).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        LinearLayout claudeFields=column();agentFields.addView(claudeFields);
        String[] claudePrevious={draft.claudeOrdinaryMode};
        String[] claudeModel={draft.claudeModel},claudeMode={draft.claudeMode},claudeChat={draft.claudeChat},claudeThread={draft.claudeThread};
        TextView claudeModelButton=button("",false,()->{});claudeFields.addView(claudeModelButton);
        TextView claudeModeButton=button("",false,()->{});claudeFields.addView(claudeModeButton);
        TextView claudeChatButton=button("",false,()->{});claudeFields.addView(claudeChatButton);
        String[] claudeModes=ClaudePermissions.MODES;
        String[] claudeModeNames={WorkspaceText.tr("Подтверждать действия"),WorkspaceText.tr("Разрешать редактирование"),WorkspaceText.tr("Планирование"),"Auto","Bypass permissions"};
        String[] claudeModeDescriptions={WorkspaceText.tr("Claude запрашивает разрешения на действия в терминале."),WorkspaceText.tr("Правки файлов и обычные файловые команды разрешаются автоматически; остальные действия требуют разрешения."),WorkspaceText.tr("Анализ и план без выполнения изменений. Это режим Claude, а не системная песочница."),tr("Автоматическая проверка действий; некоторые действия могут быть отклонены.","Automatic action review; some actions may be denied."),tr("Без большинства подтверждений; исключения Claude сохраняются. Недоступен при запуске от root.","Skip most approvals; Claude exceptions remain. Unavailable when running as root.")};
        TextView claudeAccessDetails=text("",12,MUTED);claudeFields.addView(claudeAccessDetails);unavailableAgentScope(claudeFields);
        String[] claudeTitle={""};
        Runnable updateClaude=()->{
            claudeModelButton.setText(WorkspaceText.tr("Модель: ")+(claudeModel[0].isEmpty()?WorkspaceText.tr("По умолчанию"):claudeModel[0]));
            claudeModeButton.setText(tr("Права: ","Permissions: ")+claudeModeNames[java.util.Arrays.asList(claudeModes).indexOf(ClaudePermissions.ordinary(claudeMode[0])?claudeMode[0]:claudePrevious[0])]);
            claudeAccessDetails.setText(claudeModeDescriptions[java.util.Arrays.asList(claudeModes).indexOf(claudeMode[0])]);
            claudeChatButton.setText(WorkspaceText.tr("Чат: ")+(claudeChat[0].equals("new")?WorkspaceText.tr("Новый чат"):claudeChat[0].equals("choose")?WorkspaceText.tr("Выбрать чат"):(claudeTitle[0].isEmpty()?claudeThread[0]:claudeTitle[0])));
        };updateClaude.run();
        claudeModelButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(WorkspaceText.tr("Модель Claude Code"))
            .setSingleChoiceItems(new String[]{WorkspaceText.tr("По умолчанию"),"Sonnet","Opus","Haiku"},java.util.Arrays.asList("","sonnet","opus","haiku").indexOf(claudeModel[0]),(d,w)->{claudeModel[0]=new String[]{"","sonnet","opus","haiku"}[w];updateClaude.run();d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        claudeModeButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Доступ Claude Code"))
            .setSingleChoiceItems(java.util.stream.IntStream.range(0,claudeModes.length).mapToObj(i->claudeModeNames[i]+"\n"+claudeModeDescriptions[i]).toArray(String[]::new),java.util.Arrays.asList(claudeModes).indexOf(claudeMode[0]),(d,w)->{if(ClaudePermissions.ordinary(claudeMode[0]))claudePrevious[0]=claudeMode[0];claudeMode[0]=claudeModes[w];if(ClaudePermissions.ordinary(claudeMode[0]))claudePrevious[0]=claudeMode[0];updateClaude.run();d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        claudeChatButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Чат Claude Code"))
            .setItems(new String[]{WorkspaceText.tr("Новый чат"),WorkspaceText.tr("Выбрать чат"),WorkspaceText.tr("Ввести ID чата")},(d,w)->{
                if(w==0){claudeChat[0]="new";claudeThread[0]=java.util.UUID.randomUUID().toString();claudeTitle[0]="";updateClaude.run();return;}
                if(w==1){String env=codexEnvironment[0],cwd=directoryInput(directory);chooseNativeChat("claude",env,cwd,"",(id,title)->{if(!editorOpen[0]||!env.equals(codexEnvironment[0])||!cwd.equals(directoryInput(directory)))return;claudeThread[0]=id;claudeTitle[0]=title;claudeChat[0]="id";updateClaude.run();});return;}
                EditText id=field(WorkspaceText.tr("ID чата Claude Code"),claudeChat[0].equals("id")?claudeThread[0]:"",false);
                AlertDialog picker=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("ID чата Claude Code")).setView(id).setPositiveButton(WorkspaceText.tr("Выбрать"),null).setNegativeButton(WorkspaceText.tr("Отмена"),null).create();
                picker.setOnShowListener(x->picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(y->{String value=id.getText().toString().trim();if(!ClaudeCode.validThread(value)){id.setError(WorkspaceText.tr("Некорректный ID"));return;}claudeThread[0]=value;claudeTitle[0]="";claudeChat[0]="id";updateClaude.run();picker.dismiss();}));picker.show();
            }).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        LinearLayout openCodeFields=column();agentFields.addView(openCodeFields);
        CheckBox aiProjectScope=new CheckBox(activity);aiProjectScope.setText(tr("Ограничивать внешние пути · OpenCode","Restrict external paths · OpenCode"));aiProjectScope.setTextColor(TEXT);aiProjectScope.setChecked(draft.aiProjectOnly);aiProjectScope.setContentDescription("OpenCode project scope");
        final String initialAiChat=draft.aiChat, initialAiThread=draft.aiThread, initialAiConnection=draft.aiConnection;
        String[] aiConnection={draft.aiConnection},aiModel={draft.aiModel},aiVariant={draft.aiVariant},aiMode={draft.aiMode},aiAccess={draft.aiAccess},aiChat={draft.aiChat},aiThread={draft.aiThread};
        TextView connectionButton=button("",false,()->{});openCodeFields.addView(connectionButton);
        TextView modelButton=button("",false,()->{});openCodeFields.addView(modelButton);
        TextView modeButton=button("",false,()->{});openCodeFields.addView(modeButton);
        TextView modeDescription=text("",12,MUTED);openCodeFields.addView(modeDescription);
        TextView aiAccessButton=button("",false,()->{});openCodeFields.addView(aiAccessButton);
        TextView aiAccessDescription=text("",12,MUTED);openCodeFields.addView(aiAccessDescription);openCodeFields.addView(aiProjectScope);
        String openCodeScopeTechnical=tr("Включено: правила OpenCode запрещают внешние каталоги, shell-команды, субагентов, MCP и неизвестные инструменты. Доступны файловые инструменты проекта/рабочего дерева OpenCode в рамках выбранных прав. Это правила инструментов: они не гарантируют защиту от символьных ссылок и не создают системную песочницу. Выключено: внешние пути регулируются штатными правами OpenCode.","On: OpenCode rules deny external directories, shell, subagents, MCP and unknown tools. File tools operate in the OpenCode project/worktree according to selected permissions. This tool policy does not guarantee protection against symlink escapes and is not an OS sandbox. Off: native OpenCode permissions govern external paths.");
        TextView aiScopeHint=text("",12,MUTED);aiScopeHint.setTag("opencode-scope-hint");openCodeFields.addView(aiScopeHint);
        Runnable scopeHint=()->aiScopeHint.setText(aiProjectScope.isChecked()?tr("Внешние пути и shell-инструменты ограничены правилами OpenCode. Подтверждения зависят от выбранных прав. Это не системная песочница.","OpenCode rules restrict external paths and shell tools. Confirmations depend on selected permissions. This is not an OS sandbox."):tr("Рабочая папка не является границей доступа. Доступ и подтверждения определяются выбранными правами OpenCode.","The working folder is not an access boundary. Access and confirmations follow the selected OpenCode permissions."));
        aiProjectScope.setOnCheckedChangeListener((v,on)->scopeHint.run());scopeHint.run();
        TextView chatButton=button("",false,()->{});chatButton.setTag("opencode-chat-choice");openCodeFields.addView(chatButton);
        String[] aiTitle={""};
        Runnable updateOpenCode=()->{connectionButton.setText(WorkspaceText.tr("Подключение: ")+AiAgentsUi.title(activity,aiConnection[0]));modelButton.setText(WorkspaceText.tr("Модель: ")+(aiModel[0].isEmpty()?WorkspaceText.tr("По умолчанию"):aiModel[0]));modeButton.setText(WorkspaceText.tr("Режим: ")+ (aiMode[0].equals("build")?"Build":"Plan"));modeDescription.setText(AiAgentsUi.modeDescription(aiMode[0]));aiAccessButton.setText(tr("Права: ","Permissions: ")+AiAgentsUi.accessLabel(aiAccess[0]));aiAccessDescription.setText(AiAgentsUi.accessDescription(aiAccess[0]));chatButton.setText(WorkspaceText.tr("Чат: ")+(aiChat[0].equals("new")?WorkspaceText.tr("Новый чат"):(aiTitle[0].isEmpty()?aiThread[0]:aiTitle[0])));};updateOpenCode.run();
        connectionButton.setOnClickListener(v->AiAgentsUi.chooseConnection(activity,aiConnection[0],(id,title)->{aiConnection[0]=id;aiModel[0]="";aiVariant[0]="";aiChat[0]="new";aiThread[0]="ses"+java.util.UUID.randomUUID().toString().replace("-","");updateOpenCode.run();}));
        modelButton.setOnClickListener(v->AiAgentsUi.chooseModel(activity,aiConnection[0],agentQueryProfile(codexEnvironment[0]),(provider,model,variant)->{aiModel[0]=provider+"/"+model;aiVariant[0]=variant;updateOpenCode.run();}));
        modeButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Режим OpenCode")).setSingleChoiceItems(new String[]{"Build\n"+AiAgentsUi.modeDescription("build"),"Plan\n"+AiAgentsUi.modeDescription("plan")},aiMode[0].equals("plan")?1:0,(d,w)->{aiMode[0]=w==0?"build":"plan";updateOpenCode.run();d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        aiAccessButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Доступ OpenCode")).setSingleChoiceItems(new String[]{AiAgentsUi.accessLabel("full")+"\n"+AiAgentsUi.accessDescription("full"),AiAgentsUi.accessLabel("ask")+"\n"+AiAgentsUi.accessDescription("ask"),AiAgentsUi.accessLabel("read")+"\n"+AiAgentsUi.accessDescription("read")},java.util.Arrays.asList("full","ask","read").indexOf(aiAccess[0]),(d,w)->{String selected=new String[]{"full","ask","read"}[w];d.dismiss();if(selected.equals("full"))WorkspaceDialogs.builder(activity).setTitle(AiAgentsUi.accessLabel("full")).setMessage(AiAgentsUi.accessDescription("full")).setPositiveButton(WorkspaceText.tr("Выбрать"),(confirm,index)->{aiAccess[0]=selected;updateOpenCode.run();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show();else{aiAccess[0]=selected;updateOpenCode.run();}}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        chatButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Чаты OpenCode")).setItems(new String[]{WorkspaceText.tr("Новый чат"),WorkspaceText.tr("Выбрать чат"),WorkspaceText.tr("Ввести ID чата")},(d,w)->{if(w==0){aiChat[0]="new";aiThread[0]="ses"+java.util.UUID.randomUUID().toString().replace("-","");updateOpenCode.run();}else if(w==1){String env=codexEnvironment[0],cwd=directoryInput(directory),connection=aiConnection[0];chooseNativeChat("opencode",env,cwd,connection,(id,title)->{if(!editorOpen[0]||!env.equals(codexEnvironment[0])||!cwd.equals(directoryInput(directory))||!connection.equals(aiConnection[0]))return;aiThread[0]=id;aiTitle[0]=title;aiChat[0]="resume";updateOpenCode.run();});}else{EditText id=field("ID OpenCode",aiThread[0],false);AlertDialog picker=WorkspaceDialogs.builder(activity).setTitle("ID OpenCode").setView(id).setPositiveButton(WorkspaceText.tr("Выбрать"),null).setNegativeButton(WorkspaceText.tr("Отмена"),null).create();picker.setOnShowListener(x->picker.getButton(-1).setOnClickListener(y->{if(!AiAgents.validThread(id.getText().toString().trim())){id.setError(WorkspaceText.tr("Некорректный ID"));return;}aiThread[0]=id.getText().toString().trim();aiChat[0]="resume";updateOpenCode.run();picker.dismiss();}));picker.show();}}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        LinearLayout codexFields = column();
        String[] codexAccess = {draft.codexAccess}, codexChat = {draft.codexChat};
        String[] codexThread = {draft.codexThread}, codexThreadName = {draft.codexThreadName};
        String[] codexSourceDirectory={draft.codexSourceDirectory};
        String[] codexConfirmedDirectory={existing!=null&&!draft.codexSourceDirectory.isEmpty()?draft.directory:""};
        TextView codexAccessButton = button("", false, () -> {}); codexFields.addView(codexAccessButton);
        TextView codexChatButton = button("", false, () -> {}); codexChatButton.setTag("codex-chat-choice"); codexFields.addView(codexChatButton);
        codexAccessButton.setContentDescription(WorkspaceText.tr("Доступ Codex")); codexChatButton.setContentDescription(WorkspaceText.tr("Чат Codex"));
        String[] accessModes = {"full", "project", "read"};
        String[] accessNames = {WorkspaceText.tr("Полный доступ · без подтверждений"), WorkspaceText.tr("В пределах проекта · с подтверждениями"), WorkspaceText.tr("Только чтение · с подтверждениями")};
        String[] codexAccessDetails={
            tr("Без файловой песочницы Codex: файлы и команды доступны в пределах прав среды. Подтверждения настраиваются отдельно. Это не root Android.","No Codex filesystem sandbox: files and commands are available within environment permissions. Approvals are configured separately. This is not Android root."),
            tr("Запись ограничена проектом и разрешёнными служебными папками. Чтение вне проекта может быть доступно. Подтверждения настраиваются отдельно.","Writes are limited to the project and runtime-managed folders. Reading outside the project may be available. Approvals are configured separately."),
            tr("Штатный read-only Codex запрещает запись внутри песочницы; команды чтения могут быть доступны. Это не режим «только чат». Выход за ограничения зависит от политики подтверждений и поддержки Android/proot.","Native Codex read-only blocks sandbox writes; read commands may be available. This is not chat-only mode. Escalation depends on approval policy and Android/proot support.")};
        TextView codexAccessDescription=text("",12,MUTED);codexFields.addView(codexAccessDescription);
        boolean[] codexWriteScope={draft.codexAccess.equals("project")};
        CheckBox codexScope=new CheckBox(activity);codexScope.setText(tr("Ограничивать запись проектом · Codex","Restrict writes to the project · Codex"));codexScope.setTextColor(TEXT);codexScope.setChecked(codexWriteScope[0]);codexScope.setContentDescription("Codex project write scope");codexFields.addView(codexScope);
        TextView codexScopeNote=text(tr("Ограничение записи и подтверждение действий — разные настройки. При отказе запуска песочницы права автоматически не расширяются.","Write restrictions and action confirmations are separate settings. If the sandbox fails to start, permissions are not automatically broadened."),12,MUTED);codexFields.addView(codexScopeNote);
        CheckBox codexConfirm=new CheckBox(activity);codexConfirm.setTag("codex-command-confirmations");codexConfirm.setText(draft.codexUntrustedApproval?tr("Подтверждать недоверенные команды","Confirm untrusted commands"):tr("Подтверждать действия · Codex","Confirm actions · Codex"));codexConfirm.setTextColor(TEXT);codexConfirm.setChecked(!CodexSessionShell.approval(draft).equals("never"));codexConfirm.setContentDescription(codexConfirm.getText());codexFields.addView(codexConfirm);
        TextView codexApprovalHint=text("",12,MUTED);codexApprovalHint.setTag("codex-approval-hint");codexFields.addView(codexApprovalHint);

        boolean[] codexChatEdited={false};
        Runnable updateCodex = () -> {
            codexAccessButton.setText(tr("Права: ","Permissions: ")+(codexAccess[0].equals("read")?tr("Чтение","Read"):tr("Чтение и запись","Read and write")));
            codexScope.setEnabled(!codexAccess[0].equals("read"));
            codexApprovalHint.setText(codexConfirm.isChecked()&&draft.codexUntrustedApproval?tr("Codex запрашивает разрешение для команд вне списка доверенных. Это не ограничение доступа папкой проекта.","Codex asks permission for commands outside its trusted list. This does not restrict access to the project folder."):codexConfirm.isChecked()?tr("Codex запрашивает подтверждения по своей политике, не перед каждым действием.","Codex requests confirmations under its policy, not before every action."):tr("Подтверждения отключены; запросы повышения прав не разрешаются. Ограничения выбранной песочницы сохраняются.","Confirmations are off; escalation approvals are unavailable. The selected sandbox restrictions remain."));
            codexAccessDescription.setText(codexAccessDetails[Math.max(0,java.util.Arrays.asList(accessModes).indexOf(codexAccess[0]))]);
            codexChatButton.setText(WorkspaceText.tr("Чат: ") + (codexChat[0].equals("new") ? WorkspaceText.tr("Новый") : codexChat[0].equals("last") ? WorkspaceText.tr("Выберите конкретный чат") : codexChat[0].equals("id") ? codexThreadName[0] : WorkspaceText.tr("Выбрать при запуске")));
        }; updateCodex.run();
        codexAccessButton.setOnClickListener(v -> WorkspaceDialogs.builder(activity).setTitle(tr("Права Codex","Codex permissions"))
            .setSingleChoiceItems(new String[]{tr("Чтение","Read"),tr("Чтение и запись","Read and write")},codexAccess[0].equals("read")?0:1,(d,w)->{codexAccess[0]=w==0?"read":codexWriteScope[0]?"project":"full";updateCodex.run();d.dismiss();}).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        codexConfirm.setOnCheckedChangeListener((b,on)->updateCodex.run());
        codexScope.setOnCheckedChangeListener((b,on)->{codexWriteScope[0]=on;if(!codexAccess[0].equals("read"))codexAccess[0]=on?"project":"full";updateCodex.run();});
        codexChatButton.setOnClickListener(v -> WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Чат Codex"))
            .setItems(new String[]{WorkspaceText.tr("Новый чат"), WorkspaceText.tr("Выбрать чат"), WorkspaceText.tr("Ввести ID чата")}, (d, which) -> {
                if (which == 0) { codexChatEdited[0]=true; codexChat[0] = "new"; codexThread[0] = ""; codexThreadName[0]="";codexSourceDirectory[0]="";codexConfirmedDirectory[0]=""; updateCodex.run(); }
                else if (which == 1) {
                    String env=codexEnvironment[0],cwd=directoryInput(directory);
                    chooseCodexChat(env,cwd,(id,title,source)->{
                        if(!editorOpen[0]||!env.equals(codexEnvironment[0])||!cwd.equals(directoryInput(directory)))return;
                        codexChatEdited[0]=true; codexChat[0] = id.isEmpty() ? "new" : "id"; codexThread[0] = id; codexThreadName[0] = title;codexSourceDirectory[0]=source;codexConfirmedDirectory[0]=cwd; updateCodex.run();
                    });
                }
                else {
                    EditText id = field(WorkspaceText.tr("ID чата Codex"), codexThread[0], false);
                    AlertDialog picker = WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("ID чата Codex")).setView(id).setPositiveButton(WorkspaceText.tr("Выбрать"), null).setNegativeButton(WorkspaceText.tr("Отмена"), null).create();
                    picker.setOnShowListener(x -> picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(y -> {
                        String value = id.getText().toString().trim(); if (!CodexSessionShell.validThread(value)) { id.setError(WorkspaceText.tr("Некорректный ID")); return; }
                        String env=codexEnvironment[0],cwd=directoryInput(directory);
                        verifyCodexChat(env,cwd,value,(title,source)->{if(!picker.isShowing()||!env.equals(codexEnvironment[0])||!cwd.equals(directoryInput(directory)))return;codexChatEdited[0]=true;codexChat[0]="id";codexThread[0]=value;codexThreadName[0]=title;codexSourceDirectory[0]=source;codexConfirmedDirectory[0]=cwd;updateCodex.run();picker.dismiss();});
                    })); picker.show();
                }
            }).setNegativeButton(WorkspaceText.tr("Отмена"), null).show());
        chooseDirectory.setOnClickListener(v->{
            WorkspaceStore.Session location=new WorkspaceStore.Session();location.id=draft.id;location.environment=chosenEnvironment[0];location.codexEnvironment=codexEnvironment[0];location.prootIsolated=draft.prootIsolated&&chosenEnvironment[0].equals("proot:"+draft.prootAlias);
            location.sshHost=sshHost.getText().toString().trim();location.sshUser=sshUser.getText().toString().trim();location.sshAuth=chosenAuth[0];location.sshIdentity=identity.getText().toString().trim();location.sshEncryptedPassword=draft.sshEncryptedPassword;
            try{location.sshPort=Integer.parseInt(sshPort.getText().toString());}catch(NumberFormatException e){sshPort.setError(WorkspaceText.tr("Порт от 1 до 65535"));return;}
            showFileBrowser(location,directoryInput(directory),path->{directory.setText(path);if(name.getText().toString().trim().isEmpty())name.setText(new File(path).getName());});
        });
        directory.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int start,int count,int after){}
            public void onTextChanged(CharSequence t,int start,int before,int count){
                if(codexChat[0].equals("id")){codexConfirmedDirectory[0]="";updateCodex.run();}
            }
            public void afterTextChanged(Editable t){}
        });

        TextView agentUbuntu=text("",12,MUTED);agentUbuntu.setTag("agent-runtime-explanation");
        TextView codexLoginHint=text(tr("После запуска будет предложено войти в Codex, если вход ещё не выполнен.","After launch, you will be prompted to sign in to Codex if you are not already signed in."),12,MUTED);codexLoginHint.setTag("codex-login-hint");form.addView(codexLoginHint,0);
        Runnable[] updateLaunchForm={()->{}};
        Runnable updateEnvironment = () -> {
            if(chosenAgent[0].equals("gemini")&&GeminiCli.ANTIGRAVITY.equals(geminiAuth[0]))codexEnvironment[0]="ubuntu-ai";
            updateAgentLocation.run();
            codexLoginHint.setVisibility(chosenEnvironment[0].equals("codex")&&chosenAgent[0].equals("codex")?View.VISIBLE:View.GONE);
            resetEnvironmentCheck[0].run();environmentCheck.setVisibility(View.VISIBLE);
            agentUbuntu.setText(codexEnvironment[0].equals("ubuntu-ai")?tr("Агент работает в Ubuntu AI. Termux обеспечивает запуск и установку компонентов.","The agent runs in Ubuntu AI. Termux handles startup and component installation."):codexEnvironment[0].equals("ubuntu")?tr("Агент работает в обычной Ubuntu. Сохранена привязка существующего профиля. Termux обеспечивает запуск и установку компонентов.","The agent runs in ordinary Ubuntu. The existing profile binding is preserved. Termux handles startup and component installation."):tr("Codex работает напрямую в Termux. Сохранена привязка существующего профиля.","Codex runs directly in Termux. The existing profile binding is preserved."));agentUbuntu.setVisibility(chosenEnvironment[0].equals("codex")?View.VISIBLE:View.GONE);
            localFields.setVisibility(!chosenEnvironment[0].equals("ssh")&&!chosenEnvironment[0].equals("codex")?View.VISIBLE:View.GONE);
            if(chosenEnvironment[0].equals("ssh"))environmentCheck.setVisibility(View.GONE);
            localEnvironment.setText(tr("Окружение: ","Environment: ")+(chosenEnvironment[0].startsWith("proot:")?WorkspaceEnvironments.label(chosenEnvironment[0].substring(6)):chosenEnvironment[0].equals("ubuntu")?"Ubuntu":"Termux"));
            String loginAlias=chosenEnvironment[0].startsWith("proot:")?chosenEnvironment[0].substring(6):chosenEnvironment[0].equals("ubuntu")?"ubuntu":"";
            environmentLogin.setText(loginAlias.isEmpty()?tr("Вход: локальная оболочка Termux.","Entry: local Termux shell."):
                tr("Вход из Termux: ","Enter from Termux: ")+WorkspaceEnvironments.entryCommand(loginAlias,draft.prootIsolated&&loginAlias.equals(draft.prootAlias))+"\n"+
                (loginAlias.equals("ubuntu")?tr("Обычная Ubuntu. Для AI-агентов по умолчанию используется отдельная Ubuntu AI.","Ordinary Ubuntu. New AI agents use the separate Ubuntu AI by default."):
                tr("Команда открывает именно этот экземпляр. Обычная команда входа в Ubuntu откроет другое окружение.","This command opens this exact instance. The ordinary Ubuntu login command opens a different environment.")));
            sshFields.setVisibility(chosenEnvironment[0].equals("ssh") ? View.VISIBLE : View.GONE);
            agentFields.setVisibility(chosenEnvironment[0].equals("codex") ? View.VISIBLE : View.GONE);
            codexFields.setVisibility(chosenEnvironment[0].equals("codex") && chosenAgent[0].equals("codex") ? View.VISIBLE : View.GONE);
            openCodeFields.setVisibility(chosenAgent[0].equals("opencode") ? View.VISIBLE : View.GONE);
            geminiFields.setVisibility(chosenAgent[0].equals("gemini")?View.VISIBLE:View.GONE);
            claudeFields.setVisibility(chosenAgent[0].equals("claude")?View.VISIBLE:View.GONE);
            agentButton.setText(WorkspaceText.tr("Агент: ")+(chosenAgent[0].equals("gemini")?"Gemini CLI":chosenAgent[0].equals("claude")?"Claude Code":chosenAgent[0].equals("codex")?"Codex":"OpenCode"));
            int index = java.util.Arrays.asList(environments).indexOf(chosenEnvironment[0].equals("ssh")||chosenEnvironment[0].equals("codex")?chosenEnvironment[0]:"local");
            environment.setText(WorkspaceText.tr("Среда запуска: ") + environmentNames[Math.max(0, index)]);
            updateLaunchForm[0].run();
        };
        java.util.function.Supplier<WorkspaceStore.Session> checkProfile=()->{WorkspaceStore.Session p=draft.copy();p.environment=chosenEnvironment[0].equals("codex")?(chosenAgent[0].equals("codex")?"codex":"ubuntu"):chosenEnvironment[0];p.codexEnvironment=codexEnvironment[0];p.geminiAgent=chosenAgent[0].equals("gemini")&&chosenEnvironment[0].equals("codex");p.claudeAgent=chosenAgent[0].equals("claude")&&chosenEnvironment[0].equals("codex");p.aiAgent=chosenAgent[0].equals("opencode")&&chosenEnvironment[0].equals("codex")?"opencode":"";p.geminiAuth=geminiAuth[0];p.geminiCloudProject=geminiCloudProject.getText().toString().trim();p.geminiCloudLocation=geminiCloudLocation.getText().toString().trim();return p;};
        AgentPreparationCard preparationCard=new AgentPreparationCard(activity,environmentCheck,checkProfile);
        resetEnvironmentCheck[0]=()->{environmentCheck.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,0,0);preparationCard.refresh();};
        environmentCheck.setOnClickListener(v->{if(!chosenEnvironment[0].equals("codex")){String captured=chosenEnvironment[0];environmentSetup.check(captured,result->{if(!editorOpen[0]||closed||!captured.equals(chosenEnvironment[0]))return;environmentCheck.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,result.ready()?com.termux.R.drawable.workspace_environment_ready:0,0);environmentCheck.setCompoundDrawablePadding(dp(10));});return;}WorkspaceStore.Session p=checkProfile.get();String captured=AgentPreparation.key(p);AgentPreparationOperation.show(activity,p,plan->{if(!captured.equals(AgentPreparation.key(checkProfile.get()))||environmentCheck.getWindowToken()==null)return;environmentCheck.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,plan.ready()?com.termux.R.drawable.workspace_environment_ready:0,0);environmentCheck.setCompoundDrawablePadding(dp(10));});});
        TextWatcher cloudChanged=new TextWatcher(){public void beforeTextChanged(CharSequence t,int start,int count,int after){}public void onTextChanged(CharSequence t,int start,int before,int count){resetEnvironmentCheck[0].run();}public void afterTextChanged(Editable t){}};geminiCloudProject.addTextChangedListener(cloudChanged);geminiCloudLocation.addTextChangedListener(cloudChanged);
        updateEnvironment.run(); if(existing==null&&!launchAfterSave)form.addView(environment);form.addView(agentUbuntu);form.addView(localFields);form.addView(preparationCard);form.addView(sshFields); form.addView(agentFields); form.addView(codexFields);
        agentButton.setOnClickListener(v->WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Выбрать агента")).setItems(new String[]{"Codex","OpenCode","Claude Code","Gemini CLI"},(d,w)->{
            chosenAgent[0]=new String[]{"codex","opencode","claude","gemini"}[w];
            if(w>=0){if(java.util.Arrays.asList("","Codex","OpenCode","Claude Code","Gemini CLI").contains(name.getText().toString().trim()))name.setText(w==0?"Codex":w==1?"OpenCode":w==2?"Claude Code":"Gemini CLI");if(!(w==0&&existing!=null&&existing.environment.equals("codex")&&existing.codexEnvironment.equals("termux"))&&!AgentEnvironments.ubuntu(codexEnvironment[0]))codexEnvironment[0]="ubuntu-ai";if(AgentEnvironments.ubuntu(codexEnvironment[0])&&directory.getText().toString().equals(TermuxConstants.TERMUX_HOME_DIR_PATH))directory.setText("/root");}
            updateEnvironment.run();
        }).setNegativeButton(WorkspaceText.tr("Отмена"),null).show());
        localEnvironment.setOnClickListener(v->environmentSetup.choose(choice->{
            if(!editorOpen[0]||closed)return;
            String old=chosenEnvironment[0];chosenEnvironment[0]=choice.environment;
            if(!old.equals(choice.environment))directory.setText(choice.home);
            updateEnvironment.run();
        }));
        environment.setOnClickListener(v -> WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Среда запуска"))
            .setItems(environmentNames,(d,which)->{
                String before=chosenEnvironment[0];
                if(which==0){if(before.equals("codex")||before.equals("ssh")){chosenEnvironment[0]="termux";directory.setText(TermuxConstants.TERMUX_HOME_DIR_PATH);}}
                else if(which==1){chosenEnvironment[0]="ssh";if(directory.getText().toString().equals(TermuxConstants.TERMUX_HOME_DIR_PATH)||directory.getText().toString().equals("/root"))directory.setText("~");}
                else {chosenEnvironment[0]="codex";if(directory.getText().toString().equals(TermuxConstants.TERMUX_HOME_DIR_PATH))directory.setText("/root");if(name.getText().toString().trim().isEmpty())name.setText("Codex");}
                updateEnvironment.run();
            }).setNegativeButton(WorkspaceText.tr("Отмена"), null).show());
        LinearLayout commandFields = column(); form.addView(commandFields);
        List<EditText> startupFields = new ArrayList<>();
        startupFields.add(labeled(commandFields, WorkspaceText.tr("Команда 1 (необязательно)"), draft.startup, true));
        if (!draft.startup2.isEmpty() || !draft.startup3.isEmpty()) startupFields.add(labeled(commandFields, WorkspaceText.tr("Команда 2"), draft.startup2, true));
        if (!draft.startup3.isEmpty()) startupFields.add(labeled(commandFields, WorkspaceText.tr("Команда 3"), draft.startup3, true));
        TextView addCommand = button(WorkspaceText.tr("+ Команда"), false, () -> {});
        addCommand.setContentDescription(WorkspaceText.tr("Добавить команду запуска"));
        addCommand.setOnClickListener(v -> {
            if (startupFields.size() >= 3) return;
            startupFields.add(labeled(commandFields, WorkspaceText.tr("Команда ") + (startupFields.size() + 1), "", true));
            if (startupFields.size() == 3) addCommand.setVisibility(View.GONE);
        });
        if (startupFields.size() == 3) addCommand.setVisibility(View.GONE);
        form.addView(addCommand);
        Runnable toggleCommands = () -> {
            commandFields.setVisibility((chosenEnvironment[0].equals("codex")) ? View.GONE : View.VISIBLE);
            addCommand.setVisibility(chosenEnvironment[0].equals("codex") || startupFields.size() >= 3 ? View.GONE : View.VISIBLE);
        }; toggleCommands.run();
        environment.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) {} public void onTextChanged(CharSequence x, int a, int b, int c) { toggleCommands.run(); }
            public void afterTextChanged(Editable x) {}
        });
        TextView hint = text(tr("Окружения Termux: вход выполняется автоматически в выбранный экземпляр. Команда ручного входа показана выше; добавлять её в команды запуска не нужно. До трёх шагов, при ошибке остановка. Для Ubuntu используется Bash, для остальных систем — Bash или sh. SSH: каталог и команды выполняются на сервере с Bash; пароль и подтверждение ключа — в терминале.","Termux environments: automatically enter the selected instance. The manual entry command is shown above; do not add it to startup commands. Up to three steps, stopping after a failure. Ubuntu uses Bash; other systems use Bash or sh. SSH: directories and commands run on the server with Bash; password and host-key confirmation are handled in the terminal."), 12, MUTED);
        hint.setTag("terminal-launch-hint");hint.setPadding(0, dp(16), 0, 0); form.addView(hint);
        Runnable terminalHintVisibility=()->hint.setVisibility(chosenEnvironment[0].equals("codex")?View.GONE:View.VISIBLE);terminalHintVisibility.run();
        environment.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){terminalHintVisibility.run();}public void afterTextChanged(Editable s){}});
        LinearLayout connectionFields=column();connectionFields.setTag("agent-connection-fields");form.addView(connectionFields);
        EditText connectionCommand=labeled(connectionFields,tr("Команда подключения (необязательно)","Connection command (optional)"),draft.agentConnectionCommand,false);connectionCommand.setTag("agent-connection-command");connectionCommand.setContentDescription(tr("Команда подключения","Connection command"));
        connectionCommand.setHint("/absolute/path/to/launcher");
        connectionFields.addView(text(tr("Путь к запускателю внутри выбранного окружения, без аргументов. Оставьте пустым для обычного запуска.","Path to a launcher inside the selected environment, without arguments. Leave empty for a normal launch."),12,MUTED));
        Runnable toggleConnection=()->connectionFields.setVisibility(chosenEnvironment[0].equals("codex")&&AgentEnvironments.ubuntu(codexEnvironment[0])?View.VISIBLE:View.GONE);toggleConnection.run();
        environment.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){toggleConnection.run();}public void afterTextChanged(Editable s){}});
        form.removeView(connectionFields);form.addView(connectionFields);
        boolean createAgent=existing==null&&launchAfterSave&&initialEnvironment.equals("codex");
        if(createAgent){
            View nameLabel=form.getChildAt(form.indexOfChild(name)-1),directoryLabel=form.getChildAt(form.indexOfChild(directoryRow)-1);
            form.removeAllViews();((TextView)nameLabel).setText(tr("Название","Name"));((TextView)directoryLabel).setText(tr("Рабочая папка","Working folder"));
            for(View view:new View[]{nameLabel,name,directoryLabel,directoryRow})AgentLaunchForm.move(form,view);
            for(TextView label:new TextView[]{(TextView)nameLabel,(TextView)directoryLabel})label.setTextSize(11);
            for(EditText input:new EditText[]{name,directory,connectionCommand}){input.setTextSize(13);input.setMinHeight(dp(44));}
            LinearLayout modelSlot=AgentLaunchForm.slot(form,tr("Модель","Model"),"agent-create-model"),chatSlot=AgentLaunchForm.slot(form,tr("Чат","Chat"),"agent-create-chat"),rightsSlot=AgentLaunchForm.slot(form,tr("Права","Permissions"),"agent-create-permissions");
            LinearLayout permissionGroup=column();form.addView(permissionGroup);
            LinearLayout rightsDetails=AgentLaunchForm.details(permissionGroup,tr("Подробности прав","Permission details"),"agent-create-permission-details");
            AgentLaunchForm.move(rightsDetails,codexFields);
            LinearLayout claudeRights=column();claudeRights.setTag("claude-create-permissions");rightsDetails.addView(claudeRights);
            WorkspaceStore.Session claudeDraft=WorkspaceRestart.snapshot(draft);claudeDraft.claudeAgent=true;claudeDraft.environment="ubuntu";claudeDraft.aiAgent="";
            ClaudePermissions.Controls claudeControls=new ClaudePermissions.Controls(activity,claudeRights,claudeDraft,claudeModeButton);
            claudeControls.changed=()->{claudeMode[0]=claudeDraft.claudeMode;claudePrevious[0]=claudeDraft.claudeOrdinaryMode;};
            boolean[] claudeSupportStarted={false};
            LinearLayout agentOptions=AgentLaunchForm.slot(form,tr("Параметры агента","Agent settings"),"agent-create-options");AgentLaunchForm.move(agentOptions,agentFields);
            if(agentButton.getParent() instanceof ViewGroup)((ViewGroup)agentButton.getParent()).removeView(agentButton);
            AgentLaunchForm.move(form,connectionFields);
            TextView codexDefault=button(tr("По профилю CLI","CLI profile default"),false,()->WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(tr("Модель Codex","Codex model")).setMessage(tr("При запуске используется модель профиля CLI. Доступные модели можно выбрать после подключения чата. Эта форма не меняет настройки CLI.","Startup uses the CLI profile model. Available models can be selected after connecting the chat. This form does not change CLI settings.")).setPositiveButton(tr("Понятно","OK"),null).show());
            TextView antigravityModel=text(tr("По умолчанию в CLI","CLI default"),13,TEXT);
            TextView antigravityChat=text(tr("Новый чат","New chat"),13,TEXT);
            TextView antigravityRights=text(tr("По настройкам Antigravity CLI","Antigravity CLI settings"),13,TEXT);
            updateLaunchForm[0]=()->{
                boolean gemini=chosenAgent[0].equals("gemini"),claude=chosenAgent[0].equals("claude"),openCode=chosenAgent[0].equals("opencode");
                if(claude&&!claudeSupportStarted[0]){
                    claudeSupportStarted[0]=true;
                    ClaudePermissions.probe(activity,claudeRights,claudeDraft,claudeControls);
                }
                permissionGroup.setVisibility(claude||chosenAgent[0].equals("codex")?View.VISIBLE:View.GONE);
                claudeRights.setVisibility(claude?View.VISIBLE:View.GONE);
                claudeControls.refresh.run();
                AgentLaunchForm.selection(modelSlot,gemini?antigravityModel:claude?claudeModelButton:openCode?modelButton:codexDefault);
                AgentLaunchForm.selection(chatSlot,gemini?antigravityChat:claude?claudeChatButton:openCode?chatButton:codexChatButton);
                AgentLaunchForm.selection(rightsSlot,gemini?antigravityRights:claude?claudeModeButton:openCode?aiAccessButton:codexAccessButton);
            };
            updateLaunchForm[0].run();
        }
        final boolean separatePermissions=existing!=null&&isAgent(existing);
        if(separatePermissions){
            for(View control:new View[]{geminiModeButton,geminiAccessDetails,geminiFields.findViewWithTag("agent-unavailable-scope"),claudeModeButton,claudeAccessDetails,claudeFields.findViewWithTag("agent-unavailable-scope"),aiAccessButton,aiAccessDescription,aiProjectScope,aiScopeHint,modeButton,modeDescription,codexAccessButton,codexAccessDescription,codexScope,codexScopeNote,codexConfirm,codexApprovalHint})if(control!=null&&control.getParent() instanceof ViewGroup)((ViewGroup)control.getParent()).removeView(control);
        }
        AlertDialog dialog = WorkspaceDialogs.builder(activity).setTitle(existing == null ? launchAfterSave&&initialEnvironment.equals("codex")?tr("Создать чат","Create chat"):WorkspaceText.tr(launchAfterSave ? "Создать сессию" : "Создать пресет") : WorkspaceText.tr("Настройки сессии"))
            .setView(formScroll(form)).setPositiveButton(existing == null && launchAfterSave ? tr("Создать и открыть","Create and open") : WorkspaceText.tr("Сохранить"), null).setNegativeButton(createAgent?tr("Назад","Back"):WorkspaceText.tr("Отмена"), null).create();
        if(createAgent){AgentLaunchForm.creationTitle(dialog,newChatTitle(chosenAgent[0]),true);AgentLaunchForm.creationWindow(dialog);}
        if(existing==null&&launchAfterSave&&!createAgent){dialog.setButton(AlertDialog.BUTTON_NEGATIVE,null,(android.content.DialogInterface.OnClickListener)null);dialog.setButton(AlertDialog.BUTTON_NEUTRAL,tr("Отмена","Cancel"),(d,w)->dialog.cancel());}
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if(separatePermissions){
                // A session form must never overwrite permissions changed independently by native events.
                geminiMode[0]=existing.geminiMode;claudeMode[0]=existing.claudeMode;claudePrevious[0]=existing.claudeOrdinaryMode;aiMode[0]=existing.aiMode;aiAccess[0]=existing.aiAccess;codexAccess[0]=existing.codexAccess;codexConfirm.setChecked(!CodexSessionShell.approval(existing).equals("never"));aiProjectScope.setChecked(existing.aiProjectOnly);AgentPermissionsUi.copyPolicy(existing,draft);
            }
            if (name.getText().toString().trim().isEmpty()) { name.setError(WorkspaceText.tr("Укажите название")); return; }
            String agentConnection=connectionCommand.getText().toString().trim();if(chosenEnvironment[0].equals("codex")&&!AgentConnection.valid(agentConnection)){connectionCommand.setError(tr("Укажите абсолютный путь к запускателю без управляющих символов","Enter an absolute launcher path without control characters"));return;}
            boolean connectionEdited=!draft.agentConnectionCommand.equals(agentConnection);

            String selectedDirectory=directoryInput(directory);
            if (!validDirectoryInput(directory,selectedDirectory)) return;
            String nextAlias=chosenEnvironment[0].startsWith("proot:")?chosenEnvironment[0].substring(6):"";
            if(existing!=null&&(!existing.prootAlias.isEmpty()||!nextAlias.isEmpty())&&liveFor(existing)!=null&&liveFor(existing).isRunning()&&(!existing.prootAlias.equals(nextAlias)||!existing.environment.equals(nextAlias.isEmpty()?chosenEnvironment[0]:"termux"))){activity.showToast(tr("Сначала закройте сессию, чтобы сменить окружение.","Close the session before changing its environment."),true);return;}
            boolean selectedGemini=chosenEnvironment[0].equals("codex")&&chosenAgent[0].equals("gemini");
            if(selectedGemini&&geminiAuth[0].equals("vertex")){
                if(!GeminiCli.validCloudProject(geminiCloudProject.getText().toString().trim())){geminiCloudProject.setError(tr("Укажите ID облачного проекта, например my-project-123, а не путь к папке","Enter a cloud project ID, for example my-project-123, not a folder path"));return;}
                if(!GeminiCli.validCloudLocation(geminiCloudLocation.getText().toString().trim())){geminiCloudLocation.setError(tr("Укажите global или регион, например us-central1","Enter global or a location such as us-central1"));return;}
            }
            if(existing!=null&&liveFor(existing)!=null&&liveFor(existing).isRunning()&&(existing.geminiAgent||selectedGemini)
                &&(existing.geminiAgent!=selectedGemini||!existing.geminiAuth.equals(geminiAuth[0])||geminiAuth[0].equals("vertex")&&(!existing.geminiCloudProject.equals(geminiCloudProject.getText().toString().trim())||!existing.geminiCloudLocation.equals(geminiCloudLocation.getText().toString().trim()))||!existing.geminiModel.equals(geminiModel[0])||!existing.geminiMode.equals(geminiMode[0])||!existing.geminiChat.equals(geminiChat[0])||!existing.geminiThread.equals(geminiThread[0]))) {
                activity.showToast(WorkspaceText.tr("Сначала закройте сессию, чтобы сменить агента, подключение или уровень доступа."),true);return;
            }
            boolean selectedClaude=chosenEnvironment[0].equals("codex")&&chosenAgent[0].equals("claude");
            if(liveAgentChangeBlocked(existing,existing==null?null:liveFor(existing),chosenEnvironment[0].equals("codex")?chosenAgent[0]:"")){
                activity.showToast(tr("Сначала закройте чат, чтобы сменить агента.","Close the chat before changing its agent."),true);return;
            }
            if(existing!=null&&liveFor(existing)!=null&&liveFor(existing).isRunning()&&(existing.claudeAgent||selectedClaude)
                &&(existing.claudeAgent!=selectedClaude||!existing.claudeModel.equals(claudeModel[0])||!existing.claudeMode.equals(claudeMode[0])||!existing.claudeChat.equals(claudeChat[0])||!existing.claudeThread.equals(claudeThread[0]))) {
                activity.showToast(WorkspaceText.tr("Сначала закройте сессию, чтобы сменить агента, подключение или уровень доступа."),true);return;
            }
            if(existing!=null&&liveFor(existing)!=null&&liveFor(existing).isRunning()&&!existing.codexEnvironment.equals(codexEnvironment[0])){activity.showToast(tr("Сначала закройте сессию, чтобы сменить Ubuntu","Close the session before changing Ubuntu"),true);return;}
            if(existing!=null&&liveFor(existing)!=null&&liveFor(existing).isRunning()&&(!existing.aiAgent.isEmpty()||chosenAgent[0].equals("opencode"))&&(!existing.aiAgent.equals(chosenEnvironment[0].equals("codex")&&chosenAgent[0].equals("opencode")?"opencode":"")||!existing.aiConnection.equals(aiConnection[0])||!existing.aiAccess.equals(aiAccess[0])||!existing.environment.equals(chosenAgent[0].equals("opencode")&&chosenEnvironment[0].equals("codex")?"ubuntu":chosenEnvironment[0]))){activity.showToast(WorkspaceText.tr("Сначала закройте сессию, чтобы сменить агента, подключение или уровень доступа."),true);return;}
            boolean aiChatEdited=!initialAiChat.equals(aiChat[0])||!initialAiThread.equals(aiThread[0])||!initialAiConnection.equals(aiConnection[0]);
            if(existing!=null){
                TerminalSession current=liveFor(existing);
                boolean reserved=current!=null && current.isRunning();
                boolean identityChanged=codexChatEdited[0]||aiChatEdited||!existing.codexEnvironment.equals(codexEnvironment[0])
                    ||!AgentPreparation.agent(existing).equals(chosenEnvironment[0].equals("codex")?chosenAgent[0]:"");
                if(reserved&&identityChanged&&(existing.environment.equals("codex")||existing.aiAgent.equals("opencode"))){
                    activity.showToast(tr("Сначала закройте чат, чтобы сменить разговор или окружение.","Close the chat before changing its conversation or environment."),true);return;
                }
                // Native events can discover the actual thread while the form is open.
                if(!codexChatEdited[0]){
                    codexChat[0]=existing.codexChat;codexThread[0]=existing.codexThread;codexThreadName[0]=existing.codexThreadName;codexSourceDirectory[0]=existing.codexSourceDirectory;
                    if(existing.environment.equals("codex")&&existing.codexChat.equals("id")&&CodexSessionShell.validThread(existing.codexThread)
                        &&editorRunSocket.equals(existing.codexSocketId)&&editorRunHandle.equals(existing.handle)
                        &&selectedDirectory.equals(existing.directory)&&codexEnvironment[0].equals(existing.codexEnvironment)
                        &&!existing.codexSourceDirectory.isEmpty()&&CodexProjects.matches(existing.codexEnvironment,existing.directory,existing.codexSourceDirectory))
                        codexConfirmedDirectory[0]=selectedDirectory;
                }
                if(!aiChatEdited){aiChat[0]=existing.aiChat;aiThread[0]=existing.aiThread;}
            }
            if(chosenEnvironment[0].equals("codex")&&chosenAgent[0].equals("codex")&&codexChat[0].equals("id")&&!codexConfirmedDirectory[0].equals(selectedDirectory)) {
                String env=codexEnvironment[0],cwd=selectedDirectory,thread=codexThread[0];
                verifyCodexChat(env,cwd,thread,(title,source)->{if(!dialog.isShowing()||!env.equals(codexEnvironment[0])||!cwd.equals(directoryInput(directory))||!thread.equals(codexThread[0]))return;codexSourceDirectory[0]=source;codexConfirmedDirectory[0]=cwd;codexThreadName[0]=title;dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();});return;
            }

            int port = 22;
            if (chosenEnvironment[0].equals("ssh")) {
                if (!SshSessionShell.validHost(sshHost.getText().toString().trim())) { sshHost.setError(WorkspaceText.tr("Укажите адрес без пробелов, пользователя и порта")); return; }
                if (!SshSessionShell.validUser(sshUser.getText().toString().trim())) { sshUser.setError(WorkspaceText.tr("Укажите пользователя SSH")); return; }
                try { port = Integer.parseInt(sshPort.getText().toString()); } catch (NumberFormatException e) { port = 0; }
                if (!SshSessionShell.validPort(port)) { sshPort.setError(WorkspaceText.tr("Порт от 1 до 65535")); return; }
            }
            boolean sshPasswordMode = chosenEnvironment[0].equals("ssh") && chosenAuth[0].equals("password");
            if (chosenEnvironment[0].equals("ssh") && chosenAuth[0].equals("key")) {
                String path = identity.getText().toString().trim();
                if (!SshSessionShell.validIdentity(path) || !new File(resolve(path)).isFile() || !new File(resolve(path)).canRead()) {
                    identity.setError(WorkspaceText.tr("Укажите доступный файл ключа: /путь или ~/путь")); return;
                }
            }
            boolean sameConnection = draft.sshHost.equals(sshHost.getText().toString().trim())
                && draft.sshUser.equals(sshUser.getText().toString().trim()) && draft.sshPort == port;
            String encrypted = sshPasswordMode && rememberPassword.isChecked() && sameConnection ? draft.sshEncryptedPassword : "";
            char[] secret = new char[password.length()]; android.text.TextUtils.getChars(password.getText(), 0, secret.length, secret, 0);
            if (sshPasswordMode && (password.getText().toString().contains("\n") || password.getText().toString().contains("\r") || password.getText().toString().indexOf('\0') >= 0 || secret.length > 256)) {
                java.util.Arrays.fill(secret, '\0'); password.setError(WorkspaceText.tr("Пароль до 256 символов, без переносов строки")); return;
            }
            if (sshPasswordMode && rememberPassword.isChecked() && encrypted.isEmpty() && secret.length == 0) {
                password.setError(WorkspaceText.tr("Введите пароль для сохранения")); return;
            }
            if (sshPasswordMode && rememberPassword.isChecked() && secret.length > 0) {
                WorkspaceStore.Session binding = new WorkspaceStore.Session(); binding.id = draft.id;
                binding.sshHost = sshHost.getText().toString().trim(); binding.sshUser = sshUser.getText().toString().trim(); binding.sshPort = port;
                try { encrypted = SshPasswordVault.encrypt(binding, secret); }
                catch (java.security.GeneralSecurityException | RuntimeException e) {
                    java.util.Arrays.fill(secret, '\0'); password.setError(WorkspaceText.tr("Keystore недоступен. Отключите запоминание или повторите.")); return;
                }
            }
            String nextGeminiKey=geminiStoredKey[0];
            if(selectedGemini&&geminiAuth[0].equals("api")&&geminiApiKey.length()>0){
                char[] apiSecret=new char[geminiApiKey.length()];android.text.TextUtils.getChars(geminiApiKey.getText(),0,apiSecret.length,apiSecret,0);
                try{if(!GeminiApiKeyVault.valid(apiSecret)){geminiApiKey.setError(tr("Ключ до 4096 символов, без пробелов и переносов строки","Key up to 4096 characters, without spaces or line breaks"));return;}nextGeminiKey=GeminiApiKeyVault.encrypt(draft,apiSecret);}
                catch(java.security.GeneralSecurityException|RuntimeException e){geminiApiKey.setError(tr("Не удалось защитить ключ через Android Keystore. Повторите или используйте вход CLI.","Could not protect the key with Android Keystore. Retry or use CLI authentication."));return;}
                finally{java.util.Arrays.fill(apiSecret,'\0');java.util.Arrays.fill(secret,'\0');}
            }
            draft.geminiEncryptedKey=nextGeminiKey;geminiApiKey.setText("");
            char[] oldSecret = pendingSshPasswords.remove(draft.id); if (oldSecret != null) java.util.Arrays.fill(oldSecret, '\0');
            if (sshPasswordMode && secret.length > 0 && !rememberPassword.isChecked()) pendingSshPasswords.put(draft.id, secret.clone());
            java.util.Arrays.fill(secret, '\0'); password.setText("");
            draft.agentConnectionCommand=chosenEnvironment[0].equals("codex")?agentConnection:"";
            draft.sshAuth = chosenAuth[0]; draft.sshIdentity = identity.getText().toString().trim(); draft.sshEncryptedPassword = encrypted;
            draft.sshHost = sshHost.getText().toString().trim(); draft.sshUser = sshUser.getText().toString().trim();
            draft.sshPort = port; draft.sshKeepOpen = sshKeepOpen.isChecked();
            if(selectedGemini&&geminiAuth[0].equals("vertex")){draft.geminiCloudProject=geminiCloudProject.getText().toString().trim();draft.geminiCloudLocation=geminiCloudLocation.getText().toString().trim();}
            draft.geminiAgent=selectedGemini;
            if(selectedGemini){
                draft.geminiAuth=geminiAuth[0];draft.geminiModel=geminiModel[0];draft.geminiMode=geminiMode[0];
                draft.geminiChat=geminiChat[0];draft.geminiThread=geminiThread[0];
            }
            if(VertexConnection.selected(draft)&&!draft.geminiCloudProject.isEmpty())VertexConnection.remember(activity,draft.geminiCloudProject,draft.geminiCloudLocation);
            draft.claudeAgent=selectedClaude;draft.claudeModel=claudeModel[0];draft.claudeMode=claudeMode[0];draft.claudeOrdinaryMode=ClaudePermissions.ordinary(claudeMode[0])?claudeMode[0]:claudePrevious[0];draft.claudeChat=claudeChat[0];draft.claudeThread=claudeThread[0];
            draft.aiAgent=chosenEnvironment[0].equals("codex")&&chosenAgent[0].equals("opencode")?"opencode":"";
            if(draft.aiAgent.equals("opencode"))draft.environment="ubuntu";
            if(aiChatEdited&&(!draft.aiConnection.equals(aiConnection[0]) || aiChat[0].equals("new") || !draft.aiSavedThread.equals(aiThread[0])))draft.aiSavedThread="";
            draft.aiConnection=aiConnection[0];draft.aiModel=aiModel[0];draft.aiVariant=aiVariant[0];draft.aiMode=aiMode[0];draft.aiAccess=aiAccess[0];draft.aiChat=aiChat[0];draft.aiThread=aiThread[0];
            if(existing!=null&&codexChatEdited[0])draft.codexBindingBlockedRun=draft.codexSocketId;
            draft.codexConfirmActions=codexConfirm.isChecked();draft.aiProjectOnly=aiProjectScope.isChecked();draft.codexEnvironment = codexEnvironment[0]; draft.codexAccess = codexAccess[0]; draft.codexChat = codexChat[0]; draft.codexThread = codexThread[0]; draft.codexThreadName = codexThreadName[0];draft.codexSourceDirectory=codexSourceDirectory[0];
            if(separatePermissions)AgentPermissionsUi.copyPolicy(existing,draft);
            draft.prootIsolated=draft.prootIsolated&&draft.prootAlias.equals(nextAlias);
            draft.prootAlias=chosenEnvironment[0].startsWith("proot:")?chosenEnvironment[0].substring(6):"";
            draft.environment = (draft.aiAgent.equals("opencode")||draft.claudeAgent||draft.geminiAgent)?"ubuntu":chosenEnvironment[0].startsWith("proot:")?"termux":chosenEnvironment[0]; draft.name = name.getText().toString().trim(); draft.directory = selectedDirectory; draft.startup = startupFields.get(0).getText().toString();
            draft.startup2 = startupFields.size() > 1 ? startupFields.get(1).getText().toString() : "";
            draft.startup3 = startupFields.size() > 2 ? startupFields.get(2).getText().toString() : ""; if(draft.aiAgent.equals("opencode")||draft.claudeAgent||draft.geminiAgent){draft.startup="";draft.startup2="";draft.startup3="";}
            if(connectionEdited&&existing!=null&&!codexChatEdited[0]&&liveFor(draft)!=null&&liveFor(draft).isRunning()){
                CodexStatus active=codexStatuses.get(draft.id);if(active!=null)CodexProjects.bind(draft,active);
            }
            draft.updated = System.currentTimeMillis();
            String catalogAgent=AgentPreparation.agent(draft);String chosenId=draft.claudeAgent&&draft.claudeChat.equals("id")?draft.claudeThread:draft.geminiAgent&&draft.geminiChat.equals("id")?draft.geminiThread:draft.aiAgent.equals("opencode")&&draft.aiChat.equals("resume")?draft.aiThread:draft.environment.equals("codex")&&draft.codexChat.equals("id")?draft.codexThread:"";
            if(existing==null&&!chosenId.isEmpty()&&chatOccupied(catalogAgent,draft.codexEnvironment,draft.geminiAgent?draft.geminiAuth:draft.aiConnection,chosenId)){activity.showToast(tr("Чат уже открыт в другой сессии","Chat is already open in another session"),true);return;}
            draft.restoreReview=false;
            if (existing == null) { draft.saved = !launchAfterSave; if(draft.saved&&!store.sessions.contains(draft))store.sessions.add(draft); }
            TerminalSession live = liveFor(draft);
            saveForm(dialog,form,()->{if(live!=null)live.mSessionName=draft.name;refresh();
            if (existing == null && launchAfterSave) {
                draft.initializeProjectGit=createAgent&&ProjectFiles.startsNewProjectGit(draft);
                launchNew(draft,true);
            }
            else if (live != null) activity.showToast(connectionEdited?tr("Команда подключения сохранена. Применится после перезапуска этой сессии. Текущий процесс не изменён.","Connection command saved. Restart this session to apply it. The current process is unchanged."):tr("Имя обновлено. Каталог, команды и права применятся при следующем запуске; текущая сессия не изменена.","Name updated. Directory, commands and permissions apply on next launch; the current session is unchanged."), true);
            });
        }));
        dialog.setOnDismissListener(d -> {editorOpen[0]=false;preparationCard.close();password.setText("");geminiApiKey.setText("");}); dialog.show();
        if(createAgent){
            AgentLaunchForm.creationWindow(dialog);
            new AgentCreationSteps(dialog,agentChooser,agent->{
                chosenAgent[0]=agent;updateEnvironment.run();
                ((TextView)dialog.getWindow().getDecorView().findViewWithTag("agent-create-title")).setText(newChatTitle(agent));
            });
        }

    }
    private interface ChatChoice {void chosen(String id,String name,String sourceDirectory);}
    private boolean chatOccupied(String agent,String environment,String connection,String id){
        return chatOccupied(agent,environment,connection,id,null);
    }
    private boolean chatOccupied(String agent,String environment,String connection,String id,WorkspaceStore.Session except){
        for(WorkspaceStore.Session p:store.sessions){TerminalSession running=liveFor(p);if(!AgentPreparation.agent(p).equals(agent)||!p.codexEnvironment.equals(environment))continue;
            if(agent.equals("gemini")&&GeminiCli.antigravity(p)!=(except!=null?GeminiCli.antigravity(except):GeminiCli.ANTIGRAVITY.equals(connection)))continue;
            if(running==null || !running.isRunning())continue;
            if(p==except)continue;
            String thread=agent.equals("claude")?p.claudeThread:agent.equals("gemini")?p.geminiThread:agent.equals("opencode")?(!p.aiSavedThread.isEmpty()?p.aiSavedThread:p.aiThread):p.codexThread;
            if(thread.equals(id)&&(!agent.equals("opencode")||p.aiConnection.equals(connection)))return true;
        }return false;
    }
    private boolean rejectOccupiedChat(WorkspaceStore.Session p){
        String agent=AgentPreparation.agent(p);
        String id=p.claudeAgent&&p.claudeChat.equals("id")?p.claudeThread:p.geminiAgent&&p.geminiChat.equals("id")?p.geminiThread:p.aiAgent.equals("opencode")&&p.aiChat.equals("resume")?p.aiThread:p.environment.equals("codex")&&p.codexChat.equals("id")?p.codexThread:"";
        if(id.isEmpty()||!chatOccupied(agent,p.codexEnvironment,p.aiConnection,id,p))return false;
        activity.showToast(tr("Чат уже открыт в другой сессии","Chat is already open in another session"),true);return true;
    }
    private void chooseNativeChat(String agent,String environment,String cwd,String connection,java.util.function.BiConsumer<String,String> selected){
        String project=CodexProjects.directory(environment,cwd);if(project.isEmpty()){activity.showToast(WorkspaceText.tr("Укажите абсолютный рабочий каталог"),true);return;}
        AgentChatCatalogUi.Backend backend;
        if(agent.equals("opencode")){WorkspaceStore.Session query=agentQueryProfile(environment);query.directory=project;backend=new AgentChatCatalogUi.Backend(){public JSONObject page(String cursor)throws Exception{return AiAgents.call(activity,connection,query,new JSONObject().put("op","sessions"));}public void close(){}};}
        else backend=AgentChatCatalogUi.history(activity,agent,environment,project);
        new AgentChatCatalogUi(activity,backend,id->chatOccupied(agent,environment,connection,id),entry->selected.accept(entry.optString("id"),entry.optString("name",entry.optString("id")))).show(tr("Существующий чат · ","Existing chat · ")+agent);
    }
    private void chooseCodexChat(String environment,String directory,ChatChoice choice) {
        String cwd=CodexProjects.directory(environment,directory);
        if(cwd.isEmpty()){activity.showToast(WorkspaceText.tr("Укажите абсолютный рабочий каталог"),true);return;}
        LinearLayout body=column();body.setPadding(dp(12),dp(4),dp(12),dp(8));
        TextView loading=text(WorkspaceText.tr("Загрузка истории…"),13,MUTED);body.addView(loading);
        EditText search=field(WorkspaceText.tr("Найти чат или каталог"),"",false);body.addView(search);
        LinearLayout filters=row();body.addView(filters);
        TextView all=button(WorkspaceText.tr("Все чаты"),false,()->{}),project=button(WorkspaceText.tr("Чаты этой папки"),false,()->{});all.setTextSize(12);project.setTextSize(12);all.setTextColor(ACCENT);
        filters.addView(all,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams projectParams=new LinearLayout.LayoutParams(0,-2,1);projectParams.setMarginStart(dp(6));filters.addView(project,projectParams);
        ScrollView scroll=new ScrollView(activity);LinearLayout rows=column();scroll.addView(rows);body.addView(scroll,new LinearLayout.LayoutParams(-1,dp(280)));
        AlertDialog dialog=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Выбрать чат Codex")).setView(body)
            .setPositiveButton(WorkspaceText.tr("Продолжить выбранный чат"),null).setNeutralButton(WorkspaceText.tr("Новый чат в этой папке"),(d,w)->choice.chosen("",WorkspaceText.tr("Новый чат"),""))
            .setNegativeButton(WorkspaceText.tr("Отмена"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false));dialog.show();
        codexReader.execute(()->{
            List<CodexChatCatalog.Entry> chats=new ArrayList<>();String failure=null;
            WorkspaceStore.Session profile=new WorkspaceStore.Session();profile.codexEnvironment=environment;
            try(CodexRpc rpc=CodexRpc.history(activity,profile)) {
                String cursor=null;for(int page=0;page<10;page++) {
                    org.json.JSONObject data=rpc.call("thread/list",CodexChatCatalog.params(cursor));org.json.JSONArray entries=data.getJSONArray("data");
                    for(int i=0;i<entries.length();i++){CodexChatCatalog.Entry entry=CodexChatCatalog.parse(entries.getJSONObject(i));if(entry!=null)chats.add(entry);}
                    cursor=data.isNull("nextCursor")?null:data.optString("nextCursor",null);if(cursor==null||cursor.isEmpty())break;
                }
            }catch(Exception e){failure=WorkspaceText.tr("Не удалось прочитать всю историю. Проверьте Codex и авторизацию в выбранной среде.");}
            String error=failure;activity.runOnUiThread(()->{
                if(closed||!dialog.isShowing())return;
                loading.setText(error!=null?error:AgentEnvironments.label(environment)+WorkspaceText.tr(" · новый каталог: ")+cwd+(chats.isEmpty()?WorkspaceText.tr("\nСохранённых чатов пока нет."):""));
                if(error!=null){TextView retry=button(tr("Повторить","Retry"),false,()->{dialog.dismiss();chooseCodexChat(environment,cwd,choice);});body.addView(retry);}
                int[] selected={-1};boolean[] projectOnly={false};Runnable[] render=new Runnable[1];
                render[0]=()->{
                    rows.removeAllViews();all.setTextColor(projectOnly[0]?MUTED:ACCENT);project.setTextColor(projectOnly[0]?ACCENT:MUTED);int shown=0;
                    for(int i=0;i<chats.size();i++) {
                        CodexChatCatalog.Entry entry=chats.get(i);if(!CodexChatCatalog.visible(entry,environment,cwd,projectOnly[0],search.getText().toString()))continue;
                        final int index=i;String subtitle=entry.cwd.isEmpty()?WorkspaceText.tr("Каталог неизвестен"):entry.cwd;
                        if(entry.updated>0)subtitle+=" · "+android.text.format.DateFormat.format("dd.MM HH:mm",entry.updated*1000);
                        TextView item=button(entry.name+(selected[0]==i?"  ✓":"")+"\n"+subtitle,false,()->{selected[0]=index;dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);render[0].run();});
                        item.setTextSize(13);item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);item.setTextColor(selected[0]==i?ACCENT:TEXT);item.setMaxLines(3);item.setEllipsize(TextUtils.TruncateAt.END);
                        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);rows.addView(item,lp);shown++;
                    }
                    if(shown==0&&error==null)rows.addView(text(projectOnly[0]?WorkspaceText.tr("Чатов этой папки нет. Выберите «Все чаты»."):WorkspaceText.tr("Нет подходящих чатов"),13,MUTED));
                    if(selected[0]>=0&&!CodexChatCatalog.visible(chats.get(selected[0]),environment,cwd,projectOnly[0],search.getText().toString()))selected[0]=-1;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(selected[0]>=0);
                };
                all.setOnClickListener(v->{projectOnly[0]=false;render[0].run();});project.setOnClickListener(v->{projectOnly[0]=true;render[0].run();});
                search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int c,int f){}public void onTextChanged(CharSequence t,int a,int b,int c){render[0].run();}public void afterTextChanged(Editable t){}});render[0].run();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(selected[0]<0)return;CodexChatCatalog.Entry entry=chats.get(selected[0]);verifyCodexChat(environment,cwd,entry.id,(title,source)->{if(dialog.isShowing()){choice.chosen(entry.id,title,source);dialog.dismiss();}});});
            });
        });
    }
    private void confirmCodexDirectory(String environment,String target,String source,Runnable accepted) {
        if(CodexProjects.matches(environment,target,source)){accepted.run();return;}
        WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Продолжить чат в другой папке?"))
            .setMessage(WorkspaceText.tr("Исходный каталог:\n")+source+WorkspaceText.tr("\n\nНовый рабочий каталог:\n")+CodexProjects.directory(environment,target)+WorkspaceText.tr("\n\nИстория останется прежней. В ней могут быть старые задачи и пути. Файлы не переносятся; права остаются выбранными в настройках сессии."))
            .setPositiveButton(WorkspaceText.tr("Продолжить в новой папке"),(d,w)->accepted.run()).setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
    }
    private void verifyCodexChat(String environment,String cwd,String id,java.util.function.BiConsumer<String,String> choice) {
        TextView waiting=text(WorkspaceText.tr("Проверка истории и каталога…"),14,MUTED);waiting.setPadding(dp(16),dp(16),dp(16),dp(16));
        AlertDialog progress=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Проверка чата")).setView(waiting).setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
        codexReader.execute(()->{
            WorkspaceStore.Session profile=new WorkspaceStore.Session();profile.codexEnvironment=environment;String title=null,source=null;
            try(CodexRpc rpc=CodexRpc.history(activity,profile)){
                org.json.JSONObject chat=rpc.call("thread/read",new org.json.JSONObject().put("threadId",id).put("includeTurns",false)).getJSONObject("thread");
                String original=chat.optString("cwd","");if(original.startsWith("/")&&!CodexProjects.directory(environment,original).isEmpty()){source=original;title=chat.optString("name",id);if(title.isEmpty()||title.equals("null"))title=id;}
            }catch(Exception ignored){}
            String result=title,origin=source;activity.runOnUiThread(()->{if(closed||!progress.isShowing())return;progress.dismiss();if(result==null)activity.showToast(WorkspaceText.tr("Чат недоступен или исходный каталог неизвестен. Проверьте ID и выбранную среду."),true);else confirmCodexDirectory(environment,cwd,origin,()->{if(!closed)choice.accept(result,origin);});});
        });
    }
    private WorkspaceStore.Session currentCodex() {
        TerminalSession live = activity.getCurrentSession();
        if (live == null || !live.isRunning()) return null;
        WorkspaceStore.Session profile = profileFor(live);
        return profile != null && profile.environment.equals("codex") ? profile : null;
    }
    private void refreshCliBadges(){if(!closed&&sidebar!=null)sidebar.refreshSessions();}
    private void checkCliWhenReady(WorkspaceStore.Session owner,TerminalSession terminal){
        AgentCliUpdate.Target target=AgentCliUpdate.capture(owner);
        if(target==null)return;
        File files=activity.getFilesDir();
        final File channel;
        switch(target.agent){
            case CODEX:channel=new File(CodexSessionShell.socket(files,owner).getPath()+".chat");break;
            case CLAUDE:channel=new File(ClaudeCode.directory(files),target.runId+".sock");break;
            case ANTIGRAVITY:channel=new File(GeminiCli.directory(files),target.runId+".sock");break;
            default:return;
        }
        final long deadline=android.os.SystemClock.elapsedRealtime()+5*60*1000L;
        codexHandler.post(new Runnable(){
            @Override public void run(){
                if(closed||!terminal.isRunning()||!store.sessions.contains(owner)||!target.sameRun(AgentCliUpdate.capture(owner)))return;
                if(channel.exists())cliUpdate.checkForRun(owner,WorkspaceController.this::refreshCliBadges);
                else if(android.os.SystemClock.elapsedRealtime()<deadline)codexHandler.postDelayed(this,1000);
            }
        });
    }
    private void renderCodexStatus() {
        codexModelsUpdate.run();
        geminiLiveUi.syncPermissionVisibility();agentReceiptsUi.syncVisibility();
        if (codexStatus == null) return;
        if(desktopSessionBar!=null)desktopSessionBar.working(false);desktopSessionBar=null;
        codexStatus.removeAllViews();
        TerminalSession aiLive=activity.getCurrentSession();WorkspaceStore.Session ai=aiLive==null?null:profileFor(aiLive);
        if(ai!=null&&aiLive.isRunning()&&agentChatUi!=null&&agentChatUi.structured()){
            cliUpdate.checkForRun(ai,this::refreshCliBadges);
        }
        if(GeminiCli.antigravity(ai)&&aiLive.isRunning()){
            codexStatus.setVisibility(screen==Screen.TERMINAL?View.VISIBLE:View.GONE);
            TextView chip=AgentStatusUi.chip(activity,"Antigravity CLI",tr("Терминал Antigravity","Antigravity terminal"),agentChatUi::terminal);
            AgentStatusUi.attach(codexStatus,chip);return;
        }
        if(ai!=null&&ai.geminiAgent&&aiLive.isRunning()) {
            codexStatus.setVisibility(screen==Screen.TERMINAL?View.VISIBLE:View.GONE);
            geminiLiveUi.render(codexStatus,ai);return;
        }
        if(ai!=null&&ai.claudeAgent&&aiLive.isRunning()) {
            codexStatus.setVisibility(screen==Screen.TERMINAL?View.VISIBLE:View.GONE);
            claudeLiveUi.render(codexStatus,ai);return;
        }
        if(ai!=null&&ai.aiAgent.equals("opencode")&&aiLive.isRunning()){codexStatus.setVisibility(screen==Screen.TERMINAL?View.VISIBLE:View.GONE);TextView chip=AgentStatusUi.chip(activity,AgentStatusUi.compact(codexStatus)?agentChatUi.modelLabel(ai):"OpenCode · "+agentChatUi.modelLabel(ai)+"\n"+ai.aiMode+" · "+AiAgentsUi.accessLabel(ai.aiAccess)+" ›",tr("Статус и модель OpenCode","OpenCode status and model"),()->new OpenCodeStatusUi(activity,ai,()->{store.save();agentChatUi.modelChanged(ai);renderCodexStatus();},null).showModels());AgentStatusUi.attach(codexStatus,chip);return;}
        if(aiLive!=null&&aiLive.isRunning()&&WorkspaceDesktop.eligible(ai)){
            codexStatus.setVisibility(screen==Screen.TERMINAL?View.VISIBLE:View.GONE);
            desktopSessionBar=new DesktopSessionBar(activity,desktopUi==null?tr("Терминал","Terminal"):desktopUi.label(),()->{if(desktopUi!=null)desktopUi.menu();},()->{if(desktopUi!=null)desktopUi.openPrograms();});
            LinearLayout.LayoutParams desktopRow=new LinearLayout.LayoutParams(-1,-2);desktopRow.topMargin=desktopRow.bottomMargin=dp(6);codexStatus.addView(desktopSessionBar,desktopRow);updateDesktopProgramsBorder();return;
        }
        WorkspaceStore.Session profile = currentCodex();
        CodexStatus prior = profile == null ? null : codexStatuses.get(profile.id);
        boolean ended = profile != null && prior != null && prior.updated > 0 && liveFor(profile) == null;
        codexStatus.setVisibility(screen == Screen.TERMINAL && profile != null && !ended ? View.VISIBLE : View.GONE);
        if (profile == null) return;
        CodexStatus status = codexStatuses.get(profile.id);
        String label = status == null ? WorkspaceText.tr("Codex · подключение…") : !status.error.isEmpty() ? WorkspaceText.tr("Codex · нет данных ›") : (status.model.isEmpty()?"Codex":status.model)+(status.effort.isEmpty()?"":" · "+effortName(status.effort))+"  "+status.summary()+" ›";
        if(status!=null&&status.error.isEmpty())label="Codex · "+(status.model.isEmpty()?tr("Модель не указана","Model unavailable"):status.model)+(status.effort.isEmpty()?"":" · "+effortName(status.effort))+(status.modelPending?tr(" · следующий ответ"," · next response"):"")+"\n"+status.summary()+" ›";
        if(AgentStatusUi.compact(codexStatus))label=codexModelValue(status)+(status!=null&&!status.effort.isEmpty()?" · "+codexReasoningValue(status):"");
        TextView chip=AgentStatusUi.chip(activity,label,WorkspaceText.tr("Статус и модель Codex"),()->showCodexModels(profile));AgentStatusUi.attach(codexStatus,chip);
    }
    private void loadCodexStatus(WorkspaceStore.Session profile, Runnable done) {
        if (closed || codexLoading) return;
        codexLoading = true;
        String socketAtRequest=profile.codexSocketId,handleAtRequest=profile.handle;
        codexReader.execute(() -> {
            CodexStatus result;
            try { result = CodexStatus.local(activity.getFilesDir(), profile); }
            catch (Exception e) { result = new CodexStatus(); result.error = CodexRpc.diagnostic(e); }
            CodexStatus status = result;
            activity.runOnUiThread(() -> {
                codexLoading = false; if (closed||!socketAtRequest.equals(profile.codexSocketId)||!handleAtRequest.equals(profile.handle)) return;
                TerminalSession terminal=liveFor(profile);
                if(terminal!=null && status.effort.isEmpty() && !status.model.isEmpty()) {
                    String changed=CodexModelSelection.acknowledgement(codexScreen(terminal));
                    String prefix="Model changed to "+status.model+" ";
                    if(changed.startsWith(prefix))status.effort=changed.substring(prefix.length());
                }
                String[] choice=codexConfirmedChoices.get(profile.codexSocketId);
                if(choice!=null && choice[0].equals(status.thread) && status.error.isEmpty()) {
                    String changed=terminal==null?"":CodexModelSelection.acknowledgement(codexScreen(terminal));
                    if(!changed.isEmpty() && !changed.equals(choice[3])) {
                        String[] parts=changed.substring("Model changed to ".length()).split(" ",2);
                        if(parts.length==2) {choice[1]=parts[0];choice[2]=parts[1];choice[3]=changed;}
                    }
                    status.model=choice[1];status.effort=choice[2];
                } else if(choice!=null)codexConfirmedChoices.remove(profile.codexSocketId);
                if(CodexProjects.bind(profile,status)){store.save();renderContent();}
                if(status.error.isEmpty()){AgentOfflineData.remember(activity,profile,"limits",status.limits,status.updated);AgentOfflineData.remember(activity,profile,"context",status.context,status.updated);}
                codexStatuses.put(profile.id, status); renderCodexStatus(); if (done != null) done.run();
            });
        });
    }
    private String codexResetTime(CodexStatus status, String window) {
        org.json.JSONObject limit = status.limits.optJSONObject(window);
        long reset = limit == null ? 0 : limit.optLong("resetsAt");
        return reset > 0 ? WorkspaceText.tr("Обновится ") + android.text.format.DateFormat.format("dd.MM HH:mm", reset * 1000) : WorkspaceText.tr("Время обновления недоступно");
    }
    private void previewChatScale(){if(!closed&&agentChatUi!=null)agentChatUi.applyPresentationScale();}
    private String agentAccessLabel(String access){return access.equals("full")?tr("полный","full"):access.equals("read")?tr("только чтение","read-only"):tr("в пределах проекта","within project");}
    private void showLaunchPermissions(WorkspaceStore.Session p,boolean scopeOnly){
        WorkspaceStore.Session run=WorkspaceRestart.snapshot(p);
        CodexStatus active=liveFor(p)!=null&&liveFor(p).isRunning()?codexStatuses.get(p.id):null;
        AgentPermissionsUi.show(activity,p,active,scopeOnly,()->!closed&&store.isWritable()&&store.sessions.contains(p)&&WorkspaceRestart.sameRun(p,run),owner->store.save());
    }
    private void showAgentPermissions(WorkspaceStore.Session p){
        if(GeminiCli.antigravity(p)){
            WorkspaceDialogs.builder(activity).setTitle(tr("Права Antigravity","Antigravity permissions"))
                .setMessage(tr("Для действий, требующих подтверждения, откройте правый терминал чата. Встроенная отправка не подтверждает такие действия автоматически.",
                    "Open the right-side chat terminal for actions that require approval. The chat does not automatically approve those actions."))
                .setPositiveButton(tr("Закрыть","Close"),null).show();
            return;
        }
        if(p.claudeAgent){showLaunchPermissions(p,false);return;}
        TerminalSession live=liveFor(p);if(live==null||!live.isRunning()||(!p.claudeAgent&&!p.geminiAgent&&!p.aiAgent.equals("opencode"))){showLaunchPermissions(p,false);return;}
        selectedAction(p,()->{if(p.claudeAgent)claudeLiveUi.showPermissions(p);else if(p.geminiAgent)geminiLiveUi.showPermissions(p);else new OpenCodeStatusUi(activity,p,store::save,null).launchPermissions(()->showLaunchPermissions(p,true)).showPermissions();});
    }
    private void showAgentLimits(WorkspaceStore.Session p){
        if(GeminiCli.antigravity(p)){
            WorkspaceDialogs.builder(activity).setTitle(tr("Лимиты и контекст","Limits and context")+" · Antigravity")
                .setMessage(tr("Antigravity CLI не передал лимиты аккаунта или размер окна контекста.",
                    "Antigravity CLI did not report account limits or context capacity."))
                .setPositiveButton(tr("Закрыть","Close"),null).show();
            return;
        }
        if(p.claudeAgent)claudeLiveUi.showLimits(p);else if(p.geminiAgent)geminiLiveUi.showLimits(p);else if(p.aiAgent.equals("opencode"))new OpenCodeStatusUi(activity,p,store::save,null).showLimits();else showCodexStatus(p);
    }
    private AlertDialog codexModelsDialog;
    private Runnable codexModelsUpdate=()->{};
    private String codexModelValue(CodexStatus status){return AgentStatusUi.current(activity,status==null||!status.error.isEmpty()?"":status.model);}
    private String codexReasoningValue(CodexStatus status){return status==null||status.effort.isEmpty()?AgentStatusUi.current(activity,""):effortName(status.effort);}
    private void showCodexModels(WorkspaceStore.Session p){
        if(codexModelsDialog!=null)codexModelsDialog.dismiss();
        final String run=p.codexSocketId;LinearLayout body=AgentStatusUi.body(activity);
        TextView model=AgentStatusUi.row(body,"","model",()->{CodexStatus status=codexStatuses.get(p.id);if(!closed&&run.equals(p.codexSocketId)&&status!=null)chooseCodexModel(p,status);});
        TextView reasoning=AgentStatusUi.row(body,"","reasoning",()->{CodexStatus status=codexStatuses.get(p.id);if(!closed&&run.equals(p.codexSocketId)&&status!=null)chooseCodexEffort(p,status);});
        TextView speed=AgentStatusUi.row(body,"","speed",()->chooseCodexSpeed(p,run));
        AlertDialog dialog=WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(tr("Модель Codex","Codex model")).setView(AgentStatusUi.scroll(body)).setNegativeButton(tr("Закрыть","Close"),null).create();codexModelsDialog=dialog;
        codexModelsUpdate=()->{WorkspaceStore.Session current=currentCodex();if(closed||!run.equals(p.codexSocketId)||current==null||!current.id.equals(p.id)){dialog.dismiss();return;}CodexStatus status=codexStatuses.get(p.id);
            model.setText(tr("Модель: ","Model: ")+codexModelValue(status));AgentStatusUi.available(model,status!=null&&status.error.isEmpty()&&status.models.length()>0);
            boolean supported=false;if(status!=null)for(int i=0;i<status.models.length();i++){JSONObject item=status.models.optJSONObject(i);if(item!=null&&item.optString("model").equals(status.model)&&item.optJSONArray("supportedReasoningEfforts")!=null&&item.optJSONArray("supportedReasoningEfforts").length()>0){supported=true;break;}}
            reasoning.setVisibility(supported?View.VISIBLE:View.GONE);reasoning.setText(tr("Рассуждение: ","Reasoning: ")+codexReasoningValue(status));AgentStatusUi.available(reasoning,status!=null&&status.error.isEmpty());
            boolean speedSupported=status!=null&&status.error.isEmpty()&&status.supportsSpeed();
            speed.setVisibility(speedSupported?View.VISIBLE:View.GONE);
            speed.setText(tr("Скорость работы: ","Speed: ")+codexSpeedLabel(p.codexSpeed));
            AgentStatusUi.available(speed,speedSupported&&store.isWritable());
        };
        dialog.setOnDismissListener(d->{if(codexModelsDialog==dialog){codexModelsDialog=null;codexModelsUpdate=()->{};}});dialog.show();codexModelsUpdate.run();
    }
    private String codexSpeedLabel(String speed) {
        return "fast".equals(speed)?tr("Fast · повышенный расход лимита","Fast · higher usage")
            :tr("Обычная","Normal");
    }
    private CodexStatus codexSpeedStatus(WorkspaceStore.Session profile,String run) {
        if(closed||!store.isWritable()||currentCodex()!=profile||!run.equals(profile.codexSocketId))return null;
        CodexStatus status=codexStatuses.get(profile.id);
        return status!=null&&status.error.isEmpty()&&status.supportsSpeed()?status:null;
    }
    private void chooseCodexSpeed(WorkspaceStore.Session profile,String run) {
        CodexStatus status=codexSpeedStatus(profile,run);
        if(status==null)return;
        String[] choices=status.supportsFast()?new String[]{"normal","fast"}:new String[]{"normal"};
        String[] labels=new String[choices.length];
        for(int i=0;i<choices.length;i++)labels[i]=codexSpeedLabel(choices[i]);
        int[] selection={java.util.Arrays.asList(choices).indexOf(profile.codexSpeed)};
        AlertDialog dialog=WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(tr("Скорость работы Codex","Codex speed"))
            .setSingleChoiceItems(labels,selection[0],(d,index)->{
                selection[0]=index;((AlertDialog)d).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            }).setPositiveButton(tr("Применить","Apply"),null).setNegativeButton(tr("Отмена","Cancel"),null).create();
        dialog.setOnShowListener(d->{
            TextView info=text(status.supportsFast()?tr("Выбор применяется к следующему новому запросу.","This selection applies to the next new request.")
                :tr("Каталог этой модели не подтвердил доступность Fast.","This model’s catalog did not confirm Fast availability."),12,MUTED);
            info.setPadding(dp(16),dp(8),dp(16),dp(8));
            dialog.getListView().addFooterView(info,null,false);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(selection[0]>=0);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(selection[0]<0)return;
                CodexStatus current=codexSpeedStatus(profile,run);
                String speed=choices[selection[0]];
                if(current==null||!status.thread.equals(current.thread)||!status.model.equals(current.model)||"fast".equals(speed)&&!current.supportsFast()){
                    dialog.dismiss();activity.showToast(tr("Чат или модель изменились. Откройте параметры заново.","The chat or model changed. Reopen its settings."),true);return;
                }
                String previous=profile.codexSpeed;
                if(previous.equals(speed)){dialog.dismiss();return;}
                dialog.setCancelable(false);
                dialog.getListView().setEnabled(false);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
                profile.codexSpeed=speed;
                store.save(()->{dialog.dismiss();codexModelsUpdate.run();},()->{
                    if(profile.codexSpeed.equals(speed))profile.codexSpeed=previous;
                    dialog.dismiss();codexModelsUpdate.run();
                    activity.showToast(tr("Скорость не удалось сохранить.","Could not save the speed setting."),true);
                });
            });
        });
        dialog.show();
    }
    private void showCodexStatus(WorkspaceStore.Session profile) {
        CodexStatus status = codexStatuses.get(profile.id);
        LinearLayout form = AgentStatusUi.body(activity);
        if (status == null || !status.error.isEmpty()) {
            form.addView(text(status == null ? WorkspaceText.tr("Получение статуса Codex…") : WorkspaceText.statusError(status.error), 14, MUTED));
            SubscriptionUsageLink.add(form,tr("Подписка: нет данных","Subscription: unavailable"),false);
        } else {
            SubscriptionUsageLink.add(form,status.planLabel(),false);
            if(status.windows().isEmpty())form.addView(text(tr("Сервер не передал окна лимитов.","The server did not provide rate-limit windows."),14,MUTED));
            for (String window : status.windows()) {
                String title = CodexStatus.windowLabel(status.limits,window,false);
                form.addView(text(CodexStatus.limit(status.limits, window, title)+(CodexStatus.remaining(status.limits.optJSONObject(window))==null?"":tr(" осталось"," remaining")), 14, TEXT));
                org.json.JSONObject limit = status.limits.optJSONObject(window);
                Integer remaining=CodexStatus.remaining(limit);
                if (remaining!=null) {
                    android.widget.ProgressBar bar = new android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
                    bar.setMax(100); bar.setProgress(remaining);
                    bar.setProgressTintList(ColorStateList.valueOf(ACCENT)); form.addView(bar, new LinearLayout.LayoutParams(-1, dp(18)));
                }
                TextView time = text(codexResetTime(status, window), 12, MUTED); time.setPadding(0, dp(4), 0, dp(14)); form.addView(time);
            }
            form.addView(text(tr("Общий лимит аккаунта. Статус обновляется по штатным данным CLI. Возврат с сайта не подтверждает сброс лимита.","Shared account limits. Status updates from native CLI data. Returning from the website does not confirm a limit reset."),12,MUTED));
        }
        if(status!=null&&status.supportsSpeed())form.addView(text(tr("Скорость следующего запроса: ","Speed for the next request: ")
             +codexSpeedLabel(profile.codexSpeed)+"\n"+tr("Подтверждённый режим ответа: ","Confirmed response speed: ")
            +("default".equals(status.activeServiceTier)?codexSpeedLabel("normal")
                :status.activeServiceTier.isEmpty()?tr("нет данных","unavailable"):status.activeServiceTier),12,MUTED));
        CodexContextUi context=new CodexContextUi(activity,profile);
        context.settings(profile,store::save);
        form.addView(context);
        AlertDialog dialog = WorkspaceDialogs.builder(activity).setTitle(tr("Лимиты и контекст · Codex","Limits and context · Codex")).setView(formScroll(form))
            .setPositiveButton(WorkspaceText.tr("Обновить"), null).setNegativeButton(WorkspaceText.tr("Закрыть"), null).create();
        dialog.setOnDismissListener(d->context.close());
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (codexLoading) return;
            loadingCodexDialog(profile, dialog);
        })); dialog.show();context.start();
        if (status == null && !codexLoading) loadingCodexDialog(profile, dialog);
    }
    private void loadingCodexDialog(WorkspaceStore.Session profile, AlertDialog dialog) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        loadCodexStatus(profile, () -> { if (dialog.isShowing()) { dialog.dismiss(); showCodexStatus(profile); } });
    }
    private void chooseCodexModel(WorkspaceStore.Session profile, CodexStatus status) {
        if (status.models.length()==0) {activity.showToast(WorkspaceText.tr("Каталог моделей недоступен. После этого обновления запустите новый терминал Codex с прежним ID чата."), true);return;}
        String[] labels=new String[status.models.length()];int[] selected={0};
        for(int i=0;i<labels.length;i++) {org.json.JSONObject model=status.models.optJSONObject(i);labels[i]=model==null?"—":model.optString("displayName",model.optString("model"));if(model!=null && model.optString("model").equals(status.model))selected[0]=i;}
        WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(WorkspaceText.tr("Модель Codex"))
            .setSingleChoiceItems(labels,selected[0],(d,w)-> {d.dismiss();chooseCodexEffortFor(profile,status,status.models.optJSONObject(w));})
            .setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
    }
    private void chooseCodexEffort(WorkspaceStore.Session profile, CodexStatus status) {
        for(int i=0;i<status.models.length();i++) {org.json.JSONObject model=status.models.optJSONObject(i);if(model!=null && model.optString("model").equals(status.model)) {chooseCodexEffortFor(profile,status,model);return;}}
        chooseCodexModel(profile,status);
    }
    private String effortName(String effort) {
        switch(effort) {case "none":return WorkspaceText.tr("Без рассуждения");case "minimal":return WorkspaceText.tr("Минимальный");case "low":return WorkspaceText.tr("Низкий");case "medium":return WorkspaceText.tr("Средний");case "high":return WorkspaceText.tr("Высокий");case "xhigh":return WorkspaceText.tr("Очень высокий");case "max":return WorkspaceText.tr("Максимальный");case "ultra":return WorkspaceText.tr("Ультра");default:return effort;}
    }
    private void chooseCodexEffortFor(WorkspaceStore.Session profile,CodexStatus status,org.json.JSONObject model) {
        if(model==null)return;
        org.json.JSONArray options=model.optJSONArray("supportedReasoningEfforts");
        List<String> values=new ArrayList<>(),labels=new ArrayList<>();
        if(options!=null)for(int i=0;i<options.length();i++) {org.json.JSONObject option=options.optJSONObject(i);String effort=option==null?"":option.optString("reasoningEffort");if(!CodexModelSelection.effortLabel(effort).isEmpty()) {values.add(effort);labels.add(effortName(effort));}}
        if(values.isEmpty()) {String effort=model.optString("defaultReasoningEffort");if(!CodexModelSelection.effortLabel(effort).isEmpty()) {values.add(effort);labels.add(effortName(effort));}}
        if(values.isEmpty()) {activity.showToast(WorkspaceText.tr("Codex не сообщил доступные уровни для этой модели"),true);return;}
        String current=model.optString("model").equals(status.model)?status.effort:model.optString("defaultReasoningEffort");int[] selected={Math.max(0,values.indexOf(current))};
        WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(model.optString("displayName",model.optString("model"))+WorkspaceText.tr(" · поведение"))
            .setSingleChoiceItems(labels.toArray(new String[0]),selected[0],(d,w)-> {d.dismiss();confirmCodexModel(profile,model,values.get(w),values.size()==1);})
            .setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
    }
    private void confirmCodexModel(WorkspaceStore.Session profile,org.json.JSONObject model,String effort,boolean singleEffort) {
        WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Применить параметры Codex?"))
            .setMessage(WorkspaceText.tr("Модель: ")+model.optString("displayName",model.optString("model"))+WorkspaceText.tr("\nПоведение: ")+effortName(effort)+WorkspaceText.tr("\n\nТолько для текущей сессии."))
            .setPositiveButton(WorkspaceText.tr("Применить"),(d,w)->applyCodexModel(profile,model,effort,singleEffort))
            .setNegativeButton(WorkspaceText.tr("Отмена"),null).show();
    }
    private String codexScreen(TerminalSession terminal) {
        com.termux.terminal.TerminalEmulator emulator=terminal.getEmulator();
        return emulator==null?"":emulator.getScreen().getSelectedText(0,0,emulator.mColumns,emulator.mRows-1);
    }
    private void applyCodexModel(WorkspaceStore.Session profile,org.json.JSONObject model,String effort,boolean singleEffort) {
        if(CodexChatControl.enabled(activity.getFilesDir(),profile)){
            AlertDialog wait=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Параметры Codex")).setMessage(tr("Применяем модель и рассуждение…","Applying model and reasoning…")).create();wait.show();
            String run=profile.codexSocketId;
            new Thread(()->{boolean ok=false;try{ok=CodexChatControl.request(activity.getFilesDir(),profile,new org.json.JSONObject().put("op","model").put("model",model.optString("model")).put("effort",effort)).optBoolean("ok");}catch(Exception ignored){}boolean applied=ok;activity.runOnUiThread(()->{wait.dismiss();if(closed||!run.equals(profile.codexSocketId))return;activity.showToast(applied?tr("Выбрано для следующего сообщения","Selected for the next message"):tr("Codex не подтвердил смену. Дождитесь завершения ответа или закройте его штатный терминал и повторите.","Codex did not confirm the change. Wait for the response or close its native terminal and retry."),!applied);if(applied){codexStatuses.remove(profile.id);loadCodexStatus(profile,null);}});},"codex-chat-model").start();return;
        }
        if(codexApplyDialog!=null && codexApplyDialog.isShowing())return;
        TerminalSession terminal=liveFor(profile);
        if(terminal==null || !terminal.isRunning()) {activity.showToast(WorkspaceText.tr("Сессия уже завершена"),false);return;}
        String id=model.optString("model");
        String wanted="Model changed to "+id+" "+effort;
        CodexStatus cached=codexStatuses.get(profile.id);
        if(cached!=null && cached.model.equals(id) && (cached.effort.equals(effort) || CodexModelSelection.acknowledgement(codexScreen(terminal)).equals(wanted))) {activity.showToast(WorkspaceText.tr("Эти параметры уже выбраны в Codex"),false);return;}
        ((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(terminalInput.getWindowToken(),0);
        int generation=++codexApplyGeneration;
        AlertDialog dialog=WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Параметры Codex")).setMessage(WorkspaceText.tr("Проверяем состояние сессии…"))
            .setNegativeButton(WorkspaceText.tr("Отмена"),(d,w)->codexApplyGeneration++).create();codexApplyDialog=dialog;
        dialog.setOnCancelListener(d->codexApplyGeneration++);dialog.show();
        long until=System.currentTimeMillis()+300000;
        Runnable waiting=new Runnable() {public void run() {
            if(closed || generation!=codexApplyGeneration || !dialog.isShowing())return;
            if(!terminal.isRunning() || System.currentTimeMillis()>until) {dialog.dismiss();activity.showToast(WorkspaceText.tr("Не удалось дождаться свободного Codex"),true);return;}
            if(codexLoading) {codexHandler.postDelayed(this,500);return;}
            loadCodexStatus(profile,()-> {
                if(closed || generation!=codexApplyGeneration || !dialog.isShowing())return;
                CodexStatus status=codexStatuses.get(profile.id);
                if(status==null || !status.error.isEmpty()) {dialog.dismiss();activity.showToast(status==null?WorkspaceText.tr("Статус Codex недоступен"):status.error,true);return;}
                if(!status.state.equals("idle")) {dialog.setMessage(WorkspaceText.tr("Ожидаем завершения ответа Codex…"));codexHandler.postDelayed(this,3000);return;}
                dialog.setMessage(WorkspaceText.tr("Применяем через штатное меню Codex…"));
                runCodexModelSelection(terminal,profile,model,effort,singleEffort,generation,dialog);
            });
        }};waiting.run();
    }
    private void runCodexModelSelection(TerminalSession terminal,WorkspaceStore.Session profile,org.json.JSONObject model,String effort,boolean singleEffort,int generation,AlertDialog dialog) {
        CodexModelSelection selection=new CodexModelSelection(model.optString("model"),model.optString("displayName",model.optString("model")),effort);selection.singleEffort(singleEffort);
        CodexModelSelection.Terminal adapter=new CodexModelSelection.Terminal() {
            public String screen() {return codexScreen(terminal);}
            public boolean menuOpen() {return terminal.getEmulator()!=null && !terminal.getEmulator().isCursorEnabled();}
            public void write(String keys) {
                if(keys.equals("/model\r") && terminal.getEmulator()!=null) {terminal.getEmulator().paste("/model");terminal.write("\r");}
                else terminal.write(keys);
            }
            public boolean emptyPrompt() {
                com.termux.terminal.TerminalEmulator emulator=terminal.getEmulator();if(emulator==null || !emulator.isCursorEnabled() || emulator.getCursorCol()>2)return false;
                String line=emulator.getScreen().getSelectedText(0,emulator.getCursorRow(),emulator.mColumns,emulator.getCursorRow()).trim();
                if(!line.startsWith("›"))return false;String content=line.substring(1).trim();return content.isEmpty() || content.startsWith("Ask Codex");
            }
        };
        Runnable tick=new Runnable() {public void run() {
            if(closed || generation!=codexApplyGeneration || !dialog.isShowing())return;
            if(!terminal.isRunning()) {dialog.dismiss();activity.showToast(WorkspaceText.tr("Сессия завершена"),false);return;}
            selection.step(adapter,System.currentTimeMillis());
            if(!selection.finished) {codexHandler.postDelayed(this,200);return;}
            dialog.dismiss();
            if(selection.confirmed) {CodexStatus status=codexStatuses.get(profile.id);if(status!=null) {status.model=model.optString("model");status.effort=effort;codexConfirmedChoices.put(profile.codexSocketId,new String[]{status.thread,status.model,effort,"Model changed to "+status.model+" "+effort});renderCodexStatus();}activity.showToast(WorkspaceText.tr("Codex подтвердил: ")+model.optString("displayName",model.optString("model"))+" · "+effortName(effort),true);}
            else activity.showToast(selection.error,true);
        }};tick.run();
    }
    private boolean uniqueStopTarget(WorkspaceStore.Session profile, TerminalSession terminal) {
        if (profile == null || liveFor(profile) != terminal) return false;
        String run = workspaceRunId(profile);
        if (isAgent(profile) && (run == null || !CodexSessionShell.validThread(run))) return false;
        for (WorkspaceStore.Session other : store.sessions) {
            if (other == profile) continue;
            // A stale saved card can still contain this handle. A bound terminal
            // identifies its real owner independently of that mutable field.
            if (terminal.mHandle.equals(other.handle) && (!terminal.hasWorkspaceRunBinding()
                || terminal.matchesWorkspaceRun(other.id,workspaceRunId(other)))) return false;
            if (isAgent(profile) && isAgent(other) && run.equals(workspaceRunId(other))) {
                if (liveFor(other) != null) return false;
                for (TermuxSession session : live()) {
                    if (session.getTerminalSession().matchesWorkspaceRun(other.id,run)) return false;
                }
            }
        }
        return !isAgent(profile) || terminal.matchesWorkspaceRun(profile.id,run);
    }

    /** Stop only the selected run, then finish only its still-owned PTY. An old helper receipt is not a launch prerequisite. */
    private void finishWorkspaceSession(TerminalSession terminal) {
        WorkspaceStore.Session profile = profileFor(terminal);
        if (!uniqueStopTarget(profile, terminal)) { stopTargetChanged(terminal); return; }
        if (!terminal.isRunning()) return;
        if (!isAgent(profile)) { requestWorkspaceFinish(terminal); return; }
        TerminalSession.ProcessCheck ownership = terminal.checkFinishOwner();
        if (ownership == TerminalSession.ProcessCheck.REFUSED) { onWaitFailed(terminal); return; }
        if (ownership == TerminalSession.ProcessCheck.EXIT_PENDING) return;
        // A detached saved record can share an old endpoint. Close only the
        // verified terminal in that case; don't address an ambiguous helper.
        for (WorkspaceStore.Session other : store.sessions) {
            if (other != profile && isAgent(other) && workspaceRunId(profile).equals(workspaceRunId(other))) {
                requestWorkspaceFinish(terminal);
                return;
            }
        }
        if (!stoppingHandles.add(terminal.mHandle)) return;
        WorkspaceStore.Session captured = WorkspaceRestart.snapshot(profile);
        captured.codexRunV4 = profile.codexRunV4;
        captured.codexChatV4 = profile.codexChatV4;
        captured.agentStopV1 = profile.agentStopV1;
        Thread worker = new Thread(() -> {
            boolean acknowledged = false;
            try {
                if (terminal.checkFinishOwner() == TerminalSession.ProcessCheck.RUNNING) acknowledged = stopAgentHelper(captured);
            } catch (Exception unavailable) { /* The native terminal has its own independent ownership check. */ }
            final boolean helperConfirmed = acknowledged;
            activity.runOnUiThread(() -> {
                if (!stoppingHandles.remove(terminal.mHandle) || closed) return;
                if (!WorkspaceRestart.sameRun(profile,captured) || !uniqueStopTarget(profile, terminal)) { stopTargetChanged(terminal); return; }
                if (!terminal.isRunning()) return; // onFinished owns the pending close/restart.
                if (!helperConfirmed) activity.showToast(tr("Помощник не подтвердил завершение. Закрываем терминал выбранного чата.",
                    "The helper did not confirm shutdown. Closing this chat's terminal."), true);
                requestWorkspaceFinish(terminal);
            });
        }, "workspace-agent-stop");
        worker.setDaemon(true);
        worker.start();
    }

    private boolean stopAgentHelper(WorkspaceStore.Session target) throws Exception {
        if (target.environment.equals("codex")) {
            return CodexRpc.requestOwnedStop(activity.getFilesDir(), target);
        }
        File endpoint = providerSocket(target);
        if (target.agentStopV1 && endpoint != null &&
            (AgentStopEvidence.confirmed(endpoint) || AgentStopEvidence.cancelNeverStarted(endpoint))) return true;
        if (target.geminiAgent) {
            if (GeminiCli.antigravity(target)) return Boolean.TRUE.equals(GeminiLiveControl.request(activity.getFilesDir(),
                target.geminiSocketId, AgentChatUi.op("stop")).opt("stopConfirmed"));
            GeminiCli.stop(activity,target.geminiSocketId,target.codexEnvironment);
            return true;
        }
        if (target.claudeAgent) { ClaudeCode.stop(activity,target.claudeSocketId,target.codexEnvironment); return true; }
        return Boolean.TRUE.equals(AiAgents.call(activity,target.aiConnection,target,AiAgentsUi.op("stop")).opt("stopConfirmed"));
    }

    private void requestWorkspaceFinish(TerminalSession terminal) {
        if (terminal.isRunning() && terminal.requestFinish() == TerminalSession.FinishResult.REFUSED) onWaitFailed(terminal);
    }

    public boolean mayRemoveFinishedSession(TerminalSession terminal) {
        return terminal != null && !terminal.isRunning() && !terminal.isProcessStatusUnknown();
    }

    public void onWaitFailed(TerminalSession terminal) {
        stopFailed(terminal, tr("Не удалось подтвердить остановку процесса. Сессия остаётся открытой.",
            "Could not confirm the process stop. The session remains open."));
    }

    private void stopTargetChanged(TerminalSession terminal) {
        stopFailed(terminal, tr("Не удалось сопоставить терминал с выбранным запуском чата.",
            "Could not match the terminal to the selected chat run."));
    }

    private void stopFailed(TerminalSession terminal, String message) {
        if (closed) return;
        if(sidebar!=null)sidebar.refreshSessions();
        stoppingHandles.remove(terminal.mHandle);
        boolean closing = pendingCloses.remove(terminal.mHandle);
        boolean restarting = pendingRestarts.remove(terminal.mHandle) != null;
        if (closing || restarting) activity.showToast(message, true);
    }
    private void chooseSshKey(EditText identity) {
        File[] files = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".ssh").listFiles();
        List<File> keys = new ArrayList<>();
        if (files != null) for (File file : files) {
            String n = file.getName();
            if (file.isFile() && file.canRead() && !n.endsWith(".pub") && !n.equals("config") && !n.startsWith("known_hosts") && !n.startsWith("authorized_keys")) keys.add(file);
        }
        Collections.sort(keys, (a, b) -> a.getName().compareTo(b.getName()));
        AlertDialog.Builder picker = WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Файл SSH-ключа"));
        if (keys.isEmpty()) picker.setMessage(WorkspaceText.tr("Ключей в ~/.ssh нет. Укажите путь к своему файлу в поле."));
        else { String[] names = new String[keys.size()]; for (int i = 0; i < names.length; i++) names[i] = keys.get(i).getName();
            picker.setItems(names, (d, which) -> identity.setText(keys.get(which).getAbsolutePath())); }
        picker.setNegativeButton(WorkspaceText.tr("Закрыть"), null).show();
    }
    private void requestSshPassword(WorkspaceStore.Session session, boolean add) {
        LinearLayout form = column(); EditText password = labeled(form, WorkspaceText.tr("Пароль SSH"), "", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); password.setSaveEnabled(false);
        AlertDialog dialog = WorkspaceDialogs.builder(activity).setTitle(session.sshUser + "@" + session.sshHost)
            .setView(formScroll(form)).setPositiveButton(WorkspaceText.tr("Подключиться"), null).setNegativeButton(WorkspaceText.tr("Отмена"), null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (password.length() == 0) { password.setError(WorkspaceText.tr("Введите пароль")); return; }
            char[] secret = new char[password.length()]; TextUtils.getChars(password.getText(), 0, secret.length, secret, 0);
            char[] old = pendingSshPasswords.put(session.id, secret); if (old != null) java.util.Arrays.fill(old, '\0');
            password.setText(""); dialog.dismiss(); launchNew(session, add);
        })); dialog.setOnDismissListener(d -> password.setText("")); dialog.show();
    }
    private void showPackages(WorkspaceStore.Session profile) {
        String environment=ProjectFiles.environment(profile);
        if(!environment.equals("termux")&&!environment.equals("ubuntu")&&!environment.startsWith("proot:")){activity.showToast(WorkspaceText.tr("Пакеты пока доступны только для Termux и Ubuntu."),true);return;}
        String heldHandle=profile.handle;
        WorkspacePackages browser=new WorkspacePackages(activity,profile,(operation,selectedSession)->{
            if(closed)return;
            if(!selectedSession){operation.packageRuntimeStartup=packageJournalCommand(profile,operation,operation.id);launchNew(operation,true);return;}
            TerminalSession target=liveFor(profile);
            if(target==null||!target.isRunning()||!PackageCatalog.matchesTarget(profile,heldHandle,target.mHandle,ProjectFiles.environment(operation))){
                activity.showToast(WorkspaceText.tr("Выбранная сессия закрыта или изменилась. Откройте меню пакетов заново либо выберите новую сессию."),true);return;
            }
            activity.getTermuxTerminalSessionClient().setCurrentSession(target);show(Screen.TERMINAL,true);
            String command=packageJournalCommand(profile,operation,profile.id);
            if(target.getEmulator()!=null){target.getEmulator().paste(command);target.write("\r");}else target.write(command+"\r");
        });browser.setOnClosed(()->packageBrowsers.remove(browser));packageBrowsers.add(browser);browser.show();
    }
    private String packageJournalCommand(WorkspaceStore.Session source,WorkspaceStore.Session operation,String sessionId){
        if(operation.packageOperation==null)return operation.startup;
        try{return PackageOperationJournal.prepare(activity.getFilesDir(),WorkspacePackageHistory.key(source),sessionId,!ProjectFiles.environment(source).equals("termux"),operation.packageOperation,operation.startup);}
        catch(Exception error){activity.showToast(tr("Журнал результата недоступен; команда выполнится без записи результата.","Result journal unavailable; the command will run without a result record."),true);return operation.startup;}
    }
    interface ChatSnapshot {JSONObject read(WorkspaceStore.Session captured)throws Exception;}
    ChatSnapshot chatSnapshot=this::readNativeSnapshot;
    java.util.function.BiConsumer<WorkspaceStore.Session,TerminalSession> restartEnded=this::restartEndedSession;
    private JSONObject readNativeSnapshot(WorkspaceStore.Session captured)throws Exception{
        JSONObject q=new JSONObject().put("op","chat-snapshot");return captured.environment.equals("codex")?CodexChatControl.request(activity.getFilesDir(),captured,q):captured.claudeAgent?ClaudeLiveControl.request(activity.getFilesDir(),captured.claudeSocketId,q):captured.geminiAgent?GeminiLiveControl.request(activity.getFilesDir(),captured.geminiSocketId,q):AiAgents.liveRequest(activity,captured,q);
    }
    private final java.util.Set<String> restartPreparing=new java.util.HashSet<>();
    private void restartSession(WorkspaceStore.Session profile){restartSession(profile,null);}
    private void restartSession(WorkspaceStore.Session profile,View anchor){
        if(closed||!store.isWritable()||restartPreparing.contains(profile.id)||closeSaving.contains(profile.id)||hasPendingEnd(liveFor(profile)))return;
        final TerminalSession live=liveFor(profile);
        final WorkspaceStore.Session captured=WorkspaceRestart.snapshot(profile);
        boolean agent=!AgentPreparation.agent(profile).isEmpty();
        String restartWarning=agent?tr("Перезапустить этот чат? Выполняемая задача будет остановлена. История и настройки сохранятся.","Restart this chat? Its running task will stop. History and settings will be retained."):tr("Перезапустить эту сессию? Текущая команда будет остановлена. Рабочий стол и другие сессии продолжат работу.","Restart this session? Its current command will stop. The desktop and other sessions will keep running.");
        Runnable restart=()->{
            if(closed||!store.sessions.contains(profile)||!WorkspaceRestart.sameRun(profile,captured)||liveFor(profile)!=live||restartPreparing.contains(profile.id)||closeSaving.contains(profile.id)||hasPendingEnd(live))return;
            if(rejectOccupiedChat(profile))return;
            if(live==null||!live.isRunning()){if(agent&&!WorkspaceRestart.bindRecorded(profile)){activity.showToast(tr("Не сохранён идентификатор чата. Выберите существующий чат в настройках сессии.","No recorded chat ID. Select the existing chat in session settings."),true);return;}if(live==null)launch(profile);else restartEnded.accept(profile,live);return;}
            if(live.getPid()<=0){activity.showToast(WorkspaceText.tr("Откройте терминал и дождитесь запуска"),false);return;}
            Runnable stop=()->{if(pendingCloses.contains(live.mHandle)||pendingRestarts.containsKey(live.mHandle)||stoppingHandles.contains(live.mHandle)||closeSaving.contains(profile.id)||liveFor(profile)!=live)return;pendingRestarts.put(live.mHandle,profile);store.save();finishWorkspaceSession(live);};
            if(!agent){stop.run();return;}
            restartPreparing.add(profile.id);
            reader.execute(()->{
                JSONObject answer=null;
                try{answer=chatSnapshot.read(captured);}catch(Exception ignored){}
                final JSONObject result=answer;
                codexHandler.post(()->{restartPreparing.remove(profile.id);if(closed||!store.sessions.contains(profile)||!WorkspaceRestart.sameRun(profile,captured)||liveFor(profile)!=live||pendingCloses.contains(captured.handle)||pendingRestarts.containsKey(captured.handle)||stoppingHandles.contains(captured.handle)||closeSaving.contains(profile.id))return;
                    if(!WorkspaceRestart.bind(profile,result)&&!WorkspaceRestart.bindRecorded(profile)){activity.showToast(tr("Не удалось подтвердить текущий чат. Локальный ID разговора также отсутствует. Выберите сохранённый чат в настройках.","Could not identify the current chat. The local conversation ID is also missing. Select the saved chat in session settings."),true);return;}if(rejectOccupiedChat(profile))return;if(live.isRunning())stop.run();else restartEnded.accept(profile,live);});
            });
        };
        if(anchor==null){confirm(restartWarning,restart);return;}
        WorkspacePopover popup=new WorkspacePopover(activity).glass(WorkspaceGlass.Kind.LIQUID).animated();
        popup.label(agent?tr("Вы хотите перезапустить чат?","Do you want to restart the chat?"):tr("Вы хотите перезапустить сессию?","Do you want to restart the session?"));
        popup.label(agent?tr("Выполняемая задача будет остановлена. История и настройки сохранятся.","The running task will stop. History and settings will be retained."):tr("Текущая команда будет остановлена. Рабочий стол и другие сессии продолжат работу.","The current command will stop. The desktop and other sessions will keep running."));
        popup.choices(tr("Нет","No"),tr("Да","Yes"),restart);popup.showBelow(anchor);
    }
    private void sessionMenu(WorkspaceStore.Session s) { sessionMenu(s, false); }
    private void sessionMenu(WorkspaceStore.Session s, boolean terminalTab) {

        if(WorkspaceStore.isBase(s)) {
            WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Terminal · базовая сессия"))
                .setPositiveButton(WorkspaceText.tr("Перезапустить"),(d,w)->restartSession(s))
                .setItems(new String[]{tr("Установка пакетов","Install packages")},(d,w)->showPackages(s))
                .setNegativeButton(WorkspaceText.tr("Закрыть меню"),null).show();return;
        }
        final WorkspaceStore.Session instructionsSource=s.copy();
        List<String> actions = new ArrayList<>();
        if (terminalTab && !s.saved) actions.add(WorkspaceText.tr("Добавить в пресеты запуска"));
        if (terminalTab) {
            actions.add(WorkspaceText.tr("Перезапустить"));
            if(!AgentSessionResourcesUi.menuLabel(instructionsSource).isEmpty())actions.add(AgentSessionResourcesUi.menuLabel(instructionsSource));
            Collections.addAll(actions,WorkspaceText.tr("Настройки"),WorkspaceText.tr("Закрыть сессию"));
        }
        else Collections.addAll(actions, WorkspaceText.tr("Закрыть сессию"), WorkspaceText.tr("Настройки"), WorkspaceText.tr("Удалить сессию"));
        if(terminalTab&&AgentPreparation.agent(s).isEmpty()){actions.add(tr("Установка пакетов","Install packages"));}
        WorkspaceDialogs.builder(activity).setTitle(s.name).setItems(actions.toArray(new String[0]), (d, which) -> {
            String action = actions.get(which);
            if(!AgentSessionResourcesUi.menuLabel(instructionsSource).isEmpty()&&action.equals(AgentSessionResourcesUi.menuLabel(instructionsSource))){agentResourcesOpener.accept(instructionsSource);return;}
            if(action.equals(tr("Установка пакетов","Install packages"))){showPackages(s);return;}
            if (action.equals(WorkspaceText.tr("Добавить в пресеты запуска"))) {
                if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
                saveSessionProfile(s);return;
            }
            if (action.equals(WorkspaceText.tr("Настройки"))) editSession(s);
            else if (action.equals(WorkspaceText.tr("Перезапустить"))) restartSession(s);
            else if (action.equals(WorkspaceText.tr("Закрыть сессию"))) closeSession(s);
            else confirm(WorkspaceText.tr("Удалить настройки и историю сессии «") + s.name + WorkspaceText.tr("»? Активный терминал сначала нужно остановить."), () -> {
                TerminalSession live = liveFor(s);
                if (live != null && live.isRunning()) { activity.showToast(WorkspaceText.tr("Сначала остановите сессию"), true); return; }
                if (live != null) activity.getTermuxTerminalSessionClient().removeFinishedSession(live);
                store.sessions.remove(s); store.save();
                eraseSessionFiles(s);
                renderContent();
            });
        }).show();
    }
    private void chooseSavedSession() {
        List<WorkspaceStore.Session> saved = new ArrayList<>();
        for (WorkspaceStore.Session session : sortedSessions()) if (session.saved) saved.add(session);
        AlertDialog.Builder picker = WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Пресеты запуска"));
        if (saved.isEmpty()) picker.setMessage(WorkspaceText.tr("Пресетов запуска нет. Удерживайте вкладку терминала и выберите «Добавить в пресеты запуска»."));
        else {
            String[] names = new String[saved.size()];
            for (int i = 0; i < names.length; i++) names[i] = saved.get(i).name;
            picker.setItems(names, (d, which) -> launch(saved.get(which)));
        }
        picker.setNegativeButton(WorkspaceText.tr("Закрыть"), null).show();
    }
    private final java.util.Set<String> saveBinding=new java.util.HashSet<>();
    private void bindChatForSave(WorkspaceStore.Session profile,TerminalSession target,Runnable saved){
        if(closed||!store.isWritable()||saveBinding.contains(profile.id)||liveFor(profile)!=target||target==null||!target.isRunning())return;
        WorkspaceStore.Session captured=WorkspaceRestart.snapshot(profile);saveBinding.add(profile.id);
        reader.execute(()->{JSONObject answer=null;try{answer=chatSnapshot.read(captured);}catch(Exception ignored){}JSONObject reply=answer;
            codexHandler.post(()->{saveBinding.remove(profile.id);if(closed||!store.sessions.contains(profile)||liveFor(profile)!=target||!target.isRunning()||!WorkspaceRestart.sameRun(profile,captured))return;
                if(!WorkspaceRestart.bind(profile,reply)){activity.showToast(tr("Не удалось подтвердить ID разговора. Сохранение и закрытие не выполнены.","Could not confirm the conversation ID. It was not saved or closed."),true);return;}saved.run();
            });
        });
    }
    private void saveSessionProfile(WorkspaceStore.Session profile) {
        TerminalSession live=liveFor(profile);if(isAgent(profile)&&live!=null&&live.isRunning()){bindChatForSave(profile,live,()->commitSavedProfile(profile));return;}
        if(profile.environment.equals("codex")&&profile.codexChat.equals("new")&&liveFor(profile)!=null&&liveFor(profile).isRunning()) {
            if(codexLoading){activity.showToast(WorkspaceText.tr("Дождитесь обновления статуса и повторите сохранение"),false);return;}
            loadCodexStatus(profile,()->{if(!store.sessions.contains(profile))return;if(profile.codexChat.equals("id"))saveSessionProfile(profile);else activity.showToast(WorkspaceText.tr("ID чата ещё не получен. Дождитесь запуска Codex и повторите сохранение; нужен помощник новой версии."),true);});return;
        }
        commitSavedProfile(profile);
    }
    private void commitSavedProfile(WorkspaceStore.Session profile){
        profile.saved=true;profile.updated=System.currentTimeMillis();store.save(()->{if(sidebar!=null)sidebar.refreshSessions();activity.showToast(WorkspaceText.tr("Пресет запуска добавлен"),false);renderContent();},()->activity.showToast(tr("Пресет не записан. Повторите сохранение; проверьте свободное место и доступ.","The preset was not written. Retry saving; check free space and access."),true));
    }
    private String tr(String ru,String en){return WorkspaceLanguage.code(activity).equals("ru")?ru:en;}
    private void closeSession(WorkspaceStore.Session profile) {
        if(!store.isWritable()){activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"),true);return;}

        if(WorkspaceStore.isBase(profile))return;
        TerminalSession target = liveFor(profile);
        if (target == null) { activity.showToast(WorkspaceText.tr("Сессия уже закрыта"), false); return; }
        if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
        AlertDialog.Builder dialog = WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("Закрыть сессию «") + profile.name + "»?");
        String desktopWarning=desktopUi!=null&&desktopUi.owns(profile)?tr("\nГрафический рабочий стол и его программы тоже будут закрыты. Сохраните изменения в них заранее.","\nThe graphical desktop and its programs will also close. Save their work first."):"";
        if(isAgent(profile)){
            dialog.setTitle(tr("Закрыть чат «","Close chat “")+profile.name+tr("»?","”?"));
            dialog.setMessage(tr("Процесс будет остановлен. История разговора сохранится.","The process will stop. Conversation history will be retained."));
            if(profile.saved){
                dialog.setTitle(tr("Закрыть чат „","Close chat “")+profile.name+tr("“?","”?"));
                dialog.setNegativeButton(tr("Нет","No"),null);
                dialog.setPositiveButton(tr("Да","Yes"),(d,w)->{profile.keepHistory=true;finishClose(profile,target,true);});
            }else{
            dialog.setNegativeButton(tr("Сохранить чат и закрыть","Save chat and close"),(d,w)->{profile.keepHistory=true;bindChatForSave(profile,target,()->finishClose(profile,target,true));});
            dialog.setPositiveButton(tr("Закрыть","Close"),(d,w)->{profile.keepHistory=true;finishClose(profile,target,false);});
            }
            dialog.show();return;
        }
        if (profile.saved) {
            dialog.setMessage(WorkspaceText.tr("Процесс будет остановлен, вкладка терминала закрыта. Сохранённые настройки и история останутся.")+desktopWarning)
                .setPositiveButton(WorkspaceText.tr("Закрыть сессию"), (d, which) -> finishClose(profile, target, true));
        } else {
            LinearLayout body=column();body.addView(text(tr("«Сохранить и закрыть» сохраняет настройки сессии для повторного запуска. Работающие процессы будут остановлены.\n\nИстория команд оболочки в приложении сохраняется. История чатов CLI-агентов хранится отдельно и при закрытии не удаляется.","“Save and close” saves the session settings for another launch. Running processes will stop.\n\nApp-side shell command history is retained. CLI agent conversations are stored separately and are not deleted when closing."),13,MUTED));
            if(!desktopWarning.isEmpty())body.addView(text(desktopWarning,13,MUTED));
            dialog.setView(AgentStatusUi.scroll(body)).setPositiveButton(tr("Сохранить и закрыть","Save and close"), (d, which) -> {profile.keepHistory=true;finishClose(profile, target, true);})
                .setNegativeButton(tr("Закрыть","Close"), (d, which) -> {profile.keepHistory=true;finishClose(profile, target, false);});
        }
        dialog.show();
    }

    private final java.util.Set<String> closeSaving=new java.util.HashSet<>();
    private void finishClose(WorkspaceStore.Session profile, TerminalSession target, boolean save) {finishClose(profile,target,save,false);}
    private void finishClose(WorkspaceStore.Session profile, TerminalSession target, boolean save,boolean aiChecked) {
        if(closed||WorkspaceStore.isBase(profile)||closeSaving.contains(profile.id)||restartPreparing.contains(profile.id)||!store.sessions.contains(profile))return;
        if (liveFor(profile) != target||pendingCloses.contains(target.mHandle)||pendingRestarts.containsKey(target.mHandle)||stoppingHandles.contains(target.mHandle)) return;
        if(save&&!profile.saved&&profile.environment.equals("codex")&&profile.codexChat.equals("new")&&target.isRunning()) {
            if(codexLoading){activity.showToast(WorkspaceText.tr("Дождитесь обновления статуса и повторите закрытие"),false);return;}
            loadCodexStatus(profile,()->{if(profile.codexChat.equals("id"))finishClose(profile,target,true);else activity.showToast(WorkspaceText.tr("ID чата ещё не получен. Дождитесь запуска либо выберите закрытие без сохранения."),true);});return;
        }
        if (target.isProcessStatusUnknown()) {
            activity.showToast(tr("Состояние процесса не подтверждено. Сессия остаётся открытой.",
                "The process state is unconfirmed. The session remains open."), true);
            return;
        }
        if (target.isRunning() && target.getPid() <= 0) {
            activity.showToast(WorkspaceText.tr("Дождитесь запуска сессии"), false); return;
        }
        if(save&&!aiChecked){
            boolean wasSaved=profile.saved;long wasUpdated=profile.updated;
            WorkspaceStore.Session captured=WorkspaceRestart.snapshot(profile);
            profile.saved=true;profile.updated=System.currentTimeMillis();closeSaving.add(profile.id);
            store.save(()->{closeSaving.remove(profile.id);if(sidebar!=null)sidebar.refreshSessions();if(WorkspaceRestart.sameRun(profile,captured))finishClose(profile,target,true,true);},()->{
                closeSaving.remove(profile.id);profile.saved=wasSaved;profile.updated=wasUpdated;
                if(sidebar!=null)sidebar.refreshSessions();activity.showToast(tr("Не удалось сохранить чат. Закрытие не выполнено.","Could not save the chat. It was not closed."),true);
            });return;
        }
        if(desktopUi!=null)desktopUi.sessionClosed(profile);
        if(!save)store.save(); pendingRestarts.remove(target.mHandle);
        if (target.isRunning()) { pendingCloses.add(target.mHandle); finishWorkspaceSession(target); }
        else {
            removeAndRetire(profile,target); refresh();
        }
    }
    public boolean closeCapturedTerminal(TerminalSession terminal) {
        WorkspaceStore.Session profile=terminal==null?null:profileFor(terminal);
        if(profile==null||liveFor(profile)!=terminal)return false;
        closeSession(profile); return true;
    }
    private boolean removeAndRetire(WorkspaceStore.Session profile,TerminalSession terminal) {
        TermuxService service=activity.getTermuxService();
        if(service==null||liveFor(profile)!=terminal||service.getIndexOfSession(terminal)<0)return false;
        boolean wasCreating=creating; creating=true;
        try {
            activity.getTermuxTerminalSessionClient().removeFinishedSession(terminal);
            if(service.getIndexOfSession(terminal)>=0)return false;
            retireProfile(profile); return true;
        } finally { creating=wasCreating; }
    }
    /** Only after the process exits: it must not recreate the history while we remove it. */
    private void retireProfile(WorkspaceStore.Session profile) {
        if(WorkspaceStore.isBase(profile))return;
        profile.handle = "";
        profile.codexRunV4=false;
        profile.codexChatV4=false;
        profile.agentStopV1=false;
        if (!profile.saved) { store.sessions.remove(profile); if(!profile.keepHistory)eraseSessionFiles(profile); }
        store.save();
    }
    private void eraseSessionFiles(WorkspaceStore.Session profile) {
        char[] secret = pendingSshPasswords.remove(profile.id); if (secret != null) java.util.Arrays.fill(secret, '\0');
        File dir = SessionShell.directory(activity.getFilesDir(), profile.id);
        reader.execute(() -> {
            try{PackageOperationJournal.collect(activity.getFilesDir(),profile.id);}catch(Exception ignored){}
            File[] files = dir.listFiles(); boolean removed = true;
            if (files != null) for (File f : files) if (!f.delete()) removed = false;
            if (dir.exists() && !dir.delete()) removed = false;
            if (!removed) activity.runOnUiThread(() -> activity.showToast(WorkspaceText.tr("Не удалось полностью удалить историю сессии"), true));
        });
    }
    private void confirm(String message, Runnable action) {
        WorkspaceDialogs.builder(activity).setMessage(message).setPositiveButton(WorkspaceText.tr("Продолжить"), (d, w) -> action.run()).setNegativeButton(WorkspaceText.tr("Отмена"), null).show();
    }
    private void sendInput() {

        TerminalSession current = activity.getCurrentSession();
        if (current == null || !current.isRunning() || current.getPid() <= 0) { activity.showToast(WorkspaceText.tr("Нет работающего терминала"), false); return; }
        String command = terminalInput.getText().toString();
        if (command.trim().isEmpty() && !(agentChatUi!=null&&agentChatUi.handlesComposer()&&agentChatUi.hasAttachments())) return;
        WorkspaceStore.Session profile=profileFor(current);
        if(profile!=null&&(profile.aiAgent.equals("opencode")||profile.geminiAgent||profile.claudeAgent||CodexChatControl.enabled(activity.getFilesDir(),profile))&&agentChatUi.handlesComposer()){
            agentChatUi.send(command,()->{store.recordCommand(command);if(activity.getCurrentSession()==current&&terminalInput.getText().toString().equals(command)){terminalInput.setText("");terminalDrafts.remove(current.mHandle);if(agentChatUi.showing()&&screen==Screen.TERMINAL&&!activityStopped)leaveAgentInputIdle();}});return;
        }
        if(profile!=null&&profile.geminiAgent&&!GeminiCli.antigravity(profile)&&current.getEmulator()!=null){
            final String run=profile.geminiSocketId;final boolean mode=interactiveInput;
            geminiInputDispatch.send(command,new GeminiInputDispatch.Target(){
                public boolean current(){return !closed&&!activityStopped&&activity.getCurrentSession()==current&&current.isRunning()&&run.equals(profile.geminiSocketId)&&interactiveInput==mode&&terminalInput.getText().toString().equals(command);}
                public void paste(String value){current.getEmulator().paste(value);}
                public void enter(){current.write("\r");store.recordCommand(command);terminalInput.setText("");terminalDrafts.remove(current.mHandle);if(interactiveInput)activity.getTerminalView().requestFocus();else terminalInput.requestFocus();}
                public void cancelled(String value){activity.showToast(tr("Отправка отменена: текст остался во вводе Gemini. Его можно отправить в интерактивном режиме.","Submission cancelled: the text remains in Gemini's composer. Submit it in interactive mode."),true);}
            },(task,delay)->codexHandler.postDelayed(task,delay));return;
        }
        if (current.getEmulator() != null) {
            current.getEmulator().paste(command); current.write("\r");
        } else current.write(command + "\r");
        store.recordCommand(command);
        terminalInput.setText("");
        terminalDrafts.remove(current.mHandle);
        if (interactiveInput) activity.getTerminalView().requestFocus();
        else terminalInput.requestFocus();
    }
    private void openInputEntry(Object item, Runnable back) {
        if(item instanceof WorkspaceStore.Alias){openAlias((WorkspaceStore.Alias)item,back);return;}
        boolean isNote = item instanceof WorkspaceStore.Note;
        WorkspaceStore.Note note = isNote ? (WorkspaceStore.Note) item : null;
        WorkspaceStore.Command command = isNote ? null : (WorkspaceStore.Command) item;
        String name = isNote ? note.name : command.name;
        LinearLayout body = previewBody(isNote ? note.text : command.command, !isNote);
        previewMetadata(body, isNote ? note.category : command.category, isNote ? note.favorite : command.favorite);
        AlertDialog preview = WorkspaceDialogs.builder(activity).setTitle(name)
            .setView(formScroll(body)).setPositiveButton(WorkspaceText.tr("Назад"), (dialog, which) -> back.run()).create();
        preview.setOnCancelListener(dialog -> back.run());
        previewAction(body, WorkspaceText.tr("Вставить в сессию"), R.drawable.workspace_commands, () -> {
            preview.dismiss();
            WorkspaceStore.Command value = new WorkspaceStore.Command();
            value.command = isNote ? note.text : command.command;
            insertIntoCurrent(value);
        });
        previewAction(body, WorkspaceText.tr("Редактировать"), R.drawable.workspace_edit, () -> {
            preview.dismiss(); if (isNote) editNote(note); else editCommand(command);
        });
        previewAction(body, WorkspaceText.tr("Удалить"), R.drawable.workspace_delete, () -> {
            if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
            preview.dismiss();
            confirm((isNote ? WorkspaceText.tr("Удалить заметку «") : WorkspaceText.tr("Удалить команду «")) + name + "»?", () -> {
                if (isNote) store.notes.remove(note); else store.commands.remove(command);
                store.save(); renderContent();
            });
        });
        preview.show();
    }
    private void chooseInputCommand(){chooseInputCommand(agentChatUi!=null&&agentChatUi.handlesComposer()?2:0);}
    private void chooseInputCommand(int selectedLibrary){
        final String handle=terminalInputHandle;
        chooseInputCommand(selectedLibrary,value->{if(!java.util.Objects.equals(handle,terminalInputHandle)){activity.showToast(tr("Сессия изменилась. Откройте выбор снова.","Session changed. Reopen the picker."),true);return;}terminalInput.setText(value);terminalInput.setSelection(terminalInput.length());},false);
    }
    private void chooseInputCommand(int selectedLibrary,java.util.function.Consumer<String> insert,boolean forceTerminal) {
        hideDialogKeyboard();
        final boolean notesOnly=!forceTerminal&&agentChatUi!=null&&agentChatUi.handlesComposer();
        List<WorkspaceStore.Command> commands = new ArrayList<>(notesOnly?Collections.emptyList():store.commands);
        Collections.sort(commands, (a, b) -> Boolean.compare(b.favorite, a.favorite));
        List<WorkspaceStore.Note> notes = new ArrayList<>(store.notes);
        Collections.sort(notes, (a, b) -> Boolean.compare(b.favorite, a.favorite));
        int[] libraryTab = {notesOnly?2:selectedLibrary};
        String[] queries = {"", "", ""};
        List<WorkspaceStore.Alias> aliases = new ArrayList<>(notesOnly?Collections.emptyList():store.aliases);WorkspaceStore.Session aliasOwner=activity.getCurrentSession()==null?null:profileFor(activity.getCurrentSession());String aliasScope=aliasOwner==null?"termux":ProjectFiles.environment(aliasOwner);aliases.removeIf(a->!a.environment.equals(aliasScope));aliases.sort((a,b)->Boolean.compare(b.favorite,a.favorite));
        List<Object> visible = new ArrayList<>(notesOnly?notes:commands);
        android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
            public int getCount() { return visible.size(); }
            public Object getItem(int position) { return visible.get(position); }
            public long getItemId(int position) { return position; }
            public View getView(int position, View recycled, ViewGroup parent) {
                FrameLayout outer = new FrameLayout(activity); outer.setPadding(dp(16), dp(4), dp(16), dp(4));
                Object item = getItem(position);
                WorkspaceStore.Command preview;
                if (item instanceof WorkspaceStore.Note) {
                    WorkspaceStore.Note note = (WorkspaceStore.Note) item;
                    preview = new WorkspaceStore.Command(); preview.name = note.name; preview.command = note.text;
                    preview.category = note.category; preview.favorite = note.favorite;
                } else if(item instanceof WorkspaceStore.Alias){WorkspaceStore.Alias a=(WorkspaceStore.Alias)item;preview=new WorkspaceStore.Command();preview.name=a.name;preview.command=a.command;preview.category=WorkspaceAliases.label(a.environment)+" · "+a.category;preview.favorite=a.favorite;
                } else preview = (WorkspaceStore.Command) item;
                LinearLayout row = WorkspaceDialogs.commandRow(activity, preview, true); row.setDuplicateParentStateEnabled(true);
                outer.addView(row, new FrameLayout.LayoutParams(-1, -2)); return outer;
            }
        };
        LinearLayout heading = column(); heading.setPadding(dp(20), dp(18), dp(20), dp(12));
        heading.setFocusableInTouchMode(true);
        LinearLayout tabs = row();tabs.setTag("input-library-tabs");
        TextView commandTab = button(tr("Команды","Commands"), true, () -> {});
        TextView aliasTab=button("Alias",false,()->{});
        TextView notesTab = button(WorkspaceText.tr("Заметки"), false, () -> {});
        commandTab.setMaxLines(2); notesTab.setMaxLines(2);
        commandTab.setPadding(dp(6), dp(8), dp(6), dp(8));
        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(0, -2, 1); tabParams.setMarginEnd(dp(8));
        tabs.addView(commandTab, tabParams); LinearLayout.LayoutParams aliasParams=new LinearLayout.LayoutParams(0,-2,1);aliasParams.setMarginEnd(dp(8));tabs.addView(aliasTab,aliasParams); tabs.addView(notesTab, new LinearLayout.LayoutParams(0, -2, 1)); heading.addView(text(libraryTab[0]==2?tr("Заметки","Notes"):libraryTab[0]==1?"Aliases":tr("Команды","Commands"),18,TEXT));
        TextView hint = text(WorkspaceText.tr("Нажми на карточку, чтобы прочитать полностью"), 12, MUTED); hint.setPadding(0, dp(8), 0, dp(12)); heading.addView(hint);
        EditText search = field(WorkspaceText.tr("Найти команду"), "", false); search.setContentDescription(WorkspaceText.tr("Поиск в меню звёздочки"));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setMinHeight(dp(48)); heading.addView(search, new LinearLayout.LayoutParams(-1, -2));
        TextView empty = text(commands.isEmpty() ? tr("Сохраните команду в библиотеке.","Save a command in the library.") : WorkspaceText.tr("Ничего не найдено"), 12, MUTED);
        empty.setPadding(0, dp(12), 0, 0); empty.setVisibility(commands.isEmpty() ? View.VISIBLE : View.GONE); heading.addView(empty);
        AlertDialog.Builder builder = WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setCustomTitle(heading)
            .setAdapter(adapter, (dialog, index) -> {
                hideDialogKeyboard();
                Object item=visible.get(index);String title,value;
                if(item instanceof WorkspaceStore.Note){title=((WorkspaceStore.Note)item).name;value=((WorkspaceStore.Note)item).text;}
                else if(item instanceof WorkspaceStore.Alias){title=((WorkspaceStore.Alias)item).name;value=((WorkspaceStore.Alias)item).name;}
                else{title=((WorkspaceStore.Command)item).name;value=((WorkspaceStore.Command)item).command;}
                String previewText=item instanceof WorkspaceStore.Alias?((WorkspaceStore.Alias)item).command:value;
                LinearLayout preview=previewBody(previewText,!(item instanceof WorkspaceStore.Note),true);
                if(item instanceof WorkspaceStore.Alias){WorkspaceStore.Alias alias=(WorkspaceStore.Alias)item;previewMetadata(preview,alias.category,alias.favorite);preview.addView(text(WorkspaceAliases.label(alias.environment),12,MUTED));}
                AlertDialog details=WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(title).setView(formScroll(preview)).setPositiveButton(tr("Вставить","Insert"),(d,w)->insert.accept(value)).create();WorkspaceDialogs.centerLibrary(details);details.show();
            });
        String input = terminalInput.getText().toString();

        Runnable refresh = () -> {
            String key = search.getText().toString().toLowerCase(java.util.Locale.ROOT); visible.clear();
            if(libraryTab[0]==1){for(WorkspaceStore.Alias a:aliases)if((a.name+" "+a.command+" "+a.category+" "+WorkspaceAliases.label(a.environment)).toLowerCase(java.util.Locale.ROOT).contains(key))visible.add(a);
            }else if (libraryTab[0]==2) {
                for (WorkspaceStore.Note note : notes) if ((note.name + " " + note.text + " " + note.category)
                    .toLowerCase(java.util.Locale.ROOT).contains(key)) visible.add(note);
            } else {
                for (WorkspaceStore.Command command : commands) if ((command.name + " " + command.command + " " + command.category)
                    .toLowerCase(java.util.Locale.ROOT).contains(key)) visible.add(command);
            }
            boolean libraryEmpty = libraryTab[0]==1?aliases.isEmpty():libraryTab[0]==2 ? notes.isEmpty() : commands.isEmpty();
            empty.setText(libraryTab[0]==1?(libraryEmpty?tr("Сохраните alias в библиотеке.","Save an alias in the library."):WorkspaceText.tr("Ничего не найдено")):libraryEmpty ? (libraryTab[0]==2 ? WorkspaceText.tr("Сохраните заметку в библиотеке.") : tr("Сохраните команду в библиотеке.","Save a command in the library.")) : WorkspaceText.tr("Ничего не найдено"));
            empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE); adapter.notifyDataSetChanged();
            hint.setText(WorkspaceText.tr("Нажми на карточку, чтобы прочитать полностью"));
            search.setHint(libraryTab[0]==1?tr("Найти alias","Find alias"):libraryTab[0]==2 ? WorkspaceText.tr("Найти заметку") : WorkspaceText.tr("Найти команду"));
            for (TextView tab : new TextView[]{commandTab,aliasTab,notesTab}) {
                boolean selected = (tab==commandTab?0:tab==aliasTab?1:2)==libraryTab[0]; tab.setSelected(selected);
                tintButton(tab, selected ? ACCENT : TEXT);
                tab.setBackground(WorkspaceRipple.background(activity,shape(selected ? 0xff343531 : PANEL, selected ? ACCENT : BORDER, 12),12));
            }
        };
        commandTab.setOnClickListener(v -> { libraryTab[0]=0; search.setText(queries[0]); refresh.run(); });
        aliasTab.setOnClickListener(v -> { libraryTab[0]=1; search.setText(queries[1]); refresh.run(); });
        notesTab.setOnClickListener(v -> { libraryTab[0]=2; search.setText(queries[2]); refresh.run(); });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                queries[libraryTab[0]] = value.toString(); refresh.run();
            }
            public void afterTextChanged(Editable value) {}
        });
        refresh.run();
        search.setOnEditorActionListener((v, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0); return true;
        });
        AlertDialog picker = builder.create();
        Runnable openSearchKeyboard=()-> {
            search.requestFocus();
            search.post(()-> {if(picker.isShowing() && search.hasFocus())((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);});
        };
        search.setShowSoftInputOnFocus(true);
        search.setOnClickListener(v->openSearchKeyboard.run());
        search.setOnFocusChangeListener((v,focused)-> {if(focused)openSearchKeyboard.run();});
        WorkspaceDialogs.centerLibrary(picker);
        picker.setOnShowListener(d -> {
            WorkspaceDialogs.centerLibrary(picker);
            // AlertController does not inspect customTitle for text editors.
            picker.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            picker.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            heading.requestFocus();
        });picker.show();
    }
    private void settingsRow(LinearLayout form,String label,Runnable action){TextView row=WorkspaceDialogs.action(activity,label,0);row.setOnClickListener(v->action.run());form.addView(row);}
    private void globalSettings(){show(Screen.SETTINGS,true);}
    private void settingsPage(LinearLayout form){
        form.setTag("workspace-global-settings");form.setPadding(dp(21),0,dp(21),dp(24));
        LinearLayout appearance=WorkspaceSettingsPage.group(form,tr("Внешний вид","Appearance"));
        String languageCode=WorkspaceLanguage.choice(activity);
        String languageName=languageCode.equals("ru")?"Русский":languageCode.equals("en")?"English":"System";
        LinearLayout[] language={null};language[0]=WorkspaceSettingsPage.row(appearance,tr("Язык интерфейса","Interface language"),languageName,R.drawable.sidebar_phosphor_translate,()->{WorkspacePopover popup=new WorkspacePopover(activity).animated();String[] codes={"system","ru","en"},labels={"System","Русский","English"};for(int i=0;i<codes.length;i++){final String value=codes[i];popup.item(labels[i],0,()->{WorkspaceLanguage.select(activity,value);WorkspaceLanguage.apply(activity);refreshLanguage();});}popup.showDropdown(language[0]);});
        WorkspaceSettingsPage.separator(appearance);SessionTextSize.control(appearance,()->{previewChatScale();if(activity.getPreferences()!=null)activity.getTerminalView().setTextSize(SessionTextSize.terminalPixels(activity,activity.getPreferences().getFontSize()));});
        LinearLayout agents=WorkspaceSettingsPage.group(form,tr("Агенты AI","AI agents"));
        WorkspaceSettingsPage.row(agents,tr("Инструкции агентов","Agent instructions"),tr("Общие правила работы выбранного агента","Shared rules for the selected agent"),R.drawable.sidebar_phosphor_book_open_text,()->AgentInstructionsUi.show(activity,currentProfile()));
        WorkspaceSettingsPage.row(agents,AgentSkillsUi.label(activity),tr("Общие навыки по окружениям и агентам","Shared skills by environment and agent"),R.drawable.sidebar_phosphor_sparkle,()->AgentSkillsUi.show(activity,currentProfile()));
        LinearLayout data=WorkspaceSettingsPage.group(form,tr("Данные","Data"));
        WorkspaceSettingsPage.toggle(data,tr("Автопроверка обновлений приложения","Automatic app update checks"),tr("Проверять при открытии приложения","Check when opening the app"),R.drawable.sidebar_phosphor_arrows_clockwise,WorkspaceUpdates.autoEnabled(activity),enabled->WorkspaceUpdates.autoEnabled(activity,enabled));
        WorkspaceSettingsPage.row(data,WorkspaceEnvironmentUpdates.label(activity),tr("Сведения о доступных обновлениях","Available update information"),R.drawable.sidebar_phosphor_package,()->WorkspaceEnvironmentUpdates.show(activity));
        WorkspaceSettingsPage.row(data,WorkspaceErrorLibraryUi.label(activity),tr("Справка и диагностика","Help and diagnostics"),R.drawable.sidebar_phosphor_bug,()->WorkspaceErrorLibraryUi.show(activity,value->{WorkspaceStore.Command command=new WorkspaceStore.Command();command.command=value;insertCommand(command);}));
        WorkspaceSettingsPage.row(data,tr("Истории чатов","Chat histories"),tr("Сохранённые разговоры агентов","Saved agent conversations"),R.drawable.sidebar_phosphor_chats,this::showChatHistories);
        WorkspaceSettingsPage.row(data,WorkspaceStorageCleanup.label(activity),tr("Выбрать данные перед очисткой","Choose data before cleanup"),R.drawable.sidebar_phosphor_broom,()->new WorkspaceStorageCleanup(activity,store,this::cleanupScopeInUse,p->liveFor(p)!=null,()->WorkspaceBackupUi.showRestored(activity,store,this::refreshLanguage),()->showChatHistories(true),this::refreshLanguage).show());
        WorkspaceSettingsPage.row(data,WorkspaceBackupUi.label(activity),tr("Создание, проверка, восстановление и Alias","Create, verify, restore and aliases"),R.drawable.sidebar_phosphor_archive,()->WorkspaceBackupUi.show(activity,store,this::refreshLanguage,command->{WorkspaceStore.Session installation=new WorkspaceStore.Session();installation.name=tr("Пакеты из бэкапа","Backup packages");installation.environment="termux";installation.directory=TermuxConstants.TERMUX_HOME_DIR_PATH;installation.startup=command;launchNew(installation,true);}));
    }
    private WorkspaceStore.Session currentProfile(){TerminalSession t=activity.getCurrentSession();return t==null?null:profileFor(t);}
    private void agentSettings(){
        List<WorkspaceStore.Session> agents=new ArrayList<>();for(WorkspaceStore.Session p:sortedSessions())if(isAgent(p))agents.add(p);
        String[] names=new String[agents.size()+1];for(int i=0;i<agents.size();i++)names[i]=agents.get(i).name;names[agents.size()]=tr("Создать чат","Create chat");
        WorkspaceDialogs.builder(activity).setTitle(tr("Агенты и модели","Agents and models")).setItems(names,(d,n)->{if(n==agents.size())createAgentChat();else{WorkspaceStore.Session owner=agents.get(n);if(liveFor(owner)==null)editSession(owner);else selectedAction(owner,()->{renderCodexStatus();if(codexStatus.getChildCount()>0)codexStatus.getChildAt(0).performClick();});}}).setNegativeButton(tr("Назад","Back"),null).show();
    }
    private void showChatHistories(){showChatHistories(false);}
    private void showChatHistories(boolean guarded){new WorkspaceChatHistories(activity,store,reader,e->{for(WorkspaceStore.Session p:store.sessions)if((p.environment.equals("codex")||p.aiAgent.equals("codex"))&&!p.claudeAgent&&!p.geminiAgent&&p.codexEnvironment.equals(e.environment)&&liveFor(p)!=null&&(p.codexThread.equals(e.id)||!p.codexChat.equals("id")))return true;return false;},()->{},guarded).show();}
    private boolean cleanupScopeInUse(String scope){
        if(activity.getTermuxService()==null)return true;
        if(scope.startsWith("history:")){String id=scope.substring(8);for(WorkspaceStore.Session p:store.sessions)if(p.id.equals(id)&&liveFor(p)!=null)return true;return false;}
        Set<String> running=new java.util.HashSet<>();
        for(com.termux.shared.shell.TermuxSession item:activity.getTermuxService().getTermuxSessions()){
            com.termux.terminal.TerminalSession terminal=item.getTerminalSession();if(terminal.isRunning())running.add(terminal.mHandle);
        }
        if(WorkspaceStorageCleanup.scopeInUse(store,scope,running))return true;
        if(scope.equals("termux"))for(com.termux.shared.shell.TermuxSession item:activity.getTermuxService().getTermuxSessions()){
            TerminalSession terminal=item.getTerminalSession();WorkspaceStore.Session profile=profileFor(terminal);
            if(terminal.isRunning()&&WorkspaceStore.isBase(profile))try{
                String stat=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc",Integer.toString(terminal.getPid()),"stat")),java.nio.charset.StandardCharsets.UTF_8);
                if(!WorkspaceStorageCleanup.idleBaseShell(stat))return true;
            }catch(Exception unavailable){return true;}
        }
        if(scope.equals("termux"))for(String handle:running){boolean known=false;for(WorkspaceStore.Session profile:store.sessions)if(handle.equals(profile.handle)){known=true;break;}if(!known)return true;}
        return false;
    }
    private void showDiagnostics(WorkspaceStore.Session profile){WorkspaceDiagnostics.register(profile,false);WorkspaceDiagnosticsUi.show(activity,profile,()->liveFor(profile),()->desktopUi==null?"":desktopUi.diagnostics(profile),done->{if(desktopUi==null)done.run();else desktopUi.prepareDiagnostics(profile,done);});}
    private void confirmCancelStartup(WorkspaceStore.Session profile){
        if(!SessionShell.hasCancellableStartup(profile))return;
        StringBuilder commands=new StringBuilder();int step=0;for(String command:profile.startupCommands())commands.append(++step).append(". ").append(command).append("\n\n");
        LinearLayout body=previewBody(commands.toString().trim(),true);
        TextView explanation=text(WorkspaceText.tr("Отменить следующие шаги запуска? Ниже все настроенные команды. Уже выполняемая команда продолжит работу."),13,MUTED);body.addView(explanation,0);
        WorkspaceDialogs.builder(activity).glass(WorkspaceGlass.Kind.LIQUID).setTitle(WorkspaceText.tr("Отменить команды запуска"))
            .setView(formScroll(body)).setPositiveButton(WorkspaceText.tr("Да"),(d,w)->cancelStartup(profile))
            .setNegativeButton(WorkspaceText.tr("Нет"),null).show();
    }
    private void cancelStartup(WorkspaceStore.Session profile){
        if(!SessionShell.hasCancellableStartup(profile))return;
        try {SessionShell.cancel(activity.getFilesDir(),profile.id);activity.showToast(WorkspaceText.tr("Следующие команды отменены. Текущий процесс продолжает работу."),true);}
        catch(IOException e){activity.showToast(WorkspaceText.tr("Не удалось отменить команды"),true);}
    }
    public void prepareKeyboardWindow() {
        activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        activity.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
    }
    public void toggleKeyboard() {
        prepareKeyboardWindow();
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        View target = interactiveInput ? activity.getTerminalView() : terminalInput;
        if (target.hasFocus() && com.termux.shared.view.KeyboardUtils.isSoftKeyboardVisible(activity)) {
            keyboard.hideSoftInputFromWindow(target.getWindowToken(), 0);
        } else {
            target.requestFocus(); target.post(()->keyboard.showSoftInput(target,0));
        }
    }
    private void updateComposerLimits(){
        if(composerControls==null||agentChatUi==null||!agentChatUi.showing())return;populateComposerLimits(composerControls.limits);
    }
    private void populateComposerLimits(ComposerLimits limits){WorkspaceStore.Session p=currentProfile();long now=System.currentTimeMillis();
        if(p!=null&&p.claudeAgent)limits.claude(claudeLiveUi.subscriptionSnapshot(p),now);
        else if(p!=null&&p.environment.equals("codex")&&!p.geminiAgent&&!p.aiAgent.equals("opencode"))limits.codex(codexStatuses.get(p.id),now);
        else limits.unavailable();
    }
    private void updateAgentComposer(){if(composerControls==null)return;boolean chat=agentChatUi!=null&&agentChatUi.keepsChatPresentation()&&(desktopUi==null||!desktopUi.showing());composerControls.present(chat);composerControls.stopAvailable(chat&&agentChatUi.canShowStop());composerControls.terminalModes(interactiveInput,toolbarVisibility==View.VISIBLE);updateComposerLimits();if(agentHeaderOverlay!=null)agentHeaderOverlay.present(chat||screen==Screen.TERMINAL&&(desktopUi==null||!desktopUi.showing()));applyHeaderSurface();}
    private void setInteractiveInput(boolean enabled) {
        if(agentChatUi!=null&&agentChatUi.handlesComposer())return;
        prepareKeyboardWindow();
        interactiveInput = enabled;
        activity.getSharedPreferences("workspace-input", Context.MODE_PRIVATE).edit()
            .putBoolean("interactive-input", enabled).apply();
        activity.getTerminalView().setSoftKeyboardInputEnabled(enabled);
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.restartInput(activity.getTerminalView());
        if (enabled) {
            activity.getTerminalView().requestFocus();
            keyboard.showSoftInput(activity.getTerminalView(), InputMethodManager.SHOW_IMPLICIT);
        } else {
            terminalInput.requestFocus();
            keyboard.hideSoftInputFromWindow(terminalInput.getWindowToken(), 0);
        }
    }
    private void insertCommand(WorkspaceStore.Command command) {
        List<TerminalSession> targets = new ArrayList<>();
        for (TermuxSession session : live()) if (session.getTerminalSession().isRunning()) targets.add(session.getTerminalSession());
        if (targets.size() > 1) {
            String[] labels = new String[targets.size()];
            for (int i = 0; i < targets.size(); i++) {
                TerminalSession target = targets.get(i);
                labels[i] = (target.mSessionName == null ? WorkspaceText.tr("Терминал ") + (i + 1) : target.mSessionName)
                    + " · " + compact(target.getCwd());
            }
            WorkspaceDialogs.builder(activity).setTitle(WorkspaceText.tr("В какой терминал вставить?")).setItems(labels, (dialog, index) -> {
                TerminalSession target = targets.get(index);
                boolean present = false;
                for (TermuxSession session : live()) if (session.getTerminalSession() == target) present = true;
                if (!present || !target.isRunning()) { activity.showToast(WorkspaceText.tr("Этот терминал уже завершён"), false); return; }
                activity.getTermuxTerminalSessionClient().setCurrentSession(target); insertIntoCurrent(command);
            }).setNegativeButton(WorkspaceText.tr("Отмена"), null).show();
            return;
        }
        if (targets.size() == 1) activity.getTermuxTerminalSessionClient().setCurrentSession(targets.get(0));
        insertIntoCurrent(command);
    }
    private void insertIntoCurrent(WorkspaceStore.Command command) {
        show(Screen.TERMINAL, true);
        terminalInput.setText(command.command);
        terminalInput.setSelection(terminalInput.length());
        terminalInput.requestFocus();
    }
    private String resolve(String directory) {
        if (directory.isEmpty() || directory.equals("~")) return TermuxConstants.TERMUX_HOME_DIR_PATH;
        return directory.startsWith("~/") ? TermuxConstants.TERMUX_HOME_DIR_PATH + directory.substring(1) : directory;
    }
    private void launch(WorkspaceStore.Session s) {
        selectBaseOnStart=false;

        if(WorkspaceChatHistories.deleting(s)){activity.showToast(tr("Удаление истории ещё выполняется","History deletion is still running"),true);return;}

        if(s.restoreReview){editSession(s,false);return;}
        if(activity.getTermuxService()!=null&&store.sessions.contains(s))refresh();
        if(WorkspaceStore.isBase(s))baseRestartFailures=0;
        TerminalSession existing = liveFor(s);
        if (existing != null && existing.isRunning()) {
            activity.getTermuxTerminalSessionClient().setCurrentSession(existing); show(Screen.TERMINAL, true); return;
        }
        if (existing != null) { store.save(); }
        launchNew(s, false);
    }

    private boolean hasPendingEnd(TerminalSession terminal) {
        return terminal != null && (pendingCloses.contains(terminal.mHandle) || pendingRestarts.containsKey(terminal.mHandle) || stoppingHandles.contains(terminal.mHandle));
    }

    private void launchNew(WorkspaceStore.Session s, boolean add) {
        if (hasPendingEnd(liveFor(s)) || rejectOccupiedChat(s)) return;
        if(AgentEnvironmentManager.busy(s)){activity.showToast(tr("Выполняется операция с окружением","An environment operation is in progress"),true);return;}

        if (s.environment.equals("ssh") && s.sshAuth.equals("password") && s.sshEncryptedPassword.isEmpty() && !pendingSshPasswords.containsKey(s.id)) {
            requestSshPassword(s, add); return;
        }
        if (activity.getTermuxService() == null) { activity.showToast(WorkspaceText.tr("Терминальный сервис ещё запускается"), false); return; }
        if (!store.isWritable()) { activity.showToast(WorkspaceText.tr("Библиотека недоступна для записи"), true); return; }
        activity.prepareWorkspaceBootstrap(() -> {
            if(closed||activity.isFinishing())return;
            AgentPreparation.beforeLaunch(activity,s,openTerminal->{
                if(closed||activity.isFinishing())return;
                if(activity.getTermuxService()!=null&&store.sessions.contains(s))refresh();
                TerminalSession previous=liveFor(s);
                if(previous!=null&&previous.isRunning()){activity.getTermuxTerminalSessionClient().setCurrentSession(previous);show(Screen.TERMINAL,true);return;}
                TerminalSession live=create(s,add,previous!=null?previous:null);
                if(live!=null){activity.getTermuxTerminalSessionClient().setCurrentSession(live);show(Screen.TERMINAL,true);if(openTerminal&&(s.geminiAgent||s.claudeAgent||s.aiAgent.equals("opencode")||CodexChatControl.enabled(activity.getFilesDir(),s)))codexHandler.post(()->{if(!closed&&activity.getCurrentSession()==live)agentChatUi.terminal();});}
            });
        });
    }

    /** Used by the original new-session action after bootstrap setup. */
    public TermuxSession createDefault(String name, String directory) {
        WorkspaceStore.Session profile=null;for(WorkspaceStore.Session stored:store.sessions)if(WorkspaceStore.isBase(stored)&&(liveFor(stored)==null||!liveFor(stored).isRunning())){profile=stored;break;}
        boolean add=profile==null;if(add)profile=new WorkspaceStore.Session();
        profile.name=name==null||name.trim().isEmpty()?"Bash":name;
        if(!hasBaseProfile()||WorkspaceStore.isBase(profile)){profile.id=WorkspaceStore.BASE_TERMINAL_ID;profile.name="Terminal";profile.environment="termux";}
        profile.directory=WorkspaceStore.isBase(profile)||directory==null?TermuxConstants.TERMUX_HOME_DIR_PATH:directory;
        TerminalSession previous=liveFor(profile);TerminalSession session=create(profile,add,previous);
        if (session == null) return null;
        return activity.getTermuxService().getTermuxSession(activity.getTermuxService().getIndexOfSession(session));
    }
    private boolean hasBaseProfile(){for(WorkspaceStore.Session s:store.sessions)if(WorkspaceStore.isBase(s))return true;return false;}
    public boolean isBaseTerminal(TerminalSession terminal){return terminal!=null&&WorkspaceStore.isBase(profileFor(terminal));}
    public void ensureBaseTerminal() {
        TermuxService service=activity.getTermuxService();
        if(closed||creating||baseCreating||!store.isWritable()||service==null||service.wantsToStop()||!new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH+"/bash").isFile())return;
        WorkspaceStore.Session base=null;for(WorkspaceStore.Session s:store.sessions)if(WorkspaceStore.isBase(s)){base=s;break;}
        if(base!=null&&liveFor(base)!=null){selectInitialBase(liveFor(base));return;}
        if(service.getTermuxSessionsSize()>=8)return;
        boolean add=base==null;if(add){base=new WorkspaceStore.Session();base.id=WorkspaceStore.BASE_TERMINAL_ID;}
        base.name="Terminal";base.environment="termux";base.directory=TermuxConstants.TERMUX_HOME_DIR_PATH;base.saved=false;
        baseCreating=true;try{TerminalSession created=create(base,add);if(created!=null){if(selectBaseOnStart)selectInitialBase(created);else if(activity.getCurrentSession()==null)activity.getTermuxTerminalSessionClient().setCurrentSession(created);}}finally{baseCreating=false;}
    }
    private void selectInitialBase(TerminalSession base){if(!selectBaseOnStart)return;selectBaseOnStart=false;if(activity.getCurrentSession()!=base)activity.getTermuxTerminalSessionClient().setCurrentSession(base);show(Screen.TERMINAL,false);}
    private TerminalSession create(WorkspaceStore.Session profile, boolean add) {
        return create(profile, add, null);
    }
    private static void rememberAssignedChat(WorkspaceStore.Session p) {
        if (p.saved && ((p.claudeAgent && "new".equals(p.claudeChat)) ||
            (p.geminiAgent && "new".equals(p.geminiChat)) ||
            ("opencode".equals(p.aiAgent) && "new".equals(p.aiChat)))) WorkspaceRestart.bindRecorded(p);
    }
    private TerminalSession create(WorkspaceStore.Session profile, boolean add, TerminalSession replaced) {
        if (hasPendingEnd(liveFor(profile)) || rejectOccupiedChat(profile)) return null;
        if(profile.restoreReview){editSession(profile,false);return null;}
        if(AgentEnvironmentManager.busy(profile)){activity.showToast(tr("Выполняется операция с окружением","An environment operation is in progress"),true);return null;}
        TermuxService service = activity.getTermuxService();
        if (service == null) return null;
        if(WorkspaceStore.isBase(profile))baseStartedAt=System.currentTimeMillis();
        WorkspaceStore.Session beforeRestart=WorkspaceRestart.snapshot(profile);
        boolean replacing = replaced != null && !replaced.isRunning() && service.getIndexOfSession(replaced) >= 0;
        if (service.getTermuxSessionsSize() >= 8 && !replacing) { activity.showToast(WorkspaceText.tr("Максимум 8 терминалов. Закройте завершённую сессию."), true); return null; }
        String directory = (!WorkspaceEnvironments.alias(profile).isEmpty() || profile.environment.equals("ssh") || (profile.environment.equals("codex") && AgentEnvironments.ubuntu(profile.codexEnvironment))) ? TermuxConstants.TERMUX_HOME_DIR_PATH : resolve(profile.directory);
        if (!new File(directory).isDirectory() || !new File(directory).canExecute()) {
            activity.showToast(WorkspaceText.tr("Каталог недоступен: ") + directory, true); return null;
        }
        SshPasswordBroker broker = null;
        GeminiKeyBroker geminiKeyBroker = null;
        boolean registeredNew=false;
        // A saved, previously launched provider profile can still have the old "new"
        // mode alongside its assigned conversation ID. Resume that ID on cold open.
        if (profile.agentStopV1 || !profile.handle.isEmpty()) rememberAssignedChat(profile);
        String oldCodexRun=profile.codexSocketId, newCodexRun=null, originalHandle=profile.handle;
        String oldGeminiRun=profile.geminiSocketId,oldGeminiThread=profile.geminiThread,oldClaudeRun=profile.claudeSocketId,oldClaudeThread=profile.claudeThread,oldAiRun=profile.aiSocketId,oldAiThread=profile.aiThread,oldAiChat=profile.aiChat;
        String newGeminiRun=null,newClaudeRun=null,newAiRun=null;
        java.util.Set<TerminalSession> sessionsBeforeCreate=null;
        try {
            String askpass = null, socket = null;
            if (profile.environment.equals("ssh") && profile.sshAuth.equals("password")) {
                char[] secret = pendingSshPasswords.remove(profile.id);
                if (secret == null && !profile.sshEncryptedPassword.isEmpty()) secret = SshPasswordVault.decrypt(profile);
                if (secret == null) { activity.showToast(WorkspaceText.tr("Введите пароль в настройках сессии"), true); return null; }
                try {
                    askpass = SessionShell.prepareAskpass(activity.getFilesDir(), profile, activity.getApplicationInfo().sourceDir).getAbsolutePath();
                    broker = new SshPasswordBroker(activity, secret); socket = broker.address;
                } finally { java.util.Arrays.fill(secret, '\0'); }
            }
            if(AgentPreparation.supports(profile))AgentPreparation.prepare(activity);
            if(profile.geminiAgent||profile.claudeAgent)AgentInstructions.prepare(activity);
            if(profile.geminiAgent){GeminiCli.prepare(activity,profile);newGeminiRun=java.util.UUID.randomUUID().toString();profile.geminiSocketId=newGeminiRun;if(profile.geminiChat.equals("new"))profile.geminiThread=java.util.UUID.randomUUID().toString();geminiKeyBroker=GeminiApiKeyVault.prepare(activity,profile);}
            if(profile.claudeAgent){ClaudeCode.prepare(activity);newClaudeRun=java.util.UUID.randomUUID().toString();profile.claudeSocketId=newClaudeRun;if(profile.claudeChat.equals("new"))profile.claudeThread=java.util.UUID.randomUUID().toString();}
            if(profile.aiAgent.equals("opencode")){AiAgents.prepare(activity);AiAgents.prepareLaunch(profile);newAiRun=profile.aiSocketId;}
            if (profile.environment.equals("codex")) { newCodexRun=java.util.UUID.randomUUID().toString();profile.codexSocketId=newCodexRun; CodexSessionShell.prepareBridge(activity);CodexChatControl.prepare(activity,profile); }
            if (profile.environment.equals("codex") && (profile.codexChat.equals("choose") || profile.codexChat.equals("last"))) { activity.showToast(WorkspaceText.tr("Выберите конкретный чат или введите его ID в настройках сессии"), true); return null; }
            File rc = SessionShell.prepare(activity.getFilesDir(), profile, askpass, socket);
            profile.initializeProjectGit=false;
            codexStatuses.remove(profile.id);
            // service notifications are synchronous; register the new profile before they fire.
            if (add) {store.sessions.add(profile);registeredNew=true;}
            creating = true;
            TermuxSession created;
            sessionsBeforeCreate=new java.util.HashSet<>();for(TermuxSession t:service.getTermuxSessions())sessionsBeforeCreate.add(t.getTerminalSession());
            try { created = service.createTermuxSession(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash",
                new String[]{"--rcfile", rc.getAbsolutePath(), "-i"}, null, directory, false, profile.name);
            } finally { creating = false; }
            if (created == null) { if(geminiKeyBroker!=null)geminiKeyBroker.close(); if (broker != null) broker.close(); rollbackUnstarted(profile,registeredNew); activity.showToast(WorkspaceText.tr("Не удалось создать терминал"), true); return null; }
            TerminalSession session = created.getTerminalSession();
            if(isAgent(profile))session.bindWorkspaceRun(profile.id,workspaceRunId(profile));
            if(isAgent(profile)&&!profile.environment.equals("codex")){profile.agentStopV1=true;profile.codexRunV4=false;profile.codexChatV4=false;}
            if (profile.environment.equals("codex")){profile.agentStopV1=false;profile.codexRunV4=true;profile.codexChatV4=AgentEnvironments.ubuntu(profile.codexEnvironment);}
            if(geminiKeyBroker!=null)geminiKeyBroker.attach(session::getPid);
            // The synchronous callback may have adopted it; discard that temporary record.
            WorkspaceStore.Session adopted = profileFor(session);
            if (adopted != null && adopted != profile) store.sessions.remove(adopted);
            profile.handle = session.mHandle;
            // The first launch already has its original command line. Remember its
            // assigned provider ID for the next open of this saved card.
            rememberAssignedChat(profile);
            if(replacing&&desktopUi!=null)desktopUi.sessionRestarted(beforeRestart,profile);
            profile.updated = System.currentTimeMillis();
            configureAgentOutput(session,profile);
            checkCliWhenReady(profile,session);
            WorkspaceDiagnostics.register(profile,true);
            // Create first: removing the last old session would otherwise stop the service.
            if (replacing) service.removeTermuxSession(replaced);
            store.save(); refresh();
            if (profile.environment.equals("codex")) codexHandler.postDelayed(() -> { if (!closed) loadCodexStatus(profile, null); }, 1500);
            return session;
        } catch (java.security.GeneralSecurityException e) {
            if(geminiKeyBroker!=null)geminiKeyBroker.close();
            rollbackUnstarted(profile,registeredNew);
            if (broker != null) broker.close(); activity.showToast(profile.geminiAgent?tr("Сохранённый API-ключ недоступен. Введите его заново в настройках сессии.","The saved API key is unavailable. Enter it again in session settings."):WorkspaceText.tr("Сохранённый пароль недоступен. Введите его заново в настройках сессии."), true); return null;
        } catch (IOException | RuntimeException e) {
            if(geminiKeyBroker!=null)geminiKeyBroker.close();
            rollbackUnstarted(profile,registeredNew);
            WorkspaceDiagnostics.failure(profile,e);
            if (broker != null) broker.close(); activity.showToast(WorkspaceText.tr("Не удалось подготовить сессию"), true); return null;
        } finally {
            // A service callback can throw after registering a terminal. Restore
            // the prior run only when no new terminal appeared and no owner
            // identity changed in the meantime.
            if(newCodexRun!=null&&newCodexRun.equals(profile.codexSocketId)&&originalHandle.equals(profile.handle)){
                boolean registered=false;
                if(sessionsBeforeCreate!=null)for(TermuxSession t:service.getTermuxSessions())if(!sessionsBeforeCreate.contains(t.getTerminalSession())){registered=true;break;}
                if(!registered)profile.codexSocketId=oldCodexRun;
                else {profile.codexRunV4=true;profile.codexChatV4=AgentEnvironments.ubuntu(profile.codexEnvironment);if(registeredNew&&!store.sessions.contains(profile))store.sessions.add(profile);store.save();}
            }
            if(originalHandle.equals(profile.handle)){
                boolean registered=false;if(sessionsBeforeCreate!=null)for(TermuxSession t:service.getTermuxSessions())if(!sessionsBeforeCreate.contains(t.getTerminalSession())){registered=true;break;}
                if(!registered){
                    if(newGeminiRun!=null&&newGeminiRun.equals(profile.geminiSocketId)){profile.geminiSocketId=oldGeminiRun;profile.geminiThread=oldGeminiThread;}
                    if(newClaudeRun!=null&&newClaudeRun.equals(profile.claudeSocketId)){profile.claudeSocketId=oldClaudeRun;profile.claudeThread=oldClaudeThread;}
                    if(newAiRun!=null&&newAiRun.equals(profile.aiSocketId)){profile.aiSocketId=oldAiRun;profile.aiThread=oldAiThread;profile.aiChat=oldAiChat;}
                }else if(newGeminiRun!=null||newClaudeRun!=null||newAiRun!=null){profile.agentStopV1=true;if(registeredNew&&!store.sessions.contains(profile))store.sessions.add(profile);store.save();}
            }
        }
    }
    private void rollbackUnstarted(WorkspaceStore.Session profile,boolean registeredNew) {
        if(registeredNew&&!profile.saved&&profile.handle.isEmpty()&&store.sessions.remove(profile))store.save();
    }
    private WorkspaceStore.Session recoverLiveCodexOwner(TerminalSession terminal) {
        if(!terminal.hasWorkspaceRunBinding())return null;
        WorkspaceStore.Session owner=null;
        for(WorkspaceStore.Session candidate:store.sessions){
            if(!isAgent(candidate)||!terminal.matchesWorkspaceRun(candidate.id,workspaceRunId(candidate)))continue;
            if(owner!=null||liveFor(candidate)!=null)return null;
            owner=candidate;
        }
        return owner;
    }
    public void refresh() {
        if (closed || creating) return;
        boolean changed = false;
        for (TermuxSession live : live()) {
            TerminalSession terminal = live.getTerminalSession();
            if (profileFor(terminal) == null) {
                WorkspaceStore.Session recovered=recoverLiveCodexOwner(terminal);
                if(recovered!=null){recovered.handle=terminal.mHandle;configureAgentOutput(terminal,recovered);changed=true;continue;}
                WorkspaceStore.Session profile = new WorkspaceStore.Session(); profile.handle = terminal.mHandle;
                profile.name = terminal.mSessionName == null ? "Bash" : terminal.mSessionName;
                profile.directory = live.getExecutionCommand().workingDirectory == null ? TermuxConstants.TERMUX_HOME_DIR_PATH : live.getExecutionCommand().workingDirectory;
                profile.updated = System.currentTimeMillis(); store.sessions.add(profile); changed = true;
            } else {
                WorkspaceStore.Session profile = profileFor(terminal);
                configureAgentOutput(terminal,profile);
                if (terminal.mSessionName != null && !profile.name.equals(terminal.mSessionName)) {
                    profile.name = terminal.mSessionName; changed = true;
                }
            }
        }
        if (activity.getTermuxService() != null && store.isWritable()) {
            for (WorkspaceStore.Session profile : new ArrayList<>(store.sessions)) {
                if (!WorkspaceStore.isBase(profile) && !profile.saved && liveFor(profile) == null && (!profile.handle.isEmpty()||unstartedOnLoad.contains(profile.id))) {
                    if (profile.codexRunV4 || profile.agentStopV1) continue; // An app restart is not a request to discard local history.
                    store.sessions.remove(profile); if(!profile.handle.isEmpty()&&!profile.keepHistory)eraseSessionFiles(profile); changed = true;
                }
            }
        }
        if(activity.getTermuxService()!=null)unstartedOnLoad.clear();
        for(WorkspaceStore.Session profile:store.sessions)if(!profile.handle.isEmpty())WorkspaceDiagnostics.register(profile,false);
        if (changed) store.save();
        renderTabs(); renderHeader(); if(screen!=Screen.SERVERS)renderContent();
    }
    public boolean onFinished(TerminalSession session) {
        stoppingHandles.remove(session.mHandle);
        WorkspaceStore.Session profile = profileFor(session);
        if(profile!=null&&!closed&&new File(activity.getFilesDir(),"workspace-package-jobs").isDirectory())try{reader.execute(()->{try{PackageOperationJournal.collect(activity.getFilesDir(),profile.id);}catch(Exception ignored){}});}catch(java.util.concurrent.RejectedExecutionException ignored){}
        WorkspaceDiagnostics.finished(session);
        if(desktopUi!=null&&profile!=null&&!pendingRestarts.containsKey(session.mHandle)&&!WorkspaceStore.isBase(profile))desktopUi.sessionClosed(profile);
        if (profile != null) { store.save(); }
        if(WorkspaceStore.isBase(profile)&&!pendingRestarts.containsKey(session.mHandle)&&activity.getTermuxService()!=null&&!activity.getTermuxService().wantsToStop()) {
            if(System.currentTimeMillis()-baseStartedAt<5000)baseRestartFailures++;else baseRestartFailures=0;
            if(baseRestartFailures>3){activity.showToast(WorkspaceText.tr("Terminal сразу завершается. Проверьте shell-настройки и перезапустите вручную."),true);return true;}
            long delay=Math.max(300,3000-(System.currentTimeMillis()-lastBaseRestart));lastBaseRestart=System.currentTimeMillis();
            codexHandler.postDelayed(()->{if(closed||activity.getTermuxService()==null||activity.getTermuxService().wantsToStop()||liveFor(profile)!=session)return;boolean selected=activity.getCurrentSession()==session;TerminalSession next=create(profile,false,session);if(next!=null){if(selected)activity.getTermuxTerminalSessionClient().setCurrentSession(next);refresh();}},delay);
            return true;
        }
        if (pendingCloses.remove(session.mHandle)) {
            if(profile!=null)removeAndRetire(profile,session);
            refresh(); return true;
        }
        WorkspaceStore.Session restart = pendingRestarts.remove(session.mHandle);
        if (restart == null || activity.getTermuxService() == null || activity.getTermuxService().wantsToStop()) return !mayRemoveFinishedSession(session);
        restartEnded.accept(restart,session);
        return true;
    }
    private void restartEndedSession(WorkspaceStore.Session restart,TerminalSession session){
        if(session.isRunning()||liveFor(restart)!=session||!store.sessions.contains(restart))return;
        boolean wasSelected=activity.getCurrentSession()==session;
        TerminalSession next = create(restart, false, session);
        if (next != null) {
            if(wasSelected){activity.getTermuxTerminalSessionClient().setCurrentSession(next);show(Screen.TERMINAL,true);}else refresh();
        } else {
            store.save(); refresh();
        }
    }
    public boolean onBack() {
        for(WorkspaceFileBrowser browser:new ArrayList<>(fileBrowsers))if(browser.pageBack())return true;
        if(desktopUi!=null&&desktopUi.fullscreenBack())return true;
        if (screen == Screen.SERVERS && servers.back()) return true;
        if(agentChatUi!=null&&agentChatUi.terminalBack())return true;
        if (screen == Screen.TERMINAL) return false;
        show(Screen.TERMINAL, true); return true;
    }
    public void close() {
        glass.close();
        if(sidebar!=null)sidebar.dispose();if(codexModelsDialog!=null)codexModelsDialog.dismiss();closeLibraryWindow();
        cliUpdate.close();
        WorkspaceDocumentationUi.dispose(activity);
        activity.getTerminalView().setWorkspaceTerminalVisible(false);
        if(transferBorder!=null)transferBorder.active(false);if(agentTerminalBorder!=null)agentTerminalBorder.active(false);if(desktopSessionBar!=null)desktopSessionBar.working(false);servers.close();if(activityLine!=null)activityLine.working(false);
        if(agentHeaderOverlay!=null)agentHeaderOverlay.close();if(desktopUi!=null)desktopUi.close();geminiInputDispatch.cancel();if(agentChatUi!=null)agentChatUi.close();if(geminiLiveUi!=null)geminiLiveUi.close();if(claudeLiveUi!=null)claudeLiveUi.close();if(agentReceiptsUi!=null)agentReceiptsUi.close();activity.getTerminalView().setTranscriptTapListener(null);
        terminalDrafts.clear();
        for(WorkspacePackages browser:new ArrayList<>(packageBrowsers))browser.close();packageBrowsers.clear();
        for(WorkspaceFileBrowser browser:new ArrayList<>(fileBrowsers))browser.close();fileBrowsers.clear();
        for (char[] secret : pendingSshPasswords.values()) java.util.Arrays.fill(secret, '\0'); pendingSshPasswords.clear();
        agentEnvironments.close();environmentSetup.close();closed = true; codexApplyGeneration++; if(codexApplyDialog!=null)codexApplyDialog.dismiss(); codexHandler.removeCallbacksAndMessages(null); codexReader.shutdown(); reader.shutdown(); store.close();
    }
}

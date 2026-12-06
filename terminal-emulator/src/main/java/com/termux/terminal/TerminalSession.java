package com.termux.terminal;

import android.annotation.SuppressLint;
import android.os.Handler;
import android.os.Message;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A terminal session, consisting of a process coupled to a terminal interface.
 * <p>
 * The subprocess will be executed by the constructor, and when the size is made known by a call to
 * {@link #updateSize(int, int, int, int)} terminal emulation will begin and threads will be spawned to handle the subprocess I/O.
 * All terminal emulation and callback methods will be performed on the main thread.
 * <p>
 * The child process may be exited forcefully by using the {@link #finishIfRunning()} method.
 * <p>
 * NOTE: The terminal session may outlive the EmulatorView, so be careful with callbacks!
 */
public final class TerminalSession extends TerminalOutput {

    private static final int MSG_NEW_INPUT = 1;
    private static final int MSG_PROCESS_EXITED = 4;
    private static final int MSG_PROCESS_WAIT_FAILED = 5;
    private static final int MSG_PROCESS_REAP_FAILED = 6;

    public final String mHandle = UUID.randomUUID().toString();
    private String mWorkspaceOwner, mWorkspaceRun;
    private boolean mWorkspaceStopUnconfirmed;
    private boolean mWorkspaceStartCancelled;

    /** Bind launch identity once; it survives Activity recreation with this terminal. */
    public synchronized void bindWorkspaceRun(String owner, String run) {
        if (mWorkspaceOwner != null || owner == null || owner.isEmpty() || run == null || run.isEmpty())
            throw new IllegalStateException("Invalid or repeated workspace run binding");
        mWorkspaceOwner = owner; mWorkspaceRun = run;
    }

    public synchronized boolean matchesWorkspaceRun(String owner, String run) {
        return mWorkspaceOwner != null && mWorkspaceOwner.equals(owner) && mWorkspaceRun.equals(run);
    }

    public synchronized boolean hasWorkspaceRunBinding() { return mWorkspaceOwner != null; }
    public synchronized void markWorkspaceStopUnconfirmed() { mWorkspaceStopUnconfirmed = true; }
    public synchronized void markWorkspaceStopConfirmed() { mWorkspaceStopUnconfirmed = false; }
    public synchronized boolean isWorkspaceStopUnconfirmed() { return mWorkspaceStopUnconfirmed; }
    public synchronized void markWorkspaceStartCancelled() { mWorkspaceStartCancelled = true; }
    public synchronized boolean isWorkspaceStartCancelled() { return mWorkspaceStartCancelled; }
    /** Opt-in transcript viewport anchoring; false preserves existing terminal behavior. */
    private boolean preserveTranscriptScroll;
    public void setPreserveTranscriptScroll(boolean enabled){preserveTranscriptScroll=enabled;}
    public boolean preservesTranscriptScroll(){return preserveTranscriptScroll;}

    private boolean stableResize;
    /** Opt-in layout resize coalescing; no output is captured by this flag. */
    public void setStableResizeEnabled(boolean enabled) { stableResize = enabled; }
    public boolean usesStableResize() { return stableResize; }
    /** Flush on the main thread before taking a viewport anchor for a real resize. */
    public void flushFrameBeforeResize() { flushSynchronizedFrame(); }

    private SynchronizedFrameBuffer synchronizedFrames;
    private final Runnable frameTimeout = () -> {
        if (synchronizedFrames != null) {
            synchronizedFrames.expire(android.os.SystemClock.uptimeMillis(), this::appendVisibleOutput);
            scheduleFrameTimeout();
        }
    };
    /** Gemini/OpenCode opt-in. Flush on disable, resize, reset or exit; never withhold indefinitely. */
    public void setSynchronizedFramesEnabled(boolean enabled) {
        if (enabled == (synchronizedFrames != null)) return;
        flushSynchronizedFrame();
        synchronizedFrames = enabled ? new SynchronizedFrameBuffer() : null;
    }
    private void appendVisibleOutput(byte[] bytes) {
        if (mEmulator != null) { mEmulator.append(bytes, bytes.length); notifyScreenUpdate(); }
    }
    private void flushSynchronizedFrame() {
        mMainThreadHandler.removeCallbacks(frameTimeout);
        if (synchronizedFrames != null) synchronizedFrames.flush(this::appendVisibleOutput);
    }
    private void scheduleFrameTimeout() {
        mMainThreadHandler.removeCallbacks(frameTimeout);
        if (synchronizedFrames != null && synchronizedFrames.deadline() >= 0)
            mMainThreadHandler.postAtTime(frameTimeout, synchronizedFrames.deadline());
    }

    TerminalEmulator mEmulator;

    /**
     * A queue written to from a separate thread when the process outputs, and read by main thread to process by
     * terminal emulator.
     */
    final ByteQueue mProcessToTerminalIOQueue = new ByteQueue(4096);
    /**
     * A queue written to from the main thread due to user interaction, and read by another thread which forwards by
     * writing to the {@link #mTerminalFileDescriptor}.
     */
    final ByteQueue mTerminalToProcessIOQueue = new ByteQueue(4096);
    /** Buffer to write translate code points into utf8 before writing to mTerminalToProcessIOQueue */
    private final byte[] mUtf8InputBuffer = new byte[5];

    /** Callback which gets notified when a session finishes or changes title. */
    TerminalSessionClient mClient;

    /** The pid of the shell process. 0 if not started and -1 if finished running. */
    int mShellPid;

    /** Linux start time captured when the child is launched; -1 means unavailable. */
    private long mShellStartTime = -1;

    /** Once the waiter returns, the saved PID must not be used to signal a process. */
    private boolean mWaiterReturned;
    private boolean mExitObserved;

    /** The exit status of the shell process. Only valid if ${@link #mShellPid} is -1. */
    int mShellExitStatus;

    /**
     * The file descriptor referencing the master half of a pseudo-terminal pair, resulting from calling
     * {@link JNI#createSubprocess(String, String, String[], String[], long[], int, int, int, int)}.
     */
    private int mTerminalFileDescriptor;

    /** Set by the application for user identification of session, not by terminal. */
    public String mSessionName;

    final Handler mMainThreadHandler = new MainThreadHandler();

    private final String mShellPath;
    private final String mCwd;
    private final String[] mArgs;
    private final String[] mEnv;
    private final Integer mTranscriptRows;


    private static final String LOG_TAG = "TerminalSession";

    public TerminalSession(String shellPath, String cwd, String[] args, String[] env, Integer transcriptRows, TerminalSessionClient client) {
        this.mShellPath = shellPath;
        this.mCwd = cwd;
        this.mArgs = args;
        this.mEnv = env;
        this.mTranscriptRows = transcriptRows;
        this.mClient = client;
    }

    /**
     * @param client The {@link TerminalSessionClient} interface implementation to allow
     *               for communication between {@link TerminalSession} and its client.
     */
    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;

        if (mEmulator != null)
            mEmulator.updateTerminalSessionClient(client);
    }

    /** Inform the attached pty of the new size and reflow or initialize the emulator. */
    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mEmulator == null) {
            initializeEmulator(columns, rows, cellWidthPixels, cellHeightPixels);
        } else {
            flushSynchronizedFrame();
            JNI.setPtyWindowSize(mTerminalFileDescriptor, rows, columns, cellWidthPixels, cellHeightPixels);
            mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
        }
    }

    /** The terminal title as set through escape sequences or null if none set. */
    public String getTitle() {
        return (mEmulator == null) ? null : mEmulator.getTitle();
    }

    /**
     * Set the terminal emulator's window size and start terminal emulation.
     *
     * @param columns The number of columns in the terminal window.
     * @param rows    The number of rows in the terminal window.
     */
    public synchronized void initializeEmulator(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mShellPid != 0) return;
        mEmulator = new TerminalEmulator(this, columns, rows, cellWidthPixels, cellHeightPixels, mTranscriptRows, mClient);

        long[] processId = new long[2];
        mTerminalFileDescriptor = JNI.createSubprocess(mShellPath, mCwd, mArgs, mEnv, processId, rows, columns, cellWidthPixels, cellHeightPixels);
        mShellPid = (int) processId[0];
        long parentStart = readProcessStartTime(mShellPid);
        mShellStartTime = processId[1] > 0 ? processId[1] : parentStart;
        if (processId[1] > 0 && parentStart > 0 && processId[1] != parentStart) mShellStartTime = -1;

        final FileDescriptor terminalFileDescriptorWrapped = wrapFileDescriptor(mTerminalFileDescriptor, mClient);

        new Thread("TermSessionInputReader[pid=" + mShellPid + "]") {
            @Override
            public void run() {
                try (InputStream termIn = new FileInputStream(terminalFileDescriptorWrapped)) {
                    final byte[] buffer = new byte[4096];
                    while (true) {
                        int read = termIn.read(buffer);
                        if (read == -1) return;
                        if (!mProcessToTerminalIOQueue.write(buffer, 0, read)) return;
                        mMainThreadHandler.sendEmptyMessage(MSG_NEW_INPUT);
                    }
                } catch (Exception e) {
                    // Ignore, just shutting down.
                }
            }
        }.start();

        new Thread("TermSessionOutputWriter[pid=" + mShellPid + "]") {
            @Override
            public void run() {
                final byte[] buffer = new byte[4096];
                try (FileOutputStream termOut = new FileOutputStream(terminalFileDescriptorWrapped)) {
                    while (true) {
                        int bytesToWrite = mTerminalToProcessIOQueue.read(buffer, true);
                        if (bytesToWrite == -1) return;
                        termOut.write(buffer, 0, bytesToWrite);
                    }
                } catch (IOException e) {
                    // Ignore.
                }
            }
        }.start();

        new Thread("TermSessionWaiter[pid=" + mShellPid + "]") {
            @Override
            public void run() {
                onWaitResult(JNI.waitFor(mShellPid));
            }
        }.start();

    }

    private synchronized void onWaitResult(int result) {
        mWaiterReturned = true;
        mExitObserved = result != JNI.WAIT_FAILED;
        if (!mExitObserved) mTerminalToProcessIOQueue.stopAcceptingWrites();
        if (result != JNI.WAIT_FAILED && !JNI.reap(mShellPid)) {
            mMainThreadHandler.sendEmptyMessage(MSG_PROCESS_REAP_FAILED);
        }
        int message = result == JNI.WAIT_FAILED ? MSG_PROCESS_WAIT_FAILED : MSG_PROCESS_EXITED;
        mMainThreadHandler.sendMessage(mMainThreadHandler.obtainMessage(message, result));
    }

    /** Write data to the shell process. */
    @Override
    public void write(byte[] data, int offset, int count) {
        if (getPid() > 0) mTerminalToProcessIOQueue.write(data, offset, count);
    }

    /** Write the Unicode code point to the terminal encoded in UTF-8. */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            // 1114111 (= 2**16 + 1024**2 - 1) is the highest code point, [0xD800,0xDFFF] is the surrogate range.
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }

        int bufferPosition = 0;
        if (prependEscape) mUtf8InputBuffer[bufferPosition++] = 27;

        if (codePoint <= /* 7 bits */0b1111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) codePoint;
        } else if (codePoint <= /* 11 bits */0b11111111111) {
            /* 110xxxxx leading byte with leading 5 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11000000 | (codePoint >> 6));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= /* 16 bits */0b1111111111111111) {
            /* 1110xxxx leading byte with leading 4 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11100000 | (codePoint >> 12));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else { /* We have checked codePoint <= 1114111 above, so we have max 21 bits = 0b111111111111111111111 */
            /* 11110xxx leading byte with leading 3 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11110000 | (codePoint >> 18));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, bufferPosition);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    /** Notify the {@link #mClient} that the screen has changed. */
    protected void notifyScreenUpdate() {
        mClient.onTextChanged(this);
    }

    /** Reset state for terminal emulator state. */
    public void reset() {
        flushSynchronizedFrame();
        mEmulator.reset();
        notifyScreenUpdate();
    }

    /** Finish this terminal session by sending SIGKILL to the shell. */
    public void finishIfRunning() {
        requestFinish();
    }

    /** Cancel a terminal whose PTY has not been started. No process exists to signal. */
    public synchronized boolean cancelBeforeStart() {
        if (mShellPid != 0) return false;
        mShellPid = -1;
        mShellExitStatus = 130;
        return true;
    }

    public enum FinishResult { SUBMITTED, EXIT_PENDING, REFUSED }
    public enum ProcessCheck { RUNNING, EXIT_PENDING, REFUSED }

    /** Check the session's original PTY child without reaping it. */
    public synchronized ProcessCheck checkFinishOwner() {
        if (mShellPid <= 0) return ProcessCheck.REFUSED;
        if (mWaiterReturned) return mExitObserved ? ProcessCheck.EXIT_PENDING : ProcessCheck.REFUSED;
        int state = JNI.childState(mShellPid);
        if (state == JNI.CHILD_EXITED) return ProcessCheck.EXIT_PENDING;
        if (state != JNI.CHILD_RUNNING || mShellStartTime <= 0) return ProcessCheck.REFUSED;
        long currentStart = readProcessStartTime(mShellPid);
        // A known contradictory identity must never be overridden by PTY state.
        if (mShellStartTime >= 0 && currentStart >= 0 && currentStart != mShellStartTime)
            return ProcessCheck.REFUSED;
        boolean birthMatches = mShellStartTime >= 0 && currentStart == mShellStartTime;
        if (!birthMatches && JNI.ptySessionId(mTerminalFileDescriptor) != mShellPid)
            return exitedOrRefused();
        long after = readProcessStartTime(mShellPid);
        if (mShellStartTime >= 0 && after >= 0 && after != mShellStartTime)
            return ProcessCheck.REFUSED;
        if (!birthMatches || after < 0) {
            if (JNI.ptySessionId(mTerminalFileDescriptor) != mShellPid) return exitedOrRefused();
        }
        return ProcessCheck.RUNNING;
    }

    private ProcessCheck exitedOrRefused() {
        return JNI.childState(mShellPid) == JNI.CHILD_EXITED ? ProcessCheck.EXIT_PENDING : ProcessCheck.REFUSED;
    }

    /** Report whether a signal was submitted, an exit is pending, or signaling was refused. */
    public synchronized FinishResult requestFinish() {
        ProcessCheck check = checkFinishOwner();
        if (check == ProcessCheck.REFUSED) return FinishResult.REFUSED;
        if (check == ProcessCheck.EXIT_PENDING) return FinishResult.EXIT_PENDING;
        try {
            Os.kill(mShellPid, OsConstants.SIGKILL);
            return FinishResult.SUBMITTED;
        } catch (ErrnoException e) {
            if (checkFinishOwner() == ProcessCheck.EXIT_PENDING) return FinishResult.EXIT_PENDING;
            Logger.logWarn(mClient, LOG_TAG, "Failed sending SIGKILL: " + e.getMessage());
            return FinishResult.REFUSED;
        }
    }

    /** Read field 22 after the parenthesized comm field, which may contain spaces or parentheses. */
    private static long readProcessStartTime(int pid) {
        if (pid <= 0) return -1;
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/" + pid + "/stat"))) {
            return parseProcessStartTime(reader.readLine());
        } catch (IOException | SecurityException e) {
            return -1;
        }
    }

    private static long parseProcessStartTime(String stat) {
        if (stat == null) return -1;
        int end = stat.lastIndexOf(')');
        if (end < 0 || end + 1 >= stat.length()) return -1;
        String[] fields = stat.substring(end + 1).trim().split("\\s+");
        if (fields.length <= 19) return -1;
        try {
            long startTime = Long.parseLong(fields[19]);
            return startTime > 0 ? startTime : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Cleanup resources when the process exits. */
    void cleanupResources(int exitStatus) {
        synchronized (this) {
            mShellPid = -1;
            mShellExitStatus = exitStatus;
        }

        // Stop the reader and writer threads, and close the I/O streams
        mTerminalToProcessIOQueue.close();
        mProcessToTerminalIOQueue.close();
        JNI.close(mTerminalFileDescriptor);
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    public synchronized boolean isRunning() {
        return mShellPid != -1;
    }

    /** Only valid if not {@link #isRunning()}. */
    public synchronized int getExitStatus() {
        return mShellExitStatus;
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }

    public synchronized boolean isProcessStatusUnknown() {
        return mWaiterReturned && !mExitObserved;
    }

    public synchronized int getPid() {
        return mWaiterReturned && mShellPid > 0 ? 0 : mShellPid;
    }

    /** Returns the shell's working directory or null if it was unavailable. */
    public String getCwd() {
        final int pid = getPid();
        if (pid < 1) {
            return null;
        }
        try {
            final String cwdSymlink = String.format("/proc/%s/cwd/", pid);
            String outputPath = new File(cwdSymlink).getCanonicalPath();
            String outputPathWithTrailingSlash = outputPath;
            if (!outputPath.endsWith("/")) {
                outputPathWithTrailingSlash += '/';
            }
            if (!cwdSymlink.equals(outputPathWithTrailingSlash)) {
                return outputPath;
            }
        } catch (IOException | SecurityException e) {
            Logger.logStackTraceWithMessage(mClient, LOG_TAG, "Error getting current directory", e);
        }
        return null;
    }

    private static FileDescriptor wrapFileDescriptor(int fileDescriptor, TerminalSessionClient client) {
        FileDescriptor result = new FileDescriptor();
        try {
            Field descriptorField;
            try {
                descriptorField = FileDescriptor.class.getDeclaredField("descriptor");
            } catch (NoSuchFieldException e) {
                // For desktop java:
                descriptorField = FileDescriptor.class.getDeclaredField("fd");
            }
            descriptorField.setAccessible(true);
            descriptorField.set(result, fileDescriptor);
        } catch (NoSuchFieldException | IllegalAccessException | IllegalArgumentException e) {
            Logger.logStackTraceWithMessage(client, LOG_TAG, "Error accessing FileDescriptor#descriptor private field", e);
            System.exit(1);
        }
        return result;
    }

    @SuppressLint("HandlerLeak")
    class MainThreadHandler extends Handler {

        final byte[] mReceiveBuffer = new byte[4 * 1024];

        @Override
        public void handleMessage(Message msg) {
            if (msg.what == MSG_PROCESS_WAIT_FAILED) {
                Logger.logWarn(mClient, LOG_TAG, "Unable to determine terminal process exit; session status is unknown and the saved PID will not be signaled");
                mClient.onSessionWaitFailed(TerminalSession.this);
                return;
            }
            if (msg.what == MSG_PROCESS_REAP_FAILED) {
                Logger.logWarn(mClient, LOG_TAG, "Unable to reap terminal process after its exit was observed");
                return;
            }
            int bytesRead = mProcessToTerminalIOQueue.read(mReceiveBuffer, false);
            if (bytesRead > 0) {
                if (synchronizedFrames == null) {
                    mEmulator.append(mReceiveBuffer, bytesRead);
                    notifyScreenUpdate();
                } else {
                    synchronizedFrames.append(mReceiveBuffer, bytesRead, android.os.SystemClock.uptimeMillis(), TerminalSession.this::appendVisibleOutput);
                    scheduleFrameTimeout();
                }
            }

            if (msg.what == MSG_PROCESS_EXITED) {
                int exitCode = (Integer) msg.obj;
                flushSynchronizedFrame();
                cleanupResources(exitCode);

                String exitDescription = "\r\n[Process completed";
                if (exitCode > 0) {
                    // Non-zero process exit.
                    exitDescription += " (code " + exitCode + ")";
                } else if (exitCode < 0) {
                    // Negated signal.
                    exitDescription += " (signal " + (-exitCode) + ")";
                }
                exitDescription += " - press Enter]";

                byte[] bytesToWrite = exitDescription.getBytes(StandardCharsets.UTF_8);
                mEmulator.append(bytesToWrite, bytesToWrite.length);
                notifyScreenUpdate();

                mClient.onSessionFinished(TerminalSession.this);
            }
        }

    }

}

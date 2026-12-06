package com.termux.terminal;

/**
 * Native methods for creating and managing pseudoterminal subprocesses. C code is in jni/termux.c.
 */
final class JNI {

    /** No exit status is available; must match INT_MIN in termux.c. */
    static final int WAIT_FAILED = Integer.MIN_VALUE;

    static {
        System.loadLibrary("termux");
    }

    /**
     * Create a subprocess. Differs from {@link ProcessBuilder} in that a pseudoterminal is used to communicate with the
     * subprocess.
     * <p/>
     * Callers are responsible for calling {@link #close(int)} on the returned file descriptor.
     *
     * @param cmd       The command to execute
     * @param cwd       The current working directory for the executed command
     * @param args      An array of arguments to the command
     * @param envVars   An array of strings of the form "VAR=value" to be added to the environment of the process
     * @param processId Receives the child PID and its launch start time in clock ticks, or -1 if unavailable.
     * @return the file descriptor resulting from opening /dev/ptmx master device. The sub process will have opened the
     * slave device counterpart (/dev/pts/$N) and have it as stdint, stdout and stderr.
     */
    public static native int createSubprocess(String cmd, String cwd, String[] args, String[] envVars, long[] processId, int rows, int columns, int cellWidth, int cellHeight);

    /** Set the window size for a given pty, which allows connected programs to learn how large their screen is. */
    public static native void setPtyWindowSize(int fd, int rows, int cols, int cellWidth, int cellHeight);

    /**
     * Wait for terminal child exit without reaping it. The caller must prevent
     * further signals and call {@link #reap(int)} after a successful result.
     *
     * @return the exit status, the negated terminating signal, or {@link #WAIT_FAILED} if the wait failed.
     */
    public static native int waitFor(int processId);

    static final int CHILD_UNKNOWN = 0;
    static final int CHILD_RUNNING = 1;
    static final int CHILD_EXITED = 2;

    /** Controlling session leader of this PTY, or -1 if unavailable. */
    public static native int ptySessionId(int fd);

    /** Non-reaping child status: unknown, running, or terminal exit observed. */
    public static native int childState(int processId);

    /** Reap a child whose exit has already been observed. */
    public static native boolean reap(int processId);

    /** Close a file descriptor through the close(2) system call. */
    public static native void close(int fileDescriptor);

}

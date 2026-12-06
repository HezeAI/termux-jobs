package com.termux.app.workspace;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** Wait only for this run's helper to report its listener has closed. */
final class AgentStopEvidence {
    static boolean await(File socket){
        File receipt=new File(socket.getAbsolutePath()+".helper-exited");
        long deadline=android.os.SystemClock.elapsedRealtime()+12000;
        try{
            do {if(valid(receipt))return true;Thread.sleep(50);}while(android.os.SystemClock.elapsedRealtime()<deadline);
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        return false;
    }
    static boolean confirmed(File socket){return valid(new File(socket.getAbsolutePath()+".helper-exited"))||cancelled(new File(socket.getAbsolutePath()+".helper-start"));}
    static boolean cancelNeverStarted(File socket){return CodexRunEvidence.cancelProviderNeverStarted(socket);}
    private static boolean valid(File receipt){try(FileInputStream in=new FileInputStream(receipt)){return in.read()=='x'&&in.read()==-1;}catch(IOException unavailable){return false;}}
    private static boolean cancelled(File receipt){try(FileInputStream in=new FileInputStream(receipt)){return in.read()=='C'&&in.read()==-1;}catch(IOException unavailable){return false;}}
    private AgentStopEvidence(){}
}

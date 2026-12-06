package com.termux.app.workspace;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Read-only evidence about the exact direct child recorded by a v4 launcher. */
final class CodexRunEvidence {
    interface StartGate { boolean claim(File file) throws Exception; }
    private static final StartGate SYSTEM_GATE=file->{
        java.io.FileDescriptor fd=null;
        try{
            fd=Os.open(file.getAbsolutePath(),OsConstants.O_WRONLY|OsConstants.O_CREAT|OsConstants.O_EXCL|OsConstants.O_CLOEXEC,0600);
            return Os.write(fd,new byte[]{'C'},0,1)==1;
        }finally{if(fd!=null)Os.close(fd);}
    };
    static boolean cancelNeverStarted(File socket){return cancelNeverStarted(socket,SYSTEM_GATE);}
    static boolean cancelChatNeverStarted(File socket){try{return SYSTEM_GATE.claim(new File(socket.getAbsolutePath()+".v4-chat-start"));}catch(Exception unavailable){return false;}}
    static boolean cancelProviderNeverStarted(File socket){try{return SYSTEM_GATE.claim(new File(socket.getAbsolutePath()+".helper-start"));}catch(Exception unavailable){return false;}}
    static boolean cancelNeverStarted(File socket,StartGate gate){
        try{return gate.claim(new File(socket.getAbsolutePath()+".v4-start"));}catch(Exception unavailable){return false;}
    }
    interface Proc { String namespace() throws Exception; String stat(int pid) throws Exception; boolean absent(int pid) throws Exception; boolean noSuchProcess(int pid) throws Exception; }
    private static final Proc SYSTEM=new Proc(){
        public String namespace() throws Exception{return Os.readlink("/proc/self/ns/pid");}
        public String stat(int pid) throws Exception{try(BufferedReader r=new BufferedReader(new FileReader("/proc/"+pid+"/stat"))){return r.readLine();}}
        public boolean absent(int pid) throws Exception{try{Os.stat("/proc/"+pid);return false;}catch(ErrnoException e){if(e.errno==OsConstants.ENOENT)return true;throw e;}}
        // Signal 0 checks existence only; it cannot deliver a termination signal.
        public boolean noSuchProcess(int pid) throws Exception{try{Os.kill(pid,0);return false;}catch(ErrnoException e){if(e.errno==OsConstants.ESRCH)return true;throw e;}}
    };
    static boolean departed(File socket){return departed(socket,SYSTEM);}
    static boolean departed(File socket,Proc proc){
        File receipt=new File(socket.getAbsolutePath()+".v4-child.json");
        try(FileInputStream in=new FileInputStream(receipt)){
            byte[] data=new byte[513];int count=0,n;
            while(count<data.length&&(n=in.read(data,count,data.length-count))>0)count+=n;
            if(count==0||count>512)return false;
            JSONObject o=new JSONObject(new String(data,0,count,StandardCharsets.UTF_8));
            if(o.length()!=4||o.optInt("schema")!=1||!(o.opt("pid") instanceof Integer)||!(o.opt("start") instanceof String)||!(o.opt("pidNamespace") instanceof String))return false;
            int pid=o.getInt("pid");String start=o.getString("start"),namespace=o.getString("pidNamespace");
            if(pid<=0||!start.matches("[1-9][0-9]{0,19}")||!namespace.matches("pid:\\[[0-9]+\\]")||!namespace.equals(proc.namespace()))return false;
            try{
                String stat=proc.stat(pid);if(stat==null)return false;
                int end=stat.lastIndexOf(')');if(end<0||end+1>=stat.length())return false;
                String[] fields=stat.substring(end+1).trim().split("\\s+");
                return fields.length>19&&fields[19].matches("[1-9][0-9]{0,19}")&&!fields[19].equals(start);
            }catch(FileNotFoundException missing){return proc.absent(pid)&&proc.noSuchProcess(pid);}
        }catch(Exception unavailable){return false;}
    }
    private CodexRunEvidence(){}
}

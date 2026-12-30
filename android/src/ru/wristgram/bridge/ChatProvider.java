package ru.wristgram.bridge;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.util.*;
import org.json.*;
/** Only exteraGram can poll this queue. A job is taken at most once and expires in RAM. */
public final class ChatProvider extends ContentProvider {
 static final class Peer{
  final String id,title;
  final String preview,face;final int top,unread,read;final boolean typing;final boolean incoming;
  Peer(String i,String t,JSONObject o){id=i;title=t;read=Math.max(0,o.optInt("read",0));typing=o.optBoolean("typing");face=o.optString("face","");preview=o.optString("preview","");top=o.optInt("top",0);unread=o.optInt("unread",0);incoming=o.optBoolean("incoming",false);}
 }
 static final class Job {
  final String token=UUID.randomUUID().toString(), peer, op, text;
  long until=SystemClock.elapsedRealtime()+16000; byte[] audio;
  ParcelFileDescriptor file;
  void close(){if(file!=null)try{file.close();}catch(Exception ignored){}finally{file=null;}}
  int reply;boolean taken=false,done=false,ok=false; String[] messages=new String[0];
  Job(String p,String o,String t){peer=p;op=o;text=t;}
 }
 private static volatile List<Peer> peers=Collections.emptyList();
 private static volatile long last=0;
 private static String client="";
 static volatile String pluginBuild="";
 static String pluginLabel(){
  String b=pluginBuild;
  return b.isEmpty()?Lang.t("Плагин на связи","Plugin online"):Lang.t("Плагин на связи · сборка ","Plugin online · build ")+b;
 }
 static String selectionHint(Context c){
  if(!c.getSharedPreferences("bridge",0).getBoolean("plugin",true))return "enable";
  if(!BridgeService.running)return "start";
  if(BridgeService.changingApp())return "busy";
  if(!BridgeService.ready)return "ble";
  if(BridgeService.linked())return "linked";
  return BridgeService.needsPin(c)?"pin":"open";
 }
 private static Job active;
 static volatile boolean locked=false;
 static boolean online(){return last!=0&&SystemClock.elapsedRealtime()-last<9000;}
 static List<Peer> peers(){return online()&&!locked?peers:Collections.emptyList();}
 static synchronized void clear(){cancel();last=0;client="";pluginBuild="";peers=Collections.emptyList();locked=false;}
 static synchronized boolean selected(String id){for(Peer p:peers())if(p.id.equals(id))return true;return false;}
 static synchronized Job post(String id,String op,String text){
  return post(id,op,text,0);
 }
 static synchronized Job post(String id,String op,String text,int reply){
  if(!selected(id)||(active!=null&&!active.done&&active.until>SystemClock.elapsedRealtime()))return null;
  cancel();active=new Job(id,op,text);active.reply=reply;return active;
 }
 static synchronized Job audio(String peer,byte[] note){
  Job j=post(peer,"recording","");if(j!=null){j.audio=note;j.until+=39000;}return j;
 }
 static synchronized Job collect(Job job){
  if(job==null)return null;
  if(active!=job||!selected(job.peer)||SystemClock.elapsedRealtime()>=job.until){job.close();job.ok=false;job.done=true;}
  if(!job.done)return null;
  if(active==job)active=null;
  return job;
 }
 static synchronized void cancel(){if(active!=null)active.close();active=null;}
 @Override public Bundle call(String method,String arg,Bundle data){
  String pkg=getCallingPackage();
  if(!TelegramNotifications.allowed(pkg))throw new SecurityException("exteraGram only");
  Bundle reply=new Bundle();
  // A selection may be made with the service stopped. Never expose the PIN here.
  if("selection".equals(method)){
   reply.putString("step",selectionHint(getContext()));return reply;
  }
  synchronized(ChatProvider.class){
   if(!BridgeService.running||!BridgeService.plugin||data==null)return reply;
   if("status".equals(method)){reply.putBoolean("active",true);return reply;}
   if(!client.isEmpty()&&!client.equals(pkg)&&online())return reply;
   if(!client.equals(pkg)){clear();client=pkg;}
   try{
    if("poll".equals(method)){
     List<Peer> next=new ArrayList<>(); JSONArray arr=new JSONArray(data.getString("peers","[]"));
     for(int i=0;i<Math.min(arr.length(),6);i++){
      JSONObject o=arr.getJSONObject(i);String id=o.getString("id"),name=o.getString("title");
      if(id.matches("[0-9]{1,3}:[0-9]{1,20}:-?[0-9]{1,20}")&&name.length()<=100)next.add(new Peer(id,name,o));
     }
     String build=data.getString("pluginBuild","");
     pluginBuild=build!=null&&build.matches("[1-9][0-9]{0,5}")?build:"";
     locked=data.getBoolean("locked",true);peers=locked?Collections.emptyList():next;last=SystemClock.elapsedRealtime();
     reply.putBoolean("active",true);
     boolean eco=Usage.eco(getContext());
     reply.putString("interval",String.valueOf(Power.plugin(Power.idle(last,BridgeService.activity),eco,locked)));
     if(active!=null&&!active.taken&&!active.done&&active.until>last&&selected(active.peer)){
      active.taken=true;if(active.audio!=null&&"26".equals(pluginBuild))reply.putByteArray("audio",active.audio);
      reply.putString("reply",String.valueOf(active.reply));reply.putString("op",active.op);reply.putString("peer",active.peer);
      reply.putString("text",active.text);reply.putString("token",active.token);
     }
    }else if("result".equals(method)&&active!=null&&active.taken&&!active.done&&active.token.equals(arg)&&active.until>SystemClock.elapsedRealtime()&&selected(active.peer)){
     if(active.op.equals("voice")||active.op.equals("photo")){
      try(ParcelFileDescriptor fd=data.getParcelable("attachment")){
       if(fd!=null&&data.getBoolean("ok",false)&&fd.getStatSize()>0&&fd.getStatSize()<=16*1024*1024){
        active.file=fd.dup();active.ok=true;
       }
      }catch(Exception ignored){active.close();active.ok=false;}
      active.done=true;return reply;
     }
     JSONArray a=new JSONArray(data.getString("messages","[]"));
     String[] lines=new String[Math.min(a.length(),12)];
     for(int i=0;i<lines.length;i++)lines[i]=a.getString(i);
     active.messages=lines;active.ok=data.getBoolean("ok",false);active.done=true;
    }
   }catch(JSONException|RuntimeException ignored){}
  }
  if("poll".equals(method))GramWidget.refresh(getContext());
  return reply;
 }
 public boolean onCreate(){return true;}
 public Cursor query(Uri u,String[] p,String w,String[] a,String s){return null;}
 public String getType(Uri u){return null;}
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String w,String[] a){throw new UnsupportedOperationException();}
 public int delete(Uri u,String w,String[] a){throw new UnsupportedOperationException();}
}

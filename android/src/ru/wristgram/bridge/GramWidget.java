package ru.wristgram.bridge;
import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.widget.RemoteViews;
public final class GramWidget extends AppWidgetProvider{
 private static String last="";
 private static long check;
 private static int id(Context c,String type,String name){return c.getResources().getIdentifier("gram_"+name,type,c.getPackageName());}
 private static PendingIntent target(Context c,int page){
  Intent i=new Intent(c,MainActivity.class).putExtra("screen",page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  return PendingIntent.getActivity(c,110+page,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 static RemoteViews layout(Context c,String ble,String chats,String mic){
  RemoteViews v=new RemoteViews(c.getPackageName(),id(c,"layout","widget"));
  v.setTextViewText(id(c,"id","ble"),ble);v.setTextViewText(id(c,"id","chats"),chats);v.setTextViewText(id(c,"id","mic"),mic);
  v.setOnClickPendingIntent(id(c,"id","root"),target(c,0));v.setOnClickPendingIntent(id(c,"id","chats"),target(c,2));v.setOnClickPendingIntent(id(c,"id","mic"),target(c,1));
  return v;
 }
 static synchronized void refresh(Context c){
  if(c==null)return;Lang.init(c);
  long now=SystemClock.elapsedRealtime();
  if(check>now&&BridgeService.running&&last.length()>0)return;check=now+800;
  try{
   String ble=BridgeService.linked()?Lang.t("На связи","Connected"):BridgeService.ready?Lang.t("BLE готов","BLE ready"):BridgeService.running?Lang.t("Поиск","Scan"):Lang.t("Выкл.","Off");
   SharedPreferences prefs=c.getSharedPreferences("bridge",0);
   String mic=prefs.getBoolean("voice",false)&&c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0?Lang.t("Диктовка включена","Dictation on"):Lang.t("Диктовка выключена","Dictation off");
   String chats=Lang.t("Открыть чаты","Open chats");
   if(BridgeService.running&&BridgeService.plugin&&ChatProvider.online()){
    if(ChatProvider.locked)chats=Lang.t("Чаты скрыты","Hidden");
    else {long n=0;for(ChatProvider.Peer peer:ChatProvider.peers())n+=Math.max(0,peer.unread);chats=Lang.t("Непрочитано  ","Unread  ")+n;}
   }
   String stamp=ble+mic+chats;if(stamp.equals(last))return;
   ComponentName name=new ComponentName(c,GramWidget.class);
   AppWidgetManager manager=AppWidgetManager.getInstance(c);
   if(manager!=null&&manager.getAppWidgetIds(name).length>0)manager.updateAppWidget(name,layout(c,ble,chats,mic));
   last=stamp;
  }catch(RuntimeException ignored){}
 }
 @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids){last="";refresh(c);}
}

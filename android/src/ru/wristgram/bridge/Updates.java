package ru.wristgram.bridge;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

final class Updates {
 static final String CHANNEL="cmfgram_releases",PREF="releases";
 static final int JOB=4101,NOTICE=4102;
 static final long PERIOD=6*60*60*1000L;
 static final int MAX=1024*1024;
 static final String AUTO="auto",BETA="beta",NOTIFY="notify",WATCH="watch";
 static final ExecutorService WORK=Executors.newSingleThreadExecutor();
 private static volatile boolean checking;
 static boolean checking(){return checking;}
 static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
 static String installed(Context c){
  try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}
  catch(PackageManager.NameNotFoundException e){return "";}
 }
 static String buildLabel(Context c){
  try{return Lang.t("Сборка ","Build ")+c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();}
  catch(PackageManager.NameNotFoundException e){return "";}
 }
 static ReleaseInfo current(Context c){
  SharedPreferences p=prefs(c);
  return ReleaseInfo.choose(ReleaseInfo.parse(p.getString("stable",""),p.getString("stable.notes",""),false),
    ReleaseInfo.parse(p.getString("preview",""),p.getString("preview.notes",""),true),
    p.getBoolean(BETA,false),installed(c));
 }
 static void schedule(Context c){
  JobScheduler jobs=c.getSystemService(JobScheduler.class);
  SharedPreferences p=prefs(c);
  try{
   if(!p.getBoolean(AUTO,true)){
    jobs.cancel(JOB);p.edit().remove("jobError").apply();return;
   }
   if(jobs.getPendingJob(JOB)==null){
    int rc=jobs.schedule(new JobInfo.Builder(JOB,new ComponentName(c,ReleaseJob.class))
       .setPeriodic(PERIOD).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    p.edit().putBoolean("jobError",rc!=JobScheduler.RESULT_SUCCESS).apply();
   }
  }catch(RuntimeException unavailable){p.edit().putBoolean("jobError",true).apply();}
 }
 static void start(Context c){
  schedule(c);notifyOnce(c);
  SharedPreferences p=prefs(c);
  long age=System.currentTimeMillis()-p.getLong("attempt",0);
  if(p.getBoolean(AUTO,true)&&(age<0||age>=PERIOD))check(c,false,null);
 }
 static synchronized void check(Context c,boolean manual,Runnable finished){
  Handler main=new Handler(Looper.getMainLooper());
  long age=System.currentTimeMillis()-prefs(c).getLong("attempt",0);
  if(checking||(!manual&&!prefs(c).getBoolean(AUTO,true))||
     (age>=0&&age<(manual?30000L:PERIOD-60000L))){
   if(manual&&!checking)android.widget.Toast.makeText(c,Lang.t("Только что проверили. Повтори через ","Recently checked. Retry in ")+((30000L-age+999)/1000)+Lang.t(" с"," s"),android.widget.Toast.LENGTH_SHORT).show();
   if(finished!=null)main.post(finished);return;
  }
  checking=true;Context app=c.getApplicationContext();
  WORK.execute(()->{
   try{fetch(app,manual);}
   finally{
    checking=false;
    if(finished!=null)main.post(finished);
   }
  });
 }
 static void store(SharedPreferences p,ReleaseInfo[] items,String etag,long now){
  SharedPreferences.Editor edit=p.edit().putLong("checked",now).remove("failure").remove("webTag").remove("webTime").remove("webVerified").remove("apiAfter").putString("etag",etag);
  for(int i=0;i<2;i++){
   String k=i==0?"stable":"preview";
   ReleaseInfo r=items[i];
   if(r==null)edit.remove(k).remove(k+".notes");
   else edit.putString(k,r.tag).putString(k+".notes",r.notes);
  }
  edit.apply();
 }
 interface Transport {HttpsURLConnection open(String url)throws IOException;}
 static HttpsURLConnection connect(Transport client,String url,String accept)throws IOException{
  HttpsURLConnection h=client.open(url);
  h.setConnectTimeout(6000);h.setReadTimeout(7000);h.setInstanceFollowRedirects(false);
  h.setUseCaches(false);h.setRequestProperty("Accept",accept);
  h.setRequestProperty("User-Agent","CmfGram-Android/4.0.0");
  return h;
 }
 static String body(HttpsURLConnection h)throws IOException{
  if(h.getContentLengthLong()>MAX)throw new IOException();
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  try(InputStream in=h.getInputStream()){
    byte[] buf=new byte[8192];int n;
    while((n=in.read(buf))!=-1){
     if(out.size()+n>MAX)throw new IOException();
     out.write(buf,0,n);
    }
  }
  return new String(out.toByteArray(),StandardCharsets.UTF_8);
 }
 static int response(SharedPreferences p,HttpsURLConnection h,long now,String key)throws IOException{
  int status=h.getResponseCode();
  if(status==403||status==429||status==503){
   long next=ReleaseInfo.retryAt(now,h.getHeaderField("Retry-After"),h.getHeaderField("X-RateLimit-Remaining"),h.getHeaderField("X-RateLimit-Reset"));
   p.edit().putLong(key,next).apply();
  }
  return status;
 }
 // Only follow the owner/repository tag grammar, never connect to a supplied URL.
 static void refresh(SharedPreferences p,Transport client,boolean manual,long now){
  if(!manual&&!p.getBoolean(AUTO,true))return;
  p.edit().putLong("attempt",now).apply();
  HttpsURLConnection h=null;
  if(p.getLong("apiAfter",0)<=now)try{
   h=connect(client,ReleaseInfo.FEED,"application/vnd.github+json");
   String etag=p.getString("etag","");
   if(!etag.isEmpty()&&!p.contains("webTag"))h.setRequestProperty("If-None-Match",etag);
   int status=response(p,h,now,"apiAfter");
   if(status==304&&!etag.isEmpty()&&!p.contains("webTag")){
    p.edit().putLong("checked",now).remove("failure").remove("webTag").remove("webTime").remove("webVerified").remove("apiAfter").apply();return;
   }
   if(status==200){
    ReleaseInfo[] items=ReleaseInfo.select(body(h));
    if(manual||p.getBoolean(AUTO,true))store(p,items,h.getHeaderField("ETag"),now);
    return;
   }
  }catch(Exception ignored){}finally{if(h!=null)h.disconnect();h=null;}
  if(!manual&&!p.getBoolean(AUTO,true))return;
  ReleaseInfo latest=null;boolean verified=false;
  if(p.getLong("webAfter",0)<=now)try{
   h=connect(client,ReleaseInfo.LATEST,"text/html");
   int status=response(p,h,now,"webAfter");
   if(status==301||status==302||status==303||status==307||status==308)
    latest=ReleaseInfo.redirect(h.getHeaderField("Location"));
   if(latest!=null){
    h.disconnect();h=connect(client,ReleaseInfo.REPO+"/expanded_assets/"+latest.tag,"text/html");
    if(response(p,h,now,"webAfter")==200)verified=latest.hasPackage(body(h));
   }
  }catch(Exception ignored){}finally{if(h!=null)h.disconnect();}
  if(!manual&&!p.getBoolean(AUTO,true))return;
  SharedPreferences.Editor edit=p.edit();
  if(latest==null){
   edit.putString("failure",Lang.t("Не удалось обновить список. Релизы можно открыть в браузере.","Release list unavailable. Open GitHub in browser.")).apply();return;
  }
  edit.putString("webTag",latest.tag).putLong("webTime",now).putBoolean("webVerified",verified).remove("failure");
  if(verified){
   if(!latest.tag.equals(p.getString("stable","")))edit.putString("stable",latest.tag).remove("stable.notes");
   // The cached JSON no longer matches the state assembled from the website.
   edit.remove("etag").putLong("checked",now);
  }
  edit.apply();
 }
 private static void fetch(Context c,boolean manual){
  SharedPreferences p=prefs(c);
  refresh(p,url->(HttpsURLConnection)new URL(url).openConnection(),manual,System.currentTimeMillis());
  if(manual&&!p.contains("failure"))p.edit().remove("later").remove("until").apply();
  notifyOnce(c);
 }
 static boolean allowed(Context c){
  NotificationManager m=c.getSystemService(NotificationManager.class);
  NotificationChannel channel=m.getNotificationChannel(CHANNEL);
  return (Build.VERSION.SDK_INT<33||c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
   &&m.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
 }
 static boolean snoozed(SharedPreferences p,ReleaseInfo r){
  return r.tag.equals(p.getString("later",""))&&p.getLong("until",0)>System.currentTimeMillis();
 }
 static void later(Context c,ReleaseInfo r){
  prefs(c).edit().putString("later",r.tag).putLong("until",System.currentTimeMillis()+24*3600000L)
    .remove("sent").remove("watchSent").apply();
  c.getSystemService(NotificationManager.class).cancel(NOTICE);
 }
 static synchronized void notifyOnce(Context c){
  SharedPreferences p=prefs(c);
  NotificationManager m=c.getSystemService(NotificationManager.class);
  ReleaseInfo r=current(c);
  if(r==null||!p.getBoolean(NOTIFY,true)||snoozed(p,r)){m.cancel(NOTICE);return;}
  if(r.tag.equals(p.getString("sent","")))return;
  if(!allowed(c)){m.cancel(NOTICE);return;}
  try{
   m.createNotificationChannel(new NotificationChannel(CHANNEL,Lang.t("Обновления CmfGram","CmfGram updates"),NotificationManager.IMPORTANCE_DEFAULT));
   PendingIntent open=PendingIntent.getActivity(c,NOTICE,new Intent(c,MainActivity.class)
     .putExtra("screen",3).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),
     PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
   String text=Lang.t("Открыть изменения и файлы на GitHub","View changes and files on GitHub");
   Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
    .setContentTitle(Lang.t("Доступна CmfGram ","CmfGram available ")+r.version+(r.beta?Lang.t(" · бета"," · beta"):"")).setContentText(text)
    .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build();
   m.notify(NOTICE,n);
   p.edit().putString("sent",r.tag).apply();
  }catch(RuntimeException ignored){} // the in-app card is independent of notification permission
 }
}

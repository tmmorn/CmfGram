package ru.wristgram.bridge;
import android.content.*;
import android.os.*;

final class Usage {
 private static int phone=-1,watch=-1;
 private static long sampled,seen,last;
 private static boolean charging;
 static SharedPreferences stats(Context c){return c.getSharedPreferences("usage",0);}
 static synchronized void add(Context c,String key,int n){
  SharedPreferences p=stats(c);p.edit().putInt(key,p.getInt(key,0)+n).apply();
 }
 static synchronized void watch(Context c,int percent,boolean plugged){
  if(percent>100)return;
  long now=SystemClock.elapsedRealtime();
  if(watch>percent&&now-seen<100000&&!charging&&!plugged)add(c,"watch",watch-percent);
  watch=percent;charging=plugged;seen=now;
 }
 static synchronized boolean eco(Context c){
  SharedPreferences p=c.getSharedPreferences("bridge",0);
  long now=SystemClock.elapsedRealtime();
  if(sampled==0||now-sampled>30000){
   BatteryManager b=c.getSystemService(BatteryManager.class);
   int n=b==null?-1:b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
   if(n<0||n>100)n=-1;
   if(BridgeService.ready&&last>0&&now-last<65000){
    add(c,"seconds",(int)((now-last)/1000));
    if(n>=0&&phone>n)add(c,"phone",phone-n);
   }
   last=BridgeService.ready?now:0;phone=n;sampled=now;
  }else if(!BridgeService.ready)last=0;
  int limit=Math.max(1,Math.min(100,p.getInt("ecoLimit",20)));
  return p.getBoolean("eco",false)||p.getBoolean("autoEco",true)&&
    ((phone>=0&&phone<=limit)||(watch>=0&&watch<=limit&&now-seen<100000));
 }
 static synchronized void disconnect(){watch=-1;last=0;sampled=0;}
}

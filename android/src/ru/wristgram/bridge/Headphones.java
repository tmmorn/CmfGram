package ru.wristgram.bridge;
import android.content.Context;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class Headphones {
 static boolean privateOutput(AudioDeviceInfo d){
  if(d==null||!d.isSink())return false;
  switch(d.getType()){
   case AudioDeviceInfo.TYPE_WIRED_HEADSET:case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
   case AudioDeviceInfo.TYPE_USB_HEADSET:case AudioDeviceInfo.TYPE_BLE_HEADSET:
   case AudioDeviceInfo.TYPE_HEARING_AID:return true;
   case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
    // A2DP also covers speakers. Require an explicit selection on the phone.
    return true;
   default:return false;
  }
 }
 static AudioDeviceInfo device(Context c){
  AudioDeviceInfo wired=null;
  String chosen=c.getSharedPreferences("bridge",0).getString("listenDevice","");
  for(AudioDeviceInfo d:c.getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
   if(!privateOutput(d))continue;
   if(!chosen.isEmpty()&&id(d).equals(chosen))return d;
   if(d.getType()!=AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)wired=d;
  }
  return chosen.isEmpty()?wired:null;
 }
 static String id(AudioDeviceInfo d){return d.getType()+"|"+d.getAddress()+"|"+d.getProductName();}
 static void play(Context c,FileDescriptor fd,Incoming task)throws Exception{
  AudioDeviceInfo out=device(c);
  if(out==null)throw new IOException();
  AudioManager am=c.getSystemService(AudioManager.class);
  MediaPlayer p=new MediaPlayer();
  AtomicBoolean stop=new AtomicBoolean(),done=new AtomicBoolean();
  Handler h=new Handler(Looper.getMainLooper());
  AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
  AudioFocusRequest focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).setOnAudioFocusChangeListener(change->{if(change<0)stop.set(true);},h).build();
  AudioRouting.OnRoutingChangedListener listener=r->{
   try{AudioDeviceInfo d=r.getRoutedDevice();if(d==null||d.getId()!=out.getId()){stop.set(true);p.setVolume(0,0);}}
   catch(RuntimeException ignored){}
  };
  try{
   p.setAudioAttributes(attrs);p.setDataSource(fd);p.prepare();task.check();
   if(!p.setPreferredDevice(out)||am.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IOException();
   p.setVolume(0,0);p.setOnCompletionListener(mp->done.set(true));
   p.setOnErrorListener((mp,w,e)->{stop.set(true);return true;});
   p.start();
   for(int i=0;i<25&&p.getRoutedDevice()==null;i++)Thread.sleep(10);
   p.addOnRoutingChangedListener(listener,h);
   boolean audible=false;
   while(!done.get()){
    task.check();
    AudioDeviceInfo actual=p.getRoutedDevice();
    if(stop.get()||actual==null||actual.getId()!=out.getId()||!privateOutput(actual))throw new IOException();
    if(!audible){p.seekTo(0);p.setVolume(1,1);audible=true;}
    Thread.sleep(60);
   }
  }finally{p.removeOnRoutingChangedListener(listener);p.release();am.abandonAudioFocusRequest(focus);}
 }
}

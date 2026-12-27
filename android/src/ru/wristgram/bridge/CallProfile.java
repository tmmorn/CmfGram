package ru.wristgram.bridge;
import android.bluetooth.*;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.SystemClock;
import java.util.*;
import java.util.concurrent.*;

/** Access the hands-free profile independently of the currently exposed audio ports.
 * Open and wait only on a worker thread. Never take over an active SCO session. */
final class CallProfile implements AutoCloseable, BluetoothProfile.ServiceListener {
 private final BluetoothAdapter adapter;
 private final CountDownLatch ready=new CountDownLatch(1);
 private BluetoothHeadset proxy;
 private volatile boolean connected,closed;
 private BluetoothDevice target;
 private AudioManager manager;
 private boolean recognition,sco;
 private final Context app;
 CallProfile(Context c){app=c.getApplicationContext();adapter=app.getSystemService(BluetoothManager.class).getAdapter();}
 boolean open()throws InterruptedException {
  return adapter!=null && adapter.isEnabled() && adapter.getProfileProxy(app,this,BluetoothProfile.HEADSET)
    && ready.await(2300,TimeUnit.MILLISECONDS)&&connected;
 }
 private void release(BluetoothProfile profile){
  try{adapter.closeProfileProxy(BluetoothProfile.HEADSET,profile);}catch(RuntimeException ignored){}
 }
 public synchronized void onServiceConnected(int type,BluetoothProfile p){
  if(closed){release(p);return;}
  proxy=(BluetoothHeadset)p;connected=true;ready.countDown();
 }
 public void onServiceDisconnected(int type){connected=false;ready.countDown();}
 static Route from(BluetoothDevice d){
  return new Route(-1,AudioDeviceInfo.TYPE_BLUETOOTH_SCO,d.getAddress(),d.getName());
 }
 List<Route> list(){
  List<Route> result=new ArrayList<>();
  if(connected)for(BluetoothDevice d:proxy.getConnectedDevices()){
   Route r=from(d);if(!r.addr.isEmpty())result.add(r);
  }
  return result;
 }
 boolean active(){return connected && target!=null && proxy.isAudioConnected(target);}
 private boolean waitAudio(long ms)throws InterruptedException{
  long until=SystemClock.elapsedRealtime()+ms;
  while(connected && SystemClock.elapsedRealtime()<until){
   if(active())return true;
   Thread.sleep(100);
  }
  return false;
 }
 String start(AudioManager am,Route wanted)throws InterruptedException{
  manager=am;
  if(!connected)return "H1 · нет профиля";
  List<BluetoothDevice> ds=proxy.getConnectedDevices();
  if(ds.size()!=1)return ds.isEmpty()?"H2 · нет гарнитуры":"H3 · отключи наушники";
  if(!wanted.samePort(from(ds.get(0))))return "H4 · выбери часы";
  target=ds.get(0);
  if(active()||am.getMode()==AudioManager.MODE_IN_CALL)return "H5 · канал занят";
  if(Thread.interrupted())throw new InterruptedException();
  try{recognition=proxy.startVoiceRecognition(target);}catch(UnsupportedOperationException ignored){}
  if(recognition){
   if(waitAudio(5700))return null;
   if(!proxy.stopVoiceRecognition(target))return "H6 · нет отклика";
   recognition=false;
   Thread.sleep(200);
  }
  // Old phones may expose SCO only once a client has requested it.
  if(!connected || am.getMode()==AudioManager.MODE_IN_CALL || active())return "H5 · канал занят";
  if(!am.isBluetoothScoAvailableOffCall())return "H7 · SCO недоступен";
  ds=proxy.getConnectedDevices();
  if(ds.size()!=1||!target.equals(ds.get(0)))return "H4 · выбери часы";
  am.startBluetoothSco();sco=true;
  return waitAudio(5800)?null:"H8 · нет аудиосвязи";
 }
 synchronized void endAudio(){
  if(recognition)try{proxy.stopVoiceRecognition(target);}catch(RuntimeException ignored){}
  if(sco)try{manager.stopBluetoothSco();}catch(RuntimeException ignored){}
  recognition=false;sco=false;
 }
 public synchronized void close(){
  if(closed)return;
  closed=true;endAudio();
  if(proxy!=null)release(proxy);
  connected=false;
 }
}

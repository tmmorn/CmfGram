package ru.wristgram.bridge;
import android.annotation.SuppressLint;import android.app.*;import android.bluetooth.*;import android.content.*;import android.os.*;import java.nio.*;import java.nio.charset.*;import java.io.*;import java.security.*;import java.util.*;
@SuppressLint("MissingPermission") public class BridgeService extends Service {
 static volatile boolean v25;static volatile int applied=-1;
 static volatile long activity;
 private synchronized void log25(String reason){
  SharedPreferences p=getSharedPreferences("bridge",0);
  String old=p.getString("log25","");StringBuilder s=new StringBuilder(android.text.format.DateFormat.format("dd.MM HH:mm",System.currentTimeMillis())+"  "+reason.replace('\n',' '));
  int i=0;for(String line:old.split("\n"))if(!line.isEmpty()&&++i<20)s.append("\n").append(line);
  p.edit().putString("log25",s.toString()).apply();
 }
 static volatile String status=Lang.t("Мост выключен","Bridge off");static volatile boolean running=false;static volatile int chatsCount=0;private volatile Thread worker;private volatile Ble current;private volatile boolean stop;private final SecureRandom rng=new SecureRandom();private static final String CHANNEL="wristgram_bridge";
 static volatile boolean plugin=true,ready=false,installing=false;
 static volatile String installStatus="";
 static volatile long watchSeen;
 static volatile String watchVersion="";
 static volatile String slotVersion="",versionNote="";
 static final int READ_VERSION=4;
 static final String APP_MISSING=Lang.t("CmfGram не найден на часах","CmfGram missing from watch");
 static volatile boolean readingVersion;
 static String installedOnWatch(){
  if(!ready)return "";
  String active=watchVersion;
  return linked()&&!active.isEmpty()?active:slotVersion;
 }
 static void clearWatchInfo(){
  v25=false;applied=-1;watchSeen=0;watchVersion="";slotVersion="";versionNote="";readingVersion=false;installStatus="";
 }
 void readWatchInfo(WatchInstall.Wire wire){
  try{
   String v=WatchInstall.installedVersion(wire);
   slotVersion=v;versionNote=v.isEmpty()?APP_MISSING:"";
  }catch(Exception e){
   slotVersion="";versionNote=Lang.t("Закрой CmfGram на часах и повтори проверку.","Close CmfGram on watch and retry.");
  }finally{readingVersion=false;}
 }
 static boolean linked(){return ready&&watchSeen!=0&&SystemClock.elapsedRealtime()-watchSeen<30000;}
 static boolean needsPin(Context c){return c.getSharedPreferences("bridge",0).getBoolean("requirePin",true);}
 static boolean checkingVersion(){return readingVersion||requested.get()==READ_VERSION;}
 static boolean changingApp(){return installing||readingVersion||requested.get()!=0;}
 private static final java.util.concurrent.atomic.AtomicInteger requested=new java.util.concurrent.atomic.AtomicInteger();
 static boolean requestInstall(){return queue(1);}
 static boolean queue(int op){return running&&ready&&!installing&&!readingVersion&&!Voice.busy.get()&&requested.compareAndSet(0,op);}
 byte[] asset(String name)throws IOException{
  try(InputStream in=getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);return out.toByteArray();
  }
 }
 static byte[] personalized(Context c)throws IOException{
  try(InputStream input=c.getAssets().open("watch.bin")){ByteArrayOutputStream buf=new ByteArrayOutputStream();byte[] part=new byte[8192];int n;
   while((n=input.read(part))!=-1)buf.write(part,0,n);
   return Pairing.personalize(buf.toByteArray(),seed(c));}
 }
 private void install(Ble b,int op){
  installing=true;int[] shown={-1};
  try{installStatus=Lang.t("Проверяю загрузчик","Checking loader");report(installStatus);
   if(op==2||op==3){
    installStatus=WatchInstall.loader(b::request,asset("mic.bin"),asset("stock.bin"),op==3,p->{
     if(p!=shown[0]){shown[0]=p;installStatus=(op==3?Lang.t("Возврат FMC","Restore FMC"):Lang.t("Микрофон CMF","CMF mic"))+" · "+p+Lang.t("% · не отключай часы","% · stay connected");if(p%10==0)report(installStatus);}
    });return;
   }
   versionNote="";slotVersion="";
   WatchInstall.install(b::request,personalized(this),p->{if(p!=shown[0]){shown[0]=p;installStatus=Lang.t("Установка CmfGram · ","Installing CmfGram · ")+p+"%";if(p%10==0)report(installStatus);}});
   slotVersion=Updates.installed(this);versionNote="";
   installStatus="CmfGram "+Updates.installed(this)+Lang.t(" установлен. Открой приложение на часах."," installed. Open on watch.");
  }catch(Exception e){installStatus=Lang.t("Установка: ","Install error ")+safe(e);}
  finally{installing=false;report(installStatus);}
 }
 private volatile boolean voiceEnabled;private volatile Voice voice;private String address;
 static synchronized String seed(Context c){SharedPreferences p=c.getSharedPreferences("bridge",MODE_PRIVATE);String seed=p.getString("seed2",null);if(seed==null){seed=Pairing.seed();p.edit().remove("code").putString("seed2",seed).putString("pin2",Pairing.pin()).commit();}return seed;}
 static String pin(Context c){seed(c);return c.getSharedPreferences("bridge",MODE_PRIVATE).getString("pin2","");}
 static String getCode(Context c){return seed(c)+(needsPin(c)?pin(c):"AUTO");}
 // Called from the visible Activity on the main thread. The BLE worker stays connected.
 private static BridgeService live;
 static boolean servingVoice(){return live!=null&&live.voiceEnabled;}
 static void applyVoicePreference(){
  BridgeService b=live;
  if(b==null||!running||b.stop)return;
  boolean enable=b.getSharedPreferences("bridge",MODE_PRIVATE).getBoolean("voice",false)
    &&b.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
  if(enable==b.voiceEnabled)return;
  if(!enable)b.voiceEnabled=false;
  int types=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
  if(enable)types|=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
  try{b.startForeground(5,b.notification(),types);b.voiceEnabled=enable;}
  catch(RuntimeException e){b.voiceEnabled=false;}
 }
 void playbackType(boolean enabled){
  if(stop||!running)return;
  int types=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
  if(enabled)types|=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
  if(voiceEnabled)types|=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
  try{startForeground(5,notification(),types);}catch(RuntimeException ignored){}
 }
 private void stopVoice(){edit=null;Voice old=voice;voice=null;if(old!=null)old.cancel();}
 @Override public IBinder onBind(Intent intent){return null;}
 private Notification notification(){NotificationManager n=getSystemService(NotificationManager.class);n.createNotificationChannel(new NotificationChannel(CHANNEL,Lang.t("Bluetooth-мост CmfGram","CmfGram Bluetooth bridge"),NotificationManager.IMPORTANCE_LOW));PendingIntent pi=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);PendingIntent stopPi=PendingIntent.getService(this,1,new Intent(this,BridgeService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle("CmfGram").setContentText(status).setContentIntent(pi).addAction(new Notification.Action.Builder(null,Lang.t("Остановить","Stop"),stopPi).build()).setOngoing(true).build();}
 private void report(String s){if(!s.equals(status)&&(s.startsWith("Нет связи")||s.startsWith("Disconnected")||s.startsWith("Bluetooth выключен")||s.startsWith("Waiting for Bluetooth")))log25(Lang.t("Нет связи. Проверь Bluetooth и запусти мост.","Disconnected. Check Bluetooth and start bridge."));status=s;GramWidget.refresh(this);if(running)getSystemService(NotificationManager.class).notify(5,notification());}
 @Override public int onStartCommand(Intent intent,int flags,int startId){Lang.init(this);if(intent==null||"STOP".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}if(worker!=null)return START_NOT_STICKY;String addr=intent.getStringExtra("address");if(addr==null){stopSelf();return START_NOT_STICKY;}stop=false;address=addr;
 SharedPreferences prefs=getSharedPreferences("bridge",MODE_PRIVATE);
 plugin=prefs.getBoolean("plugin",true);
 voiceEnabled=prefs.getBoolean("voice",false)&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
 live=this;running=true;status=Lang.t("Подключаюсь к часам","Connecting to watch");int type=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
 try{startForeground(5,notification(),type|(voiceEnabled?android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0));}
 catch(SecurityException ex){voiceEnabled=false;startForeground(5,notification(),type);report(Lang.t("Перезапусти мост с открытым приложением для диктовки","Restart bridge with app open for dictation"));}worker=new Thread(()->run(addr),"wristgram-ble");worker.start();return START_NOT_STICKY;}
 private void run(String address){int attempt=0;while(!stop){try{BluetoothManager bm=getSystemService(BluetoothManager.class);
 if(bm==null||bm.getAdapter()==null||!bm.getAdapter().isEnabled()){
   if(!Lang.t("Bluetooth выключен · жду","Waiting for Bluetooth").equals(status))report(Lang.t("Bluetooth выключен · жду","Waiting for Bluetooth"));
   Thread.sleep(1500);attempt=0;continue;
 }
 BluetoothDevice d=bm.getAdapter().getRemoteDevice(address);report(Lang.t("Подключаюсь по Bluetooth","Connecting via Bluetooth"));try(Ble b=new Ble(this,d)){current=b;b.connect();report(Lang.t("Проверяю загрузчик FMC","Checking FMC loader"));b.register();if(stop)break;attempt=0;clearWatchInfo();ready=true;report(Lang.t("Bluetooth готов · открой CmfGram на часах","Bluetooth ready · open CmfGram on watch"));Session app=new Session(b::send,getCode(this));try{long ping=SystemClock.elapsedRealtime();while(!stop&&b.connected()){int op=requested.get();
 if(op!=0){
  // Keep the command reserved until the busy flag is visible to the UI.
  if(op==READ_VERSION){readingVersion=true;versionNote="";}else installing=true;
  requested.set(0);
  if(op==READ_VERSION){
   if(Voice.busy.get()||app.mediaTag!=-1||app.job!=null){readingVersion=false;versionNote=Lang.t("Заверши диктовку или загрузку и повтори.","Finish dictation or download and retry.");}
   else readWatchInfo(b::request);
  }else{app.reset();install(b,op);}
  ping=SystemClock.elapsedRealtime();continue;
 }Voice currentVoice=voice;
 boolean stream=currentVoice!=null&&currentVoice.watchMic;
 b.streaming(stream);
 boolean eco=Usage.eco(this);
 boolean idle=Power.idle(SystemClock.elapsedRealtime(),activity)&&app.job==null&&currentVoice==null&&app.offlinePackets.isEmpty();
 long cycle=Power.ping(idle,eco,stream,app.image!=null);
 long left=cycle-(SystemClock.elapsedRealtime()-ping);
 if(left<=0){ping=SystemClock.elapsedRealtime();b.ping();}
 Ble.Message msg=b.poll(Math.max(1,Math.min(stream?8:app.image!=null?1:currentVoice!=null?55:idle?(eco?1400:950):app.job!=null?100:app.offlinePackets.isEmpty()?350:90,left)));app.tick();if(msg!=null){try{app.receive(msg);}catch(GeneralSecurityException|IllegalArgumentException ex){report(Lang.t("Неверный пакет: данные отклонены","Invalid packet rejected"));}catch(Exception ex){if(!b.connected())throw ex;report(Lang.t("Ошибка обмена: ","Exchange error ")+safe(ex));app.reset();}}}}finally{app.cancelMedia();}}catch(Exception ex){if(!stop)report(Lang.t("Повтор подключения: ","Reconnecting ")+safe(ex));}finally{ready=false;Usage.disconnect();clearWatchInfo();edit=null;requested.set(0);current=null;stopVoice();ChatProvider.cancel();GramWidget.refresh(this);}if(!stop){int delay=1<<Math.min(4,++attempt);report(Lang.t("Нет связи · повтор через ","Disconnected · retry in ")+delay+Lang.t(" с"," s"));Thread.sleep(delay*1000L);}}catch(InterruptedException ex){break;}catch(Exception ex){if(!stop){report(Lang.t("Ошибка: ","Error ")+safe(ex));try{Thread.sleep(3500);}catch(InterruptedException e){break;}}}}}
 private static String safe(Exception e){String m=e.getMessage();return m==null?e.getClass().getSimpleName():m.substring(0,Math.min(m.length(),120));}
 @Override public void onDestroy(){if(live==this)live=null;stop=true;running=false;ready=false;clearWatchInfo();requested.set(0);stopVoice();ChatProvider.clear();chatsCount=0;Ble b=current;if(b!=null)b.close();Thread w=worker;if(w!=null)w.interrupt();worker=null;status=Lang.t("Мост выключен","Bridge off");GramWidget.refresh(this);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
 static final class Edit{final String text,peer;volatile String changed;Edit(String t,String p){text=t;peer=p;}}
 static volatile Edit edit;
 // Text only. Pending long dictation stays in the service across GATT reconnects.
 private String savedText="",savedPeer="";private long savedUntil;
 boolean saved(String key){return !savedText.isEmpty()&&savedPeer.equals(key)&&SystemClock.elapsedRealtime()<savedUntil;}
 void drop(){savedText="";savedPeer="";savedUntil=0;}
 interface Outgoing {void send(int slot,byte[] frame)throws Exception;}
 final class Session {
  void stash(){
   if(speaker!=null&&speaker.peer!=null&&!draft.isEmpty()&&!approved){savedPeer=speaker.peer.id;savedText=draft;savedUntil=SystemClock.elapsedRealtime()+1800000;}
  }
  void meta(ChatId c,ChatProvider.Peer peer)throws Exception{
    long now=SystemClock.elapsedRealtime();
    if(c.read!=peer.read||c.typing!=peer.typing||(peer.typing&&now-c.signal>3400)){
     answer(ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x7e).putInt(c.id).putInt(peer.read).put((byte)(peer.typing?1:0)).array());
     c.read=peer.read;c.typing=peer.typing;c.signal=now;
    }
    if(c.unread==peer.unread&&c.photo.equals(peer.face)&&c.held==saved(peer.id))return;
    c.photo=peer.face;c.unread=peer.unread;c.held=saved(peer.id);
    byte[] frame=Extras.meta(c.id,Extras.alias(seed(BridgeService.this),peer.id),c.unread,c.held,Extras.pack(c.photo));
    if(favorite(peer.id))frame[15]|=2;
    answer(frame);
  }

  final SharedPreferences settings=getSharedPreferences("bridge",0);
  final ArrayList<String[]> blocks=new ArrayList<>();int block,reply;long scan;
  final HashMap<String,Integer> seen=new HashMap<>();
  int messageId(ChatId c,int i){
   if(i==255)return 0;
   if(c==null||historyPeer!=c||history==null||i>=history.length||c.peer==null)return -1;
   try{int v=Integer.parseInt(history[i].split("[|]",2)[0]);return v>0?v:-1;}catch(Exception e){return -1;}
  }
  boolean favorite(String id){return settings.getBoolean("fav."+id,false);}
  final HashMap<String,Integer> stale=new HashMap<>();
  boolean obsolete(ChatProvider.Peer peer){
   Integer previous=stale.get(peer.id);
   if(previous==null)return false;
   if(previous.intValue()==peer.top)return true;
   stale.remove(peer.id);return false;
  }
  long lastContact;
  boolean feed; int editId,power=-1,partKind,partTarget;
  int options=-1;boolean playback,hasQuick;
  byte[] style;long resend;int attempts;int generation=-1;
  byte[] recording;long expires25;
  void config()throws Exception{
   int rgb=android.graphics.Color.parseColor(settings.getString("tint25","#FF4038"));
   int c=((rgb>>8)&0xf800)|((rgb>>5)&0x7e0)|((rgb>>3)&31);
   int f=(settings.getBoolean("live25",true)?1:0)|(settings.getBoolean("queue25",true)?2:0)|("26".equals(ChatProvider.pluginBuild)?4:0);
   byte[] out={0x6d,0,0,0,0,(byte)c,(byte)(c>>8),(byte)settings.getInt("font25",0),(byte)settings.getInt("bubble25",0),(byte)f};
   for(int i=0;i<4;i++)out[i+1]=(byte)settings.getInt("rx"+i,i);
   int revision=settings.getInt("revision26",0);
   long now=SystemClock.elapsedRealtime();
   if(power<0||revision!=generation||!Arrays.equals(style,out)){
    generation=revision;applied=-1;style=out;attempts=0;resend=0;
   }
   if(applied!=generation&&attempts<4&&now>=resend){
    answer(out);attempts++;resend=now+2500;
   }

   int next=Usage.eco(BridgeService.this)?1:0;
   int delay=settings.getBoolean("undo",true)?Math.min(10,Math.max(1,settings.getInt("delay",4))):0;
   int flags=delay+(settings.getBoolean("english",false)?16:0);
   if(power<0||options!=flags){
    answer(new byte[]{0x7c,(byte)delay,0,(byte)(flags>>4)});options=flags;
   }
   if(next==power)return;
   answer(new byte[]{0x73,(byte)next});power=next;
  }
  void showBlock(boolean last)throws Exception{
   if(!feed){showMessage(last?history.length-1:0,0);return;}
   for(int i=0;i<history.length;i++){
    int id=messageId(historyPeer,i);
    if(id<=0){error(Lang.t("Обнови плагин","Update plugin"));return;}
    answer(Timeline.frame(history[i],id,i,history.length,block==0,last));
   }
  }
  void change(byte[] d)throws Exception{
   ByteBuffer b=ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
   ChatId c=find(b.getInt(1));int i=d[5]&255,id=b.getInt(6);
   boolean remove=d[0]==0x77;
   editId=0;partial=null;
   if(job!=null||id<=0||c==null||i>=12||messageId(c,i)!=id||!ChatProvider.selected(c.peer.id)
      ||SystemClock.elapsedRealtime()-loadedAt>=900000
      ||!Timeline.allowed(history[i],id,remove?Timeline.DELETE:Timeline.EDIT)){
    error(Lang.t("Открой чат заново","Reopen chat"));return;
   }
   if(remove){
    job=ChatProvider.post(c.peer.id,"delete","",id);
    if(job==null)error(Lang.t("Проверь плагин","Check plugin"));
   }else{
    editId=id;fragments(0x75,i,history.length,Timeline.body(history[i]));
   }
  }
  void updates()throws Exception{
   long now=SystemClock.elapsedRealtime();if(!plugin||now-scan<950)return;scan=now;
   for(ChatProvider.Peer p:ChatProvider.peers()){
    if(voice==null)for(ChatId c:map)if(c.peer!=null&&c.peer.id.equals(p.id))meta(c,p);
    if(p.top<=0)continue;
    Integer old=seen.put(p.id,p.top);
    if(old!=null&&p.top!=old&&!obsolete(p))for(ChatId c:map)if(c.peer!=null&&c.peer.id.equals(p.id))cache(c,255,p.preview);
    if(old==null||p.top<=old||!p.incoming)continue;
    boolean quiet=!settings.getBoolean("live",true)||settings.getBoolean("focus25",false)&&!favorite(p.id);
    if(quiet&&!settings.getBoolean("live25",true))continue;
    for(ChatId c:map)if(c.peer!=null&&c.peer.id.equals(p.id)){
     byte[] t=Protocol.utf8(MediaData.clean(p.preview),76);
     boolean buzz=settings.getBoolean("buzz",true)&&getSystemService(NotificationManager.class).getCurrentInterruptionFilter()==NotificationManager.INTERRUPTION_FILTER_ALL;
     answer(ByteBuffer.allocate(6+t.length).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x55).putInt(c.id).put((byte)(quiet?2:buzz?1:0)).put(t).array());
    }
   }
  }
  final Outgoing ble;final boolean automatic;final byte[] kw,kp;long epoch;byte[] salt;int slot=-1,rx,tx;boolean authenticated;List<ChatId> map=new ArrayList<>();ByteArrayOutputStream partial;int partId,partTotal,partNext;long partTime;
  Session(Outgoing b,String code)throws Exception{ble=b;automatic=code.endsWith("AUTO");kw=Protocol.key(code,(byte)'W');kp=Protocol.key(code,(byte)'P');}
  ChatProvider.Job job; ChatId historyPeer; String[] history; long loadedAt; boolean paged;
  ChatId speaker; String draft="";int end;boolean approved;
  void preview(int page)throws Exception{
   if(speaker==null||draft.isEmpty()||approved||(speaker.peer!=null&&!ChatProvider.selected(speaker.peer.id))){error(Lang.t("Проверь чат","Check chat"));return;}
   stash();end=Math.min(draft.length(),4000);
   if(end<draft.length()){
    int space=draft.lastIndexOf(' ',end);
    if(space>0)end=space;
    else if(Character.isHighSurrogate(draft.charAt(end-1)))end--;
   }
   for(byte[] b:Reader.frames(Reader.pages(draft.substring(0,end)),0,1,page)){
    b[0]=(byte)(end<draft.length()?0x4a:0x47);answer(b);
   }
  }
  void advance(int code)throws Exception{
   approved=false;
   if(code!=0&&code!=4){ack(code);return;}
   if(speaker!=null&&speaker.peer!=null&&saved(speaker.peer.id))drop();
   draft=draft.substring(end).trim();
   if(draft.isEmpty())ack(code);else preview(0);
  }
  boolean full;
  int offline=-1,keepCount=3;
  int amount(){
   int n=settings.getInt("keepCount",3);
   return n==1||n==6||n==12?n:3;
  }
  final ArrayDeque<byte[]> offlinePackets=new ArrayDeque<>();
  int hours(){return plugin&&!ChatProvider.locked?settings.getInt("keepHours",0):0;}
  void retention()throws Exception{
   offline=hours();keepCount=amount();offlinePackets.clear();
   byte[] setting=new byte[15];rng.nextBytes(setting);setting[0]=0x5d;setting[1]=(byte)offline;setting[14]=(byte)keepCount;answer(setting);
   if(offline!=0)for(ChatId c:map)if(c.peer!=null){
     for(ChatProvider.Peer p:ChatProvider.peers())if(p.id.equals(c.peer.id)&&!obsolete(p))cache(c,253,p.preview);
   }
  }
  void cacheHistory(ChatId c,String[] messages){
   if(offline<=0)return;
   for(int i=0;i<Math.min(keepCount,messages.length);i++)cache(c,i==0?254:i,MediaData.unpack(messages[i])[2]);
  }
  void cache(ChatId c,int i,String text){
   if(offline<=0||text.isEmpty()||c.peer==null||offlinePackets.size()>240)return;
   for(byte[] frame:MediaData.cached(c.id,i,MediaData.clean(text)))offlinePackets.addLast(frame);
  }
  int mediaTag=-1,mediaIndex,imageOffset;
  long lastMeter,lastProgress,mediaUntil;
  Incoming incoming;
  byte[] image;
  void cancelMedia(){
   if(incoming!=null)incoming.cancel();
   if(job!=null&&("photo".equals(job.op)||"voice".equals(job.op))){ChatProvider.cancel();job=null;}
   if(playback&&incoming!=null)playbackType(false);
   mediaTag=-1;image=null;incoming=null;playback=false;
  }
  void mediaError(String label)throws Exception{
   byte[] b=Protocol.utf8(label,78);
   answer(ByteBuffer.allocate(2+b.length).put((byte)0x6a).put((byte)mediaTag).put(b).array());cancelMedia();
  }
  void media(byte[] d)throws Exception{
   int i=d[5]&255, q=d[6]&255;
   if(mediaTag!=-1||job!=null||voice!=null)return;
   mediaTag=q;mediaIndex=i;mediaUntil=SystemClock.elapsedRealtime()+112000;
   ChatId c=find(ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
   int id=messageId(c,i);
   if(id<=0||SystemClock.elapsedRealtime()-loadedAt>900000||!ChatProvider.selected(c.peer.id)){
    mediaError(Lang.t("Обнови чат","Refresh chat"));return;
   }
   String kind=MediaData.unpack(history[i])[1];
   playback=d[0]==0x6c;
   if(playback){
    if(!"voice".equals(kind)||Headphones.device(BridgeService.this)==null){mediaError(Lang.t("Выбери наушники в APK","Select headset in app"));return;}
    mediaUntil+=1800000;
   }
   if(kind.isEmpty()){mediaError(Lang.t("Нет вложения","No attachment"));return;}
   job=ChatProvider.post(c.peer.id,kind,"",id);
   if(job==null)mediaError(Lang.t("Проверь плагин","Check plugin"));
  }
  void mediaTick(long now)throws Exception{
   if(mediaTag<0)return;
   if(historyPeer==null||historyPeer.peer==null||!ChatProvider.selected(historyPeer.peer.id)){cancelMedia();return;}
   if(now>mediaUntil){mediaError(Lang.t("Время вышло","Timeout"));return;}
   if(incoming!=null&&incoming.done){
    if(!incoming.failure.isEmpty()){mediaError(incoming.failure);return;}
    if(playback){mediaError(Lang.t("Готово","Done"));return;}
    if(incoming.photo){
     image=incoming.image;imageOffset=0;incoming=null;
    }else{
     String[] raw=MediaData.unpack(history[mediaIndex]);
     history[mediaIndex]=raw[0]+Lang.t("||Голосовое\n","||Voice note\n")+incoming.transcript;
     loadedAt=now;full=false;answer(new byte[]{0x68,(byte)mediaTag});
     showMessage(mediaIndex,0);cancelMedia();return;
    }
   }
   if(image!=null){
    byte[] frame=MediaData.chunk(image,imageOffset,mediaTag);
    answer(frame);imageOffset+=MediaData.span(frame);
    if(imageOffset==image.length)cancelMedia();
   }else if(now-lastProgress>=3200){
    lastProgress=now;answer(new byte[]{0x66,(byte)mediaTag,(byte)(incoming==null?0:playback?2:1)});
   }
  }
  void reset(){v25=false;applied=-1;recording=null;hasQuick=false;watchVersion="";watchSeen=0;activity=0;lastContact=0;power=-1;editId=0;awaiting="";nextUpdate=0;offlinePackets.clear();cancelMedia();edit=null;draft="";speaker=null;approved=false;stopVoice();ChatProvider.cancel();job=null;history=null;historyPeer=null;salt=null;slot=-1;rx=tx=0;authenticated=false;map.clear();partial=null;chatsCount=0;}
  void answer(byte[] p)throws Exception{if(slot<0||salt==null||tx==Integer.MAX_VALUE)throw new IllegalStateException(Lang.t("Нет сессии","No session"));ble.send(slot,Protocol.seal(kp,(byte)'P',epoch,salt,++tx,p));}
  void receive(Ble.Message msg)throws Exception{byte[] p=msg.data;if(stop)return;if(Protocol.hello(p)){
    // A watch can advertise automatic pairing. Only the local switch chooses the key.
    // Neither the four digits nor the personal installation secret are sent on the wire.
    boolean probe=p[2]=='A';
    if(automatic==needsPin(BridgeService.this)){reset();return;}
    if(probe!=automatic){
     if(salt!=null||authenticated)reset();
     String hint=automatic?Lang.t("Открой CmfGram 4.0.0 на часах заново","Reopen watch app 4.0.0"):Lang.t("Введи PIN на часах · на телефоне открой «Часы»","Enter PIN on watch · see Watch tab");
     if(!hint.equals(status))report(hint);
     return;
    }
    reset();slot=msg.slot;epoch=Protocol.epoch(p);salt=new byte[8];rng.nextBytes(salt);
    answer(new byte[]{1});report(automatic?Lang.t("Подключаю личные часы","Connecting paired watch"):Lang.t("Проверяю PIN часов","Checking watch PIN"));return;
   }
   if(salt==null||slot!=msg.slot)return;byte[] data=Protocol.open(kw,(byte)'W',epoch,salt,rx,p);if(data==null)return;rx=Protocol.counter(p);lastContact=SystemClock.elapsedRealtime();if(data[0]!=0x57&&data[0]!=0x7d)activity=lastContact;if(!authenticated){if(data.length!=1||data[0]!=0x10)return;authenticated=true;report(Lang.t("Часы авторизованы · защищённый обмен","Watch authorized · encrypted link"));}watchSeen=lastContact;if(data.length==1&&data[0]==0x10){partial=null;list();}
   else if(data[0]==0x6d&&data.length==11&&data[1]==26){
    v25=true;
    if(style!=null&&Arrays.equals(Arrays.copyOfRange(data,2,11),Arrays.copyOfRange(style,1,10)))applied=generation;
   }
   else if(data[0]==0x6e&&data.length==5){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(settings.getBoolean("queue25",true)&&c!=null&&c.peer!=null&&ChatProvider.selected(c.peer.id)&&job==null)answer(data);
   }
   else if(data[0]==0x6f&&data.length==1){
    byte[] bytes=recording;recording=null;
    if(bytes==null||speaker==null||speaker.peer==null||job!=null||SystemClock.elapsedRealtime()>expires25||!"26".equals(ChatProvider.pluginBuild)){ack(3);return;}
    job=ChatProvider.audio(speaker.peer.id,bytes);if(job==null)ack(3);
   }
   else if(data[0]==0x7b&&data.length>1&&data.length<=18){
    String tag=new String(data,1,data.length-1,StandardCharsets.US_ASCII);
    if(tag.matches("[0-9]{1,5}[.][0-9]{1,5}[.][0-9]{1,5}")){
     watchVersion=tag;slotVersion=tag;versionNote="";installStatus="";
    }
   }
   else if(data[0]==0x79&&data.length==5){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c!=null&&c.peer!=null&&ChatProvider.selected(c.peer.id))settings.edit().putBoolean("fav."+c.peer.id,!favorite(c.peer.id)).apply();
    list();
   }
   else if((data[0]==0x74||data[0]==0x77)&&data.length==10)change(data);
   else if(data[0]==0x76&&data.length>=12){
    ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    int id=b.getInt(data.length-4);
    if(id<=0||id!=editId||historyPeer==null||historyPeer.id!=b.getInt(1)||SystemClock.elapsedRealtime()-loadedAt>=900000){
     partial=null;error(Lang.t("Срок правки истёк","Edit expired"));return;
    }
    part(Arrays.copyOf(data,data.length-4));
   }
   else if(data[0]==0x20&&data.length>=8){if(data[5]==0)reply=0;part(data);}
   else if(data[0]==0x23&&data.length>=9){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    int q=messageId(c,data[data.length-1]&255);
    if(q<=0||SystemClock.elapsedRealtime()-loadedAt>900000){ack(3);return;}reply=q;part(Arrays.copyOf(data,data.length-1));
   }
   else if(data[0]==0x7d&&data.length==3){hasQuick=true;Usage.watch(BridgeService.this,data[1]&255,data[2]!=0);}
   else if((data[0]==0x65||data[0]==0x6c)&&data.length==7){media(data);}
   else if(data[0]==0x69&&data.length==2&&(data[1]&255)==mediaTag)cancelMedia();
   else if(data[0]==0x62&&data.length==7){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    int q=messageId(c,data[5]&255),i=data[6]&255;
    if(q<=0||i>=Extras.EMOJI.length||job!=null||SystemClock.elapsedRealtime()-loadedAt>900000){answer(new byte[]{0x62,1});return;}
    job=ChatProvider.post(c.peer.id,"react",Extras.EMOJI[i],q);
    if(job==null)answer(new byte[]{0x62,1});
   }
   else if(data[0]==0x63&&data.length==5){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c==null||c.peer==null||!saved(c.peer.id)||!ChatProvider.selected(c.peer.id)||job!=null){error(Lang.t("Черновик недоступен","Draft unavailable"));return;}
    speaker=c;draft=savedText;approved=false;reply=0;preview(0);
   }
   else if(data[0]==0x56&&(data.length==2||data.length==6)){
    ChatId c=data.length==6?find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(2)):null;
    String prefix=c!=null&&c.peer!=null?"quick."+c.peer.id+".":"q";
    int i=data[1]&255;if(i<4){byte[] t=Protocol.utf8(settings.getString(prefix+i,settings.getString("q"+i,(Lang.english?Lang.replies:Speech.DEFAULT)[i])),78);answer(ByteBuffer.allocate(2+t.length).put((byte)0x56).put((byte)i).put(t).array());}
   }
   else if(data[0]==0x71&&data.length==1&&!awaiting.isEmpty()){
    Updates.prefs(BridgeService.this).edit().putString("watchSent",awaiting).apply();awaiting="";
   }
   else if(data[0]==0x57){answer(new byte[]{0x57});}
   else if(data[0]==0x59){if(speaker!=null&&speaker.peer!=null&&!draft.isEmpty()&&!approved&&ChatProvider.selected(speaker.peer.id))edit=new Edit(draft,speaker.peer.id);else error(Lang.t("Открой exteraGram","Open exteraGram"));}
   else if((data[0]==0x30&&data.length==6)||((data[0]==0x33||data[0]==0x72||data[0]==0x36)&&data.length==8))read(data);
   else if(data[0]==0x40){error(Lang.t("Обнови часы","Update watch"));}
   else if(data[0]==0x46&&voice!=null){voice.beat();answer(new byte[]{0x46});}
   else if(data[0]==0x48&&data.length==3){preview((data[1]&255)|((data[2]&255)<<8));}
   else if(data[0]==0x49&&data.length==5){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c==null||c!=speaker||approved||job!=null||draft.isEmpty()||end<=0){ack(3);return;}
    approved=true;String part=draft.substring(0,end);
    if(c.peer==null){int rc=TelegramNotifications.send(c.chat,part);if(rc==0)Usage.add(BridgeService.this,"sent",1);advance(rc);}
    else{job=ChatProvider.post(c.peer.id,"send",part,reply);if(job==null)advance(3);}
   }
   else if(data[0]==0x45&&(data.length==5||data.length==6||(data.length==7&&(data[6]==3||data[6]==4)))){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c==null||(c.peer!=null&&!ChatProvider.selected(c.peer.id))){error(Lang.t("Выбери чат заново","Reselect chat"));return;}
    if(!voiceEnabled){error(Lang.t("Включи голос в APK","Enable dictation"));return;}
    if(voice!=null){error(Lang.t("Микрофон занят","Mic busy"));return;}
    if(data.length<7&&Voice.WATCH.equals(Voice.selected(BridgeService.this))){error(Lang.t("Обнови CmfGram часов","Update watch app"));return;}
    reply=messageId(c,data.length>=6?data[5]&255:255);if(reply<0){error(Lang.t("Выбери сообщение","Select message"));return;}
    recording=null;boolean audio=data.length==7&&data[6]==4;
    if(audio&&(c.peer==null||!"26".equals(ChatProvider.pluginBuild))){error("exteraGram · 26");return;}
    speaker=c;draft="";approved=false;lastMeter=0;voice=new Voice(BridgeService.this,address);voice.audio=audio;voice.beat();voice.start();report(Lang.t("Запуск диктовки","Starting dictation"));
   }else if(voice!=null&&voice.watchMic&&(data[0]==0x61||data[0]==0x41)){voice.feed(data);}
   else if(data[0]==0x41&&voice!=null){voice.finish();}
   else if(data[0]==0x42){recording=null;if(speaker!=null&&speaker.peer!=null&&!draft.isEmpty()&&saved(speaker.peer.id))drop();edit=null;stopVoice();draft="";speaker=null;report(Lang.t("Диктовка отменена","Dictation cancelled"));}
  }
  void error(String msg)throws Exception{log25(msg);
   byte[] t=Protocol.utf8(msg,80);answer(ByteBuffer.allocate(1+t.length).put((byte)0x4f).put(t).array());
  }
  long nextUpdate;
  String awaiting="";
  void watchUpdate()throws Exception{
   long now=SystemClock.elapsedRealtime();
   if(now<nextUpdate||voice!=null||job!=null||mediaTag!=-1)return;
   nextUpdate=now+12000;
   SharedPreferences p=Updates.prefs(BridgeService.this);
   if(!p.getBoolean(Updates.WATCH,true))return;
   ReleaseInfo r=Updates.current(BridgeService.this);
   if(r==null||Updates.snoozed(p,r)||p.getString("watchSent","").equals(r.tag))return;
   awaiting=r.tag;byte[] tag=r.version.getBytes(StandardCharsets.US_ASCII);
   if(tag.length>11)tag=new byte[0];
   answer(ByteBuffer.allocate(tag.length+1).put((byte)0x70).put(tag).array());
   nextUpdate=now+45000;
  }
  void tick()throws Exception{
   if(!authenticated)return;if(recording!=null&&SystemClock.elapsedRealtime()>expires25)recording=null;
   if(playback&&mediaTag>=0&&SystemClock.elapsedRealtime()-lastContact>16000){cancelMedia();}
   config();
   if(voice==null&&job==null&&mediaTag<0&&SystemClock.elapsedRealtime()-lastContact>30000&&!ChatProvider.locked){
    if(!savedText.isEmpty()&&(SystemClock.elapsedRealtime()>=savedUntil||ChatProvider.locked||!ChatProvider.selected(savedPeer)))drop();
    return;
   }
   if(!savedText.isEmpty()&&(SystemClock.elapsedRealtime()>=savedUntil||ChatProvider.locked||(ChatProvider.online()&&!ChatProvider.selected(savedPeer))))drop();
   if(plugin&&!map.isEmpty()&&(ChatProvider.locked||!ChatProvider.online()||map.stream().anyMatch(c->c.peer!=null&&!ChatProvider.selected(c.peer.id)))){answer(new byte[]{0x5c});list();return;}
   if(plugin&&map.isEmpty()&&!ChatProvider.peers().isEmpty()){list();return;}
   if(offline!=hours()||keepCount!=amount()){retention();answer(new byte[]{0x5f});
    if(historyPeer!=null&&historyPeer.peer!=null&&!blocks.isEmpty()&&SystemClock.elapsedRealtime()-loadedAt<900000){
     String[] recent=blocks.get(0);
     if(Objects.equals(seen.get(historyPeer.peer.id),messageId(historyPeer,0))&&block==0)cacheHistory(historyPeer,recent);
    }
   }
   if(!offlinePackets.isEmpty()&&voice==null&&job==null&&mediaTag<0)answer(offlinePackets.removeFirst());
   updates();watchUpdate();
   mediaTick(SystemClock.elapsedRealtime());
   Edit ed=edit;if(ed!=null&&ed.changed!=null&&speaker!=null&&speaker.peer!=null&&ed.peer.equals(speaker.peer.id)){edit=null;draft=ed.changed;preview(0);}

   if(job!=null){
    ChatProvider.Job j=ChatProvider.collect(job);
    if(j!=null){job=null;
     if(j.op.equals("photo")||j.op.equals("voice")){
      if(!j.ok||j.file==null){j.close();mediaError(Lang.t("Открой файл в чате","Open file in chat"));return;}
      if(playback)playbackType(true);
      incoming=new Incoming(BridgeService.this,j,playback);
     }else if(j.op.equals("read")){
      if(!j.ok||j.messages.length==0){if(j.ok&&history!=null){answer(new byte[]{0x5a});return;}error(Lang.t("Нет истории. Проверь плагин","No history. Check plugin"));return;}
      blocks.add(j.messages);block=blocks.size()-1;history=j.messages;loadedAt=SystemClock.elapsedRealtime();showBlock(false);
      if(block==0)cacheHistory(historyPeer,history);
     }else if(j.op.equals("edit")||j.op.equals("delete")){
      if(j.ok){
       stale.put(j.peer,j.reply);
       if(historyPeer!=null){int id=historyPeer.id;offlinePackets.removeIf(frame->ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN).getInt(1)==id);}
       blocks.clear();history=null;historyPeer=null;
      }
      answer(new byte[]{0x78,(byte)(j.ok?0:1)});
     }else if(j.op.equals("react")){answer(new byte[]{0x62,(byte)(j.ok?0:1)});}
     else {
      int result=!j.ok?3:j.messages.length>0&&"sent".equals(j.messages[0])?4:0;
      if(j.ok)Usage.add(BridgeService.this,"sent",1);
      if(approved)advance(result);else ack(result);
     }
    }
   }
   Voice v=voice;if(v==null)return;
   Voice.Event e=v.poll();
   if(e==null){
    long now=SystemClock.elapsedRealtime();
    if(!v.watchMic&&lastMeter!=0&&now-lastMeter>=(power==1?300:136)){
     lastMeter=now;answer(new byte[]{0x64,(byte)v.takeLevel()});
    }
    return;
   }
   if(e.code==1){lastMeter=SystemClock.elapsedRealtime();answer(new byte[]{0x43,(byte)v.source});report(v.watchMic?Lang.t("Диктовка · напрямую с CMF","Dictation · direct CMF"):v.phone?Lang.t("Диктовка · микрофон телефона","Dictation · phone mic"):Lang.t("Диктовка · Bluetooth","Dictation · Bluetooth"));return;}
   if(e.code==5){answer(new byte[]{0x4b});return;}
   if(e.code==6){voice=null;recording=v.note;expires25=SystemClock.elapsedRealtime()+55000;answer(new byte[]{0x6f});return;}
   voice=null;report(Lang.t("Диктовка завершена","Dictation complete"));
   if(e.code==2){error(e.text);return;}
   Usage.add(BridgeService.this,"dictations",1);
   if(plugin&&reply==0&&settings.getBoolean("cmfQuick",true)){
    List<String> names=new ArrayList<>();for(ChatId c:map)names.add(c.peer.title);
    String[] command=Quick.parse(e.text,names);
    if(command!=null){
     if(!hasQuick){error(Lang.t("Переустанови на часы","Reinstall watch app"));return;}
     int i=Integer.parseInt(command[0]);
     if(i<0||command[1].isEmpty()){error(Lang.t("Quick: проверь имя и текст","Quick · check name and text"));return;}
     speaker=map.get(i);draft=command[1];answer(new byte[]{0x7f,(byte)i});preview(0);return;
    }
   }
   if(e.text.codePointCount(0,e.text.length())>147||e.text.getBytes(StandardCharsets.UTF_8).length>234){draft=e.text;preview(0);return;}
   fragments(0x44,0,1,e.text);
  }
  void fragments(int kind,int index,int count,String line)throws Exception{
   byte[] bytes=Protocol.utf8(line,234);int total=Math.max(1,(bytes.length+77)/78);
   for(int i=0;i<total;i++){int n=Math.min(78,bytes.length-i*78);answer(ByteBuffer.allocate(5+n).put((byte)kind).put((byte)index).put((byte)count).put((byte)i).put((byte)total).put(bytes,i*78,n).array());}
  }

  void showMessage(int index,int page)throws Exception{
   if(history==null||index>=history.length){error(Lang.t("Обнови историю","Refresh history"));return;}
   if(paged){
    String line=history[index];
    int kind=0;
    if(historyPeer!=null&&historyPeer.peer!=null){
     String[] fields=MediaData.unpack(line);line=fields[2];
     kind=fields[1].equals("photo")?64:fields[1].equals("voice")?128:0;
    }
    line=MediaData.clean(line);
    List<String> pages=Reader.pages(line);
    if(page>=pages.size()||pages.size()>65535){error(Lang.t("Открой текст заново","Reopen text"));return;}
    for(byte[] packet:MediaData.pages(pages,index,history.length,page,full,kind))answer(packet);
    return;
   }
   String s=history[index].replaceAll("[\\p{Cntrl}]+"," ").trim();
   if(s.codePointCount(0,s.length())>147)s=s.substring(0,s.offsetByCodePoints(0,144))+"...";
   if(s.getBytes(StandardCharsets.UTF_8).length>234)s=new String(Protocol.utf8(s,231),StandardCharsets.UTF_8)+"...";
   fragments(0x31,index,history.length,s);
  }
  void read(byte[] data)throws Exception{
   ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));int i=data[5]&255;
   if(c==null||(i>11&&i<253)||job!=null){error(Lang.t("Обнови список","Refresh list"));return;}
   editId=0;feed=data[0]==0x72&&i>=253&&c.peer!=null;
   full=data[0]==0x36;paged=data[0]==0x33||data[0]==0x72||full;
   int page=paged?((data[6]&255)|((data[7]&255)<<8)):0;
   if(c.peer==null){history=new String[]{c.chat.text};showMessage(0,page);history=null;return;}
   if(!ChatProvider.selected(c.peer.id)){error(Lang.t("Открой exteraGram","Open exteraGram"));return;}
   if(i!=255){
    if(historyPeer!=c||history==null||SystemClock.elapsedRealtime()-loadedAt>900000){error(Lang.t("Открой чат заново","Reopen chat"));return;}
    loadedAt=SystemClock.elapsedRealtime();
    if(i==254||i==253){
     int k=block+(i==254?1:-1);
     if(k<0){blocks.clear();history=null;job=ChatProvider.post(c.peer.id,"read","");if(job==null)error(Lang.t("Проверь плагин","Check plugin"));return;}
     if(k<blocks.size()){block=k;history=blocks.get(k);showBlock(i==253);return;}
     int offset=messageId(c,history.length-1);
     if(offset<=0){error(Lang.t("Обнови плагин","Update plugin"));return;}
     job=ChatProvider.post(c.peer.id,"read",String.valueOf(offset));if(job==null)error(Lang.t("Проверь плагин","Check plugin"));return;
    }
    showMessage(i,page);return;
   }
   blocks.clear();block=0;historyPeer=c;history=null;job=ChatProvider.post(c.peer.id,"read","");
   if(job==null)error(Lang.t("Проверь плагин","Check plugin"));
  }
  void list()throws Exception{recording=null;cancelMedia();edit=null;draft="";approved=false;speaker=null;
   stopVoice();ChatProvider.cancel();job=null;history=null;historyPeer=null;blocks.clear();seen.clear();map.clear();
   if(plugin){for(ChatProvider.Peer p:ChatProvider.peers()){map.add(new ChatId(unique(),null,p));seen.put(p.id,p.top);}}
   else for(TelegramNotifications.Chat n:TelegramNotifications.chats())map.add(new ChatId(unique(),n,null));
   if(plugin)map.sort((a,b)->Boolean.compare(favorite(b.peer.id),favorite(a.peer.id)));
   editId=0;partial=null;power=-1;config();
   chatsCount=map.size();
   answer(new byte[]{0x13,(byte)(plugin?(ChatProvider.locked?3:2):(TelegramNotifications.instance!=null?1:0)),(byte)map.size()});
   retention();
   for(int i=0;i<map.size();i++){
    ChatId c=map.get(i);String title=c.peer==null?c.chat.title:c.peer.title;
    byte[] t=Protocol.utf8(MediaData.clean(title),38),m=Protocol.utf8(MediaData.clean(c.peer==null?c.chat.text:c.peer.preview.isEmpty()||obsolete(c.peer)?"exteraGram":c.peer.preview),43);
    answer(ByteBuffer.allocate(7+t.length+m.length).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x11).put((byte)i).putInt(c.id).put((byte)t.length).put(t).put(m).array());
   }
   for(ChatId c:map)if(c.peer!=null)meta(c,c.peer);
   answer(new byte[]{0x5f});report(Lang.t("Связь активна · чатов: ","Connected · chats ")+map.size());
  }
  int unique(){int id;do{id=rng.nextInt();}while(id==0||find(id)!=null);return id;}
  void ack(int result)throws Exception{if(result==3)log25(Lang.t("Отправка не подтверждена. Проверь чат и соединение перед повтором.","Unconfirmed. Check chat before retrying."));answer(new byte[]{0x21,(byte)result});report(result==4?Lang.t("Отправлено","Sent"):result==0?Lang.t("Ответ передан exteraGram","Passed to exteraGram"):Lang.t("Проверь чат на телефоне","Check chat on phone"));}
  ChatId find(int id){for(ChatId ch:map)if(ch.id==id)return ch;return null;}
  void part(byte[] d)throws Exception{int id=ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).getInt(1),index=d[5]&255,total=d[6]&255;if(total<1||total>3||index>=total||d.length-7>78||find(id)==null){partial=null;answer(new byte[]{0x21,3});return;}int target=d[0]==0x76?editId:d[0]==0x23?reply:0;
  if(index==0){partKind=d[0];partTarget=target;partial=new ByteArrayOutputStream(234);partId=id;partTotal=total;partNext=0;partTime=SystemClock.elapsedRealtime();}if(partial==null||partKind!=d[0]||partTarget!=target||partId!=id||partTotal!=total||partNext!=index||SystemClock.elapsedRealtime()-partTime>15000){partial=null;answer(new byte[]{0x21,3});return;}partial.write(d,7,d.length-7);partNext++;if(partNext!=total)return;byte[] text=partial.toByteArray();partial=null;String str;try{str=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(text)).toString();}catch(CharacterCodingException e){answer(new byte[]{0x21,3});return;}ChatId ch=find(id);if(str.trim().isEmpty()||text.length>234||ch==null){answer(new byte[]{0x21,3});return;}if(ch.peer!=null){if(job!=null){ack(3);return;}boolean changing=partKind==0x76;
  if(changing&&(editId<=0||str.codePointCount(0,str.length())>147)){error(Lang.t("Проверь правку","Check edit"));return;}
  job=ChatProvider.post(ch.peer.id,changing?"edit":"send",str,partTarget);
  editId=0;if(job==null)ack(3);}else {int status=TelegramNotifications.send(ch.chat,str);if(status==0)Usage.add(BridgeService.this,"sent",1);ack(status);}}
 }
 static final class ChatId{int read;boolean typing;long signal;int unread=-1;String photo="";boolean held;final int id;final TelegramNotifications.Chat chat;final ChatProvider.Peer peer;
  ChatId(int i,TelegramNotifications.Chat c,ChatProvider.Peer p){id=i;chat=c;peer=p;}}
}

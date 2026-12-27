package ru.wristgram.bridge;
import android.annotation.SuppressLint;import android.app.*;import android.bluetooth.*;import android.content.*;import android.os.*;import java.nio.*;import java.nio.charset.*;import java.io.*;import java.security.*;import java.util.*;
@SuppressLint("MissingPermission") public class BridgeService extends Service {
 static volatile String status="Мост выключен";static volatile boolean running=false;static volatile int chatsCount=0;private volatile Thread worker;private volatile Ble current;private volatile boolean stop;private final SecureRandom rng=new SecureRandom();private static final String CHANNEL="wristgram_bridge";
 static volatile boolean plugin=true,ready=false,installing=false;
 static volatile String installStatus="";
 private static final java.util.concurrent.atomic.AtomicInteger requested=new java.util.concurrent.atomic.AtomicInteger();
 static boolean requestInstall(){return queue(1);}
 static boolean queue(int op){return running&&ready&&!installing&&!Voice.busy.get()&&requested.compareAndSet(0,op);}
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
  try{installStatus="Проверяю загрузчик";report(installStatus);
   if(op==2||op==3){
    installStatus=WatchInstall.loader(b::request,asset("mic.bin"),asset("stock.bin"),op==3,p->{
     if(p!=shown[0]){shown[0]=p;installStatus=(op==3?"Возврат FMC":"Микрофон CMF")+" · "+p+"% · не отключай часы";if(p%10==0)report(installStatus);}
    });return;
   }
   int slot=WatchInstall.install(b::request,personalized(this),p->{if(p!=shown[0]){shown[0]=p;installStatus="Установка CmfGram · "+p+"%";if(p%10==0)report(installStatus);}});
   installStatus="Установлено, слот "+slot+". Открой CmfGram на часах";
  }catch(Exception e){installStatus="Установка: "+safe(e);}
  finally{installing=false;report(installStatus);}
 }
 private volatile boolean voiceEnabled;private volatile Voice voice;private String address;
 static synchronized String seed(Context c){SharedPreferences p=c.getSharedPreferences("bridge",MODE_PRIVATE);String seed=p.getString("seed2",null);if(seed==null){seed=Pairing.seed();p.edit().remove("code").putString("seed2",seed).putString("pin2",Pairing.pin()).commit();}return seed;}
 static String pin(Context c){seed(c);return c.getSharedPreferences("bridge",MODE_PRIVATE).getString("pin2","");}
 static String getCode(Context c){return seed(c)+pin(c);}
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
 private void stopVoice(){edit=null;Voice old=voice;voice=null;if(old!=null)old.cancel();}
 @Override public IBinder onBind(Intent intent){return null;}
 private Notification notification(){NotificationManager n=getSystemService(NotificationManager.class);n.createNotificationChannel(new NotificationChannel(CHANNEL,"Bluetooth-мост CmfGram",NotificationManager.IMPORTANCE_LOW));PendingIntent pi=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);PendingIntent stopPi=PendingIntent.getService(this,1,new Intent(this,BridgeService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle("CmfGram").setContentText(status).setContentIntent(pi).addAction(new Notification.Action.Builder(null,"Остановить",stopPi).build()).setOngoing(true).build();}
 private void report(String s){status=s;GramWidget.refresh(this);if(running)getSystemService(NotificationManager.class).notify(5,notification());}
 @Override public int onStartCommand(Intent intent,int flags,int startId){if(intent==null||"STOP".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}if(worker!=null)return START_NOT_STICKY;String addr=intent.getStringExtra("address");if(addr==null){stopSelf();return START_NOT_STICKY;}stop=false;address=addr;
 SharedPreferences prefs=getSharedPreferences("bridge",MODE_PRIVATE);
 plugin=prefs.getBoolean("plugin",true);
 voiceEnabled=prefs.getBoolean("voice",false)&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
 live=this;running=true;status="Подключаюсь к часам";int type=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
 try{startForeground(5,notification(),type|(voiceEnabled?android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0));}
 catch(SecurityException ex){voiceEnabled=false;startForeground(5,notification(),type);report("Перезапусти мост с открытым приложением для диктовки");}worker=new Thread(()->run(addr),"wristgram-ble");worker.start();return START_NOT_STICKY;}
 private void run(String address){while(!stop){try{BluetoothManager bm=getSystemService(BluetoothManager.class);BluetoothDevice d=bm.getAdapter().getRemoteDevice(address);report("1/3 · Подключение GATT");try(Ble b=new Ble(this,d)){current=b;b.connect();report("2/3 · Сервисы найдены, FMC PING");b.register();ready=true;report("3/3 · BLE готов. Открой CmfGram на часах");Session app=new Session(b,getCode(this));long ping=SystemClock.elapsedRealtime();while(!stop&&b.connected()){int op=requested.getAndSet(0);if(op!=0){app.reset();install(b,op);ping=SystemClock.elapsedRealtime();continue;}Voice currentVoice=voice;
 boolean stream=currentVoice!=null&&currentVoice.watchMic;
 b.streaming(stream);
 long cycle=stream?40:650;
 long left=cycle-(SystemClock.elapsedRealtime()-ping);
 if(left<=0){ping=SystemClock.elapsedRealtime();b.ping();}
 Ble.Message msg=b.poll(Math.max(1,Math.min(stream?8:150,left)));app.tick();if(msg!=null){try{app.receive(msg);}catch(GeneralSecurityException|IllegalArgumentException ex){report("Неверный пакет: данные отклонены");}catch(Exception ex){if(!b.connected())throw ex;report("Ошибка обмена: "+safe(ex));app.reset();}}}}catch(Exception ex){if(!stop)report("Повтор подключения: "+safe(ex));}finally{ready=false;edit=null;requested.set(0);current=null;stopVoice();ChatProvider.cancel();GramWidget.refresh(this);}if(!stop)Thread.sleep(3500);}catch(InterruptedException ex){break;}catch(Exception ex){if(!stop){report("Ошибка: "+safe(ex));try{Thread.sleep(3500);}catch(InterruptedException e){break;}}}}}
 private static String safe(Exception e){String m=e.getMessage();return m==null?e.getClass().getSimpleName():m.substring(0,Math.min(m.length(),120));}
 @Override public void onDestroy(){if(live==this)live=null;stop=true;running=false;ready=false;requested.set(0);stopVoice();ChatProvider.clear();chatsCount=0;Ble b=current;if(b!=null)b.close();Thread w=worker;if(w!=null)w.interrupt();worker=null;status="Мост выключен";GramWidget.refresh(this);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
 static final class Edit{final String text,peer;volatile String changed;Edit(String t,String p){text=t;peer=p;}}
 static volatile Edit edit;
 // Text only. Pending long dictation stays in the service across GATT reconnects.
 private String savedText="",savedPeer="";private long savedUntil;
 boolean saved(String key){return !savedText.isEmpty()&&savedPeer.equals(key)&&SystemClock.elapsedRealtime()<savedUntil;}
 void drop(){savedText="";savedPeer="";savedUntil=0;}
 final class Session {
  void stash(){
   if(speaker!=null&&speaker.peer!=null&&!draft.isEmpty()&&!approved){savedPeer=speaker.peer.id;savedText=draft;savedUntil=SystemClock.elapsedRealtime()+1800000;}
  }
  void meta(ChatId c,ChatProvider.Peer peer)throws Exception{
    if(c.unread==peer.unread&&c.photo.equals(peer.face)&&c.held==saved(peer.id))return;
    c.photo=peer.face;c.unread=peer.unread;c.held=saved(peer.id);
    answer(Extras.meta(c.id,Extras.alias(seed(BridgeService.this),peer.id),c.unread,c.held,Extras.pack(c.photo)));
  }

  final SharedPreferences settings=getSharedPreferences("bridge",0);
  final ArrayList<String[]> blocks=new ArrayList<>();int block,reply;long scan;
  final HashMap<String,Integer> seen=new HashMap<>();
  int messageId(ChatId c,int i){
   if(i==255)return 0;
   if(c==null||historyPeer!=c||history==null||i>=history.length||c.peer==null)return -1;
   try{int v=Integer.parseInt(history[i].split("[|]",2)[0]);return v>0?v:-1;}catch(Exception e){return -1;}
  }
  void updates()throws Exception{
   long now=SystemClock.elapsedRealtime();if(!plugin||now-scan<950)return;scan=now;
   for(ChatProvider.Peer p:ChatProvider.peers()){
    if(voice==null)for(ChatId c:map)if(c.peer!=null&&c.peer.id.equals(p.id))meta(c,p);
    if(p.top<=0)continue;
    Integer old=seen.put(p.id,p.top);
    if(old==null||p.top<=old||!p.incoming||!settings.getBoolean("live",true))continue;
    for(ChatId c:map)if(c.peer!=null&&c.peer.id.equals(p.id)){
     byte[] t=Protocol.utf8(p.preview,76);
     boolean buzz=settings.getBoolean("buzz",true)&&getSystemService(NotificationManager.class).getCurrentInterruptionFilter()==NotificationManager.INTERRUPTION_FILTER_ALL;
     answer(ByteBuffer.allocate(6+t.length).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x55).putInt(c.id).put((byte)(buzz?1:0)).put(t).array());
    }
   }
  }
  final Ble ble;final byte[] kw,kp;long epoch;byte[] salt;int slot=-1,rx,tx;boolean authenticated;List<ChatId> map=new ArrayList<>();ByteArrayOutputStream partial;int partId,partTotal,partNext;long partTime;
  Session(Ble b,String code)throws Exception{ble=b;kw=Protocol.key(code,(byte)'W');kp=Protocol.key(code,(byte)'P');}
  ChatProvider.Job job; ChatId historyPeer; String[] history; long loadedAt; boolean paged;
  ChatId speaker; String draft="";int end;boolean approved;
  void preview(int page)throws Exception{
   if(speaker==null||draft.isEmpty()||approved||(speaker.peer!=null&&!ChatProvider.selected(speaker.peer.id))){error("Проверь чат");return;}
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
   if(code!=0){ack(code);return;}
   if(speaker!=null&&speaker.peer!=null&&saved(speaker.peer.id))drop();
   draft=draft.substring(end).trim();
   if(draft.isEmpty())ack(0);else preview(0);
  }
  void reset(){edit=null;draft="";speaker=null;approved=false;stopVoice();ChatProvider.cancel();job=null;history=null;historyPeer=null;salt=null;slot=-1;rx=tx=0;authenticated=false;map.clear();partial=null;chatsCount=0;}
  void answer(byte[] p)throws Exception{if(slot<0||salt==null||tx==Integer.MAX_VALUE)throw new IllegalStateException("Нет сессии");ble.send(slot,Protocol.seal(kp,(byte)'P',epoch,salt,++tx,p));}
  void receive(Ble.Message msg)throws Exception{byte[] p=msg.data;if(Protocol.hello(p)){reset();slot=msg.slot;epoch=Protocol.epoch(p);salt=new byte[8];rng.nextBytes(salt);answer(new byte[]{1});report("Ожидаю подтверждение кода с часов");return;}if(salt==null||slot!=msg.slot)return;byte[] data=Protocol.open(kw,(byte)'W',epoch,salt,rx,p);if(data==null)return;rx=Protocol.counter(p);if(!authenticated){if(data.length!=1||data[0]!=0x10)return;authenticated=true;report("Часы авторизованы · защищённый обмен");}if(data.length==1&&data[0]==0x10){partial=null;list();}
   else if(data[0]==0x20&&data.length>=8){if(data[5]==0)reply=0;part(data);}
   else if(data[0]==0x23&&data.length>=9){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    int q=messageId(c,data[data.length-1]&255);
    if(q<=0){ack(3);return;}reply=q;part(Arrays.copyOf(data,data.length-1));
   }
   else if(data[0]==0x62&&data.length==7){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    int q=messageId(c,data[5]&255),i=data[6]&255;
    if(q<=0||i>=Extras.EMOJI.length||job!=null||SystemClock.elapsedRealtime()-loadedAt>900000){answer(new byte[]{0x62,1});return;}
    job=ChatProvider.post(c.peer.id,"react",Extras.EMOJI[i],q);
    if(job==null)answer(new byte[]{0x62,1});
   }
   else if(data[0]==0x63&&data.length==5){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c==null||c.peer==null||!saved(c.peer.id)||!ChatProvider.selected(c.peer.id)||job!=null){error("Черновик недоступен");return;}
    speaker=c;draft=savedText;approved=false;reply=0;preview(0);
   }
   else if(data[0]==0x56&&(data.length==2||data.length==6)){
    ChatId c=data.length==6?find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(2)):null;
    String prefix=c!=null&&c.peer!=null?"quick."+c.peer.id+".":"q";
    int i=data[1]&255;if(i<4){byte[] t=Protocol.utf8(settings.getString(prefix+i,settings.getString("q"+i,Speech.DEFAULT[i])),78);answer(ByteBuffer.allocate(2+t.length).put((byte)0x56).put((byte)i).put(t).array());}
   }
   else if(data[0]==0x57){answer(new byte[]{0x57});}
   else if(data[0]==0x59){if(speaker!=null&&speaker.peer!=null&&!draft.isEmpty()&&!approved&&ChatProvider.selected(speaker.peer.id))edit=new Edit(draft,speaker.peer.id);else error("Открой exteraGram");}
   else if((data[0]==0x30&&data.length==6)||(data[0]==0x33&&data.length==8))read(data);
   else if(data[0]==0x40){error("Обнови часы");}
   else if(data[0]==0x46&&voice!=null){voice.beat();answer(new byte[]{0x46});}
   else if(data[0]==0x48&&data.length==3){preview((data[1]&255)|((data[2]&255)<<8));}
   else if(data[0]==0x49&&data.length==5){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c==null||c!=speaker||approved||job!=null||draft.isEmpty()||end<=0){ack(3);return;}
    approved=true;String part=draft.substring(0,end);
    if(c.peer==null)advance(TelegramNotifications.send(c.chat,part));
    else{job=ChatProvider.post(c.peer.id,"send",part,reply);if(job==null)advance(3);}
   }
   else if(data[0]==0x45&&(data.length==5||data.length==6||(data.length==7&&data[6]==3))){
    ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
    if(c==null||(c.peer!=null&&!ChatProvider.selected(c.peer.id))){error("Выбери чат заново");return;}
    if(!voiceEnabled){error("Включи голос в APK");return;}
    if(voice!=null){error("Микрофон занят");return;}
    if(data.length<7&&Voice.WATCH.equals(Voice.selected(BridgeService.this))){error("Обнови CmfGram часов");return;}
    reply=messageId(c,data.length>=6?data[5]&255:255);if(reply<0){error("Выбери сообщение");return;}
    speaker=c;draft="";approved=false;voice=new Voice(BridgeService.this,address);voice.beat();voice.start();report("Запуск диктовки");
   }else if(voice!=null&&voice.watchMic&&(data[0]==0x61||data[0]==0x41)){voice.feed(data);}
   else if(data[0]==0x41&&voice!=null){voice.finish();}
   else if(data[0]==0x42){if(speaker!=null&&speaker.peer!=null&&!draft.isEmpty()&&saved(speaker.peer.id))drop();edit=null;stopVoice();draft="";speaker=null;report("Диктовка отменена");}
  }
  void error(String msg)throws Exception{
   byte[] t=Protocol.utf8(msg,80);answer(ByteBuffer.allocate(1+t.length).put((byte)0x4f).put(t).array());
  }
  void tick()throws Exception{
   if(!authenticated)return;
   if(!savedText.isEmpty()&&(SystemClock.elapsedRealtime()>=savedUntil||ChatProvider.locked||(ChatProvider.online()&&!ChatProvider.selected(savedPeer))))drop();
   GramWidget.refresh(BridgeService.this);
   if(plugin&&!map.isEmpty()&&(ChatProvider.locked||!ChatProvider.online()||map.stream().anyMatch(c->c.peer!=null&&!ChatProvider.selected(c.peer.id)))){answer(new byte[]{0x5c});list();return;}
   if(plugin&&map.isEmpty()&&!ChatProvider.peers().isEmpty()){list();return;}
   updates();
   Edit ed=edit;if(ed!=null&&ed.changed!=null&&speaker!=null&&speaker.peer!=null&&ed.peer.equals(speaker.peer.id)){edit=null;draft=ed.changed;preview(0);}

   if(job!=null){
    ChatProvider.Job j=ChatProvider.collect(job);
    if(j!=null){job=null;
     if(j.op.equals("read")){
      if(!j.ok||j.messages.length==0){if(j.ok&&history!=null){answer(new byte[]{0x5a});return;}error("Нет истории. Проверь плагин");return;}
      blocks.add(j.messages);block=blocks.size()-1;history=j.messages;loadedAt=SystemClock.elapsedRealtime();showMessage(0,0);
     }else if(j.op.equals("react")){answer(new byte[]{0x62,(byte)(j.ok?0:1)});}
     else if(approved)advance(j.ok?0:3);else ack(j.ok?0:3);
    }
   }
   Voice v=voice;if(v==null)return;
   Voice.Event e=v.poll();if(e==null)return;
   if(e.code==1){answer(new byte[]{0x43,(byte)(v.watchMic?2:v.phone?1:0)});report(v.watchMic?"Диктовка · напрямую с CMF":v.phone?"Диктовка · микрофон телефона":"Диктовка · Bluetooth");return;}
   voice=null;report("Диктовка завершена");
   if(e.code==2){error(e.text);return;}
   if(e.text.codePointCount(0,e.text.length())>147||e.text.getBytes(StandardCharsets.UTF_8).length>234){draft=e.text;preview(0);return;}
   fragments(0x44,0,1,e.text);
  }
  void fragments(int kind,int index,int count,String line)throws Exception{
   byte[] bytes=Protocol.utf8(line,234);int total=Math.max(1,(bytes.length+77)/78);
   for(int i=0;i<total;i++){int n=Math.min(78,bytes.length-i*78);answer(ByteBuffer.allocate(5+n).put((byte)kind).put((byte)index).put((byte)count).put((byte)i).put((byte)total).put(bytes,i*78,n).array());}
  }

  void showMessage(int index,int page)throws Exception{
   if(history==null||index>=history.length){error("Обнови историю");return;}
   if(paged){
    String line=history[index];
    if(historyPeer!=null&&historyPeer.peer!=null)line=line.replaceFirst("^[0-9]+[|]","");
    List<String> pages=Reader.pages(line);
    if(page>=pages.size()||pages.size()>65535){error("Открой текст заново");return;}
    for(byte[] packet:Reader.frames(pages,index,history.length,page))answer(packet);
    return;
   }
   String s=history[index].replaceAll("[\\p{Cntrl}]+"," ").trim();
   if(s.codePointCount(0,s.length())>147)s=s.substring(0,s.offsetByCodePoints(0,144))+"...";
   if(s.getBytes(StandardCharsets.UTF_8).length>234)s=new String(Protocol.utf8(s,231),StandardCharsets.UTF_8)+"...";
   fragments(0x31,index,history.length,s);
  }
  void read(byte[] data)throws Exception{
   ChatId c=find(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(1));int i=data[5]&255;
   if(c==null||(i>11&&i<253)||job!=null){error("Обнови список");return;}
   paged=data[0]==0x33;
   int page=paged?((data[6]&255)|((data[7]&255)<<8)):0;
   if(c.peer==null){history=new String[]{c.chat.text};showMessage(0,page);history=null;return;}
   if(!ChatProvider.selected(c.peer.id)){error("Открой exteraGram");return;}
   if(i!=255){
    if(historyPeer!=c||history==null||SystemClock.elapsedRealtime()-loadedAt>900000){error("Открой чат заново");return;}
    loadedAt=SystemClock.elapsedRealtime();
    if(i==254||i==253){
     int k=block+(i==254?1:-1);
     if(k<0){blocks.clear();history=null;job=ChatProvider.post(c.peer.id,"read","");if(job==null)error("Проверь плагин");return;}
     if(k<blocks.size()){block=k;history=blocks.get(k);showMessage(i==253?history.length-1:0,0);return;}
     int offset=messageId(c,history.length-1);
     if(offset<=0){error("Обнови плагин");return;}
     job=ChatProvider.post(c.peer.id,"read",String.valueOf(offset));if(job==null)error("Проверь плагин");return;
    }
    showMessage(i,page);return;
   }
   blocks.clear();block=0;historyPeer=c;history=null;job=ChatProvider.post(c.peer.id,"read","");
   if(job==null)error("Проверь плагин");
  }
  void list()throws Exception{edit=null;draft="";approved=false;speaker=null;
   stopVoice();ChatProvider.cancel();job=null;history=null;historyPeer=null;blocks.clear();seen.clear();map.clear();
   if(plugin){for(ChatProvider.Peer p:ChatProvider.peers()){map.add(new ChatId(unique(),null,p));seen.put(p.id,p.top);}}
   else for(TelegramNotifications.Chat n:TelegramNotifications.chats())map.add(new ChatId(unique(),n,null));
   chatsCount=map.size();
   answer(new byte[]{0x13,(byte)(plugin?(ChatProvider.locked?3:2):(TelegramNotifications.instance!=null?1:0)),(byte)map.size()});
   for(int i=0;i<map.size();i++){
    ChatId c=map.get(i);String title=c.peer==null?c.chat.title:c.peer.title;
    byte[] t=Protocol.utf8(title,38),m=Protocol.utf8(c.peer==null?c.chat.text:c.peer.preview.isEmpty()?"exteraGram":c.peer.preview,43);
    answer(ByteBuffer.allocate(7+t.length+m.length).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x11).put((byte)i).putInt(c.id).put((byte)t.length).put(t).put(m).array());
   }
   for(ChatId c:map)if(c.peer!=null)meta(c,c.peer);
   report("Связь активна · чатов: "+map.size());
  }
  int unique(){int id;do{id=rng.nextInt();}while(id==0||find(id)!=null);return id;}
  void ack(int result)throws Exception{answer(new byte[]{0x21,(byte)result});report(result==0?"Ответ передан exteraGram":"Проверь чат на телефоне");}
  ChatId find(int id){for(ChatId ch:map)if(ch.id==id)return ch;return null;}
  void part(byte[] d)throws Exception{int id=ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).getInt(1),index=d[5]&255,total=d[6]&255;if(total<1||total>3||index>=total||d.length-7>78||find(id)==null){partial=null;answer(new byte[]{0x21,3});return;}if(index==0){partial=new ByteArrayOutputStream(234);partId=id;partTotal=total;partNext=0;partTime=SystemClock.elapsedRealtime();}if(partial==null||partId!=id||partTotal!=total||partNext!=index||SystemClock.elapsedRealtime()-partTime>15000){partial=null;answer(new byte[]{0x21,3});return;}partial.write(d,7,d.length-7);partNext++;if(partNext!=total)return;byte[] text=partial.toByteArray();partial=null;String str;try{str=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(text)).toString();}catch(CharacterCodingException e){answer(new byte[]{0x21,3});return;}ChatId ch=find(id);if(str.trim().isEmpty()||text.length>234||ch==null){answer(new byte[]{0x21,3});return;}if(ch.peer!=null){if(job!=null){ack(3);return;}job=ChatProvider.post(ch.peer.id,"send",str,reply);if(job==null)ack(3);}else ack(TelegramNotifications.send(ch.chat,str));}
 }
 static final class ChatId{int unread=-1;String photo="";boolean held;final int id;final TelegramNotifications.Chat chat;final ChatProvider.Peer peer;
  ChatId(int i,TelegramNotifications.Chat c,ChatProvider.Peer p){id=i;chat=c;peer=p;}}
}

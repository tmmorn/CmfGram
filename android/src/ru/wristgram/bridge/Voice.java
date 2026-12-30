package ru.wristgram.bridge;
import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.json.JSONObject;

/** Push-to-talk. No audio files. Only use the selected source. Built-in audio requires explicit opt-in. */
final class Voice {
 static final class Event {
  final int code;final String text;
  Event(int c,String s){code=c;text=s;}
 }
 boolean audio;byte[] note;
 private static volatile Model model;
 static final AtomicBoolean busy=new AtomicBoolean();
 static volatile String state=Lang.t("Ожидание диктовки","Waiting for dictation");
 private final Context ctx;
 private final String address;
 private final ConcurrentLinkedQueue<Event> events=new ConcurrentLinkedQueue<>();
 private volatile boolean cancelled,finish;
 private Thread worker;
 final String choice;final boolean phone,watchMic;
 static final String WATCH="cmf/direct";
 final java.util.concurrent.ArrayBlockingQueue<byte[]> frames=new java.util.concurrent.ArrayBlockingQueue<>(512);
 volatile boolean lost;
 volatile int source;
 private final java.util.concurrent.atomic.AtomicInteger peak=new java.util.concurrent.atomic.AtomicInteger();
 int takeLevel(){return peak.getAndSet(0);}
 void feed(byte[] b){if(watchMic&&!finish&&!cancelled&&!frames.offer(b))lost=true;}
 Voice(Context c,String a){ctx=c;address=a;choice=selected(c);watchMic=WATCH.equals(choice);phone=Route.PHONE.equals(choice);}
 String prompt(){return watchMic?Lang.t("Говори в часы","Speak to watch"):phone?Lang.t("Говори в телефон","Speak to phone"):Lang.t("Говори в Bluetooth-микрофон","Speak to Bluetooth mic");}
 void start(){if(!busy.compareAndSet(false,true)){emit(2,Lang.t("Микрофон занят","Mic busy"));return;}worker=new Thread(this::run,"CmfGram-voice");worker.start();}
 void cancel(){cancelled=true;finish=true;if(worker!=null)worker.interrupt();}
 volatile long pulse;
 void beat(){pulse=SystemClock.elapsedRealtime();}
 void finish(){finish=true;}
 Event poll(){return events.poll();}
 private void emit(int c,String s){if(!cancelled){if(c==2&&!s.equals(Lang.t("Микрофон занят","Mic busy")))state=s;events.offer(new Event(c,s));}}
 private static synchronized Model prepare(Context c)throws Exception {
  if(model!=null)return model;
  File root=new File(c.getFilesDir(),"speech");File ready=new File(root,"complete");
  if(!ready.exists()){
   root.mkdirs();
   try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(c.getAssets().open("ru.zip")))){
    byte[] b=new byte[65536]; ZipEntry e;
    while((e=zip.getNextEntry())!=null){
     if(e.isDirectory())continue;
     File f=new File(root,e.getName());
     if(!f.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException();
     f.getParentFile().mkdirs();
     try(OutputStream out=new BufferedOutputStream(new FileOutputStream(f))){
      int n;while((n=zip.read(b))!=-1)out.write(b,0,n);
     }
    }
   }
   if(!ready.createNewFile())throw new IOException();
  }
  model=new Model(new File(root,"vosk-model-small-ru-0.22").getAbsolutePath());return model;
 }
 static boolean callType(AudioDeviceInfo d){return d!=null&&(d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO||d.getType()==AudioDeviceInfo.TYPE_BLE_HEADSET);}
 static Route route(AudioDeviceInfo d){return !callType(d)?null:new Route(d.getId(),d.getType(),d.getAddress(),String.valueOf(d.getProductName()));}
 static List<Route> routes(Iterable<AudioDeviceInfo> devices){
  List<Route> rs=new ArrayList<>();for(AudioDeviceInfo d:devices){Route r=route(d);if(r!=null)rs.add(r);}return rs;
 }
 static List<Route> outputs(AudioManager am){return routes(am.getAvailableCommunicationDevices());}
 static String selected(Context c){return c.getSharedPreferences("bridge",0).getString("audioChoice","");}
 static String display(Route r){return (r.label.isEmpty()?"Bluetooth":r.label)+" · "+(r.type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO?"HFP":"LE Audio")+" #"+r.id;}
 private CallProfile profile;
 private boolean direct;
 private boolean verified(AudioRecord rec,AudioManager am,Route out,Route in){
  AudioDeviceInfo actual=rec.getRoutedDevice();
  if(actual==null||am.getMode()==AudioManager.MODE_IN_CALL)return false;
  if(phone)return actual.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC;
  if(in==null||!in.samePort(route(actual)))return false;
  if(direct)return true;
  return profile!=null ? profile.active() : out.samePort(route(am.getCommunicationDevice()));
 }
 private void run(){
  AudioManager am=ctx.getSystemService(AudioManager.class);AudioRecord record=null;
  AudioFocusRequest focus=null;boolean mode=false,routed=false;Recognizer recognizer=null,spotter=null;LocalSpeech local=null;
  try{
   if(am.getMode()!=AudioManager.MODE_NORMAL){emit(2,Lang.t("Аудиоканал занят","Audio busy"));return;}
   state=Lang.t("Загружаю русскую модель","Loading speech model");
   boolean hot=!audio&&ctx.getSharedPreferences("bridge",0).getBoolean("hotstop",false);
   StopPhrase phrase=new StopPhrase(ctx.getSharedPreferences("bridge",0).getString("stopPhrase",StopPhrase.DEFAULT));
   if(hot)try{spotter=new Recognizer(prepare(ctx),16000f,phrase.grammar);}
   catch(Exception unsupported){spotter=new Recognizer(prepare(ctx),16000f);}
   if(audio){state=Lang.t("Аудиосообщение","Audio message");}
   else if(Tiny.choice(ctx)!=3){
    state=Tiny.choice(ctx)<2?"TinyASR · Telegram":"GigaAM v3";local=new LocalSpeech(ctx);
   }else recognizer=new Recognizer(prepare(ctx),16000f);
   if(cancelled)return;
   if(am.getMode()!=AudioManager.MODE_NORMAL){emit(2,Lang.t("Аудиоканал занят","Audio busy"));return;}
   AudioDeviceInfo input=null;Route mic=null,output=null;
   byte[] pcm=new byte[3200];String result="";
   if(!watchMic){
   long until;
   if(phone){
    state=Lang.t("Выбран микрофон телефона","Phone mic selected");
    for(AudioDeviceInfo d:am.getDevices(AudioManager.GET_DEVICES_INPUTS))
     if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){input=d;break;}
    if(input==null){emit(2,Lang.t("P1 · нет входа","P1 · no input"));return;}
   }else{
    state=Lang.t("Ищу аудиоканал часов","Finding watch audio");
    am.setMode(AudioManager.MODE_IN_COMMUNICATION);mode=true;
    String chosen=Route.pinFor(choice);
    AudioDeviceInfo device=null;
    until=SystemClock.elapsedRealtime()+1500;
    while(!cancelled&&device==null&&SystemClock.elapsedRealtime()<until){
     List<AudioDeviceInfo> available=am.getAvailableCommunicationDevices();
     output=Route.choose(routes(available),chosen,address);
     if(output!=null)for(AudioDeviceInfo d:available)if(output.id==d.getId()){device=d;break;}
     if(device==null)Thread.sleep(150);
    }
    if(cancelled)return;
    if(device!=null&&output!=null){
     state=Lang.t("Подключаю ","Connecting ")+display(output);
     routed=am.setCommunicationDevice(device);
     if(routed){
      until=SystemClock.elapsedRealtime()+6000;
      while(!cancelled&&!output.samePort(route(am.getCommunicationDevice()))&&SystemClock.elapsedRealtime()<until)Thread.sleep(100);
      if(!output.samePort(route(am.getCommunicationDevice()))){am.clearCommunicationDevice();routed=false;}
     }
    }
    if(cancelled)return;
    String fallback=null;
    if(!routed){
     state=Lang.t("Проверяю профиль звонков","Checking call profile");
     profile=new CallProfile(ctx);
     if(!profile.open()){emit(2,Lang.t("H1 · нет профиля","H1 · no profile"));return;}
     List<Route> hfp=profile.list();
     output=Route.choose(hfp,chosen,address);
     if(output==null){
      emit(2,hfp.isEmpty()&&outputs(am).isEmpty()?Lang.t("H2 · нет гарнитуры","H2 · no headset"):Lang.t("H4 · выбери часы","H4 · select watch"));return;
     }
     if(cancelled)return;
     state=Lang.t("Включаю звук через профиль звонков","Starting call audio");
     String fail=profile.start(am,output);
     if(fail!=null){
      if(!fail.startsWith("H7")&&!fail.startsWith("H8")){emit(2,fail);return;}
      // No off-call SCO channel. Look for an independent, matching Bluetooth recording source.
      fallback=fail.substring(0,2);direct=true;
      profile.endAudio();
      am.setMode(AudioManager.MODE_NORMAL);mode=false;
      // Some vendors publish a communication port only after VoIP focus is held.
      focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener(change->{if(change<0)lost=true;}).build();
      if(am.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
       state=Lang.t("Повторно подключаю канал звонков","Reconnecting audio");
       am.setMode(AudioManager.MODE_IN_COMMUNICATION);mode=true;
       until=SystemClock.elapsedRealtime()+3000;
       while(!cancelled&&!lost&&!routed&&SystemClock.elapsedRealtime()<until){
        for(AudioDeviceInfo d:am.getAvailableCommunicationDevices()){
         Route candidate=route(d);
         if(candidate!=null&&candidate.type==output.type&&!candidate.addr.isEmpty()&&candidate.addr.equals(output.addr)&&am.setCommunicationDevice(d)){
          routed=true;output=candidate;direct=false;profile.close();profile=null;break;
         }
        }
        if(!routed)Thread.sleep(120);
       }
       if(!routed){am.setMode(AudioManager.MODE_NORMAL);mode=false;}
      }
      state=Lang.t("Проверяю аудиовход часов","Checking watch input");
     }
    }
    if(cancelled)return;
    until=SystemClock.elapsedRealtime()+(direct?1400:3000);
    while(!cancelled&&input==null&&SystemClock.elapsedRealtime()<until){
     AudioDeviceInfo[] inputs=am.getDevices(AudioManager.GET_DEVICES_INPUTS);
     List<Route> sources=routes(Arrays.asList(inputs));
     mic=direct?Route.separateInput(output,profile.list(),sources)
        :Route.input(output,profile==null?outputs(am):profile.list(),sources,!chosen.isEmpty()||(profile!=null&&profile.active()));
     if(mic!=null)for(AudioDeviceInfo d:inputs)if(d.getId()==mic.id){input=d;break;}
     if(input==null)Thread.sleep(100);
    }
    if(input==null||mic==null){emit(2,direct?fallback+Lang.t(" · нет входа часов"," · no watch input"):Lang.t("H9 · нет входа часов","H9 · no watch input"));return;}
   }
   if(cancelled)return;
   if(finish){emit(2,Lang.t("Запись остановлена","Recording stopped"));return;}
   if(am.getMode()==AudioManager.MODE_IN_CALL){emit(2,Lang.t("Аудиоканал занят","Audio busy"));return;}
   int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
   record=new AudioRecord((direct||phone)?MediaRecorder.AudioSource.VOICE_RECOGNITION:MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(65536,min*4));
   if(!record.setPreferredDevice(input)&&(direct||profile==null)){emit(2,phone?Lang.t("P2 · вход недоступен","P2 · input unavailable"):Lang.t("H11 · вход отклонён","H11 · input rejected"));return;}
   if(cancelled)return;
   record.startRecording();
   until=SystemClock.elapsedRealtime()+1500;
   while(!cancelled&&!verified(record,am,output,mic)&&SystemClock.elapsedRealtime()<until)Thread.sleep(60);
   if(cancelled)return;
   if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING||!verified(record,am,output,mic)){emit(2,phone?Lang.t("P3 · вход изменён","P3 · input changed"):Lang.t("H10 · вход не CMF","H10 · input not CMF"));return;}
   // Throw away any buffered samples from the initial routing interval.
   for(int i=0;i<32&&!cancelled;i++){
    if(record.read(pcm,0,pcm.length,AudioRecord.READ_NON_BLOCKING)<=0)break;
   }
   if(cancelled)return;
   if(!verified(record,am,output,mic)){emit(2,phone?Lang.t("P3 · вход изменён","P3 · input changed"):Lang.t("H10 · вход не CMF","H10 · input not CMF"));return;}
   }
   source=watchMic?2:phone?1:output!=null&&output.watch()?3:0;
   WatchPcm decoder=new WatchPcm();
   if(pulse!=0)beat();state=prompt()+Lang.t(" · до нажатия Стоп"," · until Stop");emit(1,"");
   StringBuilder transcript=new StringBuilder();
   int remaining=0;boolean stopped=false;int samples=0;String before="";
   ByteArrayOutputStream raw=audio?new ByteArrayOutputStream():null;
   while(!cancelled){
    // Drain already buffered input on Stop, without waiting for fresh samples.
    if(!watchMic&&finish&&remaining++>=20)break;
    if(pulse!=0&&SystemClock.elapsedRealtime()-pulse>16000){emit(2,Lang.t("Связь потеряна","Connection lost"));return;}
    if(lost){emit(2,watchMic?Lang.t("M4 · Перегрузка BLE","M4 · BLE overload"):Lang.t("Канал занят","Channel busy"));return;}
    int n;
    if(watchMic){
     byte[] b=frames.poll(100,java.util.concurrent.TimeUnit.MILLISECONDS);
     if(b==null)continue;
     if(b[0]==0x41&&decoder.complete(b))break;
     n=decoder.decode(b,pcm);
     if(n<0){emit(2,Lang.t("M4 · Потеря звука BLE","M4 · BLE audio loss"));return;}
    }else{
    n=record.read(pcm,0,pcm.length,AudioRecord.READ_NON_BLOCKING);
    if(n==0){if(finish)break;Thread.sleep(10);continue;}
    if(n<0||!verified(record,am,output,mic)){emit(2,Lang.t("Микрофон отключён","Mic off"));return;}
    }
    if(!watchMic)peak.accumulateAndGet(MediaData.level(pcm,n),Math::max);
    if(audio){
     raw.write(pcm,0,n);
     if(raw.size()>=32000*90){emit(5,"");break;}
     continue;
    }
    if(local!=null)local.accept(pcm,n);else if(recognizer.acceptWaveForm(pcm,n)){
     result=new JSONObject(recognizer.getResult()).optString("text","").trim();
     if(!result.isEmpty())transcript.append(result).append('\n');
    }
    if(spotter!=null){
     boolean complete=spotter.acceptWaveForm(pcm,n);samples+=n;
     if(complete||samples>=3200){
      samples=0;
      String fragment=new JSONObject(complete?spotter.getResult():spotter.getPartialResult()).optString(complete?"text":"partial","");
      if(phrase.tail.matcher(before+" "+fragment).find()){stopped=true;emit(5,"");break;}
      if(complete)before=fragment;
     }
    }
   }
   if(cancelled)return;
   if(record!=null){record.stop();record.release();record=null;}
   if(audio){
    if(raw.size()<12800){emit(2,Lang.t("Запись короче 0,4 с","Audio too short"));return;}
    try{note=VoiceNote.encode(raw.toByteArray());emit(6,"");}
    catch(Exception ex){emit(2,Lang.t("Не удалось создать Opus","Opus encoder failed"));}
    return;
   }
   state=Lang.t("Распознаю речь","Recognizing speech");
   result=local!=null?local.finish():transcript.append(new JSONObject(recognizer.getFinalResult()).optString("text","")).toString().trim();
   android.content.SharedPreferences prefs=ctx.getSharedPreferences("bridge",0);
   if(stopped)result=phrase.tail.matcher(result).replaceFirst("").trim();
   if(prefs.getBoolean("correction",false))result=Extras.replace(result,prefs.getString("rules",Extras.RULES));
   if(result.isEmpty())emit(2,Lang.t("Речь не распознана","No speech detected"));else emit(3,(local==null||local.lang==null)&&ctx.getSharedPreferences("bridge",0).getBoolean("punct",true)?Speech.format(result):result);
  }catch(InterruptedException ignored){}catch(SecurityException ex){emit(2,Lang.t("Проверь разрешения","Check permissions"));}
  catch(IOException|LinkageError|OutOfMemoryError ex){emit(2,Lang.t("Проверь модель в APK","Check speech model"));}
  catch(Exception ex){emit(2,Lang.t("Ошибка аудио","Audio error"));}
  finally{
   if(record!=null){try{record.stop();}catch(Exception ignored){}record.release();}
   if(profile!=null)profile.close();
   if(routed)try{am.clearCommunicationDevice();}catch(Exception ignored){}
   if(mode)try{am.setMode(AudioManager.MODE_NORMAL);}catch(Exception ignored){}
   if(focus!=null)try{am.abandonAudioFocusRequest(focus);}catch(Exception ignored){}
   frames.clear();if(spotter!=null)spotter.close();if(local!=null)local.close();if(recognizer!=null)recognizer.close();
   if(cancelled||state.startsWith(Lang.t("Говори","Speak"))||state.equals(Lang.t("Распознаю речь","Recognizing speech")))state=Lang.t("Ожидание диктовки","Waiting for dictation");busy.set(false);
  }
 }
}

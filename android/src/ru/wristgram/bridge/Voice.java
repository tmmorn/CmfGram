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
 private static volatile Model model;
 static final AtomicBoolean busy=new AtomicBoolean();
 static volatile String state="Ожидание диктовки";
 private final Context ctx;
 private final String address;
 private final ConcurrentLinkedQueue<Event> events=new ConcurrentLinkedQueue<>();
 private volatile boolean cancelled,finish;
 private Thread worker;
 final String choice;final boolean phone,watchMic;
 static final String WATCH="cmf/direct";
 final java.util.concurrent.ArrayBlockingQueue<byte[]> frames=new java.util.concurrent.ArrayBlockingQueue<>(512);
 volatile boolean lost;
 void feed(byte[] b){if(watchMic&&!finish&&!cancelled&&!frames.offer(b))lost=true;}
 Voice(Context c,String a){ctx=c;address=a;choice=selected(c);watchMic=WATCH.equals(choice);phone=Route.PHONE.equals(choice);}
 String prompt(){return watchMic?"Говори в часы":phone?"Говори в телефон":"Говори в Bluetooth-микрофон";}
 void start(){if(!busy.compareAndSet(false,true)){emit(2,"Микрофон занят");return;}worker=new Thread(this::run,"CmfGram-voice");worker.start();}
 void cancel(){cancelled=true;finish=true;if(worker!=null)worker.interrupt();}
 volatile long pulse;
 void beat(){pulse=SystemClock.elapsedRealtime();}
 void finish(){finish=true;}
 Event poll(){return events.poll();}
 private void emit(int c,String s){if(!cancelled){if(c==2&&!s.equals("Микрофон занят"))state=s;events.offer(new Event(c,s));}}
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
  AudioFocusRequest focus=null;boolean mode=false,routed=false;Recognizer recognizer=null;LocalSpeech local=null;
  try{
   if(am.getMode()!=AudioManager.MODE_NORMAL){emit(2,"Аудиоканал занят");return;}
   state="Загружаю русскую модель";
   if(ctx.getSharedPreferences("bridge",0).getBoolean("giga",true)){
    state="Загружаю GigaAM v3";LocalSpeech.load(ctx);local=new LocalSpeech();
   }else recognizer=new Recognizer(prepare(ctx),16000f);
   if(cancelled)return;
   if(am.getMode()!=AudioManager.MODE_NORMAL){emit(2,"Аудиоканал занят");return;}
   AudioDeviceInfo input=null;Route mic=null,output=null;
   byte[] pcm=new byte[3200];String result="";
   if(!watchMic){
   long until;
   if(phone){
    state="Выбран микрофон телефона";
    for(AudioDeviceInfo d:am.getDevices(AudioManager.GET_DEVICES_INPUTS))
     if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){input=d;break;}
    if(input==null){emit(2,"P1 · нет входа");return;}
   }else{
    state="Ищу аудиоканал часов";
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
     state="Подключаю "+display(output);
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
     state="Проверяю профиль звонков";
     profile=new CallProfile(ctx);
     if(!profile.open()){emit(2,"H1 · нет профиля");return;}
     List<Route> hfp=profile.list();
     output=Route.choose(hfp,chosen,address);
     if(output==null){
      emit(2,hfp.isEmpty()&&outputs(am).isEmpty()?"H2 · нет гарнитуры":"H4 · выбери часы");return;
     }
     if(cancelled)return;
     state="Включаю звук через профиль звонков";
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
       state="Повторно подключаю канал звонков";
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
      state="Проверяю аудиовход часов";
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
    if(input==null||mic==null){emit(2,direct?fallback+" · нет входа часов":"H9 · нет входа часов");return;}
   }
   if(cancelled)return;
   if(finish){emit(2,"Запись остановлена");return;}
   if(am.getMode()==AudioManager.MODE_IN_CALL){emit(2,"Аудиоканал занят");return;}
   int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
   record=new AudioRecord((direct||phone)?MediaRecorder.AudioSource.VOICE_RECOGNITION:MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(65536,min*4));
   if(!record.setPreferredDevice(input)&&(direct||profile==null)){emit(2,phone?"P2 · вход недоступен":"H11 · вход отклонён");return;}
   if(cancelled)return;
   record.startRecording();
   until=SystemClock.elapsedRealtime()+1500;
   while(!cancelled&&!verified(record,am,output,mic)&&SystemClock.elapsedRealtime()<until)Thread.sleep(60);
   if(cancelled)return;
   if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING||!verified(record,am,output,mic)){emit(2,phone?"P3 · вход изменён":"H10 · вход не CMF");return;}
   // Throw away any buffered samples from the initial routing interval.
   for(int i=0;i<32&&!cancelled;i++){
    if(record.read(pcm,0,pcm.length,AudioRecord.READ_NON_BLOCKING)<=0)break;
   }
   if(cancelled)return;
   if(!verified(record,am,output,mic)){emit(2,phone?"P3 · вход изменён":"H10 · вход не CMF");return;}
   }
   WatchPcm decoder=new WatchPcm();
   if(pulse!=0)beat();state=prompt()+" · до нажатия Стоп";emit(1,"");
   StringBuilder transcript=new StringBuilder();
   int remaining=0;
   while(!cancelled){
    // Drain already buffered input on Stop, without waiting for fresh samples.
    if(!watchMic&&finish&&remaining++>=20)break;
    if(pulse!=0&&SystemClock.elapsedRealtime()-pulse>16000){emit(2,"Связь потеряна");return;}
    if(lost){emit(2,watchMic?"M4 · Перегрузка BLE":"Канал занят");return;}
    int n;
    if(watchMic){
     byte[] b=frames.poll(100,java.util.concurrent.TimeUnit.MILLISECONDS);
     if(b==null)continue;
     if(b[0]==0x41&&decoder.complete(b))break;
     n=decoder.decode(b,pcm);
     if(n<0){emit(2,"M4 · Потеря звука BLE");return;}
    }else{
    n=record.read(pcm,0,pcm.length,AudioRecord.READ_NON_BLOCKING);
    if(n==0){if(finish)break;Thread.sleep(10);continue;}
    if(n<0||!verified(record,am,output,mic)){emit(2,"Микрофон отключён");return;}
    }
    if(local!=null)local.accept(pcm,n);else if(recognizer.acceptWaveForm(pcm,n)){
     result=new JSONObject(recognizer.getResult()).optString("text","").trim();
     if(!result.isEmpty())transcript.append(result).append('\n');
    }
   }
   if(cancelled)return;
   if(record!=null){record.stop();record.release();record=null;}
   state="Распознаю речь";
   result=local!=null?local.finish():transcript.append(new JSONObject(recognizer.getFinalResult()).optString("text","")).toString().trim();
   android.content.SharedPreferences prefs=ctx.getSharedPreferences("bridge",0);
   if(prefs.getBoolean("correction",false))result=Extras.replace(result,prefs.getString("rules",Extras.RULES));
   if(result.isEmpty())emit(2,"Речь не распознана");else emit(3,ctx.getSharedPreferences("bridge",0).getBoolean("punct",true)?Speech.format(result):result);
  }catch(InterruptedException ignored){}catch(SecurityException ex){emit(2,"Проверь разрешения");}
  catch(IOException|LinkageError|OutOfMemoryError ex){emit(2,"Проверь модель в APK");}
  catch(Exception ex){emit(2,"Ошибка аудио");}
  finally{
   if(record!=null){try{record.stop();}catch(Exception ignored){}record.release();}
   if(profile!=null)profile.close();
   if(routed)try{am.clearCommunicationDevice();}catch(Exception ignored){}
   if(mode)try{am.setMode(AudioManager.MODE_NORMAL);}catch(Exception ignored){}
   if(focus!=null)try{am.abandonAudioFocusRequest(focus);}catch(Exception ignored){}
   frames.clear();if(local!=null)local.close();if(recognizer!=null)recognizer.close();
   if(cancelled||state.startsWith("Говори")||state.equals("Распознаю речь"))state="Ожидание диктовки";busy.set(false);
  }
 }
}

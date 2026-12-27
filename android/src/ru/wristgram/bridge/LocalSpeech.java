package ru.wristgram.bridge;
import android.content.Context;
import com.k2fsa.sherpa.onnx.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;

/** Buffer microphone frames separately from inference. No user audio goes to disk. */
final class LocalSpeech implements AutoCloseable {
 private static OfflineRecognizer engine;
 private static final int RATE=16000, FRAME=320;
 private static File modelFile(Context c,String name)throws IOException{
  File target=new File(c.getFilesDir(),"giga3-"+name);
  if(!target.isFile()){
   File temp=new File(target+".partial");
   try(InputStream in=c.getAssets().open(name);FileOutputStream os=new FileOutputStream(temp)){
    byte[] buf=new byte[131072];int n;
    while((n=in.read(buf))!=-1)os.write(buf,0,n);
    os.getFD().sync();
   }
   if(!temp.renameTo(target))throw new IOException("model");
  }
  return target;
 }
 static synchronized void load(Context c)throws IOException{
  if(engine==null)init(modelFile(c,"model.int8.onnx").getAbsolutePath(),modelFile(c,"tokens.txt").getAbsolutePath());
 }
 static synchronized void init(String path,String vocab){
  OfflineRecognizerConfig cfg=new OfflineRecognizerConfig();
  cfg.setFeatConfig(new FeatureConfig(RATE,64,0f));
  OfflineModelConfig m=new OfflineModelConfig();
  m.setModelType("nemo_ctc");m.setNumThreads(3);m.setDebug(false);m.setProvider("cpu");m.setTokens(vocab);
  OfflineNemoEncDecCtcModelConfig nemo=new OfflineNemoEncDecCtcModelConfig();
  nemo.setModel(path);m.setNemo(nemo);cfg.setModelConfig(m);
  engine=new OfflineRecognizer(null,cfg);
 }
 private static synchronized String decode(float[] data){
  OfflineStream stream=engine.createStream();
  try{stream.acceptWaveform(data,RATE);engine.decode(stream);return engine.getResult(stream).getText().trim();}
  finally{stream.release();}
 }
 private final float[] samples=new float[16*RATE];
 private int size,quiet,active;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final ArrayDeque<Future<String>> pending=new ArrayDeque<>();
 private final StringBuilder text=new StringBuilder();
 void accept(byte[] bytes,int n)throws Exception{
  for(int i=0;i+1<n;i+=2){
   samples[size++]=((bytes[i]&255)|(bytes[i+1]<<8))/32768f;
   if(size%FRAME==0){
    double energy=0;
    for(int k=size-FRAME;k<size;k++)energy+=samples[k]*samples[k];
    if(energy/FRAME<0.000009)quiet+=FRAME;else{quiet=0;active+=FRAME;}
    if(size>=RATE*4&&quiet>=RATE*3/4)submit(size);
    else if(size==samples.length){
     int cut=size;double min=Double.MAX_VALUE;
     for(int k=RATE*12;k<=size-FRAME;k+=FRAME){
      double power=0;for(int j=k-FRAME;j<k+FRAME;j++)power+=samples[j]*samples[j];
      if(power<min){min=power;cut=k;}
     }
     submit(cut);
    }
   }
  }
  collect(false);
 }
 private void submit(int count)throws Exception{
  float peak=0;double sum=0;
  for(int i=0;i<count;i++){peak=Math.max(peak,Math.abs(samples[i]));sum+=samples[i]*samples[i];}
  if(count>=1600&&peak>0.004f&&(active>=FRAME*2||sum/count>0.000001)){
   float gain=Math.min(8f,0.88f/peak);
   float[] data=new float[count+7200];
   for(int i=0;i<count;i++)data[i+2400]=samples[i]*gain;
   collect(false);
   if(pending.size()>=12)throw new IOException("backlog");
   pending.add(worker.submit(()->decode(data)));
  }
  System.arraycopy(samples,count,samples,0,size-count);
  size-=count;quiet=0;active=0;
 }
 private void collect(boolean wait)throws Exception{
  while(!pending.isEmpty()&&(wait||pending.peek().isDone())){
   String part=pending.remove().get();
   if(!part.isEmpty()){if(text.length()>0)text.append(' ');text.append(part);}
  }
 }
 String finish()throws Exception{if(size>0)submit(size);collect(true);return text.toString();}
 public void close(){worker.shutdownNow();pending.clear();Arrays.fill(samples,0f);}
}

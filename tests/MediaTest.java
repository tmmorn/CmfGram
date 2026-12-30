package ru.wristgram.bridge;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
public class MediaTest {
 static void require(boolean ok){if(!ok)throw new AssertionError();}
 static String expand(byte[] wire)throws Exception{
  ByteArrayOutputStream raw=new ByteArrayOutputStream();
  for(int i=0;i<wire.length;){
   int v=wire[i]&255;
   if(v>=128&&v<=193){
    char c=v==193?'Ё':v==192?'ё':(char)(v-128+0x410);
    raw.write((""+c).getBytes(StandardCharsets.UTF_8));i++;
   }else{
    int size=v<=127?1:v<224?2:v<240?3:4;
    raw.write(wire,i,size);i+=size;
   }
  }
  return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw.toByteArray())).toString();
 }
 static int photo(byte[] input,List<String> frames)throws Exception{
  int offset=0,sent=0;
  ByteArrayOutputStream b=new ByteArrayOutputStream();
  while(offset<input.length){
   byte[] f=MediaData.chunk(input,offset,1);
   require(f.length>=5&&f.length<=88&&f[1]==1&&ByteBuffer.wrap(f).order(ByteOrder.LITTLE_ENDIAN).getShort(2)==offset);
   if(frames!=null)frames.add(Protocol.hex(f));
   if(f[0]==0x67)b.write(f,4,f.length-4);
   else{
    require(f[0]==0x6b&&f.length%2==0);
    for(int j=4;j<f.length;j+=2)for(int i=0;i<(f[j]&255);i++)b.write(f[j+1]);
   }
   offset+=MediaData.span(f);sent+=f.length-4;require(b.size()==offset);
  }
  require(Arrays.equals(input,b.toByteArray())&&sent<=input.length);
  return sent;
 }
 public static void main(String[] args)throws Exception{
  String sample="Встретимся в пять у главного входа. Я уже выхожу!";
  byte[] compact=MediaData.compact(sample);
  require(expand(compact).equals(sample));
  System.out.println("Compact Russian: "+sample.getBytes(StandardCharsets.UTF_8).length+" -> "+compact.length+" bytes");
  for(String s:List.of("Привет, 🌍! ЁёяЯ АБВ 你好 🇷🇺 🧑‍💻 café è", "їє ąćß àž πβγδ ñ","Т".repeat(196),"🔥".repeat(49),"","a".repeat(195)+"🤔","Я".repeat(197),"😅".repeat(100))){
   byte[] bytes=MediaData.compact(s);
   require(bytes.length<=196);
   String result=expand(bytes);
   require(result.equals(s)||(result.endsWith("...")&&s.startsWith(result.substring(0,result.length()-3))));
  }
  byte[] p=new byte[5184];
  int flat=photo(p,null);
  new Random(411).nextBytes(p);int noisy=photo(p,null);
  for(int y=0;y<72;y++)for(int x=0;x<72;x++)p[72*y+x]=(byte)(((x/9)<<5)|((7-y/9)<<2)|((x+y)/18%4));
  List<String> frames=new ArrayList<>();
  int tiles=photo(p,frames);
  System.out.println("RGB332: 5184 -> "+flat+" solid / "+tiles+" tiled / "+noisy+" random bytes, exact match PASS");
  Files.write(Path.of(args[0]),frames);
  frames.clear();
  for(int i=0;i<12;i++)for(byte[] f:MediaData.cached(7,i==0?254:i,(i+1)+" Привет, Ёж! 👍 До встречи."))frames.add(Protocol.hex(f));
  Files.write(Path.of(args[1]),frames);
  require(MediaData.level(new byte[10],10)==0&&MediaData.level(new byte[]{0,65,0,60},4)>120);
  ByteBuffer data=ByteBuffer.allocate(48000*4).order(ByteOrder.LITTLE_ENDIAN);
  for(int i=0;i<48000;i++)data.putShort((short)100).putShort((short)300);
  byte[] pcm=new MediaData.PCM().convert(data.flip(),48000,2,false);
  require(pcm.length==32000);
  for(int i=0;i<pcm.length;i+=2)require((pcm[i]&255)==200&&pcm[i+1]==0);
  require(MediaData.unpack("12|photo|Фото | подпись")[2].equals("Фото | подпись"));
  require(MediaData.unpack("42|voice|Речь")[1].equals("voice"));
  require(MediaData.pages(List.of("Привет","Вторая","Третья"),0,1,0,true,64)[0][2]==65);
  System.out.println("Media: UTF-8 boundaries, PCM downmix, levels and reader metadata PASS");
 }
}

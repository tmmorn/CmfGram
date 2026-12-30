package ru.wristgram.bridge;
import java.nio.file.*;
import java.util.*;
import java.io.*;
public class InstallTest{
 static class Fake implements WatchInstall.Wire {
  int slot=-1,frames;boolean legacy,full,wrong,corrupt,found,done;byte[] image;
  ByteArrayOutputStream data=new ByteArrayOutputStream();
  public byte[] request(int cmd,byte[] p)throws Exception{
   if(cmd==0x90A0){
    int i=p[0]&255;
    if(i==254)return new byte[]{0,36,0,0,0,4,(byte)(wrong?1:2)};
    if(i==252)return new byte[]{1};
    byte[] r=new byte[65];System.arraycopy(image,0,r,1,64);
    if(i==255){r[7]=1;r[57]=2;return r;}
    if(i>=24)throw new AssertionError();
    if(i==8&&legacy&&!done){System.arraycopy("wristgram".getBytes(),0,r,9,9);return r;}
    if((i==8&&found)||(i==slot&&done))return r;
    if(full||i<2){r[9]='X';return r;}return new byte[]{0};
   }
   if(cmd==0x90A1){
    slot=p[0]&255;if(slot!=(found?8:2)||WatchInstall.le(p,1)!=image.length||WatchInstall.le(p,5)!=Pairing.crc(image,0,image.length))throw new AssertionError();
    return new byte[]{0};
   }
   if(cmd==0x90A9){
    if(WatchInstall.le(p,0)!=data.size()||p.length>132)throw new AssertionError();
    frames++;data.write(p,4,p.length-4);return WatchInstall.buf(5).put((byte)0).putInt(data.size()+(corrupt?1:0)).array();
   }
   if(cmd==0x90A3&&Arrays.equals(data.toByteArray(),image)){done=true;return new byte[]{0};}
   throw new AssertionError();
  }
 }
 public static void main(String[] args)throws Exception{
  for(int v:new int[]{3008,4001,5000,3009000,4000000}){
   byte[] header=Arrays.copyOf(Files.readAllBytes(Path.of(args[0])),64);
   java.nio.ByteBuffer buf=java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN);
   buf.putInt(32,v);buf.putInt(52,Pairing.crc(header,0,52));
   WatchInstall.Wire w=(cmd,p)->{
    if(cmd!=0x90A0||p.length!=1)throw new AssertionError("Unexpected write");
    if((p[0]&255)==254)return new byte[]{0,36,0,0,0,4,2};
    if(p[0]!=23)return new byte[]{0};
    byte[] r=new byte[65];System.arraycopy(header,0,r,1,64);return r;
   };
   String expected=v==3008?"0.3.8":v==4001?"0.4.1":v==5000?"0.5.0":v==3009000?"3.9.0":"4.0.0";
   if(!expected.equals(WatchInstall.installedVersion(w)))throw new AssertionError();
   header[32]^=1;
   try{WatchInstall.installedVersion(w);throw new AssertionError("Invalid header");}catch(IOException ok){}
  }
  if(!WatchInstall.installedVersion((cmd,p)->(p[0]&255)==254?new byte[]{0,26,0,0,0,4,2}:new byte[]{0}).isEmpty())throw new AssertionError();
  System.out.println("Read-only watch version: legacy/current, last slot, empty, invalid header PASS");
  for(int mode=0;mode<6;mode++){
   Fake f=new Fake();f.image=Files.readAllBytes(Path.of(args[0]));f.found=mode==1||mode==5;f.legacy=mode==5;f.wrong=mode==2;f.full=mode==3;f.corrupt=mode==4;
   try{WatchInstall.install(f,f.image,v->{});if((mode>=2&&mode<=4)||!f.done)throw new AssertionError();}
   catch(IOException e){if(mode<2||mode==5||f.done||(mode!=4&&f.slot!=-1))throw e;}
  }
  System.out.println("Install + update + reject wrong model/full slots/bad offset PASS");
 }
}

package ru.wristgram.bridge;
import java.nio.*;
import java.util.zip.CRC32;
import java.security.SecureRandom;
import java.util.Locale;
final class Pairing {
 static String seed(){
  SecureRandom random=new SecureRandom();StringBuilder s=new StringBuilder();
  for(int i=0;i<32;i++)s.append(Protocol.ALPHABET.charAt(random.nextInt(32)));
  return s.toString();
 }
 static String pin(){return String.format(Locale.ROOT,"%04d",new SecureRandom().nextInt(10000));}
 static int crc(byte[] p,int start,int len){CRC32 c=new CRC32();c.update(p,start,len);return (int)c.getValue();}
 static byte[] personalize(byte[] template,String secret) {
  byte[] p=template.clone();
  ByteBuffer b=ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);
  if(secret.length()!=32||p.length<64||b.getInt(0)!=0x41325057||b.get(6)!=0||b.getInt(52)!=crc(p,0,52)||b.getInt(48)!=crc(p,64,p.length-64))throw new IllegalArgumentException("template");
  String marker="WRISTGRAM-SEED-PLACEHOLDER-00000";
  int pos=-1;
  outer:for(int i=64;i<=p.length-32;i++){
   for(int j=0;j<32;j++)if(p[i+j]!=marker.charAt(j))continue outer;
   if(pos>=0)throw new IllegalArgumentException("multiple markers");pos=i;
  }
  if(pos<0)throw new IllegalArgumentException("marker");
  for(int i=0;i<32;i++)p[pos+i]=(byte)secret.charAt(i);
  b.putInt(48,crc(p,64,p.length-64));b.putInt(52,crc(p,0,52));return p;
 }
}

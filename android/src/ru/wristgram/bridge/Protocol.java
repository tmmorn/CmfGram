package ru.wristgram.bridge;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.util.Arrays;
final class Protocol {
 static final String ALPHABET="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
 static final int HEADER=23, MAX=89;
 static byte[] key(String code,byte dir) throws Exception {MessageDigest h=MessageDigest.getInstance("SHA-256"); h.update("WristGram-v1/".getBytes(StandardCharsets.US_ASCII));h.update(dir);return h.digest(code.getBytes(StandardCharsets.US_ASCII));}
 static byte[] seal(byte[] k,byte dir,long epoch,byte[] salt,int seq,byte[] plain) throws Exception {if(seq<=0||plain.length==0||plain.length>MAX)throw new IllegalArgumentException("packet length");byte[] h=ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).put((byte)'T').put((byte)'3').put(dir).putLong(epoch).put(salt).putInt(seq).array();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(h,11,23)));c.updateAAD(h);byte[] body=c.doFinal(plain);return ByteBuffer.allocate(h.length+body.length).put(h).put(body).array();}
 static byte[] open(byte[] k,byte dir,long epoch,byte[] salt,int prev,byte[] p) throws Exception {if(p.length<40||p.length>128||p[0]!='T'||p[1]!='3'||p[2]!=dir)return null;ByteBuffer b=ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);if(b.getLong(3)!=epoch||!Arrays.equals(salt,Arrays.copyOfRange(p,11,19))||b.getInt(19)<=prev)return null;byte[] h=Arrays.copyOf(p,HEADER);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(h,11,23)));c.updateAAD(h);try{return c.doFinal(p,HEADER,p.length-HEADER);}catch(AEADBadTagException e){return null;}}
 static int counter(byte[] p){return ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN).getInt(19);}
 static boolean hello(byte[] p){return p.length==11&&p[0]=='T'&&p[1]=='3'&&(p[2]=='H'||p[2]=='A');}
 static long epoch(byte[] p){return ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN).getLong(3);}
 static byte[] utf8(String s,int max){StringBuilder b=new StringBuilder();int n=0;for(int i=0;i<s.length();){int cp=s.codePointAt(i);String t=new String(Character.toChars(cp));int l=t.getBytes(StandardCharsets.UTF_8).length;if(n+l>max)break;b.append(t);n+=l;i+=Character.charCount(cp);}return b.toString().getBytes(StandardCharsets.UTF_8);}
 static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(java.util.Locale.ROOT,"%02x",v&255));return s.toString();}
 static byte[] hexDecode(String s){byte[] b=new byte[s.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);return b;}
}

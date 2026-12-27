package ru.wristgram.bridge;
// Transport format from MIT-licensed fmctools/cmf-watch-sdk docs/abi-1.4.md and FMC Companion.
import java.nio.*;import java.util.*;import java.util.zip.CRC32;import javax.crypto.*;import javax.crypto.spec.*;
final class FmcWire {
 static final int PING=0x90A7, MSG=0x90A5, EVENT=0xB0A6;
 static final byte[] IV={0x50,0x51,0x52,0x53,0x54,0x55,0x56,0x57,0x60,0x61,0x62,0x63,0x64,0x65,0x66,0x5A};
 static int crc(byte[] b){CRC32 c=new CRC32();c.update(b);return(int)c.getValue();}
 static byte[] encode(int cmd,byte[] p,byte[] k)throws Exception{ByteBuffer plain=ByteBuffer.allocate(p.length+4).order(ByteOrder.LITTLE_ENDIAN).put(p).putInt(crc(p));Cipher c=Cipher.getInstance("AES/CBC/PKCS5Padding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(k,"AES"),new IvParameterSpec(IV));byte[] enc=c.doFinal(plain.array());return ByteBuffer.allocate(11+enc.length).put((byte)0xf5).putShort((short)enc.length).putShort((short)0xffff).putShort((short)1).putShort((short)1).putShort((short)cmd).put(enc).array();}
 static byte[] decrypt(byte[] b,byte[] k){try{if(b.length==0||b.length%16!=0)return null;Cipher c=Cipher.getInstance("AES/CBC/PKCS5Padding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"),new IvParameterSpec(IV));byte[] d=c.doFinal(b);if(d.length<4)return null;byte[] p=Arrays.copyOf(d,d.length-4);return crc(p)==ByteBuffer.wrap(d,d.length-4,4).order(ByteOrder.LITTLE_ENDIAN).getInt()?p:null;}catch(Exception e){return null;}}
 static final class Frame {final int cmd;final byte[] body;Frame(int c,byte[] b){cmd=c;body=b;}}
 static final class Parser {byte[] buf=new byte[0]; synchronized List<Frame> feed(byte[] data){if(buf.length+data.length>32768)buf=new byte[0];byte[] all=Arrays.copyOf(buf,buf.length+data.length);System.arraycopy(data,0,all,buf.length,data.length);int at=0;List<Frame> out=new ArrayList<>();while(at<all.length){if((all[at]&255)!=0xf5){at++;continue;}if(all.length-at<11)break;ByteBuffer b=ByteBuffer.wrap(all,at,11).slice();int n=b.getShort(1)&65535,c1=b.getShort(3)&65535,cmd=b.getShort(9)&65535;if(c1==0xffff&&cmd==0x0048)n-=4;if(n<0||n>8192){at++;continue;}if(all.length-at<11+n)break;if(c1==0xffff)out.add(new Frame(cmd,Arrays.copyOfRange(all,at+11,at+11+n)));at+=11+n;}buf=Arrays.copyOfRange(all,at,all.length);return out;}}
}

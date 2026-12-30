package ru.wristgram.bridge;
import java.nio.*;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
/** Separate paths for app and explicitly requested pinned WP3 loaders. */
final class WatchInstall {
 interface Wire {byte[] request(int cmd,byte[] payload)throws Exception;}
 interface Progress {void update(int p);}
 static byte[] check(byte[] r)throws IOException{
  if(r==null||r.length<1)throw new IOException("Пустой ответ FMC");
  if(r[0]==5)throw new IOException("Закрой приложение и меню на часах");
  if(r[0]!=0)throw new IOException("FMC отклонил установку ("+(r[0]&255)+")");
  return Arrays.copyOfRange(r,1,r.length);
 }
 static byte[] info(Wire w,int n)throws Exception{return check(w.request(0x90A0,new byte[]{(byte)n}));}
 static ByteBuffer buf(int n){return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);}
 static int le(byte[] b,int at){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(at);}
 static String name(byte[] h)throws IOException{
  if(h.length<64||le(h,0)!=0x41325057)throw new IOException("Неизвестный заголовок FMC");
  int i=8;while(i<32&&h[i]!=0)i++;
  return new String(h,8,i-8,StandardCharsets.UTF_8);
 }
 // This query only reads INFO headers. It never writes to the watch or
 // changes the active session, even with an older installed app.
 static String installedVersion(Wire w)throws Exception{
  byte[] stub=info(w,254);
  if(stub.length!=6||stub[5]!=2)throw new IOException("Проверь модель часов и FMC");
  int slots=slots(stub);
  for(int i=0;i<slots;i++){
   byte[] h=info(w,i);
   if(h.length==0)continue;
   if(h.length!=64)throw new IOException("Неполный ответ часов");
   if(h[6]!=0||!"CmfGram".equals(name(h)))continue;
   if(le(h,52)!=Pairing.crc(h,0,52))throw new IOException("Повтори проверку версии");
   int v=le(h,32);
   if(v<1)throw new IOException("Версия не указана");
   return (v/1000000)+"."+(v/1000%1000)+"."+(v%1000);
  }
  return "";
 }
 private static int slots(byte[] stub){int v=le(stub,0);return v>=26?24:v>=8?16:8;}
 static int install(Wire w,byte[] p,Progress progress)throws Exception{
  if(!"CmfGram".equals(name(p))||p[6]!=0||p.length!=64L+le(p,36)+4L*le(p,44)||le(p,48)!=Pairing.crc(p,64,p.length-64)||le(p,52)!=Pairing.crc(p,0,52))throw new IOException("Неверный пакет");
  byte[] stub=info(w,254);
  if(stub.length!=6||stub[5]!=2||(stub[4]&255)<(p[7]&255))throw new IOException("Для установки приложений нужен FMC для Watch 3 Pro. Открой «Как установить FMC?»");
  byte[] shell=w.request(0x90A0,new byte[]{(byte)252});
  if(shell.length==65&&shell[0]==0&&shell[7]==2)throw new IOException("figOS не поддерживается");
  byte[] loader=info(w,255);
  if(loader.length!=64||loader[6]!=1||loader[56]!=2)throw new IOException("На часах не найден загрузчик приложений. Открой «Как установить FMC?»");
  int slots=slots(stub),free=-1,slot=-1,legacy=-1;
  for(int i=0;i<slots;i++){
   byte[] h=info(w,i);
   if(h.length==0){if(free<0)free=i;continue;}
   if(h.length!=64)throw new IOException("Некорректный ответ слота");
   if("CmfGram".equals(name(h))&&h[6]==0){slot=i;break;}
   if("wristgram".equals(name(h))&&h[6]==0)legacy=i;
  }
  if(slot<0)slot=legacy>=0?legacy:free;
  if(slot<0)throw new IOException("Нет места для приложения");
  byte[] h=info(w,slot);
  if(h.length!=0&&(h.length!=64||h[6]!=0||(!"wristgram".equals(name(h))&&!"CmfGram".equals(name(h)))))throw new IOException("Слот уже занят");
  byte[] verify=upload(w,p,progress,slot);
  if(verify.length!=64||!"CmfGram".equals(name(verify))||le(verify,48)!=le(p,48))throw new IOException("Проверь CmfGram в меню часов");
  return slot;
 }

 private static byte[] upload(Wire w,byte[] p,Progress progress,int slot)throws Exception{
  check(w.request(0x90A1,buf(9).put((byte)slot).putInt(p.length).putInt(Pairing.crc(p,0,p.length)).array()));
  for(int off=0;off<p.length;off+=128){
   int n=Math.min(128,p.length-off);
   byte[] r=check(w.request(0x90A9,buf(4+n).putInt(off).put(p,off,n).array()));
   if(r.length!=4||le(r,0)!=off+n)throw new IOException("Часы не подтвердили часть пакета");
   progress.update((off+n)*100/p.length);
  }
  check(w.request(0x90A3,new byte[]{0}));
  byte[] verify=info(w,slot);
  return verify;
 }
 static boolean matches(byte[] header,byte[] p){
  return header.length==64&&Arrays.equals(header,Arrays.copyOf(p,64));
 }
 static void validate(byte[] p,String expected)throws Exception{
  StringBuilder hash=new StringBuilder();
  for(byte v:java.security.MessageDigest.getInstance("SHA-256").digest(p))hash.append(String.format(java.util.Locale.US,"%02x",v&255));
  if(!expected.equals(hash.toString())||!"loader".equals(name(p))||p[6]!=1||p[56]!=2||
   p.length!=64L+le(p,36)+4L*le(p,44)||le(p,48)!=Pairing.crc(p,64,p.length-64)||le(p,52)!=Pairing.crc(p,0,52))
   throw new IOException("Повреждён пакет загрузчика");
 }
 static String loader(Wire w,byte[] mic,byte[] stock,boolean restore,Progress progress)throws Exception{
  validate(mic,"f19be0eca82c902045e4154aa7cf086dc1b22dac8674999f7f88658f39d75144");
  validate(stock,"1b266c1744c01d03cba26ae5f02f57748c3d43e62d8c5bfaeb2216fa9a1bf3b0");
  byte[] stub=info(w,254);
  if(stub.length!=6||stub[5]!=2)throw new IOException("Нужен FMC Watch 3 Pro");
  int v=le(stub,0);
  if(v!=32&&v!=27&&v!=19)throw new IOException("Неизвестный WP3 stub "+v+". Без изменений");
  byte[] shell=w.request(0x90A0,new byte[]{(byte)252});
  if(shell==null||shell.length!=1||(shell[0]!=1&&shell[0]!=0))throw new IOException("Не удалось исключить figOS");
  byte[] h=info(w,255),target=restore?stock:mic;
  if(matches(h,target))return "Уже установлен выбранный загрузчик";
  if(!matches(h,restore?mic:stock)&&!(restore&&h.length==0))
    throw new IOException("Другая версия загрузчика. Нужен FMC WP3 db4f5fc. Без изменений");
  if(!matches(upload(w,target,progress,255),target))throw new IOException("Нет подтверждения. Проверь связь и верни FMC");
  return restore?"Загрузчик FMC восстановлен":"Микрофон · загрузчик установлен. Открой CmfGram";
 }
}

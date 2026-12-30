"""Headless watch integration with signed synthetic messages and a controllable clock."""
from pathlib import Path
import os,struct,hashlib,subprocess,json
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from PIL import Image
root=Path(__file__).resolve().parents[1]
out=root/'tests'/'v4'
out.mkdir(exist_ok=True)
binary=root/'watch/target/sim/x86_64-unknown-linux-gnu/debug/wristgram'
key=lambda d: hashlib.sha256(b'WristGram-v1/'+d+b'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'+b'1234').digest()
env=dict(os.environ,WP2_SIM_ROOT=str(root/'sdk'),TZ="UTC")
base=1800000000
cmd=[]
epoch=2
seq=0
def run(start=0,fresh=True):
 global cmd
 args=['--fresh'] if fresh else []
 proc=subprocess.run([str(binary),'--headless',*args,'--epoch',str(base+start),'--store',str(out),'--frames',str(out),'--do',';'.join(cmd+['b'])],capture_output=True,env=env)
 if proc.returncode:raise RuntimeError(proc.stderr[-500:])
 cmd=[]
 messages=[]
 for line in (out/'log.jsonl').read_text().splitlines():
  row=json.loads(line)
  if row['ev']=='send' and 'hex' in row:
   b=bytes.fromhex(row['hex'])
   if b[:3]==b'T3W':messages.append(AESGCM(key(b'W')).decrypt(b[11:23],b[23:],b[:23]))
 return messages
def packet(plain,delay=100):
 global seq
 seq+=1
 h=b'T3P'+struct.pack('<Q',epoch)+bytes(range(8))+struct.pack('<I',seq)
 v=h+AESGCM(key(b'P')).encrypt(h[11:23],plain,h)
 cmd.extend(['mx '+v.hex(),'wait '+str(delay)])
def tap(x,y):cmd.extend([f't {x} {y}','wait 250'])
def shot(name):cmd.extend(['wait 210','shot '+name])
def begin(hours,limit=3):
 global seq,epoch
 epoch=2;seq=0
 cmd.append('wait 780')
 for x,y in [(220,260),(140,175),(233,175),(325,175),(140,228),(324,350)]:tap(x,y)
 packet(b'\x01')
 packet(b'\x13\x02\x01')
 packet(bytes([93,hours])+bytes(range(12))+bytes([limit]))
 title='Алексей'.encode()
 packet(bytes([17,0])+struct.pack('<I',7)+bytes([len(title)])+title+'Ну как тебе? 😍'.encode())
 packet(struct.pack('<BIQHB',88,7,149,2,0))
 packet(b'\x5f')
def cached(i,text):
 b=text.encode()[:196];n=(len(b)+79)//80
 for j in range(n):packet(struct.pack('<BIBBB',94,7,i,j,n)+b[j*80:j*80+80])
def page(i,text,kind=0,full=False):
 b=text.encode();n=(len(b)+77)//78
 for j in range(n):packet(bytes([54 if full else 52,i,3+kind,j,n,0,0,1,0])+b[j*78:j*78+78])
def offline(hours):
 begin(hours)
 cached(0,"Алексей, 14:52. Я уже на месте. Подойду к главному входу через пять минут 👍")
 cached(1,"Что-нибудь взять с собой? 😊")
 cached(2,"Увидимся вечером!")
 cmd.append("wait 23000")
 shot('disconnected')
 tap(175,113);shot('offline')
 cmd.extend(['c 1','wait 600','shot offline2'])
 run()
def checkcache(h):
 offline(h)
 dat=(out/'data.dat').read_bytes()
 assert len(dat)>3800 and 'Алексей'.encode() not in dat, len(dat)
 for elapsed in [h*1800,h*3600-1]:
  cmd.append('wait 780')
  tap(200,405);shot('restart')
  run(elapsed,False)
  assert len((out/'data.dat').read_bytes())>3800
 cmd.append('wait 600');tap(200,125);shot('expired')
 run(h*3600+10,False)
 assert len((out/'data.dat').read_bytes())==44
 print(h,'h: encrypted offline texts, reopen, fixed expiration PASS')
for h in (1,3,6,12,24):checkcache(h)
for t in (b'\x5c',bytes([93,0])+bytes(12)+bytes([3])):
 begin(1);cached(0,"Не сохранять");cmd.append('wait 8100')
 packet(t);run()
 assert len((out/'data.dat').read_bytes())==44
begin(0);cached(0,"Тайна");run()
assert len((out/'data.dat').read_bytes())==44
offline(1)
cmd.append('wait 400');run(-100,False)
assert len((out/'data.dat').read_bytes())==44
print("Disabled, phone lock, erase and clock rollback PASS")
begin(0);shot('chats')
packet(b"\x70"+b"0.4.2");shot("update")
cmd.append("wait 5700")
shot("after-update")
tap(220,223)
page(0,"15:20 Алексей -\nНаш план на выходные\nГуляем в парке, потом\nедем на каток 🥶\nКак тебе? 👍😂❤🔥")
shot('history')
tap(220,133)
page(0,"15:20 Алексей -\nНаш план на выходные\nГуляем в парке, потом\nедем на каток 🥶\nКак тебе? 👍😂❤🔥\n\nЕсли захочешь, после\nкатка зайдём в кафе.\nМне там очень нравят-\nся булочки с корицей.\nЖду ответа 😊\nДо встречи!",full=True)
shot('reader')
packet(b"\x70"+b"0.4.2");shot('reader-uninterrupted')
tap(240,220)
page(0,"15:20 Алексей -\nНаш план на выходные\nГуляем в парке, потом\nедем на каток 🥶\nКак тебе? 👍😂❤🔥")
tap(125,298)
page(1,"15:18 Алексей -\n[Фото]",64)
shot('photo_action')
tap(208,242)
buf=bytes(((x//9)<<5)|((7-y//9)<<2)|((x+y)//18%4) for y in range(72) for x in range(72))
for i in range(0,len(buf),84):packet(struct.pack("<BBH",103,1,i)+buf[i:i+84],35)
shot('photo')
cmd.extend(['c 2','wait 500','shot zoom'])
tap(216,399)
tap(119,298)
page(2,"15:17 Алексей -\n[Голосовое]",128)
shot('voice_action')
tap(208,242)
packet(b'\x66\x02\x01');shot('listen');packet(b'\x68\x02')
page(2,"Голосовое\nДавай встретимся\nоколо катка в пять.")
shot('transcript')
tap(150,344)
packet(bytes([67,1]))
for i in [2,30,50,60,10,200,154,87,175,100,20,70,255,205,160,65,66,20,140,255,100,160,184]:packet(bytes([100,i]),150)
shot('meter')
tap(215,280);packet(bytes([68,0,1,0,1])+'Буду 👍'.encode());shot('check')
m=run()
assert m.count(b"\x71")==1
zone=lambda name:Image.open(out/(name+".png")).crop((105,36,360,67)).tobytes()
assert zone("update")!=zone("chats") and zone("after-update")==zone("chats")
print("Update on watch: visible in list, timeout and confirmation PASS")
assert bytes([54,7,0,0,0,0,0,0]) in m
assert [p for p in m if p[0]==101]==[bytes([101,7,0,0,0,1,1]),bytes([101,7,0,0,0,2,2])]
assert b'A' in m
assert len(set(Image.open(out/'photo.png').crop((0,0,466,386)).getdata()))>=64
assert Image.open(out/'zoom.png').crop((80,80,360,360)).tobytes()!=Image.open(out/'photo.png').crop((80,80,360,360)).tobytes()
print("Full-size reader + personalised media requests + RGB332 + voice UI PASS")

# Replay frames produced by the Java bridge, including compact Cyrillic and runs.
vectors=root/'tests'/'vectors'
assert (vectors/'offline.hex').is_file(),'Run bash scripts/test.sh before sim.sh'
def entries():
 blob=(out/'data.dat').read_bytes()
 b=blob[blob.index(b'WG02'):][:4092]
 assert len(b)==4092
 assert b[4:8]==b'VIEW'
 records=AESGCM(hashlib.sha256(b'WristGram-v1/CABCDEFGHJKLMNPQRSTUVWXYZ23456789VIEW').digest()).decrypt(b[32:44],b[49:],b[32:49])
 result=[]
 slots=records[-1];width=4026//slots
 for i in range(slots):
  record=records[i*width+47:(i+1)*width]
  lines=[]
  while record and record[0]:
   assert record[0]<len(record)
   lines.append(record[1:record[0]+1])
   record=record[record[0]+1:]
  result.append(lines)
 return result

def history(limit):
 begin(1,limit)
 for line in (vectors/'offline.hex').read_text().splitlines():packet(bytes.fromhex(line))
for limit in (1,3,6,12):
 history(limit)
 cmd.append("wait 23000")
 tap(200,115)
 cmd.extend(["c -1","wait 300"])
 shot("limit"+str(limit))
 run()
 assert len(entries()[0])==limit
 cmd.append('wait 780')
 tap(200,404)
 cmd.extend(["c -1","wait 300"])
 shot("restart"+str(limit))
 run(120,False)
 assert len(entries()[0])==limit
 assert Image.open(out/f'limit{limit}.png').crop((70,118,389,308)).tobytes()==Image.open(out/f'restart{limit}.png').crop((70,118,389,308)).tobytes()
history(12)
packet(bytes([93,6])+bytes(range(13,25))+bytes([3]))
cached(255,"Новое")
run()
assert len(entries()[0])==3 and entries()[0][0]=="Новое".encode()
begin(24,12)
for i in range(12):cached(i,str(i)+"z"*195)
run()
assert len(entries()[0])==12
begin(6,12)
for i in range(1,6):
 packet(bytes([17,i])+struct.pack('<I',7+i)+bytes([2])+b'Ok')
 packet(struct.pack('<BIQHB',88,7+i,149+i,2,0))
packet(b"\x5f")
for i in range(6):
 for line in (vectors/'offline.hex').read_text().splitlines():
  raw=bytearray.fromhex(line);raw[1]=7+i;packet(bytes(raw),40)
run()
assert [len(items) for items in entries()]==[12]*6
begin(24,12)
for i in range(12):cached(i,str(i)+"z"*195)
for i in range(1,6):
 packet(bytes([17,i])+struct.pack('<I',7+i)+bytes([2])+b'Ok')
 packet(struct.pack('<BIQHB',88,7+i,149+i,2,0))
packet(b"\x5f")
run()
assert [len(a) for a in entries()]==[3,0,0,0,0,0]
print("1/3/6/12 per chat, 72 short messages, 12 long in one chat, repartition 1 -> 6, lowering limit, restart and push PASS")
begin(0)
tap(220,223)
page(0,"Фото",64)
tap(208,242)
for line in (vectors/'photo.hex').read_text().splitlines():packet(bytes.fromhex(line),35)
shot('packed')
run()
region=lambda n:Image.open(out/(n+".png")).crop((89,72,377,360)).tobytes()
assert region('packed')==region('photo')
print("Java compressed thumbnail -> Rust simulator, pixel-perfect match PASS")

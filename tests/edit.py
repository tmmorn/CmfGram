"""Generate encrypted, synthetic replies and check the packets sent by the actual watch UI."""
import json,struct,hashlib,subprocess,os
from pathlib import Path
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
root=Path(__file__).resolve().parents[1]
out=root/'tests'/'preview'
out.mkdir(exist_ok=True)
binary=root/'watch/target/sim/x86_64-unknown-linux-gnu/debug/wristgram'
key=lambda direction: hashlib.sha256(b'WristGram-v1/'+direction+b'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'+b'1234').digest()
cmd=['wait 780','shot pin']
def tap(x,y):
 cmd.extend([f't {x} {y}','wait 150'])
for x,y in [(220,260),(140,175),(233,175),(325,175),(140,228),(324,350)]:tap(x,y)
seq=0
def packet(plain):
 global seq
 seq+=1
 h=b'T3P'+struct.pack('<Q',2)+bytes(range(8))+struct.pack('<I',seq)
 v=h+AESGCM(key(b'P')).encrypt(h[11:23],plain,h)
 cmd.extend(['mx '+v.hex(),'wait 280'])
def frag(kind,i,num,text):
 b=text.encode()
 for j in range((len(b)+77)//78):
  packet(bytes([kind,i,num,j,(len(b)+77)//78])+b[j*78:j*78+78])
packet(b'\x01')
packet(b'\x13\x02\x01')
t='Избранное'.encode()
packet(b'\x11\x00'+struct.pack('<I',7)+bytes([len(t)])+t+b'exteraGram')
cmd.append('shot chats')
tap(225,227)
def page(i):
 for line in (root/'tests'/'pages.txt').read_text().splitlines():
  idx,h=line.split()
  if int(idx)==i:packet(bytes.fromhex(h))
page(0)
cmd.extend(['shot history','c 1','wait 300'])
page(1)
cmd.extend(['shot crown','down 244 197','wait 80','move 240 118','wait 80','up 240 118','wait 180'])
page(2)
cmd.append('shot swipe')
tap(94,247)
page(1)
cmd.append('shot back')
tap(145,290)
packet(bytes([52,1,3,0,1,0,0,1,0])+'15:16 Я - Купить билеты'.encode())
cmd.append('shot older')
tap(130,347)
packet(b'\x43')
for _ in range(19):
 cmd.append('wait 3600')
 packet(bytes([70]))
cmd.append('shot voice')
tap(225,280)
def draft(i,kind):
 for line in (root/'tests'/'pages.txt').read_text().splitlines():
  idx,h=line.split()
  if int(idx)==i:packet(bytes([kind,0,1])+bytes.fromhex(h)[3:])
draft(0,74)
cmd.extend(['shot review','c 1','wait 300'])
draft(1,74)
tap(195,350)
draft(0,71)
cmd.append('shot more')
tap(150,392)
cmd.append('shot editing')
draft(0,71)
tap(195,350)
packet(b'\x21\x00')
cmd.extend(['wait 400','shot result','b'])
env=dict(os.environ,WP2_SIM_ROOT=str(root/'sdk'))
subprocess.run([str(binary),'--headless','--fresh','--store',str(out),'--frames',str(out),'--do',';'.join(cmd)],check=True,env=env)
rows=[json.loads(s) for s in (out/'log.jsonl').read_text().splitlines()]
msgs=[]
for r in rows:
 if r['ev']=='send' and 'hex' in r:
  b=bytes.fromhex(r['hex'])
  msgs.append(AESGCM(key(b'W')).decrypt(b[11:23],b[23:],b[:23]))
assert msgs.count(b'F')>=15
msgs=[m for m in msgs if m!=b'F']
print(msgs)
def req(index,page): return bytes([51,7,0,0,0,index,page,0])
assert msgs[-5:]==[b'A',bytes([72,1,0]),bytes([73,7,0,0,0]),bytes([89]),bytes([73,7,0,0,0])]
print("Long preview, stop, page and both confirmations PASS")

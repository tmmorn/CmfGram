"""Generate encrypted, synthetic replies and check the packets sent by the actual watch UI."""
import json,struct,hashlib,subprocess,os
from pathlib import Path
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
root=Path(__file__).resolve().parents[1]
out=root/'tests'/'features'
out.mkdir(exist_ok=True)
binary=root/'watch/target/sim/x86_64-unknown-linux-gnu/debug/wristgram'
key=lambda direction: hashlib.sha256(b'WristGram-v1/'+direction+b'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'+b'1234').digest()
cmd=['wait 780','shot pin']
def tap(x,y):
 cmd.extend([f't {x} {y}','wait 150'])
for x,y in [(220,260),(140,175),(233,175),(325,175),(140,228),(324,350)]:tap(x,y)
epoch=2
seq=0
def packet(plain):
 global seq
 seq+=1
 h=b'T3P'+struct.pack('<Q',epoch)+bytes(range(8))+struct.pack('<I',seq)
 v=h+AESGCM(key(b'P')).encrypt(h[11:23],plain,h)
 cmd.extend(['mx '+v.hex(),'wait 280'])
def frag(kind,i,num,text):
 b=text.encode()
 for j in range((len(b)+77)//78):
  packet(bytes([kind,i,num,j,(len(b)+77)//78])+b[j*78:j*78+78])
# A synthetic 16x16 pixel avatar, no real contacts.
pix=[]
for y in range(16):
 for x in range(16):
  c=0 if y<9 else 2
  if (x-10)**2+(y-4)**2<6:c=1
  if y>=6+abs(x-5) or y>=8+abs(x-12):c=3
  pix.append(c)
face=struct.pack("<4H",0x6d7f,0xfe41,0x3566,0x2230)+bytes(sum(pix[i+j]<<(2*j) for j in range(4)) for i in range(0,256,4))
def listing(id,alias,unread=12):
 packet(b'\x01')
 packet(b'\x13\x02\x01')
 t="Алексей".encode()
 packet(bytes([17,0])+struct.pack('<I',id)+bytes([len(t)])+t+'Во сколько встреча?'.encode())
 packet(struct.pack('<BIQHB',88,id,alias,unread,0)+face)
listing(7,299)
cmd.append("shot unread")
tap(230,225)
packet(bytes([52,0,1,0,1,0,0,1,0])+'14:20 Алексей -\nВо сколько встреча?'.encode())
cmd.append('shot history')
tap(278,71)
cmd.append('shot reactions')
tap(306,129)
cmd.append('shot confirm')
tap(229,240)
packet(bytes([98,0]))
tap(280,399)
tap(162,406)
packet(bytes([86,0])+'К семи'.encode())
tap(235,382)
tap(320,285)
tap(55,225)
cmd.extend(['wait 23500','shot timeout'])
epoch=3;seq=0
listing(99,299,0)
cmd.append("shot recovered")
tap(310,290)
cmd.extend(['wait 1900','shot resume'])
tap(220,410)
tap(218,345)
packet(bytes([33,0]))
cmd.append("b")
env=dict(os.environ,WP2_SIM_ROOT=str(root/'sdk'))
subprocess.run([str(binary),'--headless','--fresh','--store',str(out),'--frames',str(out),'--do',';'.join(cmd)],check=True,env=env)
rows=[json.loads(s) for s in (out/'log.jsonl').read_text().splitlines()]
msgs=[]
for r in rows:
 if r['ev']=='send' and 'hex' in r:
  b=bytes.fromhex(r['hex'])
  if b[:3]==b"T3W":msgs.append(AESGCM(key(b'W')).decrypt(b[11:23],b[23:],b[:23]))
assert [m for m in msgs if m[0]==98]==[bytes([98,7,0,0,0,0,1])]
assert bytes([86,0,7,0,0,0]) in msgs
assert [m for m in msgs if m[0]==32]==[bytes([32,99,0,0,0,0,1])+"й".encode()],msgs
print("Reaction target, scoped template and reconnect with changed BLE id PASS")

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
packet(bytes([85,7,0,0,0,1])+'первое сообщение'.encode())
cmd.append('shot banner')
tap(174,405)
packet(bytes([86,0])+'Да'.encode())
cmd.append('shot quick')
tap(370,247)
packet(bytes([86,1])+'Буду через час'.encode())
tap(200,312)
cmd.append('shot chosen')
tap(200,350)
packet(bytes([33,0]))
cmd.append('b')
env=dict(os.environ,WP2_SIM_ROOT=str(root/'sdk'))
subprocess.run([str(binary),'--headless','--fresh','--store',str(out),'--frames',str(out),'--do',';'.join(cmd)],check=True,env=env)
rows=[json.loads(s) for s in (out/'log.jsonl').read_text().splitlines()]
msgs=[]
for r in rows:
 if r['ev']=='send' and 'hex' in r:
  b=bytes.fromhex(r['hex'])
  msgs.append(AESGCM(key(b'W')).decrypt(b[11:23],b[23:],b[:23]))
assert msgs[1:3]==[bytes([86,0]),bytes([86,1])]
assert msgs[-1][7:].decode()=='Буду через час'
print('Quick replies + live event PASS')

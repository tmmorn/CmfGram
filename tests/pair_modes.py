"""Both startup paths against the simulated watch. No phone or personal key needed."""
from pathlib import Path
exec(Path(__file__).with_name("v4.py").read_text().split('for h in (1,3,6,12,24)')[0])
out=root/'tests'/'pair_modes'
out.mkdir(exist_ok=True)
manual=key
def auto(direction):
 return hashlib.sha256(b'WristGram-v1/'+direction+b'ABCDEFGHJKLMNPQRSTUVWXYZ23456789AUTO').digest()
def send_list():
 packet(b'\x01')
 packet(b'\x73\0')
 packet(b'\x13\x02\x00')
def events():
 return [json.loads(x) for x in (out/'log.jsonl').read_text().splitlines() if '"ev":"send"' in x]
# An ordinary manual session stores only a session counter, even when closed.
begin(0);assert run()==[b'\x10']
record=(out/'data.dat').read_bytes().split(b'WG02')[1]
assert record[:4]==b'VIEW' and record[20:28]==struct.pack('<Q',2)
# Reopening requires input. A challenge for the previous manual session is ignored.
epoch=3;seq=0;cmd.extend(['wait 500'])
send_list();shot('manual')
assert run(10,False)==[]
assert events()[0]['text'].startswith('T3A')
# Automatic connection responds only to the phone's authenticated automatic handshake.
key=auto;epoch=4;seq=0;cmd.append('wait 160');send_list();shot('automatic')
assert run(20,False)==[b'\x10',b'\x7b4.0.0']
assert events()[0]['text'].startswith('T3A') and not any(x.get('text','').startswith('T3H') for x in events())
# New startup still waits for the phone after automatic mode has been turned off.
key=manual;epoch=6;seq=0;cmd.append('wait 780')
for x,y in [(220,260),(140,175),(233,175),(325,175),(140,228),(324,350)]:tap(x,y)
send_list();shot('reconnected')
assert run(30,False)==[b'\x10',b'\x7b4.0.0']
# A lock screen or an incomplete PIN must never be treated as an authenticated session.
key=auto;epoch=1;seq=0;cmd.append('wait 780');tap(220,260);tap(140,175);send_list()
assert run()==[]
print("PIN prompt after close, provisioned automatic mode, manual re-enable and watch version PASS")
# Every point in the full-width AUTO button must open a template, never PIN.
def automatic_chat():
 global key,epoch,seq
 key=auto;epoch=1;seq=0
 cmd.append("wait 180")
 packet(b'\x01')
 packet(b'\x73\0')
 packet(b'\x13\x02\x01')
 packet(bytes([93,1])+bytes(range(12))+bytes([3]))
 packet(b'\x11\0'+struct.pack('<I',7)+b'\x03Max'+b'Hi')
 packet(struct.pack('<BIQHB',88,7,149,2,0))
 packet(b'\x5f')
 cached(0,"Тест офлайн")
 cmd.append("wait 8400")
for x in [125,231,265,305,342]:
 automatic_chat();tap(x,392)
 packet(bytes([86,0])+'Привет!'.encode());shot('templates'+str(x))
 replies=run()
 assert b'\x56\0\x07\0\0\0' in replies,(x,replies)
 assert len((out/'data.dat').read_bytes())>3800,x
 assert not any(e.get('text','').startswith('T3H') for e in events())
print("AUTO templates: left, center, former gap, right and edge preserve offline texts PASS")
# Explicitly re-entering the PIN is independent of deleting offline messages.
key=manual;begin(1);cached(0,"Первая строка");cmd.append('wait 8400')
tap(300,394);cmd.append('wait 900');shot("reenter")
run()
assert len((out/'data.dat').read_bytes())>3800
print("Manual PIN re-entry preserves offline history PASS")

# A failed manual login must leave the retry hint visible for a user to act.
key=manual;epoch=2;seq=0;cmd.append('wait 780')
for x,y in [(220,260),(140,175),(233,175),(325,175),(140,228),(324,350)]:tap(x,y)
cmd.append("wait 13400");shot("retry")
run()
assert sum(e.get('text','').startswith('T3H') for e in events())==1
print("Timeout keeps PIN retry prompt visible PASS")

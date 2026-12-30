from pathlib import Path
exec(Path(__file__).with_name('v5.py').read_text().split('timeline(1)')[0])
rawrun=run
def run():
 cmd.append("wait 850")
 return rawrun()
def config(mode=7):
 packet(bytes([0x6d,5,1,4,3,0xe0,7,2,2,mode]))
timeline()
config()
shot('wide')
tap(211,206);shot('actions25')
tap(295,184);shot('rx25')
tap(130,149);shot('approve25')
tap(232,243)
packet(bytes([98,0]))
shot('restored')
log=run()
assert bytes([98,7,0,0,0,1,5]) in log,log
print('Custom reaction selected on correct feed item PASS')
timeline();config();packet(bytes([85,7,0,0,0,2])+b'Hello')
log=run()
assert len([x for x in log if x[0]==114])==2,log
timeline(1);config();packet(bytes([85,7,0,0,0,2])+b'Hello')
assert len([x for x in run() if x[0]==114])==1
print('Live + saver PASS')
for send in [True,False]:
 begin(1);config();tap(310,227);packet(bytes([67,1]));tap(220,270);packet(bytes([111]));shot('audio25')
 tap(230,273 if send else 346)
 log=run()
 assert bytes([69,7,0,0,0,255,4]) in log,log
 assert (bytes([111]) in log)==send,log
print('Audio preview, confirm and cancel PASS')
def queue():
 begin(1);config()
 tap(288,283);tap(54,225);tap(231,411);tap(221,348)
queue();packet(bytes([110,7,0,0,0]));packet(bytes([110,7,0,0,0]))
log=run()
assert len([x for x in log if x[0]==32])==1 and bytes([110,7,0,0,0]) in log,log
for alias in [149,150]:
 queue();cmd.append('wait 3900')
 epoch=3;seq=0
 packet(b'\x01');config();packet(b'\x13\x02\x01')
 packet(bytes([17,0,8,0,0,0,3])+b'Bob')
 packet(struct.pack('<BIQHB',88,8,alias,2,0));packet(b'\x5f')
 packet(bytes([110,8,0,0,0]))
 log=run()
 assert len([x for x in log if x[0]==32])==int(alias==149),log
print('Queue retry only on matching stable chat, duplicate ACK ignored PASS')
timeline()
packet(bytes([0x6d,17,9,14,13,0xe0,7,1,1,7]))
tap(211,206);tap(295,184);shot('more26')
tap(130,149);tap(232,243)
log=run()
assert bytes([0x6d,26,17,9,14,13,0xe0,7,1,1,7]) in log
assert any(r[0]==0x62 and r[-1]==17 for r in log)
print('Style echo and extended reactions PASS')

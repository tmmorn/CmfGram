"""Small doubles for the exteraGram SDK. No account or real IPC involved."""
import sys,types,json
from pathlib import Path
from types import SimpleNamespace as NS
def module(name,**items):
    m=types.ModuleType(name);m.__dict__.update(items);sys.modules[name]=m
class Bundle(dict):
    putString=putBoolean=putParcelable=dict.__setitem__
    getString=getBoolean=dict.get
class Vector(list):
    get=list.__getitem__
    size=list.__len__
account=0
uid=123
sent=[]
config=NS(getClientUserId=lambda:uid)
ctrl=NS(getInputPeer=lambda d:d,getUser=lambda _:NS(first_name="Тест",last_name=""))
class Mock:
    def get_setting(self,k,d):return d
    def set_setting(self,k,v):pass
    def add_menu_item(self,o):return 1
class Provider:
    result=None
    job=None
    def call(self,uri,op,token,b):
        if op=='poll':return self.job
        self.result=b
provider=Provider()
long_msg="Сегодня проверяем чтение длинных сообщений. "*128+"Конец сообщения.\nВторая строка"
def request(req,cb,account):
    assert account==0 and req.limit==12 and req.peer==555
    cb(NS(users=Vector(),messages=Vector([NS(id=55,out=True,message=long_msg,date=100),NS(id=54,out=False,message="скрыто",date=100,noforwards=True)])),None)
module("client_utils",get_user_config=lambda a:config,get_messages_controller=lambda a:ctrl,get_selected_account=lambda:0,run_on_queue=lambda *a:None,PLUGINS_QUEUE="queue",send_request=request,send_text=lambda d,t,account,**kw:sent.append((d,t,account,kw)))
module("base_plugin",BasePlugin=Mock,MenuItemData=NS,MenuItemType=NS(CHAT_ACTION_MENU=1))
module("android_utils",run_on_ui_thread=lambda fn:fn())
module("ui.bulletin",BulletinHelper=NS(show_success=lambda *a:None,show_error=lambda x:(_ for _ in ()).throw(AssertionError(x))))
module("java.lang",Long=NS(valueOf=int))
module("android.os",Bundle=Bundle)
module("android.net",Uri=NS(parse=str))
lock=NS(appLocked=False,isWaitingForPasscodeEnter=False)
module("org.telegram.messenger",ApplicationLoader=NS(applicationContext=NS(getContentResolver=lambda:provider)),SharedConfig=lock)
module("org.telegram.tgnet",TLRPC=NS(TL_messages_getHistory=NS))
src=Path(__file__).resolve().parents[1]/"plugin"/"CmfGram.plugin"
exec(compile(src.read_text(),str(src),"exec"))
plugin=CmfGramPlugin();plugin.on_plugin_load();plugin.verified=lambda:True
plugin.toggle({"dialog_id":555})
provider.job=Bundle(active=True,token='123',peer='0:123:555',op='read')
plugin.poll()
assert provider.result["ok"] and len(json.loads(provider.result['messages']))==1
assert json.loads(provider.result['messages'])[0].endswith(long_msg)
provider.job.update(op='send',text='привет')
plugin.poll()
assert sent==[(555,'привет',0,{})]
provider.job.update(reply="55");plugin.poll()
assert sent[-1][3]=={"replyToMsg":55}
ctrl.getDialog=lambda d:NS(top_message=64,unread_count=1)
ctrl.dialogMessage={555:Vector([NS(messageOwner=NS(id=64,out=False,message="привет"))])}
assert plugin.snapshot(plugin.chosen[0])["preview"]=="привет"
ctrl.dialogMessage[555][0].messageOwner.noforwards=True
assert not plugin.snapshot(plugin.chosen[0])["incoming"]
class Reactions(Vector):
    add=list.append
TLRPC.TL_messages_sendReaction=lambda:NS(reaction=Reactions())
TLRPC.TL_reactionEmoji=NS
requests=[]
def send_request(req,cb,account):
    requests.append(req)
    cb(NS(),None)
provider.job.update(op="react",text="🔥",reply="55")
plugin.poll()
assert provider.result["ok"] and requests[0].msg_id==55 and requests[0].reaction[0].emoticon=="🔥" and requests[0].flags==1
provider.job.update(text="remove");plugin.poll()
assert requests[1].flags==0 and not requests[1].reaction
provider.job.update(text="invalid");plugin.poll()
assert len(requests)==2 and not provider.result["ok"]
# A request must refer to a previously selected, unprotected attachment.
photo = NS(media=NS(photo=NS(sizes=Vector([NS()]))))
voice = NS(media=NS(document=NS(attributes=Vector([NS(voice=True)]),size=200)))
assert plugin.media_kind(photo)=="photo" and plugin.media_kind(voice)=="voice"
for item in [NS(ttl_period=60),NS(media=NS(spoiler=True)),NS(media=NS(ttl_seconds=60)),NS(noforwards=True)]:
    assert not plugin.safe_message(item)
file = NS(isFile=lambda:True,length=lambda:200)
opened=[]
class FakeFD:
    MODE_READ_ONLY=7
    @staticmethod
    def open(f,how):
        assert f is file and how==7
        opened.append(how)
        return NS(close=lambda:opened.append('closed'))
loader=NS(getPathToAttach=lambda obj,cache:file,getPathToMessage=lambda obj:file)
sys.modules['org.telegram.messenger'].FileLoader=NS(getInstance=lambda a:loader,getClosestPhotoSizeWithSize=lambda *args:args[0][0])
sys.modules['android.os'].ParcelFileDescriptor=FakeFD
for op,owner in [('photo',photo),('voice',voice)]:
    plugin.media[('0:123:555',177)]=(time.monotonic()+10,op,owner)
    provider.job.update(op=op,reply="177")
    plugin.poll()
    assert provider.result["ok"] and provider.result["attachment"] and opened[-2:]==[7,'closed']
    provider.job.update(reply="178")
    plugin.poll()
    assert not provider.result['ok']
    owner.media.spoiler=True
    provider.job.update(reply="177")
    plugin.poll()
    assert not provider.result["ok"]
assert len(opened)==4
sys.modules["java.lang"].Integer=NS(valueOf=int)
TLRPC.TL_messages_editMessage=NS
TLRPC.TL_messages_deleteMessages=lambda:NS(id=Reactions())
TLRPC.TL_channels_deleteMessages=lambda:NS(id=Reactions())
applied=[]
ctrl.processUpdates=lambda *a:applied.append("update")
ctrl.deleteMessages=lambda *a:applied.append(a)
key="0:123:555"
own=NS(id=63,out=True,message="Исправь",from_id=NS(user_id=123))
assert plugin.access(key,own,123)=="e"
assert plugin.access(key,NS(id=64,out=False,message="Я"),123)=="i"
assert plugin.access(key,NS(id=65,out=True,message="Я",from_id=NS(user_id=456)),123)=="o"
assert plugin.access(key,NS(id=66,out=True,message="ж"*118),123)=="d"
assert plugin.access(key,NS(id=67,out=True,entities=Vector([1]),message="x"),123)=="d"
provider.job.update(op="edit",reply="63",text="Готово")
plugin.poll()
assert requests[-1].flags==2048 and requests[-1].message=="Готово" and requests[-1].id==63
assert applied==["update"] and provider.result['ok']
n=len(requests)
provider.job.update(op="delete")
for mid in (63,64,65,123456):
    provider.job.update(reply=str(mid))
    plugin.poll()
    assert not provider.result['ok'] and len(requests)==n
provider.job.update(reply="66")
plugin.poll()
assert requests[-1].revoke and requests[-1].id==[66] and provider.result['ok']
assert applied[-1]==([66],None,None,555,0,True,0,True)
ctrl.getChat=lambda *a:NS(title="Группа")
ctrl.getInputPeer=lambda did:NS(channel_id=-did) if did<0 else did
ctrl.getInputChannel=lambda cid:cid
plugin.toggle({"dialog_id":-777})
assert plugin.access("0:123:-777",own,123)=="e"
provider.job.update(peer="0:123:-777",reply="63")
plugin.poll()
assert requests[-1].channel==777 and requests[-1].id==[63] and provider.result['ok']
provider.job.update(peer=key,reply="63")
plugin.toggle({"dialog_id":-777})
plugin.access(key,own,123)
n=len(requests)
lock.appLocked=True;plugin.poll();lock.appLocked=False
assert not plugin.owned and len(requests)==n
print("Plugin edit and confirmed deletion, basic and channel dialogs, refusal on mismatch and repeat PASS")
assert not plugin.media
print("Photo/voice handles, deny missing/restricted files, release on lock PASS")
uid=124;plugin.poll();uid=123
plugin.toggle({'dialog_id':555});plugin.poll(False)
assert len(sent)==2 and not plugin.chosen
print("Plugin: select/history/filter/send/reject lock, account change and deselected peer PASS")
assert __version__=="4.0.0" and PLUGIN_BUILD=="26"
notices=[]
submitted=[]
tasks=[]
BulletinHelper.show_success=notices.append
def run_on_queue(fn,queue,delay):
    assert queue==PLUGINS_QUEUE and delay==0
    tasks.append(fn)
def handle(uri,op,token,b):
    if op=="selection":
        assert not b and token is None
        if step=="old":
            return Bundle()
        if step=="unavailable":
            raise RuntimeError("no bridge")
        return Bundle(step=step)
    assert op=="poll" and b["pluginBuild"]=="26"
    submitted.append(json.loads(b["peers"]))
    return Bundle(active=True)
provider.call=handle
for step,hint in (("pin","Показать PIN"),("open","PIN отключён"),("start","Запустить"),
                  ("ble","BLE ГОТОВ"),("busy","завершения"),("linked","Обнови"),
                  ("enable","Включи плагин"),("old","Проверь"),("unavailable","Проверь")):
    plugin.toggle({"dialog_id":555})
    tasks.pop(0)()
    assert "1/6" in notices[-1] and hint in notices[-1] and submitted[-1][0]["id"]==key
    assert ("Показать PIN" in notices[-1])==(step=="pin")
    plugin.toggle({"dialog_id":555})
    tasks.pop(0)()
    assert "0/6" in notices[-1] and not submitted[-1]
n=len(notices)
plugin.toggle({"dialog_id":555});plugin.toggle({"dialog_id":555})
tasks.pop(0)();tasks.pop(0)()
assert len(notices)==n+1 and "0/6" in notices[-1]
plugin.toggle({"dialog_id":555});lock.appLocked=True;tasks.pop(0)()
assert len(notices)==n+1
print("Plugin 4.0.0 build 26: setup hints, older bridge, no IPC response, rapid toggles and lock PASS")

lock.appLocked=False
provider.call=Provider.call.__get__(provider)
provider.job=Bundle(active=True,token='build23',peer=key,op='read')
ctrl.getDialog=lambda d:NS(top_message=65,unread_count=1,read_outbox_max_id=63)
ctrl.getPrintingString=lambda *a:"typing"
ctrl.getPrintingStringType=lambda *a:0
state=plugin.snapshot(plugin.chosen[0])
assert state["typing"] and state["read"]==63
original=NS(id=58,out=True,message="Will you be there?",date=100)
answer=NS(id=59,out=False,message="Yes",date=101,reply_to=NS(reply_to_msg_id=58))
def send_request(req,cb,account):
    cb(NS(users=Vector(),messages=Vector([answer,original])),None)
plugin.poll(False)
assert "«Will you be there?»\nYes" in json.loads(provider.result['messages'])[0]
original.noforwards=True
plugin.poll(False)
assert "Will you" not in provider.result['messages'] and '#58' in provider.result['messages']
TLRPC.TL_messages_sendMessage=lambda:NS(flags=0)
TLRPC.TL_inputReplyToMessage=NS
pending=[]
def send_request(req,cb,account):
    pending.append((req,cb))
provider.result=None
provider.job.update(op="send",text="Message",reply="59")
plugin.poll(False)
req,cb=pending.pop()
assert req.peer==555 and req.reply_to.reply_to_msg_id==59 and req.random_id and provider.result is None
cb(NS(),None)
assert json.loads(provider.result["messages"])==["sent"]
plugin.poll(False)
req,cb=pending.pop()
cb(None,NS())
assert not provider.result['ok']
print("Quotes, restricted source, typing, read cursor and confirmed sends PASS")
TLRPC.TL_messages_getMessages=lambda:NS(id=Reactions())
def send_request(req,cb,account):
    cb(NS(messages=Vector([NS(id=58,out=True,message="Old text",peer_id=NS(user_id=555))])),None)
plugin.older_quotes("q",key,0,555,NS(),["«#58»\nYes"],{58:[0]})
assert json.loads(provider.result['messages'])[0]=="«Old text»\nYes"
plugin.older_quotes("q",key,0,777,NS(),["«#58»\nYes"],{58:[0]})
assert "Old text" not in provider.result['messages']
print("Previous-page reply context limited to current dialog PASS")

import base64
class Buffer:
    def __init__(self,n): self.n=n
    def writeBytes(self,data): assert len(data)==self.n
    def rewind(self): pass
sys.modules['org.telegram.tgnet'].NativeByteBuffer=Buffer
module("android.util",Base64=NS(decode=lambda s,f:base64.b64decode(s)))
TLRPC.TL_boolTrue=type("Success",(),{})
TLRPC.TL_upload_saveFilePart=TLRPC.TL_messages_sendMedia=TLRPC.TL_inputFile=TLRPC.TL_documentAttributeAudio=NS
TLRPC.TL_inputMediaUploadedDocument=lambda:NS(attributes=Reactions())
uploads=[]
def send_request(req,cb,account):
    uploads.append(req)
    cb(TLRPC.TL_boolTrue(),None)
note=b'OggS'+bytes(24)+b'OpusHead'+bytes(66000)+b'OggS'+bytes(2)+(96000).to_bytes(8,'little')
plugin.recording("a",key,0,555,b'bad')
assert not uploads and not provider.result['ok']
plugin.recording("a",key,0,555,note)
assert len(uploads)==3 and uploads[-1].peer==555 and provider.result['ok']
assert uploads[-1].media.attributes[0].voice and uploads[-1].media.file.parts==2
print("Voice mock, two parts, malformed input and single send PASS")

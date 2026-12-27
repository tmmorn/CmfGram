"""Small doubles for the exteraGram SDK. No account or real IPC involved."""
import sys,types,json
from pathlib import Path
from types import SimpleNamespace as NS
def module(name,**items):
    m=types.ModuleType(name);m.__dict__.update(items);sys.modules[name]=m
class Bundle(dict):
    putString=putBoolean=dict.__setitem__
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
lock.appLocked=True;plugin.poll();lock.appLocked=False
uid=124;plugin.poll();uid=123
plugin.toggle({'dialog_id':555});plugin.poll(False)
assert len(sent)==2 and not plugin.chosen
print("Plugin: select/history/filter/send/reject lock, account change and deselected peer PASS")

#![cfg_attr(not(wp2_sim), no_std)]
#![no_main]
use cmf_wp2_app::{Api, BUTTON, CROWN, MESSAGE, PAUSE, RESUME, TOUCH_DOWN, TOUCH_MOVE, TOUCH_UP};
use wristgram::{self as wire, MAX};
const CODE_LEN: usize = 4;
#[used]
static SEED: [u8; 32] = *b"WRISTGRAM-SEED-PLACEHOLDER-00000";
fn material(pin: &[u8; 4]) -> [u8; 36] {
    let mut out = [0u8; 36];
    #[cfg(not(wp2_sim))]
    for i in 0..32 {
        out[i] = unsafe { core::ptr::read_volatile(SEED.as_ptr().add(i)) };
    }
    #[cfg(wp2_sim)]
    out[..32].copy_from_slice(b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789");
    out[32..].copy_from_slice(pin);
    out
}
cmf_wp2_app::entry!(main);
cmf_wp2_app::app_icon!();
const BG: u16 = 0x0000;
const TXT: u16 = 0xffff;
const MUTED: u16 = 0xbdf7;
const ACC: u16 = 0xef5d;
const TILE: u16 = 0x2104;
const WARN: u16 = 0xfbef;
#[derive(Clone, Copy)]
struct Buf<const N: usize> {
    b: [u8; N],
    n: usize,
}
impl<const N: usize> Buf<N> {
    const fn new() -> Self {
        Self { b: [0; N], n: 0 }
    }
    fn str(&self) -> &str {
        core::str::from_utf8(&self.b[..self.n]).unwrap_or("")
    }
    fn set(&mut self, s: &[u8]) {
        self.n = 0;
        if let Ok(t) = core::str::from_utf8(s) {
            for c in t.chars() {
                self.push(c)
            }
        }
    }
    fn push(&mut self, c: char) {
        let mut t = [0; 4];
        let x = c.encode_utf8(&mut t).as_bytes();
        if self.n + x.len() <= N {
            self.b[self.n..self.n + x.len()].copy_from_slice(x);
            self.n += x.len()
        }
    }
    fn pop(&mut self) {
        if let Some((i, _)) = self.str().char_indices().last() {
            self.n = i
        }
    }
    fn clear(&mut self) {
        self.n = 0;
    }
}
#[derive(Clone, Copy)]
struct Chat {
    read:u32,typing:u32,star:bool,alias:u64,unread:u16,held:bool,photo:bool,face:[u8;72],
    id: u32,
    title: Buf<38>,
    preview: Buf<43>,
}
impl Chat {
    const fn new() -> Self {
        Self {
            read:0,typing:0,star:false,alias:0,unread:0,held:false,photo:false,face:[0;72],id: 0,
            title: Buf::new(),
            preview: Buf::new(),
        }
    }
}
#[derive(Clone, Copy, PartialEq)]
enum Page {
    Code,
    Wait,
    List,
    Compose,
    Confirm,
    Sending,
    Result,
    Loading,
    History,
    Voice,
    Error,Quick,Editing,React,Media,Feed,Actions,Delete,
}
mod feed;
mod capture;
mod offline;
mod views;
use cmf_wp2_app::adpcm;
use capture::Voice as Capture;
// The app is single-threaded. Keep the 0.5 s BLE queue off the loader stack.

// The launcher owns its copy of the icon. Reuse disjoint pixel regions only
// on our single app task. Never use the descriptor or reference the icon here.
fn arena(at:usize)->*mut u8{
    #[cfg(wp2_sim)] static mut RAM:[u8;27664]=[0;27664];
    #[cfg(wp2_sim)] let p=core::ptr::addr_of_mut!(RAM);
    #[cfg(not(wp2_sim))] let p=core::ptr::addr_of_mut!(WP2_ICON);
    unsafe{p.cast::<u8>().add(32+at)}
}
fn frames()->*mut [[u8;89];24]{arena(9400).cast()}
fn uppercase_key(c:char)->char{match c{'а'..='я'=>char::from_u32(c as u32-32).unwrap_or(c),'ё'=>'Ё',_=>c.to_ascii_uppercase()}}

struct Stream {
    mic:Option<Capture>, codec:adpcm::State, head:usize, count:usize, pos:usize, seq:u16, last:u32,
}
impl Stream {
    fn push(&mut self,v:i16){
        if self.count>=24 {self.count=25;return;}
        let f=unsafe{&mut (*frames())[(self.head+self.count)%24]};
        if self.pos==0 {
            f[0]=0x61; f[1..3].copy_from_slice(&self.seq.to_le_bytes());
            f[3..5].copy_from_slice(&self.codec.predictor.to_le_bytes());f[5]=self.codec.index;
        }
        let i=6+self.pos/2;
        let c=self.codec.encode(v);
        if self.pos%2==0{f[i]=c;}else{f[i]|=c<<4;}
        self.pos+=1;
        if self.pos==166{self.seq=self.seq.wrapping_add(1);self.count+=1;self.pos=0;}
    }
    fn close(&mut self,a:&Api){if self.mic.take().is_some(){Capture::stop(a);}}
}
static mut TINT:u16=0xf9a6;
fn accent()->u16{unsafe{TINT}}
struct State {
    slots:[u8;4],size:u8,wide:u8,mode:u8,from_feed:bool,note:bool,recorded:bool,queued:u64,probe:u32,qtime:u32,qtext:Buf<234>,
    delay:u8,wait_seconds:u8,remaining:u8,pending:u32,battery_at:u32,probing:bool,feed:feed::Feed,quiet:bool,
    archive:offline::Archive,pic:views::Picture,full:bool,
    mic_source:u8,mic_start:u32,meter_tick:u32,levels:[u8;23],peak:u8,
    transition:u32,frame_at:u32,link:u8,
    cached:Buf<234>,owner:u64,expires:u32,choice:u8,reacting:bool,
    stream: Option<Stream>,
    first_block:bool,quote:u8, plugin:bool, quick:u8, alert:Buf<43>,buzz:u32,until:u32,last:u32,ping:u32,retry:u32,newer:bool,
    sheet: u16,
    sheets: u16,
    target: u16,
    target_msg: u8,
    part: [u8; 471],
    next: u8,
    parts: u8,
    msg: Buf<471>,
    pos: u8,
    num: u8,
    review:bool,more:bool,beat:u32,
    listening: bool,
    page: Page,
    code: Buf<CODE_LEN>,
    epoch: u64,
    ks: [u8; 32],
    kr: [u8; 32],
    salt: Option<[u8; 8]>,
    tx: u32,
    rx: u32,
    chats: [Chat; 6],
    count: usize,
    idx: usize,
    perm: bool,
    draft: Buf<234>,
    lang: u8,
    upper: bool,
    deadline: u32,
    status: &'static str,
    result: bool,
}
impl State {
    const fn new() -> Self {
        Self {
            slots:[0,1,2,3],size:0,wide:0,mode:0,from_feed:false,note:false,recorded:false,queued:0,probe:0,qtime:0,qtext:Buf::new(),delay:0,wait_seconds:0,remaining:0,pending:0,battery_at:0,probing:false,feed:feed::Feed::new(),quiet:false,
            archive:offline::Archive::new(),pic:views::Picture::new(),full:false,
            mic_source:0,mic_start:0,meter_tick:0,levels:[0;23],peak:0,transition:0,frame_at:0,link:0,
            cached:Buf::new(),owner:0,expires:0,choice:255,reacting:false,first_block:true,quote:255,plugin:false,quick:0,alert:Buf::new(),buzz:0,until:0,last:0,ping:0,retry:0,newer:false,
            sheet: 0,
            sheets: 1,
            target: 0,
            target_msg: 0,
            part: [0; 471],
            next: 0,
            parts: 0,
            msg: Buf::new(),
            pos: 0,
            num: 0,
            review:false,more:false,beat:0,
            listening: false, stream:None,
            page: Page::Code,
            code: Buf::new(),
            epoch: 0,
            ks: [0; 32],
            kr: [0; 32],
            salt: None,
            tx: 0,
            rx: 0,
            chats: [Chat::new(); 6],
            count: 0,
            idx: 0,
            perm: false,
            draft: Buf::new(),
            lang: 1,
            upper: true,
            deadline: 0,
            status: "Введите код с телефона",
            result: false,
        }
    }
    fn remember(&mut self,a:&Api){
      if !self.feed.editing && self.idx<self.count && self.chats[self.idx].alias!=0 && self.draft.n>0 {
       self.cached=self.draft;self.owner=self.chats[self.idx].alias;self.expires=a.now().wrapping_add(1800000);
      }
    }
    fn connect(&mut self, api: &Api) {
        if matches!(self.page,Page::Compose|Page::Confirm){self.remember(api);}
        self.reacting=false;
        if self.code.n != 4 {
            self.status = lang("Нужны 4 цифры","Enter 4 digits");
            return;
        }
        self.probing=false;
        if material(&self.code.b)[9] == b'-' {
            self.status = lang("Сохрани файл из APK","Save from the APK");
            return;
        }
        self.epoch = match self.epoch.checked_add(1) {
            Some(x) => x,
            None => {
                self.status = lang("Сбросьте код","Reset PIN");
                return;
            }
        };
        self.pending=0;self.delay=0;self.probe=0;self.mode=0;self.lost_link(api);self.feed.close();self.feed.modern=false;self.full=false;self.pic.clear();self.link=0;self.listening=false;
        if !self.persist(api) {
            self.status = lang("Ошибка памяти часов","Watch memory error");
            return;
        }
        self.ks = wire::key(&material(&self.code.b), b'W');
        self.kr = wire::key(&material(&self.code.b), b'P');
        self.salt = None;
        self.tx = 0;
        self.rx = 0;
        self.chats = [Chat::new(); 6];
        self.count = 0;
        self.idx = 0;
        self.retry=api.now();self.last=api.now();self.ping=api.now();self.review=false;self.quote=255;self.alert.clear();
        self.page = Page::Wait;
        self.deadline = api.now().wrapping_add(12000);
        self.status = lang("Подключаю телефон","Connecting");
        let mut hello=wire::hello(self.epoch);
        if &self.code.b==b"AUTO"{hello[2]=b'A';}
        let r = api.send(&hello);
        if r != 0 {
            self.deadline = 0;
            self.status = if r == -107 {
                lang("Жду Bluetooth","Waiting for BLE")
            } else {
                lang("Не удалось отправить HELLO","HELLO failed")
            };
        }
    }
    // On each open, try the provisioned, phone-authorized mode. A phone
    // requiring digits will never send an automatic challenge. Only a
    // verified response can leave the keypad without a manual entry.
    fn open_link(&mut self,api:&Api){
        self.code.set(b"AUTO");
        self.connect(api);
        if self.page==Page::Wait{
            pin(self);self.probing=true;self.deadline=api.now().wrapping_add(480);
        }
    }
    fn mic_error(&mut self,a:&Api,msg:&str){
        if let Some(mut t)=self.stream.take(){t.close(a);}
        self.send(a,&[0x42]);self.page=Page::Error;self.msg.set(msg.as_bytes());
        self.listening=false;self.deadline=0;a.keep_screen_on(false);
    }
    fn pump(&mut self,a:&Api)->bool{
        let Some(mut t)=self.stream.take() else{return false};
        if self.page!=Page::Voice {t.close(a);return false;}
        let mut dirty=false;
        if let Some(mut m)=t.mic.take(){
            let cold=m.channels==0;
            let rc=m.pump(a,|v|t.push(v));
            if rc>0{t.last=a.now();}
            let started=m.received();
            let ready=m.channels!=0;
            if cold&&m.channels!=0{self.status=lang("Говори в часы","Speak to watch");dirty=true;}
            t.mic=Some(m);
            if rc<0||a.now().wrapping_sub(t.last)>(if started{3000}else{6000}) {
                t.close(a);self.mic_error(a,if rc== -22||rc== -95{lang("M1 · Загрузчик CMF без доступа к микрофону","M1 · Loader has no mic access")}else if rc== -12{lang("M2A · Не запустилась запись. Перезагрузи часы","M2A · Reboot watch and retry")}else if rc<0{lang("M2B · Ошибка чтения микрофона","M2B · Mic read error")}else if !started{lang("M2C · За 6 секунд нет данных от микрофона","M2C · No audio in 6 seconds")}else if !ready{lang("M2D · Звук пропал при запуске","M2D · Audio lost at start")}else{lang("M2E · Поток звука прерван","M2E · Stream stopped")});return true;
            }
        }
        if t.count>24{t.close(a);self.mic_error(a,lang("M3 · Медленная связь с телефоном","M3 · Slow link"));return true;}
        for _ in 0..4 {
            if t.count==0{break;}
            if !self.send(a,unsafe{&(*frames())[t.head]}){break;}
            t.head=(t.head+1)%24;t.count-=1;
        }
        if t.mic.is_none()&&t.count==0&&self.send(a,&[0x41,t.seq as u8,(t.seq>>8) as u8]){
            self.status=lang("Распознаю речь","Transcribing");return true;
        }
        self.stream=Some(t);dirty
    }
    fn send(&mut self, api: &Api, plain: &[u8]) -> bool {
        let Some(s) = self.salt else { return false };
        let Some(seq) = self.tx.checked_add(1) else {
            return false;
        };
        self.tx = seq;
        let mut packet = [0; 128];
        let Some(n) = wire::seal(&self.ks, b'W', self.epoch, s, seq, plain, &mut packet) else {
            return false;
        };
        api.send(&packet[..n]) == 0
    }
    fn request(&mut self, api: &Api) {
        self.feed.close();self.reacting=false;self.review=false;self.full=false;self.archive.viewing=false;self.pic.clear();
        self.count = 0;
        self.idx = 0;
        self.status = lang("Загружаю чаты","Loading chats");
        if !self.send(api, &[0x10]) {
            self.page = Page::Wait;
            self.status = lang("Связь потеряна","Connection lost");
            self.deadline = 0;
        } else {
            self.deadline = api.now().wrapping_add(10000);
            self.page = Page::List;
        }
    }
    fn receive(&mut self, api: &Api, p: &[u8]) {
        let mut d = [0; MAX];
        let Some((n, s, seq)) =
            wire::open(&self.kr, b'P', self.epoch, self.salt, self.rx, p, &mut d)
        else {
            return;
        };
        if self.salt.is_none() {
            if d[0] != 1 || n != 1 || !matches!(self.page,Page::Wait|Page::Code) {
                return;
            }
            if self.page==Page::Code {
                if self.archive.viewing||self.code.n!=0||!self.probing{return;}
                self.code.set(b"AUTO");self.probing=false;self.deadline=0;
            }
            self.salt = Some(s);
            self.rx = seq;
            self.request(api);
            return;
        }
        self.rx=seq;self.last=api.now();self.ping=self.last;self.link=2;self.touch_archive(api);
        self.quiet=matches!(d[0],0x57|0x5e|0x64|0x46)||(d[0]==0x72&&n>=3&&d[1]+1!=d[2]&127);
        match d[0] {
            0x6d if n==10=>{
                for i in 0..4{self.slots[i]=d[1+i].min(17);}
                unsafe{TINT=u16::from_le_bytes([d[5],d[6]]);}
                self.size=d[7].min(2);self.wide=d[8].min(2);self.mode=d[9];
                if self.mode&2==0{self.queued=0;self.qtext.clear();self.probe=0;}
                let mut ack=[0x6d;11];ack[1]=26;ack[2..].copy_from_slice(&d[1..10]);self.send(api,&ack);
            }
            0x6e if n==5&&self.probe!=0&&self.page==Page::Confirm&&self.idx<self.count&&self.chats[self.idx].id==u32::from_le_bytes(d[1..5].try_into().unwrap())=>{
                self.probe=0;self.queued=0;self.qtext.clear();self.submit(api);
            }
            0x6f if n==1&&self.note&&self.page==Page::Voice=>{
                self.listening=false;self.recorded=true;self.deadline=api.now().wrapping_add(55000);
            }
            0x4b if self.page==Page::Voice=>{if let Some(mut t)=self.stream.take(){t.close(api);}self.listening=false;}
            0x7c if n==4=>{
                let changed=unsafe{ENGLISH!=(d[3]!=0)};
                unsafe{ENGLISH=d[3]!=0;}
                if changed{self.archive.dirty=true;self.persist(api);}
                self.delay=d[1].min(10);self.battery_at=api.now();
                let level=api.battery().map(|b|[0x7d,b.percent,b.charging as u8]).unwrap_or([0x7d,255,0]);self.send(api,&level);
            }
            0x7e if n==10&&self.plugin=>{
                let id=u32::from_le_bytes(d[1..5].try_into().unwrap());
                for c in &mut self.chats[..self.count] {
                    if c.id==id{
                        c.read=u32::from_le_bytes(d[5..9].try_into().unwrap());
                        c.typing=if d[9]!=0{api.now()}else{0};
                    }
                }
            }
            0x7f if n==2&&self.page==Page::Voice&&(d[1] as usize)<self.count=>{
                self.idx=d[1] as usize;self.quote=255;self.next=0;self.target=0;self.target_msg=0;
            }
            0x73 if n==2=>{
                if !self.feed.modern{self.send(api,concat!("\x7b",env!("CARGO_PKG_VERSION")).as_bytes());}
                self.feed.modern=true;self.feed.eco=d[1]!=0;
            }
            0x72 if n>=8&&self.page==Page::Loading=>self.row(api,&d[..n]),
            0x78 if n==2&&matches!(self.page,Page::Sending|Page::Result)=>{
                if d[1]==0{if self.idx<self.count{
                    self.forget_chat(api,self.chats[self.idx].alias);self.chats[self.idx].preview.clear();
                }
                self.feed.close();self.msg.clear();self.draft.clear();}
                if self.page==Page::Sending{
                    self.deadline=0;self.page=Page::Result;self.result=d[1]==0;
                    self.status=if self.result{lang("Готово","Done")}else{lang("Не подтверждено","Unconfirmed")};
                }
            }
            0x70 if n<=12&&self.page==Page::List&&self.alert.n==0=>{
                // Display once on the chat list. Never cover a message or recording.
                if d[1..n].iter().all(|c|c.is_ascii_alphanumeric()||*c==b'.'||*c==b'-'){
                    self.alert.set(lang("Доступна ","Update ").as_bytes());
                    if n==1||n>7{self.alert.set(lang("Новая версия","New version").as_bytes());}
                    else{for x in &d[1..n]{self.alert.push(*x as char);}}
                    self.until=api.now().wrapping_add(5500);
                    self.send(api,&[0x71]);
                }
            }
            0x5d if n==15=>self.retention(api,&d[..n]),
            0x5e=>self.receive_cache(&d[..n]),
            0x5f=>{
             self.reconcile(api);
             if self.page==Page::List&&self.queued!=0&&self.mode&2!=0&&self.plugin&&api.now().wrapping_sub(self.qtime)<600000{
              if let Some(i)=self.chats[..self.count].iter().position(|c|c.alias==self.queued){
               self.idx=i;self.draft=self.qtext;self.quote=255;self.owner=0;self.cached.clear();self.page=Page::Confirm;self.check_link(api);
              }
             }
            },
            0x64 if n==2&&self.listening&&self.page==Page::Voice=>{self.peak=d[1];}
            0x66|0x67|0x68|0x6a|0x6b=>self.receive_media(api,&d[..n]),
            0x13 if n == 3 && self.page == Page::List => {
                self.count = 0;
                self.idx = 0;
                self.plugin=d[1]==2;self.perm = d[1] != 0;
                self.deadline = 0;
                self.status = if d[1] == 3 {
                    lang("Разблокируй exteraGram","Unlock exteraGram")
                } else if d[1] == 2 && d[2] == 0 {
                    lang("Выбери чат в плагине","Select in plugin")
                } else if !self.perm {
                    lang("Разрешите уведомления","Allow notifications")
                } else if d[2] == 0 {
                    lang("Нет чатов для ответа","No chats to reply to")
                } else {
                    lang("Выберите чат","Select a chat")
                };
            }
            0x11 if n >= 7 && self.page == Page::List => {
                let i = d[1] as usize;
                let id = u32::from_le_bytes(d[2..6].try_into().unwrap());
                let l = d[6] as usize;
                if i < 6 && l <= 38 && 7 + l <= n && id != 0 {
                    self.chats[i]=Chat::new();self.chats[i].id = id;
                    self.chats[i].title.set(&d[7..7 + l]);
                    self.chats[i].preview.set(&d[7 + l..n]);
                    self.count = self.count.max(i + 1);
                    self.status = lang("Выберите чат","Select a chat");
                }
            }
            0x58 if (n==16||n==88)&&self.plugin=>{
                let id=u32::from_le_bytes(d[1..5].try_into().unwrap());
                for c in &mut self.chats[..self.count] {
                    if c.id==id{
                        c.alias=u64::from_le_bytes(d[5..13].try_into().unwrap());
                        c.unread=u16::from_le_bytes([d[13],d[14]]);
                        c.held=d[15]&1!=0;c.star=d[15]&2!=0;c.photo=n==88;
                        if c.photo{c.face.copy_from_slice(&d[16..88]);}
                    }
                }
            }
            0x62 if n==2&&self.reacting&&self.page==Page::Sending=>{
                self.reacting=false;self.deadline=0;self.page=if self.from_feed{Page::Feed}else{Page::History};
                self.alert.set(if d[1]!=0{lang("Не принято","Failed")}else if self.choice==6{lang("Убрано","Removed")}else{lang("Готово","Done")}.as_bytes());
                self.until=api.now().wrapping_add(2300);
            }
            0x5c=>{self.queued=0;self.probe=0;self.qtext.clear();self.feed.close();self.purge(api);self.full=false;self.pic.clear();self.owner=0;self.cached.clear();self.reacting=false;self.page=Page::List;self.count=0;self.chats=[Chat::new();6];self.draft.clear();self.msg.clear();self.alert.clear();self.review=false;self.deadline=0;api.keep_screen_on(false);}
            0x55 if n>=6=>{
                let id=u32::from_le_bytes(d[1..5].try_into().unwrap());
                for i in 0..self.count {
                    if self.chats[i].id==id {
                        if d[5]!=2{self.alert.set(self.chats[i].title.str().as_bytes());}
                        self.chats[i].preview.set(&d[6..n]);
                        if d[5]!=2{self.until=api.now().wrapping_add(4800);}
                        if self.idx==i {
                            self.newer=true;
                            if self.mode&1!=0&&self.page==Page::Feed&&self.first_block&&self.pos==0&&!self.feed.eco{self.open(api,false,255);}else if self.mode&1!=0&&!self.feed.eco&&self.page==Page::History&&!self.full&&self.sheet==0&&!self.review&&self.pos==0&&self.first_block {self.open(api,false,255);}
                        }
                        if d[5]==1 {api.vibrate(550,180);self.buzz=api.now().wrapping_add(160);}
                    }
                }
            }
            0x56 if n>2&&self.page==Page::Quick&&self.quick==d[1]=>{self.draft.set(&d[2..n]);self.deadline=0;}
            0x5a if self.page==Page::Loading=>{self.deadline=0;self.page=if self.feed.n>0{Page::Feed}else{Page::History};api.keep_screen_on(false);self.alert.set(lang("Начало чата","Start of chat").as_bytes());self.until=api.now().wrapping_add(2500);}
            0x43 if self.page == Page::Voice && !self.listening && self.stream.is_none() => {
                if n>1&&d[1]==2{
                    let (mic,rc)=Capture::start(api);
                    if rc<0 {self.mic_error(api,if rc== -95||rc== -22{lang("M1 · Загрузчик CMF без доступа к микрофону","M1 · Loader has no mic access")}else{lang("M2 · Микрофон занят","M2 · Mic busy")});return;}
                    self.stream=Some(Stream{mic:Some(mic),codec:adpcm::State::default(),seq:0,count:0,head:0,pos:0,last:api.now()});
                }
                self.mic_source=if n>1{d[1]}else{0};self.mic_start=api.now();self.levels.fill(0);self.peak=0;
                self.listening = true;
                self.status = if self.stream.is_some(){lang("Настройка звука","Audio setup")}else if n>1&&d[1]==1 {lang("Говори в телефон","Speak to phone")}else{lang("Говори до кнопки Стоп","Speak until Stop")};
                self.beat=api.now();
                self.deadline = api.now().wrapping_add(23000);
            }
            0x46 if self.listening && self.page==Page::Voice => self.deadline=api.now().wrapping_add(23000),
            0x4f if n > 1 && matches!(self.page, Page::Voice | Page::Loading | Page::Editing | Page::Sending) => {
                if let Some(mut t)=self.stream.take(){t.close(api);}self.msg.set(&d[1..n]);
                self.page = Page::Error;
                self.deadline = 0;
                api.keep_screen_on(false);
            }
            0x34 | 0x36 | 0x75 | 0x44 | 0x47 | 0x4a
                if n >= 5
                    && ((d[0]==0x75&&self.feed.editing&&self.page==Page::Loading&&d[1]==self.quote)||(matches!(d[0],0x47|0x4a)&& n>=9 && matches!(self.page,Page::Voice|Page::Loading|Page::Sending|Page::Editing)) || (d[0] == 0x44 && self.page == Page::Voice)
                        || (d[0] == if self.full{0x36}else{0x34} && n >= 9 && self.page == Page::Loading)) =>
            {
                if matches!(d[0],0x34|0x36){self.pic.kind=d[2]>>6;d[2]&=63;}
                let i = d[3];
                let total = d[4];
                let header = if !matches!(d[0],0x44|0x75) { 9 } else { 5 };
                let len = n - header;
                if header == 9 {
                    let sheet = u16::from_le_bytes([d[5], d[6]]);
                    let pages = u16::from_le_bytes([d[7], d[8]]);
                    if sheet >= pages || sheet != self.target || (self.target_msg!=253 && d[1] != self.target_msg) {
                        return;
                    }
                    if i == 0 {
                        self.sheet = sheet;
                        self.sheets = pages;
                    }
                    if sheet != self.sheet || pages != self.sheets {
                        return;
                    }
                }
                let at = i as usize * 78;
                if total == 0
                    || total > if d[0]==0x36 {7}else{3}
                    || at+len>self.part.len()
                    || i != self.next
                    || i >= total
                    || len > 78
                    || (i + 1 < total && len != 78)
                    || d[2] == 0
                    || d[2] > 12
                    || d[1] >= d[2]
                {
                    return;
                }
                if i == 0 {
                    self.parts = total;
                    self.pos = d[1];
                    self.num = d[2];
                }
                if self.parts != total || self.pos != d[1] || self.num != d[2] {
                    return;
                }
                self.part[at..at + len].copy_from_slice(&d[header..n]);
                self.next += 1;
                if i + 1 == total {
                    api.keep_screen_on(false);
                    self.deadline = 0;
                    if header==9 {
                        self.review=!matches!(d[0],0x34|0x36);
                        self.more=d[0]==0x4a;
                        self.msg.set(&self.part[..at + len]);
                        self.page = Page::History;
                    } else {
                        self.draft.set(&self.part[..at + len]);
                        self.lang = if unsafe{ENGLISH}{1}else{0};
                        self.upper = false;
                        self.page = if d[0]==0x75{Page::Compose}else{Page::Confirm};
                    }
                }
            }
            0x21 if n == 2 && self.page == Page::Sending => {
                self.deadline = 0;
                self.page = Page::Result;
                self.result = d[1] == 0||d[1]==4;
                self.status = match d[1] {
                    0 => lang("Передано exteraGram","Sent to exteraGram"),
                    4 => lang("Отправлено","Sent"),
                    1 => lang("Уведомление исчезло","Notification gone"),
                    2 => lang("Клиент отклонил ответ","Client rejected"),
                    _ => lang("Ошибка отправки","Send error"),
                };
                if !self.result && !self.review {self.remember(api);}
                if self.result {
                    self.draft.clear();
                }
            }
            _ => {}
        }
    }
    fn turn(&mut self, api: &Api, dir: i16) {
        if self.page != Page::History {
            return;
        }
        let target = (self.sheet as i32 + dir as i32).clamp(0, self.sheets as i32 - 1) as u16;
        if target != self.sheet {
            self.request_page(api, false, self.pos, target);
        }
    }
    fn open(&mut self, api: &Api, voice: bool, offset: u8) {
        self.full=false;self.review=false;self.msg.clear();self.pic.kind=0;
        self.request_page(api, voice, offset, 0);
    }
    fn request_page(&mut self, api: &Api, voice: bool, offset: u8, target: u16) {
        if self.idx >= self.count || self.chats[self.idx].id == 0 {
            return;
        }
        let mut p = [0u8; 8];
        p[0] = if voice {0x45} else if self.feed.modern&&self.plugin&&offset>=253 {0x72} else if self.full {0x36} else {0x33};
        p[1..5].copy_from_slice(&self.chats[self.idx].id.to_le_bytes());
        if !voice {self.quote=255;if offset==255{self.first_block=true;self.newer=false;}if offset==254&&!self.feed.modern{self.first_block=false;}}
        p[5] = if voice {self.quote}else{offset};
        p[6..8].copy_from_slice(&target.to_le_bytes());
        self.target = target;
        self.target_msg = if offset >= 254 { 0 } else { offset };
        self.next = 0;
        self.parts = 0;
        self.listening = false;
        let req=[0x48,target as u8,(target>>8) as u8];
        if voice {self.note=offset==1;self.recorded=false;p[6]=if self.note{4}else{3};}
        if !self.send(api, if self.review {&req} else if voice { &p[..7] } else { &p[..8] }) {
            self.page = Page::Wait;
            self.status = lang("Нет связи","Offline");
            self.deadline = 0;
            return;
        }
        self.page = if voice { Page::Voice } else { Page::Loading };
        self.deadline = api.now().wrapping_add(if voice { 35000 } else { 22000 });
        self.status = if voice {
            lang("Включаю микрофон","Starting mic")
        } else {
            lang("Загружаю историю","Loading history")
        };
        api.keep_screen_on(true);
    }
    fn check_link(&mut self,a:&Api){
      self.queued=self.chats[self.idx].alias;
      self.qtext=self.draft;self.probe=a.now().max(1);
      let mut cmd=[0x6e,0,0,0,0];cmd[1..].copy_from_slice(&self.chats[self.idx].id.to_le_bytes());self.send(a,&cmd);
    }
    fn submit(&mut self, api: &Api) {
        if self.draft.n == 0 || self.idx >= self.count {
            return;
        }
        let id = self.chats[self.idx].id.to_le_bytes();
        let total = self.draft.n.div_ceil(78);
        let mut data = [0; MAX];
        data[0] = if self.feed.editing{0x76}else if self.quote==255{0x20}else{0x23};
        data[1..5].copy_from_slice(&id);
        data[6] = total as u8;
        for i in 0..total {
            let at = i * 78;
            let n = (self.draft.n - at).min(78);
            data[5] = i as u8;
            data[7..7 + n].copy_from_slice(&self.draft.b[at..at + n]);
            let extra=if self.feed.editing {
                data[7+n..11+n].copy_from_slice(&self.feed.id(self.quote).to_le_bytes());4
            }else{data[7+n]=self.quote;(self.quote!=255) as usize};
            if !self.send(api, &data[..7 + n + extra]) {
                self.page = Page::Result;
                self.result = false;
                self.remember(api);self.status = lang("Связь прервана","Lost connection");
                self.deadline = 0;
                return;
            }
        }
        self.page = Page::Sending;
        self.status = lang("Ожидаю Android","Waiting for Android");
        self.deadline = api.now().wrapping_add(23000);
    }
}
// All positions use the 466px panel documented by the SDK, scaled to the actual API dimensions.
fn rect(a: &Api, x: i16, y: i16, w: u16, h: u16, c: u16) {
    a.rect(
        (x as i32 * a.width as i32 / 466) as i16,
        (y as i32 * a.height as i32 / 466) as i16,
        ((w as u32 * a.width as u32) / 466) as u16,
        ((h as u32 * a.height as u32) / 466) as u16,
        c,
    );
}
fn txt(a: &Api, x: i16, y: i16, t: &str, c: u16) {
    views::textrow(a,x,y,t,c)
}
fn center(a: &Api, y: i16, t: &str, c: u16) {
    let n = t.chars().count().min(27);
    txt(a, 233 - (n as i16 * 8), y, t, c)
}

fn tile(a:&Api,x:i16,y:i16,w:u16,h:u16,r:u16,fill:u16){
    let radius=r.min(w/2).min(h/2);
    if h>2*radius {rect(a,x,y+radius as i16,w,h-2*radius,fill);}
    let mut inset=radius;
    for row in 0..radius {
        let d=radius-row-1;
        while inset>0 && (radius-inset+1)*(radius-inset+1)+d*d<=radius*radius {inset-=1;}
        rect(a,x+inset as i16,y+row as i16,w-2*inset,1,fill);
        rect(a,x+inset as i16,y+h as i16-1-row as i16,w-2*inset,1,fill);
    }
}
fn pip(a:&Api,x:i16,y:i16,c:u16){rect(a,x-3,y-5,6,10,c);rect(a,x-5,y-3,10,6,c);}
fn dotnum(a:&Api,y:i16,t:&str){
    const DIGITS:[[u8;7];11]=[
    [14,17,17,17,17,17,14],[4,12,4,4,4,4,14],[14,17,1,2,4,8,31],
    [30,1,1,14,1,1,30],[2,6,10,18,31,2,2],[31,16,16,30,1,1,30],[14,16,16,30,17,17,14],
    [31,1,2,4,8,8,8],[14,17,17,14,17,17,14],[14,17,17,15,1,1,14],[1,1,2,4,8,16,16]];
    let mut x=233-t.len() as i16*12+2;
    for v in t.bytes(){
        if v==b':'{rect(a,x+7,y+6,5,5,accent());rect(a,x+7,y+18,5,5,accent());}
        else if v==b'-' {rect(a,x,y+24,18,3,0x8410);}
        else if v==b'/'||v.is_ascii_digit(){
            let id=if v==b'/'{10}else{(v-b'0') as usize};
            for (r,bits) in DIGITS[id].iter().enumerate(){for k in 0..5{if bits&(16>>k)!=0{rect(a,x+k*4,y+r as i16*4,3,3,if id==10{0x8410}else{ACC});}}}
        }
        x+=24;
    }
}
fn button(a:&Api,x:i16,y:i16,w:u16,h:u16,t:&str,active:bool){
    let arrow=t=="<"||t==">";
    let main=matches!(t,"Сохранить"|"Save"|"Отправить"|"Send"|"Читать"|"Read"|"Отправить часть"|"Send part"|"Повторить"|"Retry"|"Выбрать"|"Choose"|"OK"|"Проверить"|"Check"|"Стоп"|"Stop") ||
      (active&&matches!(t,"Обновить"|"Refresh"|"К чатам"|"Chats"));
    let fill=if matches!(t,"Удалить"|"Delete"){0xa8e4}else if main||arrow&&active{accent()}else if matches!(t,"Голос"|"Voice"){0x39c7}else{TILE};
    let ink=if main||arrow&&active{if (fill>>11)*3+((fill>>5)&63)*3+(fill&31)>150{BG}else{TXT}}else if !active&&matches!(t,"Старее"|"Older"|"Новее"|"Newer"){MUTED}else{TXT};
    let cx=x+w as i16/2;let cy=y+h as i16/2;
    if arrow {
        let d=h.min(w);
        tile(a,cx-d as i16/2,y,d,d,d/2,fill);
        let sign=if t=="<"{-1}else{1};
        for r in -2i16..=2 {rect(a,cx+(4-r.abs()*5)*sign-2,cy+r*5-2,4,4,ink);}
        return;
    }
    tile(a,x,y,w,h,if w<40{6}else if w>220{17}else{13},fill);
    let dot=matches!(t,"Голос"|"Voice"|"Новые!"|"New!"|"Стоп"|"Stop");
    let tx=cx-t.chars().count() as i16*8+if dot{9}else{0};
    if dot{pip(a,tx-14,cy,accent());}
    txt(a,tx,cy-8,t,ink);
}
fn lines(a: &Api, x: i16, y: i16, s: &str, cols: usize, rows: usize, c: u16) {
    let mut left = s;
    for row in 0..rows {
        if left.is_empty() {
            break;
        }
        let cut = left
            .char_indices()
            .nth(cols)
            .map(|p| p.0)
            .unwrap_or(left.len());
        let mut end = cut;
        if let Some(i) = left[..cut].find('\n') {
            end = i;
        } else if cut < left.len() && !left[cut..].starts_with(' ') {
            if let Some(i) = left[..cut].rfind(' ') {
                let room = (rows - row - 1) * cols;
                if i > 0 && left[i..].trim_start().chars().count() <= room {
                    end = i;
                }
            }
        }
        views::textrow(a,x,y+row as i16*20,&left[..end],c);
        left = left[end..].trim_start();
    }
}
const RU: [&str; 3] = ["йцукенгшщзх", "фывапролджэ", "ячсмитьбюёъ"];
const EN: [&str; 3] = ["qwertyuiop", "asdfghjkl", "zxcvbnm"];
const NUM: [&str; 3] = ["1234567890", ".,!?-:;()@", "_+/=*#%&\""];
fn keys(s: &State) -> &'static [&'static str; 3] {
    match s.lang {
        0 => &RU,
        1 => &EN,
        _ => &NUM,
    }
}
fn print_key(a: &Api, x: i16, y: i16, c: char, upper: bool) {
    let mut b = [0; 4];
    let ch = if upper {
        uppercase_key(c)
    } else {
        c
    };
    button(a, x, y, 34, 40, ch.encode_utf8(&mut b), false)
}
fn keyboard(a: &Api, s: &State) {
    for (r, row) in keys(s).iter().enumerate() {
        let n = row.chars().count() as i16;
        let x = 233 - n * 37 / 2;
        for (i, c) in row.chars().enumerate() {
            print_key(a, x + i as i16 * 37, 208 + r as i16 * 45, c, s.upper)
        }
    }
    button(
        a,
        73,
        346,
        75,
        38,
        match s.lang {
            0 => "RU",
            1 => "EN",
            _ => "123",
        },
        false,
    );
    button(a, 153, 346, 75, 38, "Aa", false);
    button(a, 233, 346, 75, 38, "Spc", false);
    button(a, 313, 346, 75, 38, lang("Стер","Del"), false);
    button(a, 146, 392, 174, 38, lang("Проверить","Check"), true);
}
fn ratio(label: &mut Buf<28>, current: u16, total: u16) {
    for (i, number) in [current, total].iter().enumerate() {
        if i > 0 {
            label.push('/');
        }
        let mut d = 10000u16;
        while d > 1 && d > *number {
            d /= 10;
        }
        while d > 0 {
            label.push((b'0' + ((*number / d) % 10) as u8) as char);
            d /= 10;
        }
    }
}
fn reactions()->[&'static str;18]{let keys=[lang("Лайк","Like"),lang("Сердце","Heart"),lang("Огонь","Fire"),lang("Смех","Smile"),lang("Браво","Clap"),lang("Дизлайк","Dislike"),lang("Убрать","Remove"),"😍","🎉","🤔","😱","😭","🙏","👌","💯","🤝","⚡","💔"];keys}
fn avatar(a:&Api,c:&Chat){
  let x=65;let y=115;
  if !c.photo{
   tile(a,x,y,64,64,32,0x39c7);
   let mut b=[0;4];let ch=c.title.str().chars().next().unwrap_or('?');
   txt(a,x+24,y+24,ch.encode_utf8(&mut b),ACC);return;
  }
  for row in 0..16usize {
    let edge=[5,3,2,1,1,0,0,0,0,0,0,1,1,2,3,5][row];
    let mut col=edge;
    let color=|k:usize| (c.face[8+row*4+k/4] >> ((k%4)*2)) as usize&3;
    while col<16-edge {
     let i=color(col);let mut last=col+1;
     while last<16-edge&&color(last)==i{last+=1;}
     rect(a,x+col as i16*4,y+row as i16*4,((last-col)*4) as u16,4,u16::from_le_bytes([c.face[i*2],c.face[i*2+1]]));col=last;
    }
  }
}
fn draw(a: &Api, s: &State) {
    a.rect(0, 0, a.width, a.height, BG);
    if s.pending!=0{
        center(a,119,lang("До отправки","Sending in"),TXT);
        let seconds=s.remaining;
        let mut b=Buf::<4>::new();if seconds==10{b.set(b"10");}else{b.push((b'0'+seconds) as char);}dotnum(a,175,b.str());
        let name=s.chats[s.idx].title.str();if name.chars().count()<=18{center(a,233,name,MUTED);}else{lines(a,88,233,name,18,1,MUTED);}
        button(a,100,288,266,60,lang("Отмена","Cancel"),true);a.show();return;
    }
    if s.page==Page::Media&&s.pic.len==5184{s.pic.render(a);a.show();return;}
    if s.archive.viewing{s.archive.draw(a);a.show();return;}
    if s.full&&matches!(s.page,Page::History|Page::Loading){s.reader(a);a.show();return;}
    let caption=match s.page {
        Page::Feed=>lang("ЛЕНТА","CHAT"),Page::Actions=>lang("СООБЩЕНИЕ","MESSAGE"),Page::Delete=>lang("УДАЛЕНИЕ","DELETE"),
        Page::Media=>if s.pic.kind==1{lang("ФОТО","PHOTO")}else{lang("ГОЛОСОВОЕ","AUDIO")},
        Page::React=>lang("РЕАКЦИЯ","REACTION"),Page::Code=>"CMFGRAM", Page::Wait=>lang("СВЯЗЬ","LINK"), Page::List=>lang("ЧАТЫ","CHATS"),
        Page::Quick=>lang("ШАБЛОНЫ","TEMPLATES"), Page::History|Page::Loading=>if s.review{lang("ЧЕРНОВИК","DRAFT")}else{lang("ПЕРЕПИСКА","HISTORY")},
        Page::Confirm=>lang("ПРОВЕРКА","REVIEW"),Page::Voice=>if s.note{lang("АУДИО","AUDIO")}else{lang("ГОЛОС","VOICE")},Page::Compose=>if s.feed.editing{lang("ПРАВКА","EDIT")}else if s.quote<12{lang("ОТВЕТ","REPLY")}else{lang("ТЕКСТ","TEXT")},
        Page::Editing=>lang("ПРАВКА","EDIT"),Page::Error=>lang("ОШИБКА","ERROR"),Page::Sending|Page::Result=>"CMFGRAM"
    };
    let tint=if s.page==Page::Error {WARN}else{TXT};
    center(a,42,caption,tint);
    let half=caption.chars().count() as i16*8;
    let px=233+half+14;
    for i in 0..3i16{
     let h=5+4*i;rect(a,px+6*i,56-h,4,h as u16,if i<=s.link as i16{if s.link==2{0x578e}else if s.link==1{0xfe04}else{accent()}}else{0x4208});
    }
    match s.page {
        Page::Feed|Page::Actions|Page::Delete=>s.bubbles(a),
        Page::Media=>s.pic.render(a),
        Page::React=>{
          if s.choice<18{
            center(a,128,reactions()[s.choice as usize],ACC);
            center(a,171,if s.choice==6{lang("Снять реакцию?","Remove reaction?")}else{lang("Поставить реакцию?","Add reaction?")},TXT);
            button(a,80,224,306,56,lang("Подтвердить","Confirm"),true);button(a,113,299,240,54,lang("Назад","Back"),false);
          }else{
            for i in 0..4{let j=s.slots[i as usize] as usize;let x=66+(i%2)*170;let y=116+(i/2)*78;button(a,x,y,164,68,reactions()[j],false);views::textrow(a,x+74,y+4,["👍","❤","🔥","😂","👏","👎",""][j.min(6)],TXT);}
            button(a,88,289,290,48,lang("Убрать реакцию","Remove reaction"),false);
            button(a,123,350,220,48,lang("Назад","Back"),true);
          }
        }
        Page::Quick=>{
            let mut l=Buf::<28>::new();l.set(lang("Шаблон ","Template ").as_bytes());ratio(&mut l,s.quick as u16+1,4);center(a,89,l.str(),ACC);
            lines(a,70,141,s.draft.str(),20,3,TXT);
            button(a,60,220,85,54,"<",false);button(a,321,220,85,54,">",false);
            button(a,86,294,294,52,lang("Выбрать","Choose"),true);button(a,133,360,200,45,lang("Отмена","Cancel"),false);
        }
        Page::Editing=>{lines(a,75,134,lang("Открой на телефоне CmfGram и нажми Править длинную диктовку","Open CmfGram on phone and tap Edit long dictation"),20,6,TXT);button(a,110,320,246,52,lang("Отмена","Cancel"),false);}
        Page::Code => {
            if s.deadline!=0{center(a,210,lang("Подключение...","Connecting..."),TXT);a.show();return;}
            if s.probing{
                center(a,164,lang("Жду телефон","Waiting for phone"),TXT);
                button(a,102,235,262,58,lang("Ввести PIN","Enter PIN"),false);
                if s.archive.has(){button(a,105,383,256,40,lang("Читать офлайн","Read offline"),false);}
                a.show();return;
            }
            center(a, 76, lang("PIN с телефона","Phone PIN"), TXT);
            if s.archive.has(){button(a,105,383,256,40,lang("Читать офлайн","Read offline"),false);}
            else if s.status==lang("Введите код с телефона","Enter phone PIN"){center(a,391,lang("Часы > Показать PIN","Watch > Show PIN"),MUTED);}
            let mut dots = [b'-'; 4];
            for i in 0..s.code.n {
                dots[i] = s.code.b[i];
            }
            dotnum(a, 108, core::str::from_utf8(&dots).unwrap_or(""));
            for i in 0..9 {
                let x = 96 + (i % 3) * 93;
                let y = 151 + (i / 3) * 56;
                button(
                    a,
                    x,
                    y,
                    87,
                    50,
                    core::str::from_utf8(&[b'1' + i as u8]).unwrap(),
                    false,
                );
            }
            button(a, 96, 319, 87, 50, lang("Стер.","Del"), false);
            button(a, 189, 319, 87, 50, "0", false);
            button(a, 282, 319, 87, 50, "OK", true);
            if !s.archive.has()&&s.status != lang("Введите код с телефона","Enter phone PIN") {
                lines(a, 111, 383, s.status, 15, 2, WARN);
            }
        }
        Page::Wait => {
            if s.archive.has(){button(a,84,91,298,53,lang("Читать офлайн","Read offline"),true);}else{center(a,130,"Bluetooth",TXT);}
            lines(a, 61, 173, s.status, 22, 3, WARN);
            button(a, 80, 265, 306, 54, lang("Повторить","Retry"), true);
            button(a, 118, 335, 230, 48, if &s.code.b==b"AUTO"{lang("Заново","Retry")}else{lang("Ввести PIN","Enter PIN")}, false)
        }
        Page::List => {
            if s.count == 0 {
                lines(a, 67, 133, s.status, 21, 3, TXT);
                lines(
                    a,
                    67,
                    213,
                    lang("Проверь exteraGram и обнови список","Check exteraGram and refresh"),
                    21,
                    3,
                    MUTED,
                );
                button(a, 90, 313, 286, 50, lang("Обновить","Refresh"), true);
                if &s.code.b!=b"AUTO"{button(a, 153, 375, 160, 40, "PIN", false);}
            } else {
                let c = &s.chats[s.idx];
                let label = [b'1' + s.idx as u8, b'/', b'0' + s.count as u8];
                dotnum(a,66,core::str::from_utf8(&label).unwrap());
                tile(a,49,98,368,98,18,0x18c3);
                avatar(a,c);
                if s.plugin&&s.feed.modern{
                    tile(a,119,61,54,34,16,if c.star{0x5269}else{TILE});
                    views::textrow(a,if c.star{138}else{130},70,"⭐",ACC);
                    if !c.star{txt(a,148,70,"+",MUTED);}
                }
                lines(a,139,107,c.title.str(),16,2,TXT);
                for i in 0..32 {rect(a,139+i*8,146,2,2,0x630c);}
                lines(a,139,152,if c.typing!=0{lang("Печатает...","Typing...")}else{c.preview.str()},16,2,MUTED);
                if c.unread>0{
                  let digits=[b'0'+(c.unread/10%10) as u8,b'0'+(c.unread%10) as u8];
                  let label=if c.unread>99{"99+"}else{core::str::from_utf8(&digits[if c.unread<10{1}else{0}..]).unwrap_or("")};
                  tile(a,285,65,66,28,14,0xc0c3);txt(a,318-label.len() as i16*8,71,label,TXT);
                }
                if s.mode&4!=0&&s.plugin{button(a,62,203,167,53,lang("Читать","Read"),false);button(a,237,203,167,53,lang("Аудио","Audio"),false);}else{button(a,62,203,342,53,lang("Читать","Read"),false);}
                button(a, 62, 264, 167, 55, lang("Голос","Voice"), true);
                button(a,237,264,167,55,if c.held||s.owner!=0&&s.owner==c.alias{lang("Черновик","Draft")}else{lang("Текст","Text")},false);
                button(a, 78, 331, 70, 44, "<", false);
                button(a, 156, 331, 154, 44, lang("Обновить","Refresh"), false);
                button(a, 318, 331, 70, 44, ">", false);
                button(a,116,384,templates_width(s) as u16,40,lang("Шаблоны","Saved"),false);
                if &s.code.b!=b"AUTO"{button(a,269,384,76,40,"PIN",false);}
            }
        }
        Page::History | Page::Loading => {
            if s.page == Page::Loading && s.msg.n == 0 {
                center(a, 178, s.status, TXT);
                center(a, 229, "exteraGram", ACC);
            } else {
                let mut top = Buf::<28>::new();
                if !s.plugin{top.set(lang("Сообщ. ","Msg. ").as_bytes());}
                ratio(&mut top, s.pos as u16 + 1, s.num as u16);
                if s.review { lines(a,88,72,s.chats[s.idx].title.str(),18,1,ACC); } else if s.plugin {txt(a,109,70,top.str(),MUTED);button(a,213,60,143,32,lang("Реакция","React"),false);}else{center(a, 72, top.str(), MUTED);}
                tile(a,51,94,364,128,15,0x1082);
                for (i, row) in s.msg.str().split('\n').take(6).enumerate() {
                    if !row.is_empty() {
                        lines(a, 66, 100 + i as i16 * 20, row, 21, 1, TXT);
                    }
                }
                let mut n = Buf::<28>::new();
                if s.page == Page::Loading {
                    n.set(b"...")
                } else {
                    ratio(&mut n, s.sheet + 1, s.sheets);
                }
                button(a, 48, 228, 83, 42, "<", s.sheet > 0);
                if s.pic.kind!=0&&!s.review&&s.page==Page::History{if s.pic.kind==1{button(a,141,226,184,45,lang("Фото","Photo"),true);}else{button(a,123,226,106,45,lang("Текст","Text"),true);button(a,236,226,115,45,lang("Звук","Play"),false);}}else if s.sheets>1 && n.n<=8 && s.page!=Page::Loading{dotnum(a,229,n.str());}else{center(a,237,n.str(),TXT);}
                if s.sheets>1&&s.pic.kind==0 {rect(a,156,261,154,4,TILE);rect(a,156,261,(((s.sheet as u32+1)*154/s.sheets as u32).min(154)) as u16,4,ACC);}
                button(a, 335, 228, 83, 42, ">", s.sheet + 1 < s.sheets);
                if s.review {
                    center(a,283,if s.more{lang("Есть ещё части","More parts")}else if s.quote!=255{lang("Ответ на сообщение","Reply to message")}else{lang("Черновик","Draft")},MUTED);
                    button(a,81,311,304,54,if s.more{lang("Отправить часть","Send part")}else{lang("Отправить","Send")},true);
                    if s.plugin {button(a,103,377,128,42,lang("Править","Edit"),false);}
                    button(a,237,377,126,42,lang("Отмена","Cancel"),false);
                } else {
                button(a, 57, 278, 171, 44, lang("Старее","Older"), s.pos + 1 < s.num||s.plugin);
                button(a, 238, 278, 171, 44, if s.newer{lang("Новые!","New!")}else{lang("Новее","Newer")},s.plugin);
                button(a, 75, 330, 153, 44, lang("Голос","Voice"), true);
                button(a, 238, 330, 153, 44, lang("Текст","Text"), false);
                button(a,104,382,126,42,lang("Шаблоны","Saved"),false);button(a,237,382,126,42,if s.feed.n>0{lang("К ленте","Chat")}else{lang("К чатам","Chats")},false);}
            }
        }
        Page::Voice => {
            if s.recorded{center(a,146,lang("Отправить аудио?","Send audio?"),TXT);center(a,185,s.chats[s.idx].title.str(),ACC);button(a,78,251,310,55,lang("Отправить","Send"),true);}else if s.listening{s.meter(a);}else{
                center(a,115,if s.quote==255{lang("Диктовка","Dictation")}else{lang("Голосовой ввод","Voice input")},ACC);
                lines(a,65,151,s.status,21,3,TXT);
            }
            button(a, 102, 327, 262, 52, lang("Отмена","Cancel"), false);
        }
        Page::Error => {
            lines(a, 64, 146, s.msg.str(), 21, 5, WARN);
            button(a, 85, 302, 296, 52, lang("К чатам","Chats"), true);
        }
        Page::Compose => {
            button(a, 149, 67, 168, 35, lang("Отмена","Cancel"), false);
            let t = s.draft.str();
            let tail = if t.chars().count() > 63 {
                t.char_indices()
                    .rev()
                    .nth(62)
                    .map(|(i, _)| &t[i..])
                    .unwrap_or(t)
            } else {
                t
            };
            lines(a, 65, 109, tail, 21, 3, TXT);
            keyboard(a, s)
        }
        Page::Confirm => {
            center(a,83,if s.feed.editing{lang("Сохранить?","Save?")}else if s.quote==255{lang("Отправить?","Send?")}else{lang("Ответ на сообщение","Reply to message")},TXT);
            tile(a,51,108,364,206,18,0x18c3);
            for i in 0..41{rect(a,70+i*8,157,2,2,0x630c);}
            lines(a, 65, 117, s.chats[s.idx].title.str(), 21, 2, ACC);
            lines(a, 65, 163, s.draft.str(), 21, 7, TXT);
            button(a, 82, 325, 302, 52, if s.feed.editing{lang("Сохранить","Save")}else{lang("Отправить","Send")}, true);
            button(a, 145, 388, 176, 40, lang("Править","Edit"), false)
        }
        Page::Sending => {
            center(a, 161, lang("Отправляем...","Sending..."), TXT);
            center(a, 205, s.status, MUTED)
        }
        Page::Result => {
            lines(
                a,
                65,
                135,
                s.status,
                21,
                3,
                if s.result { ACC } else { WARN },
            );
            if !s.result {
                lines(
                    a,
                    65,
                    210,
                    lang("Проверь чат на телефоне перед повтором","Check your phone before retrying"),
                    21,
                    3,
                    MUTED,
                );
            }
            button(a, 89, 318, 288, 52, lang("К чатам","Chats"), true)
        }
    }
    if s.alert.n>0 && !matches!(s.page,Page::Code|Page::Wait) {
        tile(a,92,37,282,31,14,TILE);pip(a,105,52,accent());lines(a,117,44,s.alert.str(),15,1,TXT);
    }
    // Short ease-out reveal. Drawing never blocks BLE or the input loop.
    let dt=a.now().wrapping_sub(s.transition);
    if s.transition!=0&&dt<154&&s.page!=Page::Voice{
      let hidden=(((154-dt)*(154-dt)*79)/23716) as u16;
      if hidden>0{rect(a,0,466-hidden as i16,466,hidden,BG);
       rect(a,0,0,hidden,466,BG);rect(a,466-hidden as i16,0,hidden,466,BG);}
    }
    a.show();
}
fn hit(x: i16, y: i16, l: i16, t: i16, w: i16, h: i16) -> bool {
    x >= l && x < l + w && y >= t && y < t + h
}
fn keyboard_click(s: &mut State, x: i16, y: i16) {
    for (r, row) in keys(s).iter().enumerate() {
        let n = row.chars().count() as i16;
        let b = 233 - n * 37 / 2;
        for (i, c) in row.chars().enumerate() {
            if hit(x, y, b + i as i16 * 37, 208 + r as i16 * 45, 34, 40) {
                let c = if s.upper {
                    uppercase_key(c)
                } else {
                    c
                };
                if s.draft.str().chars().count() < 147 {
                    s.draft.push(c)
                }
                return;
            }
        }
    }
    if hit(x, y, 73, 346, 75, 38) {
        s.lang = (s.lang + 1) % 3;
    } else if hit(x, y, 153, 346, 75, 38) {
        s.upper = !s.upper
    } else if hit(x, y, 233, 346, 75, 38) {
        if s.page == Page::Compose && s.draft.str().chars().count() < 147 {
            s.draft.push(' ')
        }
    } else if hit(x, y, 313, 346, 75, 38) {
        s.draft.pop()
    } else if hit(x, y, 146, 392, 174, 38) {
        if s.draft.n > 0 {
            s.page = Page::Confirm
        }
    }
}
fn compose(s: &mut State) {
    s.draft.clear();
    s.page = Page::Compose;
    s.lang = if unsafe{ENGLISH}{1}else{0};
    s.upper = false;
}
// Keep the tap target identical to the on-screen button in either mode.
fn templates_width(s:&State)->i16{if &s.code.b==b"AUTO"{229}else{146}}
fn pin(s: &mut State) {
    s.queued=0;s.qtext.clear();s.probe=0;s.probing=false; s.page = Page::Code;
    s.cached.clear();s.owner=0;s.code.clear();
    s.status = lang("Введите код с телефона","Enter phone PIN");
    s.deadline = 0;
    s.salt = None;
}
fn quick(s:&mut State,a:&Api,i:u8){
 s.page=Page::Quick;s.draft.clear();s.quick=i;
 if s.chats[s.idx].alias!=0{let mut cmd=[0x56,i,0,0,0,0];cmd[2..].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());s.send(a,&cmd);}else{s.send(a,&[0x56,i]);}s.deadline=a.now().wrapping_add(9000);
}
fn schedule(s:&mut State,a:&Api){
    if s.delay==0||s.feed.editing{dispatch(s,a);}else{s.pending=a.now().max(1);s.remaining=s.delay;s.wait_seconds=s.delay;a.keep_screen_on(true);}
}
fn dispatch(s:&mut State,a:&Api){
    if s.page==Page::Confirm{
       if s.mode&2!=0&&s.plugin&&s.idx<s.count&&s.chats[s.idx].alias!=0&&s.quote==255&&!s.feed.editing&&s.draft.n>0&&s.queued==0{s.qtime=a.now();s.check_link(a);}else{s.submit(a);}
    }else if s.page==Page::History&&s.review{
                    let mut cmd=[0x49,0,0,0,0];
                    cmd[1..].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());
                    if s.send(a,&cmd){
                        s.page=Page::Sending;s.status=lang("Ожидаю Android","Waiting for Android");s.deadline=a.now().wrapping_add(23000);
                        s.target=0;s.next=0;s.target_msg=0;
                    }
    }
}
fn click(s: &mut State, a: &Api, x: i16, y: i16) {
    if s.probe!=0{return;}if s.pending!=0{if hit(x,y,100,288,266,60){s.pending=0;a.keep_screen_on(false);}return;}
    if s.archive.viewing{
     if y>=375{s.archive.viewing=false;}else if y>=312{s.archive.step(if x<233{-1}else{1});}
     return;
    }
    if s.page==Page::Media{
     if s.pic.len==5184||hit(x,y,115,296,236,50){s.media_end(a,"");}return;
    }
    if s.page==Page::List{s.quote=255;s.review=false;if s.feed.n!=0{s.feed.close();}}
    if matches!(s.page,Page::Feed|Page::Actions|Page::Delete){s.feed_click(a,x,y);return;}
    match s.page {
        Page::React=>{
          if s.choice<18 {
            if hit(x,y,80,224,306,56){
             let mut cmd=[0x62,0,0,0,0,s.pos,s.choice];
             cmd[1..5].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());
             if s.send(a,&cmd){s.reacting=true;s.page=Page::Sending;s.status=lang("Жду exteraGram","Waiting for app");s.deadline=a.now().wrapping_add(21000);}
             else{s.page=Page::Wait;s.status=lang("Нет связи","Offline");s.deadline=0;}
            }else if hit(x,y,113,299,240,54){s.choice=255;}
          }else{
            for i in 0..4{if hit(x,y,66+(i%2)*170,116+(i/2)*78,164,68){s.choice=s.slots[i as usize];return;}}
            if hit(x,y,88,289,290,48){s.choice=6;}else if hit(x,y,123,350,220,48){s.page=if s.from_feed{Page::Feed}else{Page::History};}
          }
        }
        Page::Quick=>{
         if hit(x,y,60,220,85,54){quick(s,a,(s.quick+3)%4)}
         else if hit(x,y,321,220,85,54){quick(s,a,(s.quick+1)%4)}
         else if hit(x,y,86,294,294,52)&&s.draft.n>0{s.page=Page::Confirm;s.lang=if unsafe{ENGLISH}{1}else{0};s.upper=false;}
         else if hit(x,y,133,360,200,45){s.page=Page::List;s.deadline=0;}
        }
        Page::Editing=>{if hit(x,y,110,320,246,52){s.send(a,&[0x42]);s.page=Page::List;s.review=false;}}
        Page::Code => {
            if s.deadline!=0{return;}
            if s.archive.has()&&hit(x,y,105,383,256,40){s.archive.enter();return;}
            if s.probing{if hit(x,y,102,235,262,58){s.probing=false;}return;}
            for i in 0..9 {
                if hit(x, y, 96 + i % 3 * 93, 151 + i / 3 * 56, 87, 50) {
                    s.code.push((b'1' + i as u8) as char);
                    return;
                }
            }
            if hit(x, y, 96, 319, 87, 50) {
                s.code.pop()
            } else if hit(x, y, 189, 319, 87, 50) {
                s.code.push('0')
            } else if hit(x, y, 282, 319, 87, 50) {
                s.connect(a)
            }
        }
        Page::Compose => {
            if hit(x, y, 149, 67, 168, 35) {
                s.page = if s.feed.n>0{Page::Feed}else{Page::List};s.feed.editing=false;
                s.draft.clear()
            } else {
                keyboard_click(s, x, y)
            }
        }
        Page::Wait => {
            if s.archive.has()&&hit(x,y,84,91,298,53){s.archive.enter();}
            else if hit(x, y, 80, 265, 306, 54) {
                s.connect(a)
            } else if hit(x, y, 118, 335, 230, 48) {
                s.open_link(a)
            }
        }
        Page::List => {
            if s.count == 0 {
                if hit(x, y, 90, 313, 286, 50) {
                    s.request(a)
                } else if &s.code.b!=b"AUTO"&&hit(x, y, 153, 375, 160, 40) {
                    s.open_link(a)
                }
            } else if s.chats[s.idx].photo&&hit(x,y,65,115,64,64){
                s.pic.avatar(&s.chats[s.idx]);s.page=Page::Media;
            } else if s.feed.modern&&s.plugin&&hit(x,y,108,54,72,44){
                let mut cmd=[0x79,0,0,0,0];
                cmd[1..].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());
                if s.send(a,&cmd){s.count=0;s.deadline=a.now().wrapping_add(12000);s.status=lang("Обновляю чаты","Refreshing");}
            } else if s.mode&4!=0&&s.plugin&&hit(x,y,237,203,167,53){s.quote=255;s.open(a,true,1);
            } else if hit(x, y, 62, 203, 342, 53)||hit(x,y,49,98,368,98) {
                s.open(a, false, 255)
            } else if hit(x, y, 62, 264, 167, 55) {
                s.open(a, true, 0)
            } else if hit(x, y, 237, 264, 167, 55) {
                let c=&s.chats[s.idx];
                if s.owner!=0&&s.owner==c.alias{
                    s.draft=s.cached;s.cached.clear();s.owner=0;s.page=Page::Compose;s.lang=if unsafe{ENGLISH}{1}else{0};s.upper=false;
                    s.alert.set(lang("Без цитаты","No quote").as_bytes());s.until=a.now().wrapping_add(1800);
                }else if c.held{
                    let mut cmd=[0x63,0,0,0,0];cmd[1..].copy_from_slice(&c.id.to_le_bytes());
                    s.msg.clear();s.target=0;s.target_msg=0;s.next=0;s.review=true;
                    if s.send(a,&cmd){s.page=Page::Loading;s.deadline=a.now().wrapping_add(16000);}
                    else{s.page=Page::Wait;s.status=lang("Нет связи","Offline");s.deadline=0;}
                }else{compose(s)}
            } else if hit(x, y, 78, 331, 70, 44) {
                s.idx = s.idx.saturating_sub(1)
            } else if hit(x, y, 318, 331, 70, 44) {
                s.idx = (s.idx + 1).min(s.count - 1)
            } else if hit(x, y, 156, 331, 154, 44) {
                s.request(a)
            } else if hit(x,y,116,384,templates_width(s),40){quick(s,a,0)}else if &s.code.b!=b"AUTO"&&hit(x,y,269,384,76,40) {
                s.open_link(a)
            }
        }
        Page::History => {
            if !s.review&&s.pic.kind!=0&&hit(x,y,123,226,228,45){s.start_media(a,s.pic.kind==2&&x>=236);}
            else if s.plugin&&!s.review&&hit(x,y,209,59,153,34){s.from_feed=false;s.page=Page::React;s.choice=255;s.alert.clear();}
            else if hit(x, y, 48, 228, 83, 42) {
                s.turn(a, -1)
            } else if hit(x, y, 335, 228, 83, 42) {
                s.turn(a, 1)
            } else if s.review {
                if hit(x,y,81,311,304,54){
                    schedule(s,a);
                }else if s.plugin&&hit(x,y,103,377,128,42){
                    if s.send(a,&[0x59]){s.page=Page::Editing;s.target=0;s.target_msg=0;s.next=0;}
                }else if hit(x,y,237,377,126,42){
                    s.send(a,&[0x42]);s.review=false;s.page=Page::List;
                }
            } else if hit(x, y, 57, 278, 171, 44) && (s.plugin||s.pos+1<s.num){
                s.open(a,false,if s.pos+1<s.num{s.pos+1}else{254})
            } else if hit(x, y, 238, 278, 171, 44) && s.plugin {
                s.open(a,false,if s.newer{255}else if s.pos>0{s.pos-1}else{253})
            } else if hit(x, y, 75, 330, 153, 44) {
                s.quote=if s.plugin{s.pos}else{255};s.open(a, true, 0)
            } else if hit(x, y, 238, 330, 153, 44) {
                s.quote=if s.plugin{s.pos}else{255};compose(s)
            } else if hit(x,y,104,382,126,42){s.quote=if s.plugin{s.pos}else{255};quick(s,a,0)
            } else if hit(x,y,237,382,126,42) {
                s.page = if s.feed.n>0{Page::Feed}else{Page::List}
            }
        }
        Page::Voice => {
            if s.recorded&&hit(x,y,78,251,310,55){s.recorded=false;if s.send(a,&[0x6f]){s.page=Page::Sending;s.deadline=a.now().wrapping_add(65000);s.status=lang("Передаю аудио","Sending audio");}}else if hit(x, y, 78, 251, 310, 55) && s.listening {
                if let Some(t)=s.stream.as_mut(){
                    t.close(a);while t.pos!=0&&t.count<24{t.push(0);}
                    s.listening=false;s.status=lang("Передаю речь","Processing");s.deadline=a.now().wrapping_add(23000);return;
                }
                if !s.send(a,&[0x41]){s.status=lang("Нажми Стоп ещё раз","Tap Stop again");return;}
                s.deadline=a.now().wrapping_add(23000);
                s.status = lang("Распознаю речь","Transcribing");
                s.listening = false
            } else if hit(x, y, 102, 327, 262, 52) {
                s.send(a, &[0x42]);
                a.keep_screen_on(false);
                s.page = Page::List;
                s.deadline = 0;
            }
        }
        Page::Confirm => {
            if hit(x, y, 82, 325, 302, 52) {
                schedule(s,a)
            } else if hit(x, y, 145, 388, 176, 40) {
                s.page = Page::Compose
            }
        }
        Page::Result => {
            if hit(x, y, 89, 318, 288, 52) {
                s.request(a)
            }
        }
        Page::Error => {
            if hit(x, y, 85, 302, 296, 52) {
                s.request(a)
            }
        }
        _ => {}
    }
}
fn main(api: &'static Api) -> i32 {
    // The loader calls main once per loaded image, from a single task.
    // Keep thumbnails and drafts out of its small stack.
    static mut STATE:State=State::new();
    let s=unsafe{&mut *core::ptr::addr_of_mut!(STATE)};
    s.restore(api);
    s.open_link(api);
    draw(api, s);
    let mut paused = false;
    let _ = api.touch_moves(true);
    let mut drag: Option<(i16, i16)> = None;
    loop {
        let before=s.page;let was_full=s.full;let mut dirty=false;
        let anim=s.transition!=0&&api.now().wrapping_sub(s.transition)<160;
        if let Some(e) = api.event(if s.pending!=0{100}else if s.stream.is_some(){8}else if s.page==Page::Code&&s.deadline!=0{80}else if anim{25}else if matches!(s.page,Page::Voice|Page::Media){70}else if s.buzz!=0{100}else if s.feed.eco{950}else{460}) {
            match e.kind {
                BUTTON => {
                    if s.page==Page::Media{s.media_end(api,"");}
                    s.lost_link(api);
                    if s.page == Page::Voice {
                        s.send(api, &[0x42]);
                    }
                    api.keep_screen_on(false);
                    if let Some(mut t)=s.stream.take(){t.close(api);}
                    return 0;
                }
                PAUSE => {
                    s.pending=0;api.keep_screen_on(false);
                    drag = None;
                    if s.page==Page::Voice {
                        s.send(api,&[0x42]);s.page=Page::List;s.deadline=0;api.keep_screen_on(false);
                    }
                    if s.page==Page::Media{s.media_end(api,"");}
                    if s.archive.writable&&s.archive.has(){s.archive.dirty=true;s.persist(api);}
                    paused = true
                }
                RESUME => {
                    paused = false;
                    dirty = true
                }
                TOUCH_DOWN if !paused => {
                    drag = None;
                    if s.pending!=0{click(s,api,e.x,e.y);dirty=true;}else if s.page==Page::Media&&s.pic.len==5184&&!hit(e.x,e.y,148,388,170,44){drag=Some((e.x,e.y));}else if (s.page==Page::Feed&&e.y>=92&&e.y<338)||(s.page==Page::History&&(s.full||(e.y>=94&&e.y<222)))||(s.archive.viewing&&e.y<312) {
                        drag = Some((e.x, e.y));
                    } else {
                        click(s, api, e.x, e.y);
                        dirty = true;
                    }
                }
                TOUCH_MOVE if !paused&&s.page==Page::Media&&s.pic.len==5184=>{
                    if let Some((x,y))=drag{s.pic.pan(e.x-x,e.y-y);drag=Some((e.x,e.y));dirty=true;}
                }
                TOUCH_MOVE if !paused && (s.page==Page::History||s.archive.viewing||s.page==Page::Feed) => {
                    if let Some((x, y)) = drag {
                        let dy = y as i32 - e.y as i32;
                        let dx = x as i32 - e.x as i32;
                        if dy.abs() >= 38 && dy.abs() > dx.abs() {
                            drag = None;
                            if s.archive.viewing{s.archive.step(dy.signum() as i16);}else if s.page==Page::Feed{s.scroll(api,dy.signum() as i16);}else{s.turn(api,dy.signum() as i16);}
                            dirty = true;
                        }
                    }
                }
                TOUCH_UP => {
                    if let Some((x,y))=drag.take(){
                        if !paused&&s.page==Page::Feed {
                            let dx=(x-e.x).abs();let dy=(y-e.y).abs();
                            if dx>=54&&dx>dy*2{s.bubble(y,true);}
                            else if dx<18&&dy<18{s.bubble(y,false);}
                            else if dy>=38&&dy>dx{s.scroll(api,(y-e.y).signum());}
                            dirty=true;
                        }
                        if !paused&&!s.review&&s.page==Page::History&&(x-e.x).abs()<15&&(y-e.y).abs()<15{
                          s.alert.clear();s.full_toggle(api);dirty=true;
                        }
                    }
                },
                CROWN if s.pending!=0=>{}
                CROWN if !paused&&s.page==Page::Media&&s.pic.len==5184=>{s.pic.zoom(e.delta.signum());dirty=true;}
                CROWN if !paused&&s.archive.viewing=>{drag=None;s.archive.step(e.delta);dirty=true;}
                CROWN if !paused&&s.page==Page::Feed=>{drag=None;s.scroll(api,e.delta.signum());dirty=true;}
                CROWN if !paused && s.page == Page::History => {
                    drag = None;
                    s.turn(api, e.delta.signum());
                    dirty = true;
                }
                CROWN if !paused && s.page == Page::List && s.count > 0 => {
                    s.idx = (s.idx as i16 + e.delta).clamp(0, s.count as i16 - 1) as usize;
                    dirty = true
                }
                MESSAGE => {}
                _ => {}
            }
        }
        let mut b = [0; 128];
        while let Some(p) = api.recv(&mut b) {
            s.quiet=false;s.receive(api, p);
            dirty |= !s.quiet;
        }
        let now=api.now();
        if s.pending!=0{
            let left=s.wait_seconds.saturating_sub((now.wrapping_sub(s.pending)/1000) as u8);
            if left!=s.remaining{s.remaining=left;dirty=true;}
            let good=!paused&&s.idx<s.count&&(s.page==Page::Confirm||(s.page==Page::History&&s.review))&&s.salt.is_some();
            if !good||now.wrapping_sub(s.pending)>=1000*s.wait_seconds as u32{
                s.pending=0;dirty=true;api.keep_screen_on(false);if good{dispatch(s,api);}
            }
        }
        for c in &mut s.chats[..s.count]{if c.typing!=0&&now.wrapping_sub(c.typing)>7500{c.typing=0;dirty=true;}}
        if s.queued!=0&&now.wrapping_sub(s.qtime)>=600000{s.queued=0;s.qtext.clear();s.probe=0;}
        if s.probe!=0&&now.wrapping_sub(s.probe)>3200{s.probe=0;s.connect(api);dirty=true;}
        if !paused&&s.battery_at!=0&&s.salt.is_some()&&s.stream.is_none()&&now.wrapping_sub(s.battery_at)>60000{
            s.battery_at=now;if let Some(b)=api.battery(){s.send(api,&[0x7d,b.percent,b.charging as u8]);}
        }
        dirty|=s.archive_tick(api);
        if !paused&&s.page==Page::Code&&s.probing&&s.code.n==0&&!s.archive.viewing&&now.wrapping_sub(s.retry)>3500{
            let mut probe=wire::hello(s.epoch);probe[2]=b'A';s.retry=now;let _=api.send(&probe);
        }
        if s.page==Page::Voice&&s.listening{dirty|=s.mic_tick(api);}
        if s.page==Page::Media&&s.pic.len<5184&&now.wrapping_sub(s.frame_at)>180{dirty=true;}
        let bars=if s.salt.is_none()||s.page==Page::Wait{0}else if now.wrapping_sub(s.last)>11000{1}else{2};
        if bars!=s.link{s.link=bars;dirty=true;}
        if s.buzz!=0&&now.wrapping_sub(s.buzz) as i32>=0{api.vibrate(0,0);s.buzz=0;}
        if s.until!=0&&now.wrapping_sub(s.until) as i32>=0{s.until=0;s.alert.clear();dirty=true;}
        if !paused&&!s.archive.viewing&&s.page==Page::Wait&&s.code.n==4&&s.deadline==0&&now.wrapping_sub(s.retry)>6000{s.connect(api);dirty=true;}
        if s.owner!=0&&now.wrapping_sub(s.expires) as i32>=0{s.owner=0;s.cached.clear();dirty=true;}
        if !paused&&matches!(s.page,Page::List|Page::History|Page::Feed|Page::Actions|Page::Delete|Page::Compose|Page::Confirm|Page::React|Page::Editing|Page::Media|Page::Result|Page::Error|Page::Quick)&&s.deadline==0{
           if now.wrapping_sub(s.last)>22000{s.connect(api);dirty=true;}
           else if now.wrapping_sub(s.ping)>7000{s.send(api,&[0x57]);s.ping=now;}
        }
        if s.page==Page::Voice && s.listening && api.now().wrapping_sub(s.beat)>=3500 {
            s.send(api,&[0x46]);s.beat=api.now();
        }
        if s.deadline != 0 && api.now().wrapping_sub(s.deadline) as i32 >= 0 {
            s.deadline = 0;
            match s.page {
                Page::Media=>{s.media_end(api,lang("Тайм-аут","Timeout"));}
                Page::Voice | Page::Loading => {
                    api.keep_screen_on(false);
                    if s.page == Page::Voice {
                        s.send(api, &[0x42]);
                    }
                    s.page = Page::Wait;
                    s.status = lang("Нет ответа Android","Android timeout")
                }
                Page::Wait => {
                    s.retry=now;
                    s.status=if &s.code.b==b"AUTO"{lang("Жду телефон","Waiting for phone")}else{lang("Проверь PIN и мост","Check PIN and BLE")};
                }
                Page::Sending => {
                    if !s.review&&!s.reacting{s.remember(api);}s.reacting=false;
                    s.page = Page::Result;
                    s.result = false;
                    s.status = lang("Нет подтверждения","No confirmation")
                }
                Page::List | Page::Quick => {
                    s.page = Page::Wait;
                    s.status = lang("Нет ответа Android","Android timeout")
                }
                _ => {}
            }
            dirty = true;
        }
        if s.page==Page::Wait&&s.archive.writable{s.lost_link(api);}
        if !s.feed.eco&&(before!=s.page||was_full!=s.full){s.transition=now;}
        if s.transition!=0&&now.wrapping_sub(s.frame_at)>=23{
         dirty=true;if now.wrapping_sub(s.transition)>=154{s.transition=0;}
        }
        dirty |= s.pump(api);
        if dirty && !paused {
            s.frame_at=now;draw(api,s)
        }
    }
}

static mut ENGLISH:bool=false;
fn lang(ru:&'static str,en:&'static str)->&'static str{if unsafe{ENGLISH}{en}else{ru}}

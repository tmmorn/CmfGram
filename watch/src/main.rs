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
    alias:u64,unread:u16,held:bool,photo:bool,face:[u8;72],
    id: u32,
    title: Buf<38>,
    preview: Buf<43>,
}
impl Chat {
    const fn new() -> Self {
        Self {
            alias:0,unread:0,held:false,photo:false,face:[0;72],id: 0,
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
    Error,Quick,Editing,React,
}
mod capture;
use cmf_wp2_app::adpcm;
use capture::Voice as Capture;
// The app is single-threaded. Keep the 0.5 s BLE queue off the loader stack.
static mut FRAMES:[[u8;89];24]=[[0;89];24];
struct Stream {
    mic:Option<Capture>, codec:adpcm::State, head:usize, count:usize, pos:usize, seq:u16, last:u32,
}
impl Stream {
    fn push(&mut self,v:i16){
        if self.count>=24 {self.count=25;return;}
        let f=unsafe{&mut FRAMES[(self.head+self.count)%24]};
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
struct State {
    cached:Buf<234>,owner:u64,expires:u32,choice:u8,reacting:bool,
    stream: Option<Stream>,
    first_block:bool,quote:u8, plugin:bool, quick:u8, alert:Buf<43>,buzz:u32,until:u32,last:u32,ping:u32,retry:u32,newer:bool,
    sheet: u16,
    sheets: u16,
    target: u16,
    target_msg: u8,
    part: [u8; 234],
    next: u8,
    parts: u8,
    msg: Buf<234>,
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
            cached:Buf::new(),owner:0,expires:0,choice:255,reacting:false,first_block:true,quote:255,plugin:false,quick:0,alert:Buf::new(),buzz:0,until:0,last:0,ping:0,retry:0,newer:false,
            sheet: 0,
            sheets: 1,
            target: 0,
            target_msg: 0,
            part: [0; 234],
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
    fn store(&self, api: &Api) -> bool {
        let mut b = [0; 32];
        b[..4].copy_from_slice(b"WG02");
        b[4..8].copy_from_slice(&self.code.b);
        b[24..32].copy_from_slice(&self.epoch.to_le_bytes());
        api.save(&b) == 0
    }
    fn load(&mut self, api: &Api) -> bool {
        let mut b = [0; 32];
        if api.load(&mut b) != 32 || &b[..4] != b"WG02" || !b[4..8].iter().all(u8::is_ascii_digit) {
            return false;
        }
        self.code.set(&b[4..8]);
        self.epoch = u64::from_le_bytes(b[24..32].try_into().unwrap());
        true
    }
    fn remember(&mut self,a:&Api){
      if self.idx<self.count && self.chats[self.idx].alias!=0 && self.draft.n>0 {
       self.cached=self.draft;self.owner=self.chats[self.idx].alias;self.expires=a.now().wrapping_add(1800000);
      }
    }
    fn connect(&mut self, api: &Api) {
        if matches!(self.page,Page::Compose|Page::Confirm){self.remember(api);}
        self.reacting=false;

        if self.code.n != 4 {
            self.status = "Нужны 4 цифры";
            return;
        }
        if material(&self.code.b)[9] == b'-' {
            self.status = "Сохрани файл из APK";
            return;
        }
        self.epoch = match self.epoch.checked_add(1) {
            Some(x) => x,
            None => {
                self.status = "Сбросьте код";
                return;
            }
        };
        if !self.store(api) {
            self.status = "Ошибка памяти часов";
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
        self.status = "Ищу Android Bridge";
        let r = api.send(&wire::hello(self.epoch));
        if r != 0 {
            self.deadline = 0;
            self.status = if r == -107 {
                "BLE Bridge не подключён"
            } else {
                "Не удалось отправить HELLO"
            };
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
            if cold&&m.channels!=0{self.status="Говори в часы";dirty=true;}
            t.mic=Some(m);
            if rc<0||a.now().wrapping_sub(t.last)>(if started{3000}else{6000}) {
                t.close(a);self.mic_error(a,if rc== -22||rc== -95{"M1 · Загрузчик CMF без доступа к микрофону"}else if rc== -12{"M2A · Не запустилась запись. Перезагрузи часы"}else if rc<0{"M2B · Ошибка чтения микрофона"}else if !started{"M2C · За 6 секунд нет данных от микрофона"}else if !ready{"M2D · Звук пропал при запуске"}else{"M2E · Поток звука прерван"});return true;
            }
        }
        if t.count>24{t.close(a);self.mic_error(a,"M3 · Медленная связь с телефоном");return true;}
        for _ in 0..4 {
            if t.count==0{break;}
            if !self.send(a,unsafe{&FRAMES[t.head]}){break;}
            t.head=(t.head+1)%24;t.count-=1;
        }
        if t.mic.is_none()&&t.count==0&&self.send(a,&[0x41,t.seq as u8,(t.seq>>8) as u8]){
            self.status="Распознаю речь";return true;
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
        self.reacting=false;self.review=false;
        self.count = 0;
        self.idx = 0;
        self.status = "Загружаю чаты";
        if !self.send(api, &[0x10]) {
            self.page = Page::Wait;
            self.status = "Связь потеряна";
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
            if d[0] != 1 || n != 1 || self.page != Page::Wait {
                return;
            }
            self.salt = Some(s);
            self.rx = seq;
            self.request(api);
            return;
        }
        self.rx = seq;self.last=api.now();self.ping=self.last;
        match d[0] {
            0x13 if n == 3 && self.page == Page::List => {
                self.count = 0;
                self.idx = 0;
                self.plugin=d[1]==2;self.perm = d[1] != 0;
                self.deadline = 0;
                self.status = if d[1] == 3 {
                    "Разблокируй exteraGram"
                } else if d[1] == 2 && d[2] == 0 {
                    "Выбери чат в плагине"
                } else if !self.perm {
                    "Разрешите уведомления"
                } else if d[2] == 0 {
                    "Нет чатов для ответа"
                } else {
                    "Выберите чат"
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
                    self.status = "Выберите чат";
                }
            }
            0x58 if (n==16||n==88)&&self.plugin=>{
                let id=u32::from_le_bytes(d[1..5].try_into().unwrap());
                for c in &mut self.chats[..self.count] {
                    if c.id==id{
                        c.alias=u64::from_le_bytes(d[5..13].try_into().unwrap());
                        c.unread=u16::from_le_bytes([d[13],d[14]]);
                        c.held=d[15]==1;c.photo=n==88;
                        if c.photo{c.face.copy_from_slice(&d[16..88]);}
                    }
                }
            }
            0x62 if n==2&&self.reacting&&self.page==Page::Sending=>{
                self.reacting=false;self.deadline=0;self.page=Page::History;
                self.alert.set(if d[1]!=0{"Не принято"}else if self.choice==6{"Убрано"}else{"Готово"}.as_bytes());
                self.until=api.now().wrapping_add(2300);
            }
            0x5c=>{self.owner=0;self.cached.clear();self.reacting=false;self.page=Page::List;self.count=0;self.chats=[Chat::new();6];self.draft.clear();self.msg.clear();self.alert.clear();self.review=false;self.deadline=0;api.keep_screen_on(false);}
            0x55 if n>=6=>{
                let id=u32::from_le_bytes(d[1..5].try_into().unwrap());
                for i in 0..self.count {
                    if self.chats[i].id==id {
                        self.alert.set(self.chats[i].title.str().as_bytes());
                        self.chats[i].preview.set(&d[6..n]);
                        self.until=api.now().wrapping_add(4800);
                        if self.idx==i {
                            self.newer=true;
                            if self.page==Page::History&&!self.review&&self.pos==0&&self.sheet==0&&self.first_block {self.open(api,false,255);}
                        }
                        if d[5]==1 {api.vibrate(550,180);self.buzz=api.now().wrapping_add(160);}
                    }
                }
            }
            0x56 if n>2&&self.page==Page::Quick&&self.quick==d[1]=>{self.draft.set(&d[2..n]);self.deadline=0;}
            0x5a if self.page==Page::Loading=>{self.deadline=0;self.page=Page::History;api.keep_screen_on(false);self.alert.set("Начало чата".as_bytes());self.until=api.now().wrapping_add(2500);}
            0x43 if self.page == Page::Voice && !self.listening && self.stream.is_none() => {
                if n>1&&d[1]==2{
                    let (mic,rc)=Capture::start(api);
                    if rc<0 {self.mic_error(api,if rc== -95||rc== -22{"M1 · Загрузчик CMF без доступа к микрофону"}else{"M2 · Микрофон занят"});return;}
                    self.stream=Some(Stream{mic:Some(mic),codec:adpcm::State::default(),seq:0,count:0,head:0,pos:0,last:api.now()});
                }
                self.listening = true;
                self.status = if self.stream.is_some(){"Настройка звука"}else if n>1&&d[1]==1 {"Говори в телефон"}else{"Говори до кнопки Стоп"};
                self.beat=api.now();
                self.deadline = api.now().wrapping_add(23000);
            }
            0x46 if self.listening && self.page==Page::Voice => self.deadline=api.now().wrapping_add(23000),
            0x4f if n > 1 && matches!(self.page, Page::Voice | Page::Loading | Page::Editing | Page::Sending) => {
                self.msg.set(&d[1..n]);
                self.page = Page::Error;
                self.deadline = 0;
                api.keep_screen_on(false);
            }
            0x34 | 0x44 | 0x47 | 0x4a
                if n >= 5
                    && ((matches!(d[0],0x47|0x4a)&& n>=9 && matches!(self.page,Page::Voice|Page::Loading|Page::Sending|Page::Editing)) || (d[0] == 0x44 && self.page == Page::Voice)
                        || (d[0] == 0x34 && n >= 9 && self.page == Page::Loading)) =>
            {
                let i = d[3];
                let total = d[4];
                let header = if d[0] != 0x44 { 9 } else { 5 };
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
                    || total > 3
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
                        self.review=d[0]!=0x34;
                        self.more=d[0]==0x4a;
                        self.msg.set(&self.part[..at + len]);
                        self.page = Page::History;
                    } else {
                        self.draft.set(&self.part[..at + len]);
                        self.lang = 0;
                        self.upper = false;
                        self.page = Page::Confirm;
                    }
                }
            }
            0x21 if n == 2 && self.page == Page::Sending => {
                self.deadline = 0;
                self.page = Page::Result;
                self.result = d[1] == 0;
                self.status = match d[1] {
                    0 => "Передано exteraGram",
                    1 => "Уведомление исчезло",
                    2 => "Клиент отклонил ответ",
                    _ => "Проверь exteraGram",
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
        self.review=false;self.msg.clear();
        self.request_page(api, voice, offset, 0);
    }
    fn request_page(&mut self, api: &Api, voice: bool, offset: u8, target: u16) {
        if self.idx >= self.count || self.chats[self.idx].id == 0 {
            return;
        }
        let mut p = [0u8; 8];
        p[0] = if voice { 0x45 } else { 0x33 };
        p[1..5].copy_from_slice(&self.chats[self.idx].id.to_le_bytes());
        if !voice {self.quote=255;if offset==255{self.first_block=true;self.newer=false;}if offset==254{self.first_block=false;}}
        p[5] = if voice {self.quote}else{offset};
        p[6..8].copy_from_slice(&target.to_le_bytes());
        self.target = target;
        self.target_msg = if offset >= 254 { 0 } else { offset };
        self.next = 0;
        self.parts = 0;
        self.listening = false;
        let req=[0x48,target as u8,(target>>8) as u8];
        if voice {p[6]=3;}
        if !self.send(api, if self.review {&req} else if voice { &p[..7] } else { &p[..8] }) {
            self.page = Page::Wait;
            self.status = "Нет связи";
            self.deadline = 0;
            return;
        }
        self.page = if voice { Page::Voice } else { Page::Loading };
        self.deadline = api.now().wrapping_add(if voice { 35000 } else { 22000 });
        self.status = if voice {
            "Включаю микрофон"
        } else {
            "Загружаю историю"
        };
        api.keep_screen_on(true);
    }
    fn submit(&mut self, api: &Api) {
        if self.draft.n == 0 || self.idx >= self.count {
            return;
        }
        let id = self.chats[self.idx].id.to_le_bytes();
        let total = self.draft.n.div_ceil(78);
        let mut data = [0; MAX];
        data[0] = if self.quote==255{0x20}else{0x23};
        data[1..5].copy_from_slice(&id);
        data[6] = total as u8;
        for i in 0..total {
            let at = i * 78;
            let n = (self.draft.n - at).min(78);
            data[5] = i as u8;
            data[7..7 + n].copy_from_slice(&self.draft.b[at..at + n]);
            data[7+n]=self.quote; if !self.send(api, &data[..7 + n + (self.quote!=255) as usize]) {
                self.page = Page::Result;
                self.result = false;
                self.remember(api);self.status = "Связь прервана";
                self.deadline = 0;
                return;
            }
        }
        self.page = Page::Sending;
        self.status = "Ожидаю Android";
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
    a.text(x, y, t, c)
}
fn center(a: &Api, y: i16, t: &str, c: u16) {
    let n = t.chars().count().min(27);
    txt(a, 233 - (n as i16 * 8), y, t, c)
}
const RED:u16=0xf9a6;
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
        if v==b'-'{rect(a,x,y+24,18,3,0x8410);}
        else if v==b'/'||v.is_ascii_digit(){
            let id=if v==b'/'{10}else{(v-b'0') as usize};
            for (r,bits) in DIGITS[id].iter().enumerate(){for k in 0..5{if bits&(16>>k)!=0{rect(a,x+k*4,y+r as i16*4,3,3,if id==10{0x8410}else{ACC});}}}
        }
        x+=24;
    }
}
fn button(a:&Api,x:i16,y:i16,w:u16,h:u16,t:&str,active:bool){
    let arrow=t=="<"||t==">";
    let main=matches!(t,"Отправить"|"Читать"|"Отправить часть"|"Повторить"|"Выбрать"|"OK"|"Проверить"|"Стоп") ||
      (active&&matches!(t,"Обновить"|"К чатам"));
    let fill=if main||arrow&&active{ACC}else if t=="Голос"{0x39c7}else{TILE};
    let ink=if fill==ACC{BG}else if !active&&matches!(t,"Старее"|"Новее"){MUTED}else{TXT};
    let cx=x+w as i16/2;let cy=y+h as i16/2;
    if arrow {
        let d=h.min(w);
        tile(a,cx-d as i16/2,y,d,d,d/2,fill);
        let sign=if t=="<"{-1}else{1};
        for r in -2i16..=2 {rect(a,cx+(4-r.abs()*5)*sign-2,cy+r*5-2,4,4,ink);}
        return;
    }
    tile(a,x,y,w,h,if w<40{6}else if w>220{17}else{13},fill);
    let dot=matches!(t,"Голос"|"Новые!"|"Стоп");
    let tx=cx-t.chars().count() as i16*8+if dot{9}else{0};
    if dot{pip(a,tx-14,cy,RED);}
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
        let mut line = Buf::<64>::new();
        for ch in left[..end].chars() {
            line.push(match ch {
                '·' | '—' | '–' => '-',
                '«' | '»' | '“' | '”' => '"',
                ch if ch.is_ascii() || ('А'..='я').contains(&ch) || ch == 'ё' || ch == 'Ё' => {
                    ch
                }
                _ => '?',
            });
        }
        txt(a, x, y + row as i16 * 20, line.str(), c);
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
        c.to_uppercase().next().unwrap_or(c)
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
    button(a, 313, 346, 75, 38, "Стер", false);
    button(a, 146, 392, 174, 38, "Проверить", true);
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
const REACTIONS:[&str;7]=["Лайк","Сердце","Огонь","Смех","Браво","Дизлайк","Убрать"];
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
    let caption=match s.page {
        Page::React=>"РЕАКЦИЯ",Page::Code=>"CMFGRAM", Page::Wait=>"СВЯЗЬ", Page::List=>"ЧАТЫ",
        Page::Quick=>"ШАБЛОНЫ", Page::History|Page::Loading=>if s.review{"ЧЕРНОВИК"}else{"ПЕРЕПИСКА"},
        Page::Confirm=>"ПРОВЕРКА",Page::Voice=>"ГОЛОС",Page::Compose=>"ТЕКСТ",
        Page::Editing=>"ПРАВКА",Page::Error=>"ОШИБКА",Page::Sending|Page::Result=>"ОТПРАВКА"
    };
    let tint=if s.page==Page::Error {WARN}else{TXT};
    center(a,42,caption,tint);
    let half=caption.chars().count() as i16*8;
    pip(a,233+half+13,49,RED);
    match s.page {
        Page::React=>{
          if s.choice<7{
            center(a,128,REACTIONS[s.choice as usize],ACC);
            center(a,171,if s.choice==6{"Снять реакцию?"}else{"Поставить реакцию?"},TXT);
            button(a,80,224,306,56,"Подтвердить",true);button(a,113,299,240,54,"Назад",false);
          }else{
            for i in 0..6{button(a,66+(i%2)*170,104+(i/2)*61,164,54,REACTIONS[i as usize],false);}
            button(a,88,289,290,48,"Убрать реакцию",false);
            button(a,123,350,220,48,"Назад",true);
          }
        }
        Page::Quick=>{
            let mut l=Buf::<28>::new();l.set("Шаблон ".as_bytes());ratio(&mut l,s.quick as u16+1,4);center(a,89,l.str(),ACC);
            lines(a,70,141,s.draft.str(),20,3,TXT);
            button(a,60,220,85,54,"<",false);button(a,321,220,85,54,">",false);
            button(a,86,294,294,52,"Выбрать",true);button(a,133,360,200,45,"Отмена",false);
        }
        Page::Editing=>{lines(a,75,134,"Открой на телефоне CmfGram и нажми Править длинную диктовку",20,6,TXT);button(a,110,320,246,52,"Отмена",false);}
        Page::Code => {
            center(a, 82, "PIN с телефона", TXT);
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
            button(a, 96, 319, 87, 50, "Стер.", false);
            button(a, 189, 319, 87, 50, "0", false);
            button(a, 282, 319, 87, 50, "OK", true);
            if s.status != "Введите код с телефона" {
                lines(a, 111, 383, s.status, 15, 2, WARN);
            }
        }
        Page::Wait => {
            center(a, 130, "Bluetooth", TXT);
            lines(a, 61, 173, s.status, 22, 3, WARN);
            button(a, 80, 265, 306, 54, "Повторить", true);
            button(a, 118, 335, 230, 48, "Новый код", false)
        }
        Page::List => {
            if s.count == 0 {
                lines(a, 67, 133, s.status, 21, 3, TXT);
                lines(
                    a,
                    67,
                    213,
                    "Проверь exteraGram и обнови список",
                    21,
                    3,
                    MUTED,
                );
                button(a, 90, 313, 286, 50, "Обновить", true);
                button(a, 153, 375, 160, 40, "PIN", false);
            } else {
                let c = &s.chats[s.idx];
                let label = [b'1' + s.idx as u8, b'/', b'0' + s.count as u8];
                dotnum(a,66,core::str::from_utf8(&label).unwrap());
                tile(a,49,98,368,98,18,0x18c3);
                avatar(a,c);
                lines(a,139,107,c.title.str(),16,2,TXT);
                for i in 0..32 {rect(a,139+i*8,146,2,2,0x630c);}
                lines(a,139,152,c.preview.str(),16,2,MUTED);
                if c.unread>0{
                  let digits=[b'0'+(c.unread/10%10) as u8,b'0'+(c.unread%10) as u8];
                  let label=if c.unread>99{"99+"}else{core::str::from_utf8(&digits[if c.unread<10{1}else{0}..]).unwrap_or("")};
                  tile(a,285,65,66,28,14,0xc0c3);txt(a,318-label.len() as i16*8,71,label,TXT);
                }
                button(a, 62, 203, 342, 53, "Читать", false);
                button(a, 62, 264, 167, 55, "Голос", true);
                button(a,237,264,167,55,if c.held||s.owner!=0&&s.owner==c.alias{"Черновик"}else{"Текст"},false);
                button(a, 78, 331, 70, 44, "<", false);
                button(a, 156, 331, 154, 44, "Обновить", false);
                button(a, 318, 331, 70, 44, ">", false);
                button(a,116,384,146,40,"Шаблоны",false);button(a,269,384,76,40,"PIN",false);
            }
        }
        Page::History | Page::Loading => {
            if s.page == Page::Loading && s.msg.n == 0 {
                center(a, 178, s.status, TXT);
                center(a, 229, "exteraGram", ACC);
            } else {
                let mut top = Buf::<28>::new();
                if !s.plugin{top.set("Сообщ. ".as_bytes());}
                ratio(&mut top, s.pos as u16 + 1, s.num as u16);
                if s.review { lines(a,88,72,s.chats[s.idx].title.str(),18,1,ACC); } else if s.plugin {txt(a,109,70,top.str(),MUTED);button(a,213,60,143,32,"Реакция",false);}else{center(a, 72, top.str(), MUTED);}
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
                if s.sheets>1 && n.n<=8 && s.page!=Page::Loading{dotnum(a,229,n.str());}else{center(a,237,n.str(),TXT);}
                if s.sheets>1 {rect(a,156,261,154,4,TILE);rect(a,156,261,(((s.sheet as u32+1)*154/s.sheets as u32).min(154)) as u16,4,ACC);}
                button(a, 335, 228, 83, 42, ">", s.sheet + 1 < s.sheets);
                if s.review {
                    center(a,283,if s.more{"Есть ещё части"}else if s.quote!=255{"Ответ на сообщение"}else{"Черновик"},MUTED);
                    button(a,81,311,304,54,if s.more{"Отправить часть"}else{"Отправить"},true);
                    if s.plugin {button(a,103,377,128,42,"Править",false);}
                    button(a,237,377,126,42,"Отмена",false);
                } else {
                button(a, 57, 278, 171, 44, "Старее", s.pos + 1 < s.num||s.plugin);
                button(a, 238, 278, 171, 44, if s.newer{"Новые!"}else{"Новее"},s.plugin);
                button(a, 75, 330, 153, 44, "Голос", true);
                button(a, 238, 330, 153, 44, "Текст", false);
                button(a,104,382,126,42,"Шаблоны",false);button(a,237,382,126,42,"К чатам",false);}
            }
        }
        Page::Voice => {
            center(a,115,if s.quote==255{"Диктовка"}else{"Голосовой ввод"},ACC);
            if s.status.chars().count()<=21{center(a,166,s.status,TXT);}else{lines(a,65,151,s.status,21,3,TXT);}
            if s.listening {
                for (i,h) in [4,9,16,8,24,32,14,26,10,19,8,5,4].iter().enumerate(){rect(a,158+i as i16*12,230-*h/2,6,*h as u16,if i<3||i>9 {0x738e}else if i==6{RED}else{ACC});}
                button(a, 78, 251, 310, 55, "Стоп", true);
            }
            button(a, 102, 327, 262, 52, "Отмена", false);
        }
        Page::Error => {
            lines(a, 64, 146, s.msg.str(), 21, 5, WARN);
            button(a, 85, 302, 296, 52, "К чатам", true);
        }
        Page::Compose => {
            button(a, 149, 67, 168, 35, "Отмена", false);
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
            center(a,83,if s.quote==255{"Отправить?"}else{"Ответ на сообщение"},TXT);
            tile(a,51,108,364,206,18,0x18c3);
            for i in 0..41{rect(a,70+i*8,157,2,2,0x630c);}
            lines(a, 65, 117, s.chats[s.idx].title.str(), 21, 2, ACC);
            lines(a, 65, 163, s.draft.str(), 21, 7, TXT);
            button(a, 82, 325, 302, 52, "Отправить", true);
            button(a, 145, 388, 176, 40, "Править", false)
        }
        Page::Sending => {
            center(a, 161, "Отправляем...", TXT);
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
                    "Проверь чат на телефоне перед повтором",
                    21,
                    3,
                    MUTED,
                );
            }
            button(a, 89, 318, 288, 52, "К чатам", true)
        }
    }
    if s.alert.n>0 && !matches!(s.page,Page::Code|Page::Wait) {
        tile(a,92,37,282,31,14,TILE);pip(a,105,52,RED);lines(a,117,44,s.alert.str(),15,1,TXT);
    }
    a.show();
}
fn hit(x: i16, y: i16, l: i16, t: i16, w: i16, h: i16) -> bool {
    x >= l && x < l + w && y >= t && y < t + h
}
fn keyboard_click(s: &mut State, a: &Api, x: i16, y: i16) {
    for (r, row) in keys(s).iter().enumerate() {
        let n = row.chars().count() as i16;
        let b = 233 - n * 37 / 2;
        for (i, c) in row.chars().enumerate() {
            if hit(x, y, b + i as i16 * 37, 208 + r as i16 * 45, 34, 40) {
                let c = if s.upper {
                    c.to_uppercase().next().unwrap_or(c)
                } else {
                    c
                };
                if s.page == Page::Code {
                    let c = c.to_ascii_uppercase();
                    if c.is_ascii() && wire::ALPHABET.as_bytes().contains(&(c as u8)) {
                        s.code.push(c)
                    }
                } else {
                    if s.draft.str().chars().count() < 147 {
                        s.draft.push(c)
                    }
                }
                return;
            }
        }
    }
    if hit(x, y, 73, 346, 75, 38) {
        s.lang = (s.lang + 1) % 3;
        if s.page == Page::Code && s.lang == 0 {
            s.lang = 1
        }
    } else if hit(x, y, 153, 346, 75, 38) {
        s.upper = !s.upper
    } else if hit(x, y, 233, 346, 75, 38) {
        if s.page == Page::Compose && s.draft.str().chars().count() < 147 {
            s.draft.push(' ')
        }
    } else if hit(x, y, 313, 346, 75, 38) {
        if s.page == Page::Code {
            s.code.pop()
        } else {
            s.draft.pop()
        }
    } else if hit(x, y, 146, 392, 174, 38) {
        if s.page == Page::Code {
            s.connect(a)
        } else if s.draft.n > 0 {
            s.page = Page::Confirm
        }
    }
}
fn compose(s: &mut State) {
    s.draft.clear();
    s.page = Page::Compose;
    s.lang = 0;
    s.upper = false;
}
fn pin(s: &mut State) {
    s.page = Page::Code;
    s.cached.clear();s.owner=0;s.code.clear();
    s.status = "Введите код с телефона";
    s.deadline = 0;
    s.salt = None;
}
fn quick(s:&mut State,a:&Api,i:u8){
 s.page=Page::Quick;s.draft.clear();s.quick=i;
 if s.chats[s.idx].alias!=0{let mut cmd=[0x56,i,0,0,0,0];cmd[2..].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());s.send(a,&cmd);}else{s.send(a,&[0x56,i]);}s.deadline=a.now().wrapping_add(9000);
}
fn click(s: &mut State, a: &Api, x: i16, y: i16) {
    if s.page==Page::List{s.quote=255;s.review=false;}
    match s.page {
        Page::React=>{
          if s.choice<7 {
            if hit(x,y,80,224,306,56){
             let mut cmd=[0x62,0,0,0,0,s.pos,s.choice];
             cmd[1..5].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());
             if s.send(a,&cmd){s.reacting=true;s.page=Page::Sending;s.status="Жду exteraGram";s.deadline=a.now().wrapping_add(21000);}
             else{s.page=Page::Wait;s.status="Нет связи";s.deadline=0;}
            }else if hit(x,y,113,299,240,54){s.choice=255;}
          }else{
            for i in 0..6{if hit(x,y,66+(i%2)*170,104+(i/2)*61,164,54){s.choice=i as u8;return;}}
            if hit(x,y,88,289,290,48){s.choice=6;}else if hit(x,y,123,350,220,48){s.page=Page::History;}
          }
        }
        Page::Quick=>{
         if hit(x,y,60,220,85,54){quick(s,a,(s.quick+3)%4)}
         else if hit(x,y,321,220,85,54){quick(s,a,(s.quick+1)%4)}
         else if hit(x,y,86,294,294,52)&&s.draft.n>0{s.page=Page::Confirm;s.lang=0;s.upper=false;}
         else if hit(x,y,133,360,200,45){s.page=Page::List;s.deadline=0;}
        }
        Page::Editing=>{if hit(x,y,110,320,246,52){s.send(a,&[0x42]);s.page=Page::List;s.review=false;}}
        Page::Code => {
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
                s.page = Page::List;
                s.draft.clear()
            } else {
                keyboard_click(s, a, x, y)
            }
        }
        Page::Wait => {
            if hit(x, y, 80, 265, 306, 54) {
                s.connect(a)
            } else if hit(x, y, 118, 335, 230, 48) {
                pin(s)
            }
        }
        Page::List => {
            if s.count == 0 {
                if hit(x, y, 90, 313, 286, 50) {
                    s.request(a)
                } else if hit(x, y, 153, 375, 160, 40) {
                    pin(s)
                }
            } else if hit(x, y, 62, 203, 342, 53) {
                s.open(a, false, 255)
            } else if hit(x, y, 62, 264, 167, 55) {
                s.open(a, true, 0)
            } else if hit(x, y, 237, 264, 167, 55) {
                let c=&s.chats[s.idx];
                if s.owner!=0&&s.owner==c.alias{
                    s.draft=s.cached;s.cached.clear();s.owner=0;s.page=Page::Compose;s.lang=0;s.upper=false;
                    s.alert.set("Без цитаты".as_bytes());s.until=a.now().wrapping_add(1800);
                }else if c.held{
                    let mut cmd=[0x63,0,0,0,0];cmd[1..].copy_from_slice(&c.id.to_le_bytes());
                    s.msg.clear();s.target=0;s.target_msg=0;s.next=0;s.review=true;
                    if s.send(a,&cmd){s.page=Page::Loading;s.deadline=a.now().wrapping_add(16000);}
                    else{s.page=Page::Wait;s.status="Нет связи";s.deadline=0;}
                }else{compose(s)}
            } else if hit(x, y, 78, 331, 70, 44) {
                s.idx = s.idx.saturating_sub(1)
            } else if hit(x, y, 318, 331, 70, 44) {
                s.idx = (s.idx + 1).min(s.count - 1)
            } else if hit(x, y, 156, 331, 154, 44) {
                s.request(a)
            } else if hit(x,y,116,384,146,40){quick(s,a,0)}else if hit(x,y,269,384,76,40) {
                pin(s)
            }
        }
        Page::History => {
            if s.plugin&&!s.review&&hit(x,y,209,59,153,34){s.page=Page::React;s.choice=255;s.alert.clear();}
            else if hit(x, y, 48, 228, 83, 42) {
                s.turn(a, -1)
            } else if hit(x, y, 335, 228, 83, 42) {
                s.turn(a, 1)
            } else if s.review {
                if hit(x,y,81,311,304,54){
                    let mut cmd=[0x49,0,0,0,0];
                    cmd[1..].copy_from_slice(&s.chats[s.idx].id.to_le_bytes());
                    if s.send(a,&cmd){
                        s.page=Page::Sending;s.status="Ожидаю Android";s.deadline=a.now().wrapping_add(23000);
                        s.target=0;s.next=0;s.target_msg=0;
                    }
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
                s.page = Page::List
            }
        }
        Page::Voice => {
            if hit(x, y, 78, 251, 310, 55) && s.listening {
                if let Some(t)=s.stream.as_mut(){
                    t.close(a);while t.pos!=0&&t.count<24{t.push(0);}
                    s.listening=false;s.status="Передаю речь";s.deadline=a.now().wrapping_add(23000);return;
                }
                if !s.send(a,&[0x41]){s.status="Нажми Стоп ещё раз";return;}
                s.deadline=a.now().wrapping_add(23000);
                s.status = "Распознаю речь";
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
                s.submit(a)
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
    if s.load(api) {
        s.connect(api)
    }
    draw(api, s);
    let mut paused = false;
    let _ = api.touch_moves(true);
    let mut drag: Option<(i16, i16)> = None;
    loop {
        let mut dirty = false;
        if let Some(e) = api.event(if s.stream.is_some(){8}else{200}) {
            match e.kind {
                BUTTON => {
                    if s.page == Page::Voice {
                        s.send(api, &[0x42]);
                    }
                    api.keep_screen_on(false);
                    if let Some(mut t)=s.stream.take(){t.close(api);}
                    return 0;
                }
                PAUSE => {
                    drag = None;
                    if s.page==Page::Voice {
                        s.send(api,&[0x42]);s.page=Page::List;s.deadline=0;api.keep_screen_on(false);
                    }
                    paused = true
                }
                RESUME => {
                    paused = false;
                    dirty = true
                }
                TOUCH_DOWN if !paused => {
                    drag = None;
                    if s.page == Page::History && e.y >= 89 && e.y < 226 {
                        drag = Some((e.x, e.y));
                    } else {
                        click(s, api, e.x, e.y);
                        dirty = true;
                    }
                }
                TOUCH_MOVE if !paused && s.page == Page::History => {
                    if let Some((x, y)) = drag {
                        let dy = y as i32 - e.y as i32;
                        let dx = x as i32 - e.x as i32;
                        if dy.abs() >= 38 && dy.abs() > dx.abs() {
                            drag = None;
                            s.turn(api, dy.signum() as i16);
                            dirty = true;
                        }
                    }
                }
                TOUCH_UP => {
                    if let Some((x,y))=drag.take(){
                        if !paused&&s.plugin&&!s.review&&s.page==Page::History&&(x-e.x).abs()<15&&(y-e.y).abs()<15{
                          s.choice=255;s.alert.clear();s.page=Page::React;dirty=true;
                        }
                    }
                },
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
            s.receive(api, p);
            dirty = true;
        }
        let now=api.now();
        if s.buzz!=0&&now.wrapping_sub(s.buzz) as i32>=0{api.vibrate(0,0);s.buzz=0;}
        if s.until!=0&&now.wrapping_sub(s.until) as i32>=0{s.until=0;s.alert.clear();dirty=true;}
        if !paused&&s.page==Page::Wait&&s.code.n==4&&s.deadline==0&&now.wrapping_sub(s.retry)>6000{s.connect(api);dirty=true;}
        if s.owner!=0&&now.wrapping_sub(s.expires) as i32>=0{s.owner=0;s.cached.clear();dirty=true;}
        if !paused&&matches!(s.page,Page::List|Page::History|Page::Compose|Page::Confirm|Page::React|Page::Editing)&&s.deadline==0{
           if now.wrapping_sub(s.last)>22000{s.connect(api);dirty=true;}
           else if now.wrapping_sub(s.ping)>7000{s.send(api,&[0x57]);s.ping=now;}
        }
        if s.page==Page::Voice && s.listening && api.now().wrapping_sub(s.beat)>=3500 {
            s.send(api,&[0x46]);s.beat=api.now();
        }
        if s.deadline != 0 && api.now().wrapping_sub(s.deadline) as i32 >= 0 {
            s.deadline = 0;
            match s.page {
                Page::Voice | Page::Loading => {
                    api.keep_screen_on(false);
                    if s.page == Page::Voice {
                        s.send(api, &[0x42]);
                    }
                    s.page = Page::Wait;
                    s.status = "Нет ответа Android"
                }
                Page::Wait => s.status = "Проверь PIN и мост",
                Page::Sending => {
                    if !s.review&&!s.reacting{s.remember(api);}s.reacting=false;
                    s.page = Page::Result;
                    s.result = false;
                    s.status = "Нет подтверждения"
                }
                Page::List | Page::Quick => {
                    s.page = Page::Wait;
                    s.status = "Нет ответа Android"
                }
                _ => {}
            }
            dirty = true;
        }
        dirty |= s.pump(api);
        if dirty && !paused {
            draw(api, s)
        }
    }
}

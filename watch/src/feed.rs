use super::*;

#[derive(Clone,Copy)]
pub struct Item {
    text: Buf<81>,
    id: u32,
    flags: u8,
}
impl Item {
    const EMPTY:Self=Self{text:Buf::new(),id:0,flags:0};
}
pub struct Feed {
    items:[Item;12],
    pub n:u8,
    pub modern:bool,
    pub eco:bool,
    pub editing:bool,
}
impl Feed {
    pub const fn new()->Self {
        Self{items:[Item::EMPTY;12],n:0,modern:false,eco:false,editing:false}
    }
    pub fn id(&self,i:u8)->u32 {self.items[i as usize].id}
    pub fn close(&mut self){
        self.n=0;self.editing=false;
        self.items.fill(Item::EMPTY);
    }
}
impl State {
    pub fn row(&mut self,a:&Api,d:&[u8]){
        let i=d[1];let total=d[2]&127;
        if i>=total||total>12||i!=self.next{return;}
        let id=u32::from_le_bytes(d[4..8].try_into().unwrap());
        if id==0{return;}
        let item=&mut self.feed.items[i as usize];
        item.id=id;item.flags=d[3];item.text.set(&d[8..]);
        self.next+=1;
        if self.next==total {
            self.feed.n=total;self.num=total;
            self.pos=if d[2]&128!=0{total-1}else{0};
            self.first_block=d[3]&8!=0;
            self.deadline=0;self.page=Page::Feed;self.alert.clear();
            a.keep_screen_on(false);
        }
    }
    fn bottom(&self)->u8{
        self.pos.saturating_sub(1).min(self.feed.n.saturating_sub(3))
    }
    pub fn scroll(&mut self,a:&Api,d:i16){
        if d<0 {
            if self.pos+1<self.feed.n{self.pos+=1;}else{self.open(a,false,254);}
        }else if self.pos>0{self.pos-=1;}
        else if !self.first_block{self.open(a,false,253);}
        else if self.newer{self.open(a,false,255);}
    }
    pub fn bubble(&mut self,y:i16,swipe:bool){
        if !(92..338).contains(&y){return;}
        let i=self.bottom()+((337-y)/82) as u8;
        if i>=self.feed.n{return;}
        self.pos=i;self.alert.clear();self.quote=i;
        if swipe{compose(self);}else{self.page=Page::Actions;}
    }
    pub fn bubbles(&self,a:&Api){
        if self.page==Page::Feed{
            let name=if self.chats[self.idx].typing!=0{lang("Печатает...","Typing...")}else{self.chats[self.idx].title.str()};
            if name.chars().count()<=15{center(a,67,name,MUTED);}else{lines(a,117,67,name,15,1,MUTED);}
            let start=self.bottom();
            for i in start..(start+3).min(self.feed.n){
                let r=&self.feed.items[i as usize];
                let mine=r.flags&1!=0;
                let w=[320,286,344][self.wide as usize];let x=if mine{412-w}else{54};
                let y=256-(i-start) as i16*82;
                tile(a,x,y,w as u16,76,20,if mine{ACC}else{TILE});rect(a,x+4,y+19,4,38,accent());
                let (name,msg)=r.text.str().split_once('\n').unwrap_or(("",r.text.str()));
                if mine{txt(a,x+w-184,y+7,if r.id<=self.chats[self.idx].read{lang("Прочитано","Read")}else{lang("Отправлено","Sent")},0x4208);}
                lines(a,x+16,y+7,name,if mine{5}else{15},1,if mine{0x4208}else{MUTED});
                let ink=if mine{BG}else{TXT};
                if self.size==0{lines(a,x+16,y+30,msg,(w as usize-32)/16,2,ink);}else{scaled(a,x+14,y+28,msg,w-26,self.size,ink);}
                if self.pos==i{pip(a,x+w-19,y+15,accent());}
            }
            button(a,81,345,147,49,lang("К чатам","Chats"),false);
            button(a,235,345,147,49,if self.newer{lang("Новые!","New!")}else{lang("Текст","Text")},true);
            center(a,404,lang("Свайп - ответ","Swipe to reply"),MUTED);
            return;
        }
        let r=&self.feed.items[self.pos as usize];
        lines(a,83,93,r.text.str(),19,3,TXT);
        if self.page==Page::Delete {lines(a,106,158,self.chats[self.idx].title.str(),16,1,MUTED);}
        if self.page==Page::Delete {
            center(a,185,lang("Удалить у всех?","Delete for all?"),WARN);
            button(a,86,230,294,55,lang("Удалить","Delete"),false);
            button(a,106,302,254,54,lang("Отмена","Cancel"),true);
        }else{
            button(a,61,166,168,50,lang("Читать","Read"),true);button(a,237,166,168,50,lang("Реакции","React"),false);
            button(a,61,224,168,50,lang("Ответить","Reply"),false);
            button(a,237,224,168,50,lang("Голос","Voice"),false);
            if r.flags&2!=0{button(a,61,282,168,50,lang("Править","Edit"),false);}
            if r.flags&4!=0{button(a,237,282,168,50,lang("Удалить","Delete"),false);}
            button(a,122,353,222,49,lang("К ленте","Chat"),false);
        }
    }
    fn action(&mut self,a:&Api,remove:bool){
        let mut cmd=[0u8;10];
        cmd[0]=if remove{0x77}else{0x74};
        cmd[1..5].copy_from_slice(&self.chats[self.idx].id.to_le_bytes());
        cmd[5]=self.pos;cmd[6..].copy_from_slice(&self.feed.id(self.pos).to_le_bytes());
        self.next=0;self.quote=self.pos;
        self.feed.editing=!remove;
        self.msg.clear();
        if self.send(a,&cmd){
            self.status=lang("Жду exteraGram","Waiting for app");
            self.page=if remove{Page::Sending}else{Page::Loading};
            self.deadline=a.now().wrapping_add(22000);
        }else{self.page=Page::Wait;self.status=lang("Нет связи","Offline");}
    }
    pub fn feed_click(&mut self,a:&Api,x:i16,y:i16){
        match self.page{
            Page::Feed=>{
                self.quote=255;
                if hit(x,y,81,345,147,49){self.page=Page::List;self.feed.close();}
                else if hit(x,y,235,345,147,49){if self.newer{self.open(a,false,255);}else{compose(self);}}
            }
            Page::Actions=>{
                let flags=self.feed.items[self.pos as usize].flags;
                if hit(x,y,237,166,168,50){self.from_feed=true;self.choice=255;self.page=Page::React;}else if hit(x,y,61,166,176,50){self.open(a,false,self.pos);}
                else if hit(x,y,61,224,168,50){compose(self);}
                else if hit(x,y,237,224,168,50){self.open(a,true,0);}
                else if flags&2!=0&&hit(x,y,61,282,168,50){self.action(a,false);}
                else if flags&4!=0&&hit(x,y,237,282,168,50){self.page=Page::Delete;}
                else if hit(x,y,122,353,222,49){self.page=Page::Feed;}
            }
            _=>{
                if hit(x,y,86,230,294,55){self.action(a,true);}
                else if hit(x,y,106,302,254,54){self.page=Page::Feed;}
            }
        }
    }
}

fn scaled(a:&Api,x:i16,y:i16,t:&str,w:i16,size:u8,c:u16){
 let data=include_bytes!("letters.bin");
 let (step,h,rows)=if size==1{(11,18,2)}else{(19,31,1)};
 let mut u=0;let mut v=0;
 for ch in t.chars(){
   if u+step>w||ch=='\n'{v+=1;u=0;}if v>=rows{break;}if ch=='\n'{continue;}
   let k=match ch as usize{n@32..=126=>n-32,n@1040..=1103=>n-1040+95,1025=>159,1105=>160,_=>{let mut b=[0;4];views::textrow(a,x+u,y+v*h,ch.encode_utf8(&mut b),c);u+=17;continue}};
   for j in 0..14{let bits=data[k*14+j];
    for i in 0..8{if bits&(1<<i)!=0{rect(a,x+u+i*size as i16,y+v*h+j as i16*size as i16,size as u16,size as u16,c);}}
   }u+=step;
 }
}

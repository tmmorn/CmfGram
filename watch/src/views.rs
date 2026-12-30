use super::*;
const GLYPHS:&str=include_str!("glyphs.txt");
const RASTER:&[u8]=include_bytes!("glyphs.bin");
const COLORS:[u16;16]=include!("palette.rs");
fn character(a:&Api,x:i16,y:i16,ch:char,c:u16){
 let mut text=[0;4];
 match ch{
  '·'|'—'|'–'=>a.text(x,y,"-",c),
  '«'|'»'|'“'|'”'=>a.text(x,y,"\"",c),
  '…'=>a.text(x,y,".",c),
  '\u{fe0e}'|'\u{fe0f}'|'\u{200d}'=>{},
  ch if ch.is_ascii()||('А'..='я').contains(&ch)||ch=='ё'||ch=='Ё'=>a.text(x,y,ch.encode_utf8(&mut text),c),
  _=>{
   if let Some(idx)=GLYPHS.chars().position(|v|v==ch){
    let d=&RASTER[idx*128..idx*128+128];
    for (pos,v) in d.iter().enumerate(){
     let xx=x+(pos%8*2) as i16;let yy=y+(pos/8) as i16;
     if v&15>0{rect(a,xx,yy,1,1,COLORS[(v&15) as usize]);}
     if *v>15{rect(a,xx+1,yy,1,1,COLORS[(v>>4) as usize]);}
    }
   }else{tile(a,x+2,y+2,12,12,4,0x4a69);pip(a,x+8,y+8,MUTED);}
  }
 }
}
pub fn textrow(a:&Api,x:i16,y:i16,t:&str,c:u16){
 if t.chars().all(|ch|ch.is_ascii()||('А'..='я').contains(&ch)||ch=='ё'||ch=='Ё'){a.text(x,y,t,c);return;}
 for (i,ch) in t.chars().enumerate(){character(a,x+(i*16) as i16,y,ch,c);}
}
fn pixels()->&'static mut [u8;5184]{unsafe{&mut *arena(0).cast::<[u8;5184]>()}}
pub struct Picture{
 scale:i16,x:i16,y:i16,play:bool,pub len:usize,pub kind:u8,pub tag:u8,pub stage:u8,
}
impl Picture{
 pub const fn new()->Self{Self{scale:7,x:0,y:0,play:false,len:0,kind:0,tag:0,stage:0}}
 pub fn clear(&mut self){pixels().fill(0);self.scale=7;self.x=0;self.y=0;self.play=false;self.len=0;self.stage=0;}
 pub fn zoom(&mut self,step:i16){self.scale=(self.scale+2*step).clamp(7,19);self.pan(0,0);}
 pub fn pan(&mut self,dx:i16,dy:i16){
  let limit=36*self.scale-233;self.x=(self.x+dx).clamp(-limit,limit);self.y=(self.y+dy).clamp(-limit,limit);
 }
 pub fn avatar(&mut self,c:&Chat){
  self.clear();self.kind=3;self.len=5184;
  for (i,p) in pixels().iter_mut().enumerate(){
   let y=i/72*16/72;let x=i%72*16/72;
   let k=((c.face[8+y*4+x/4]>>((x%4)*2))&3) as usize*2;
   let rgb=u16::from_le_bytes([c.face[k],c.face[k+1]]);
   *p=((rgb>>8)&224 | (rgb>>6)&28 | (rgb>>3)&3) as u8;
  }
 }
 pub fn render(&self,a:&Api){
  if self.len==5184{
   for (y,row) in pixels().chunks_exact(72).enumerate(){
    for (x,p) in row.iter().enumerate(){
     let p=*p as u16;
     let r=(p>>5)*31/7;let g=((p>>2)&7)*9;let b=(p&3)*31/3;
     let u=233+self.x+(x as i16-36)*self.scale;let v=233+self.y+(y as i16-36)*self.scale;
     let w=(u+self.scale).min(466)-u.max(0);let h=(v+self.scale).min(466)-v.max(0);
     if w>0&&h>0{rect(a,u.max(0),v.max(0),w as u16,h as u16,(r<<11)|(g<<5)|b);}
    }
   }
   button(a,148,388,170,44,lang("Назад","Back"),true);
  }else{
   center(a,174,if self.kind==1{lang("Загружаю фото","Loading photo")}else if self.stage==0{lang("Получаю голосовое","Loading audio")}else if self.play{lang("В наушниках","Headphones")}else{lang("Распознаю речь","Transcribing")},TXT);
   let n=if self.kind==1{(self.len*280/5184) as u16}else{(a.now()/9%271) as u16};
   tile(a,93,221,280,8,4,TILE);
   if self.kind==1{if n>0{rect(a,93,221,n,8,accent());}}else{rect(a,93+n as i16,221,10,8,accent());}
   button(a,115,296,236,50,lang("Отмена","Cancel"),true);
  }
 }
}
impl State{
 pub fn start_media(&mut self,a:&Api,play:bool){
  self.pic.clear();self.pic.tag=self.pic.tag.wrapping_add(1);
  self.pic.play=play;let mut cmd=[if play{0x6c}else{0x65},0,0,0,0,self.pos,self.pic.tag];cmd[1..5].copy_from_slice(&self.chats[self.idx].id.to_le_bytes());
  if self.send(a,&cmd){
   self.deadline=a.now().wrapping_add(21000);self.page=Page::Media;a.keep_screen_on(true);
  }else{self.connect(a);}
 }
 pub fn receive_media(&mut self,a:&Api,d:&[u8]){
  if self.page!=Page::Media||d.len()<2||d[1]!=self.pic.tag||self.pic.len==5184{return;}
  self.deadline=a.now().wrapping_add(21000);
  match d[0]{
   0x66 if d.len()==3=>{self.pic.stage=d[2];if d[2]==2&&self.pic.play{self.send(a,&[0x57]);}},
   0x67 if d.len()>4&&self.pic.kind==1=>{
    let at=u16::from_le_bytes([d[2],d[3]]) as usize;
    let end=at+d.len()-4;
    if at!=self.pic.len||end>5184||d.len()!=4+84.min(5184-at){
     self.media_end(a,lang("Повтори загрузку","Retry download"));return;
    }
    pixels()[at..end].copy_from_slice(&d[4..]);self.pic.len=end;
    if end==5184{self.deadline=0;a.keep_screen_on(false);}
   }
   0x6b if d.len()>=6&&d.len()<=88&&d.len()%2==0&&self.pic.kind==1=>{
    let mut at=u16::from_le_bytes([d[2],d[3]]) as usize;
    if at!=self.pic.len{self.media_end(a,lang("Повтори загрузку","Retry download"));return;}
    for run in d[4..].chunks_exact(2){
     let end=at+run[0] as usize;
     if end==at||end>5184{self.media_end(a,lang("Повтори загрузку","Retry download"));return;}
     pixels()[at..end].fill(run[1]);at=end;
    }
    self.pic.len=at;
    if at==5184{self.deadline=0;a.keep_screen_on(false);}
   }
   0x68 if self.pic.kind==2=>{
    self.page=Page::Loading;self.msg.clear();self.next=0;self.target=0;self.target_msg=self.pos;
    self.full=false;self.pic.kind=0;self.status=lang("Получаю текст","Loading text");
   }
   0x6a=>{self.media_end(a,core::str::from_utf8(&d[2..]).unwrap_or(lang("Проверь файл","Check file")));}
   _=>{}
  }
 }
 pub fn media_end(&mut self,a:&Api,msg:&str){
  if self.pic.len<5184{self.send(a,&[0x69,self.pic.tag]);}
  self.pic.clear();self.page=if self.pic.kind==3{Page::List}else{Page::History};self.deadline=0;a.keep_screen_on(false);
  self.alert.set(msg.as_bytes());self.until=a.now().wrapping_add(3500);
 }
 pub fn full_toggle(&mut self,a:&Api){
  if self.review||self.page!=Page::History{return;}
  let next=if self.full{self.sheet.saturating_mul(2)}else{self.sheet/2};
  self.full=!self.full;self.request_page(a,false,self.pos,next);
 }
 pub fn reader(&self,a:&Api){
  if self.page==Page::Loading{center(a,223,lang("Загружаю...","Loading..."),MUTED);return;}
  let mut ratio_text=Buf::<28>::new();ratio(&mut ratio_text,self.sheet+1,self.sheets);
  center(a,58,ratio_text.str(),MUTED);
  let n=self.msg.str().split('\n').take(12).count();
  let y=225-(n as i16-1)*11;
  for(i,row) in self.msg.str().split('\n').take(12).enumerate(){
   textrow(a,65,y+(i as i16)*22,row,TXT);
  }
  rect(a,140,379,186,4,TILE);
  rect(a,140,379,((self.sheet as u32+1)*186/self.sheets.max(1) as u32) as u16,4,accent());
  center(a,399,lang("Коснись для выхода","Tap to close"),MUTED);
 }
 pub fn mic_tick(&mut self,a:&Api)->bool{
  let now=a.now();if now.wrapping_sub(self.meter_tick)<if self.feed.eco{300}else{136}{return false;}
  self.meter_tick=now;
  if let Some(mic)=self.stream.as_mut().and_then(|s|s.mic.as_mut()){
   self.peak=(mic.take_level()/50).min(255) as u8;
  }
  self.levels.rotate_left(1);self.levels[22]=self.peak;self.peak=0;true
 }
 pub fn meter(&self,a:&Api){
  let label=match self.mic_source{1=>lang("Телефон","Phone"),2=>lang("CMF напрямую","CMF direct"),3=>"CMF Bluetooth",_=>"Bluetooth"};
  center(a,84,label,ACC);
  let seconds=a.now().wrapping_sub(self.mic_start)/1000;
  let min=seconds/60;
  let d=|i:u32|b'0'+(i%10) as u8;
  let time=[d(min/100),d(min/10),d(min),b':',d(seconds/10),d(seconds)];
  let bytes=if min>99{&time[..]}else{&time[1..]};
  dotnum(a,119,core::str::from_utf8(bytes).unwrap_or(""));
  for(i,v) in self.levels.iter().enumerate(){
   let h=4+*v as u16*54/255;
   tile(a,96+i as i16*12,198-(h as i16)/2,8,h,4,if i>=18{accent()}else if *v<5{0x6b6d}else{ACC});
  }
  button(a,78,251,310,55,lang("Стоп","Stop"),true);
  center(a,390,if self.mic_source==2&&self.stream.as_ref().is_some_and(|s|s.mic.as_ref().is_some_and(|m|m.channels==0)){lang("Ожидаю звук","Waiting for audio")}else{lang("Говори до Стоп","Speak until Stop")},MUTED);
 }
}

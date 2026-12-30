use super::{Api,State,Buf,material,wire,Page,ACC,TXT,TILE,MUTED,accent,center,button,lines,ratio,tile,rect};
use aes_gcm::{Aes256Gcm,KeyInit,Nonce,Tag,aead::AeadInPlace};

// Bounded variable-length entries in each chat prevent a long group conversation
// from evicting the other five. Length zero terminates the list.
const POOL:usize=4026;
const LIMITS:[usize;4]=[1,3,6,12];
fn expand(mut data:&[u8],out:&mut Buf<392>)->bool{
 while !data.is_empty(){
  let b=data[0];
  let ch=match b{
   0..=127=>b as char,
   128..=191=>char::from_u32(0x410+(b-128) as u32).unwrap(),
   192=>'ё',193=>'Ё',
   _=>{
    let k=if b<224{2}else if b<240{3}else{4};
    if data.len()<k{return false;}
    let Ok(t)=core::str::from_utf8(&data[..k]) else{return false};
    data=&data[k..];out.push(t.chars().next().unwrap());continue;
   }
  };
  out.push(ch);data=&data[1..];
 }
 true
}
const DATA:usize=POOL+1;
const START:usize=49;
const END:usize=START+DATA;
const SIZE:usize=END+16;
const _:()=assert!(SIZE<=4096);
const _:()=assert!(SIZE<=4200);
// The loader has one task. Never put this buffer on its small stack.
fn storage()->&'static mut [u8;SIZE]{unsafe{&mut *super::arena(5200).cast::<[u8;SIZE]>()}}

fn seconds(a:&Api)->u32{
 let Some(t)=a.time() else{return 0};
 if !(2020..=2099).contains(&t.year)||!(1..=12).contains(&t.month)||!(1..=31).contains(&t.day)||t.hour>=24||t.minute>=60||t.second>=60{return 0;}
 let y=u32::from(t.year)-2000;
 let mut days=y*365+(y+3)/4+u32::from(t.day)-1;
 days+=[0,31,59,90,120,151,181,212,243,273,304,334][t.month as usize-1];
 if t.month>2&&y%4==0{days+=1;}
 let off=if t.utc_offset_min.unsigned_abs()<=840{t.utc_offset_min as i32*60}else{0};
 (days*86400+t.hour as u32*3600+t.minute as u32*60+t.second as u32).wrapping_sub(off as u32)
}
pub struct Archive {
 data:[u8;DATA],limit:usize,hours:u8,stamp:u32,nonce:[u8;12],pub(super) writable:bool,valid:bool,
 pub viewing:bool,selected:usize,line:usize,
 pending:[u8;196],p_id:u32,p_index:u8,p_next:u8,p_total:u8,
 pub(super) dirty:bool,last_save:u32,check:u32,pub error:bool,
}
impl Archive{
 pub const fn new()->Self{
  Self{data:[0;DATA],limit:3,hours:0,stamp:0,nonce:[0;12],writable:false,valid:false,viewing:false,selected:0,line:0,pending:[0;196],p_id:0,p_index:0,p_next:0,p_total:0,dirty:false,last_save:0,check:0,error:false}
 }
 fn clear(&mut self){
  self.data.fill(0);self.valid=false;self.viewing=false;self.hours=0;self.stamp=0;
  self.writable=false;self.dirty=false;self.pending.fill(0);self.p_next=0;self.selected=0;self.line=0;
 }
 // The final authenticated byte records the number of active chat partitions.
 fn slots(&self)->usize{(self.data[POOL] as usize).clamp(1,6)}
 fn width(&self)->usize{POOL/self.slots()}
 fn alias(&self,index:usize)->u64{
  let at=index*self.width();u64::from_le_bytes(self.data[at..at+8].try_into().unwrap())
 }
 fn field(&self,offset:usize,max:usize)->&str{
  let n=(self.data[offset] as usize).min(max);
  core::str::from_utf8(&self.data[offset+1..offset+1+n]).unwrap_or("")
 }
 fn place(&mut self,at:usize,cap:usize,b:&[u8]){
  if b.len()>cap||core::str::from_utf8(b).is_err(){return;}
  self.data[at..at+cap+1].fill(0);self.data[at]=b.len() as u8;
  self.data[at+1..at+1+b.len()].copy_from_slice(b);self.dirty=true;
 }
 fn active(&self,now:u32)->bool{
  self.hours!=0&&self.stamp!=0&&now>=self.stamp&&now-self.stamp<(self.hours as u32)*3600
 }
 pub fn has(&self)->bool{self.hours!=0&&(0..self.slots()).any(|i|self.data[i*self.width()+47]!=0)}
 fn entry(&self,idx:usize,line:usize)->&[u8]{
  let width=self.width();let mut data=&self.data[width*idx+47..width*(idx+1)];
  for i in 0..=line{
   if data.is_empty()||data[0]==0||data[0] as usize>=data.len(){return &[];}
   let next=1+data[0] as usize;
   if i==line{return &data[1..next];}
   data=&data[next..];
  }
  &[]
 }
 fn trim(&mut self,idx:usize){
  let width=self.width();let mut data=&mut self.data[width*idx+47..width*(idx+1)];
  for _ in 0..self.limit{
   if data.is_empty()||data[0]==0||data[0] as usize>=data.len(){break;}
   let next=1+data[0] as usize;data=&mut data[next..];
  }
  data.fill(0);
 }
 fn put(&mut self,idx:usize,mode:u8,n:usize){
  let b=&self.pending[..n];
  let top=self.entry(idx,0);
  let start=idx*self.width()+47;
  let end=(idx+1)*self.width();
  let mut pos=start;
  match mode{
   255|253=>{
    // New message or latest preview on reconnect. Keep a longer history copy.
    if top==b||mode==253&&top.windows(n).any(|v|v==b){return;}
    self.data.copy_within(start..end-1-n,start+1+n);
   }
   0|254=>self.data[start..end].fill(0),
   _=>{
    // A history block is delivered newest first. Never insert a partial entry.
    for _ in 0..mode{
     if pos>=end||self.data[pos]==0{return;}
     pos+=1+self.data[pos] as usize;
    }
    if pos+n>=end{return;}
    self.data[pos..end].fill(0);
   }
  }
  self.data[pos]=n as u8;
  self.data[pos+1..pos+1+n].copy_from_slice(b);
  self.trim(idx);self.dirty=true;
 }
 pub fn step(&mut self,d:i16){
  let mut idx=self.selected;let mut pos=self.line;
  for _ in 0..self.slots()*self.limit{
   let v=((idx*self.limit+pos) as i16+d.signum()).rem_euclid((self.slots()*self.limit) as i16) as usize;
   idx=v/self.limit;pos=v%self.limit;
   if !self.entry(idx,pos).is_empty(){self.selected=idx;self.line=pos;break;}
  }
 }
 pub fn enter(&mut self){
  if !self.has(){return;}
  self.selected=self.slots()-1;self.line=self.limit-1;self.step(1);self.viewing=true;
 }
 pub fn draw(&self,a:&Api){
  let at=self.selected*self.width();
  let mut b=Buf::<28>::new();
  let count=(0..self.limit).take_while(|i|!self.entry(self.selected,*i).is_empty()).count();
  ratio(&mut b,(self.line+1) as u16,count as u16);
  center(a,43,super::lang("ОФЛАЙН","OFFLINE"),accent());
  let name=self.field(at+8,38);
  lines(a,102,78,name,16,1,TXT);
  tile(a,52,112,362,208,20,TILE);
  let mut text=Buf::<392>::new();
  if expand(self.entry(self.selected,self.line),&mut text){lines(a,66,118,text.str(),21,10,TXT);}
  button(a,103,326,70,45,"<",true);button(a,293,326,70,45,">",true);
  center(a,340,b.str(),ACC);button(a,142,381,182,40,super::lang("Закрыть","Close"),false);
  let left=self.stamp.saturating_add(self.hours as u32*3600).saturating_sub(seconds(a));
  rect(a,149,431,168,3,MUTED);rect(a,149,431,(168*left/(self.hours as u32*3600).max(1)).min(168) as u16,3,accent());
 }
}
impl State{
 pub fn restore(&mut self,a:&Api)->bool{
  let b=storage();let n=a.load(b);
  if !(n==32||n==SIZE as i32)||&b[..4]!=b"WG02"||(&b[4..8]!=b"VIEW"&&!b[4..8].iter().all(u8::is_ascii_digit)){return false;}
  unsafe{super::ENGLISH=&b[8..10]==b"EN";}
  self.epoch=u64::from_le_bytes(b[24..32].try_into().unwrap());
  if n==SIZE as i32{
   let arc=&mut self.archive;
   let key=wire::key(&material(b[4..8].try_into().unwrap()),b'C');
   let Ok(cipher)=Aes256Gcm::new_from_slice(&key) else{return true};
   let (header,body)=b.split_at_mut(START);
   arc.stamp=u32::from_le_bytes(header[44..48].try_into().unwrap());arc.hours=header[48]&31;arc.limit=LIMITS[((header[48]>>5)&3) as usize];
   arc.data.copy_from_slice(&body[..DATA]);
   if !matches!(arc.hours,1|3|6|12|24)||!arc.active(seconds(a))||
    cipher.decrypt_in_place_detached(Nonce::from_slice(&header[32..44]),&header[32..],&mut arc.data,Tag::from_slice(&body[DATA..])).is_err(){arc.clear();}
   else{arc.valid=true;}
  }
  true
 }
 pub fn persist(&mut self,a:&Api)->bool{
  if self.code.n!=4&&self.archive.has(){return false;}
  let b=storage();
  // Retain a legacy header only while its unchanged ciphertext is still used.
  // Fresh archives use an installation-specific key separate from the online PIN.
  b[..4].copy_from_slice(b"WG02");b[8..24].fill(0);if unsafe{super::ENGLISH}{b[8..10].copy_from_slice(b"EN");}b[24..32].copy_from_slice(&self.epoch.to_le_bytes());
  let arc=&mut self.archive;
  if !arc.active(seconds(a)){arc.clear();}
  if arc.writable&&arc.has()&&arc.dirty{
   b[4..8].copy_from_slice(b"VIEW");
   let key=wire::key(&material(b"VIEW"),b'C');
   let Ok(cipher)=Aes256Gcm::new_from_slice(&key) else{return false};
   let (h,p)=b.split_at_mut(START);
   h[32..44].copy_from_slice(&arc.nonce);h[44..48].copy_from_slice(&arc.stamp.to_le_bytes());h[48]=arc.hours|((LIMITS.iter().position(|v|*v==arc.limit).unwrap_or(1) as u8)<<5);
   for n in arc.nonce.iter_mut().rev(){*n=n.wrapping_add(1);if *n!=0{break;}}
   p[..DATA].copy_from_slice(&arc.data);
   let Ok(tag)=cipher.encrypt_in_place_detached(Nonce::from_slice(&h[32..44]),&h[32..],&mut p[..DATA]) else{return false};
   p[DATA..].copy_from_slice(&tag);arc.valid=true;
  }
  if !arc.has(){arc.valid=false;b[32..].fill(0);b[4..8].copy_from_slice(b"VIEW");}
  let ok=a.save(&b[..if arc.valid{SIZE}else{32}])==0;
  arc.last_save=a.now();arc.error=!ok;if ok{arc.dirty=false;}
  ok
 }
 pub fn forget_chat(&mut self,a:&Api,id:u64){
  let arc=&mut self.archive;
  if !arc.writable||id==0{return;}
  let size=arc.width();
  for i in 0..arc.slots(){
   if arc.alias(i)==id{
    arc.data[i*size..(i+1)*size].fill(0);arc.pending.fill(0);arc.p_next=0;arc.dirty=true;
    self.persist(a);return;
   }
  }
 }
 pub fn purge(&mut self,a:&Api){
  let save=self.archive.valid||self.archive.error;
  self.archive.clear();
  if save{self.persist(a);}
 }
 pub fn retention(&mut self,a:&Api,d:&[u8]){
  if !self.plugin||!matches!(d[1],1|3|6|12|24)||seconds(a)==0{self.purge(a);return;}
  let arc=&mut self.archive;
  if !LIMITS.contains(&(d[14] as usize)){self.purge(a);return;}
  arc.limit=d[14] as usize;arc.p_next=0;
  for i in 0..arc.slots(){arc.trim(i);}
  arc.nonce.copy_from_slice(&d[2..14]);arc.writable=true;arc.hours=d[1];arc.stamp=seconds(a);arc.dirty=true;
 }
 pub fn reconcile(&mut self,a:&Api){
  let arc=&mut self.archive;
  if !arc.writable{return;}
  let slots=self.count.clamp(1,6);
  let width=POOL/slots;
  let old=arc.width();
  // Repartition atomically between syncs. Use the output buffer while the
  // previously committed ciphertext is still on flash. Never snapshot plaintext.
  {
   let tmp=&mut storage()[START..END];
   tmp.fill(0);tmp[POOL]=slots as u8;
   for (i,c) in self.chats[..self.count].iter().enumerate(){
    if c.alias==0{continue;}
    if let Some(j)=(0..arc.slots()).find(|j|arc.alias(*j)==c.alias){
     let n=old.min(width);
     tmp[i*width..i*width+n].copy_from_slice(&arc.data[j*old..j*old+n]);
    }
   }
   arc.data.copy_from_slice(tmp);tmp.fill(0);
  }
  arc.valid=false;arc.dirty=true;
  for i in 0..slots{arc.trim(i);}
  self.persist(a);
 }
 pub fn receive_cache(&mut self,d:&[u8]){
  let arc=&mut self.archive;
  if !arc.writable||d.len()<9||d.len()>88||(d[5] as usize>=arc.limit&&d[5]<253)||d[7]==0||d[7]>3||d[6]>=d[7]{return;}
  let id=u32::from_le_bytes(d[1..5].try_into().unwrap());
  let Some(c)=self.chats[..self.count].iter().find(|c|c.id==id&&c.alias!=0) else{return;};
  if d[6]==0{arc.p_id=id;arc.p_index=d[5];arc.p_total=d[7];arc.p_next=0;}
  let off=d[6] as usize*80;let end=off+d.len()-8;
  if arc.p_id!=id||arc.p_index!=d[5]||arc.p_next!=d[6]||arc.p_total!=d[7]||end>196||(d[6]+1<d[7]&&d.len()!=88){return;}
  arc.pending[off..end].copy_from_slice(&d[8..]);arc.p_next+=1;
  if arc.p_next!=arc.p_total||!expand(&arc.pending[..end],&mut Buf::<392>::new()){return;}
  let Some(i)=(0..arc.slots()).find(|i|arc.alias(*i)==c.alias).or_else(||(0..arc.slots()).find(|i|arc.alias(*i)==0)) else{return};
  let at=i*arc.width();
  arc.data[at..at+8].copy_from_slice(&c.alias.to_le_bytes());
  arc.place(at+8,38,c.title.str().as_bytes());
  arc.put(i,d[5],end);
 }
 pub fn archive_tick(&mut self,a:&Api)->bool{
  if self.archive.hours==0{return false;}
  let ms=a.now();
  if ms.wrapping_sub(self.archive.check)<950{return false;}
  self.archive.check=ms;
  let now=seconds(a);
  if !self.archive.active(now){self.purge(a);return true;}
  if self.archive.writable&&self.archive.dirty&&ms.wrapping_sub(self.archive.last_save)>8000{self.persist(a);}
  self.archive.viewing&&now%15==0
 }
 pub fn touch_archive(&mut self,a:&Api){
  if self.archive.writable&&self.salt.is_some()&&self.page!=Page::Wait{
   let now=seconds(a);if !self.archive.active(now){self.purge(a);}else{self.archive.stamp=now;}
  }
 }
 pub fn lost_link(&mut self,a:&Api){
  if self.archive.writable&&self.archive.has(){self.archive.dirty=true;self.persist(a);}
  self.archive.writable=false;
 }
}

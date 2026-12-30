"""Build 16px text glyphs with 3-3-2 colour. Using standard Noto Color Emoji."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import sys
font=ImageFont.truetype(sys.argv[1] if len(sys.argv)>1 else '/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf',109)
chars="😀😃😄😁😆😅😂🤣🥲😊😇🙂🙃😉😌😍🥰😘😗😙😚😋😛😝😜🤪🤨🧐🤓😎🤩🥳😏😒😞😔😟😕🙁☹😣😖😫😩🥺😭😢😤😡🤬🤯😳🥵🥶😱😨😰😥🤗🤔🫡🤭🤫🤥😶😐😑😬🙄😯😴🤤😪😵🤐🤢🤮🤧😷🤒🤕😈👿🤡💀👻👽🤖💩🎃😺😻😹❤🧡💛💚💙💜🖤🤍🤎💔💕💞💖💗💘💋💯💥✨🔥⭐🌟⚡☀🌙🌈❄☁👍👎👌🤌✌🤞🤟🤘🤙👋👏🙌👐🤝🙏✍💪🖕👀👁👄🧠👑🌹🌸🍀💐🐱🐶🐈🐕🍕🍔🍟☕🍺🍷🎉🎁🎂⚽🏆🎮🎧🎵💻📱⌚📷🔋💡⏰🚗🚀✈🏠📌💬✅❌⚠❗❓✔☑➕➡⬅⬆⬇📍📸🎤"
chars=chars[:29]+"🤔🤗🙄😐😎🥺😭😢😡😱😴🤡💀👻❤🧡💛💚💙💜🖤🤍🤎💔💕💗💋💯💥✨🔥⭐🌟⚡☀🌙🌈👍👎👌✌🤞🤙👋👏🙌🤝🙏💪🖕👀🌹🐱🐶🎉🎁🎂⚽🎮🎧📱📷🚀✅❌⚠❗❓✔"
dest=Path(__file__).resolve().parents[1]/'watch/src'
chars="".join(dict.fromkeys(chars))
data=bytearray()
palette=[(25,25,25),(255,255,250),(227,39,33),(249,121,28),(255,189,16),(255,224,37),(133,61,10),(155,160,165),(93,189,255),(51,104,210),(60,186,74),(174,84,199),(255,93,151),(245,178,143),(243,221,80)]
for ch in chars:
 im=Image.new('RGBA',(148,148))
 ImageDraw.Draw(im).text((5,6),ch,font=font,embedded_color=True)
 im=im.resize((16,16),Image.Resampling.LANCZOS)
 def idx(p):
  r,g,b,a=p
  if a<65:return 0
  return 1+min(range(15),key=lambda k:sum((i-j)**2 for i,j in zip(palette[k],p[:3])))
 colors=[idx(c) for c in list(im.get_flattened_data() if hasattr(im,"get_flattened_data") else im.getdata())]
 data.extend(colors[i]|colors[i+1]<<4 for i in range(0,256,2))
(dest/'glyphs.bin').write_bytes(data)
(dest/'glyphs.txt').write_text(chars)
(dest/'palette.rs').write_text(str([0]+[((r>>3)<<11)|((g>>2)<<5)|(b>>3) for r,g,b in palette]))
print(len(chars),len(data))

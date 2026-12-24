import re
from PIL import Image
src=open('build/parts/store/pops.py',encoding='utf-8').read()
a=src.index('def bubble'); b=src.index("chat = Image.open")
from PIL import ImageDraw, ImageFilter
exec(src[a:b])
B='build/parts/store/'
chat=Image.open(B+'chat6.png').convert('RGB')
def narrow(box,keep_l,keep_r):
    """The same bubble as on a narrower phone: only the empty middle is left out."""
    im=chat.crop(box); w=keep_l+keep_r; o=Image.new('RGB',(w,im.height))
    # the green one's colour runs from left to right: squeeze its empty ground, then lay the words and the buttons on it as they were
    g=im.crop((im.width-keep_r-4,0,im.width-keep_r,im.height))
    o.paste(im.crop((0,0,keep_l,im.height)),(0,0)); o.paste(im.crop((im.width-keep_r,0,im.width,im.height)),(keep_l,0))
    return o
import sys
m=chat.crop((134,707,1048,784)); h=chat.crop((31,1530,946,1607))
o=Image.new('RGB',(930,170)); o.paste(m,(0,0)); o.paste(h,(0,85)); o.save(B+'bub.png')
import numpy as np
def narrower(im,l,r):
    a=np.asarray(im).astype(float); W=a.shape[1]; g=a[12][np.clip(np.arange(W),40,W-41)]; w=l+r
    out=np.concatenate([a[:,:l],a[:,W-r:]],1); og=np.concatenate([g[:l],g[W-r:]],0)
    ng=np.stack([np.interp(np.linspace(40,W-40,w),np.arange(W),g[:,c]) for c in range(3)],1)
    return Image.fromarray(np.clip(out*ng[None]/np.maximum(og[None],1),0,255).astype('uint8'))
def rounded(im,k):
    m=Image.new('L',(im.width*4,im.height*4),0); ImageDraw.Draw(m).rounded_rectangle((4,4,im.width*4-4,im.height*4-4),136,fill=255)
    c=im.convert('RGBA'); c.putalpha(m.resize(c.size,Image.LANCZOS)); return c.resize((round(c.width*k),round(c.height*k)),Image.LANCZOS)
pop=Image.new('RGBA',(1080,1920),(0,0,0,0))
mine=rounded(narrower(m,287,60),1.12); his=rounded(narrower(h,552,58),1.12)
print(mine.size,his.size)
lay(pop,mine,(1080-34-mine.width,1236)); lay(pop,his,(34,1336))
bot=Image.open(B+'cf.png').crop((464,0,928,464)).resize((430,430),Image.LANCZOS)
lay(pop,bot,(-40,1424),22,130)
pop.save(B+'raw/pop_studio.png')

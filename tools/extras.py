"""Complète les catalogues : Nothing, OnePlus, Motorola, crDroid et TWRP. À lancer après catalogue.py.

Usage : python3 extras.py DONNEES, avec en plus de ce que demande catalogue.py :
  s14/tw/   clone de TeamWin/twrpme
  s14/cr*/  clones de crdroidandroid/android_vendor_crDroidOTA, une branche par dossier
"""
import collections,csv,glob,json,os,re,sys
import yaml
S=sys.argv[1].rstrip('/')+'/'; O=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../app/src/main/assets/')
load=lambda f:[l.rstrip('\n').split('\t') for l in open(O+f,encoding='utf8')]
M={r[0]:tuple(r[1:]) for r in load('models.tsv') if r[2] in 'SGX'}
LOS={r[0]:tuple(r[1:]) for r in load('lineage.tsv') if r[0] in M}
P=[x for x in csv.reader(open(S+'ref/dev2.csv','rb').read().decode('utf-16').splitlines()) if len(x)==4]
W={}
for f in sorted(glob.glob(S+'ref/lw/_data/devices/*.yml')):
    y=yaml.safe_load(open(f)); W.setdefault(y['codename'],y)
models=lambda c:[re.sub(r'/.*','',str(m)).strip() for m in (W.get(c,{}).get('models') or [])]
def los(c):
    y=W[c]; b=y.get('before_install'); b=b if isinstance(b,dict) else {}
    v=str(b.get('version','')) if b.get('instructions')=='needs_specific_android_fw' else ''
    return (c,v,'0' if y.get('is_unlockable') is False else '1')
CR={}
for f in glob.glob(S+'s14/cr*/*.json'):
    for x in json.load(open(f)).get('response') or []: CR[os.path.basename(f)[:-5]]=(x.get('oem') or '').lower()

# Touches : combinaison, puis u (câble USB branché), m (choisir Recovery dans le menu), r (au redémarrage).
def keys(c,k):
    t=re.sub(r'<[^>]+>','',str(W.get(c,{}).get(k) or ''))
    m=re.search(r'hold ((?:(?:Volume|Vol) ?(?:Up|Down)|Power|Home|Bixby)(?: \+ (?:Volume (?:Up|Down)|Power|Home|Bixby))+)',t,re.I)
    if not m or 'SafeStrap' in t: return ''
    f=('u' if re.search('connect USB|USB plugged|connected to a PC',t) else '')+('m' if re.search('(?i)select|scroll|menu|choose',t) else '')+('r' if t.startswith('Reboot') else '')
    return ' + '.join(z.strip().title() for z in m[1].split('+'))+('|'+f if f else '')

# TWRP : dossier de téléchargement, puis méthode (o Odin, b démarrage temporaire, f fastboot, x autre) et r si Magisk est conseillé d'abord.
T=[]
for f in sorted(glob.glob(S+'s14/tw/_*/*.*')):
    m=re.match(r'---\n(.*?)\n---(.*)',open(f,errors='replace').read(),re.S)
    if not m or 'codename:' not in m[1] or '/_drafts' in f: continue
    d={l.split(':',1)[0].strip():l.split(':',1)[1].strip().strip('"') for l in m[1].split('\n') if ':' in l}
    inc=set(re.findall(r'include (\w+)\.html',m[2])); folder=d.get('downloadfolder','')
    if not folder or 'download' not in inc: continue
    how='o' if 'odininstall' in inc else 'b' if 'fastbootabinstall' in inc else 'f' if 'fastbootinstall' in inc else 'x'
    page=f.split('/_')[-1].rsplit('.',1)[0]
    T.append((d['oem'],d['codename'],d['title'],folder,how+('r' if 'samsungsystemasroot' in inc else ''),page))
byc=collections.defaultdict(list)
for t in T:
    if '|' not in t[3]: byc[t[0],t[1]].append(t)
SM=re.compile(r'(?:SM|GT|SGH|SCH|SPH|SHV|SCL)-[A-Z]?\d{3,4}[A-Z0-9]*',re.I)
twrp,code={},{}
play=collections.defaultdict(set)
for b,n,c,m in P: play[b.lower(),c].add(m)
# Samsung : seulement par référence exacte ou nom de code identique ; un modèle « voisin » pourrait être bloqué.
for c in sorted(set(W)|set(CR)|{t[1] for t in T if t[0]=='Samsung'},key=lambda c:(c not in W,c not in CR,c)):
    if c in W and W[c]['vendor']!='Samsung': continue
    ms=[m for m in (models(c) or play.get(('samsung',c),())) if M.get(m,(0,''))[1]=='S']
    for m in ms:
        if c in W or c in CR: code.setdefault(m,c)
        for t in byc.get(('Samsung',c),()): twrp.setdefault(m,t[3:])
for t in sorted(T):
    if t[0]!='Samsung': continue
    p=t[3].split('|')
    if len(p)>1:
        for a,b in zip(p[::2],p[1::2]):
            for m in SM.findall(a):
                if m in M and re.fullmatch(r'\w+',b): twrp[m]=(b,t[4],t[5])
    else:
        for m in SM.findall(t[2]):
            if m in M: twrp.setdefault(m,t[3:])
for r in LOS:
    if M[r][1]=='S': code[r]=LOS[r][0]

# Nouvelles marques : Nothing (officiel), OnePlus et Motorola (alternatives uniquement).
have=lambda oem,c:c in W or c in CR or (oem,c) in byc
for b,n,c,m in P:
    if b=='Nothing' and 'Watch' not in n and m!=n and re.fullmatch(r'(A|AIN)\d+\w*',m): M[m]=(n if n.startswith('Nothing') else 'Nothing '+n,'N',c)
M['A001']=('CMF Phone 2 Pro','N','Galaga'); M['A015']=('CMF Phone 1','N','Tetris')
old={'ONEPLUS A3000':'oneplus3','ONEPLUS A3003':'oneplus3','ONEPLUS A3010':'oneplus3','ONEPLUS A5000':'cheeseburger','ONEPLUS A5010':'dumpling','ONEPLUS A6000':'enchilada','ONEPLUS A6003':'enchilada','ONEPLUS A6010':'fajita','ONEPLUS A6013':'fajita','A0001':'bacon','ONE A2003':'oneplus2','ONE A2005':'oneplus2'}
one={m:c for c in W if W[c]['vendor']=='OnePlus' for m in models(c)}; one.update(old)
names={m:n for b,n,c,m in P if b.lower()=='oneplus' and n}
for m,c in one.items():
    if have('OnePlus',c):
        n=names.get(m) or W.get(c,{}).get('name','')
        n=n if re.search('[A-Za-z]',n) and n!=m else W.get(c,{}).get('name',n)
        n=re.sub(r'^(OnePlus|ONE ?PLUS) ?','',n)
        if n and n.isascii(): M[m]=('OnePlus '+n,'O',c)
moto={c for c in W if W[c]['vendor']=='Motorola'}|{t[1] for t in T if t[0]=='Motorola'}
nice={}
for b,n,c,m in P:
    if b.lower()=='motorola' and n and c not in nice: nice[c]=n
for c in sorted(moto|{c for c in CR if CR[c]=='motorola'}):
    if not re.fullmatch(r'\w+',c): continue
    n=W[c]['name'] if c in W else nice.get(c) or next((t[2] for t in byc.get(('Motorola',c),())),'')
    if isinstance(n,list): n=n[0]
    if n: M[c]=(re.sub(r'(?i)^motorola |\s*\(%s\)'%c,'',n),'M',c); M[c]=('Motorola '+M[c][0][:1].upper()+M[c][0][1:],)+M[c][1:]
OEM={'G':'Google','X':'Xiaomi','N':'Nothing','O':'OnePlus','M':'Motorola'}
for m,(n,b,c) in M.items():
    if b=='S': continue
    if b in 'NOM' and c in W: LOS[m]=los(c)
    for t in byc.get((OEM[b],c),()):
        if re.fullmatch(r'\w+',t[3]): twrp[m]=t[3:]
twrp={m:t for m,t in twrp.items() if re.fullmatch(r'\w+',t[0])}
key=lambda i:('SGXNOM'.index(i[1][1]),[(0,int(z),'') if z.isdigit() else (1,0,z) for z in re.split(r'(\d+)',i[1][0].lower()) if z],i[0])
keep=[(m,v) for m,v in ((r[0],tuple(r[1:])) for r in load('models.tsv')) if v[1] in 'SGX']
new=sorted(((m,v) for m,v in M.items() if v[1] in 'NOM'),key=key)
open(O+'models.tsv','w',encoding='utf8').write(''.join('\t'.join((m,)+v)+'\n' for m,v in keep+new))
open(O+'lineage.tsv','w').write(''.join('\t'.join((m,)+v)+'\n' for m,v in sorted(LOS.items())))
rows=[]
for m in sorted(M):
    c=code.get(m,'') if M[m][1]=='S' else M[m][2]
    if m in twrp or m in code or c in W: rows.append((m,c)+twrp.get(m,('','',''))+(keys(c,'download_boot'),keys(c,'recovery_boot')))
open(O+'extras.tsv','w').write(''.join('\t'.join(r)+'\n' for r in rows))
C=collections.Counter
print(C(v[1] for v in M.values()),'LOS',C(M[m][1] for m in LOS),'TWRP',C(M[m][1] for m in twrp),'codes',len(code))

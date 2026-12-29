"""Régénère models.tsv et lineage.tsv.

Usage : python3 catalogue.py DONNEES, où DONNEES contient :
  ref2/latest.yml   XiaomiFirmwareUpdater/miui-updates-tracker, data/latest.yml
  ref/dev2.csv      https://storage.googleapis.com/play_public/supported_devices.csv
  ref/lw/           clone de LineageOS/lineage_wiki
"""
import os,sys
import yaml,csv,glob,re,json,collections
S=sys.argv[1].rstrip('/')+'/'; O=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../app/src/main/assets/')
L=yaml.load(open(S+'ref2/latest.yml'),Loader=yaml.CSafeLoader)
SUF=['_eea_global','_in_global','_ru_global','_id_global','_tr_global','_tw_global','_jp_global','_kr_global','_sg_global','_global']
def base(c):
    for s in SUF:
        if c.endswith(s): return c[:-len(s)]
    return c
T=collections.defaultdict(set)
REG=r' (China|Global|EEA|India|Russia|Indonesia|Turkey|Taiwan|Japan|Korea|Singapore)$'
for x in L: T[base(x['codename'])].add(re.sub(REG,'',x['name']))
M={}
for l in open(O+'models.tsv',encoding='utf8'):
    p=l.rstrip('\n').split('\t')
    if len(p)==2 or p[2]=='S': M[p[0]]=(p[1],'S','')
R=[x for x in csv.reader(open(S+'ref/dev2.csv','rb').read().decode('utf-16').splitlines()) if len(x)==4]
for b,n,c,m in R:
    if b=='Google' and re.match(r'Pixel( \d|$| XL$| Fold| Tablet)',n) and c and 'cheets' not in c: M[m]=(n,'G',c)
norm=lambda s:re.sub(r'[^a-z0-9]','',s.lower().replace('xiaomi ','').replace('redmi ','').replace('5g','').replace('4g',''))
amb=[]
def fix(n,c):
    subs=[t for t in T if t.startswith(c+'_')]
    if not subs: return c
    hit=[t for t in subs if any(norm(n)==norm(k) for a in T[t] for k in a.split(' / '))]
    own=[1 for a in T.get(c,()) for k in a.split(' / ') if norm(n)==norm(k)]
    r=hit[0] if hit and not own else c
    amb.append((n,c,r,sorted(T.get(c,()))[:2],{s:sorted(T[s])[:2] for s in subs}))
    return r
for b,n,c,m in R:
    if b.lower() in('xiaomi','redmi','poco') and m and n: M[m]=(n if re.match('(?i)redmi|poco|xiaomi|mi |black',n) else b+' '+n,'X',fix(n,c))
W=[yaml.safe_load(open(f)) for f in glob.glob(S+'ref/lw/_data/devices/*.yml')]
V={'Samsung':'S','Google':'G','Xiaomi':'X'}
ref=lambda y:[re.sub(r'/.*','',str(m)) for m in y.get('models') or []]
for y in W:
    if V.get(y['vendor'])=='X':
        for m in ref(y):
            if re.fullmatch(r'[A-Za-z0-9 ]+',m): M.setdefault(m,(y['name'],'X',y['codename']))
strict=lambda q:re.sub(r'[^a-z0-9+]','',q.lower().replace('xiaomi ',''))
for y in W:
    if V.get(y['vendor'])=='X' and y['codename'] in T:
        for m in ref(y):
            if m in M and M[m][2] not in T: M[m]=(M[m][0],'X',y['codename'])
names=collections.defaultdict(set); play=collections.defaultdict(set)
for t,ns in T.items():
    for a in ns:
        for k in a.split(' / '): names[strict(k)].add(t)
for m,(n,b,c) in M.items():
    if b=='X': play[strict(n)].add(c)
for m,(n,b,c) in list(M.items()):
    if b=='X' and c not in T:
        h=names.get(strict(n),())
        if len(h)==1 and len(play[strict(n)]-set(h))==1: M[m]=(n,b,next(iter(h))); print('renomme',m,n,c,'->',next(iter(h)))
for m,v in list(M.items()):
    if v[2]=='sunny': M[m]=(v[0],'X','mojito')
linked={v[2] for v in M.values() if v[1]=='X'}
for t,n in T.items():
    if t not in linked: M[t]=(sorted(n,key=len)[0],'X',t)
def rank(i):
    m,(n,b,c)=i
    return (not n.startswith('Galaxy') if b=='S' else False,{'S':0,'G':1,'X':2}[b],[int(z) if z.isdigit() else z for z in re.split(r'(\d+)',n.lower())],m)
I=sorted(M.items(),key=lambda i:(rank(i)[0],rank(i)[1],[(0,z,'') if isinstance(z,int) else (1,0,z) for z in rank(i)[2]],i[0]))
open(O+'models.tsv','w',encoding='utf8').write(''.join('\t'.join((m,)+v)+'\n' for m,v in I))
los={}
listed=collections.defaultdict(set)
for y in W: listed[y['codename']]|=set(ref(y))
for y in W:
    v=V.get(y['vendor'])
    if not v or v=='S':
        ms=[m for m in ref(y)] if v=='S' else []
    elif v=='G' or not listed[y['codename']]: ms=[m for m,(n,b,c) in M.items() if b==v and c==y['codename']]
    else: ms=ref(y)
    b=y.get('before_install'); b=b if isinstance(b,dict) else {}
    ver=str(b.get('version','')) if b.get('instructions')=='needs_specific_android_fw' else ''
    for m in ms:
        if m in M: los[m]=(y['codename'],ver,'0' if y.get('is_unlockable') is False else '1')
open(O+'lineage.tsv','w').write(''.join('\t'.join((m,)+v)+'\n' for m,v in sorted(los.items())))
print(collections.Counter(v[1] for v in M.values()),collections.Counter(M[m][1] for m in los))
print([a[:3] for a in amb if 'Sport' in a[0]])
X=[(m,v) for m,v in M.items() if v[1]=='X']; print('X avec ROM',sum(v[2] in T for m,v in X),'/',len(X)); print([x for x in X if x[1][2] not in T][:3])
print([(k,M.get(k)) for k in('2312DRA50G','M2101K7AG','2207117BPG','Pixel 9 Pro','Pixel','M2101K6G','SM-S918B')])

"""Vérifie que chaque texte de l'interface a sa traduction dans fr.tsv, avec autant de « %s »."""
import glob,os,re,sys
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../app/src/main/')
K=[]
for f in sorted(glob.glob(R+'java/app/socle/*.java')):
    for m in re.finditer(r'(?<!\w)(?:T\.)?t\(\s*"((?:[^"\\]|\\.)*)"',open(f,encoding='utf8').read()):
        if m[1] not in K and not m[1].startswith('JanFeb'): K.append(m[1])
F=dict(l.rstrip('\n').split('\t') for l in open(R+'assets/fr.tsv',encoding='utf8'))
bad=[k for k in K if k not in F]+[k for k in F if F[k].count('%s')!=k.count('%s')]
print(len(K),'textes,',len(bad),'problèmes',*bad,sep='\n  '); sys.exit(bool(bad))

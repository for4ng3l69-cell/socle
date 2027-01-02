"""Vérifie que chaque texte de l'interface a sa traduction, avec autant de « %s » : fr.tsv, plus fr-pc.tsv sur PC."""
import glob,os,re,sys
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../')
def texts(d):
    K=[]
    for f in sorted(glob.glob(R+d+'/java/app/socle/*.java')):
        for m in re.finditer(r'(?<!\w)(?:T\.)?t\(\s*"((?:[^"\\]|\\.)*)"',open(f,encoding='utf8').read()):
            k=m[1].replace('\\\\','\\')
            if k not in K and not k.startswith('JanFeb'): K.append(k)
    return K
def table(f): return dict(l.rstrip('\n').split('\t') for l in open(R+f,encoding='utf8'))
F=table('app/src/main/assets/fr.tsv'); P=table('pc/src/main/resources/fr-pc.tsv')
A=texts('app/src/main'); B=texts('pc/src/main')
bad=[k for k in A if k not in F]+[k for k in B if k not in F and k not in P]
bad+=[k for D in(F,P) for k in D if D[k].count('%s')!=k.count('%s')]+[k for k in P if k in F or k not in B]
print(len(A),'+',len(B),'textes,',len(bad),'problèmes',*bad,sep='\n  '); sys.exit(bool(bad))

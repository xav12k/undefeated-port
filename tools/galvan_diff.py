import subprocess, pathlib, sys, difflib
G=pathlib.Path('/home/claude/xav12k/galvan-port-3'); U=pathlib.Path('/home/claude/undefeated-port')
files=subprocess.check_output(['git','-C',str(G),'ls-tree','-r','--name-only','origin/main']).decode().split('\n')
skip=('third_party/','.github/ISSUE','docs/')
only=[];diff=[]
for f in files:
    if not f or f.startswith(skip): continue
    u=f.replace('com/galvan/','com/undefeated/')
    up=U/u
    g=subprocess.run(['git','-C',str(G),'show','origin/main:'+f],capture_output=True).stdout
    if not up.exists(): only.append((f,len(g))); continue
    a=g.decode('utf-8','replace').replace('galvan','undefeated').replace('GALVAN','UNDEFEATED').replace('Galvan','Undefeated').splitlines()
    b=up.read_bytes().decode('utf-8','replace').splitlines()
    if a==b: continue
    gone=[l for l in difflib.unified_diff(a,b,lineterm='',n=0) if l.startswith('-') and not l.startswith('---')]
    diff.append((f,len(gone)))
print('ONLY IN GALVAN:'); [print(' ',f,n) for f,n in only]
print('DIFFER (lines of GALVAN not in UNDEFEATED):'); [print(' ',f,n) for f,n in sorted(diff,key=lambda x:-x[1])]

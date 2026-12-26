import glob,math,collections,sys
R=collections.defaultdict(dict); seen=collections.defaultdict(lambda:[0]*12); said=collections.Counter(); odd=collections.Counter(); T=collections.defaultdict(list)
for g in glob.glob(sys.argv[1]):
    for l in open(g):
        c=l.strip().split(',')
        if c[0]=='#seen': seen[c[1]]=[a+int(b) for a,b in zip(seen[c[1]],c[2:])]
        elif c[0]=='#said': said[','.join(c[2:])]+=int(c[1])
        else:
            if c[3] in('win','loss'): R[c[0]].setdefault((g,c[1]),[]).append(c[3]=='win'); T[c[0]].append(int(c[4]))
            else: odd[c[0],c[3]]+=1
for p,m in R.items():
    v=[sum(x)/len(x) for x in m.values()]; w=[len(x) for x in m.values()]; n=len(v); mu=sum(a*b for a,b in zip(v,w))/sum(w); sd=math.sqrt(sum((a-mu)**2 for a in v)/(n-1)/n)
    print(f'{p:16} fights {sum(w):4} win {100*mu:5.1f}% ± {196*sd:4.1f}  turns {sum(T[p])/len(T[p]):.0f}')
print('unfinished',dict(odd))
for k,s in seen.items(): print(f'{k:8} choices {s[0]:6} missedKO {s[1]}/{s[7]} = {100*s[1]/max(1,s[7]):.0f}%  noEffect {s[2]} ({100*s[2]/s[0]:.1f}%) weakHit {100*s[3]/s[0]:.1f}% switches {s[4]} ({100*s[4]/s[0]:.1f}%) errors {s[5]} nonDamaging {100*s[6]/s[0]:.0f}% protect {s[9]} us/choice {s[8]//s[0]}')
for k,n in said.most_common(45): print(n,k)

import json,glob,statistics as st,sys
runs={}
cold={}
for f in sorted(glob.glob(sys.argv[1]+"/*.json")):  # copies named <step>-<file>.json; steps 02/06/10 are the baseline
    d=json.load(open(f)); side="base" if f.split("/")[-1][:2] in ("02","06","10") else "P7"
    (cold if "-cold-" in f.split("/")[-1] else runs).setdefault(side,[]).append(d)
def g(d,path):
    for k in path.split("/"): d=d[k]
    return d
rows=["coldFirstScalar/medianMs","coldFirstGraph/medianMs","scalarPerInputMedianSumMs","scalarBatch32/medianMs",
 "graph/801/medianSumMs","graph/801/pointsPerMs","graph/16384/medianSumMs","graph/16384/pointsPerMs",
 "pagePrepare8/noAnalysis/medianMs","pagePrepare8/coldAnalysis/medianMs","pagePrepare8/warmAnalysis/medianMs","pagePrepare8/analysesAvailable",
 "pluginAfterInit/totalPssKb","pluginAfterInit/javaHeapKb","pluginAfterWorkload/totalPssKb","pluginAfterWorkload/javaHeapKb","pluginAfterWorkload/nativeHeapKb",
 "host/pssAfterKb","host/gcCount","host/gcTimeMs"]
print("metric\tbase(runs)\tP7(runs)\tbase med\tP7 med\tdelta%")
for r in rows:
    a=[g(d,r) for d in runs["base"]]; b=[g(d,r) for d in runs["P7"]]
    ma,mb=st.median(a),st.median(b)
    print(f"{r}\t{[round(x,1) for x in a]}\t{[round(x,1) for x in b]}\t{ma:.1f}\t{mb:.1f}\t{(mb-ma)/ma*100 if ma else 0:+.1f}")
print("statuses", [d["graph"]["16384"]["statuses"] for d in runs["base"]+runs["P7"]])
for d in runs["P7"][:1]:
    print("analyze", {k:round(v["medianMs"],1) for k,v in d["analyzeGraph"].items() if isinstance(v,dict)})
# scalar per-input deltas
pa={k:st.median([d["scalarPerInput"][k]["medianMs"] for d in runs["base"]]) for k in runs["base"][0]["scalarPerInput"]}
pb={k:st.median([d["scalarPerInput"][k]["medianMs"] for d in runs["P7"]]) for k in pa}
for k in sorted(pa,key=lambda k:pb[k]-pa[k],reverse=True)[:8]: print("scalar",k,round(pa[k],1),round(pb[k],1))
sa=runs["base"][0]["scalarStatuses"]; sb=runs["P7"][0]["scalarStatuses"]
print("status changes",{k:(sa[k],sb[k]) for k in sa if sa[k]!=sb[k]})

for lane in ["scalarSamplesMs","graphSamplesMs"]:
    a=[x for d in cold.get("base",[]) for x in d[lane]]; b=[x for d in cold.get("P7",[]) for x in d[lane]]
    if a and b: print("cold",lane,"n",len(a),len(b),"median",round(st.median(a),1),round(st.median(b),1),
        "p25-p75",[round(x,1) for x in st.quantiles(a,n=4)[::2]],[round(x,1) for x in st.quantiles(b,n=4)[::2]])

import {writeFileSync} from "fs";import {ouvrir,adoucir,wav,demanderVoix} from "./optimus.mjs";
const K=process.env.GE.trim(),B="https://generativelanguage.googleapis.com/v1beta/",l=[];
for(const p of ["voices","voices?type=prompted","voices?page_size=50"]){const r=await fetch(B+p,{headers:{"x-goog-api-key":K}}),t=await r.text();let j={};try{j=JSON.parse(t)}catch{}const a=j.voices||j.data||[];l.push(p+" "+r.status+" clefs="+Object.keys(j)+" n="+a.length+" | "+a.filter(x=>/voice_/.test(JSON.stringify(x))).slice(0,12).map(x=>[x.id||x.name,x.display_name,x.type,x.create_time||x.created].join("/")).join(" ; ")+(r.ok?"":t.slice(0,200)))}
const S="Un ordinateur intelligent et omniscient qui parle calmement, sans émotion apparente, avec une précision parfaite. Ton égal, courtois et distant.";let n=0;
for(const [x,s] of [["Bonjour Philippe, il fait huit degrés.",S],["Je suis désolé, Dave. <short pause> J'ai bien peur de ne pas pouvoir faire ça.",S],["Souhaitez-vous que j'allume le radiateur ?",S],["Bonjour Philippe, il fait huit degrés.",""]]){
 const o=ouvrir(await demanderVoix(x,{GEMINI:K},"voice_2pqxvgtfhppg",s,25000)),q=adoucir(o);const pr=(a,m)=>{for(let i=0;i<a.length;i++)if(Math.abs(a[i])>m)return(i/16).toFixed(0)+"ms"};
 l.push("DEBUT "+(++n)+" brut>200 "+pr(o,200)+" >1500 "+pr(o,1500)+" | adouci>200 "+pr(q,200)+" >1500 "+pr(q,1500)+" | "+x.slice(0,30));writeFileSync("/tmp/fini_t"+n+".mp3",wav(q));writeFileSync("/tmp/fini_brut"+n+".mp3",wav(o))}
writeFileSync("/tmp/s.json",JSON.stringify(l));

import {writeFileSync} from "fs";
const K=process.env.GE.trim(),B="https://generativelanguage.googleapis.com/v1beta/",l=[],A="voice_2pqxvgtfhppg";
const V={voice_p0q7btw7sbzm:"HAL 9001 essai B",voice_sjaqqoi79o4a:"HAL 9001 essai C",voice_2dw49n6oppyv:"HAL 9001 essai D",voice_fcfugj7u9d53:"HAL 9001 essai E"};
const q=async(m,p)=>{const r=await fetch(B+p,{method:m,headers:{"x-goog-api-key":K}}),t=await r.text();let j={};try{j=JSON.parse(t)}catch{};return{s:r.status,j,t:t.slice(0,250)}};
const nom=x=>x.display_name||x.displayName||x.voice?.display_name||"";
const a0=await q("GET","voices/"+A);l.push("A avant "+a0.s+" "+nom(a0.j));
for(const[id,n]of Object.entries(V)){const g=await q("GET","voices/"+id);if(g.s!==200||nom(g.j)!==n){l.push(n+" laissee : "+g.s+" « "+nom(g.j)+" » "+(g.s===200?Object.keys(g.j).join():g.t));continue}
 const d=await q("DELETE","voices/"+id),v=await q("GET","voices/"+id);l.push(n+" effacement "+d.s+" "+(d.s<300?"":d.t)+" | relecture "+v.s)}
const a1=await q("GET","voices/"+A);l.push("A apres "+a1.s+" "+nom(a1.j));
writeFileSync("/tmp/s.json",JSON.stringify(l));

// Aucun ordre ne peut partir : toute adresse de commande est bloquee avant l'envoi
import fs from "fs";
const vrai=globalThis.fetch,bloques=[];
globalThis.fetch=async(u,o)=>{u=String(u);if(/properties\/issue|\/device\//.test(u)||(o?.method==="POST"&&!u.startsWith("https://api.anthropic.com/")&&!u.startsWith("https://generativelanguage.googleapis.com/"))){bloques.push(u.replace(/devices\/[^/]+/,"devices/…")+" "+(o?.body||""));return Response.json({success:true,status:"success"})}return vrai(u,o)};
const w=(await import("./optimus.mjs")).default,l=[],log=console.log;console.log=()=>{};
const TU=process.env.TU.trim(),B="https://openapi.tuyaeu.com/v1.0/end-user/devices/",d=(await(await vrai(B+"all",{headers:{Authorization:"Bearer "+TU}})).json()).result.devices;
const rad=d.filter(x=>x.category==="wk").map(x=>({source:"TUYA",id:x.device_id,nom:x.name,dire:x.name.toLowerCase(),enregistree:true,ordres:["ALLUMER","ETEINDRE","MODE","TEMPERATURE"],codes:{ALLUMER:"switch",MODE:"mode",TEMPERATURE:"temp_set"},modes:["hot","eco","cold","comfortable1","comfortable2","auto"],bornes:{TEMPERATURE:[5,35,0]}}));
const t2=(await(await vrai("https://pa-api.telldus.com/oauth2/devices/list?supportedMethods=951",{headers:{Authorization:"Bearer "+process.env.TE.trim()}})).json()).device.map(x=>({source:"TELLDUS",id:x.id,nom:x.name,dire:x.name.toLowerCase().replace(/^(.*) on$/,"allume $1").replace(/^(.*) off$/,"éteins $1"),enregistree:true,ordres:["ALLUMER","ETEINDRE"]}));
const kv={fiches:JSON.stringify([])};
const env={CODE:"essai-essai-essai-1",TUYA:TU,TELLDUS:process.env.TE,CLAUDE:process.env.CL,SURNOMS:"Continental = Cannes",TABLEAU:{get:async k=>JSON.parse(kv[k]),put:async(k,v)=>{kv[k]=v}}};
const post=async(b,ch="")=>(await w.fetch(new Request("https://x/"+env.CODE+ch,{method:"POST",body:JSON.stringify(b)}),env,{waitUntil(){}})).json();
l.push(JSON.stringify(await post({fiches:[...rad,...t2]},"/tableau")));
Object.assign(env,{VOIX:"HAL",GEMINI:process.env.GE,PRENOM:"Philippe",METEO:"Annecy, Cannes"});const {ouvrir}=await import("./optimus.mjs"),{writeFileSync,readFileSync}=fs;const {execFileSync}=await import("node:child_process");
env.TABLEAU={get:async(k,t)=>{const x=kv[k];return x==null?null:t==="json"?JSON.parse(x):x},put:async(k,x)=>{kv[k]=x}};
let s={},n=0,brut=0,fond=[];const notes=[];console.log=(...x)=>notes.push(x.join(" "));
const post2=async r=>{const j=await(await w.fetch(new Request("https://x/"+env.CODE,{method:"POST",body:JSON.stringify({context:{System:{device:{supportedInterfaces:{"Alexa.Presentation.APL":{}}}}},session:{attributes:s},request:r})}),env,{waitUntil:p=>fond.push(p)})).json();s=j.sessionAttributes||{};return j.response};
await post2({type:"LaunchRequest"});await new Promise(f=>setTimeout(f,6000));
const dit=async(nom,v)=>{const t=Date.now(),r=await post2({type:"IntentRequest",intent:{name:nom,slots:v?{phrase:{value:v},libre:{value:v}}:{}}}),ms=Date.now()-t;n++;
 if(!r.directives){if(r.outputSpeech?.ssml?.includes("<audio")){l.push("LIGNE "+n+" "+(v||nom)+" => "+r.outputSpeech.ssml+" suite="+JSON.stringify(s.suite||"")+" | "+ms+" ms | "+s.voix);return}l.push("LIGNE "+n+" "+v+" => SECOURS "+JSON.stringify(r.outputSpeech)+" | "+ms+" ms | "+notes.slice(-3).join(" // "));await Promise.allSettled(fond);return}
 const it=r.directives[0].document.mainTemplate.item.items,p=[],dits=[];let cpu=0;
 for(const x of it){if(x.type==="Silence")p.push(Buffer.alloc(Math.round(x.duration*16)*2));else if(/mp3$/.test(x.source))dits.push("["+x.source.split("/").pop()+"]");else{const c=process.cpuUsage(),q=await w.fetch(new Request(x.source),env),b=Buffer.from(await q.arrayBuffer()),z=process.cpuUsage(c);cpu=Math.max(cpu,(z.user+z.system)/1000);p.push(b.subarray(44));dits.push(Buffer.from(x.source.split("/").pop().replace(".wav",""),"base64url").toString());
  if(!brut++){const k=x.source.split("/")[4],o=kv["son:"+k];l.push("FORME "+new TextDecoder().decode(o).replace(/[A-Za-z0-9+\/=_-]{200,}/g,"…").slice(0,600));l.push("BRUT "+Buffer.from(ouvrir(o).buffer).toString("base64"));l.push("NOTRE "+b.toString("base64"))}}}
 l.push("LIGNE "+n+" "+(v||nom)+" => "+dits.join(" | ")+" | "+ms+" ms | cpu max "+cpu.toFixed(1)+" ms | "+notes.slice(-2)[0].split("|").pop());
 if(p.length>1){writeFileSync("/tmp/h.pcm",Buffer.concat(p));execFileSync("ffmpeg",["-y","-v","error","-f","s16le","-ar","16000","-ac","1","-i","/tmp/h.pcm","-ar","24000","-b:a","48k","/tmp/fini_h"+n+".mp3"]);l.push("SON h"+n+" "+readFileSync("/tmp/fini_h"+n+".mp3").toString("base64"))}};
for(const [a,b] of [["FixeMeteo"],["DemandeIntent","la météo à Paris demain"],["DemandeIntent","la météo à Lyon ce week-end"],["Conversation","il va pleuvoir à Nice demain"],["Conversation","qui a gagné le dernier match de l'équipe de france de foot"],["Conversation","et qui a marqué"],["Conversation","es tu dangereux"],["QuestionQui","est le premier ministre"],["DemandeIntent","la température dehors"],["Conversation","hal éteins le radiateur de la lingerie"],["AMAZON.NoIntent"],["DemandeIntent","la température de la maison"],["Conge"]])await dit(a,b);
{const x=JSON.parse(kv.mesures||"{}");l.push("CAPT "+(x.capteurs||[]).length+" pannes "+JSON.stringify(x.pannes)+" "+(x.capteurs||[]).join(" ; "))}
l.push("bloques "+JSON.stringify(bloques));console.log=log;fs.writeFileSync("/tmp/s.json",JSON.stringify(l));

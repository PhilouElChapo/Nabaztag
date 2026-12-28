// Aucun ordre ne peut partir : toute adresse de commande est bloquee avant l'envoi
import fs from "fs";
const vrai=globalThis.fetch,bloques=[];
globalThis.fetch=async(u,o)=>{u=String(u);if(/properties\/issue|\/device\//.test(u)||(o?.method==="POST"&&!u.startsWith("https://api.anthropic.com/"))){bloques.push(u.replace(/devices\/[^/]+/,"devices/…")+" "+(o?.body||""));return Response.json({success:true,status:"success"})}return vrai(u,o)};
const w=(await import("./optimus.mjs")).default,l=[],log=console.log;console.log=()=>{};
const TU=process.env.TU.trim(),B="https://openapi.tuyaeu.com/v1.0/end-user/devices/",d=(await(await vrai(B+"all",{headers:{Authorization:"Bearer "+TU}})).json()).result.devices;
const rad=d.filter(x=>x.category==="wk").map(x=>({source:"TUYA",id:x.device_id,nom:x.name,dire:x.name.toLowerCase(),enregistree:true,ordres:["ALLUMER","ETEINDRE","MODE","TEMPERATURE"],codes:{ALLUMER:"switch",MODE:"mode",TEMPERATURE:"temp_set"},modes:["hot","eco","cold","comfortable1","comfortable2","auto"],bornes:{TEMPERATURE:[5,35,0]}}));
const t2=(await(await vrai("https://pa-api.telldus.com/oauth2/devices/list?supportedMethods=951",{headers:{Authorization:"Bearer "+process.env.TE.trim()}})).json()).device.filter(x=>!/^Z/.test(x.name)).map(x=>({source:"TELLDUS",id:x.id,nom:x.name,dire:x.name.toLowerCase().replace(/^(.*) on$/,"allume $1").replace(/^(.*) off$/,"éteins $1"),enregistree:true,ordres:["ALLUMER","ETEINDRE"]}));
const kv={fiches:JSON.stringify([])};
const env={CODE:"essai-essai-essai-1",TUYA:TU,TELLDUS:process.env.TE,CLAUDE:process.env.CL,SURNOMS:"Continental = Cannes",TABLEAU:{get:async k=>JSON.parse(kv[k]),put:async(k,v)=>{kv[k]=v}}};
const post=async(b,ch="")=>(await w.fetch(new Request("https://x/"+env.CODE+ch,{method:"POST",body:JSON.stringify(b)}),env,{waitUntil(){}})).json();
l.push(JSON.stringify(await post({fiches:[...rad,...t2]},"/tableau")));
let s={};const dit=async(n,v)=>{const t=Date.now(),r=await post({session:{attributes:s},request:{type:"IntentRequest",intent:{name:n,slots:v?{phrase:{value:v}}:{}}}});s=r.sessionAttributes||{};l.push(n+" "+(v||"")+" => "+r.response.outputSpeech.text+" | "+(Date.now()-t)+" ms")};
await dit("OrdreAllume","le radiateur du salon en hors gel");await dit("AMAZON.NoIntent");
for(const [n,v] of [["OrdreMets","le radiateur de la lingerie en éco"],["OrdreMets","tous les radiateurs en éco"],["OrdreEteins","le chauffage de la cuisine"],["OrdreMets","le radiateur de la chambre en confort"],["DemandeIntent","rose"],["OrdreAllume","la lumière du séjour"],["OrdreOuvre","les volets"],["OrdreMets","le radiateur du bureau à 20 degrés"],["DemandeIntent","la température du salon"],["DemandeIntent","passer le radiateur du bureau en confort moins 1"]]){await dit(n,v);if(v!=="le radiateur de la chambre en confort"&&s.attente)await dit("AMAZON.NoIntent")}
l.push("bloques "+JSON.stringify(bloques));console.log=log;fs.writeFileSync("/tmp/s.json",JSON.stringify(l));

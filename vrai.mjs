import w from "./optimus.mjs";
import fs from "fs";
const env={CODE:"essai-essai-essai-1",TUYA:process.env.TU,TELLDUS:process.env.TE,CLAUDE:process.env.CL,SURNOMS:"Continental = Cannes"};
const l=[];
const B="https://openapi.tuyaeu.com/v1.0/end-user/devices/",H={headers:{Authorization:"Bearer "+env.TUYA.trim()}},T={headers:{Authorization:"Bearer "+env.TELLDUS.trim()}};
let ids=[];
const z=n=>new Promise(f=>setTimeout(f,n));
{const j=await(await fetch(B+"all",H)).json();ids=j.result.devices.map(x=>x.device_id);l.push("total "+j.result.total+" recus "+ids.length);} await z(3000);
{const e={};let ok=0;for(const x of ids){const r=await fetch(B+x+"/model",H);let j={};try{j=await r.json()}catch{};if(r.ok&&j.success!==false)ok++;else{const k=r.status+" "+j.code+" "+j.msg;e[k]=(e[k]||0)+1}}l.push("modeles un par un ok "+ok+"/"+ids.length+" "+JSON.stringify(e));}
{const e={};let ok=0;await Promise.all(ids.map(async x=>{const r=await fetch(B+x+"/model",H);let j={};try{j=await r.json()}catch{};if(r.ok&&j.success!==false)ok++;else{const k=r.status+" "+j.code+" "+j.msg;e[k]=(e[k]||0)+1}}));l.push("modeles ensemble ok "+ok+"/"+ids.length+" "+JSON.stringify(e));}
await z(3000);
const log=console.log;console.log=x=>l.push(x);
let s={};
for(const v of ["la température de la lingerie","la température de saint vallier extérieur","et l'humidité","la température de toutes les pièces à saint vallier","la température du frigo à cannes","allume le radiateur du salon"]){
 const r=await w.fetch(new Request("https://x/"+env.CODE,{method:"POST",body:JSON.stringify({session:{attributes:s},request:{type:"IntentRequest",intent:{name:"DemandeIntent",slots:{phrase:{value:v}}}}})}),env);
 s=(await r.json()).sessionAttributes||{};
}
fs.writeFileSync("/tmp/s.json",JSON.stringify(l));

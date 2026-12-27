import w from "./optimus.mjs";
import fs from "fs";
const env={CODE:"essai-essai-essai-1",TUYA:process.env.TU,TELLDUS:process.env.TE,CLAUDE:process.env.CL,SURNOMS:"Continental = Cannes"};
const l=[];
const B="https://openapi.tuyaeu.com/v1.0/end-user/devices/",H={headers:{Authorization:"Bearer "+env.TUYA.trim()}},T={headers:{Authorization:"Bearer "+env.TELLDUS.trim()}};
let ids=[];
const log=console.log;console.log=x=>l.push(x);
let s={};
for(const v of ["la température de la lingerie","la température de saint vallier extérieur","et l'humidité","la température du salon","et l'humidité","la température extérieure à cannes","et à saint vallier"]){
 const r=await w.fetch(new Request("https://x/"+env.CODE,{method:"POST",body:JSON.stringify({session:{attributes:s},request:{type:"IntentRequest",intent:{name:"DemandeIntent",slots:{phrase:{value:v}}}}})}),env);
 s=(await r.json()).sessionAttributes||{};
}
fs.writeFileSync("/tmp/s.json",JSON.stringify(l));

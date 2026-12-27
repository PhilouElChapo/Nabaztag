import w from "./optimus.mjs";
import fs from "fs";
const env={CODE:"essai-essai-essai-1",TUYA:process.env.TU,TELLDUS:process.env.TE,CLAUDE:process.env.CL,SURNOMS:"Continental = Cannes"};
const l=[],log=console.log;console.log=x=>l.push(x);
let s={};
for(const v of ["la température de la lingerie","la température de saint vallier extérieur","et l'humidité","la température de toutes les pièces à saint vallier","la température du frigo à cannes","allume le radiateur du salon"]){
 const r=await w.fetch(new Request("https://x/"+env.CODE,{method:"POST",body:JSON.stringify({session:{attributes:s},request:{type:"IntentRequest",intent:{name:"DemandeIntent",slots:{phrase:{value:v}}}}})}),env);
 s=(await r.json()).sessionAttributes||{};
}
fs.writeFileSync("/tmp/s.json",JSON.stringify(l));

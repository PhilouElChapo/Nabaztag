import fs from "fs";import w,{comprendre,chercherVideos} from "./optimus.mjs";const L=[];
const env={CLAUDE:process.env.CL,VOIX:"HAL",METEO:"Annecy, Cannes",PROFIL:"né un 3 février, signe Verseau ; Cannes ; Annecy",LONG:true};const log=console.log;console.log=(...x)=>L.push("   "+x.join(" ").slice(0,500));
const Q=[["c'est quoi le numéro de téléphone de la mairie"],["l'adresse de la préfecture"]];
for(const [q,a=[]] of Q){const temps={},t=Date.now();try{const x=await comprendre(q,a,env,Date.now(),false,true,temps,null);L.push(q+" | "+(Date.now()-t)+" ms | web "+(temps.web||0)+(temps.reprise?" | REPRISE":"")+" | "+(x.rate?"RATE ":"")+x.dire+(x.propose?" || propose: "+x.propose:""))}catch(e){L.push(q+" KO "+e.message)}}
// la premiere reponse est rendue vide expres : la reprise doit marcher pour de vrai
const vrai=globalThis.fetch;let k=0;globalThis.fetch=async(u,o)=>{if(String(u).includes("anthropic")&&JSON.parse(o.body).max_tokens===1500){k++;return Response.json({content:[{type:"text",text:""}]})}const r=await vrai(u,o);if(!r.ok)L.push("   ERREUR "+r.status+" "+(await r.clone().text()).slice(0,300));return r};
for(const q of ["quelle pharmacie est de garde ce soir","l'horoscope du jour","qui a gagné le dernier grand prix de formule 1"])for(const fil of [null,Object.assign(()=>{},{})]){const temps={},t=Date.now(),x=await comprendre(q,[],env,Date.now(),false,true,temps,fil);L.push("REPRISE "+(fil?"au fil ":"")+q+" | "+(Date.now()-t)+" ms | "+(x.rate?"RATE ":"")+x.dire)}
fs.writeFileSync("/tmp/s.json",JSON.stringify(L));

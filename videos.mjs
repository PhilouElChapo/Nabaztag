import fs from "fs";import w,{comprendre,chercherVideos} from "./optimus.mjs";const L=[];
const env={CLAUDE:process.env.CL,VOIX:"HAL",METEO:"Annecy, Cannes",PROFIL:"né un 3 février, signe Verseau ; Cannes ; Annecy",LONG:true};const log=console.log;console.log=(...x)=>L.push("   "+x.join(" ").slice(0,500));
const Q=[["quelle pharmacie est de garde ce soir"],["c'est quoi le numéro de téléphone de la mairie"],["l' horoscope du jour"],["quel film passe ce soir à la télé"],["quelle est la météo à Annecy"],["il y a quoi comme concert ce mois-ci"],["qui a inventé le Nabaztag"],["quel est le cours de l'or"]];
for(const [q,a=[]] of Q){const temps={},t=Date.now();try{const x=await comprendre(q,a,env,Date.now(),false,true,temps,null);L.push(q+" | "+(Date.now()-t)+" ms | web "+(temps.web||0)+(temps.reprise?" | REPRISE":"")+" | "+(x.rate?"RATE ":"")+x.dire+(x.propose?" || propose: "+x.propose:""))}catch(e){L.push(q+" KO "+e.message)}}
fs.writeFileSync("/tmp/s.json",JSON.stringify(L));

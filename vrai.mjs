import fs from "fs";
const l=[],z=n=>new Promise(f=>setTimeout(f,n));
const T={headers:{Authorization:"Bearer "+process.env.TE.trim()}},G=async u=>{try{const r=await fetch("https://pa-api.telldus.com/oauth2/"+u,T);return await r.json()}catch(e){return{error:e.message}}};
const h=t=>new Date(t*1000).toLocaleString("fr-FR",{timeZone:"Europe/Paris"});
const de=Math.floor(new Date("2026-12-27T21:00:00Z")/1000),a=Math.floor(Date.now()/1000);
const d=(await G("devices/list?supportedMethods=951")).device||[];
for(const x of d){const j=await G("device/history?id="+x.id+"&from="+de+"&to="+a);
 l.push(x.name+" | methodes "+x.methods+" | etat "+x.state+" | "+(j.error?"ERREUR "+j.error:(j.history||[]).map(e=>h(e.ts)+" etat="+e.state+" origine="+e.origin+" ok="+e.successStatus).join(" ; ")||"rien"));await z(300);}
const B="https://openapi.tuyaeu.com/v1.0/end-user/devices/",H={headers:{Authorization:"Bearer "+process.env.TU.trim()}};
const L=async u=>{for(let i=0;i<5;i++){const j=await(await fetch(u,H)).json();if(j.success!==false)return j;await z(1500)}return{}};
for(const x of ((await L(B+"all")).result||{}).devices||[]){const r=(await L(B+x.device_id+"/detail")).result||{},p={...(r.properties||{})};for(const k in p)if(String(p[k]).length>25)delete p[k];l.push("TUYA "+x.name+" | "+r.online+" | "+JSON.stringify(p));await z(400);}
fs.writeFileSync("/tmp/s.json",JSON.stringify(l));

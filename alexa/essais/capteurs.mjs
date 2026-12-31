import w from "../optimus-cloudflare.js";
const D={}, vrai=globalThis.fetch; let mode="ok", appels=[];
globalThis.fetch=async(u,o)=>{u=String(u);appels.push((o?.method||"GET")+" "+u);
 const J=x=>Response.json(x);
 if(u.includes("tuyaeu")){ if(mode==="tuyaKO")return new Response("",{status:500});
  globalThis.k=(globalThis.k||0)+1; if(k%2)return J({success:false,msg:"your requests are too frequent"});
  if(u.endsWith("/all")){globalThis.n=(globalThis.n||0)+1;const l=[{device_id:"a",name:"Capteur Salon",category:"wsdcg"},{device_id:"b",name:"Radiateur",category:"wk"},{device_id:"c",name:"Oublie",category:"wsdcg"}];return J({success:true,result:{total:3,devices:n===1?l.slice(0,2):l}});}
   if(u.endsWith("/detail"))return J({success:true,result:{online:true,properties:{temp_current:-15,humidity_value:67}}});
  return J({success:true,result:{model:JSON.stringify({services:[{properties:[{code:"temp_current",typeSpec:{scale:1}},{code:"humidity_value",typeSpec:{scale:0}}]}]})}});}
 if(u.includes("telldus"))return J({sensor:[{name:"Chambre",lastUpdated:Date.now()/1000-36000,data:[{name:"temp",value:"23.8"}]}]});
 if(u.includes("anthropic")){ if(mode==="iaKO")return new Response("",{status:401}); globalThis.vu=JSON.parse(o.body).messages[0].content; return J({content:[{type:"text",text:"Il fait moins 1,5 degré."}]});}};
const env={CODE:"abcdefghijklmnop1234",TUYA:"sk-EUx",TELLDUS:"t",CLAUDE:"c"};
const p=async(b,ch="/abcdefghijklmnop1234",e=env)=>{const r=await w.fetch(new Request("https://x"+ch,{method:"POST",body:JSON.stringify(b)}),e);return r.status+" "+await r.text()};
const q=(v,s)=>({session:{attributes:s||{}},request:{type:"IntentRequest",intent:{name:"DemandeIntent",slots:{phrase:{value:v}}}}});
const ok=(n,c)=>{console.log(c?"ok  ":"RATE",n);if(!c)process.exitCode=1};
ok("sans code",(await p(q("x"),"/")).startsWith("403"));
ok("code non regle",(await p(q("x"),"/undefined",{})).startsWith("403"));
ok("rien lu sans code",appels.length===0);
ok("ouverture",(await p({request:{type:"LaunchRequest"}})).includes("Oui ?"));
mode="tuyaKO"; await p(q("température")); ok("panne Tuya dite a Claude",vu.includes("Illisibles pour l'instant : les capteurs Tuya"));
mode="ok"; let r=await p(q("la température du salon",{avant:[["a","b"]]})); console.log(vu.split("\n").slice(0,6).join("\n"));
ok("echelle et negatif",vu.includes("Capteur Salon : température -1,5 degrés, humidité 67 %")); ok("capteur vu une fois sur trois",vu.includes("Oublie : ")); ok("ancien",vu.includes("il y a 10 heures")); ok("memoire",vu.includes("« a »")&&JSON.parse(r.slice(4)).sessionAttributes.avant.length===2);
ok("reste ouvert",r.includes('"shouldEndSession":false')); ok("radiateur ignore",!vu.includes("Radiateur"));
mode="iaKO"; ok("clef Claude refusee",(await p(q("x"))).includes("clef Claude"));
ok("aucun ordre possible",appels.every(x=>x.startsWith("GET")||x.includes("anthropic")));

const ac=await p({request:{type:"LaunchRequest"}},undefined,{...env,ACCUEIL:"Oui, Optimus."}); ok("accueil au choix et relance",ac.includes("Oui, Optimus.")&&ac.includes("reprompt"));

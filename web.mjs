import {writeFileSync} from "fs";const l=[],K=process.env.CL.trim();
const P=q=>`Tu es l'ordinateur d'une maison : français soutenu, courtoisie froide, vouvoiement. Nous sommes le jeudi 31 décembre 2026 à 10:10. On te dit : « ${q} ». Cherche sur le web seulement si la réponse dépend de l'actualité ; une seule recherche, sans rien écrire avant. Termine par ce JSON seul : {"dire":"ta réponse, en deux phrases courtes, sans source ni symbole","actions":[]}`;
for(const [q,tv] of [["qui a gagné le dernier match de l'équipe de France de football","web_search_20250305"],["qui a gagné le dernier match de l'OGC Nice","web_search_20250305"],["pourquoi le ciel est bleu","web_search_20250305"],["quelles sont les nouvelles du jour","web_search_20250305"],["es-tu dangereux","web_search_20250305"]]){
 const t=Date.now(),r=await fetch("https://api.anthropic.com/v1/messages",{method:"POST",headers:{"x-api-key":K,"anthropic-version":"2023-06-01","content-type":"application/json"},body:JSON.stringify({model:"claude-haiku-5-5",max_tokens:1500,stream:true,thinking:{type:"disabled"},tools:[{type:tv,name:"web_search",max_uses:1,user_location:{type:"approximate",country:"FR",timezone:"Europe/Paris"}}],messages:[{role:"user",content:P(q)}]})});
 if(!r.ok){l.push(q+" "+r.status+" "+(await r.text()).slice(0,300));continue}
 let b="",e2=[],tx="",u="",c=0;const d=new TextDecoder();
 for await(const z of r.body){b+=d.decode(z,{stream:true});const L=b.split("\n");b=L.pop();for(const y of L){if(!y.startsWith("data:"))continue;const e=JSON.parse(y.slice(5));if(e.type==="content_block_start")e2.push(e.content_block.type+"@"+(Date.now()-t)+(e.content_block.content?.error_code||""));if(e.delta?.type==="text_delta")tx+=e.delta.text;if(e.type==="message_delta")u=JSON.stringify(e.usage)}}
 l.push(q+" | "+e2.slice(0,8).join(",")+(e2.length>8?"…"+e2.length:"")+" | fin "+(Date.now()-t)+" ms | "+tx.replace(/\s+/g," ").slice(0,500)+" | "+u.slice(0,220));
}
writeFileSync("/tmp/s.json",JSON.stringify(l));

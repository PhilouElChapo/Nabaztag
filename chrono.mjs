import {writeFileSync} from "fs";
const l=[],K=process.env.CL.trim();
const P=`Tu es l'ordinateur d'une maison. Mesures : bureau de Saint Vallier 9,3 degrés, humidité 69 % ; lingerie 8,9 degrés, humidité 76 % ; salon 8,7 degrés, humidité 67 % ; extérieur 8,7 degrés ; Cannes : chambre 23,8 degrés, extérieur 14,4 degrés, réfrigérateur 8,8 degrés.\nOn te dit : « toutes les températures ». Réponds uniquement par ce JSON : {"dire":"ta réponse","actions":[]}. Une phrase de douze mots au plus pour deux pièces, sans introduction.`;
for(const [n,x] of [["defaut",{}],["defaut",{}],["sans reflexion",{thinking:{type:"disabled"}}],["sans reflexion",{thinking:{type:"disabled"}}],["effort bas",{output_config:{effort:"low"}}],["sans reflexion",{thinking:{type:"disabled"}}]]){
 const t=Date.now(),r=await fetch("https://api.anthropic.com/v1/messages",{method:"POST",headers:{"x-api-key":K,"anthropic-version":"2023-06-01","content-type":"application/json"},body:JSON.stringify({model:"claude-haiku-5-5",max_tokens:1500,stream:true,messages:[{role:"user",content:P}],...x})});
 if(!r.ok){l.push(n+" "+r.status+" "+(await r.text()).slice(0,250));continue}
 let b="",types=[],pt=0,pm=0,tx="",u="";const d=new TextDecoder();
 for await(const c of r.body){b+=d.decode(c,{stream:true});const L=b.split("\n");b=L.pop();for(const y of L){if(!y.startsWith("data:"))continue;const e=JSON.parse(y.slice(5));if(e.type==="content_block_start"){types.push(e.content_block.type+"@"+(Date.now()-t))}if(e.delta?.type==="text_delta"){tx+=e.delta.text;pt||=Date.now()-t;if(!pm&&/[.?!]\s/.test(tx))pm=Date.now()-t}if(e.type==="message_delta")u=JSON.stringify(e.usage)}}
 l.push(n+" | blocs "+types.join(",")+" | 1er texte "+pt+" | 1re phrase "+pm+" | fin "+(Date.now()-t)+" ms | "+u.slice(0,200)+" | "+tx.replace(/\s+/g," ").slice(0,260));
}
writeFileSync("/tmp/s.json",JSON.stringify(l));

import json,re,os,time,urllib.request,urllib.error,concurrent.futures as cf
def http(u,h,b=None):
    try:
        with urllib.request.urlopen(urllib.request.Request(u,None if b is None else json.dumps(b).encode(),{**h,"Content-Type":"application/json"}),timeout=60) as r: return json.load(r)
    except urllib.error.HTTPError as e: return {"http":e.code}
    except Exception as e: return {"http":type(e).__name__}
E=lambda n:os.environ[n].strip()
def prop(n):
    n=re.sub(r'\s+',' ',re.sub(r'[._]+',' ',n)).strip().lower()
    if re.match(r'(z+|x+) ',n) or re.search('alarme|d[ée]tecteur|virtual|condition|domotique',n): return ''
    return 'allume '+n[:-3] if n.endswith(' on') else 'éteins '+n[:-4] if n.endswith(' off') else n
T={"Authorization":"Bearer "+E("J")};K={"Authorization":"Bearer "+E("A")};TB="https://pa-api.telldus.com/oauth2/";B="https://openapi.tuyaeu.com/v1.0/end-user/"
F=[]
for x in http(TB+"devices/list?supportedMethods=915",T).get("device",[]):
    d=prop(x['name'])
    if d: F.append((d,'on' if re.match('allume|éteins',d) else 'on=ouvrir|off=fermer' if 'volet' in d else 'on|off'))
M='mode parmi hot=confort,eco=éco,cold=hors gel,comfortable1=confort -1,comfortable2=confort -2,auto=programme'
cap=[]
for x in http(TB+"sensors/list?includeValues=1&includeScale=1",T).get("sensor",[]): cap.append(f"« température {x['name'].lower()} » température {x['data'][0]['value'].replace('.',',')} °C")
for x in (http(B+"devices/all",K).get("result") or {}).get("devices",[]):
    d=prop(x['name'])
    if d and x['category'] in('wk','cz','kg'): F.append((d,'on|off|'+M if x['category']=='wk' else 'on|off'))
    if x['category']=='wsdcg':
        p=http(B+"devices/"+x['device_id']+"/detail",K)['result']['properties']; cap.append(f"« température {d} » température {str(p['temp_current']/10).replace('.',',')} °C, humidité {p['humidity_value']} %")
app='\n'.join(f'{i+1} = « {d} » [{o}]' for i,(d,o) in enumerate(F))
P='''Tu es un lapin connecté Nabaztag, chaleureux et un peu espiègle. Quelqu'un te parle.
Nous sommes le jeudi 24 décembre 2026, 16:40.
Il t'a dit : « %s »
Réponds en français, en trois phrases au plus, chacune de 25 mots au plus, sans emoji, sans liste, sans guillemets. Si tu ne sais pas, dis-le simplement.
Tu peux aussi agir, uniquement avec ces actions :
{"type":"volume","valeur":0 à 100}, {"type":"dodo"}, {"type":"reveil"}, {"type":"radio_stop"}, {"type":"eteindre_lumieres"},{"type":"lumieres","cible":"#rrggbb"} pour les lumières du lapin lui-même,{"type":"veilleuse","cible":"red|yellow|green|cyan|blue|violet|white|off"}, {"type":"respiration","cible":"red|yellow|green|cyan|blue|violet|white"} pour sa lumière au repos,{"type":"info","cible":"weather|joke|story|news|horoscope|time|compliment|nameday"} (météo, blague, histoire, actualités, horoscope, heure, compliment, fête du jour),{"type":"danse","cible":"Arc-en-ciel|Bienvenue|Vague"}, {"type":"radio","cible":"code"}. Codes des radios : FIP=FIP, rtl2=RTL2
Appareils de la maison : {"type":"appareil","cible":"numéro","ordre":"on|off|dim|up|down|stop|mode|temp","valeur":nombre pour dim (0 à 100) et temp,"mode":"code pour mode"}.
Entre « », ce que la personne dit pour chacun ; elle peut le dire autrement (« lumière salon », « la lampe du salon »).
'''+app+'''
Quand le nom dit correspond exactement à un appareil, prends celui-là seul, même si d'autres noms commencent pareil. Pour « tous les… », fais une action par appareil concerné. Choisir un mode allume aussi l'appareil : n'ajoute pas « on ». Si le nom contient déjà un verbe, comme « allume séjour », utilise « on » pour obtenir ce qu'il dit.
Capteurs, lus à l'instant : '''+'; '.join(cap)+'''
Si plusieurs appareils peuvent convenir, n'agis pas et demande lequel. N'agis que si on te le demande clairement. Réponds uniquement par ce JSON : {"dire":"ce que le lapin dit","actions":[…]}. Si une action échoue, l'appli le dira elle-même : écris « dire » comme si elle réussissait, en une phrase courte.'''
Q=["allume radiateur salon sur hors gel","mets le radiateur du salon en hors gel","allume salon","allume la lumière du salon","éteins la lampe du salon","allume le séjour","mets tous les radiateurs en éco","ferme le volet de la chambre","quelle température fait-il dans le bureau ?","coupe l'alarme"]
def c(m):
    r=http("https://api.anthropic.com/v1/messages",{"x-api-key":E("C"),"anthropic-version":"2023-06-01"},{"model":"claude-haiku-5-5","max_tokens":1500,"messages":[{"role":"user","content":m}]})
    try: return r.get("stop_reason"),"".join(b.get("text","") for b in r["content"])
    except Exception: return str(r)
def g(m):
    r=http("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent",{"x-goog-api-key":E("G")},{"contents":[{"role":"user","parts":[{"text":m}]}]})
    try: return "".join(x.get("text","") for x in r["candidates"][0]["content"]["parts"] if not x.get("thought"))
    except Exception: return str(r)
def un(q): t=time.time(); a=c(P.replace('%s',q,1)); t1=time.time(); b=g(P.replace('%s',q,1)); return q,round(t1-t,1),a,round(time.time()-t1,1),b
with cf.ThreadPoolExecutor(3) as x: print(json.dumps({"app":app,"r":list(x.map(un,Q))},ensure_ascii=False))

import subprocess,sys,base64,threading,time,json
skript,strip=sys.argv[1],sys.argv[2]=='1'
s=open(skript,encoding='utf-8').read()
if strip: s='\n'.join(l for l in s.split('\n') if l.strip() and not l.strip().startswith('#'))
p=subprocess.Popen(["powershell.exe","-NoProfile","-NonInteractive","-ExecutionPolicy","Bypass","-WindowStyle","Hidden","-EncodedCommand",base64.b64encode(s.encode('utf-16le')).decode()],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
t0=time.time(); alt=[None]
def lies():
    for z in p.stdout:
        z=z.decode('utf-8','replace').strip()
        try:
            o=json.loads(z)
            if 'cover' in o: c=o['cover']; o['cover']='%d Zeichen #%s'%(len(c),hash(c)%10000)
            k=(o.get('titel'),o.get('spielt'),'cover' in o,o.get('fehler'),o.get('hinweis'))
            if k==alt[0]: continue
            alt[0]=k; z=json.dumps(o,ensure_ascii=True)
        except ValueError: pass
        print('%6.2f %s'%(time.time()-t0,z.encode('ascii','replace').decode()),flush=True)
threading.Thread(target=lies,daemon=True).start()
def b(x): print('%6.2f >> %s'%(time.time()-t0,x),flush=True); p.stdin.write((x+'\n').encode()); p.stdin.flush()
time.sleep(9)
for x,w in(("pause",2.5),("pause",2.5),("weiter",7)):
    try: b(x)
    except OSError as e: print(e); break
    time.sleep(w)
p.stdin.close(); print('Ende', p.wait(10))

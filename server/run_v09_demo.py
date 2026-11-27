"""Local synthetic-only rehearsal: never connects to Render/Neon or sends SMS."""
import os
os.environ.pop('DATABASE_URL',None)
os.environ['HELP_OTP_MODE']='demo'
os.environ['PUBLIC_BASE_URL']='http://127.0.0.1:8765'
import json, threading, urllib.request, urllib.error, webbrowser
from http.server import ThreadingHTTPServer
from pathlib import Path
import server
server.DB=Path(__file__).parent/'melaready_v093_training.sqlite3'
server.init()
http=ThreadingHTTPServer(('127.0.0.1',8765),server.Handler)
threading.Thread(target=http.serve_forever,daemon=True).start()
base='http://127.0.0.1:8765'
password='TrainingOnly29!'
def api(path,data=None,token='',proof=''):
    headers={'Content-Type':'application/json'}
    if token:headers['Authorization']='Bearer '+token
    if proof:headers['X-Owner-Token']=proof
    with urllib.request.urlopen(urllib.request.Request(base+path,data=json.dumps(data).encode() if data is not None else None,headers=headers),timeout=10) as r:return json.load(r)
def account(name,email):
    try:return api('/api/register',{'name':name,'email':email,'password':password})['token']
    except urllib.error.HTTPError as exc:
        if exc.code!=409:raise
        return api('/api/login',{'email':email,'password':password})['token']
try:
    lead=account('Demo Coordinator','coordinator@example.test');member=account('Demo Staff','staff@example.test')
    e=next((e for e in api('/api/events',token=lead)['events'] if e['name']=='MelaReady Public Help Training' and not e['archived']),None)
    if e is None:e=api('/api/event/create',{'name':'MelaReady Public Help Training','venue':'College training counter'},lead)
    api('/api/event/join',{'invite':e['invite']},member)
    p=api('/api/help/owner/unlock',{'event':e['id'],'password':password},lead)['token']
    api('/api/help/owner/settings',{'event':e['id'],'enabled':True,'desk':'Training information counter, Gate A'},lead,p)
    info=api('/api/help/owner/info?event='+e['id'],token=lead,proof=p)
    print('\nTRAINING ONLY — no real visitors, no SMS, no cloud database.\nCoordinator: coordinator@example.test\nStaff: staff@example.test\nBoth passwords: '+password+'\nStaff invite: '+e['invite']+'\nOwner desk: '+base+'/help-desk?event='+e['id']+'\nPublic help: '+info['url']+'\nFictional contact: +910000000001 / OTP shown after requesting it\nKeep this window open. Press Ctrl+C to stop.\n',flush=True)
    webbrowser.open(base+'/help-desk?event='+e['id'])
    threading.Event().wait()
except KeyboardInterrupt: pass
finally:http.shutdown();http.server_close()

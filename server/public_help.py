"""Public Help v0.9: isolated visitor sessions, owner step-up and case workflow.
Demo mode accepts synthetic contact only; real SMS uses Twilio Verify, opt-in.
Detailed fictional family cases are enabled only in isolated training mode. No public case search.
"""
from datetime import date, datetime, timezone, timedelta
import base64, hashlib, hmac, io, json, os, re, secrets, time
from urllib.parse import urlencode, urlparse, parse_qs
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError
from threading import Lock
from collections import defaultdict, deque

SCHEMA = '''
CREATE TABLE IF NOT EXISTS help_portals(event_id TEXT PRIMARY KEY REFERENCES events(id), public_key TEXT UNIQUE NOT NULL, enabled INTEGER NOT NULL, desk TEXT NOT NULL, updated BIGINT NOT NULL);
CREATE TABLE IF NOT EXISTS help_challenges(id TEXT PRIMARY KEY, event_id TEXT NOT NULL, phone TEXT NOT NULL, name TEXT NOT NULL, expires BIGINT NOT NULL, attempts INTEGER NOT NULL, demo INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS help_sessions(token_hash TEXT PRIMARY KEY, event_id TEXT NOT NULL, visitor_id TEXT NOT NULL, expires BIGINT NOT NULL);
CREATE TABLE IF NOT EXISTS help_visitors(id TEXT PRIMARY KEY, event_id TEXT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, created BIGINT NOT NULL, expires BIGINT NOT NULL, UNIQUE(event_id,phone));
CREATE TABLE IF NOT EXISTS help_cases(id TEXT PRIMARY KEY, event_id TEXT NOT NULL, visitor_id TEXT NOT NULL, category TEXT NOT NULL, zone TEXT NOT NULL, status TEXT NOT NULL, assignee TEXT, created BIGINT NOT NULL, updated BIGINT NOT NULL, expires BIGINT NOT NULL);
CREATE TABLE IF NOT EXISTS help_demo_codes(challenge_id TEXT PRIMARY KEY REFERENCES help_challenges(id) ON DELETE CASCADE, code_hash TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS help_case_details(case_id TEXT PRIMARY KEY REFERENCES help_cases(id) ON DELETE CASCADE, person_name TEXT NOT NULL, age INTEGER NOT NULL, relation TEXT NOT NULL, last_seen_time TEXT NOT NULL, description TEXT NOT NULL, request_kind TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS help_demo_recovery(event_id TEXT NOT NULL, recovery_hash TEXT NOT NULL, visitor_id TEXT NOT NULL REFERENCES help_visitors(id) ON DELETE CASCADE, contact_phone TEXT NOT NULL, PRIMARY KEY(event_id,recovery_hash,contact_phone));
CREATE TABLE IF NOT EXISTS help_case_history(id TEXT PRIMARY KEY, case_id TEXT NOT NULL REFERENCES help_cases(id) ON DELETE CASCADE, status TEXT NOT NULL, created BIGINT NOT NULL);
CREATE TABLE IF NOT EXISTS help_owner_sessions(token_hash TEXT PRIMARY KEY, event_id TEXT NOT NULL, user_id TEXT NOT NULL, staff_session TEXT NOT NULL, expires BIGINT NOT NULL);
'''
DEMO_PHONE = '+910000000001'
CATEGORIES = ('family', 'help', 'first_aid')
ZONES = ('Entry gate','Information counter','Main gathering area','Other / ask help desk')
KINDS = ('General assistance','Lost belongings','Accessibility','Water / washroom','Event guidance','First aid')
LIMITS = defaultdict(deque)
LOCK = Lock()
def now(): return int(time.time())
def digest(s): return hashlib.sha256(s.encode()).hexdigest()
def random_id(): return secrets.token_urlsafe(24)
def is_demo_phone(phone): return bool(re.fullmatch(r'\+910[0-9]{9}',phone))
def valid_training_name(name): return bool(re.fullmatch(r"[^\W\d_][^\d<>]{0,39}",name,re.UNICODE)) and not any(ch.isdigit() or ord(ch)<32 for ch in name)
def valid_seen(seen):
    if seen=='Unknown': return True
    if re.fullmatch(r'(?:[01][0-9]|2[0-3]):[0-5][0-9]',seen): return True
    m=re.fullmatch(r'(\d{4}-\d{2}-\d{2}) (Unknown|(?:[01][0-9]|2[0-3]):[0-5][0-9](?: approx)?)',seen)
    if not m:return False
    try:return date.fromisoformat(m[1])<=datetime.now(timezone(timedelta(hours=5,minutes=30))).date()
    except ValueError:return False
def insert_case(c,prefix,event,vid,category,zone,t,expires):
    for _ in range(32):
        ref=prefix+str(secrets.randbelow(1000000)).zfill(6)
        if c.execute('INSERT INTO help_cases VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING',(ref,event,vid,category,zone,'OPEN',None,t,t,expires)).rowcount==1:return ref
    raise RuntimeError('Reference allocation failed')
def history(c, case, status):
    c.execute('INSERT INTO help_case_history VALUES(?,?,?,?)',(random_id(),case,status,now()))
def case_history(c, case):
    return [dict(r) for r in c.execute("SELECT status,created FROM help_case_history WHERE case_id=? ORDER BY created, CASE status WHEN 'OPEN' THEN 0 WHEN 'ASSIGNED' THEN 1 WHEN 'ACKNOWLEDGED' THEN 2 ELSE 3 END",(case,)).fetchall()]

def mode():
    m=os.environ.get('HELP_OTP_MODE','disabled').lower()
    return m if m in ('demo','twilio') else 'disabled'
def limit(key, count, window, E):
    with LOCK:
        q=LIMITS[key]; t=now()
        while q and q[0]<=t-window:q.popleft()
        if len(q)>=count:raise E(429,'Too many attempts. Please wait or visit the help desk.')
        q.append(t)
        if len(LIMITS)>5000:
            for k in list(LIMITS):
                if not LIMITS[k] or LIMITS[k][-1]<t-3600:LIMITS.pop(k,None)
def cleanup(c):
    t=now()
    for table in ('help_challenges','help_sessions','help_cases','help_visitors','help_owner_sessions'):
        c.execute(f'DELETE FROM {table} WHERE expires<=?',(t,))
def base_url(handler):
    # Never trust Host / X-Forwarded-Host to generate printed QR links.
    val=os.environ.get('PUBLIC_BASE_URL','').rstrip('/')
    if not val:
        val='https://melaready-api.onrender.com' if os.environ.get('RENDER') or os.environ.get('DATABASE_URL') else f'http://127.0.0.1:{handler.server.server_port}'
    parsed=urlparse(val)
    if not parsed.hostname or parsed.username or parsed.password or parsed.query or parsed.fragment or parsed.path not in ('','/') or (parsed.scheme!='https' and not(parsed.scheme=='http' and parsed.hostname in ('127.0.0.1','localhost'))):
        raise ValueError('PUBLIC_BASE_URL must be HTTPS (localhost HTTP allowed)')
    return val
def send_sms(phone, code=None):
    sid=os.environ.get('TWILIO_VERIFY_SERVICE_SID',''); key=os.environ.get('TWILIO_API_KEY_SID',''); secret=os.environ.get('TWILIO_API_KEY_SECRET','')
    if not re.fullmatch(r'VA[0-9a-fA-F]{32}',sid) or not key or not secret: raise RuntimeError('SMS provider not configured')
    action='Verifications' if code is None else 'VerificationCheck'
    payload={'To':phone, 'Channel':'sms'} if code is None else {'To':phone,'Code':code}
    req=Request(f'https://verify.twilio.com/v2/Services/{sid}/{action}',data=urlencode(payload).encode(),headers={'Authorization':'Basic '+base64.b64encode((key+':'+secret).encode()).decode(),'Content-Type':'application/x-www-form-urlencoded'},method='POST')
    try:
        with urlopen(req,timeout=12) as r:return json.load(r).get('status')
    except HTTPError as e:
        if code is not None and e.code in (400,404):return 'invalid'
        raise RuntimeError('SMS service unavailable') from None
    except URLError:raise RuntimeError('SMS service unavailable') from None

def portal(c,key,E):
    p=c.execute('SELECT h.*,e.name,e.venue,e.archived FROM help_portals h JOIN events e ON e.id=h.event_id WHERE h.public_key=?',(key,)).fetchone()
    if not p or not p['enabled'] or p['archived']:raise E(404,'Public help is not available. Visit an official help desk.')
    return p
def safe_portal(p): return {'name':p['name'],'venue':p['venue'],'desk':p['desk'],'otp_mode':mode()}
def visitor(h,c,p,E):
    token=h.headers.get('Authorization','').removeprefix('Bearer ')
    v=c.execute('SELECT v.* FROM help_sessions s JOIN help_visitors v ON v.id=s.visitor_id WHERE s.token_hash=? AND s.event_id=? AND s.expires>? AND v.expires>?',(digest(token),p['event_id'],now(),now())).fetchone()
    if not v or mode()=='disabled' or (is_demo_phone(v['phone'])!=(mode()=='demo')):raise E(401,'Verify your phone to submit or review requests.')
    return v
def owner(h,c,event,E,owner_only):
    u=h.auth(c);owner_only(c,event,u['id'])
    proof=h.headers.get('X-Owner-Token','')
    staff=h.headers.get('Authorization','').removeprefix('Bearer ')
    s=c.execute('SELECT 1 FROM help_owner_sessions WHERE token_hash=? AND event_id=? AND user_id=? AND staff_session=? AND expires>?',(digest(proof),event,u['id'],digest(staff),now())).fetchone()
    if not s:raise E(403,'Confirm the event creator password first.')
    return u
def html(h,name):
    raw=(h._help_root/'web'/name).read_bytes();h.send_response(200);h.send_header('Content-Type','text/html; charset=utf-8');h.send_header('Cache-Control','no-store');h.send_header('Referrer-Policy','no-referrer');h.send_header('X-Content-Type-Options','nosniff');h.send_header('X-Frame-Options','DENY');h.send_header('Content-Security-Policy',"default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");h.send_header('Content-Length',str(len(raw)));h.end_headers();h.wfile.write(raw)
def handle(h,c,path,d,qs,method,api):
    E=api.ApiError; clean=api.clean
    cleanup(c)
    # Legacy staff and new public bearer tokens are never interchangeable.
    if path.startswith('/api/help/public/'):
        key=qs.get('key',[''])[0] if method=='GET' else str(d.get('key',''))
        p=portal(c,key,E); event=p['event_id']
        if path.endswith('/info') and method=='GET':return h.send_json(200,safe_portal(p))
        if path.endswith('/start') and method=='POST':
            m=mode()
            if m=='disabled':raise E(503,'Phone verification is not configured. Please visit the help desk.')
            if d.get('consent') is not True or d.get('adult') is not True:raise E(400,'An adult contact must consent. Children can receive assistance at the help desk without registration.')
            name=clean(d.get('name'),2,60,'adult contact name');phone=str(d.get('phone','')).strip()
            if re.fullmatch(r'[0-9]{10}',phone):phone='+91'+phone
            if m=='demo':
                if not is_demo_phone(phone):raise E(400,'Training only: enter a fictional 10-digit number beginning with 0, not a real phone number.')
                if not valid_training_name(name):raise E(400,'Enter a fictional name using letters only.')
            elif not re.fullmatch(r'\+91[6-9][0-9]{9}',phone):raise E(400,'Enter an Indian mobile number including +91.')
            # Prevent resend before 30 seconds; limits are per process, not distributed.
            pending=c.execute('SELECT expires FROM help_challenges WHERE event_id=? AND phone=?',(event,phone)).fetchone()
            if pending and pending['expires']>now()+270:raise E(429,'Please wait 30 seconds before requesting another code.')
            # Provider and application caps; in-process only, use distributed limits for production.
            limit(('sms-all',),30,3600,E);limit(('sms-phone',digest(phone)),3,600,E);limit(('sms-event',event),15,600,E)
            if m=='twilio':
                try:
                    if send_sms(phone)!='pending':raise RuntimeError('not pending')
                except RuntimeError:raise E(503,'SMS could not be sent. Please visit the help desk.')
            c.execute('DELETE FROM help_challenges WHERE event_id=? AND phone=?',(event,phone))
            cid=random_id();c.execute('INSERT INTO help_challenges VALUES(?,?,?,?,?,?,?)',(cid,event,phone,name,now()+300,0,int(m=='demo')))
            result={'challenge':cid,'demo':m=='demo','expires_in':300}
            if m=='demo':
                code=str(100000+secrets.randbelow(900000))
                c.execute('INSERT INTO help_demo_codes VALUES(?,?)',(cid,digest(cid+code)))
                result['demo_code']=code
            return h.saved_json(c,201,result)
        if path.endswith('/verify') and method=='POST':
            cid=str(d.get('challenge','')); code=str(d.get('code',''));limit(('verify',cid),3,300,E)
            row=c.execute('SELECT * FROM help_challenges WHERE id=? AND event_id=? AND expires>?',(cid,event,now())).fetchone()
            if not row or row['attempts']>=3 or not re.fullmatch(r'[0-9]{4,10}',code):raise E(400,'Invalid or expired verification request.')
            changed=c.execute('UPDATE help_challenges SET attempts=attempts+1 WHERE id=? AND attempts<3',(cid,))
            c.commit()
            if changed.rowcount!=1:raise E(429,'Verification attempts exhausted.')
            if row['demo']:
                stored=c.execute('SELECT code_hash FROM help_demo_codes WHERE challenge_id=?',(cid,)).fetchone()
                ok=mode()=='demo' and bool(stored) and hmac.compare_digest(digest(cid+code),stored['code_hash'])
            else:
                if mode()!='twilio':raise E(503,'Verification unavailable.')
                try:ok=send_sms(row['phone'],code)=='approved'
                except RuntimeError:raise E(503,'Verification unavailable.')
            if not ok:raise E(400,'Incorrect or expired code.')
            if c.execute('DELETE FROM help_challenges WHERE id=?',(cid,)).rowcount!=1:raise E(409,'Code already used.')
            vid=random_id();tok=random_id();expires=now()+7*86400
            # Demo OTP is NOT proof of ownership. A private browser recovery secret plus
            # the same fictional contact is needed to restore an existing training identity.
            phone=row['phone']; recovery=str(d.get('recovery','')); restored=None
            if row['demo'] and re.fullmatch(r'[0-9a-f]{64}',recovery):
                restored=c.execute('SELECT v.id FROM help_demo_recovery r JOIN help_visitors v ON v.id=r.visitor_id WHERE r.event_id=? AND r.recovery_hash=? AND r.contact_phone=? AND v.expires>?',(event,digest(recovery),phone,now())).fetchone()
            if restored:
                vid=restored['id'];c.execute('UPDATE help_visitors SET expires=?,name=? WHERE id=?',(expires,row['name'],vid))
            else:
                if row['demo']:
                    phone='+910'+str(secrets.randbelow(10**9)).zfill(9)
                    while c.execute('SELECT 1 FROM help_visitors WHERE event_id=? AND phone=?',(event,phone)).fetchone():phone='+910'+str(secrets.randbelow(10**9)).zfill(9)
                c.execute('INSERT INTO help_visitors VALUES(?,?,?,?,?,?) ON CONFLICT(event_id,phone) DO UPDATE SET name=excluded.name,expires=excluded.expires',(vid,event,row['name'],phone,now(),expires))
                vid=c.execute('SELECT id FROM help_visitors WHERE event_id=? AND phone=?',(event,phone)).fetchone()['id']
                if row['demo']:
                    # Legacy clients without recovery get a one-use, undisclosed recovery identity.
                    secret=recovery if re.fullmatch(r'[0-9a-f]{64}',recovery) else secrets.token_hex(32)
                    c.execute('INSERT INTO help_demo_recovery VALUES(?,?,?,?)',(event,digest(secret),vid,row['phone']))
            c.execute('INSERT INTO help_sessions VALUES(?,?,?,?)',(digest(tok),event,vid,now()+3600))
            return h.saved_json(c,200,{'token':tok,'expires_in':3600,'demo':bool(row['demo'])})
        v=visitor(h,c,p,E)
        if path.endswith('/cases') and method=='GET':
            rows=c.execute('SELECT id,category,zone,status,created,updated FROM help_cases WHERE event_id=? AND visitor_id=? ORDER BY created DESC',(event,v['id'])).fetchall()
            return h.send_json(200,{'cases':[dict(r,history=case_history(c,r['id'])) for r in rows]})
        if path.endswith('/case') and method=='POST':
            category=str(d.get('category',''));zone=str(d.get('zone',''))
            if category not in CATEGORIES or zone not in ZONES:raise E(400,'Select a valid request type and general zone.')
            # Detailed names, ages and free text are training-only, never exposed to other visitors.
            name=relation=seen=description='';age=-1
            kind=str(d.get('kind','First aid' if category=='first_aid' else 'General assistance'))
            if kind not in KINDS:raise E(400,'Select a valid assistance subtype.')
            if mode()=='demo':
                description=str(d.get('description','')).strip()
                if len(description)>150:raise E(400,'Description must be 150 characters or fewer.')
                if category=='family' and any(k in d for k in ('person_name','age','relation','last_seen_time')):
                    name=str(d.get('person_name','')).strip()
                    if not valid_training_name(name):raise E(400,'Enter a fictional name (letters, up to 40 characters).')
                    age=d.get('age',-1)
                    if type(age) is not int or not 0<=age<=120:raise E(400,'Enter an approximate age between 0 and 120.')
                    relation=str(d.get('relation',''));seen=str(d.get('last_seen_time',''))
                    if relation not in ('Child','Parent','Sibling','Other') or not valid_seen(seen):raise E(400,'Select relationship and last seen time.')
                if re.search(r'[0-9]{7,}',description):raise E(400,'Do not enter real phone numbers or identifiers in training text.')
            elif any(d.get(k) not in (None,'') for k in ('person_name','age','relation','last_seen_time','description')):
                raise E(400,'Detailed reports require authorised in-person staff assistance.')
            # Coalesce duplicate active requests from the same verified session/contact.
            existing=c.execute("SELECT id,status,created FROM help_cases WHERE event_id=? AND visitor_id=? AND category=? AND zone=? AND status!='RESOLVED'",(event,v['id'],category,zone)).fetchone()
            if existing:return h.send_json(200,dict(existing,duplicate=True))
            limit(('case-phone',event,digest(v['phone'])),3,3600,E)
            limit(('case-event',event),60,600,E)
            t=now();case=insert_case(c,{'family':'FAM','help':'GEN','first_aid':'MED'}[category],event,v['id'],category,zone,t,v['expires'])
            c.execute('INSERT INTO help_case_details VALUES(?,?,?,?,?,?,?)',(case,name,age,relation,seen,description,kind))
            history(c,case,'OPEN')
            return h.saved_json(c,201,{'id':case,'status':'OPEN','created':t,'duplicate':False})
        raise E(404,'Not found')
    if path.startswith('/api/help/staff/'):
        u=h.auth(c);event=qs.get('event',[''])[0] if method=='GET' else str(d.get('event',''));api.member(c,event,u['id'])
        if path.endswith('/found') and method=='POST':
            # Staff may rehearse found-person intake; real cases go through official help desk procedures.
            api.event_open(c,event)
            if mode()!='demo':raise E(403,'Found-person training intake is only enabled in demo mode.')
            if not c.execute('SELECT 1 FROM help_portals WHERE event_id=? AND enabled=1',(event,)).fetchone():raise E(409,'Enable the public help desk first.')
            name=str(d.get('person_name','')).strip();age=d.get('age');zone=str(d.get('zone',''));seen=str(d.get('last_seen_time',''));desc=str(d.get('description','')).strip()
            if not valid_training_name(name) or type(age) is not int or not 0<=age<=120 or zone not in ZONES or not valid_seen(seen) or len(desc)>150 or re.search(r'[0-9]{7,}',desc):raise E(400,'Use fictional training details only; check name, age, general zone, time and 150-character description.')
            limit(('found-staff',event,u['id']),5,3600,E)
            vid=random_id();cid=random_id();t=now();expires=t+7*86400;phone='+910'+str(secrets.randbelow(10**9)).zfill(9)
            while c.execute('SELECT 1 FROM help_visitors WHERE event_id=? AND phone=?',(event,phone)).fetchone():phone='+910'+str(secrets.randbelow(10**9)).zfill(9)
            c.execute('INSERT INTO help_visitors VALUES(?,?,?,?,?,?)',(vid,event,'Demo staff intake',phone,t,expires))
            cid=insert_case(c,'FND',event,vid,'family',zone,t,expires)
            c.execute('INSERT INTO help_case_details VALUES(?,?,?,?,?,?,?)',(cid,name,age,'Other',seen,desc,'Found person (training)'))
            history(c,cid,'OPEN');api.audit(c,event,u['id'],'help.found_training',cid)
            return h.saved_json(c,201,{'id':cid,'status':'OPEN'})
        if path.endswith('/mode') and method=='GET':
            return h.send_json(200,{'found_training':mode()=='demo' and bool(c.execute('SELECT 1 FROM help_portals WHERE event_id=? AND enabled=1',(event,)).fetchone())})
        if path.endswith('/assigned') and method=='GET':
            rows=c.execute('SELECT id,category,zone,status,created,updated FROM help_cases WHERE event_id=? AND assignee=? ORDER BY created DESC',(event,u['id'])).fetchall()
            return h.send_json(200,{'cases':[dict(r) for r in rows]})
        if path.endswith('/ack') and method=='POST':
            api.event_open(c,event)
            updated=c.execute("UPDATE help_cases SET status='ACKNOWLEDGED',updated=? WHERE id=? AND event_id=? AND assignee=? AND status='ASSIGNED'",(now(),d.get('id'),event,u['id']))
            if updated.rowcount!=1:raise E(403,'Only assigned staff may acknowledge an assigned case.')
            history(c,d.get('id'),'ACKNOWLEDGED');api.audit(c,event,u['id'],'help.acknowledged',d.get('id'))
            return h.saved_json(c,200,{'ok':True})
        raise E(404,'Not found')
    event=qs.get('event',[''])[0] if method=='GET' else str(d.get('event',''))
    if path=='/api/help/owner/unlock' and method=='POST':
        u=h.auth(c);api.owner_only(c,event,u['id']);limit(('owner',u['id']),6,300,E)
        if not api.password_ok(str(d.get('password',''))[:128],u['password']):raise E(403,'Incorrect creator password.')
        tok=random_id();staff=h.headers.get('Authorization','').removeprefix('Bearer ')
        c.execute('INSERT INTO help_owner_sessions VALUES(?,?,?,?,?)',(digest(tok),event,u['id'],digest(staff),now()+600))
        return h.saved_json(c,200,{'token':tok,'expires_in':600})
    u=owner(h,c,event,E,api.owner_only)
    if path=='/api/help/owner/settings' and method=='POST':
        api.event_open(c,event); desk=clean(d.get('desk'),2,120,'help desk information'); enabled=d.get('enabled') is True
        c.execute('INSERT INTO help_portals VALUES(?,?,?,?,?) ON CONFLICT(event_id) DO UPDATE SET enabled=excluded.enabled,desk=excluded.desk,updated=excluded.updated',(event,random_id(),int(enabled),desk,now()))
        api.audit(c,event,u['id'],'help.settings',event,'Public portal updated')
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/info' and method=='GET':
        p=c.execute('SELECT * FROM help_portals WHERE event_id=?',(event,)).fetchone();e=c.execute('SELECT invite,name,venue,locked,archived FROM events WHERE id=?',(event,)).fetchone()
        url=base_url(h)+'/help?key='+p['public_key'] if p else ''
        qr=''
        if p and p['enabled'] and not e['archived']:
            import qrcode
            pic=qrcode.make(url);buf=io.BytesIO();pic.save(buf,format='PNG');qr=base64.b64encode(buf.getvalue()).decode()
        return h.send_json(200,{'event':dict(e),'enabled':bool(p and p['enabled']),'desk':p['desk'] if p else '', 'url':url,'qr_png':qr,'otp_mode':mode(),'pin_enabled':bool(c.execute('SELECT 1 FROM event_join_pins WHERE event_id=?',(event,)).fetchone())})
    if path=='/api/help/owner/pin' and method=='POST':
        api.event_open(c,event)
        pin=str(d.get('pin',''))
        if d.get('remove') is True:
            c.execute('DELETE FROM event_join_pins WHERE event_id=?',(event,))
        else:
            if not re.fullmatch(r'[0-9]{6}',pin):raise E(400,'Enter exactly six digits for the team joining PIN.')
            c.execute('INSERT INTO event_join_pins VALUES(?,?) ON CONFLICT(event_id) DO UPDATE SET pin_hash=excluded.pin_hash',(event,api.password_hash(pin)))
        api.audit(c,event,u['id'],'help.join_pin_changed',event)
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/cases' and method=='GET':
        rows=c.execute("SELECT c.id,c.visitor_id,c.category,c.zone,c.status,c.assignee,c.created,c.updated,v.name,v.phone,d.person_name,d.age,d.relation,d.last_seen_time,d.description,d.request_kind FROM help_cases c JOIN help_visitors v ON v.id=c.visitor_id LEFT JOIN help_case_details d ON d.case_id=c.id WHERE c.event_id=? ORDER BY CASE WHEN c.status='RESOLVED' THEN 1 ELSE 0 END,CASE WHEN c.category IN ('family','first_aid') THEN 0 ELSE 1 END,c.created DESC LIMIT 200",(event,)).fetchall()
        members=c.execute('SELECT u.id,u.name FROM users u JOIN members m ON m.user_id=u.id WHERE m.event_id=?',(event,)).fetchall()
        items=[]
        for r in rows:
            item=dict(r);item['history']=case_history(c,r['id'])
            if is_demo_phone(item['phone']):
                r=c.execute('SELECT contact_phone FROM help_demo_recovery WHERE visitor_id=?',(item['visitor_id'],)).fetchone()
                item['phone']=r['contact_phone'] if r else DEMO_PHONE
            item.pop('visitor_id',None)
            items.append(item)
        return h.send_json(200,{'cases':items,'members':[dict(r) for r in members]})
    if path=='/api/help/owner/assign' and method=='POST':
        api.event_open(c,event); target=str(d.get('assignee',''));api.member(c,event,target)
        changed=c.execute("UPDATE help_cases SET assignee=?,status='ASSIGNED',updated=? WHERE id=? AND event_id=? AND status IN ('OPEN','ASSIGNED')",(target,now(),d.get('id'),event))
        if changed.rowcount!=1:raise E(409,'Case not available for assignment.')
        history(c,d.get('id'),'ASSIGNED');api.audit(c,event,u['id'],'help.assigned',d.get('id'))
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/resolve' and method=='POST':
        api.event_open(c,event)
        if d.get('confirmed') is not True:raise E(400,'Confirm that authorised staff completed the follow-up and any required identity checks.')
        changed=c.execute("UPDATE help_cases SET status='RESOLVED',updated=? WHERE id=? AND event_id=? AND status='ACKNOWLEDGED'",(now(),d.get('id'),event))
        if changed.rowcount!=1:raise E(409,'An assigned member must acknowledge the case first.')
        history(c,d.get('id'),'RESOLVED');api.audit(c,event,u['id'],'help.resolved',d.get('id'))
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/update' and method=='POST':
        api.event_open(c,event);name=clean(d.get('name'),2,80,'event name');venue=clean(d.get('venue'),2,120,'venue')
        c.execute('UPDATE events SET name=?,venue=?,updated=? WHERE id=?',(name,venue,now(),event));api.audit(c,event,u['id'],'event.updated',event)
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/archive' and method=='POST':
        val=int(d.get('archived') is True);c.execute('UPDATE events SET archived=?,updated=? WHERE id=?',(val,now(),event));api.audit(c,event,u['id'],'event.archived' if val else 'event.reopened',event)
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/lock' and method=='POST':
        api.event_open(c,event);c.execute('UPDATE events SET locked=?,updated=? WHERE id=?',(int(d.get('locked') is True),now(),event));api.audit(c,event,u['id'],'help.join_lock',event)
        return h.saved_json(c,200,{'ok':True})
    if path=='/api/help/owner/rotate' and method=='POST':
        api.event_open(c,event)
        # Collision-safe update; retry after a pre-check; unique constraint is final guard.
        for _ in range(30):
            code=api.invite_code()
            if not c.execute('SELECT 1 FROM events WHERE invite=?',(code,)).fetchone():break
        else:raise E(503,'Could not allocate a new code.')
        c.execute('UPDATE events SET invite=?,updated=? WHERE id=?',(code,now(),event));api.audit(c,event,u['id'],'help.code_rotated',event)
        return h.saved_json(c,200,{'invite':code})
    raise E(404,'Not found')

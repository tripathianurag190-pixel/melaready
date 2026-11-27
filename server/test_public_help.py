"""HTTP integration tests using isolated SQLite and synthetic phone verification."""
import base64, json, os, tempfile, threading, unittest, urllib.error, urllib.request
from pathlib import Path
from http.server import ThreadingHTTPServer
from unittest.mock import patch
import server, public_help

class PublicHelpTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.prev=server.DB;server.DB=Path(self.temp.name)/'test.sqlite3'
        self.env=patch.dict(os.environ,{'HELP_OTP_MODE':'demo','PUBLIC_BASE_URL':'https://melaready-api.onrender.com'});self.env.start();public_help.LIMITS.clear();server.init()
        self.http=ThreadingHTTPServer(('127.0.0.1',0),server.Handler);threading.Thread(target=self.http.serve_forever,daemon=True).start();self.url=f'http://127.0.0.1:{self.http.server_port}'
        self.owner=self.register('owner');self.staff=self.register('staff');self.other=self.register('other')
        self.ev=self.req('/api/event/create',{'name':'MelaReady Demo','venue':'Training venue'},self.owner,status=201);self.eid=self.ev['id']
        self.req('/api/event/join',{'invite':self.ev['invite']},self.staff)
        self.staff_id=self.req('/api/events',token=self.staff)['user']['id']
        self.proof=self.req('/api/help/owner/unlock',{'event':self.eid,'password':'StrongPass123'},self.owner)['token']
        self.req('/api/help/owner/settings',{'event':self.eid,'desk':'Training counter A','enabled':True},self.owner,self.proof)
        self.info=self.req('/api/help/owner/info?event='+self.eid,token=self.owner,proof=self.proof);self.key=self.info['url'].split('key=')[1]
    def tearDown(self):
        self.http.shutdown();self.http.server_close();self.env.stop();server.DB=self.prev;self.temp.cleanup()
    def req(self,path,d=None,token=None,proof=None,status=200):
        headers={'Content-Type':'application/json'}
        if token:headers['Authorization']='Bearer '+token
        if proof:headers['X-Owner-Token']=proof
        req=urllib.request.Request(self.url+path,data=json.dumps(d).encode() if d is not None else None,headers=headers)
        try:
            with urllib.request.urlopen(req) as r:code=r.status;x=json.load(r)
        except urllib.error.HTTPError as e:code=e.code;x=json.load(e)
        self.assertEqual(code,status,x);return x
    def register(self,name):return self.req('/api/register',{'name':name,'email':name+'@example.test','password':'StrongPass123'})['token']
    def start(self):
        r=self.req('/api/help/public/start',{'key':self.key,'name':'Training Contact','phone':public_help.DEMO_PHONE,'consent':True,'adult':True},status=201);self.code=r['demo_code'];self.assertRegex(self.code,r'^\d{6}$');return r['challenge']
    def verify(self,cid):return self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':self.code})['token']
    def test_end_to_end_and_isolation(self):
        self.assertNotIn(self.ev['invite'],self.info['url']);self.assertTrue(base64.b64decode(self.info['qr_png']).startswith(b'\x89PNG'))
        self.assertNotIn('invite',self.req('/api/help/public/info?key='+self.key))
        self.req('/api/help/public/case',{'key':self.key,'category':'family','zone':'Entry gate'},status=401)
        cid=self.start();self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':'111111' if self.code!='111111' else '222222'},status=400);v=self.verify(cid)
        self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':self.code},status=400)
        self.req('/api/events',token=v,status=401)
        self.req('/api/event/join',{'invite':self.key},self.other,status=400)
        self.req('/api/help/owner/info?event='+self.eid,token=self.staff,proof=self.proof,status=403)
        self.req('/api/help/owner/info?event='+self.eid,token=self.owner,status=403)
        self.req('/api/help/owner/cases?event='+self.eid,token=self.staff,proof=self.proof,status=403)
        case=self.req('/api/help/public/case',{'key':self.key,'category':'family','zone':'Entry gate'},v,status=201)['id']
        self.assertEqual(1,self.req('/api/snapshot?event='+self.eid,token=self.owner)['help_pending'])
        self.assertEqual(0,self.req('/api/snapshot?event='+self.eid,token=self.staff)['help_pending'])
        cases=self.req('/api/help/owner/cases?event='+self.eid,token=self.owner,proof=self.proof)['cases'];self.assertEqual(public_help.DEMO_PHONE,cases[0]['phone']);self.assertEqual('Training Contact',cases[0]['name'])
        self.req('/api/help/owner/assign',{'event':self.eid,'id':case,'assignee':self.staff_id},self.owner,self.proof)
        assigned=self.req('/api/help/staff/assigned?event='+self.eid,token=self.staff)['cases'];self.assertEqual(1,len(assigned));self.assertNotIn('phone',assigned[0]);self.assertNotIn('name',assigned[0]);self.assertEqual('ASSIGNED',assigned[0]['status'])
        self.req('/api/help/owner/resolve',{'event':self.eid,'id':case,'confirmed':True},self.owner,self.proof,status=409)
        self.req('/api/help/staff/ack',{'event':self.eid,'id':case},self.staff)
        self.req('/api/help/owner/resolve',{'event':self.eid,'id':case,'confirmed':False},self.owner,self.proof,status=400)
        self.req('/api/help/owner/resolve',{'event':self.eid,'id':case,'confirmed':True},self.owner,self.proof)
        self.assertEqual('RESOLVED',self.req('/api/help/public/cases?key='+self.key,token=v)['cases'][0]['status'])
        self.assertEqual(2,len(self.req('/api/snapshot?event='+self.eid,token=self.owner)['members']))
    def test_protected_settings_and_rotation(self):
        self.req('/api/event/lock',{'event':self.eid,'locked':True},self.owner,status=403)
        self.req('/api/help/owner/unlock',{'event':self.eid,'password':'incorrect'},self.owner,status=403)
        self.req('/api/help/owner/lock',{'event':self.eid,'locked':True},self.owner,self.proof)
        self.req('/api/event/join',{'invite':self.ev['invite']},self.other,status=409)
        rotated=self.req('/api/help/owner/rotate',{'event':self.eid},self.owner,self.proof)['invite'];self.assertRegex(rotated,r'^[A-Z]{3}[0-9]{3}$')
        self.req('/api/event/join',{'invite':self.ev['invite']},self.other,status=404)
        self.req('/api/help/owner/lock',{'event':self.eid,'locked':False},self.owner,self.proof)
        self.req('/api/event/join',{'invite':rotated},self.other)
        self.req('/api/help/owner/settings',{'event':self.eid,'desk':'Training counter B','enabled':False},self.owner,self.proof)
        self.req('/api/help/public/info?key='+self.key,status=404)
    def test_consent_rate_retention_and_relogin(self):
        payload={'key':self.key,'name':'Demo','phone':public_help.DEMO_PHONE,'consent':False,'adult':True};self.req('/api/help/public/start',payload,status=400)
        payload.update(consent=True,adult=False);self.req('/api/help/public/start',payload,status=400)
        payload.update(adult=True,phone='+919999999999');self.req('/api/help/public/start',payload,status=400)
        v=self.verify(self.start());self.req('/api/help/public/case',{'key':self.key,'category':'help','zone':'Information counter'},v,status=201)
        v2=self.verify(self.start());self.assertEqual(0,len(self.req('/api/help/public/cases?key='+self.key,token=v2)['cases']))
        with server.connect() as c:
            self.assertEqual(2,c.execute('SELECT COUNT(*) AS n FROM help_visitors').fetchone()['n']);c.execute('UPDATE help_visitors SET expires=0');c.execute('UPDATE help_cases SET expires=0')
        self.req('/api/help/public/info?key='+self.key)
        with server.connect() as c:self.assertEqual(0,c.execute('SELECT COUNT(*) AS n FROM help_visitors').fetchone()['n']);self.assertEqual(0,c.execute('SELECT COUNT(*) AS n FROM help_cases').fetchone()['n'])
        self.req('/api/help/public/cases?key='+self.key,token=v2,status=401)
    def test_detailed_training_and_duplicate(self):
        v=self.verify(self.start())
        data={'key':self.key,'category':'family','zone':'Entry gate','person_name':'Practice Child','age':8,'relation':'Child','last_seen_time':'11:30','description':'Blue shirt, training example.'}
        self.req('/api/help/public/case',dict(data,description='a'*151),v,status=400)
        self.req('/api/help/public/case',dict(data,person_name='1234'),v,status=400)
        r=self.req('/api/help/public/case',data,v,status=201);cid=r['id']
        dup=self.req('/api/help/public/case',data,v);self.assertTrue(dup['duplicate']);self.assertEqual(cid,dup['id'])
        rows=self.req('/api/help/owner/cases?event='+self.eid,token=self.owner,proof=self.proof)['cases'];self.assertEqual('Practice Child',rows[0]['person_name']);self.assertEqual(8,rows[0]['age'])
        visitor_case=self.req('/api/help/public/cases?key='+self.key,token=v)['cases'][0];self.assertNotIn('person_name',visitor_case);self.assertEqual('OPEN',visitor_case['history'][0]['status'])
        self.req('/api/help/owner/assign',{'event':self.eid,'id':cid,'assignee':self.staff_id},self.owner,self.proof)
        assigned=self.req('/api/help/staff/assigned?event='+self.eid,token=self.staff)['cases'][0];self.assertNotIn('person_name',assigned)
        self.req('/api/help/staff/ack',{'event':self.eid,'id':cid},self.staff)
        self.req('/api/help/owner/resolve',{'event':self.eid,'id':cid,'confirmed':True},self.owner,self.proof)
        final=self.req('/api/help/public/cases?key='+self.key,token=v)['cases'][0];self.assertEqual(['OPEN','ASSIGNED','ACKNOWLEDGED','RESOLVED'],[h['status'] for h in final['history']])
        self.req('/api/help/public/case',{'key':self.key,'category':'first_aid','zone':'Information counter','kind':'First aid'},v,status=201)
    def test_staff_found_training(self):
        d={'event':self.eid,'person_name':'Demo Child','age':7,'zone':'Entry gate','last_seen_time':'11:30','description':'Training example.'}
        self.req('/api/help/staff/found',d,self.other,status=403)
        cid=self.req('/api/help/staff/found',d,self.staff,status=201)['id']
        cases=self.req('/api/help/owner/cases?event='+self.eid,token=self.owner,proof=self.proof)['cases'];self.assertEqual(cid,cases[0]['id']);self.assertEqual('Found person (training)',cases[0]['request_kind'])
        with patch.dict(os.environ,{'HELP_OTP_MODE':'disabled'}):self.req('/api/help/staff/found',d,self.staff,status=403)
    def test_v092_recovery_and_reference(self):
        secret='a'*64
        payload={'key':self.key,'name':'Practice Visitor','phone':'0000000002','consent':True,'adult':True}
        def login(recovery):
            r=self.req('/api/help/public/start',payload,status=201)
            return self.req('/api/help/public/verify',{'key':self.key,'challenge':r['challenge'],'code':r['demo_code'],'recovery':recovery})['token']
        v=login(secret)
        data={'key':self.key,'category':'family','zone':'Entry gate','person_name':'fictional Child','age':8,'relation':'Child','last_seen_time':'2020-01-01 13:40 approx','description':'Training clothing description.'}
        ref=self.req('/api/help/public/case',data,v,status=201)['id'];self.assertRegex(ref,r'^FAM[0-9]{6}$')
        v2=login(secret);self.assertEqual(ref,self.req('/api/help/public/cases?key='+self.key,token=v2)['cases'][0]['id'])
        v3=login('b'*64);self.assertEqual([],self.req('/api/help/public/cases?key='+self.key,token=v3)['cases'])
        self.req('/api/help/public/start',dict(payload,phone='9999999999'),status=400)
        self.assertTrue(public_help.valid_seen('2020-01-01 Unknown'));self.assertFalse(public_help.valid_seen('2020-02-31 10:00'))
    def test_v093_team_pin_permissions(self):
        d={'event':self.eid,'pin':'482915'}
        self.req('/api/help/owner/pin',d,self.staff,status=403)
        self.req('/api/help/owner/pin',d,self.owner,status=403)
        self.req('/api/help/owner/pin',dict(d,pin='123'),self.owner,self.proof,status=400)
        self.req('/api/help/owner/pin',d,self.owner,self.proof)
        info=self.req('/api/help/owner/info?event='+self.eid,token=self.owner,proof=self.proof)
        self.assertTrue(info['pin_enabled']);self.assertNotIn('pin_hash',json.dumps(info))
        with server.connect() as c:
            stored=c.execute('SELECT pin_hash FROM event_join_pins WHERE event_id=?',(self.eid,)).fetchone()['pin_hash']
            self.assertNotEqual(stored,'482915');self.assertTrue(server.password_ok('482915',stored))
        self.req('/api/event/join',{'invite':self.ev['invite']},self.other,status=403)
        self.req('/api/event/join',{'invite':self.ev['invite'],'pin':'123456'},self.other,status=403)
        self.req('/api/event/join',{'invite':self.ev['invite'],'pin':'482915'},self.other)
        self.req('/api/help/owner/pin',{'event':self.eid,'remove':True},self.owner,self.proof)
        self.assertFalse(self.req('/api/help/owner/info?event='+self.eid,token=self.owner,proof=self.proof)['pin_enabled'])
    def test_v093_verified_phone_reference_history_mocked_sms(self):
        with patch.dict(os.environ,{'HELP_OTP_MODE':'twilio'}),patch.object(public_help,'send_sms',side_effect=['pending','approved']*3):
            def login(phone):
                d={'key':self.key,'name':'Synthetic visitor','phone':phone,'consent':True,'adult':True}
                cid=self.req('/api/help/public/start',d,status=201)['challenge']
                return self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':'123456'})['token']
            a=login('+919999999991'); ref=self.req('/api/help/public/case',{'key':self.key,'category':'help','zone':'Entry gate'},a,status=201)['id']
            b=login('+919999999991');self.assertEqual(ref,self.req('/api/help/public/cases?key='+self.key,token=b)['cases'][0]['id'])
            c=login('+919999999992');self.assertEqual([],self.req('/api/help/public/cases?key='+self.key,token=c)['cases'])
    def test_v093_organisation_registration(self):
        token=self.req('/api/register',{'name':'Training coordinator','email':'neworg@example.test','password':'StrongPass123','organisation':'Training institution'})['token']
        u=self.req('/api/events',token=token)['user']
        with server.connect() as c:self.assertEqual('Training institution',c.execute('SELECT organisation FROM organisation_profiles WHERE user_id=?',(u['id'],)).fetchone()['organisation'])
    def test_wrong_code_limit(self):
        cid=self.start();bad='000000'
        for i in range(3):self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':bad},status=400)
        self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':self.code},status=429)
    def test_disabled_and_mocked_provider(self):
        d={'key':self.key,'name':'Demo','phone':'+919876543210','consent':True,'adult':True}
        with patch.dict(os.environ,{'HELP_OTP_MODE':'disabled'}):self.req('/api/help/public/start',d,status=503)
        with patch.dict(os.environ,{'HELP_OTP_MODE':'twilio'}),patch.object(public_help,'send_sms',side_effect=['pending','approved']) as provider:
            cid=self.req('/api/help/public/start',d,status=201)['challenge'];self.req('/api/help/public/verify',{'key':self.key,'challenge':cid,'code':'123456'});self.assertEqual(2,provider.call_count)

if __name__=='__main__':unittest.main()

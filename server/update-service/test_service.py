import base64,hashlib,io,json,os,secrets,tempfile,unittest
from pathlib import Path
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import serialization
from service import create_app,API
from publish import envelope,inspect

class TestService(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.key=ec.generate_private_key(ec.SECP256R1())
        public=self.key.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
        os.environ.update(DATA_DIR=self.tmp.name,ADMIN_TOKEN=secrets.token_hex(32),SYNC_TOKEN=secrets.token_hex(32),
                          RELEASE_PUBLIC_KEY=base64.b64encode(public).decode())
        self.http=create_app().test_client()
        self.auth={'Authorization':'Bearer '+os.environ['ADMIN_TOKEN']}
    def test_real_apk(self):
        apk=Path(os.environ.get('TEST_APK','../../app/build/outputs/apk/debug/app-debug.apk'))
        m=inspect(apk,Path(os.environ['BUILD_TOOLS']))
        m.update(notes='本地测试',minCode=0,channel='beta')
        print('Verified APK',m['version'],m['size'],m['sha256'])
        path=API+'/admin/releases'
        def post(env,stream):
            return self.http.post(path,headers=self.auth,data=dict(manifest=json.dumps(env),apk=(stream,'file.apk')))
        env=envelope(m,self.key)
        self.assertEqual(self.http.post(path).status_code,401)
        self.assertEqual(post(dict(env,payload='AAAA'),io.BytesIO(b'bad')).status_code,400)
        self.assertEqual(post(env,io.BytesIO(b'bad')).status_code,422)
        self.assertEqual(post(env,apk.open('rb')).status_code,201)
        latest=API+'/releases/latest'
        self.assertEqual(self.http.get(latest).status_code,404)
        self.assertEqual(self.http.get(latest+'?channel=beta').json,env)
        self.assertEqual(self.http.get(API+'/releases?channel=beta').json,[env])
        version='/'+m['version']
        self.assertEqual(self.http.get(API+'/releases'+version).json,env)
        download=API+'/releases'+version+'/download'
        with self.http.get(download,headers={'Range':'bytes=10-34'}) as r:
            self.assertEqual(r.status_code,206)
            with apk.open('rb') as f: self.assertEqual(r.data,f.read(35)[10:])
        with self.http.get(download) as r: self.assertEqual(hashlib.sha256(r.data).hexdigest(),m['sha256'])
        for flag in (False,True):
            self.assertEqual(self.http.patch(path+version,headers=self.auth,json={'enabled':flag}).status_code,204)
            self.assertEqual(self.http.get(latest+'?channel=beta').status_code,200 if flag else 404)
    def test_sync(self):
        url=API+'/sync'
        self.assertEqual(self.http.get(url,headers=self.auth).status_code,401)
        headers={'Authorization':'Bearer '+os.environ['SYNC_TOKEN'],'X-Revision':'0'}
        self.assertEqual(self.http.put(url,data=b'one',headers=headers).status_code,200)
        self.assertEqual(self.http.put(url,data=b'two',headers=headers).status_code,409)
        self.assertEqual(self.http.get(url,headers=headers).data,b'one')

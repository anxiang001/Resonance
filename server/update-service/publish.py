"""Builds a signed JSON envelope from a verified, already signed APK."""
import argparse,base64,getpass,hashlib,json,os,re,subprocess
from pathlib import Path
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import ec
import requests

def envelope(metadata,key):
    data=json.dumps(metadata,separators=(',',':'),ensure_ascii=False,sort_keys=True).encode()
    sig=key.sign(data,ec.ECDSA(hashes.SHA256()))
    return dict(payload=base64.b64encode(data).decode(),signature=base64.b64encode(sig).decode())

def inspect(apk,tools):
    suffix='.bat' if os.name=='nt' else ''
    def output(args):
        return subprocess.check_output(args,encoding='utf8',errors='replace').strip()
    info=output([str(tools/'aapt'),'dump','badging',str(apk)])
    package,code,version=re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",info).groups()
    sdk=int(re.search(r"sdkVersion:'(\d+)'",info).group(1))
    cert=output([str(tools/('apksigner'+suffix)),'verify','--print-certs',str(apk)])
    sha=re.search('certificate SHA-256 digest: ([a-fA-F0-9]+)',cert).group(1).lower()
    if package!='app.resonance': raise ValueError('Unexpected package')
    with apk.open('rb') as src: digest=hashlib.file_digest(src,'sha256').hexdigest()
    return dict(package=package,version=version,code=int(code),minSdk=sdk,size=apk.stat().st_size,
                sha256=digest,certificate=sha,debug="application-debuggable" in info)

if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('apk',type=Path)
    p.add_argument('notes',type=Path)
    p.add_argument('--channel',choices=['stable','beta'],default='stable')
    p.add_argument('--min-code',type=int,default=0)
    p.add_argument('--upload',action='store_true')
    args=p.parse_args()
    m=inspect(args.apk,Path(os.environ['BUILD_TOOLS']))
    if m.pop('debug'): raise SystemExit('Refusing to publish a debug APK')
    m.update(notes=args.notes.read_text(encoding='utf8'),minCode=args.min_code,channel=args.channel)
    password=os.environ.get('MANIFEST_PASSWORD') or getpass.getpass('Manifest key password: ')
    key=serialization.load_pem_private_key(Path(os.environ['MANIFEST_KEY']).read_bytes(),password.encode())
    env=json.dumps(envelope(m,key))
    args.apk.with_suffix('.json').write_text(env,encoding='utf8')
    if args.upload:
        url=os.environ['RELEASE_URL'].rstrip('/')
        if not url.startswith('https://'): raise ValueError('HTTPS required')
        with args.apk.open('rb') as src:
            response=requests.post(url+'/api/v1/admin/releases',headers={'Authorization':'Bearer '+os.environ['ADMIN_TOKEN']},
                files={'apk':src},data={'manifest':env},timeout=180,allow_redirects=False)
        if response.status_code!=201: raise SystemExit('Publish failed: '+str(response.status_code))
        print(response.json())

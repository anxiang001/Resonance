"""RESONANCE release registry. The server holds a public key only."""
import base64
import hashlib
import hmac
import json
import os
import re
import sqlite3
import tempfile
from contextlib import closing
from pathlib import Path
from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from flask import Flask, request, abort, send_file, jsonify

API = '/api/v1'
MAX = 256 * 1024 * 1024

def create_app():
    root = Path(os.environ.get('DATA_DIR','./data')).resolve()
    root.mkdir(parents=True,exist_ok=True)
    admin = os.environ['ADMIN_TOKEN']
    sync = os.environ.get('SYNC_TOKEN','')
    if len(admin)<32 or (sync and (len(sync)<32 or sync==admin)):
        raise ValueError('Use unique random tokens of at least 32 characters')
    key = serialization.load_der_public_key(base64.b64decode(os.environ['RELEASE_PUBLIC_KEY'],validate=True))
    if not isinstance(key,ec.EllipticCurvePublicKey) or not isinstance(key.curve,ec.SECP256R1):
        raise ValueError('P-256 required')
    app = Flask(__name__)
    app.config['MAX_CONTENT_LENGTH']=MAX+65536
    def db():
        return closing(sqlite3.connect(root/'releases.db',timeout=10))
    with db() as c:
        c.executescript('''
          CREATE TABLE IF NOT EXISTS releases(code INTEGER PRIMARY KEY, version TEXT UNIQUE,
            channel TEXT, digest TEXT, envelope TEXT, enabled INTEGER DEFAULT 1);
          CREATE TABLE IF NOT EXISTS backup(id INTEGER PRIMARY KEY, revision INTEGER, data BLOB);
        ''')
    def auth(secret):
        expected=('Bearer '+secret).encode()
        if not secret or not hmac.compare_digest(request.headers.get('Authorization','').encode(),expected):
            abort(401)
    @app.after_request
    def headers(response):
        response.headers['Cache-Control']='no-store'
        response.headers['X-Content-Type-Options']='nosniff'
        return response
    @app.get(API+'/releases')
    @app.get(API+'/releases/latest')
    def releases():
        channel=request.args.get('channel','stable')
        if channel not in ('stable','beta'): abort(400)
        with db() as c:
            rows=c.execute('SELECT envelope FROM releases WHERE enabled=1 AND channel=? ORDER BY code DESC LIMIT 100',(channel,)).fetchall()
        if request.path.endswith('/latest'):
            if not rows: abort(404)
            return jsonify(json.loads(rows[0][0]))
        return jsonify([json.loads(r[0]) for r in rows])
    @app.get(API+'/releases/<version>')
    @app.get(API+'/releases/<version>/download')
    def release(version):
        with db() as c:
            row=c.execute('SELECT digest,envelope FROM releases WHERE enabled=1 AND version=?',(version,)).fetchone()
        if not row: abort(404)
        if request.path.endswith('/download'):
            return send_file(root/(row[0]+'.apk'),conditional=True,as_attachment=True,
                             download_name='Resonance-'+version+'.apk',mimetype='application/vnd.android.package-archive')
        return jsonify(json.loads(row[1]))
    @app.post(API+'/admin/releases')
    def publish():
        auth(admin)
        try:
            env=json.loads(request.form['manifest'])
            raw=base64.b64decode(env['payload'],validate=True)
            if len(raw)>16000: abort(400)
            key.verify(base64.b64decode(env['signature'],validate=True),raw,ec.ECDSA(hashes.SHA256()))
            m=json.loads(raw)
            if (m['package']!='app.resonance' or m['channel'] not in ['stable','beta'] or
                not re.fullmatch(r'\d+\.\d+\.\d+(?:-beta\d+)?',m['version']) or
                type(m['code'])!=int or not 0<m['code']<2100000000 or
                type(m['minSdk'])!=int or type(m['minCode'])!=int or not 0<=m['minCode']<=m['code'] or
                not isinstance(m['notes'],str) or not 0<m['size']<=MAX or
                not all(re.fullmatch('[a-f0-9]{64}',m[k]) for k in ('certificate','sha256'))): abort(400)
        except (InvalidSignature,KeyError,ValueError,TypeError): abort(400)
        if 'apk' not in request.files: abort(400)
        with tempfile.NamedTemporaryFile(dir=root,delete=False) as f:
            path=Path(f.name)
        try:
            request.files['apk'].save(path)
            with path.open('rb') as src: digest=hashlib.file_digest(src,'sha256').hexdigest()
            if path.stat().st_size!=m['size'] or digest!=m['sha256']: abort(422)
            with db() as c:
                c.execute('BEGIN IMMEDIATE')
                try:
                    c.execute('INSERT INTO releases(code,version,channel,digest,envelope) VALUES (?,?,?,?,?)',
                        (m['code'],m['version'],m['channel'],digest,json.dumps({k:env[k] for k in ('payload','signature')})))
                except sqlite3.IntegrityError: abort(409)
                path.replace(root/(digest+'.apk'))
                c.commit()
            return jsonify(version=m['version'],sha256=digest),201
        finally: path.unlink(missing_ok=True)
    @app.patch(API+'/admin/releases/<version>')
    def toggle(version):
        auth(admin)
        data=request.get_json()
        if not isinstance(data,dict) or type(data.get('enabled'))!=bool: abort(400)
        with db() as c:
            if not c.execute('UPDATE releases SET enabled=? WHERE version=?',(int(data['enabled']),version)).rowcount: abort(404)
            c.commit()
        return '',204
    @app.route(API+'/sync',methods=['GET','PUT'])
    def backup():
        auth(sync)
        with db() as c:
            if request.method=='GET':
                row=c.execute('SELECT revision,data FROM backup WHERE id=1').fetchone()
                if not row: abort(404)
                return row[1],200,{'X-Revision':str(row[0]),'Content-Type':'application/octet-stream'}
            if not request.content_length or request.content_length>16*1024*1024: abort(413)
            blob=request.get_data()
            c.execute('BEGIN IMMEDIATE')
            row=c.execute('SELECT revision FROM backup WHERE id=1').fetchone()
            rev=row[0] if row else 0
            if request.headers.get('X-Revision')!=str(rev): abort(409)
            c.execute('INSERT OR REPLACE INTO backup VALUES(1,?,?)',(rev+1,blob))
            c.commit()
            return jsonify(revision=rev+1)
    return app

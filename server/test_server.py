"""Run with: py server/test_server.py (no packages needed)."""
from server import Handler
from http.server import ThreadingHTTPServer
from threading import Thread
from urllib.request import urlopen, Request
from urllib.error import HTTPError
import json
import uuid

server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
Thread(target=server.serve_forever, daemon=True).start()
base = f'http://127.0.0.1:{server.server_port}'
def call(path, body=None, token=None):
    headers = {'Content-Type':'application/json'}
    if token: headers['Authorization'] = 'Bearer ' + token
    req = Request(base+path, data=json.dumps(body).encode() if body is not None else None, headers=headers)
    try:
        with urlopen(req, timeout=2) as resp: return resp.status, json.load(resp)
    except HTTPError as err: return err.code, json.load(err)
try:
    assert call('/health') == (200, {'status':'ok'})
    status, stations = call('/transformers'); assert status == 200 and len(stations['items']) == 2
    status, readings = call('/readings'); assert status == 200
    rows = readings['items']; loads = [x['actualKva'] / x['ratedKva'] * 100 for x in rows]
    assert all(abs(a-b) < 1e-8 for a,b in zip(loads,[75,110])) and abs(sum(loads)/len(loads)-92.5) < 1e-8
    assert call('/auth/login', {'username':'operator','password':'wrong'})[0] == 401
    assert call('/secure/profile')[0] == 401
    status, op = call('/auth/login', {'username':'operator','password':'Demo2026'}); assert status == 200 and op['role'] == 'operator'
    assert call('/secure/profile', token=op['token'])[0] == 200
    assert call('/secure/admin', token=op['token'])[0] == 403
    status, adm = call('/auth/login', {'username':'admin','password':'Admin2026'}); assert status == 200 and adm['role'] == 'admin'
    assert call('/secure/admin', token=adm['token'])[0] == 200
    assert call('/secure/profile', token='invalid-demo-token')[0] == 401
    p = '/readings?mode=flaky&requestId='+str(uuid.uuid4())
    assert call(p)[0] == 503 and call(p)[0] == 200
    assert call('/readings?mode=503')[0] == 503
    assert call('/readings?mode=404')[0] == 404
    assert call('/readings?mode=badjson')[1]['items'] == 'invalid'
    print('PASS: health, two JSON resources, load/mean, login, 401, 403, admin, invalid token, retry 503->200, 503/404, invalid JSON schema')
finally:
    server.shutdown(); server.server_close()

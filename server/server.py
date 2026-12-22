import json
import secrets
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit, parse_qs
from threading import Lock

STATIONS = [dict(id=1, name='ТР-01', location='Підстанція А'), dict(id=2, name='ТР-02', location='Підстанція Б')]
READINGS = [dict(id=101, transformerId=1, ratedKva=1000, actualKva=750, temperature=65, date='2026-12-16'),
            dict(id=102, transformerId=2, ratedKva=1000, actualKva=1100, temperature=90, date='2026-12-16')]
USERS = {'operator': ('Demo2026', 'operator'), 'admin': ('Admin2026', 'admin')}
TOKENS, ATTEMPTS = {}, set()
LOCK = Lock()

class Handler(BaseHTTPRequestHandler):
    def reply(self, status, value):
        raw = json.dumps(value, ensure_ascii=False).encode('utf-8')
        self.send_response(status)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(raw)))
        self.end_headers()
        try: self.wfile.write(raw)
        except (BrokenPipeError, ConnectionResetError): pass

    def role(self):
        token = self.headers.get('Authorization', '').removeprefix('Bearer ')
        with LOCK: session = TOKENS.get(token)
        return session[0] if session and session[1] > time.time() else None

    def do_POST(self):
        if self.path != '/auth/login': return self.reply(404, {'error':'Not found'})
        try:
            n = int(self.headers.get('Content-Length', '0'))
            if not 0 < n <= 4096: raise ValueError()
            body = json.loads(self.rfile.read(n))
            user, password = body.get('username'), body.get('password')
            if not isinstance(user, str) or not isinstance(password, str): raise ValueError()
        except (ValueError, TypeError, AttributeError): return self.reply(400, {'error':'Invalid JSON'})
        account = USERS.get(user)
        if not account or password != account[0]: return self.reply(401, {'error':'Invalid credentials'})
        role = account[1]
        token = role + '.' + secrets.token_urlsafe(24)
        expires = int(time.time()) + 1800
        with LOCK: TOKENS[token] = (role, expires)
        self.reply(200, dict(token=token, role=role, expiresAt=expires))

    def do_GET(self):
        url = urlsplit(self.path); path = url.path; q = parse_qs(url.query)
        if path == '/health': return self.reply(200, {'status':'ok'})
        if path == '/transformers': return self.reply(200, {'items': STATIONS})
        if path == '/readings':
            mode = q.get('mode', ['normal'])[0]
            if mode == 'flaky':
                request = q.get('requestId', [''])[0]
                with LOCK:
                    first = request not in ATTEMPTS
                    if first: ATTEMPTS.add(request)
                if first: return self.reply(503, {'error':'Temporary failure'})
            if mode == '503': return self.reply(503, {'error':'Unavailable'})
            if mode == '404': return self.reply(404, {'error':'Not found'})
            if mode == 'badjson': return self.reply(200, {'items':'invalid'})
            if mode == 'timeout': time.sleep(5)
            return self.reply(200, {'items': READINGS})
        if path in ('/secure/profile', '/secure/admin'):
            role = self.role()
            if not role: return self.reply(401, {'error':'Missing or expired token'})
            if path.endswith('admin') and role != 'admin': return self.reply(403, {'error':'Forbidden'})
            return self.reply(200, {'message': 'Адміністративний звіт: 2 трансформатори, 1 попередження' if path.endswith('admin') else 'Захищений профіль: ' + role})
        self.reply(404, {'error':'Not found'})

if __name__ == '__main__':
    print('Transformer API: http://127.0.0.1:8765/health', flush=True)
    ThreadingHTTPServer(('127.0.0.1', 8765), Handler).serve_forever()

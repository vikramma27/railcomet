"""A server for the test of the closed app. It answers like Railcomet's own, goes by the phone's clock, and hands out the posts put into its folder."""
import datetime, hashlib, http.server, json, os, sys, time
DIR = sys.argv[1]; IST = datetime.timezone(datetime.timedelta(hours=5, minutes=30))
def now(): return datetime.datetime.fromtimestamp(time.time() + float(open(DIR + '/ahead').read()), IST).replace(microsecond=0)
SRC = {'id': 'gmsr-x', 'name': 'GM Southern Railway on X', 'label': 'official', 'url': 'https://x.com/GMSRailway'}
def event(name):
    text = open(f'{DIR}/{name}', encoding='utf-8').read(); at = datetime.datetime.fromtimestamp(os.path.getmtime(f'{DIR}/{name}'), IST) + datetime.timedelta(seconds=float(open(DIR + '/ahead').read()) - 60)
    return {'id': hashlib.sha256(name.encode()).hexdigest(), 'kind': 'notice', 'trainNo': None, 'trainName': None, 'dates': [], 'from': None, 'to': None, 'skips': [], 'delayMin': None, 'newTime': None, 'text': '', 'original': text, 'source': SRC, 'otherSources': [], 'publishedAt': at.isoformat(), 'fetchedAt': at.isoformat(), 'replaces': None, 'parsed': False}
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        t = now(); path = self.path.split('?')[0]; since = int((self.path.split('since=') + ['0'])[1].split('&')[0] or 0); posts = sorted(n for n in os.listdir(DIR) if n.endswith('.txt'))
        if path == '/v1/events': code, d = 200, {'events': [event(n) for n in posts[since:]], 'cursor': str(len(posts)), 'looked': t.isoformat(), 'posts': t.isoformat()}
        else: code, d = 404, None
        b = json.dumps({'ok': True, 'serverTime': t.isoformat(), 'source': None, 'fetchedAt': t.isoformat(), 'data': d} if d else {'ok': False, 'serverTime': t.isoformat(), 'error': 'not_found', 'message': 'No answer for this one.'}).encode()
        self.send_response(code); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b); print(t.isoformat(), self.path, code, flush=True)
    do_POST = do_GET
    def log_message(self, *a): pass
http.server.ThreadingHTTPServer(('127.0.0.1', 8099), H).serve_forever()

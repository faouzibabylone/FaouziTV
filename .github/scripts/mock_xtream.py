#!/usr/bin/env python3
"""Faux serveur Xtream Codes pour le test sur émulateur (aucune vraie chaîne, aucun identifiant réel).

Usage : mock_xtream.py <dossier_medias> <port>
Identifiants acceptés : u / p. Les flux sont des fichiers générés par ffmpeg (mire + bip).
"""
import base64, json, os, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

MEDIA, PORT = sys.argv[1], int(sys.argv[2])
NOW = int(time.time())

LIVE_CATS = [{"category_id": "1", "category_name": "FR| TNT", "parent_id": 0},
             {"category_id": "2", "category_name": "FR| INFO", "parent_id": 0}]
LIVE = [
    {"num": 1, "name": "TF1", "stream_id": 1, "category_id": "1", "epg_channel_id": "tf1.fr", "stream_icon": ""},
    {"num": 2, "name": "FRANCE 2", "stream_id": 2, "category_id": "1", "epg_channel_id": "france2.fr", "stream_icon": ""},
    {"num": 6, "name": "M6", "stream_id": 3, "category_id": "1", "epg_channel_id": None, "stream_icon": None},
    {"num": 15, "name": "BFM TV", "stream_id": 4, "category_id": "2", "epg_channel_id": "", "stream_icon": ""},
]
VOD_CATS = [{"category_id": "10", "category_name": "FR| ACTION"}, {"category_id": "11", "category_name": "FR| COMEDIE"}]
VOD = [
    {"num": i, "name": f"Film test {i} (2024)", "stream_id": 100 + i, "category_id": "10" if i % 2 else "11",
     "added": str(NOW - i * 3600), "rating": "7.1", "container_extension": "mp4", "genre": "Action",
     "stream_icon": f"http://10.0.2.2:{PORT}/img/m{i}.jpg"}
    for i in range(1, 13)
]
SERIES_CATS = [{"category_id": "20", "category_name": "FR| SERIES"}]
SERIES = [
    {"num": i, "name": f"Série test {i}", "series_id": 200 + i, "category_id": "20", "cover": f"http://10.0.2.2:{PORT}/img/s{i}.jpg",
     "last_modified": str(NOW - i * 7200), "rating": "8", "plot": "Une série de test.", "genre": "Drame"}
    for i in range(1, 7)
]


def b64(s):
    return base64.b64encode(s.encode()).decode()


def epg(stream_id):
    start = NOW - NOW % 3600
    return {"epg_listings": [
        {"title": b64(f"Programme {k + 1}"), "description": b64("Description de test"),
         "start_timestamp": str(start + k * 3600), "stop_timestamp": str(start + (k + 1) * 3600)}
        for k in range(4)]}


def api(q):
    if q.get("username") != "u" or q.get("password") != "p":
        return {"user_info": {"auth": 0}}
    a = q.get("action", "")
    if a == "":
        return {"user_info": {"auth": 1, "status": "Active", "exp_date": str(NOW + 90 * 86400)},
                "server_info": {"url": "10.0.2.2", "port": str(PORT)}}
    if a == "get_live_categories": return LIVE_CATS
    if a == "get_live_streams": return LIVE
    if a == "get_vod_categories": return VOD_CATS
    if a == "get_vod_streams": return VOD
    if a == "get_series_categories": return SERIES_CATS
    if a == "get_series": return SERIES
    if a == "get_short_epg": return epg(q.get("stream_id"))
    if a == "get_vod_info":
        return {"info": {"plot": "Un film de test.", "genre": "Action", "releasedate": "2024-01-01",
                         "duration": "00:01:00", "rating": "7.1", "cast": "", "director": ""},
                "movie_data": {"stream_id": q.get("vod_id"), "container_extension": "mp4"}}
    if a == "get_series_info":
        eps = {"1": [{"id": str(9000 + e), "episode_num": e, "season": 1, "title": f"Épisode {e}",
                      "container_extension": "mp4", "info": {"duration_secs": 60, "plot": "Test"}} for e in range(1, 4)]}
        return {"info": {"plot": "Une série de test.", "genre": "Drame", "releaseDate": "2023"}, "episodes": eps}
    return []


class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stdout.write("%s %s\n" % (time.strftime("%H:%M:%S"), fmt % args)); sys.stdout.flush()

    def send(self, code, body, ctype):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        u = urlparse(self.path)
        if u.path.endswith("/player_api.php"):
            q = {k: v[0] for k, v in parse_qs(u.query).items()}
            return self.send(200, json.dumps(api(q)).encode(), "application/json")
        if u.path.startswith("/img/"):
            return self.file(os.path.join(MEDIA, "poster.jpg"), "image/jpeg")
        parts = u.path.strip("/").split("/")
        # /live/u/p/1.ts, /movie/u/p/101.mp4, /series/u/p/9001.mp4
        if len(parts) == 4 and parts[0] in ("live", "movie", "series") and parts[1:3] == ["u", "p"]:
            sid, ext = os.path.splitext(parts[3])
            if parts[0] == "live":
                name = f"{sid}.ts" if ext == ".ts" else None
            else:
                name = "movie.mp4"
            path = os.path.join(MEDIA, name) if name else None
            if path and os.path.exists(path):
                return self.file(path, "video/mp2t" if ext == ".ts" else "video/mp4")
        self.send(404, b"not found", "text/plain")

    def file(self, path, ctype):
        size = os.path.getsize(path)
        start, end = 0, size - 1
        rng = self.headers.get("Range")
        if rng and rng.startswith("bytes="):
            a, _, b = rng[6:].partition("-")
            start = int(a) if a else 0
            end = int(b) if b else size - 1
            self.send_response(206)
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        else:
            self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        with open(path, "rb") as f:
            f.seek(start)
            left = end - start + 1
            try:
                while left > 0:
                    chunk = f.read(min(65536, left))
                    if not chunk: break
                    self.wfile.write(chunk); left -= len(chunk)
            except (BrokenPipeError, ConnectionResetError):
                pass


ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()

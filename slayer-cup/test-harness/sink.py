#!/usr/bin/env python3
"""Local webhook sink for IT-19: python3 sink.py <bind-host> <port> [outfile]. Stores each POST as one JSON line."""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer

host, port = sys.argv[1], int(sys.argv[2])
out = sys.argv[3] if len(sys.argv) > 3 else 'sink.jsonl'

class H(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get('Content-Length', 0))).decode('utf-8', 'replace')
        with open(out, 'a') as f:
            f.write(json.dumps({'path': self.path, 'content_type': self.headers.get('Content-Type'), 'body': body}) + '\n')
        self.send_response(204)
        self.end_headers()

    def log_message(self, *a):
        pass

HTTPServer((host, port), H).serve_forever()

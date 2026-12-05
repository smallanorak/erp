"""把 lite-erp-web/dist 跑起来，并把 /api 代理到后端。

用途：验证"用户真正拿到的那份产物"，而不是 vite dev 的即时编译结果——
按需引入最容易翻车的地方就是构建后组件/样式没进来，dev 环境下看不出来。

    python scripts/preview_server.py --port 4180 --backend http://127.0.0.1:8088
"""
import argparse
import http.server
import os
import socketserver
import sys
import urllib.error
import urllib.request

DIST = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "lite-erp-web", "dist")


def make_handler(backend):
    class Handler(http.server.SimpleHTTPRequestHandler):
        def __init__(self, *args, **kwargs):
            super().__init__(*args, directory=DIST, **kwargs)

        def log_message(self, fmt, *args):
            pass

        def _proxy(self):
            url = backend + self.path
            length = int(self.headers.get("Content-Length") or 0)
            body = self.rfile.read(length) if length else None
            req = urllib.request.Request(url, data=body, method=self.command)
            # Origin 不透传：预览服务器对浏览器就是同源服务端，真实部署由 nginx 承担同一角色。
            # 透传会让后端按跨域处理，POST 因 Origin 不在白名单被 CORS 过滤器拒成 403。
            for k, v in self.headers.items():
                if k.lower() not in ("host", "content-length", "accept-encoding", "origin", "referer"):
                    req.add_header(k, v)
            try:
                with urllib.request.urlopen(req, timeout=600) as resp:
                    payload = resp.read()
                    self.send_response(resp.status)
                    for k, v in resp.headers.items():
                        if k.lower() not in ("transfer-encoding", "content-length", "connection"):
                            self.send_header(k, v)
                    self.send_header("Content-Length", str(len(payload)))
                    self.end_headers()
                    self.wfile.write(payload)
            except urllib.error.HTTPError as e:
                payload = e.read()
                self.send_response(e.code)
                self.send_header("Content-Type", e.headers.get("Content-Type", "application/json"))
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

        def do_GET(self):
            if self.path.startswith("/api/"):
                return self._proxy()
            # 单页应用：非静态资源一律回 index.html
            path = os.path.join(DIST, self.path.lstrip("/").split("?")[0])
            if self.path != "/" and not os.path.isfile(path):
                self.path = "/index.html"
            return super().do_GET()

        def do_POST(self):
            return self._proxy()

        def do_PUT(self):
            return self._proxy()

        def do_DELETE(self):
            return self._proxy()

    return Handler


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=4180)
    ap.add_argument("--backend", default="http://127.0.0.1:8088")
    args = ap.parse_args()
    if not os.path.isdir(DIST):
        print("找不到 lite-erp-web/dist，先跑 npm run build")
        return 1
    socketserver.TCPServer.allow_reuse_address = True
    with socketserver.ThreadingTCPServer(("127.0.0.1", args.port), make_handler(args.backend)) as httpd:
        print(f"dist 预览: http://127.0.0.1:{args.port}  (/api -> {args.backend})")
        sys.stdout.flush()
        httpd.serve_forever()


if __name__ == "__main__":
    sys.exit(main())
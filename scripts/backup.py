#!/usr/bin/env python3
"""LiteERP 一键备份：登录 → 调管理员备份接口 → 落盘 → 打印行数。

用法：
    python scripts/backup.py                       # 默认 admin/admin123 @ 127.0.0.1:8088
    python scripts/backup.py --out D:\\backups      # 指定输出目录
    python scripts/backup.py --tenant demo --password xxx

为什么要单独一个脚本而不是只做界面按钮：
出事时人已经慌了，`python scripts/backup.py` 比"打开浏览器、找菜单、点保存"可靠得多，
而且可以塞进 cron / 计划任务。
"""
import argparse
import io
import json
import os
import sys
import urllib.error
import urllib.request
import zipfile
from datetime import datetime

sys.stdout.reconfigure(encoding="utf-8")


def post_json(url, payload):
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base-url", default=os.environ.get("BASE_URL", "http://127.0.0.1:8088"))
    ap.add_argument("--username", default=os.environ.get("LITEERP_USER", "admin"))
    ap.add_argument("--password", default=os.environ.get("LITEERP_PASSWORD", "admin123"))
    ap.add_argument("--tenant", default=os.environ.get("LITEERP_TENANT", ""))
    ap.add_argument("--out", default="backups")
    args = ap.parse_args()

    base = args.base_url.rstrip("/")
    login_body = {"username": args.username, "password": args.password}
    if args.tenant:
        login_body["tenantCode"] = args.tenant
    try:
        login = post_json(base + "/api/auth/login", login_body)
    except urllib.error.HTTPError as e:
        print(f"登录请求失败：HTTP {e.code}")
        return 1
    if login.get("code") != 0:
        print(f"登录失败：{login.get('msg')}")
        return 1
    token = login["data"]["token"]
    if not (login["data"].get("user") or {}).get("admin"):
        print("当前账号不是管理员，备份接口只对管理员开放")
        return 1

    req = urllib.request.Request(base + "/api/system/backup", headers={"Authorization": "Bearer " + token})
    try:
        with urllib.request.urlopen(req, timeout=600) as resp:
            blob = resp.read()
            disposition = resp.headers.get("Content-Disposition", "")
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        print(f"备份失败：HTTP {e.code} {body[:200]}")
        return 1

    name = f"liteerp-backup-{datetime.now():%Y%m%d-%H%M%S}.zip"
    if 'filename="' in disposition:
        name = disposition.split('filename="')[1].split('"')[0]

    os.makedirs(args.out, exist_ok=True)
    path = os.path.join(args.out, name)
    with open(path, "wb") as f:
        f.write(blob)

    try:
        with zipfile.ZipFile(io.BytesIO(blob)) as z:
            manifest = json.loads(z.read("manifest.json").decode("utf-8"))
            entries = z.namelist()
    except Exception as e:
        print(f"备份包校验失败（不是合法 zip）：{e}")
        return 1

    print(f"已保存 {path}  ({len(blob) / 1024:.1f} KB)")
    print(f"包内文件：{', '.join(entries)}")
    print(f"结构版本：{manifest.get('schemaVersion')}  生成时间：{manifest.get('createdAt')}")
    counts = manifest.get("rowCounts") or {}
    if counts:
        print("行数快照：")
        for k, v in counts.items():
            print(f"  {k:<16} {v}")
    print("恢复：python scripts/restore.py --file %s" % path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
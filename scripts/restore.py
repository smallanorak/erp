#!/usr/bin/env python3
"""LiteERP 一键恢复：把备份包里的库文件放回 data 目录。

用法：
    python scripts/restore.py --file backups/liteerp-backup-20261205-140000.zip
    python scripts/restore.py --file xxx.zip --data-dir D:\\workspaces\\liteerp\\data --yes

前提：**先停服务**。H2 文件库被进程占着时覆盖会失败（或被进程内存里的旧数据写回去），
所以脚本会先探测端口，占用中直接拒绝执行——宁可让人多敲一条命令，也不要恢复出一半。
"""
import argparse
import io
import json
import os
import shutil
import socket
import sys
import zipfile
from datetime import datetime

sys.stdout.reconfigure(encoding="utf-8")


def port_in_use(host, port):
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.settimeout(0.5)
        return s.connect_ex((host, port)) == 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--file", required=True)
    ap.add_argument("--data-dir", default="data")
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=8088)
    ap.add_argument("--yes", action="store_true", help="跳过确认")
    args = ap.parse_args()

    if not os.path.isfile(args.file):
        print(f"找不到备份文件：{args.file}")
        return 1
    if port_in_use(args.host, args.port):
        print(f"端口 {args.port} 仍在监听：请先停掉 LiteERP 再恢复（H2 文件库不允许热覆盖）")
        return 1

    with zipfile.ZipFile(args.file) as z:
        if "manifest.json" not in z.namelist():
            print("备份包里没有 manifest.json，不是 LiteERP 备份")
            return 1
        manifest = json.loads(z.read("manifest.json").decode("utf-8"))
        payload = "database.zip" if "database.zip" in z.namelist() else "database.sql"

        print(f"备份结构版本 {manifest.get('schemaVersion')}，生成于 {manifest.get('createdAt')}")
        counts = manifest.get("rowCounts") or {}
        for k, v in counts.items():
            print(f"  {k:<16} {v}")

        if not args.yes:
            ans = input(f"\n确认用该备份覆盖 {os.path.abspath(args.data_dir)} ？(yes/no) ").strip().lower()
            if ans not in ("yes", "y"):
                print("已取消")
                return 1

        if payload == "database.sql":
            out = os.path.join(os.path.dirname(os.path.abspath(args.file)), "restore.sql")
            with open(out, "wb") as f:
                f.write(z.read(payload))
            print(f"MySQL 备份已导出到 {out}")
            print("恢复：mysql -h <host> -u <user> -p <db> < %s" % out)
            return 0

        # 先把旧库挪走，而不是直接删：恢复错了还能退回来
        if os.path.isdir(args.data_dir):
            aside = f"{args.data_dir}.before-restore-{datetime.now():%Y%m%d-%H%M%S}"
            shutil.move(args.data_dir, aside)
            print(f"旧数据已移到 {aside}")
        os.makedirs(args.data_dir, exist_ok=True)

        inner = zipfile.ZipFile(io.BytesIO(z.read(payload)))
        inner.extractall(args.data_dir)
        print(f"已恢复 {len(inner.namelist())} 个文件到 {os.path.abspath(args.data_dir)}")
        for n in inner.namelist():
            print(f"  {n}")

    print("\n下一步：启动服务，再跑 python scripts/smoke_test.py 确认全绿")
    return 0


if __name__ == "__main__":
    sys.exit(main())
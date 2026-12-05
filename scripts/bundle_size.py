"""构建产物首屏口径：入口 JS + 预加载 vendor + 首屏 CSS 的 gzip 合计。

用在 CI/发版前自查：审查报告要求首屏 gzip < 150 KB，没有量化脚本就只能靠感觉。
"""
import gzip
import os
import re
import sys

root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "lite-erp-web", "dist")
html = open(os.path.join(root, "index.html"), encoding="utf-8").read()

entry = re.search(r'src="(/assets/[^"]+)"', html).group(1)
css = re.search(r'href="(/assets/[^"]+\.css)"', html).group(1)
preloads = re.findall(r'modulepreload[^>]+href="([^"]+)"', html)

total = 0.0
print(f"{'文件':<34}{'原始':>10}{'gzip':>10}")
for asset in [entry] + preloads + [css]:
    path = os.path.join(root, asset.lstrip("/").replace("/", os.sep))
    raw = open(path, "rb").read()
    gz = len(gzip.compress(raw, 9))
    total += gz
    print(f"{os.path.basename(path):<34}{len(raw) / 1024:>8.1f}KB{gz / 1024:>8.1f}KB")

print(f"\n首屏合计 gzip = {total / 1024:.1f} KB（目标 < 150 KB）")
sys.exit(0 if total / 1024 < 150 else 1)
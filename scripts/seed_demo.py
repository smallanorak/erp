#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
LiteERP 样例数据脚本（幂等，可重复执行）。

用途：
    命令行灌一套和首启向导「导入样例数据」完全一致的样例，方便开发、回归和截图。
    向导里点按钮走的是后端 /api/system/sample/import，内容与本脚本同一套：
    3 个客户、5 个物料、2 张单据（1 张采购入库 + 1 张销售出库）。

注意：
    本脚本内置 admin / admin123，只对应 dev 默认口令，仅限本地开发与回归环境；
    严禁对生产账套执行——生产应使用 LITEERP_ADMIN_PASSWORD 设置的口令并先改密。

用法：
    BASE_URL=http://127.0.0.1:8088 python3 scripts/seed_demo.py

设计取舍：
    1. 只用标准库，和 smoke_test.py 一样不引入依赖；
    2. 主数据按 code 查重，已经存在就复用，因此可以反复跑；
    3. 单据不查重，重复执行会多出历史单据——需要干净账套请先删库或恢复空备份。
"""

import json
import os
import sys
import urllib.error
import urllib.request
from datetime import date, timedelta

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:8080").rstrip("/")
TODAY = date.today().isoformat()
NEAR_EXPIRY_PRODUCTION = (date.today() - timedelta(days=700)).isoformat()


def call(method, path, body=None, token=None):
    url = BASE + path
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    headers = {"Accept": "application/json"}
    if data:
        headers["Content-Type"] = "application/json; charset=utf-8"
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            text = resp.read().decode("utf-8")
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")
        raise SystemExit(f"{method} {path} -> HTTP {e.code}: {detail}")
    except urllib.error.URLError as e:
        raise SystemExit(f"{method} {path} 连接失败：{e.reason}（服务是否已启动？）")


def ok(method, path, body=None, token=None):
    res = call(method, path, body, token)
    if res.get("code") != 0:
        raise SystemExit(f"{method} {path} 失败：{json.dumps(res, ensure_ascii=False)}")
    return res.get("data")


def find_one(path, code, token):
    """按编码在列表接口里找已有主数据，找到就返回 id。"""
    try:
        page = ok("GET", f"{path}?page=1&size=200&keyword={code}", None, token)
    except SystemExit:
        return None
    if isinstance(page, dict):
        rows = page.get("records") or page.get("list") or []
    else:
        rows = page or []
    for row in rows:
        if row.get("code") == code:
            return row.get("id")
    return None


def main():
    print(f"LiteERP 样例数据 · {BASE}\n")
    token = ok("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})["token"]

    # ---------- 计量单位 ----------
    units = {}
    for code, name in [("PCS", "个"), ("SET", "台")]:
        uid = find_one("/api/md/units", code, token) or ok(
            "POST", "/api/md/units", {"code": code, "name": name}, token)
        units[code] = uid
    print(f"  计量单位 {len(units)} 个就绪")

    # ---------- 仓库 ----------
    wh_code, wh_name = "WH01", "主仓"
    warehouse = find_one("/api/md/warehouses", wh_code, token) or ok(
        "POST", "/api/md/warehouses", {"code": wh_code, "name": wh_name, "status": 1}, token)
    wh = {wh_code: warehouse}
    print("  仓库 1 个就绪")

    # ---------- 物料 ----------
    # batch=1 表示启用批次管理；shelf 为保质期天数，0 表示不管效期（阀门、法兰这类金属件）
    materials = [
        ("V-001", "铜球阀 DN25", "个", "PCS", 45, 78, 70, 1, 0),
        ("V-002", "不锈钢法兰 DN50", "个", "PCS", 28, 52, 48, 1, 0),
        ("V-004", "O 型密封圈 φ50", "个", "PCS", 1.2, 3.5, 0, 1, 730),
        ("V-005", "压力表 0-1.6MPa", "台", "SET", 65, 120, 0, 0, 0),
        ("V-006", "电动蝶阀 DN80", "台", "SET", 320, 560, 0, 1, 0),
    ]
    mat = {}
    for code, name, unit_name, unit_code, buy, sell, floor, batch, shelf in materials:
        existing = find_one("/api/md/materials", code, token)
        if existing:
            mat[code] = existing
            continue
        mat[code] = ok("POST", "/api/md/materials", {
            "code": code, "name": name, "spec": "标准",
            "unitId": units[unit_code], "unitName": unit_name,
            "purchasePrice": buy, "salePrice": sell, "minPrice": floor, "taxRate": 13,
            "safetyStock": 20, "batchManaged": batch, "shelfLifeDays": shelf, "status": 1,
        }, token)
    print(f"  物料 {len(mat)} 个就绪（3 个启用批次管理，1 个有 730 天保质期）")

    # ---------- 供应商 / 客户 ----------
    sup = {}
    for code, name in [("SUP-001", "宁波恒达阀业有限公司")]:
        sup[code] = find_one("/api/md/suppliers", code, token) or ok(
            "POST", "/api/md/suppliers", {"code": code, "name": name}, token)
    cus = {}
    for code, name, credit in [("CUS-001", "青岛海川机械有限公司", 200000),
                               ("CUS-002", "烟台精工装备", 100000),
                               ("CUS-003", "潍坊流体设备", 50000)]:
        cus[code] = find_one("/api/md/customers", code, token) or ok(
            "POST", "/api/md/customers", {"code": code, "name": name, "creditLimit": credit}, token)
    print(f"  供应商 {len(sup)} 家、客户 {len(cus)} 家就绪")

    # ---------- 单据 1：采购下单 → 入库 ----------
    purchase_items = [
        ("V-001", 200, 45, "BV001-01", None),
        ("V-002", 150, 28, "BV002-01", None),
        # 故意做成临期：生产日期一年十个月前 + 730 天保质期 ≈ 还剩 30 天
        ("V-004", 2000, 1.2, "B2401-C09", NEAR_EXPIRY_PRODUCTION),
        ("V-005", 80, 65, None, None),
        ("V-006", 40, 320, "BV006-01", None),
    ]
    order_id = ok("POST", "/api/pur/orders", {
        "supplierId": sup["SUP-001"], "orderDate": TODAY, "warehouseId": wh["WH01"],
        "remark": "首次使用导入的样例单据",
        "items": [{"materialId": mat[c], "qty": q, "price": p} for c, q, p, _, _ in purchase_items],
    }, token)
    ok("POST", f"/api/pur/orders/{order_id}/confirm", None, token)
    detail = ok("GET", f"/api/pur/orders/{order_id}", None, token)
    receipt_items = []
    for row, (c, q, p, batch_no, production) in zip(detail.get("items") or [], purchase_items):
        line = {"orderItemId": row["id"], "materialId": mat[c], "qty": q, "price": p}
        if batch_no:
            line["batchNo"] = batch_no
        if production:
            line["productionDate"] = production
        receipt_items.append(line)
    receipt_id = ok("POST", "/api/pur/receipts", {
        "orderId": order_id, "warehouseId": wh["WH01"], "receiptDate": TODAY,
        "items": receipt_items,
    }, token)
    ok("POST", f"/api/pur/receipts/{receipt_id}/confirm", None, token)
    print("  单据 1/2：采购入库 1 单（库存已增加，含 1 个临期批次 B2401-C09）")

    # ---------- 单据 2：销售下单 → 出库 ----------
    sale_items = [("V-001", 60, 78, "BV001-01"),
                  ("V-002", 40, 52, "BV002-01"),
                  ("V-005", 10, 120, None)]
    order_id = ok("POST", "/api/sal/orders", {
        "customerId": cus["CUS-001"], "orderDate": TODAY, "warehouseId": wh["WH01"],
        "remark": "首次使用导入的样例单据",
        "items": [{"materialId": mat[c], "qty": q, "price": p} for c, q, p, _ in sale_items],
    }, token)
    ok("POST", f"/api/sal/orders/{order_id}/confirm", None, token)
    detail = ok("GET", f"/api/sal/orders/{order_id}", None, token)
    shipment_items = []
    for row, (c, q, p, batch_no) in zip(detail.get("items") or [], sale_items):
        line = {"orderItemId": row["id"], "materialId": mat[c], "qty": q, "price": p}
        if batch_no:
            line["batchNo"] = batch_no
        shipment_items.append(line)
    shipment_id = ok("POST", "/api/sal/shipments", {
        "orderId": order_id, "warehouseId": wh["WH01"], "shipmentDate": TODAY,
        "items": shipment_items,
    }, token)
    ok("POST", f"/api/sal/shipments/{shipment_id}/confirm", None, token)
    print("  单据 2/2：销售出库 1 单（库存扣减、应收已生成，毛利可在「经营报表」看）")

    # ---------- 收尾统计 ----------
    overview = ok("GET", "/api/fin/reports/overview", None, token)
    print("\n数据就绪，看板当前值：")
    for key, label in [("salesAmount", "本月销售额"), ("grossProfit", "毛利"),
                       ("receivable", "应收"), ("payable", "应付"),
                       ("stockAmount", "库存金额")]:
        print(f"  {label}: {overview.get(key)}")
    print("\n登录：admin / admin123　后台：/#/dashboard　移动端：/#/m")


if __name__ == "__main__":
    sys.exit(main())
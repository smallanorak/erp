#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
LiteERP 演示数据脚本（幂等，可重复执行）。

用途：
    新装一套 LiteERP 后跑一遍，界面上就有"像真公司在用"的数据，
    方便给老板/客户演示，也方便截图和写 README。

覆盖：计量单位 → 物料（含批次与保质期）→ 仓库 → 供应商/客户
      → 采购订单/入库（含一个刻意做成临期的批次）→ 销售订单/出库
      → 采购退货 → 仓库调拨 → 发票台账

用法：
    BASE_URL=http://127.0.0.1:8088 python3 scripts/seed_demo.py

设计取舍：
    1. 只用标准库，和 smoke_test.py 一样不引入依赖；
    2. 按 code 查重，已经存在就复用，因此可以反复跑；
    3. 单据不做查重——演示数据里多几张历史单据不是问题，反而更像真实场景。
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
    rows = page.get("records") or page.get("list") or [] if isinstance(page, dict) else (page or [])
    for row in rows:
        if row.get("code") == code:
            return row.get("id")
    return None


def main():
    print(f"LiteERP 演示数据 · {BASE}\n")
    token = ok("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})["token"]

    # ---------- 计量单位 ----------
    units = {}
    for code, name in [("PCS", "个"), ("M", "米"), ("SET", "台")]:
        uid = find_one("/api/md/units", code, token) or ok(
            "POST", "/api/md/units", {"code": code, "name": name}, token)
        units[code] = uid
    print(f"  计量单位 {len(units)} 个就绪")

    # ---------- 仓库 ----------
    wh = {}
    for code, name in [("WH01", "青岛中心仓"), ("WH02", "崂山分仓")]:
        wh[code] = find_one("/api/md/warehouses", code, token) or ok(
            "POST", "/api/md/warehouses", {"code": code, "name": name, "status": 1}, token)
    print("  仓库 2 个就绪")

    # ---------- 物料 ----------
    # batch=1 表示启用批次管理；shelf 为保质期天数，0 表示不管效期（阀门、法兰这类金属件）
    materials = [
        ("V-001", "铜球阀 DN25", "个", "PCS", 45, 78, 1, 0),
        ("V-002", "不锈钢法兰 DN50", "个", "PCS", 28, 52, 1, 0),
        ("V-003", "PVC 排水管 DN110", "米", "M", 12, 22, 0, 0),
        ("V-004", "O 型密封圈 φ50", "个", "PCS", 1.2, 3.5, 1, 730),
        ("V-005", "压力表 0-1.6MPa", "台", "SET", 65, 120, 0, 0),
        ("V-006", "电动蝶阀 DN80", "台", "SET", 320, 560, 1, 0),
    ]
    mat = {}
    for code, name, unit_name, unit_code, buy, sell, batch, shelf in materials:
        existing = find_one("/api/md/materials", code, token)
        if existing:
            mat[code] = existing
            continue
        mat[code] = ok("POST", "/api/md/materials", {
            "code": code, "name": name, "spec": "标准",
            "unitId": units[unit_code], "unitName": unit_name,
            "purchasePrice": buy, "salePrice": sell, "taxRate": 13,
            "safetyStock": 20, "batchManaged": batch, "shelfLifeDays": shelf, "status": 1,
        }, token)
    print(f"  物料 {len(mat)} 个就绪（其中 3 个启用批次管理，1 个有 730 天保质期）")

    # ---------- 供应商 / 客户 ----------
    sup = {}
    for code, name in [("SUP-001", "宁波恒达阀业有限公司"), ("SUP-002", "温州泵阀集团")]:
        sup[code] = find_one("/api/md/suppliers", code, token) or ok(
            "POST", "/api/md/suppliers", {"code": code, "name": name}, token)
    cus = {}
    for code, name in [("CUS-001", "青岛海川机械有限公司"),
                       ("CUS-002", "烟台精工装备"),
                       ("CUS-003", "潍坊流体设备")]:
        cus[code] = find_one("/api/md/customers", code, token) or ok(
            "POST", "/api/md/customers", {"code": code, "name": name}, token)
    print("  供应商 2 家、客户 3 家就绪")

    # ---------- 采购：下单 → 收货 ----------
    def purchase(supplier, items):
        """items: [(物料编码, 数量, 单价, 批次号, 生产日期)]"""
        order_id = ok("POST", "/api/pur/orders", {
            "supplierId": sup[supplier], "orderDate": TODAY, "warehouseId": wh["WH01"],
            "items": [{"materialId": mat[c], "qty": q, "price": p} for c, q, p, _, _ in items],
        }, token)
        ok("POST", f"/api/pur/orders/{order_id}/confirm", None, token)
        detail = ok("GET", f"/api/pur/orders/{order_id}", None, token)
        order_items = detail.get("items") or []
        receipt_items = []
        for row, (c, q, p, batch_no, production) in zip(order_items, items):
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
        return receipt_id

    r1 = purchase("SUP-001", [
        ("V-001", 200, 45, "B2411-A01", None),
        ("V-002", 150, 28, "B2411-A02", None),
        # 故意做成临期：生产日期一年十个月前 + 730 天保质期 ≈ 还剩 30 天
        ("V-004", 2000, 1.2, "B2401-C09", NEAR_EXPIRY_PRODUCTION),
    ])
    r2 = purchase("SUP-002", [
        ("V-006", 40, 320, "B2412-E01", None),
        ("V-005", 80, 65, None, None),
    ])
    print("  采购入库 2 单（库存已增加，含 1 个临期批次 B2401-C09）")

    # ---------- 销售：下单 → 出库 ----------
    def sale(customer, items):
        order_id = ok("POST", "/api/sal/orders", {
            "customerId": cus[customer], "orderDate": TODAY, "warehouseId": wh["WH01"],
            "items": [{"materialId": mat[c], "qty": q, "price": p} for c, q, p in items],
        }, token)
        ok("POST", f"/api/sal/orders/{order_id}/confirm", None, token)
        detail = ok("GET", f"/api/sal/orders/{order_id}", None, token)
        order_items = detail.get("items") or []
        # 批次管理的物料出库必须指定批次号，这里按"先入库的先用"挑一个余量够的批次
        batches = ok("GET", f"/api/inv/batches?warehouseId={wh['WH01']}", None, token) or []
        shipment_items = []
        for row, (c, q, p) in zip(order_items, items):
            line = {"orderItemId": row["id"], "materialId": mat[c], "qty": q, "price": p}
            candidates = [b for b in batches
                          if b.get("materialId") == mat[c] and float(b.get("qty") or 0) >= q]
            if candidates:
                line["batchNo"] = candidates[0]["batchNo"]
            shipment_items.append(line)
        shipment_id = ok("POST", "/api/sal/shipments", {
            "orderId": order_id, "warehouseId": wh["WH01"], "shipmentDate": TODAY,
            "items": shipment_items,
        }, token)
        ok("POST", f"/api/sal/shipments/{shipment_id}/confirm", None, token)
        return shipment_id

    s1 = sale("CUS-001", [("V-001", 60, 78), ("V-002", 40, 52)])
    s2 = sale("CUS-002", [("V-006", 12, 560), ("V-005", 25, 120)])
    s3 = sale("CUS-003", [("V-001", 30, 80), ("V-004", 500, 3.5)])
    print("  销售出库 3 单（毛利可在「经营报表」里按客户/物料看）")

    # ---------- 采购退货 ----------
    draft = ok("GET", f"/api/pur/returns/draft/{r1}", None, token)
    lines = [x for x in (draft.get("items") or []) if x.get("materialCode") == "V-004"]
    if lines:
        rid = ok("POST", "/api/pur/returns", {
            "receiptId": r1, "returnDate": TODAY,
            "items": [{"receiptItemId": lines[0]["receiptItemId"], "qty": 200}],
        }, token)
        ok("POST", f"/api/pur/returns/{rid}/confirm", None, token)
        print("  采购退货 1 单（O 型密封圈退 200 个，应付自动冲红）")

    # ---------- 仓库调拨 ----------
    # 批次管理的物料调拨同样要指定批次，否则到了目标仓就对不上批次账
    valve_batches = [b for b in (ok("GET", f"/api/inv/batches?warehouseId={wh['WH01']}", None, token) or [])
                     if b.get("materialId") == mat["V-001"] and float(b.get("qty") or 0) >= 50]
    transfer_item = {"materialId": mat["V-001"], "qty": 50}
    if valve_batches:
        transfer_item["batchNo"] = valve_batches[0]["batchNo"]
    tid = ok("POST", "/api/inv/transfers", {
        "fromWarehouseId": wh["WH01"], "toWarehouseId": wh["WH02"], "transferDate": TODAY,
        "items": [transfer_item],
    }, token)
    ok("POST", f"/api/inv/transfers/{tid}/confirm", None, token)
    print("  仓库调拨 1 单（铜球阀 50 个到崂山分仓，成本守恒）")

    # ---------- 发票台账 ----------
    def invoice(direction, partner_id, partner_name, no, ex_tax):
        tax = round(ex_tax * 0.13, 2)
        return ok("POST", "/api/fin/invoices", {
            "direction": direction, "invoiceType": "SPECIAL", "invoiceNo": no,
            "partnerId": partner_id, "partnerName": partner_name,
            "invoiceDate": TODAY, "amountExTax": ex_tax, "taxRate": 13,
            "taxAmount": tax, "totalAmount": round(ex_tax + tax, 2),
        }, token)

    invoice("IN", sup["SUP-002"], "温州泵阀集团", f"03300{date.today():%m%d}01", 15400)
    invoice("OUT", cus["CUS-001"], "青岛海川机械有限公司", f"04400{date.today():%m%d}01", 6760)
    print("  发票台账 2 张（进项/销项各 1，可在「发票台账」页做勾稽）")

    # ---------- 收尾统计 ----------
    overview = ok("GET", "/api/fin/reports/overview", None, token)
    print("\n演示数据就绪，老板看板当前数据：")
    for key, label in [("salesAmount", "本月销售额"), ("grossProfit", "毛利"),
                       ("receivable", "应收"), ("payable", "应付"),
                       ("stockAmount", "库存金额")]:
        print(f"  {label}: {overview.get(key)}")
    print("\n登录：admin / admin123　后台：/#/dashboard　移动端：/#/m")


if __name__ == "__main__":
    sys.exit(main())
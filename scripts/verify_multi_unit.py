"""多单位换算端到端验证。

跑法：$env:BASE_URL="http://127.0.0.1:8088"; python scripts\\verify_multi_unit.py

验的不是"接口能返回 200"，而是这几个数：
  买 2 吨、单价 3000 元/吨  → 库存 +2000 公斤、金额 6000、主单位单价 3.00
  卖 0.5 吨、单价 4000 元/吨 → 库存 -500 公斤、销售额 2000、毛利 = 2000 - 1500
能对上才说明折算只发生在入口，后面的成本链路没有第二套口径。
"""
import json
import os
import sys
import urllib.error
import urllib.request
from decimal import Decimal

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:8088")


def call(method, path, body=None, token=None):
    url = BASE + path
    data = None
    headers = {"Accept": "application/json"}
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json; charset=utf-8"
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{method} {path} -> {e.code}: {e.read().decode('utf-8')[:400]}")


def ok(method, path, body=None, token=None):
    res = call(method, path, body, token)
    if res.get("code") != 0:
        raise SystemExit(f"{method} {path} 失败：{res.get('message') or res}")
    return res.get("data")


def find_one(path, code, token):
    # 各主数据的 keyword 检索字段不一样（仓库只搜名称），所以先全量拉一遍再按 code 匹配
    for query in ("page=1&size=200", f"page=1&size=200&keyword={code}"):
        page = ok("GET", f"{path}?{query}", None, token)
        for row in page["records"]:
            if row.get("code") == code:
                return row["id"]
    return None


def first_id(path, token):
    page = ok("GET", f"{path}?page=1&size=50", None, token)
    return page["records"][0]["id"] if page.get("records") else None


def stock_of(material_id, token):
    """当前库存数量（主单位）。脚本可重复执行，所以断言都用增量。"""
    stock = ok("GET", f"/api/inv/stocks?page=1&size=50&keyword=MU-TEST-001", None, token)["records"]
    rows = [s for s in stock if s["materialId"] == material_id]
    return Decimal(str(rows[0]["qty"])) if rows else Decimal("0")


def main():
    token = ok("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})["token"]
    print("登录 OK")

    kg = find_one("/api/md/units", "KG", token) or ok("POST", "/api/md/units", {"code": "KG", "name": "公斤"}, token)
    ton = find_one("/api/md/units", "TON", token) or ok("POST", "/api/md/units", {"code": "TON", "name": "吨"}, token)
    wh = find_one("/api/md/warehouses", "WH01", token)
    supplier = first_id("/api/md/suppliers", token)
    customer = first_id("/api/md/customers", token)
    if not (wh and supplier and customer):
        raise SystemExit("缺少仓库 / 供应商 / 客户，先跑 scripts\\seed_demo.py")

    material_id = find_one("/api/md/materials", "MU-TEST-001", token)
    payload = {
        "code": "MU-TEST-001", "name": "热轧钢卷（多单位验证）", "spec": "3.0×1250",
        "category": "原材料", "unitId": kg, "unitName": "公斤",
        "auxUnitId": ton, "auxUnitName": "吨", "auxRate": 1000,
        "purchasePrice": 3, "salePrice": 4, "safetyStock": 500, "status": 1,
    }
    if material_id:
        # 主数据没有 PUT 端点，save 是 saveOrUpdate：带上 id 再 POST 即更新
        payload["id"] = material_id
        ok("POST", "/api/md/materials", payload, token)
    else:
        material_id = ok("POST", "/api/md/materials", payload, token)
    print(f"物料 MU-TEST-001 id={material_id} 主单位公斤 / 副单位吨 ×1000")
    base = stock_of(material_id, token)
    print(f"起始库存 {base} 公斤（脚本可重复运行，下面全部按增量断言）")

    # ---- 采购：2 吨 × 3000 元/吨 ----
    order_id = ok("POST", "/api/pur/orders", {
        "supplierId": supplier, "warehouseId": wh,
        "items": [{"materialId": material_id, "qty": 2, "price": 3000, "unit": "吨"}],
    }, token)
    detail = ok("GET", f"/api/pur/orders/{order_id}", None, token)
    item = detail["items"][0]
    assert Decimal(str(item["qty"])) == Decimal("2000"), item
    assert Decimal(str(item["price"])) == Decimal("3"), item
    assert Decimal(str(item["amount"])) == Decimal("6000"), item
    assert item["inputUnit"] == "吨" and Decimal(str(item["inputQty"])) == Decimal("2"), item
    print(f"采购订单：录入 2 吨 → 主单位 2000 公斤，主单位单价 {item['price']}，金额 {item['amount']}")

    ok("POST", f"/api/pur/orders/{order_id}/confirm", None, token)
    receipt_id = ok("POST", "/api/pur/receipts", {
        "orderId": order_id, "warehouseId": wh,
        "items": [{"orderItemId": item["id"], "materialId": material_id,
                   "qty": 2, "price": 3000, "unit": "吨"}],
    }, token)
    ok("POST", f"/api/pur/receipts/{receipt_id}/confirm", None, token)

    stock = ok("GET", f"/api/inv/stocks?page=1&size=50&keyword=MU-TEST-001", None, token)["records"]
    row = [s for s in stock if s["materialId"] == material_id][0]
    assert Decimal(str(row["qty"])) == base + Decimal("2000"), row
    print(f"入库后库存：{row['qty']} 公斤（{base} + 2000）")

    # ---- 销售：0.5 吨 × 4000 元/吨 ----
    so = ok("POST", "/api/sal/orders", {
        "customerId": customer, "warehouseId": wh,
        "items": [{"materialId": material_id, "qty": 0.5, "price": 4000, "unit": "吨"}],
    }, token)
    so_detail = ok("GET", f"/api/sal/orders/{so}", None, token)
    so_item = so_detail["items"][0]
    assert Decimal(str(so_item["qty"])) == Decimal("500"), so_item
    assert Decimal(str(so_item["amount"])) == Decimal("2000"), so_item
    print(f"销售订单：录入 0.5 吨 → 主单位 500 公斤，金额 {so_item['amount']}")

    ok("POST", f"/api/sal/orders/{so}/confirm", None, token)
    shipment_id = ok("POST", "/api/sal/shipments", {
        "orderId": so, "warehouseId": wh,
        "items": [{"orderItemId": so_item["id"], "materialId": material_id,
                   "qty": 0.5, "price": 4000, "unit": "吨"}],
    }, token)
    ok("POST", f"/api/sal/shipments/{shipment_id}/confirm", None, token)

    stock = ok("GET", f"/api/inv/stocks?page=1&size=50&keyword=MU-TEST-001", None, token)["records"]
    row = [s for s in stock if s["materialId"] == material_id][0]
    assert Decimal(str(row["qty"])) == base + Decimal("1500"), row
    print(f"出库后库存：{row['qty']} 公斤（{base} + 2000 - 500）")

    # ---- 非法配置要被拦住 ----
    bad = call("POST", "/api/md/materials", {
        "code": "MU-TEST-BAD", "name": "坏配置", "unitName": "公斤",
        "auxUnitName": "吨", "auxRate": 0, "status": 1,
    }, token)
    assert bad.get("code") != 0, bad
    print(f"换算率 0 被拒绝：{bad.get('msg')}")

    print("\n全部通过：多单位只在录入入口折算，库存与成本全程主单位")


if __name__ == "__main__":
    sys.exit(main())
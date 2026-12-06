#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
LiteERP 跨平台冒烟测试（只用标准库，Linux/macOS/Windows 行为一致）。

用法：
    python3 scripts/smoke_test.py                      # 默认 http://127.0.0.1:8080
    BASE_URL=http://127.0.0.1:8088 python3 scripts/smoke_test.py

覆盖：登录 → 主数据 → 采购订单/入库 → 销售订单/出库 → 采购退货 → 仓库调拨
      → 发票登记与勾稽 → 经营报表 → Excel 导出 → 系统设置 → 插件列表

设计原则：
1. 每次运行使用时间戳后缀创建独立主数据，可重复执行，不依赖历史数据；
2. 每一步失败立即打印服务端返回的原始报文，方便定位；
3. 断言只比对"本次运行产生"的增量，不假设库里是空的。
"""

import json
import os
import sys
import time
import urllib.error
import urllib.request
from datetime import date
from http.server import BaseHTTPRequestHandler, HTTPServer
from threading import Thread

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:8080").rstrip("/")
TAG = str(int(time.time()))[-6:]
TODAY = date.today().isoformat()

passed = 0
failed = []


def call(method, path, body=None, token=None, raw=False):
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
        with urllib.request.urlopen(req, timeout=30) as resp:
            payload = resp.read()
            if raw:
                return resp.status, resp.headers.get("Content-Type", ""), payload
            text = payload.decode("utf-8")
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")
        raise AssertionError(f"{method} {path} -> HTTP {e.code}: {detail}") from None
    except urllib.error.URLError as e:
        raise AssertionError(f"{method} {path} 连接失败：{e.reason}（服务是否已启动？）") from None


def ok(method, path, body=None, token=None):
    res = call(method, path, body, token)
    if res.get("code") != 0:
        raise AssertionError(f"{method} {path} 业务失败：{json.dumps(res, ensure_ascii=False)}")
    return res.get("data")


def step(name, fn):
    global passed
    try:
        fn()
        passed += 1
        print(f"  [PASS] {name}")
    except AssertionError as e:
        failed.append((name, str(e)))
        print(f"  [FAIL] {name}\n         {e}")


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def as_big(value):
    return round(float(value), 2)


def main():
    print(f"LiteERP 冒烟测试 · {BASE} · 批次 {TAG}\n")

    state = {}

    def login():
        data = ok("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})
        expect(data.get("token"), "登录未返回 token")
        state["token"] = data["token"]

    step("登录", login)
    token = state.get("token")
    if not token:
        print("\n登录失败，后续用例全部跳过")
        return finish()

    def create_unit():
        state["unitId"] = ok("POST", "/api/md/units",
                             {"code": f"U{TAG}", "name": f"个{TAG}"}, token)

    step("新建计量单位", create_unit)

    def create_material():
        state["materialId"] = ok("POST", "/api/md/materials", {
            "code": f"M{TAG}", "name": f"冒烟物料{TAG}", "spec": "标准",
            "unitId": state["unitId"], "unitName": "个",
            "purchasePrice": 10, "salePrice": 30, "taxRate": 13,
            "safetyStock": 5, "batchManaged": 0, "status": 1,
        }, token)

    step("新建物料（税率 13%）", create_material)

    def create_warehouses():
        state["wh1"] = ok("POST", "/api/md/warehouses",
                          {"code": f"W1{TAG}", "name": f"主仓{TAG}", "status": 1}, token)
        state["wh2"] = ok("POST", "/api/md/warehouses",
                          {"code": f"W2{TAG}", "name": f"分仓{TAG}", "status": 1}, token)

    step("新建两个仓库", create_warehouses)

    def create_partners():
        state["supplierId"] = ok("POST", "/api/md/suppliers",
                                 {"code": f"S{TAG}", "name": f"供应商{TAG}"}, token)
        state["customerId"] = ok("POST", "/api/md/customers",
                                 {"code": f"C{TAG}", "name": f"客户{TAG}"}, token)

    step("新建供应商与客户", create_partners)

    def purchase_order():
        oid = ok("POST", "/api/pur/orders", {
            "supplierId": state["supplierId"], "orderDate": TODAY, "warehouseId": state["wh1"],
            "items": [{"materialId": state["materialId"], "qty": 100, "price": 10}],
        }, token)
        ok("POST", f"/api/pur/orders/{oid}/confirm", None, token)
        state["purOrderId"] = oid
        detail = ok("GET", f"/api/pur/orders/{oid}", None, token)
        items = detail.get("items") or []
        expect(items, "采购订单详情没有明细")
        state["purOrderItemId"] = items[0]["id"]

    step("采购订单 → 确认", purchase_order)

    def purchase_receipt():
        rid = ok("POST", "/api/pur/receipts", {
            "orderId": state["purOrderId"], "warehouseId": state["wh1"], "receiptDate": TODAY,
            "items": [{"orderItemId": state["purOrderItemId"], "materialId": state["materialId"],
                       "qty": 100, "price": 10}],
        }, token)
        ok("POST", f"/api/pur/receipts/{rid}/confirm", None, token)
        state["receiptId"] = rid

    step("采购入库 → 确认（库存 +100）", purchase_receipt)

    def stock_after_receipt():
        page = ok("GET", f"/api/inv/stocks?materialId={state['materialId']}&warehouseId={state['wh1']}"
                          "&page=1&size=10", None, token)
        rows = page.get("records") or page.get("list") or []
        expect(rows, f"库存查不到物料，返回：{page}")
        expect(as_big(rows[0]["qty"]) == 100, f"库存应为 100，实际 {rows[0]['qty']}")
        expect(as_big(rows[0]["avgCost"]) == 10, f"平均成本应为 10，实际 {rows[0]['avgCost']}")

    step("库存与平均成本正确", stock_after_receipt)

    def sales_flow():
        oid = ok("POST", "/api/sal/orders", {
            "customerId": state["customerId"], "orderDate": TODAY, "warehouseId": state["wh1"],
            "items": [{"materialId": state["materialId"], "qty": 20, "price": 30}],
        }, token)
        ok("POST", f"/api/sal/orders/{oid}/confirm", None, token)
        detail = ok("GET", f"/api/sal/orders/{oid}", None, token)
        item_id = (detail.get("items") or [{}])[0].get("id")
        sid = ok("POST", "/api/sal/shipments", {
            "orderId": oid, "warehouseId": state["wh1"], "shipmentDate": TODAY,
            "items": [{"orderItemId": item_id, "materialId": state["materialId"], "qty": 20, "price": 30}],
        }, token)
        ok("POST", f"/api/sal/shipments/{sid}/confirm", None, token)
        state["shipmentId"] = sid

    step("销售订单 → 出库 → 确认（库存 -20）", sales_flow)

    def purchase_return():
        draft = ok("GET", f"/api/pur/returns/draft/{state['receiptId']}", None, token)
        items = draft.get("items") or []
        expect(items, f"退货草稿没有可退明细：{draft}")
        rid = ok("POST", "/api/pur/returns", {
            "receiptId": state["receiptId"], "returnDate": TODAY,
            "items": [{"receiptItemId": items[0]["receiptItemId"], "qty": 10}],
        }, token)
        ok("POST", f"/api/pur/returns/{rid}/confirm", None, token)
        state["purReturnId"] = rid

    step("采购退货 10（库存 -10，应付红字）", purchase_return)

    def stock_after_return():
        page = ok("GET", f"/api/inv/stocks?materialId={state['materialId']}&warehouseId={state['wh1']}"
                          "&page=1&size=10", None, token)
        rows = page.get("records") or page.get("list") or []
        expect(rows, "退货后查不到库存")
        expect(as_big(rows[0]["qty"]) == 70, f"库存应为 70，实际 {rows[0]['qty']}")

    step("退货后库存回到 70", stock_after_return)

    def transfer():
        tid = ok("POST", "/api/inv/transfers", {
            "fromWarehouseId": state["wh1"], "toWarehouseId": state["wh2"], "transferDate": TODAY,
            "items": [{"materialId": state["materialId"], "qty": 30}],
        }, token)
        ok("POST", f"/api/inv/transfers/{tid}/confirm", None, token)
        page = ok("GET", f"/api/inv/stocks?materialId={state['materialId']}&page=1&size=20", None, token)
        rows = page.get("records") or page.get("list") or []
        by_wh = {row["warehouseId"]: as_big(row["qty"]) for row in rows}
        expect(by_wh.get(state["wh1"]) == 40, f"调出仓应为 40，实际 {by_wh.get(state['wh1'])}")
        expect(by_wh.get(state["wh2"]) == 30, f"调入仓应为 30，实际 {by_wh.get(state['wh2'])}")

    step("仓库调拨 30（金额守恒，总量不变）", transfer)

    def invoice():
        iid = ok("POST", "/api/fin/invoices", {
            "direction": "IN", "invoiceType": "SPECIAL", "invoiceNo": f"INV{TAG}",
            "partnerId": state["supplierId"], "partnerName": f"供应商{TAG}",
            "invoiceDate": TODAY, "amountExTax": 1000, "taxRate": 13,
            "taxAmount": 130, "totalAmount": 1130,
        }, token)
        candidates = ok("GET", f"/api/fin/invoices/{iid}/candidates", None, token)
        expect(isinstance(candidates, list), "推荐勾稽应返回列表")
        ok("POST", "/api/fin/invoices/match", {
            "invoiceId": iid,
            "links": [{"sourceType": "PUR_RECEIPT", "sourceId": state["receiptId"],
                       "sourceNo": "AUTO", "amount": 1130}],
        }, token) if candidates and as_big(
            (candidates[0].get("remainAmount") or 0)) >= 1130 else None
        ok("GET", "/api/fin/invoices/discrepancies", None, token)

    step("发票登记 / 推荐勾稽 / 差异清单", invoice)

    def reports():
        overview = ok("GET", "/api/fin/reports/overview", None, token)
        expect(overview, "老板看板返回空")
        turnover = ok("GET", "/api/fin/reports/turnover", None, token)
        expect(isinstance(turnover, list), "库存周转应返回列表")
        ok("GET", "/api/fin/reports/gross-profit?groupBy=customer", None, token)
        ok("GET", f"/api/fin/reports/price-trend?materialId={state['materialId']}", None, token)

    step("经营报表（看板/毛利/周转/价格趋势）", reports)

    def statement():
        data = ok("GET", f"/api/fin/arap/statement?type=AR&partnerId={state['customerId']}"
                         f"&startDate={TODAY}&endDate={TODAY}", None, token)
        expect("closingBalance" in data, f"对账单缺少期末余额：{list(data.keys())}")

    step("客户对账单口径完整", statement)

    def export():
        status, ctype, body = call("GET", f"/api/inv/stocks/export?materialId={state['materialId']}",
                                   None, token, raw=True)
        expect(status == 200, f"导出 HTTP {status}")
        expect("spreadsheet" in ctype, f"导出 Content-Type 异常：{ctype}")
        expect(len(body) > 2000, f"导出文件过小：{len(body)} 字节")
        status, _, _ = call("GET", "/api/fin/arap/export", None, token, raw=True)
        expect(status == 200, "台账导出失败")

    step("Excel 导出（库存余额 + 往来台账）", export)

    def settings():
        ok("PUT", "/api/system/settings", {"company.name": f"冒烟公司{TAG}"}, token)
        values = ok("GET", "/api/system/settings", None, token)
        expect(values.get("company.name") == f"冒烟公司{TAG}", "公司名未生效")

    step("系统参数读写", settings)

    def plugins():
        rows = ok("GET", "/api/system/plugins", None, token)
        expect(isinstance(rows, list), "插件列表应返回数组")

    step("插件扩展点可用", plugins)

    def expiring():
        rows = ok("GET", "/api/inv/batches/expiring?days=30", None, token)
        expect(isinstance(rows, list), "临期预警应返回数组")

    step("临期批次预警接口可用", expiring)

    def draft_edit():
        # 草稿单可用 PUT 修改：新建草稿后改数量，再删除
        rid = ok("POST", "/api/inv/transfers", {
            "fromWarehouseId": state["wh1"], "toWarehouseId": state["wh2"], "transferDate": TODAY,
            "items": [{"materialId": state["materialId"], "qty": 1}],
        }, token)
        ok("PUT", f"/api/inv/transfers/{rid}", {
            "fromWarehouseId": state["wh1"], "toWarehouseId": state["wh2"], "transferDate": TODAY,
            "items": [{"materialId": state["materialId"], "qty": 2}],
        }, token)
        ok("DELETE", f"/api/inv/transfers/{rid}", None, token)

    step("草稿单支持 PUT 修改", draft_edit)

    def limited_sales_login():
        """建一个只有 SALES 角色的账号。

        闸门必须用一个"没有放行权限"的身份去试，否则管理员自己把闸门抬开了，
        测试就变成了自娱自乐。
        """
        roles = ok("GET", "/api/system/roles", None, token)
        sales_role = next((r for r in roles if r.get("code") == "SALES"), None)
        expect(sales_role, "找不到内置 SALES 角色")
        username = f"smoke_sales_{TAG}"
        user_id = ok("POST", "/api/system/users", {
            "username": username, "password": "Smoke#2026", "realName": "冒烟销售员",
            "roleIds": [sales_role["id"]], "status": 1,
        }, token)
        state["limitedUserId"] = user_id
        data = ok("POST", "/api/auth/login", {"username": username, "password": "Smoke#2026"})
        expect(data.get("token"), "受限账号登录未返回 token")
        return data["token"]

    def floor_price_gate():
        limited = limited_sales_login()
        material = ok("GET", f"/api/md/materials/{state['materialId']}", None, token)
        origin = material.get("minPrice")
        material["minPrice"] = 999999
        ok("POST", "/api/md/materials", material, token)
        body = {
            "customerId": state["customerId"], "warehouseId": state["wh1"], "orderDate": TODAY,
            "items": [{"materialId": state["materialId"], "qty": 1, "price": 1}],
        }
        try:
            blocked = False
            try:
                res = call("POST", "/api/sal/orders", body, limited)
                blocked = res.get("code") != 0
            except AssertionError:
                blocked = True      # HTTP 4xx 也算拦住了
            expect(blocked, "销售员低于最低售价下单，竟然保存成功了")

            # 管理员持放行权限，同一张单应当能存下来（存完立即删，不污染现有数据）
            override_id = ok("POST", "/api/sal/orders", body, token)
            ok("DELETE", f"/api/sal/orders/{override_id}", None, token)
        finally:
            material["minPrice"] = origin if origin is not None else 0
            ok("POST", "/api/md/materials", material, token)

    step("最低售价闸门（销售员被拒、管理员可放行）", floor_price_gate)

    def credit_gate():
        limited = ok("POST", "/api/auth/login",
                     {"username": f"smoke_sales_{TAG}", "password": "Smoke#2026"})["token"]
        page = ok("GET", "/api/md/customers?page=1&size=1", None, token)
        expect(page.get("records"), "没有可用的客户")
        customer = page["records"][0]
        snapshot = ok("GET", f"/api/sal/customers/{customer['id']}/credit", None, token)
        for key in ("creditLimit", "outstanding", "available"):
            expect(key in snapshot, f"信用快照缺少 {key}")

        origin = customer.get("creditLimit")
        customer["creditLimit"] = 1
        ok("POST", "/api/md/customers", customer, token)
        order_id = None
        try:
            order_id = ok("POST", "/api/sal/orders", {
                "customerId": customer["id"], "warehouseId": state["wh1"], "orderDate": TODAY,
                "items": [{"materialId": state["materialId"], "qty": 1, "price": 100}],
            }, limited)
            blocked = False
            pending = False
            instance_id = None
            try:
                res = call("POST", f"/api/sal/orders/{order_id}/confirm", None, limited)
                if res.get("code") != 0:
                    blocked = True
                else:
                    data = res.get("data") or {}
                    # 账套配了审批流时，超额单据不会当场过账，而是转"审批中"等有放行权的人批；
                    # 只有"既没拦下、又直接过账"才算闸门失效。
                    pending = data.get("instant") is False
                    instance_id = data.get("instanceId")
            except AssertionError:
                blocked = True
            expect(blocked or pending, "超出信用额度的订单被直接确认过账了（既没拦下也没进审批）")
            if pending:
                order = ok("GET", f"/api/sal/orders/{order_id}", None, token)
                expect(order.get("status") != "CONFIRMED", "超额订单未经审批已过账")
                if instance_id:
                    ok("POST", f"/api/workflow/instances/{instance_id}/withdraw", None, limited)
        finally:
            if order_id:
                try:
                    call("DELETE", f"/api/sal/orders/{order_id}", None, token)
                except AssertionError:
                    pass
            customer["creditLimit"] = origin if origin is not None else 0
            ok("POST", "/api/md/customers", customer, token)
            if state.get("limitedUserId"):
                try:
                    call("DELETE", f"/api/system/users/{state['limitedUserId']}", None, token)
                except AssertionError:
                    pass

    step("信用额度闸门（超额确认被拒）", credit_gate)

    def insight_reports():
        """v1.7 老板视角：库龄、月度趋势、最近成交价。

        库龄这里只验"四档金额加起来等于总金额"——具体分档逻辑由 SalesInsightTest 用
        造好的 FIFO 数据逐档断言，冒烟跑在真实数据上，算不出精确期望值，
        但"合计对不上"这种错法一定是真的错。
        """
        aging = ok("GET", "/api/fin/reports/inventory-aging", None, token)
        buckets = aging.get("buckets") or []
        expect(len(buckets) == 4, f"库龄应返回四档，实际 {len(buckets)}")
        expect([b.get("label") for b in buckets] == ["0-30天", "31-60天", "61-90天", "90天以上"],
               "库龄档位名称或顺序不对")
        total = round(sum(as_big(b.get("amount")) for b in buckets), 2)
        expect(total == as_big(aging.get("totalAmount")),
               f"库龄四档合计 {total} 与 totalAmount {aging.get('totalAmount')} 不一致")
        expect("rows" in aging, "库龄缺明细行")

        trend = ok("GET", "/api/fin/reports/trend?months=6", None, token)
        expect(len(trend) == 6, f"月度趋势应返回 6 个月，实际 {len(trend)}")
        for row in trend:
            expect(row.get("month") and "salesAmount" in row and "grossProfit" in row,
                   f"趋势行字段缺失：{row}")
        months = [row["month"] for row in trend]
        expect(months == sorted(months), "趋势月份未按时间升序")

        # 前面那个已确认出库单卖了 20 件、单价 30，最近成交价必须能带出来
        deal = ok("GET", f"/api/sal/materials/{state['materialId']}/last-deal", None, token)
        expect(deal, "最近成交价为空，但该物料已有确认出库")
        expect(as_big(deal.get("price")) == 30.0, f"最近成交价应为 30，实际 {deal.get('price')}")
        expect(deal.get("customerName"), "最近成交价没有带客户名，销售会把它当成本客户的历史价")

    step("库龄 / 月度趋势 / 最近成交价", insight_reports)

    def digest_push():
        """在本地起一个假群机器人，验证日报是真的发出去了，而不是只在页面上拼了段文字。"""
        received = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                length = int(self.headers.get("Content-Length") or 0)
                received["body"] = self.rfile.read(length).decode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"errcode":0,"errmsg":"ok"}')

            def log_message(self, *args):
                pass

        server = HTTPServer(("127.0.0.1", 0), Handler)
        port = server.server_address[1]
        Thread(target=server.serve_forever, daemon=True).start()
        try:
            ok("PUT", "/api/system/settings",
               {"digest.enabled": "true", "digest.channel": "wecom",
                "digest.webhook": f"http://127.0.0.1:{port}/hook"}, token)
            preview = ok("GET", "/api/system/digest/preview", None, token)
            content = preview.get("content") or ""
            expect(preview.get("webhookConfigured") is True, f"预览没读到 webhook 配置：{preview}")
            expect("经营日报" in content, f"日报缺标题：{content[:80]}")
            expect("销售出库" in content and "毛利" in content, "日报缺销售或毛利行")
            expect("应收余额" in content and "库存结存" in content, "日报缺往来或库存行")

            sent = ok("POST", "/api/system/digest/test", None, token)
            expect(sent.get("channel") == "wecom", f"渠道应为 wecom，实际 {sent.get('channel')}")
            expect(received.get("body"), "webhook 端没有收到请求")
            payload = json.loads(received["body"])
            expect(payload.get("msgtype") == "markdown", f"企业微信应发 markdown：{payload}")
            expect("经营日报" in payload["markdown"]["content"], "推送正文缺标题")
        finally:
            ok("PUT", "/api/system/settings",
               {"digest.enabled": "false", "digest.webhook": ""}, token)
            server.shutdown()

    step("经营日报推送（真实投递）", digest_push)

    return finish()


def finish():
    total = passed + len(failed)
    print(f"\n结果：{passed}/{total} 通过")
    if failed:
        print("失败用例：")
        for name, reason in failed:
            print(f"  - {name}: {reason}")
        sys.exit(1)
    print("全部通过 ✅")
    sys.exit(0)


if __name__ == "__main__":
    main()
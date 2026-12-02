"""End-to-end checklist for Toai's modules (payment, notification, analytics, media).
Runs against a live backend at http://localhost:8082. Prints PASS/FAIL per step."""
import json, time, uuid, urllib.request, urllib.error, base64

BASE = "http://localhost:8082"
results = []


def call(method, path, token=None, body=None, raw=None, ctype=None):
    headers = {}
    data = None
    if token:
        headers["Authorization"] = "Bearer " + token
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    if raw is not None:
        data = raw
        headers["Content-Type"] = ctype
    req = urllib.request.Request(BASE + path, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req) as r:
            content = r.read()
            hdrs = dict(r.headers)
            status = r.status
    except urllib.error.HTTPError as e:
        content = e.read()
        hdrs = dict(e.headers)
        status = e.code
    try:
        parsed = json.loads(content)
    except Exception:
        parsed = content
    return status, parsed, hdrs


def check(step, desc, ok, detail=""):
    results.append(ok)
    print(f"[{'PASS' if ok else 'FAIL'}] {step:>2}. {desc}" + (f"  -> {detail}" if detail else ""))


def multipart(filename, content_type, payload):
    boundary = "----e2e" + uuid.uuid4().hex
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{filename}\"\r\n"
            f"Content-Type: {content_type}\r\n\r\n").encode() + payload + f"\r\n--{boundary}--\r\n".encode()
    return body, "multipart/form-data; boundary=" + boundary


# ---------- setup ----------
s, r, _ = call("POST", "/api/auth/login", body={"email": "admin@ecommerce.com", "password": "Admin@123"})
admin = r["data"]["accessToken"]

email = f"e2e_{uuid.uuid4().hex[:6]}@test.vn"
call("POST", "/api/auth/register", body={"email": email, "password": "Password@123", "fullName": "E2E Khach", "phone": "0900000000"})
s, r, _ = call("POST", "/api/auth/login", body={"email": email, "password": "Password@123"})
cust = r["data"]["accessToken"]
cust_id = r["data"]["user"]["id"]

email2 = f"e2e_{uuid.uuid4().hex[:6]}@test.vn"
call("POST", "/api/auth/register", body={"email": email2, "password": "Password@123", "fullName": "E2E Khac", "phone": "0911111111"})
s, r, _ = call("POST", "/api/auth/login", body={"email": email2, "password": "Password@123"})
other_id = r["data"]["user"]["id"]

slug = "e2e-" + uuid.uuid4().hex[:6]
s, r, _ = call("POST", "/api/categories", admin, {"slug": slug, "name": "E2E", "description": "test"})
cat_id = r["data"]["id"]
s, r, _ = call("POST", "/api/products", admin, {
    "sku": "E2E-" + uuid.uuid4().hex[:6], "name": "Ao E2E", "description": "test", "categoryId": cat_id,
    "price": 200000, "stockQuantity": 100, "imageUrls": [], "attributes": {}})
product_id = r["data"]["id"]
address = {"recipientName": "E2E Khach", "phone": "0900000000", "street": "1 Le Loi", "ward": "Ben Nghe",
           "district": "Quan 1", "city": "Ho Chi Minh", "defaultAddress": True}


def place_order(method):
    call("POST", f"/api/carts/{cust_id}/items", cust, {"productId": product_id, "quantity": 1})
    s, r, _ = call("POST", "/api/orders/checkout", cust,
                   {"userId": cust_id, "paymentMethod": method, "voucherCode": None, "shippingAddress": address})
    if s != 201:
        raise SystemExit(f"Checkout failed ({s}): {r}")
    return r["data"]


print(f"Setup OK: customer={email}, product={product_id}\n")

# ---------- 1-6: checkout + notifications + payments ----------
t0 = time.time()
cod = place_order("COD")
elapsed = time.time() - t0
check(1, "Khach dat don COD thanh cong", cod["status"] == "PENDING", f"order={cod['id']} status={cod['status']} ({elapsed:.2f}s)")

time.sleep(1.5)  # listener is @Async
s, r, _ = call("GET", "/api/notifications/me", cust)
notes = r["data"]
channels = sorted(n["channel"] for n in notes)
check(2, "Tu sinh 2 thong bao EMAIL + IN_APP, status SENT",
      channels == ["EMAIL", "IN_APP"] and all(n["status"] == "SENT" for n in notes), f"{channels}")

s, r, _ = call("GET", "/api/notifications/me/unread-count", cust)
check(3, "Dem chua doc = 2", r["data"]["unread"] == 2, f"{r['data']}")

s, r, _ = call("GET", f"/api/notifications/users/{other_id}", cust)
check(4, "Xem thong bao cua nguoi khac bi chan (IDOR)", s == 403, f"HTTP {s}")

s, r, _ = call("PATCH", "/api/notifications/me/read-all", cust)
s2, r2, _ = call("GET", "/api/notifications/me/unread-count", cust)
check(5, "Doc tat ca -> unread = 0", r["data"]["updated"] == 2 and r2["data"]["unread"] == 0, f"{r['data']}")

s, r, _ = call("GET", "/api/payments/me", cust)
cod_pay = next(p for p in r["data"] if p["orderId"] == cod["id"])
check(6, "Payment COD o trang thai PENDING", cod_pay["status"] == "PENDING", cod_pay["transactionRef"])

# ---------- 7: removed endpoints ----------
s1, _, _ = call("POST", "/api/payments", cust, {"orderId": cod["id"], "amount": 1, "method": "VNPAY"})
s2, _, _ = call("POST", f"/api/payments/orders/{cod['id']}/refund", cust)
check(7, "Endpoint tao/hoan thanh toan da bi xoa", s1 in (404, 405) and s2 in (404, 405), f"POST /payments={s1}, refund={s2}")

# ---------- 8-9: cancel flows ----------
call("PATCH", f"/api/orders/{cod['id']}/cancel", cust, {"reason": "E2E test"})
s, r, _ = call("GET", f"/api/payments/orders/{cod['id']}", cust)
check(8, "Huy don COD -> payment CANCELLED (khong phai REFUNDED)", r["data"]["status"] == "CANCELLED", r["data"]["status"])

vnp = place_order("VNPAY")
call("PATCH", f"/api/orders/{vnp['id']}/cancel", cust, {"reason": "E2E test"})
s, r, _ = call("GET", f"/api/payments/orders/{vnp['id']}", cust)
check(9, "Huy don VNPay -> payment REFUNDED", r["data"]["status"] == "REFUNDED", r["data"]["status"])

s, r, _ = call("GET", f"/api/payments/orders/{vnp['id']}", None)
s_other_login = call("POST", "/api/auth/login", body={"email": email2, "password": "Password@123"})[1]["data"]["accessToken"]
s, r, _ = call("GET", f"/api/payments/orders/{vnp['id']}", s_other_login)
check("9b", "Nguoi khac xem payment cua don nay bi chan (IDOR)", s == 403, f"HTTP {s}")

# ---------- 10-13: media ----------
png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")

body, ct = multipart("anh.png", "image/png", png)
s, _, _ = call("POST", "/api/media/upload", cust, raw=body, ctype=ct)
check(10, "Khach upload anh bi chan", s == 403, f"HTTP {s}")

body, ct = multipart("fake.png", "image/png", b"day la file text gia lam anh")
s, r, _ = call("POST", "/api/media/upload", admin, raw=body, ctype=ct)
check(11, "File text doi duoi .png bi chan (magic bytes)", s == 400 and r.get("code") == "MEDIA_400", f"HTTP {s} {r.get('code')}")

body, ct = multipart("big.png", "image/png", png + b"\0" * (6 * 1024 * 1024))
s, r, _ = call("POST", "/api/media/upload", admin, raw=body, ctype=ct)
check(12, "Anh > 5MB tra 413", s == 413, f"HTTP {s} {r.get('code') if isinstance(r, dict) else ''}")

body, ct = multipart("evil.html", "image/gif", png)
s, r, _ = call("POST", "/api/media/upload", admin, raw=body, ctype=ct)
media = r["data"]
s2, img, hdrs = call("GET", media["url"])
ok = (s == 201 and media["contentType"] == "image/png" and media["storedFilename"].endswith(".png")
      and s2 == 200 and img == png and hdrs.get("X-Content-Type-Options") == "nosniff")
check(13, "Upload PNG that -> 201, luu .png, tai lai dung bytes + nosniff", ok,
      f"{media['storedFilename']} cache={hdrs.get('Cache-Control')}")

s, r, _ = call("GET", "/api/media?page=0&size=5", admin)
check("13b", "Admin xem thu vien anh", s == 200 and r["data"]["totalElements"] >= 1, f"total={r['data']['totalElements']}")
call("DELETE", f"/api/media/{media['id']}", admin)
s, _, _ = call("GET", media["url"])
check("13c", "Xoa anh -> URL tra 404", s == 404, f"HTTP {s}")

# ---------- 14-16: analytics ----------
paid = place_order("VNPAY")      # stays PAID -> counts as revenue
pending = place_order("COD")     # stays PENDING -> must NOT count

s, r, _ = call("GET", "/api/analytics/reports", admin)
keys = sorted(x["key"] for x in r["data"])
check(14, "Danh sach bao cao co 4 report", keys == ["orders-by-status", "revenue", "revenue-timeline", "top-products"], f"{keys}")

s, r, _ = call("GET", "/api/analytics/reports/revenue-timeline?from=2026-01-01&to=2026-12-31", admin)
pts = r["data"]["metrics"]["points"]
check(15, "Revenue timeline theo ngay co du lieu", s == 200 and len(pts) >= 1, f"{pts[-1] if pts else pts}")

s, orders, _ = call("GET", "/api/orders", admin)
expected = sum(float(o["totalAmount"]) for o in orders["data"] if o["status"] in ("PAID", "SHIPPING", "DELIVERED"))
expected_pending = sum(float(o["totalAmount"]) for o in orders["data"] if o["status"] == "PENDING")
s, r, _ = call("GET", "/api/analytics/revenue", admin)
m = r["data"]["metrics"]
check(16, "Doanh thu khong tinh don PENDING", abs(float(m["totalRevenue"]) - expected) < 0.01
      and abs(float(m["pendingRevenue"]) - expected_pending) < 0.01,
      f"totalRevenue={m['totalRevenue']} pendingRevenue={m['pendingRevenue']}")

s, _, _ = call("GET", "/api/analytics/revenue", cust)
check("16b", "Khach goi Analytics bi chan", s == 403, f"HTTP {s}")
s, r, _ = call("GET", "/api/analytics/reports/khong-ton-tai", admin)
check("16c", "Report khong ton tai -> 404", s == 404, f"HTTP {s} {r.get('code')}")
s, r, _ = call("GET", "/api/analytics/revenue?from=2026-12-01&to=2026-11-01", admin)
check("16d", "Khoang ngay nguoc (from > to) -> 400", s == 400, f"HTTP {s}")

# cleanup: cancel the pending COD order so stock is restored
call("PATCH", f"/api/orders/{pending['id']}/cancel", cust, {"reason": "E2E cleanup"})

print(f"\nTONG KET: {sum(results)}/{len(results)} PASS")

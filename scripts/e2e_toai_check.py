"""End-to-end checklist for Toai's modules (payment, notification, analytics, media).
Runs against a live backend at http://localhost:8082. Prints PASS/FAIL per step."""
import base64, json, os, time, urllib.error, urllib.request, uuid
import sys

sys.stdout.reconfigure(encoding="utf-8")  # product names may be Vietnamese; Windows console is cp1252

BASE = os.environ.get("API_BASE", "http://localhost:8082")
# Defaults match the dev values in application.properties; set the env vars for any other environment.
ADMIN_EMAIL = os.environ.get("ADMIN_EMAIL", "admin@ecommerce.com")
ADMIN_PASSWORD = os.environ.get("ADMIN_PASSWORD", "Admin@123")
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
s, r, _ = call("POST", "/api/auth/login", body={"email": ADMIN_EMAIL, "password": ADMIN_PASSWORD})
admin = r["data"]["accessToken"]

email = f"e2e_{uuid.uuid4().hex[:6]}@test.vn"
call("POST", "/api/auth/register", body={"email": email, "password": "Password@123", "fullName": "E2E Khach", "phone": "0900000000"})
s, r, _ = call("POST", "/api/auth/login", body={"email": email, "password": "Password@123"})
cust = r["data"]["accessToken"]
cust_id = r["data"]["user"]["id"]

email2 = f"e2e_{uuid.uuid4().hex[:6]}@test.vn"
call("POST", "/api/auth/register", body={"email": email2, "password": "Password@123", "fullName": "E2E Khac", "phone": "0911111111"})
s, r, _ = call("POST", "/api/auth/login", body={"email": email2, "password": "Password@123"})
other = r["data"]["accessToken"]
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
s, r, _ = call("GET", f"/api/notifications/users/{cust_id}", cust)
notes = r["data"]
check(2, "Trang thong bao: 1 thong bao IN_APP (khong bi nhan doi), status SENT",
      [n["channel"] for n in notes] == ["IN_APP"] and notes[0]["status"] == "SENT", f"{[n['channel'] for n in notes]}")

s, r, _ = call("PATCH", f"/api/notifications/{notes[0]['id']}/read", cust)
check(3, "Danh dau da doc", s == 200 and r["data"]["read"] is True, f"HTTP {s}")

s, r, _ = call("GET", f"/api/notifications/users/{other_id}", cust)
check(4, "Xem thong bao cua nguoi khac bi chan (IDOR)", s == 403, f"HTTP {s}")

s, r, _ = call("PATCH", f"/api/notifications/{notes[0]['id']}/read", other)
check(5, "Nguoi khac danh dau da doc bi chan", s == 403, f"HTTP {s}")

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
check("9a", "Chua dang nhap xem payment bi chan", s == 401, f"HTTP {s}")

s, r, _ = call("GET", f"/api/payments/orders/{vnp['id']}", other)
check("9b", "Nguoi khac xem payment cua don nay bi chan (IDOR)", s == 403, f"HTTP {s}")

# ---------- 9c-9d: COD delivered -> cash collected, customer told at each step ----------
delivered = place_order("COD")
for action in ("pay", "ship", "deliver"):
    call("PATCH", f"/api/orders/{delivered['id']}/{action}", admin)
s, r, _ = call("GET", f"/api/payments/orders/{delivered['id']}", cust)
check("9c", "Giao don COD -> payment COMPLETED", r["data"]["status"] == "COMPLETED", r["data"]["status"])

time.sleep(1.5)  # listener is @Async
s, r, _ = call("GET", f"/api/notifications/users/{cust_id}", cust)
titles = [n["title"] for n in r["data"]]
check("9d", "Co thong bao khi ship va khi giao (Observer)",
      f"Order Shipped #{delivered['id']}" in titles and f"Order Delivered #{delivered['id']}" in titles, titles[:2])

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
      and s2 == 200 and img == png and hdrs.get("X-Content-Type-Options") == "nosniff")  # header added by Spring Security
check(13, "Upload PNG that -> 201, luu .png, tai lai dung bytes + nosniff", ok,
      f"{media['storedFilename']} cache={hdrs.get('Cache-Control')}")

body, ct = multipart("anh.png", "image/png", png)
s, r, _ = call("POST", "/api/media/upload", admin, raw=body.replace(b'name="file"', b'name="other"'), ctype=ct)
check("13b", "Upload thieu part 'file' -> 400 (khong phai 500)", s == 400, f"HTTP {s}")

call("DELETE", f"/api/media/{media['id']}", admin)
s, _, _ = call("GET", media["url"])
check("13c", "Xoa anh -> URL tra 404", s == 404, f"HTTP {s}")

# ---------- 14-16: analytics ----------
place_order("VNPAY")             # prepaid, stays PAID -> counts as revenue
pending = place_order("COD")     # stays PENDING -> must NOT count

s, r, _ = call("GET", "/api/analytics/top-products?limit=3", admin)
check(14, "Top san pham (Template Method + hook chi giu don da ban), toi da 3", s == 200 and 1 <= len(r["data"]) <= 3,
      f"{[(p['productName'], p['totalUnitsSold']) for p in r['data']]}")

s, r, _ = call("GET", "/api/analytics/orders-by-status", admin)
check(15, "Bao cao trang thai don co TOTAL", s == 200 and r["data"]["metrics"]["TOTAL"] >= 1, f"TOTAL={r['data']['metrics']['TOTAL']}")

def is_sale(o):
    """Same rule as OrderReportGenerator.isSale: COD counts once DELIVERED (cash collected), prepaid once PAID."""
    if o["paymentMethod"] == "COD":
        return o["status"] == "DELIVERED"
    return o["status"] in ("PAID", "SHIPPING", "DELIVERED")


s, orders, _ = call("GET", "/api/orders", admin)
expected = sum(float(o["totalAmount"]) for o in orders["data"] if is_sale(o))
s, r, _ = call("GET", "/api/analytics/revenue", admin)
m = r["data"]["metrics"]
check(16, "Doanh thu khong tinh don PENDING, COD chi tinh khi da giao", abs(float(m["totalRevenue"]) - expected) < 0.01,
      f"totalRevenue={m['totalRevenue']} expected={expected:.0f}")

s, _, _ = call("GET", "/api/analytics/top-products?limit=abc", admin)
check("14b", "limit sai kieu -> 400 (khong phai 500)", s == 400, f"HTTP {s}")

s, _, _ = call("GET", "/api/analytics/revenue", cust)
check("16b", "Khach goi Analytics bi chan", s == 403, f"HTTP {s}")

# cleanup: cancel the pending COD order so stock is restored
call("PATCH", f"/api/orders/{pending['id']}/cancel", cust, {"reason": "E2E cleanup"})

print(f"\nTONG KET: {sum(results)}/{len(results)} PASS")
sys.exit(0 if all(results) else 1)  # non-zero on any FAIL, so CI or a shell && can rely on it

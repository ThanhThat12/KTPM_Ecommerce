# Review code nhánh `dev`: đề xuất tối ưu cho đơn giản, dễ đọc

- **Phạm vi:** toàn bộ backend trên `origin/dev` (commit `2ab4a8d`), đối chiếu với `TEAM_GUIDE.md`.
- **Trạng thái:** đây là bản **nhận xét**, chưa sửa code nào (riêng phần của Toại đã có PR #2, có ghi rõ chỗ nào đã sửa).
- **Nguyên tắc:** giữ nguyên các design pattern để thuyết trình, chỉ làm code gọn hơn và sửa lỗi thật. Không thêm thư viện, không đổi kiến trúc.

**Cách đọc nhãn:**

| Nhãn | Ý nghĩa |
|---|---|
| 🔴 Cao | Lỗi bảo mật hoặc sai dữ liệu, nên sửa trước khi demo |
| 🟠 Trung bình | Lỗi nghiệp vụ hoặc code rối đáng kể |
| ⚪ Thấp | Làm gọn, dễ đọc, sửa tài liệu |
| ✅ PR #2 | Đã sửa ở PR #2 (nhánh `feat/payment-notification-analytics-media`) |

Đường dẫn file tính từ `src/main/java/com/example/ecommerce/`.

---

## 1. Tóm tắt: những việc nên làm trước

| # | Mức | Vấn đề | Người phụ trách |
|---|---|---|---|
| 1 | 🔴 | **IDOR khắp nơi**: API nhận `{userId}` hoặc `{id}` từ URL/body mà không kiểm tra người gọi có phải chủ dữ liệu không (giỏ hàng, đơn hàng, checkout, hồ sơ user) | Quang, Tấn, Thật |
| 2 | 🔴 | `PATCH /api/orders/{id}/pay`: khách tự đánh dấu đơn của mình (hoặc của người khác) là đã thanh toán mà không trả tiền | Thật |
| 3 | 🔴 | Trừ kho không nguyên tử: 2 khách mua món cuối cùng cùng lúc thì bán quá số tồn | An |
| 4 | 🔴 | Flash Sale chỉ để hiển thị: giá sale không bao giờ được áp vào giỏ hàng | Tấn |
| 5 | 🟠 | Listener trừ kho chạy đồng bộ **sau khi** đơn đã lưu và đã thu tiền: hết hàng thì đơn PAID vẫn nằm trong DB mà khách nhận lỗi | An + Thật |
| 6 | 🟠 | Đơn COD không giao được nếu chưa "pay", và payment COD không bao giờ chuyển sang COMPLETED | Thật + Toại |
| 7 | 🟠 | `GlobalExceptionHandler` biến mọi lỗi tham số sai thành 500 | Quang |
| 8 | ⚪ | Một số chỗ trong `TEAM_GUIDE.md` mô tả khác code (dễ bị hỏi vặn khi bảo vệ) | Cả nhóm |

---

## 2. Vấn đề chung của cả nhóm

### 2.1 🔴 Kiểm tra quyền sở hữu (IDOR)
Hiện chỉ `WishlistController` làm đúng: lấy user từ token bằng `@AuthenticationPrincipal`. Các nơi còn lại lấy `userId` từ URL hoặc body, nên khách A thao tác được trên dữ liệu của khách B:

| Endpoint | Hậu quả |
|---|---|
| `GET/POST/PUT/DELETE /api/carts/{userId}...` | Xem, sửa, xoá giỏ của người khác |
| `POST /api/orders/checkout` (`request.userId()`) | Đặt đơn bằng giỏ của B, giao về địa chỉ của A, rồi xoá giỏ của B |
| `GET /api/orders/{id}`, `GET /api/orders/users/{userId}` | Xem đơn, địa chỉ, mã giao dịch của người khác |
| `PATCH /api/orders/{id}/cancel`, `/pay` | Huỷ hoặc "thanh toán" đơn của người khác |
| `GET/PUT /api/users/{id}`, `POST /api/users/{id}/addresses` | Xem và sửa email, số điện thoại, địa chỉ của người khác |
| `GET /api/shipping/shipments/orders/{orderId}` | Xem vận đơn của người khác |
| Payment / Notification / Media | ✅ PR #2 |

**Đề xuất (một cách cho cả nhóm, ngắn nhất):**
- Endpoint của chính mình: đổi sang `/me` và dùng `@AuthenticationPrincipal AuthenticatedUser me`, giống `WishlistController`.
- Endpoint có `{id}`: dùng hàm `AuthenticatedUser.canAccess(ownerId)` (đã có ở PR #2) hoặc `@PreAuthorize`:
  ```java
  @PreAuthorize("hasRole('ADMIN') or #id == authentication.principal.userId")
  @GetMapping("/users/{id}")
  ```
  `@EnableMethodSecurity` đã bật sẵn nhưng cả project chưa dùng `@PreAuthorize` lần nào.
- Frontend cần đổi URL tương ứng (`OrdersPage.jsx`, `CartCheckoutPage.jsx`...).

### 2.2 🟠 Listener đồng bộ và không có transaction
`@EventListener` chạy **cùng luồng** với `CheckoutFacade`. Thứ tự hiện tại là lưu đơn → thu tiền → xoá giỏ → phát `OrderPlacedEvent` → trừ kho. Nếu trừ kho lỗi (hết hàng do tranh chấp) thì đơn đã PAID vẫn nằm trong DB, giỏ đã bị xoá, mà khách lại nhận lỗi. MongoDB chạy standalone nên không có rollback.

**Đề xuất đơn giản nhất:** trong `CheckoutFacade`, trừ kho **trước** khi lưu đơn và thu tiền (kết hợp mục 3.2 của An). Event chỉ còn dùng cho thông báo. Khi thuyết trình Observer, nói rõ đây là listener đồng bộ và nêu giới hạn này.

### 2.3 🟠 `@Indexed(unique = true)` hiện không có tác dụng
`application.properties` chưa bật `spring.data.mongodb.auto-index-creation=true`, nên index unique cho SKU, slug, email... không được tạo. Tính duy nhất chỉ dựa vào bước `existsBy...` kiểm tra trước, và 2 request đồng thời vẫn tạo được bản trùng.
→ Thêm 1 dòng vào `application.properties`.

### 2.4 ⚪ Gọi đúng tên pattern
`PaymentGatewayFactory`, `NotificationSenderFactory` và `ShippingCarrierFactory` đều là **Simple Factory / Registry** (tra `EnumMap` từ danh sách bean Spring inject), không phải GoF Factory Method. Nên gọi là "Simple Factory kết hợp Spring IoC" để tránh bị hỏi vặn. Điểm cộng nên nhấn mạnh: thêm cổng thanh toán hay hãng vận chuyển mới **không phải sửa** factory (Open/Closed).

---

## 3. Nhận xét theo từng thành viên

### 3.1 Quang: `common/`, `user/`, `audit/`

**Đánh giá:** Bốn pattern (Builder, Chain of Responsibility, Interceptor, Refresh token rotation) đều có trong code và dễ chỉ ra. Lỗi chính là phân quyền (mục 2.1). Phần còn lại là code lặp nhỏ.

- 🔴 **Bảo mật**, `user/controller/UserController.java:60-80`: IDOR ở `/users/{id}` (xem mục 2.1).
- 🟠 **Lỗi**, `common/exception/GlobalExceptionHandler.java:37-43`: `@ExceptionHandler(Exception.class)` bắt luôn các lỗi chuẩn của Spring nên trả 500:
  - `?role=FOO` (sai kiểu) và thiếu `?role` → nên là 400;
  - sai URL → nên là 404; sai HTTP method → nên là 405;
  - lỗi lạ không được log, nên khó debug.

  → Thêm handler cho `MethodArgumentTypeMismatchException` và `MissingServletRequestParameterException` trả 400 (404/405 ✅ đã thêm ở PR #2), thêm `log.error` trong handler chung. Bốn handler đang lặp cùng một đoạn tạo response, nên gom vào một helper:
  ```java
  private ResponseEntity<ApiResponse<Void>> build(ErrorCode c, String msg) {
      return ResponseEntity.status(c.getStatus()).body(ApiResponse.error(c.getCode(), msg));
  }
  ```
- 🟠 **Đơn giản hoá**, `user/service/UserService.java:37,54,62,70,81`: đoạn tạo `AuthResponse` lặp 3 lần, `email.trim().toLowerCase()` lặp 3 nơi, `.role(CUSTOMER).active(true)` trùng với `@Builder.Default`. → Tách hai hàm `issueTokens(User)` và `normalizeEmail(String)`, bỏ 2 dòng thừa. Đây cũng là ví dụ tốt khi thuyết trình Builder: "giá trị mặc định do Builder lo".
- 🟠 **Đơn giản hoá**, `user/service/UserService.java:77-80` + `common/security/RefreshTokenService.java:32-46`: bước rotation tra DB 2 lần (`verify` rồi `revoke`). → Gom thành một method `rotate(token)`: verify → đánh dấu revoked → tạo token mới. Khi thuyết trình chỉ cần chỉ vào đúng method này.
- 🟠 **Đơn giản hoá**, `common/security/JwtService.java:27-28, 45-51, 112-134`: payload JSON được ghép tay bằng chuỗi và đọc lại bằng regex (khoảng 35 dòng khó đọc; email chứa dấu `"` sẽ bị đọc sai). → Dùng Jackson có sẵn trong Spring để ghi/đọc payload. Phần ký HMAC-SHA256 giữ nguyên để vẫn trình bày được.
- ⚪ **Đơn giản hoá**, `user/controller/AuthSessionController.java:36-38`: code tách `Bearer` (`substring(7)`) chép lại từ `JwtAuthenticationFilter`. → Một hàm static `JwtService.extractBearer(header)` dùng chung cho cả hai.
- ⚪ **Đơn giản hoá**, `common/security/TokenBlacklistService.java:18-34`: số `86400` hard-code ở 2 nơi, nhánh `expiresAt == null` không bao giờ chạy, `isBlacklisted` vừa kiểm tra vừa xoá. → Dùng thời hạn thật của token, để việc dọn dẹp cho `@Scheduled`:
  ```java
  public boolean isBlacklisted(String token) {
      Instant exp = blacklistedTokens.get(token);
      return exp != null && Instant.now().isBefore(exp);
  }
  ```
- ⚪ **Bảo mật**, `user/service/UserService.java`: `refreshAccessToken` không kiểm tra `user.isActive()` (trong khi `login` có kiểm tra). Đổi role không thu hồi token cũ, nên quyền cũ còn hiệu lực tới 24h. → Thêm kiểm tra active, gọi `revokeAllForUser` trong `updateRole`.
- ⚪ **Dễ đọc**, `common/security/SecurityConfig.java:88-96`: `writeJsonError` hard-code `COMMON_401`/`COMMON_403`, và thông báo lỗi khác với `ErrorCode.FORBIDDEN`. → Truyền `ErrorCode` vào hàm, để mã và thông báo lỗi chỉ có một nguồn.
- ⚪ **Dễ đọc**, `common/exception/ErrorCode.java`: `PAYMENT_FAILED` và `UNSUPPORTED_PAYMENT_METHOD` trùng mã `PAYMENT_400`. Constructor viết tay có thể thay bằng `@RequiredArgsConstructor`.
- ⚪ **Bảo mật**, `common/config/WebConfig.java:19-22`: `allowedOriginPatterns("*")` cùng `allowCredentials(true)`. → Chỉ cho `http://localhost:5173`, vì Vite đã proxy `/api`.
- ⚪ **Đơn giản hoá**, `audit/service/AuditService.java:16`: `record(...)` nhận 6 tham số String/int liên tiếp, dễ truyền nhầm thứ tự. → `record(AuthenticatedUser user, HttpServletRequest req, int status)`. Nên chuyển `AuditInterceptor` sang package `audit/interceptor/` cho khớp tên pattern.
- ⚪ **Tài liệu**, `TEAM_GUIDE.md`:
  - Tài liệu viết "ghi log mọi thao tác thay đổi", nhưng request bị Security chặn (401/403) và login/register **không** được ghi. Kịch bản demo "gọi API Admin bị 403 → xem Audit Logs" sẽ không thấy bản ghi đó.
  - Bảng phân công có **Singleton** nhưng không có mục nào giải thích. Gợi ý: mọi `@Service` là singleton bean, ví dụ `TokenBlacklistService` giữ một `ConcurrentHashMap` dùng chung.
  - Thứ tự ghi "xác thực JWT → kiểm tra blacklist" ngược với code (code kiểm blacklist trước).
  - `JwtServiceTest` chưa test rotation, blacklist hay token hết hạn.

**Điểm làm tốt:** `ApiResponse` dùng Builder kèm static factory; filter luôn gọi `doFilter`, đúng Chain of Responsibility; so chữ ký bằng `MessageDigest.isEqual` (constant-time); login không để lộ email nào đã tồn tại; `UserResponse` không trả `passwordHash`.

---

### 3.2 An: `product/`, `review/`, `search/`

**Đánh giá:** Code gọn, ba pattern (Builder, Observer, Specification) đều có thật. Lỗi nghiêm trọng nhất là trừ kho không nguyên tử.

- 🔴 **Lỗi**, `product/service/ProductService.java:118-128`: `deductStock` đọc → kiểm tra → `save()` cả document. Kho còn 1, hai khách checkout cùng lúc: cả hai đều đọc được 1 và cùng ghi 0, kết quả 2 đơn mà chỉ trừ 1 đơn vị. → Dùng câu update nguyên tử có điều kiện:
  ```java
  var q = Query.query(Criteria.where("_id").is(productId).and("stockQuantity").gte(quantity));
  var r = mongoTemplate.updateFirst(q, new Update().inc("stockQuantity", -quantity), Product.class);
  if (r.getModifiedCount() == 0) throw new BusinessException(ErrorCode.OUT_OF_STOCK);
  ```
  `restoreStock` cũng dùng `inc(+quantity)`. Cách này còn tránh được việc `save()` cả document ghi đè mất `averageRating` vừa được cập nhật.
- 🟠 **Lỗi**, `product/service/ProductInventoryListener.java:21-27`: listener chạy đồng bộ sau khi đơn đã lưu và đã thu tiền (xem mục 2.2).
- 🟠 **Lỗi**, `product/service/ProductService.java:97`: `updateProduct` ghi đè `stockQuantity` bằng giá trị lấy từ form. Admin mở form lúc kho 10, trong lúc đó bán mất 3, admin chỉ sửa giá rồi lưu thì kho quay lại 10. → Bỏ `stockQuantity` khỏi luồng update chung (tách thành thao tác "nhập kho" dùng `inc`).
- 🟠 **Đơn giản hoá**, `product/service/ProductService.java:76-88` + `ProductRepository.java:13-17`: `getAll` dùng `if/else if`, nên chỉ áp dụng được **một** bộ lọc, và trùng chức năng với `/api/search/products`. Đây chính là kiểu "bùng nổ `findBy...`" mà tài liệu dùng để biện minh cho Specification. → `GET /api/products` chỉ trả danh sách sản phẩm active, việc lọc để `/api/search` lo; xoá 3 method `findBy...`.
- 🟠 **Lỗi**, `review/service/ReviewService.java:40-63`: chặn review trùng bằng `exists...` rồi mới `save`. Bấm "Gửi" 2 lần nhanh sẽ tạo 2 review. → Thêm `@CompoundIndex(def = "{'userId':1,'productId':1}", unique = true)` (cần bật mục 2.3).
- ⚪ **Đơn giản hoá**, `review/service/ReviewService.java:45-48`: tải **toàn bộ** đơn của user về chỉ để kiểm tra một điều kiện. → Một derived query:
  ```java
  boolean existsByUserIdAndStatusAndItemsProductId(String userId, OrderStatus status, String productId);
  ```
- ⚪ **Lỗi**, `product/service/ProductRatingListener.java:22-28`: điểm trung bình được làm tròn rồi mới nhân ngược với số review, nên sai số cộng dồn. → Lưu thêm `ratingSum`, chỉ làm tròn khi hiển thị.
- ⚪ **Lỗi**, `product/service/ProductService.java:72-74`: API public vẫn trả sản phẩm đã xoá mềm (`active=false`), và vẫn cho review sản phẩm đó.
- ⚪ **Đơn giản hoá**, `product/service/ProductService.java:31-35, 59-61`: slug được chuẩn hoá 2 lần; `.active(true)` thừa; các toán tử ba ngôi null-check có thể thay bằng `Objects.requireNonNullElse(...)`.
- ⚪ **Đơn giản hoá**, `search/service/ProductSearchService.java:26-37`: phần chuẩn hoá page/size/sort đưa vào compact constructor của record `ProductSearchCriteria`. `Query.of(query).limit(-1).skip(-1)` thừa. Controller có thể bỏ 10 `@RequestParam`, để Spring tự bind vào record.
- ⚪ **Lỗi**, `search/service/ProductSearchService.java:39`: sort một trường, nhiều sản phẩm cùng giá thì sản phẩm có thể bị lặp hoặc mất giữa các trang. → `.and(Sort.by("_id"))`.
- ⚪ **Bảo mật**, `review/dto/ReviewResponse.java:10`: API public trả về `userId` nội bộ của người đánh giá, nên bỏ.
- ⚪ **Tài liệu**: lý do Observer "tránh circular dependency" không đúng với code (`ReviewService` vẫn inject `ProductService`). → Sửa thành "giảm coupling, thêm subscriber mới không phải sửa nơi phát sự kiện (Open/Closed)". Nên ghi thêm điểm cộng: keyword được `Pattern.quote` nên chống được regex injection, và luôn lọc `active = true`.

**Điểm làm tốt:** `ProductSpecification` ngắn, dễ trình bày, chống regex injection; sort có whitelist, size giới hạn 100; DTO dùng `record` kèm `from(...)`.

---

### 3.3 Tấn: `cart/`, `wishlist/`, `flashsale/`

**Đánh giá:** Phần Strategy + Decorator làm đúng sách, rất hợp để thuyết trình. Lỗi nằm ở lớp ngoài: IDOR ở giỏ hàng, và Flash Sale chưa được nối vào giỏ.

- 🔴 **Bảo mật**, `cart/controller/CartController.java:32-70`: IDOR (xem mục 2.1). → Làm giống `WishlistController`:
  ```java
  @GetMapping("/carts/me")
  public ResponseEntity<...> getCart(@AuthenticationPrincipal AuthenticatedUser me,
                                     @RequestParam(required = false) String voucherCode) {
      return ResponseEntity.ok(ApiResponse.ok(cartService.getCartSummary(me.getUserId(), voucherCode)));
  }
  ```
- 🔴 **Lỗi**, `flashsale/service/FlashSaleService.java:69-73`: `getRunningSaleForProduct` không được gọi ở đâu, `soldQuantity` cũng không bao giờ tăng. Banner hiện giá sale, nhưng thêm vào giỏ vẫn tính giá gốc. → Dùng trong `CartService.addItem`:
  ```java
  BigDecimal price = flashSaleService.getRunningSaleForProduct(product.getId())
          .map(FlashSale::getSalePrice).orElse(product.getPrice());
  ```
  Nếu không kịp làm thì xoá method chết này và ghi rõ trong tài liệu rằng Flash Sale chỉ để hiển thị.
- 🟠 **Lỗi**, `cart/service/CartService.java:76, 105`: `unitPrice` bị "đóng băng" lúc thêm vào giỏ. Admin tăng giá thì khách vẫn checkout với giá cũ. → Làm mới giá trong `buildSummary` trước khi tính tiền.
- 🟠 **Đơn giản hoá**, `cart/service/pricing/{Vip,Voucher,ShippingFee}Decorator.java`: cả 3 decorator lặp cùng khung tạo `describeBreakdown`, và tính discount 2 lần. → Đưa phần chung lên `PriceDecorator`, mỗi decorator chỉ còn phần riêng của mình. Code ngắn khoảng một nửa, pattern lại nổi bật hơn:
  ```java
  public abstract class PriceDecorator implements PriceCalculator {
      protected final PriceCalculator wrapped;
      public final List<String> describeBreakdown() {
          List<String> lines = new ArrayList<>(wrapped.describeBreakdown());
          lines.add(describe(wrapped.calculate()));
          return lines;
      }
      protected abstract String describe(BigDecimal before);
  }
  ```
- 🟠 **Lỗi**, `flashsale/service/FlashSaleService.java:29-60`: không chặn 2 đợt sale trùng giờ cho cùng một sản phẩm; khi trùng thì `findFirst()` lấy ngẫu nhiên một đợt. → Kiểm tra trùng khoảng thời gian trước khi lưu. Hai dòng `.soldQuantity(0)` và `.active(true)` thừa vì đã có `@Builder.Default`.
- 🟠 **Lỗi**, `wishlist/service/WishlistService.java:46-51`: `moveToCart` xoá khỏi wishlist **trước** rồi mới thêm vào giỏ. Hết hàng thì khách nhận lỗi mà sản phẩm đã mất khỏi wishlist. → Đảo thứ tự: `addItem` trước, `removeProduct` sau.
- 🟠 **Bảo mật**, `cart/controller/CartController.java:78-81`: `GET /api/vouchers` trả cả voucher hết hạn hoặc nội bộ cho mọi khách. → Chỉ cho ADMIN, hoặc lọc voucher còn hiệu lực.
- ⚪ **Lỗi**, `cart/service/CartService.java:122-141`: `createVoucher` không kiểm tra giá trị. FIXED với giá trị âm làm tổng tiền **tăng**; PERCENTAGE 150% hay ngày hết hạn đã qua cũng được chấp nhận. Trường `active` không có API nào tắt được, nên câu check ở dòng 151 là code chết.
- ⚪ **Đơn giản hoá**, `cart/service/CartService.java:55-88`: `addItem` kiểm tra tồn kho 2 lần và có 2 nhánh gần giống nhau. → Tách hàm `findItem(cart, productId)` (dùng lại cho `updateItem`) và chỉ kiểm tra một lần.
- ⚪ **Dễ đọc**, `cart/service/pricing/PercentageDiscountStrategy.java:12-20`: viết thẳng bằng `discount.min(max)`, và làm tròn về đồng (`scale 0`) thay vì `85500.00`.
- ⚪ **Lỗi**, `wishlist/service/WishlistService.java:53-58`: sản phẩm bị xoá mềm vẫn hiện trong wishlist; một id không tồn tại làm cả wishlist lỗi; mỗi sản phẩm một query (N+1).
- ⚪ **Tài liệu**:
  - `ShippingFeeDecorator` so ngưỡng miễn ship với số tiền **sau** giảm giá, không phải subtotal như Javadoc ghi. Đây là ví dụ hay để giải thích "vì sao thứ tự decorator quan trọng".
  - Kịch bản demo dùng mã `SALE10` nhưng không có seed, nên cần thêm bước "Admin tạo voucher SALE10" trước khi demo.
  - Test mới có nhánh PERCENTAGE; nên thêm test FIXED và test trần `maxDiscountAmount`.

**Điểm làm tốt:** `resolveStrategy` dùng switch expression (thêm loại voucher mà quên xử lý thì compiler báo lỗi); dùng `BigDecimal` và `compareTo` xuyên suốt; discount không bao giờ âm; `WishlistController` dùng `/me` đúng chuẩn.

---

### 3.4 Thật: `order/`, `shipping/`

**Đánh giá:** Cả 5 pattern (Facade, State, Chain of Responsibility, Observer, Strategy + Adapter + Factory) đều có, ngắn gọn, dễ chỉ ra. Lỗi lớn là phân quyền và luồng COD.

> ✅ PR #2 đã sửa: `cancelOrder` lưu đơn CANCELLED **trước** khi hoàn tiền (refund lỗi thì mất sự kiện, không hoàn kho).

- 🔴 **Bảo mật**, `order/controller/OrderController.java:30-73` + `order/service/facade/CheckoutFacade.java:50`: checkout dùng `request.userId()` từ body; get, cancel và pay không kiểm tra chủ đơn (xem mục 2.1). → Gom vào một hàm `OrderService.getOwnedOrder(orderId, me)` dùng lại cho cả get, cancel và pay.
- 🔴 **Bảo mật/Lỗi**, `order/controller/OrderController.java:51-54`: `PATCH /{id}/pay` không nằm trong nhóm ADMIN và không gọi `PaymentService`. Khách đặt COD, bấm "Thanh toán ngay" là đơn thành PAID dù chưa trả đồng nào, còn bản ghi Payment vẫn PENDING. → Chuyển sang chỉ ADMIN (xác nhận đã thu tiền COD), hoặc bỏ hẳn (xem ý tiếp theo).
- 🟠 **Lỗi**, `order/service/state/PendingOrderState.java`: COD đứng ở PENDING, mà PENDING không cho `ship()`. Vì vậy admin không giao được đơn COD nếu chưa "pay", trong khi COD nghĩa là thu tiền **khi giao**. Đây cũng là lý do frontend phải có nút "Thanh toán". → Cho phép ship đơn COD từ PENDING; khi `deliver` thì chuyển payment COD sang COMPLETED (cần phối hợp với Toại, xem mục 3.5):
  ```java
  @Override public void ship(Order order) {
      if (order.getPaymentMethod() != PaymentMethod.COD) OrderState.super.ship(order);
      else order.setStatus(OrderStatus.SHIPPING);
  }
  ```
- 🟠 **Lỗi**, `order/service/facade/CheckoutFacade.java:85-112`: trừ kho xảy ra sau khi lưu đơn và thu tiền (xem mục 2.2). → Gọi `productService.deductStock` **trước** khi lưu đơn.
- 🟠 **Lỗi**, `shipping/service/ShippingService.java:37-68`: `createShipment` chỉ kiểm tra đơn có tồn tại, nên tạo được vận đơn cho đơn CANCELLED/PENDING, và tạo được nhiều vận đơn cho một đơn. Khi đó `findByOrderId` (trả về `Optional`) ném lỗi 500. Tạo vận đơn cũng không chuyển đơn sang SHIPPING. → Gọi `orderService.shipOrder(orderId)` ở đầu hàm: State pattern tự chặn sai trạng thái và tự chuyển sang SHIPPING. Một dòng sửa được cả ba lỗi.
- ⚪ **Đơn giản hoá**, `order/service/facade/CheckoutFacade.java:53-112`: hàm `checkout` dài khoảng 60 dòng. → Tách thành các hàm private đặt tên theo từng bước, để khi thuyết trình đọc `checkout()` thấy đúng các bước của Facade:
  ```java
  validate(user, cart, request);
  Order order = orderRepository.save(buildOrder(user, cart, request));
  pay(order);
  cartService.clearCart(user.getId());
  publishPlaced(order);
  ```
- ⚪ **Đơn giản hoá**, `order/service/OrderService.java:49-65`: `markAsPaid`, `shipOrder` và `deliverOrder` lặp cùng 3 dòng. → Một helper `transition(id, OrderState::ship)` làm State pattern nổi bật hơn.
- ⚪ **Đơn giản hoá**: đoạn map `OrderItem` → `OrderItemSnapshot` lặp ở `OrderService:78-80` và `CheckoutFacade:100-102`. → `order.toSnapshots()`.
- ⚪ **Đơn giản hoá**: `cancel` trong `PendingOrderState` và `PaidOrderState` giống hệt nhau. → Một helper chung.
- ⚪ **Dễ đọc**, `order/service/validation/ShippingAddressValidator.java:17-19`: validator địa chỉ lại kiểm tra luôn `paymentMethod`, sai tinh thần "mỗi mắt xích một trách nhiệm". → Tách `PaymentMethodValidator` (khoảng 6 dòng). Đây cũng là ví dụ minh hoạ "thêm mắt xích mới mà không sửa code cũ".
- ⚪ **Đơn giản hoá**, `shipping/service/adapter/{Ghn,Ghtk,Express}CarrierAdapter.java`: 3 class gần giống hệt nhau, chỉ khác prefix và strategy. → Một `abstract class BaseCarrierAdapter` chứa phần chung, mỗi adapter con chỉ còn constructor.
- ⚪ **Test**, `OrderStateTest`: chưa test quy tắc "chỉ huỷ được khi PENDING/PAID". → Thêm `@ParameterizedTest @EnumSource`.
- ⚪ **Tài liệu**:
  - Strategy ghi "tính cước theo cân nặng & thành phố", nhưng thành phố chỉ ảnh hưởng số ngày giao, không ảnh hưởng cước.
  - Facade ghi "6 thành phần" nhưng liệt kê 7. "Chuyển PAID" chỉ đúng khi payment COMPLETED (COD thì không).
  - Kịch bản demo "PAID → SHIPPING → tạo vận đơn GHN" mô tả như một chuỗi, nhưng tạo vận đơn hiện không đổi trạng thái đơn.
  - Tổng tiền đơn chỉ cộng phí ship cố định 30.000đ (của `ShippingFeeDecorator`), **không** dùng giá báo của hãng vận chuyển hiển thị ở Checkout. Nên ghi rõ để khỏi bị hỏi.

**Điểm làm tốt:** State dùng default method ném lỗi kèm `EnumMap`, rất dễ trình bày; Facade giữ controller checkout chỉ 1 dòng; chain có `linkWith` fluent; factory tự gom bean adapter.

---

### 3.5 Toại: `payment/`, `notification/`, `analytics/`, `media/`

**Đánh giá:** Bản `dev` gốc có cấu trúc pattern sạch, nhưng để hở API: ai đăng nhập cũng tự tạo được payment COMPLETED, hoàn tiền đơn của người khác, gửi thông báo cho bất kỳ ai, upload file bất kỳ. **PR #2 đã sửa gần hết**, nhưng lại thêm hơi nhiều thứ ở analytics.

**Đã sửa ở PR #2:**
- ✅ 🔴 `payment/controller/PaymentController.java:26-35`: bỏ `POST /api/payments` và `POST .../refund` công khai; chặn tạo payment trùng cho một đơn (trùng thì `findByOrderId` lỗi 500).
- ✅ 🔴 IDOR ở các endpoint đọc payment và notification; `POST /api/notifications` chỉ ADMIN.
- ✅ 🟠 `refundByOrderId` xét theo trạng thái: COMPLETED → REFUNDED, PENDING → CANCELLED, FAILED → bỏ qua, các trạng thái khác bị từ chối (chống hoàn tiền 2 lần).
- ✅ 🟠 `OrderNotificationListener` chạy `@Async`, lỗi thông báo không làm hỏng checkout.
- ✅ 🟠 Doanh thu chỉ tính PAID/SHIPPING/DELIVERED (trước đây tính cả đơn PENDING).
- ✅ 🟠 Upload chỉ ADMIN, nhận diện ảnh bằng magic bytes, giới hạn 5MB.
- ✅ ⚪ Gom 3 lần `orderRepository.findAll()` vào `AbstractOrderReportGenerator`; top-products đi theo Template Method.

**Chưa sửa:**
- 🟠 **Lỗi**, `PaymentService` + `OrderService.markAsPaid`: đơn COD được đánh dấu PAID nhưng Payment vẫn PENDING. Huỷ đơn sau đó thì payment thành "voided before collection" dù thực tế đã thu tiền. → Thêm `markCollected(orderId)` (PENDING → COMPLETED) và gọi từ `markAsPaid` hoặc `deliverOrder` (phối hợp với Thật, mục 3.4).
- 🟠 **Lỗi**, `notification/service/NotificationService.java`: mỗi sự kiện lưu 2 bản ghi (EMAIL và IN_APP), và trang Thông báo hiển thị cả hai, nên mỗi đơn hiện 2 thẻ; `countUnread` cũng đếm gấp đôi. → Trang Thông báo chỉ lấy kênh `IN_APP`:
  ```java
  List<Notification> findByUserIdAndChannelOrderByCreatedAtDesc(String userId, NotificationChannel channel);
  ```

**PR #2 có chỗ phức tạp hơn mức cần (nên rút gọn):**
- 🟠 **Đơn giản hoá**, `analytics/`: PR thêm 7 class (`ReportCriteria`, `ReportInfo`, `RevenuePoint`, `ReportGeneratorRegistry`, `AnalyticsOrderReader`, `AbstractOrderReportGenerator`, `RevenueTimelineReportGenerator`) cùng 2 bộ API song song, trong khi frontend chỉ gọi 3 endpoint cũ. → Chọn **một** trong hai hướng:
  - (a) giữ 3 endpoint cũ, bỏ Registry, `ReportInfo`, `/reports` và `RevenueTimeline`;
  - (b) chỉ giữ `/reports/{key}` và sửa frontend.

  `AnalyticsOrderReader` có thể thay bằng `OrderRepository.findByCreatedAtBetween(...)`.
- ⚪ **Dễ đọc**, `analytics/service/template/TopProductReportGenerator.java:52-55`: `topProducts()` gọi thẳng `fetchRawData` rồi `filter`, bỏ qua `generate()`, tức là đi vòng qua chính khung Template Method đang muốn trình bày. → Endpoint cũ nên đọc `generate(criteria).metrics().get("products")`.
- ⚪ **Đơn giản hoá**, `notification/service/OrderNotificationListener.java:43-55`: lỗi đang được bắt 3 lớp (`@Async`, try/catch trong `send`, rồi `safeSend`). → Bỏ `safeSend`.
- ⚪ **Đơn giản hoá**: các endpoint frontend chưa dùng: `/api/payments/me` trùng với `/users/{userId}`, `/notifications/me/unread-count`, `/me/read-all`, `GET /api/media`. Giữ lại nếu frontend sắp làm, không thì bỏ. Header `nosniff` đặt tay ở `MediaController` là thừa, vì Spring Security đã tự thêm.
- ⚪ **Dễ đọc**: Javadoc của `PaymentService` và `PaymentStatus` hơi dài; rút còn 1 dòng, vì `switch` đã tự thể hiện bảng chuyển trạng thái.

**Tài liệu:**
- ⚪ Mục Toại trong `TEAM_GUIDE.md` vẫn mô tả bản cũ: `generate()` không tham số, có 2 report, listener chưa `@Async`, chưa có SMS, `NotificationStatus`, payment `CANCELLED` hay magic bytes. Cần cập nhật sau khi PR #2 được merge.
- ⚪ "Factory Method" nên gọi là Simple Factory (xem mục 2.4).

**Điểm làm tốt:** factory dùng `EnumMap` từ `List<Adapter>` do Spring inject, rất dễ demo OCP; `generate()` là `final`, có hook `filter`; `LocalFileStorageAdapter` chống path traversal và đặt tên file bằng UUID từ đầu; PR #2 có test đủ cho từng module.

---

## 4. Thứ tự sửa đề xuất

1. **Bảo mật (mục 2.1)**: mỗi người sửa controller của mình theo cùng một mẫu `/me` + `canAccess`. Thật sửa `/pay` trước vì đây là lỗi "mua không trả tiền".
2. **Dữ liệu sai**: trừ kho nguyên tử (An), trừ kho trước khi lưu đơn (Thật), bật `auto-index-creation` (1 dòng).
3. **Nghiệp vụ demo**: luồng COD (Thật + Toại), giá Flash Sale (Tấn), tạo vận đơn chuyển trạng thái đơn (Thật), thông báo bị nhân đôi (Toại).
4. **Làm gọn code**: gom decorator (Tấn), tách `checkout()` (Thật), helper `issueTokens` / `rotate` / `build` (Quang), rút gọn analytics ở PR #2 (Toại).
5. **Cập nhật `TEAM_GUIDE.md`** theo các ghi chú "Tài liệu" ở trên, đặc biệt là tên pattern (Simple Factory) và các kịch bản demo (voucher `SALE10`, Audit Logs, COD).

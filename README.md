# IceCore 26.3 (fork Paper)

Fork của PaperMC/Paper bản 26.3, package `icestudio.icecore`.
Khung build lấy từ cấu hình của Folia 26.3 (paperweight 2.0.0-beta.24, JDK 25, Gradle 9.8.1).

- `paperRef` trong `gradle.properties` ghim commit Paper `d03ab77e914d61aa060b81646b40ac4221391ba9` (đúng bản bạn tải).
- `icecore-common/` là lõi Java thuần (cấu hình, anti-lag, profiler, pool async), được nạp vào server qua `srcDir`.
- Bản build đầu tiên là Paper 26.3 mang thương hiệu IceCore, đã nối lõi dùng chung vào server (xem bên dưới).
  Chưa có patch tối ưu entity/chunk/mạng: các patch đó cần mã Minecraft giải nén, chỉ có sau `applyAllPatches`.

## Đã nối lõi vào server (v0.3)

Tất cả chỉ chạm vào các file Java do Paper tự viết (không chạm mã Minecraft), nên đã kiểm tra được khớp ngữ cảnh:

| Việc | Nơi nối | Cách hoạt động |
|---|---|---|
| Khởi tạo lõi | `CraftServer` (cuối phần tạo plugin manager) | Đọc `config/icecore.yml`, tạo pool async, anti-lag, profiler; tự tắt pool khi JVM thoát |
| Tín hiệu mỗi tick | `PaperEventManager.callEvent` | Bắt `ServerTickEndEvent` (Paper bắn mỗi tick, có sẵn thời gian tick tính bằng ms) rồi đẩy vào anti-lag |
| Profiler theo plugin | `PaperEventManager` và `CraftScheduler` | Đo thời gian listener sự kiện đồng bộ và task đồng bộ của từng plugin |
| Hiệu ứng anti-lag | `IceCoreHooks.applyAntiLag` | Giảm simulation distance, tầm kích hoạt entity (`SpigotWorldConfig`) và giới hạn mob của mọi world theo mức, về mức 0 thì khôi phục giá trị gốc |
| Lệnh `/icecore` | `PaperCommands` | `status`, `profiler [n]`, `bench ...`, `backup now`, `reload`; quyền `icecore.command` (mặc định OP) |

Lưu ý:
- Số đo profiler của một plugin gồm cả thời gian xử lý sự kiện lồng nhau do plugin đó gây ra.
- Hiệu ứng anti-lag gồm simulation distance, mob cap và tầm kích hoạt entity. Với tầm kích hoạt, loại nào Paper đặt
  `<= 0` (tắt) thì giữ nguyên, loại nào dương thì nhân với hệ số nhưng không thấp hơn 2. Nếu bạn chạy `/paper reload`
  trong lúc anti-lag đang ở mức cao, giá trị cấu hình mới ghi đè hiệu ứng cho tới lần đổi mức kế tiếp.
- Anti-lag ghi đè simulation distance và spawn limit của world khi đang ở mức cao; plugin khác đổi các giá trị này
  trong lúc đó sẽ bị khôi phục về giá trị gốc khi anti-lag hạ về mức 0.

Cách thử sau khi có jar: chạy server, vào game hoặc console gõ `icecore status`, rồi `icecore profiler`.

## Tính năng thêm trong v0.7

Tất cả viết bằng Java thuần và API Bukkit, không chạm mã Minecraft.

**Sao lưu tự động** (`backup.*` trong `icecore.yml`, mặc định TẮT):
- Mỗi `interval-minutes` phút luồng chính chạy `save-off` và `save-all flush` (chặn vài giây, có chủ ý), rồi giao việc
  nén thư mục các world cho luồng async mức ưu tiên thấp. Xong thì chạy `save-on`.
- `save-on` luôn được chạy lại kể cả khi nén lỗi hoặc quá 30 phút. Nếu server sập giữa chừng, lần khởi động sau
  lưu thế giới tự bật lại bình thường.
- File zip ghi tạm rồi mới đổi tên, nên không để lại bản dang dở. Nén ở mức nhanh nhất để đỡ tốn CPU điện thoại.
- Giữ `keep` bản mới nhất; chỉ xóa file tên `icecore-backup-*.zip`, không đụng file khác trong thư mục.
- Chạy ngay một lần: `/icecore backup now`. Kết quả ghi vào log và hiện ở `/icecore status`.
- Nên khôi phục thử một bản trước khi tin vào nó.

**Phát hiện tick bị đứng** (`watchdog.*`, mặc định BẬT, ngưỡng 2000 ms): khi một tick không xong đúng hạn, ghi log
kèm 30 dòng vị trí mã luồng chính đang chạy, mỗi lần đứng chỉ ghi một lần. Không dừng hay ngắt server.
Tự tạm ngưng khi đang sao lưu và khi server đang tắt.

**`/icecore status` đầy đủ hơn:** heap, số lần và thời gian GC, tải CPU, nhiệt độ (nếu Android cho phép đọc), số
người chơi, entity, chunk và block entity từng world.

**Tự khởi động lại khi sập:** `ICECORE_AUTORESTART=1 ./scripts/start.sh icecore.jar`. Thoát bình thường (lệnh `stop`)
thì dừng hẳn; sập 3 lần liên tiếp mà mỗi lần chạy chưa tới 60 giây thì bỏ cuộc.

## Lấy mã Minecraft để viết tối ưu

Job `build` có bước "Gom ma nguon Minecraft" và tải lên artifact `minecraft-sources-subset`. Bản v0.5 gom được
các file ở trạng thái CHƯA có patch tính năng của Paper (thiếu Moonrise, Entity Activation Range...), nên không đủ để
viết patch cho chunk và entity. Từ v0.6 bước này ghi thêm `INFO.txt` (vị trí thư mục, dấu hiệu patch tính năng đã áp,
git log) và gom mọi bản tìm thấy theo đúng đường dẫn đầy đủ. Tải artifact mới và gửi lại cho mình.

## Đo hiệu năng (`/icecore bench`)

Để biết mỗi tối ưu có thật sự giúp không, đo trước và sau trong cùng điều kiện:

```
/icecore bench spawn 200 zombie    tạo 200 zombie quanh điểm spawn (không lưu; cũng có villager, cow; tối đa 500)
/icecore bench start 120           đo 120 giây (10 đến 600, mặc định 60)
/icecore bench clear               xóa sinh vật thử tải
/icecore bench stop                hủy phiên đo đang chạy
```

Kết quả gồm MSPT trung bình, p50, p95, p99, tối đa và tỉ lệ tick vượt 50 ms. Quy trình nên giữ cố định:
1. Dùng cùng một world (cùng seed), không có người chơi nào khác, cùng số sinh vật thử tải.
2. Tắt `antilag.enabled` trong `icecore.yml` khi đo so sánh (anti-lag đổi tải giữa chừng làm kết quả lệch;
   lệnh sẽ cảnh báo nếu anti-lag đang ở mức cao).
3. Chờ khoảng 30 giây sau khi tạo sinh vật rồi mới đo, và đo ít nhất 3 lần để thấy độ dao động.
4. Với bản Paper gốc (không có `/icecore`), dùng `/mspt` hoặc Spark để lấy số tương đương. Con số chỉ so sánh
   được khi đo cùng máy, cùng cấu hình và cùng mức nhiệt của điện thoại.

## IceCore Proxy (thay Velocity)

`icecore-proxy/` là bản fork của PaperMC/Velocity (nhánh `dev/4.0.0`, commit ghi trong `icecore-proxy/ICECORE-PROXY.md`),
đã đổi tên thành `IceCore Proxy`, nhà phát hành `IceStudio`, tắt telemetry bStats mặc định. Đây là một jar RIÊNG,
không gộp vào jar server (proxy và server là hai chương trình khác nhau); workflow có job `proxy` build riêng.
Chưa có tối ưu hay tính năng riêng nào ở phía proxy: hiện nó là Velocity mang thương hiệu IceCore.
**Đang tạm gác**: job build proxy chỉ chạy khi bấm "Run workflow" thủ công trên GitHub; mã vẫn nằm trong repo.

Nối proxy với server IceCore (theo tài liệu Velocity/Paper, kiểm tra lại khi cấu hình):
1. Proxy: `velocity.toml` đặt `player-info-forwarding-mode = "modern"`; file `forwarding.secret` sinh ra cạnh jar.
2. Server: `server.properties` đặt `online-mode=false`; `config/paper-global.yml` mục `proxies.velocity`:
   `enabled: true`, `online-mode: true`, `secret:` dán nội dung `forwarding.secret`.
3. Cho phép chỉ proxy kết nối vào server (tường lửa hoặc chỉ nghe localhost) vì server tắt online-mode.
4. Chạy `./scripts/start-proxy.sh icecore-proxy.jar` (cần Java 25).

## Đổi thương hiệu (IceCore / IceStudio)

Đã đổi:
- Tên phần mềm `IceCore`, brand-id `icestudio:icecore`, nhà phát hành `IceStudio` trong manifest của jar
  (nên `/version`, tên server trong API `Bukkit.getName()` và brand hiển thị ở F3 đều là IceCore).
- Tên project Gradle, nhóm `icestudio.icecore`, tên jar, tên fork trong paperweight.
- `PaperVersionFetcher`: tắt hẳn việc gọi ra papermc.io và GitHub để kiểm tra cập nhật (bản tự dựng không có máy chủ cập nhật).
- `Metrics` (bStats): mặc định tắt, tên phần mềm `IceCore`.
- Tiêu đề trong các file cấu hình ghi IceCore thay vì Paper.

Cố ý giữ nguyên (đổi sẽ làm hỏng plugin hoặc dữ liệu cũ):
- Tên package `org.bukkit`, `io.papermc.paper`, `com.destroystokyo.paper`: plugin gọi trực tiếp các lớp này.
- Tên file cấu hình `paper-global.yml`, `paper-world-defaults.yml`, `paper-world.yml`: code di chuyển dữ liệu thế giới
  cũ cũng dùng các tên này, đổi một nửa sẽ gây lỗi.
- Lệnh `/paper`: nhiều hướng dẫn và plugin dựa vào nó.
- Giấy phép và ghi công: Paper, Folia, Velocity là mã nguồn mở (GPL/MIT tùy phần), phải giữ thông báo bản quyền gốc.
  Đổi tên thương hiệu là được, xóa ghi công thì không.

## Đã kiểm tra
- Ba patch build (`icecore-server`, `icecore-api`, `icecore-checkstyle`) và ba patch đổi thương hiệu
  (`PaperVersionFetcher`, `Metrics`, `PaperConfigurations`) đều áp sạch lên mã Paper 26.3 đó.
  Chưa biên dịch được phần Java đã patch vì cần chạy `applyAllPatches` trước.
- `icecore-common` biên dịch và qua 84 kiểm tra trên JDK 21.
- Các lớp phía server (`IceCoreHooks`, `IceCoreCommand`, `BenchLoad`, `BackupJob`) biên dịch sạch với bộ stub dựng theo chữ ký API đã kiểm tra
  trong mã nguồn Paper; chưa biên dịch với thư viện thật.

## Chưa kiểm tra
- Chưa chạy Gradle (`applyAllPatches`, `createPaperclipJar`) vì nơi mình viết không có mạng.
  Nếu lỗi, gửi mình log và mình sửa.

## Cách build

### Cách 1 (khuyên dùng): GitHub Actions, không cần JDK 25 trên điện thoại
1. Tạo repo GitHub tên IceCore, đẩy toàn bộ thư mục này lên (xem lệnh bên dưới).
2. Vào tab Actions, chờ workflow "Patch and Build" chạy xong (lần đầu khá lâu).
3. Tải artifact `icecore-26.3`, đổi tên jar thành `icecore.jar`.

```
git init -b main
git add -A
git update-index --chmod=+x gradlew scripts/start.sh scripts/start-proxy.sh icecore-proxy/gradlew
git commit -m "IceCore 26.3 scaffold"
git remote add origin https://github.com/<tên-bạn>/IceCore.git
git push -u origin main
```

### Cách 2: build trên máy (cần JDK 25, git, khoảng vài GB RAM trống cho Gradle)
```
git init -b main && git add -A && git commit -m init   # bắt buộc là repo git có commit
./gradlew applyAllPatches
./gradlew createPaperclipJar
```
Jar nằm ở `icecore-server/build/libs/`.

## Chạy
```
./scripts/start.sh icecore.jar
```
Lần đầu cần đồng ý EULA (`eula=true`). Bản 1.21.11 sẽ là nhánh riêng `ver/1.21.11`, dùng Java 21
(đặt `ICECORE_MIN_JAVA=21`).

## Bước tiếp theo
Sau khi `applyAllPatches` chạy được, gửi mình log. Mình sẽ cần một số file mã nguồn trong
`paper-server/src/minecraft/java` (ví dụ `MinecraftServer.java`) để viết patch gắn `IceCoreRuntime`
vào vòng tick.

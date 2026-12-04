# IceCore Proxy

Bản fork của PaperMC/Velocity (giấy phép GPLv3, xem `LICENSE`), dùng làm proxy nối nhiều server IceCore.

- Nguồn gốc: PaperMC/Velocity nhánh `dev/4.0.0`, commit `189dc72805e269f273874385225d86bdf06b0724` (version 4.3.2-SNAPSHOT).
- Yêu cầu: JDK 25. Build: `./gradlew :velocity-proxy:shadowJar`, jar nằm ở `proxy/build/libs/`.
- Giữ nguyên: tên project Gradle, package `com.velocitypowered`, file `velocity.toml`, lệnh `/velocity`
  (plugin Velocity và hướng dẫn hiện có dựa vào các tên này), cùng thông báo bản quyền gốc.

## Thay đổi so với bản gốc
1. Manifest: `Implementation-Title` = `IceCore Proxy`, `Implementation-Vendor` = `IceStudio`.
   Tên này hiện ở log khởi động, lệnh `/velocity` và brand gửi cho client.
2. Giá trị dự phòng trong `VelocityServer.getVersion()` cùng tên mới.
3. bStats (telemetry) mặc định tắt.

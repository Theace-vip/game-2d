# Game 2D nhiều người chơi trên lưới (BT05 – Nhóm 05)

Ứng dụng Java Swing: nhiều người cùng chơi trên một bàn lưới 30 × 20, ăn vật phẩm để lấy điểm, tấn công để làm choáng người khác. Mỗi ván **2 phút 30 giây (150 giây)**. Vị trí đi bằng **UDP**, đăng nhập / phòng chờ / chat / điểm / người thắng đi bằng **TCP**, dữ liệu lưu trong **MySQL**.

Bài tập nhóm 07 – Socket. Giao thức nhóm tự thiết kế, mọi gói tin bắt đầu bằng định danh `G051`.

| | |
|---|---|
| Máy chủ TCP | cổng **6050** – đăng nhập, phòng chờ, chat, tạm dừng/tiếp tục, công bố điểm và người thắng |
| Máy chủ UDP | cổng **6051** – vị trí 20 lần/giây, tấn công, ping đo RTT |
| Định danh gói | 4 byte `G051` = `'G'` + mã nhóm `05` + phiên bản `1` |
| Mất gói giả lập | 5% × ((5 mod 3) + 1) = **15%** |

## Tính năng

- Đăng nhập / đăng ký tài khoản, mật khẩu băm PBKDF2-HMAC-SHA256, lưu MySQL.
- Phòng chờ: danh sách người chơi, sẵn sàng, chat, bảng xếp hạng toàn game.
- Ván 150 giây, 12 vật phẩm, điểm do **máy chủ** quyết định.
- `SPACE` tấn công người gần nhất trong 3 ô: người bị đánh **choáng 1 giây**, mỗi người đánh 1 lần/giây.
- Nút **Tạm dừng / Tiếp tục** (dừng cả ván, đồng hồ dừng theo), **Thoát ván**, **Đăng xuất**, **Hướng dẫn**.
- Hai bảng xếp hạng: **Trong trận** (ván đang chơi) và **Toàn game (MySQL)** (cộng dồn các ván đã lưu).
- Nội suy vị trí ở client, bỏ gói UDP đến muộn, đo RTT và tỉ lệ mất gói ping.

## 1. Cấu trúc project (NetBeans Ant)

```
BT05-Nhom05/
├── build.xml                     # build.xml NetBeans (import nbproject/build-impl.xml)
├── manifest.mf                   # Main-Class + Class-Path tới driver MySQL
├── db.properties                 # cấu hình MySQL (host, port, user, password)
├── db/schema.sql                 # cấu trúc CSDL (server cũng tự tạo khi chạy)
├── lib/mysql-connector-j-8.4.0.jar
├── nbproject/
│   ├── project.xml               # khai báo project NetBeans
│   ├── project.properties        # cấu hình: src.dir, main.class, classpath, javac 11
│   └── build-impl.xml            # sinh tự động từ project.xml (XSL của NetBeans 21)
└── src/bt05/
    ├── common/
    │   ├── Protocol.java         # hằng số giao thức, cổng, tham số bàn chơi
    │   ├── Frames.java           # khung TCP: đọc/ghi + kiểm tra định danh G051
    │   ├── Log.java              # ghi log ra console và logs/*.log
    │   └── PasswordHash.java     # băm mật khẩu PBKDF2-HMAC-SHA256
    ├── server/
    │   ├── GameServer.java       # main server, vòng accept TCP, thống kê
    │   ├── ClientHandler.java    # xử lý 1 kết nối TCP
    │   ├── UdpService.java       # nhận vị trí/tấn công/ping, kiểm tra định danh + token
    │   ├── GameRoom.java         # trạng thái ván, vòng lặp 20 Hz, kết thúc ván
    │   ├── PlayerSession.java    # một người chơi (TCP + endpoint UDP, choáng)
    │   ├── Item.java             # vật phẩm
    │   └── db/
    │       ├── Database.java     # kết nối MySQL, tạo bảng, tài khoản demo
    │       ├── PlayerDao.java    # đăng nhập, đăng ký, bảng xếp hạng
    │       └── MatchDao.java     # lưu ván chơi và điểm cuối ván
    └── client/
        ├── GameClient.java       # main client (hoặc `server` để chạy máy chủ)
        ├── NetClient.java        # kênh TCP của client
        ├── LoginFrame.java       # đăng nhập / đăng ký
        ├── LobbyFrame.java       # phòng chờ, sẵn sàng, chat, bảng xếp hạng
        ├── GameFrame.java        # cửa sổ chơi: đồng hồ, 2 bảng, nút điều khiển
        └── BoardPanel.java       # vẽ bàn lưới, vật phẩm, choáng, nội suy vị trí
```

## 2. Yêu cầu môi trường

- JDK 11 trở lên (đã kiểm tra với JDK 21).
- NetBeans 21 (project dùng Ant; Ant có sẵn trong NetBeans).
- MySQL/MariaDB đang chạy ở `localhost:3306` (ví dụ XAMPP Control Panel → Start MySQL).

## 3. Chuẩn bị MySQL

Sửa `db.properties` nếu cần:

```
db.host=localhost
db.port=3306
db.name=bt05_game
db.user=root
db.password=
```

Server **tự tạo** database `bt05_game`, 3 bảng `players`, `matches`, `match_scores` khi chạy lần đầu, và tạo 4 tài khoản demo
`player1 … player4` (mật khẩu `123456`). Muốn nhập tay thì:

```bat
mysql -u root -p < db\schema.sql
```

## 4. Biên dịch và chạy (dòng lệnh)

```bat
git clone https://github.com/Theace-vip/game-2d.git
cd game-2d

:: build bằng Ant có sẵn trong NetBeans
set ANT_HOME=C:\Program Files\NetBeans-21\netbeans\extide\ant
"%ANT_HOME%\bin\ant.bat" clean jar

:: chạy máy chủ
java -jar dist\BT05-Nhom05.jar server

:: chạy client (mỗi máy một cửa sổ)
java -jar dist\BT05-Nhom05.jar
```

Hoặc trong NetBeans: **File → Open Project** → chọn thư mục project vừa clone, rồi:
- Chạy client: bấm **Run Project** (main class `bt05.client.GameClient`).
- Chạy server: **Project Properties → Run → Main Class** chọn `bt05.server.GameServer` → Run.

Đổi cổng khi cần: `java -jar dist\BT05-Nhom05.jar server --tcp=6050 --udp=6051`.

Nếu chưa build được bằng Ant, có thể biên dịch trực tiếp (chỉ cần JDK):

```bat
javac -encoding UTF-8 -cp lib\mysql-connector-j-8.4.0.jar -d build\classes -sourcepath src src\bt05\client\GameClient.java src\bt05\server\GameServer.java
```

## 5. Cách chơi

Mục tiêu: điều khiển người chơi của mình đi qua các **vật phẩm màu vàng** để ăn và tăng điểm. Mỗi ván dài **2 phút 30 giây (150 giây)**, ai nhiều điểm nhất thắng.

1. Mở client, nhập IP/tên miền máy chủ, cổng TCP 6050, tài khoản (hoặc bấm **Đăng ký**). Tài khoản demo: `player1` … `player4`, mật khẩu `123456`.
2. Ở phòng chờ: chat, xem **bảng xếp hạng toàn game** (đọc từ MySQL), bấm **Sẵn sàng**. Nút **Hướng dẫn** hiện lại luật; **Đăng xuất** về màn hình đăng nhập.
3. Khi có **≥ 2 người cùng sẵn sàng**, server phát `GAME_START` và ván bắt đầu: 30 × 20 ô, 12 vật phẩm, 150 giây.
4. Nhấp vào bàn chơi, rồi **giữ** một trong các phím sau để đi (đi được cả hai hướng cùng lúc):

   | Phím | Việc |
   |---|---|
   | `←` hoặc `A` | sang trái |
   | `→` hoặc `D` | sang phải |
   | `↑` hoặc `W` | lên trên |
   | `↓` hoặc `S` | xuống dưới |
   | `SPACE` | tấn công người gần nhất trong 3 ô |

5. Đi qua chấm vàng: server cộng **+10 điểm**, chấm vàng hiện lại ở ô ngẫu nhiên khác. Có dấu **+10** nhấp nháy tại chỗ vừa ăn; nhãn trên cùng hiện điểm và số vật phẩm đã ăn.
6. **Tấn công**: bấm `SPACE`, server chọn người gần nhất trong **3 ô**. Người bị đánh **choáng 1 giây**: không di chuyển, không đánh lại được, trên bàn chơi hiện chữ `CHOÁNG`. Mỗi người chỉ đánh được **1 lần/giây**.
7. Cửa sổ chơi có 2 bảng:
   - **Trong trận**: hạng, tên, điểm, vật phẩm, trạng thái (đang chơi / choáng) của ván hiện tại; server gửi qua TCP 2 lần/giây.
   - **Toàn game (MySQL)**: hạng, tên, số trận thắng, số ván, tổng điểm của mọi người, cộng dồn qua các ván đã lưu.
8. Nút trong cửa sổ chơi: **Tạm dừng** / **Tiếp tục** (dừng cả ván cho mọi người, đồng hồ cũng dừng), **Thoát ván** (về phòng chờ, ván đó không tính cho bạn), **Đăng xuất** (ngắt kết nối, về màn hình đăng nhập), **Hướng dẫn**.
9. Hết 150 giây, server công bố người thắng qua TCP và lưu ván vào MySQL; mọi người trở về phòng chờ.

Luật xếp hạng khi công bố: **điểm giảm dần**, hoà điểm thì **nhiều vật phẩm hơn thắng**, vẫn hoà thì **id nhỏ hơn** (người vào trước).
Cùng một luật được dùng cho `GAME_END` và cho hai bảng xếp hạng, nên mọi client thấy cùng một người thắng.

Ghi chú: tốc độ đi là 6 ô/giây. Client chỉ báo vị trí, còn việc **kiểm tra chạm vật phẩm, cộng điểm và xử lý choáng do server làm**
(`GameRoom.applyPosition`, `GameRoom.applyAttack`), nên hai máy luôn thấy cùng một điểm. Nếu cửa sổ chơi mất focus, phím đang giữ được nhả ra để nhân vật không bị trôi.

## 6. Định dạng gói tin

### 6.1. Khung TCP

| Trường | Kích thước | Ghi chú |
|---|---|---|
| Định danh | 4 byte | `G051` (ASCII) |
| Kiểu gói | 1 byte | bảng 6.2 |
| Độ dài payload | 4 byte | số nguyên big-endian |
| Payload | N byte | theo kiểu gói |

Thứ tự byte: **big-endian** (Java `DataOutputStream`). Chuỗi: 2 byte độ dài (big-endian) + N byte UTF-8.
Gói sai định danh bị **loại bỏ, ghi log và đóng kết nối** (đếm trong log thống kê).

### 6.2. Các kiểu gói TCP

| Mã | Tên | Chiều | Payload |
|---|---|---|---|
| 0x01 | `LOGIN` | C→S | `str` user, `str` password, `u8` mode (0 đăng nhập, 1 đăng ký) |
| 0x02 | `LOGIN_RESULT` | S→C | `u8` ok, `i32` playerId, `i64` token phiên, `u16` cổng UDP, `str` tên, `str` thông báo |
| 0x03 | `LOBBY` | S→C | `u8` n, n × (`i32` id, `str` tên, `u8` sẵn sàng), `u8` ván đang chạy, `u16` giây còn lại |
| 0x04 | `READY` | C→S | `u8` sẵn sàng |
| 0x05 | `CHAT` | hai chiều | S→C: `str` người gửi, `str` nội dung; C→S: `str` nội dung |
| 0x06 | `GAME_START` | S→C | `i32` matchId, `u16` cột, `u16` hàng, `u16` số giây, `u8` số vật phẩm |
| 0x07 | `SCORE` | S→C | `u8` n, n × (`i32` id, `i32` điểm, `i32` vật phẩm) – gửi 2 lần/giây |
| 0x08 | `GAME_END` | S→C | `i32` id người thắng, `str` tên, `u8` n, n × (`i32` id, `str` tên, `i32` điểm, `i32` vật phẩm) |
| 0x09 | `ERROR` | S→C | `str` thông báo |
| 0x0A | `LEADERBOARD_REQ` | C→S | rỗng |
| 0x0B | `LEADERBOARD` | S→C | `u8` n, n × (`str` tên, `i32` thắng, `i32` số ván, `i32` tổng điểm) |
| 0x0C | `PAUSE` | hai chiều | C→S: `u8` 1 = tạm dừng, 0 = tiếp tục; S→C: `u8` trạng thái mới của ván |
| 0x0D | `LEAVE` | C→S | rỗng – thoát ván, về phòng chờ |

### 6.3. Các kiểu gói UDP

Mọi gói UDP đều bắt đầu bằng `G051` (4 byte) + kiểu gói (1 byte).

| Mã | Tên | Chiều | Kích thước | Cấu trúc |
|---|---|---|---|---|
| 0x11 | `POSITION` | C→S | 29 byte | magic(4), type(1), `i32` id, `i64` token, `i32` seq, `f32` x, `f32` y |
| 0x12 | `PING` | C→S | 29 byte | magic(4), type(1), `i32` id, `i64` token, `i32` seq, `i64` thời điểm gửi (nanoTime) |
| 0x13 | `ATTACK` | C→S | 17 byte | magic(4), type(1), `i32` id, `i64` token |
| 0x21 | `STATE` | S→C | 12 + 17·P + 6·I | magic(4), type(1), `i32` stateSeq, `u16` giây còn lại, `u8` P, P × (`i32` id, `f32` x, `f32` y, `i32` điểm, `u8` choáng), `u8` I, I × (`u16` id vật phẩm, `u16` ô x, `u16` ô y) |
| 0x22 | `PING_ACK` | S→C | 21 byte | magic(4), type(1), `i32` id, `i32` seq, `i64` thời điểm gửi (echo lại) |

Mọi trường nhiều byte của UDP cũng là **big-endian** (`ByteBuffer` mặc định) và không có byte đệm (packed).

- `x`, `y` là toạ độ dạng `float`, đơn vị **1 ô**, gốc ở góc trên bên trái (pixel = `x × 24`).
- `token` là khoá phiên do server cấp khi đăng nhập TCP; gói UDP thiếu/sai token bị loại và ghi log.
- `seq` tăng dần; server bỏ gói có `seq ≤ seq đã xử lý` (gói đến muộn) và đếm vào log.
- Server **không tin** địa chỉ client tự khai: endpoint public (`IP:cổng`) lấy từ `DatagramPacket.getAddress()/getPort()`,
  đổi endpoint khi NAT cấp cổng mới.

### 6.4. Bảng offset chi tiết (kiểm tra bằng Wireshark)

`POSITION` (C→S, 29 byte) và `PING` (C→S, 29 byte):

| Offset | Kích thước | Trường |
|---|---|---|
| 0 | 4 | định danh `G051` |
| 4 | 1 | kiểu gói (0x11 / 0x12) |
| 5 | 4 | `i32` playerId |
| 9 | 8 | `i64` token |
| 17 | 4 | `i32` seq |
| 21 | 8 | `f32` x, `f32` y (POSITION) hoặc `i64` nanoTime (PING) |

`ATTACK` (C→S, 17 byte): offset 0 định danh, 4 kiểu 0x13, 5 `i32` playerId, 9 `i64` token.

`STATE` (S→C):

| Offset | Kích thước | Trường |
|---|---|---|
| 0 | 4 | định danh `G051` |
| 4 | 1 | kiểu gói 0x21 |
| 5 | 4 | `i32` stateSeq |
| 9 | 2 | `u16` giây còn lại |
| 11 | 1 | `u8` P (số người) |
| 12 | 17·P | mỗi người: `i32` id, `f32` x, `f32` y, `i32` điểm, `u8` choáng (1 = đang bị choáng) |
| 12+17·P | 1 | `u8` I (số vật phẩm) |
| 13+17·P | 6·I | mỗi vật phẩm: `u16` id, `u16` ô x, `u16` ô y |

`PING_ACK` (S→C, 21 byte): offset 0 định danh, 4 kiểu 0x22, 5 `i32` playerId, 9 `i32` seq, 13 `i64` nanoTime echo lại.

## 7. Cơ chế chính (để giải thích khi vấn đáp)

| Thành phần | Việc làm |
|---|---|
| `ClientHandler` | Đọc khung TCP, kiểm tra `G051`, xử lý đăng nhập (MySQL + PBKDF2), sẵn sàng, chat, tạm dừng, thoát ván, bảng xếp hạng |
| `UdpService` | Nhận `POSITION`/`PING`/`ATTACK`, kiểm tra định danh + token, ghi endpoint public, trả `PING_ACK` |
| `GameRoom` | Vòng lặp 50 ms: phát `STATE` cho từng endpoint, 2 lần/giây phát `SCORE` qua TCP; hết giờ thì xếp hạng, lưu MySQL, phát `GAME_END` |
| `GameRoom.applyPosition` | Chuẩn hoá toạ độ trong bàn, bỏ gói đến muộn, kiểm tra ăn vật phẩm và cộng điểm (server quyết định điểm) |
| `GameRoom.applyAttack` | Chọn người gần nhất trong 3 ô, đặt choáng 1 giây, giới hạn 1 lần đánh/giây, không đánh khi đang bị choáng |
| `GameRoom.setPaused` | Tạm dừng/tiếp tục cả ván: ngừng trừ giờ, ngừng áp dụng vị trí, phát `PAUSE` và thông báo chat |
| `GameFrame` | Gửi vị trí 20 lần/giây, ping 1 giây/lần, gói `ATTACK` khi bấm SPACE; hiện đồng hồ, điểm, 2 bảng xếp hạng và các nút điều khiển |
| `BoardPanel` | Nội suy vị trí người khác trong 50 ms, vẽ vật phẩm, chữ `CHOÁNG`, dấu `+10`, lớp phủ `TẠM DỪNG` |

Ghi chú thiết kế:
- Điểm và người thắng do **server** quyết định và công bố qua **TCP** → không mất, không sai thứ tự.
- Vị trí đi bằng **UDP** → gói mất thì bỏ, lấy gói mới; không chờ gói cũ (tránh head-of-line blocking).
- Server chỉ chấp nhận UDP từ người đã đăng nhập TCP (kiểm tra `token` + endpoint).

## 8. Bảng dữ liệu MySQL

| Bảng | Nội dung |
|---|---|
| `players` | tài khoản, mật khẩu băm, số trận thắng, số ván, tổng điểm |
| `matches` | mỗi ván: bắt đầu, kết thúc, thời lượng, số người, người thắng |
| `match_scores` | điểm và số vật phẩm của từng người trong từng ván |

## 9. Chạy trên 2 mạng khác nhau (theo yêu cầu đề)

- Máy chủ cần mở **TCP 6050** và **UDP 6051** (port forward ở router) hoặc dùng Tailscale/ZeroTier rồi nhập
  IP `100.x.y.z` của máy chủ vào ô "Máy chủ".
- Client nhận cổng UDP từ `LOGIN_RESULT`, nên không cần nhập cổng UDP.
- Kịch bản đo mục 2.1 (3 lần × 60 giây, clumsy 15%, ghi RTT từng gói ra CSV) và kịch bản quay video demo:
  xem `HUONG-DAN-DO-2.1.md` (mục 6 là video) và `tools/measure_summary.py`.
  Client ghi CSV khi chạy với `-Dbt05.measure=<tên>`, tệp ở `logs/measure-<tên>.csv`. Xoá tệp cũ trước mỗi lần đo, vì client ghi nối thêm.
- Tạo mất gói để đo: **clumsy** (chạy Administrator) với bộ lọc
  `tcp.DstPort == 6050 or tcp.SrcPort == 6050 or udp.DstPort == 6051 or udp.SrcPort == 6051`, Drop 15%.
- Số liệu có sẵn trong ứng dụng: dòng `Thong ke:` trong log server (gói nhận, sai định danh, đến muộn, không xác thực)
  và nhãn `RTT … mất gói ping …` trong cửa sổ chơi.
- Trên Windows, lần đầu chạy server hãy cho phép `java` qua Firewall (Private + Public) cho cả TCP và UDP,
  nếu không máy ở mạng khác sẽ không kết nối được. Kiểm tra nhanh từ máy client: `Test-NetConnection <IP-máy-chủ> -Port 6050`.

### 9.1. Chạy máy chủ từ đầu (Docker MySQL + mở cổng + forward router)

Làm theo thứ tự sau trên **một máy chủ duy nhất**. Máy khác chỉ cần Java.

**Bước 1 – Bật MySQL bằng Docker Desktop** (Chỉ cần nếu máy chưa có MySQL/XAMPP):

```bash
docker start bt05-mysql
# Nếu chưa có container, tạo mới (mật khẩu rỗng, khớp db.properties):
docker run -d --name bt05-mysql -e MYSQL_ALLOW_EMPTY_PASSWORD=yes -p 127.0.0.1:3306:3306 mysql:8.4
docker ps      # phải thấy 127.0.0.1:3306->3306/tcp
```

MySQL chỉ mở ở `127.0.0.1` nên không lộ ra ngoài mạng.

**Bước 2 – Biên dịch và chạy máy chủ:**

```bash
javac -encoding UTF-8 -cp lib/mysql-connector-j-8.4.0.jar -d build/classes -sourcepath src $(find src -name '*.java')
java -Dfile.encoding=UTF-8 -cp "build/classes;lib/mysql-connector-j-8.4.0.jar" bt05.server.GameServer
```

Chờ log hiện `TCP dang nghe cong 6050` và `UDP dang nghe cong 6051`. Giữ cửa sổ này mở suốt lúc chơi.

**Bước 3 – Mở Windows Firewall** (PowerShell với quyền Administrator):

```powershell
New-NetFirewallRule -DisplayName "BT05 TCP 6050" -Direction Inbound -Protocol TCP -LocalPort 6050 -Action Allow
New-NetFirewallRule -DisplayName "BT05 UDP 6051" -Direction Inbound -Protocol UDP -LocalPort 6051 -Action Allow
```

Kiểm tra lại: `Get-NetFirewallRule -DisplayName "BT05*"`.

**Bước 4 – Forward cổng ở router** (máy chủ phải có IP LAN cố định):

1. Vào trang quản trị router, thường là `http://192.168.1.1` (xem "Default Gateway" bằng `ipconfig`).
2. Mở mục **Port Forwarding** / **Virtual Server** / **NAT**.
3. Thêm 2 luật, IP trong là IP LAN của máy chủ:

   | Tên | Giao thức | Cổng ngoài | IP trong | Cổng trong |
   |---|---|---|---|---|
   | BT05-TCP | TCP | 6050 | 192.168.1.8 | 6050 |
   | BT05-UDP | UDP | 6051 | 192.168.1.8 | 6051 |

4. Nên đặt **DHCP Reservation** cho máy chủ để IP không đổi sau khi khởi động lại.

**Bước 5 – Lấy IP công khai** (mở trên máy chủ): https://ifconfig.me hoặc `curl -4 ifconfig.me`.
So số này với WAN IP trong trang router. Nếu **khác nhau** thì mạng dùng CGNAT: forward cổng không có tác dụng,
phải dùng Tailscale/ZeroTier cho cả 2 máy rồi nhập IP `100.x.y.z` của máy chủ vào ô "Máy chủ".

**Bước 6 – Client ở mạng khác kết nối:**

1. Cài JDK 11 trở lên; chép thư mục project sang máy đó (cần `build/classes` và `lib/`).
2. Chạy: `java -Dfile.encoding=UTF-8 -cp "build/classes;lib/mysql-connector-j-8.4.0.jar" bt05.client.GameClient`
   (Linux/macOS đổi `;` thành `:`).
3. Trong cửa sổ đăng nhập:
   - **Máy chủ (IP/tên miền)**: IP công khai của máy chủ (khác mạng) hoặc `192.168.1.8` (cùng LAN).
   - **Cổng**: `6050`. Không cần nhập cổng UDP, client nhận từ `LOGIN_RESULT`.
   - Đăng nhập `player1` … `player4` / `123456`, hoặc bấm **Đăng ký**.
4. Cần **≥ 2 người bấm Sẵn sàng** thì ván mới bắt đầu.

**Kiểm tra và dừng:**

- Từ máy client: `Test-NetConnection <IP-máy-chủ> -Port 6050` (Windows) hoặc `nc -vz <IP> 6050`.
- Khi client vào được, log máy chủ hiện `Nguoi choi ... dang nhap`.
- Dừng: đóng cửa sổ máy chủ, rồi `docker stop bt05-mysql`.

## 10. Việc nhóm còn phải tự làm

Theo quy định của đề, nhóm **tự đo số liệu và tự viết** phần phân tích, so sánh TCP/UDP, trả lời câu hỏi phân tích.
Phần mềm chỉ cung cấp số đo (RTT, tỉ lệ mất gói, log CSV/console) để nhóm ghi vào báo cáo.

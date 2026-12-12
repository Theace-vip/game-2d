# Kịch bản đo mục 2.1 – BT05, nhóm 05

Tài liệu này chỉ nói cách đo. Số đo do nhóm tự chạy và tự ghi.

Tham số nhóm: TCP **6050**, UDP **6051**, định danh **G051**, tỉ lệ mất gói **15%**.
Cần đo 4 điều kiện: TCP 0%, UDP 0%, TCP 15%, UDP 15%. Mỗi điều kiện chạy **3 lần × 60 giây**.

## 0. Chuẩn bị (làm một lần)

1. Bật MySQL và máy chủ trên máy A:
   ```bash
   docker start bt05-mysql
   java -Dfile.encoding=UTF-8 -cp "build/classes;lib/mysql-connector-j-8.4.0.jar" bt05.server.GameServer
   ```
2. Cả hai máy bật **Tailscale** và đăng nhập cùng một tài khoản. Cả hai phải hiện **Connected**.
   - Máy A (máy chủ): `100.96.7.23`
   - Máy B: `100.90.91.26`
3. Kiểm tra cổng từ máy B (PowerShell):
   ```powershell
   Test-NetConnection 100.96.7.23 -Port 6050
   ```
   Phải thấy `TcpTestSucceeded : True`.
4. Tải **clumsy** trên máy B, giải nén. Chưa chạy.

Máy B nhập máy chủ là `100.96.7.23`, cổng `6050`. Không dùng IP LAN `192.168.1.8` hay IP công khai, vì mạng đang CGNAT.
Đã chạy thật: log máy chủ ngày 12/12/2026 ghi `player1@/100.90.91.26:60032` và `TriVo@/127.0.0.1:50758`, tức hai máy đã vào cùng phòng chờ.

## 1. Bật chế độ ghi CSV trên máy B

Client có sẵn chế độ đo. Bật bằng thuộc tính `-Dbt05.measure=<tên lần đo>`:

```bash
java -Dfile.encoding=UTF-8 -Dbt05.measure=udp0-lan1 -cp "build/classes;lib/mysql-connector-j-8.4.0.jar" bt05.client.GameClient
```

Chế độ này làm 3 việc, không đổi giao thức với server:

- Gửi `PING` **20 lần/giây** thay vì 1 lần/giây (mỗi gói có `seq` và `nanoTime`).
- Gửi thêm một gói TCP `#m <seq> <nanoTime>` 20 lần/giây. Server phát lại chat cho mọi người, kể cả người gửi, nên client tính được RTT kênh TCP. Dòng `#m` không hiện trong khung chat.
- Ghi tệp `logs/measure-<tên>.csv`.

Tệp CSV có 5 cột:

| Cột | Ý nghĩa |
|---|---|
| `kind` | `udp_ping` (RTT UDP), `tcp_ping` (RTT TCP), `state` (gói trạng thái UDP đến) |
| `seq` | số thứ tự gói |
| `t_ms` | thời điểm nhận, mili giây (epoch) |
| `rtt_ms` | thời gian khứ hồi, chỉ có ở `udp_ping` và `tcp_ping` |
| `gap_ms` | khoảng cách tới gói `state` trước, chỉ có ở `kind=state` |

Lấy RTT, không lấy thời gian một chiều: hai máy lệch đồng hồ, RTT tính trên một máy nên đúng.

Khi đóng cửa sổ chơi, client in ra cửa sổ dòng lệnh:
`Do xong 60.0 giay: UDP ping gui=1200 nhan=1140 (mat 5.0%), TCP probe gui=1200 nhan=1200 (mat 0.0%)`

## 2. Trình tự một lần đo (làm đúng thứ tự này)

1. Xoá tệp CSV cũ của lần đo sắp chạy, ví dụ `logs/measure-udp15-lan1.csv`. Client **ghi nối thêm** vào tệp, nên tệp cũ sẽ làm lẫn số.
2. Máy B: chạy client **không** có `-Dbt05.measure` (đây là người chơi thật), đăng nhập `player1 / 123456`, bấm **Sẵn sàng**.
3. Máy A: chạy client có `-Dbt05.measure=udp15-lan1`, đăng nhập tài khoản khác (`TriVo`), bấm **Sẵn sàng**.
4. Ván tự bắt đầu khi cả hai sẵn sàng. Đồng hồ đếm từ 150 giây, dài hơn 60 giây nên **không cần Tạm dừng**.
5. Bật clumsy trên máy B **nếu đo điều kiện 15%** (xem mục 3). Điều kiện 0% thì để clumsy tắt.
6. Khi cửa sổ chơi hiện ra, bắt đầu tính 60 giây. Cho **cả hai** nhân vật di chuyển liên tục, đổi hướng vài lần, để gói vị trí luôn được gửi.
7. Đúng 60 giây: bấm **Stop** trên clumsy.
8. Máy A: bấm **Thoát ván**, rồi đóng cửa sổ chơi. Client ghi xong tệp CSV và in dòng tổng kết ở cửa sổ lệnh.
9. Chép dòng tổng kết và số giây thật vào sổ đo. Dòng này ghi số giây thật, nên nếu bạn đo 63 giây thì báo cáo ghi 63 giây, không ghi 60.

Lặp lại 3 lần cho mỗi điều kiện. Đổi tên trong `-Dbt05.measure=` theo điều kiện và lần đo.

Lặp lại 3 lần cho mỗi điều kiện. Đổi tên trong `-Dbt05.measure=` theo điều kiện và lần đo.

Bốn bộ tên nên dùng:

| Điều kiện | Tên trong `-Dbt05.measure` | Số lần |
|---|---|---|
| UDP, 0% | `udp0-lan1`, `udp0-lan2`, `udp0-lan3` | 3 |
| TCP, 0% | `tcp0-lan1` … | 3 |
| UDP, 15% | `udp15-lan1` … | 3 |
| TCP, 15% | `tcp15-lan1` … | 3 |

**Đo TCP thì sao?** Vị trí luôn đi bằng UDP, nên cột TCP trong bảng là **độ trễ một thông điệp TCP** (gói `#m` đi và về qua kênh TCP 6050). Ghi rõ điều này ở dòng "Điều kiện đo" trong báo cáo, để giảng viên hiểu hai số không đo cùng một loại dữ liệu.

## 3. Bật clumsy 15% cho đúng cổng

1. Chuột phải `clumsy.exe` → **Run as administrator**.
2. Ô **Filtering** nhập đúng chuỗi sau:
   ```
   tcp.DstPort == 6050 or tcp.SrcPort == 6050 or udp.DstPort == 6051 or udp.SrcPort == 6051
   ```
3. Đánh dấu **Drop**, ô **Chance (%)** nhập `15`, ô **Outbound** và **Inbound** cùng bật.
4. Bấm **Start** đúng lúc bắt đầu 60 giây. Bấm **Stop** khi hết 60 giây.

Lưu ý:

- Clumsy phải chạy trên **máy B**, nơi nhận dữ liệu.
- Đặt 15% mà đo ra gần 0% thì bộ lọc sai cổng. Đo ra khoảng 30% thì gói bị bỏ cả hai chiều: tắt một chiều.
- Không bỏ gói bằng code trong ứng dụng để lập bảng này. Cách đó chỉ ảnh hưởng UDP, còn TCP vẫn được hệ điều hành gửi lại, nên so sánh sẽ sai.
- Clumsy chỉ bỏ gói, không làm đứt kết nối. Đăng nhập và chat vẫn chạy.

## 4. Tính số và điền bảng 2.1

Chạy script có sẵn:

```bash
py tools/measure_summary.py logs/measure-udp15-lan1.csv logs/measure-udp15-lan2.csv logs/measure-udp15-lan3.csv
```

Script in cho mỗi tệp: RTT trung bình, nhỏ nhất, lớn nhất, p95; khoảng cách giữa hai gói `state`; số lần "giật" (cách nhau quá 200 ms); tỉ lệ mất gói ước tính từ `seq`.

Cách điền từng dòng bảng:

| Dòng bảng | Lấy từ |
|---|---|
| Độ trễ cập nhật vị trí trung bình (ms) | RTT trung bình: `udp_ping` cho cột UDP, `tcp_ping` cho cột TCP |
| Độ trễ lớn nhất (ms) | cột "lớn nhất" của cùng hai loại gói |
| Số lần "giật" > 200 ms trong 60 s | dòng `Số lần "giật" > 200 ms` của `state` |
| Tỉ lệ gói vị trí mất thực tế (%) | `UDP ping mất gói ước tính` khi bật 15%; ghi 0% khi tắt clumsy |
| Số gói TCP bị gửi lại | đếm dòng `TCP Retransmission` trong Wireshark (lọc `tcp.port == 6050`), không áp dụng cho cột UDP |
| Độ trễ một tin nhắn chat / gói điểm (ms) | RTT `tcp_ping`; cột UDP ghi "không áp dụng" |

Mỗi ô ghi trung bình 3 lần, thêm (nhỏ nhất – lớn nhất) nếu muốn. Không sửa số cho khớp lý thuyết.

## 5. Ảnh cần chụp khi đo

1. **Hình 12** – Wireshark lọc `udp.port == 6051`, mở một gói, thấy 4 byte `47 30 35 31` (`G051`) ở đầu. Cần bật clumsy thì mới thấy gói 29 byte.
2. **Hình 13** – Wireshark lọc `tcp.port == 6050`, thấy dòng `TCP Retransmission` khi clumsy đang bật 15%.
3. Ảnh dòng tổng kết trong cửa sổ lệnh của client đo.
4. Ảnh cửa sổ clumsy đang chạy: filter, Drop, 15%.

Giữ tệp CSV và tệp log server lại. Khi demo, chạy lại một phép đo phải ra cùng bậc độ lớn.

## 6. Quay video demo

Video cần dài **5–7 phút**, có tiếng nói, quay **1920 × 1080**. Dùng **Xbox Game Bar** (`Win + G`) hoặc **OBS Studio**.

### 6.1. Chuẩn bị trước khi bấm quay

1. Bật MySQL, máy chủ, hai client, clumsy, Wireshark, một cửa sổ lệnh. Sắp cửa sổ sao cho thấy được cả hai máy (dùng điện thoại quay màn hình máy B, hoặc chụp màn hình máy B rồi dán vào video).
2. Bật **Focus assist** (Windows) để tắt thông báo.
3. Đóng email, tin nhắn, mật khẩu. Che `token` nếu có.
4. Quay từng cảnh riêng, sai thì quay lại cảnh đó. Ghép sau.

### 6.2. Các cảnh

| Thời gian | Cảnh | Việc làm | Dùng cho báo cáo |
|---|---|---|---|
| 0:00–0:30 | Mở đầu | Đọc tên nhóm 05, thành viên, đề BT05, tham số `G051`, TCP 6050, UDP 6051, mất gói 15% | Bìa, mục 1 |
| 0:30–1:30 | Mã nguồn | Mở `Protocol.java` (hằng số cổng), `Frames.java` (kiểm tra `G051`), `UdpService.java` (kiểm tra token + endpoint), `GameRoom.java` (vòng lặp 50 ms) | Mục 1.2, 1.5 |
| 1:30–2:30 | Hai máy | Máy B nhập `100.96.7.23`, đăng nhập `player1`; máy A đăng nhập `TriVo`. Chỉ vào phòng chờ có 2 người | Mục 1.1, 1.3 |
| 2:30–4:00 | Chơi thật | Bấm **Sẵn sàng**, ván bắt đầu. Đi bằng phím, ăn vật phẩm, bấm `SPACE` cho thấy chữ **CHOÁNG**, gửi 1 câu chat, bấm **Tạm dừng** rồi **Tiếp tục**. Chỉ vào nhãn `RTT … mất gói ping …` | Mục 1.3, 1.4 |
| 4:00–5:00 | Clumsy | Mở clumsy bằng quyền Administrator, nhập filter, chọn **Drop 15%**, bấm **Start**. Cho thấy game vẫn chạy, RTT tăng. Bấm **Stop** | Mục 2.1, hình clumsy |
| 5:00–5:40 | Wireshark | Lọc `udp.port == 6051`, mở một gói 29 byte, chỉ 4 byte `47 30 35 31`. Lọc `tcp.port == 6050`, chỉ dòng `TCP Retransmission` | Hình 12, 13 |
| 5:40–6:30 | Đo và lấy số | Chạy client với `-Dbt05.measure=udp15-lan1`, đo 60 giây, thoát ván, mở tệp CSV, chạy `py tools/measure_summary.py logs/measure-udp15-lan1.csv` và cho thấy kết quả | Mục 2.1, bảng 2.1 |
| 6:30–7:00 | Kết | Để ván kết thúc, chỉ bảng xếp hạng **Toàn game (MySQL)** đã cập nhật, cảm ơn | Mục 1.3 |

### 6.3. Lưu ý khi quay

- Nói rõ đang làm gì ở mỗi cảnh. Video không có tiếng giải thích thường bị trừ điểm.
- Đừng quay cảnh cài đặt dài dòng. Chỉ quay kết quả và thao tác chính.
- Xuất tệp `BT05-Nhom05-Demo.mp4`, H.264, 1080p. Giữ dưới 200 MB nếu nộp qua mạng.
- Nếu một cảnh cần số liệu, quay **lúc đo thật**. Không dựng lại số.

## 7. Lỗi thường gặp

| Hiện tượng | Nguyên nhân | Cách sửa |
|---|---|---|
| Không có tệp CSV | Chưa bật `-Dbt05.measure`, hoặc không đóng cửa sổ chơi | Thêm `-Dbt05.measure=<tên>`, thoát ván bình thường để client ghi xong |
| CSV chỉ có `state` | Server không trả `PING_ACK` | Kiểm tra gói `PING` có đúng 29 byte và token đúng; xem log server dòng `khong xac thuc` |
| `rtt_ms` rất lớn (hàng nghìn ms) | Máy bị treo hoặc ván tạm dừng | Đo lại; không tạm dừng giữa lúc đo |
| Đo 15% mà mất gói ~0% | Filter clumsy sai cổng | Chép lại đúng chuỗi ở mục 3, kiểm tra cổng 6050/6051 |
| Mất gói ~30% | Clumsy bỏ cả hai chiều | Bỏ đánh dấu một chiều, đo lại |
| Hai máy lệch giờ | Đo một chiều bằng đồng hồ hai máy | Chỉ dùng RTT, không dùng chênh lệch đồng hồ |
| Tệp CSV có số của lần đo trước | Client ghi nối thêm vào tệp cũ | Xoá tệp trước khi chạy lần đo mới |
| Số giây không đúng 60 | Tính giờ bằng tay | Ghi số giây thật ở dòng tổng kết vào báo cáo |

## 8. Kịch bản nhanh cho đủ bảng 2.1 (khoảng 15 phút)

Điểm quan trọng: mỗi tệp CSV có **cả ba** loại dòng `udp_ping`, `tcp_ping`, `state`. Một lần đo cho ra số UDP **và** số TCP. Vì vậy 3 lần đo điều kiện 0% dùng luôn cho cả dòng TCP 0% và UDP 0%. Tổng cộng **9 lần chạy**, không phải 12.

| Đợt | Clumsy trên máy B | Tên lần đo | Số lần |
|---|---|---|---|
| 1 | **Stop** (tắt) | `udp0-lan1`, `udp0-lan2`, `udp0-lan3` | 3 |
| 2 | lọc UDP 6051, Drop 15%, **chỉ Inbound** | `udp15-lan1`, `udp15-lan2`, `udp15-lan3` | 3 |
| 3 | lọc TCP 6050, Drop 15%, **chỉ Inbound** | `tcp15-lan1`, `tcp15-lan2`, `tcp15-lan3` | 3 |

Mỗi lần đo khoảng 90 giây. Chạy liền 3 lần trong một đợt, chỉ đổi clumsy khi sang đợt mới.

Chỉ tick **một chiều** (Inbound) khi đặt 15%. Nếu tick cả hai chiều thì mỗi gói khứ hồi bị bỏ hai lần: `0,85 × 0,85 ≈ 0,72`, tức mất gói khứ hồi khoảng 28%, không còn là 15% nữa.

### 8.1. Máy chủ (máy A) làm gì

1. Giữ cửa sổ máy chủ đang chạy suốt buổi đo. Không bật clumsy trên máy này.
2. Mở client, máy chủ nhập `127.0.0.1`, cổng `6050`, đăng nhập `player2 / 123456`.
3. Mỗi ván: bấm **Sẵn sàng**. Khi ván chạy, giữ nhân vật di chuyển liên tục (bấm phím), thỉnh thoảng bấm `SPACE`.
4. Khi máy B thoát ván, máy A tự về phòng chờ: bấm **Sẵn sàng** lại cho ván sau.

### 8.2. Máy B (máy đo) làm gì — 5 bước cho mỗi lần

1. Mở `cmd`, gõ một lệnh (tệp CSV trùng tên cũ tự bị xoá):
   ```
   D:\NHOM05\do-do.bat udp0-lan1
   ```
2. Đăng nhập `player1 / 123456`, máy chủ `100.96.7.23`, cổng `6050`.
3. Bấm **Sẵn sàng**. Khi cửa sổ chơi hiện ra, giữ nhân vật di chuyển liên tục khoảng 65 giây.
4. Bấm **X** để đóng cửa sổ chơi, chọn **Yes**. Cửa sổ cmd in dòng `Do xong ...` → chụp ảnh dòng này.
5. Bấm phím bất kỳ để đóng cửa sổ cmd, rồi chạy lệnh cho lần đo tiếp theo.

Đổi tên trong lệnh theo bảng ở trên. Muốn đo lại một lần đã lỗi thì chạy lại đúng tên đó, tệp cũ bị xoá trước khi ghi.

### 8.3. Hai bộ lọc clumsy dùng trong kịch bản

```
udp and (udp.DstPort == 6051 or udp.SrcPort == 6051) and not loopback
tcp and (tcp.DstPort == 6050 or tcp.SrcPort == 6050) and not loopback
```

Với cả hai: **Drop** ☑, **Chance 15.0**, chỉ tick **Inbound**, bấm **Start** khi bắt đầu ván và **Stop** khi đóng cửa sổ chơi.

### 8.4. Lấy số sau khi đủ 9 tệp

Chạy:
```
D:\NHOM05\xem-ket-qua.bat
```

Script in cho từng tệp: RTT trung bình/nhỏ nhất/lớn nhất/p95 của `udp_ping` và `tcp_ping`, khoảng cách gói `state`, số lần "giật" > 200 ms, và tỉ lệ mất gói. Cách điền bảng 2.1:

| Dòng bảng 2.1 | Lấy từ tệp |
|---|---|
| UDP 0%: RTT trung bình, lớn nhất | `udp0-lan*` → `udp_ping` |
| UDP 15%: RTT trung bình, lớn nhất, mất gói | `udp15-lan*` → `udp_ping` (dòng `UDP ping mất gói ước tính`) |
| TCP 0% | `udp0-lan*` → `tcp_ping` (cùng tệp, số TCP có sẵn) |
| TCP 15% | `tcp15-lan*` → `tcp_ping` |
| Số lần giật > 200 ms | dòng `Số lần "giật" > 200 ms` của mỗi tệp |

Ghi trung bình 3 lần cho mỗi ô. Ghi số giây thật ở dòng tổng kết, không ghi 60 nếu đo 65 giây.

Ghi chú: lần đo `udp15-lan1` đã chạy trước khi có kịch bản này dùng **cả hai chiều**, nên mất gói khứ hồi là 32,3% và `STATE` một chiều là 18,5%. Chạy lại theo mục 8 nếu muốn số sát 15% và thống nhất một cách đặt.

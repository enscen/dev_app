# ĐẶC TẢ GAME NHẬP VAI PIXEL: PHẬT TỬ DU THUYẾT

**Phiên bản:** 0.1 — tổng hợp yêu cầu đến ngày 01/10/2026 (giờ Việt Nam)  
**Tên làm việc:** Hành Trình Kết Duyên; tên chính thức chưa chốt.  
**Mục đích:** Tài liệu đầu vào cho thiết kế, tạo tài sản hình ảnh, làm bản chơi thử offline và mở rộng nhiều người chơi.

## 1. Cách đọc tài liệu

- **Đã chốt:** yêu cầu người dùng đã nêu hoặc xác nhận.
- **Đề xuất:** phương án thiết kế để có thể triển khai và thử nghiệm; có thể sửa.
- **Chưa chốt:** cần quyết định trước khi khóa sản xuất phần liên quan.

Các ngưỡng và chi tiết kỹ thuật trong phần đề xuất không tự động trở thành luật chơi chính thức.

## 2. Tầm nhìn và luật nền tảng — đã chốt

Game nhập vai pixel. Người chơi đóng vai một Phật tử đi qua nhiều map, gặp gỡ nhân vật, lắng nghe câu hỏi của họ về “tam quan”, đối diện chướng ngại trong hành trình du thuyết và tạo dựng cộng đồng. Mỗi map là một ví dụ hoặc câu chuyện riêng.

1. **Mỗi NPC phải gây dựng chùa riêng của mình.** NPC có tuyến phát triển, chùa và cộng đồng độc lập. Có thể đồng hành, trao đổi hoặc hỗ trợ nhau mà không mất quyền tự chủ của chùa.
2. **Không được tự ý kết nạp NPC khác.** Một NPC chỉ tham gia một mối quan hệ đệ tử, đồng hành hoặc cộng đồng khi nhân vật đó tự nguyện. Người chơi cũng không thể gán NPC vào chùa của mình bằng một nút bấm.
3. **Mỗi người chơi có chùa và tiến độ riêng tại mỗi map.** Dù chơi chung một thế giới, việc người khác hoàn thành hoặc chưa hoàn thành không quyết định quyền đi tiếp của mình.
4. **Chùa của người chơi đạt 1.000 Phật tử tự nguyện trên map thì có thể tự vận hành và mở map tiếp theo cho chính người đó.** Người chơi tự chọn lúc chuyển map; tiến độ chùa NPC và người chơi khác không là điều kiện mở khóa.
5. **Giai đoạn đầu chơi một mình và offline.** Chỉ sau khi bản này ổn định mới phát triển kết nối nội bộ rồi tăng quy mô online.
6. **Hướng hình ảnh hiện tại là pixel với 64 màu.** Tạo một hướng nhìn nghiêng sang phải cho nhân vật đầu tiên, rồi phát triển từng động tác từ cùng một ảnh gốc.

### Các khái niệm cần tách biệt

| Khái niệm | Vai trò trong game |
|---|---|
| Người chơi | Nhân vật điều khiển được; sở hữu chùa và tiến độ map riêng. |
| NPC tương tác | Nhân vật có danh tính, câu hỏi riêng và tuyến gây dựng chùa riêng. |
| Cư dân trong cộng đồng | Người dân có thể tự nguyện gia nhập một chùa; có thể mô phỏng bằng dữ liệu thay vì vẽ hết lên màn hình. |
| Đoàn du thuyết | Những nhân vật tự nguyện đi cùng hoặc hỗ trợ nhau. Quan hệ đồng hành không tự động chuyển quyền quản lý chùa hay thành viên. |
| Phật tử của chùa | Thành viên tự nguyện, được tính một lần vào số của chùa mà họ đang tham gia. |
| 1.000 Phật tử | Mốc tiến độ của **một chùa trên một map**, không phải 1.000 người chơi thật đang online. |

## 3. Vòng chơi đề xuất

1. Vào một map, khám phá đường đi, cộng đồng, NPC và vấn đề của vùng đó.
2. Tiếp xúc một NPC: nghe câu hỏi và hoàn cảnh riêng; chọn cách trả lời hoặc thực hiện một hành động hỗ trợ.
3. NPC phản ứng theo tính cách, trải nghiệm và mức tin cậy. NPC có thể đồng ý, từ chối, trì hoãn hoặc đổi ý sau một sự kiện mới.
4. Người chơi mở các hoạt động cộng đồng, thu thập nguồn lực và từng bước xây chùa của chính mình. Các NPC phát triển chùa của họ theo tiến độ riêng.
5. Cư dân quyết định có tham gia chùa nào hay không. Chỉ người tự nguyện tham gia mới tăng số Phật tử của chùa tương ứng.
6. Khi chùa người chơi trên map đạt 1.000 thành viên hợp lệ, trạng thái chùa chuyển sang tự vận hành và map kế tiếp được mở cho người chơi đó.

**Đề xuất:** Người chơi có thể quay lại map cũ để xem chùa tiếp tục hoạt động. Việc quay lại và luật giữ mở khóa sau khi số thành viên biến động cần kiểm tra trong bản chơi thử.

## 4. Hệ thống NPC và đối thoại

### Quy tắc đã chốt

- Mỗi NPC có thể trò chuyện trực tiếp phải có câu hỏi riêng về “tam quan”; không dùng cùng một câu hỏi đổi tên nhân vật.
- Mỗi NPC có quyền lựa chọn riêng, có chùa riêng và không bị kết nạp do một NPC khác hoặc người chơi ra lệnh.
- Du thuyết có chướng ngại, nên câu trả lời trong hội thoại không phải cách duy nhất để mở tiến độ.

### Cấu trúc một NPC — đề xuất

Mỗi hồ sơ NPC nên có: mã định danh cố định; tên; chân dung và sprite; map; nghề hoặc vai trò; câu hỏi cốt lõi; hoàn cảnh; giá trị và điều họ lo ngại; các nhánh đối thoại; nhiệm vụ liên quan; trạng thái tin cậy; quyết định tự nguyện; trạng thái chùa riêng; quan hệ đồng hành với người chơi/NPC khác.

Một cuộc trò chuyện có thể gồm: nghe câu hỏi → hỏi thêm để hiểu → chọn lời đáp → thực hiện một việc có ích → quay lại trò chuyện → nhân vật tự đưa ra quyết định. Trả lời khác nhau nên dẫn đến diễn biến khác nhau, không dùng một đáp án duy nhất để “thu phục” mọi người.

**Ví dụ đề xuất:** Một người dân vừa mất nhà vì lũ hỏi: “Tôi sống tử tế mà vẫn gặp tai ương, vậy sống tốt có ích gì?” Người chơi có thể lắng nghe, tìm người giúp sửa nhà và quay lại trao đổi. Nhân vật vẫn được quyền không tham gia đoàn hoặc chùa.

**Chưa chốt:** “Tam quan” trong game chính xác gồm những phạm vi nào và nội dung Phật học dựa trên truyền thống, tài liệu hoặc người cố vấn nào. Trước khi viết thoại chính thức cần khóa phần này để tránh diễn giải thiếu nhất quán.

## 5. Chùa, dân số và điều kiện qua map

### Luật số lượng — đã chốt

- Chùa người chơi trên map đạt **tối thiểu 1.000 Phật tử** thì mở khả năng đi tiếp cho chính người chơi đó.
- Không cộng số Phật tử từ chùa NPC hoặc chùa người chơi khác vào chùa người chơi.
- Không chuyển một người sang chùa khác nếu người đó không tự nguyện.

### Cách mô phỏng khả thi — đề xuất

Không cần vẽ 1.000 nhân vật cùng lúc. Map hiển thị NPC quan trọng và một phần dân cư; mỗi cư dân còn lại được ghi bằng mã hoặc một bản ghi mô phỏng. Sự kiện như sinh hoạt, giúp đỡ sau thiên tai, thăm hỏi và hoạt động chùa tạo cơ hội để từng cư dân đưa ra quyết định. Mỗi lần tăng số lượng phải có nguồn gốc rõ ràng trong nhật ký game; không tự động cộng hàng chục người chỉ vì một NPC đã đồng ý.

Mỗi bản ghi thành viên cần có: mã người, mã chùa hiện tại, map, trạng thái tự nguyện, thời điểm gia nhập/rời đi và nguyên nhân. Nếu một người đổi chùa tự nguyện thì phải trừ ở chùa cũ trước khi cộng cho chùa mới. Người chưa tham gia chùa nào không được tính. Không đếm trùng.

**Đề xuất tiến trình xây chùa:** địa điểm và nhóm khởi đầu → cơ sở sinh hoạt đơn giản → hoạt động cộng đồng phát triển → chùa đạt 1.000 thành viên, tự vận hành. Tài nguyên xây dựng tạo cảm giác tiến bộ, nhưng không thêm một ngưỡng bí mật khác để khóa map khi người chơi đã đạt 1.000.

**Chưa chốt:** NPC vừa là người đồng hành/đệ tử của ai đó vừa lập chùa riêng được biểu diễn ra sao; tư cách thành viên chùa và quan hệ học hỏi cần là hai thuộc tính khác nhau.

## 6. Map và nội dung mẫu — đề xuất để thử nghiệm

| Map | Tình huống trung tâm | Câu hỏi, chướng ngại và nhiệm vụ có thể dùng |
|---|---|---|
| Làng Ven Sông | Vùng vừa trải qua lũ. | Khổ đau, giúp đỡ; cầu hỏng, thiếu vật liệu, người dân mất niềm tin. |
| Phố Chợ | Người dân bận mưu sinh. | Tiền bạc và trách nhiệm; tin đồn, lịch sinh hoạt khó sắp xếp. |
| Thành Phố | Sự cô đơn trong đời sống đông đúc. | Mục đích sống; áp lực công việc, khó xây dựng quan hệ lâu dài. |
| Vùng Núi | Các nhóm dân cư sống cách xa nhau. | Cảm thông sự khác biệt; thời tiết, đường đi, giao tiếp. |

Những tên và chủ đề trên chỉ là phương án sáng tạo để bắt đầu. “Mỗi map là một ví dụ” đã chốt; ví dụ cụ thể và thứ tự map chưa chốt.

### Bản chơi thử offline đầu tiên — đề xuất

- Một map Làng Ven Sông có điểm xuất phát, các vùng khám phá và một địa điểm xây chùa của người chơi.
- Khoảng 8–12 NPC tương tác, mỗi người có câu hỏi riêng và tuyến chùa riêng. Trong bản thử, chùa NPC có thể được mô phỏng bằng trạng thái và dấu mốc trên bản đồ; không cần dựng đầy đủ mọi công trình ngay.
- Ba loại chướng ngại: đường đi, nhu cầu hỗ trợ cụ thể, mâu thuẫn hoặc hiểu nhầm trong cộng đồng.
- Các hoạt động có thể làm tăng sự tin cậy và tạo quyết định tham gia tự nguyện của cư dân.
- Bảng chùa hiển thị số thành viên hợp lệ, nhật ký tham gia/rời đi và trạng thái tự vận hành.
- Lưu/tải game; đạt đúng 1.000 thì hiện lựa chọn sang map kế tiếp.

**Lưu ý cân bằng:** Chơi thử phải kiểm tra thời gian thực để đạt 1.000. Con số này là luật cuối map, nhưng nhịp tăng dân số không nên buộc người chơi lặp một cuộc hội thoại hàng trăm lần.

## 7. Lộ trình số người chơi — đã chốt về quy mô

| Giai đoạn | Quy mô mục tiêu | Phương án triển khai hiện tại |
|---|---:|---|
| 1 | 1 | Chơi offline, thế giới và dữ liệu lưu trên máy. |
| 2 | Dưới 20 | Chơi trong mạng nội bộ bằng Wi‑Fi/hotspot; Bluetooth có trong mục tiêu nghiên cứu. Mỗi người vẫn có chùa/tiến độ riêng. |
| 3 | 50 | Mở rộng kết nối và kiểm thử tải cho 50 người đồng thời. Hạ tầng chính thức chưa chốt. |
| 4 | 100 | Tối ưu đồng bộ và sự kiện cho 100 người đồng thời. |
| 5 | 1.000 | Thiết kế nhiều map/phiên máy chủ nếu 1.000 là tổng người online. Cần làm rõ liệu người dùng muốn 1.000 cùng một map. |
| 6 | Mở toàn bộ | Cho tham gia công khai, phân bổ thêm hạ tầng theo tải thực tế. |

**Đề xuất kỹ thuật:** Ở LAN, một máy làm chủ phòng và quyết định trạng thái chung của phiên; người khác kết nối. Với phòng gần 20 người, Wi‑Fi là đường dữ liệu chính. Bluetooth thuần cho gần 20 người trên một máy không được coi là tính năng đã chứng minh khả thi; có thể khảo sát Bluetooth để tìm phòng hoặc cho nhóm rất nhỏ. Từ mốc 50 trở đi nên thử máy chủ chuyên dụng. Đây là hướng kỹ thuật cần đo trên thiết bị thật.

**Luật chơi nhiều người đã chốt:** Cùng xuất hiện, trò chuyện và giúp nhau trên map được, nhưng chùa, số Phật tử và quyền mở map vẫn thuộc từng người. Việc giúp chùa khác không tự chuyển thành viên sang chùa mình. Người đã đủ 1.000 được đi tiếp dù bạn cùng phòng ở lại.

**Chưa chốt:** Chuyển dữ liệu offline thành nhân vật online theo quy tắc nào; máy chủ LAN đổi chủ ra sao khi chủ phòng thoát; các mốc 50/100/1.000 là trong một map hay trên toàn game; giai đoạn 3 có cần Internet hay vẫn là một mạng riêng lớn.

## 8. Hình ảnh và hoạt ảnh

### Đã chốt

- Phong cách pixel, sử dụng 64 màu theo định hướng hiện tại.
- Tạo **một góc nhìn nghiêng sang phải** của nhân vật đầu tiên trước; dùng hình đã duyệt làm tham chiếu cho các động tác sau.
- Các hoạt ảnh được tạo theo từng động tác riêng để giữ nhân vật nhất quán.

### Đã có prompt, chưa có tài sản hoàn chỉnh được duyệt trong tài liệu này

Đứng yên, đi bộ, chạy, trò chuyện, lắng nghe/gật đầu, chắp tay chào, đưa tay giúp đỡ, ngồi thiền, cúi nhặt đồ, gõ cửa, mở sổ ghi chép, trao đồ và đặt vật liệu xây dựng.

**Đề xuất thông số thử nghiệm:** khung nhân vật khoảng 96 × 144 pixel; nền trong suốt; hình gốc và mọi khung cùng tỷ lệ, vị trí chân và đường viền; pixel rõ, không làm mờ. Kích thước này do trợ lý đề xuất, người dùng chưa xác nhận. Cần khóa bảng màu và kích thước frame trước khi xuất asset cuối cùng.

Video tạo bởi AI là nguồn tham khảo chuyển động. Trước khi dùng trong game cần tách khung, chọn và sửa các frame lỗi, căn vị trí, kiểm tra vòng lặp, loại nền và lượng tử màu thực tế. Prompt không bảo đảm công cụ video tự xuất đúng 64 màu hoặc đúng số khung.

### Danh mục tài sản cần sản xuất — đề xuất

- Nhân vật người chơi: ảnh mẫu, hoạt ảnh ở trên, chân dung giao tiếp, biểu tượng trạng thái.
- NPC: thiết kế từng nhân vật, hoạt ảnh cơ bản, chân dung và biểu cảm; dấu nhận biết chùa riêng.
- Map: nền đất, nước, cây, đường, nhà dân, khu chùa, vật cản, thời tiết, địa điểm tương tác.
- Chùa: các giai đoạn xây dựng, hoạt động cộng đồng, bảng số liệu và dấu hoàn thành.
- Giao diện: hội thoại, câu hỏi, nhật ký, nhiệm vụ, bản đồ, thông tin chùa, lưu/tải và chọn map.
- Âm thanh: bước chân, thao tác, môi trường từng map, nhạc nền và hiệu ứng giao diện. Tiếng nói nhân vật chưa chốt.

**Chưa chốt:** Game có camera nhìn ngang hay nhìn từ trên xuống; một ảnh nghiêng đầu tiên mới là bước thử tài sản, chưa xác định toàn bộ hướng nhìn của game. Cũng cần xác định “64 màu” là một bảng màu chung cho toàn game hay giới hạn cho từng tài sản.

## 9. Dữ liệu và kỹ thuật triển khai — đề xuất

Tách **luật và trạng thái game** khỏi hình vẽ, hoạt ảnh và phương thức kết nối. Cùng một hành động như “cư dân tự nguyện gia nhập chùa” sẽ gọi một bộ luật ở bản offline; về sau máy chủ dùng bộ luật tương ứng và trả kết quả cho người chơi. Dữ liệu map, NPC, câu hỏi và nhiệm vụ nên lưu theo cấu trúc có mã cố định để thêm nội dung mà không sửa toàn bộ logic.

| Nhóm dữ liệu | Trường tối thiểu |
|---|---|
| Người chơi | player_id, map hiện tại, map đã mở, chùa của mình theo từng map. |
| NPC | npc_id, map_id, câu hỏi riêng, trạng thái quan hệ, temple_id riêng, quyết định tự nguyện. |
| Chùa | temple_id, founder_id, map_id, trạng thái xây dựng, số thành viên hợp lệ, trạng thái tự vận hành. |
| Cư dân/thành viên | person_id, map_id, temple_id hiện tại hoặc rỗng, trạng thái tự nguyện, lịch sử thay đổi. |
| Nhiệm vụ/sự kiện | event_id, điều kiện xuất hiện, lựa chọn, hậu quả, nhân vật bị tác động. |
| File lưu | phiên bản dữ liệu, thời gian trong game, tất cả ID và trạng thái cần khôi phục. |

**Đề xuất engine:** Godot cho game 2D. Chưa bắt đầu dự án mã nguồn trong tài liệu này. Bộ lưu offline cần có phiên bản dữ liệu để nâng cấp; lưu và tải không được tạo trùng thành viên hoặc làm thay đổi quyết định NPC. Đề xuất thời gian trong thế giới tạm dừng khi game offline đã tắt; chưa là luật được người dùng xác nhận.

### Nguyên tắc đồng bộ cho giai đoạn sau

- Offline: luật chạy trên thiết bị của người chơi, không cần tài khoản hoặc mạng.
- LAN: chủ phòng xác nhận những thay đổi ảnh hưởng thế giới chung; từng chùa và quyền qua map vẫn mang ID chủ sở hữu riêng.
- Online quy mô lớn: máy chủ xác nhận thành viên, nhiệm vụ, tài nguyên và chuyển map; thiết bị người chơi gửi yêu cầu hành động và hiển thị kết quả.
- Chuyển từ bản lưu cá nhân sang thế giới chung cần quy tắc nhập dữ liệu rõ ràng, đặc biệt để không nhân đôi NPC, chùa hay 1.000 thành viên.

## 10. Màn hình và điều khiển tối thiểu — đề xuất

Màn hình chính có Chơi tiếp, Game mới, Cài đặt và Thoát. Trong game cần hiển thị nhân vật, tương tác NPC, hộp thoại với lựa chọn, nhật ký nhiệm vụ, bản đồ, thông tin chùa hiện tại và tiến độ 0–1.000. Khi đạt mốc, hiển thị thông báo chùa tự vận hành và nút chọn đi map kế tiếp. Có thao tác lưu/tải và quay về map đã hoàn thành.

Cần kiểm tra chữ tiếng Việt có dấu, cỡ chữ dễ đọc và phím/tương tác phù hợp nền tảng đầu tiên. Sơ đồ nút bấm và việc hỗ trợ chuột, bàn phím, tay cầm hoặc cảm ứng chưa chốt.

## 11. Thứ tự thực hiện bản offline đầu tiên

1. Chốt nền tảng đầu tiên và góc camera; duyệt một ảnh nhân vật nhìn nghiêng, bảng màu, kích thước sprite.
2. Dựng map thử, di chuyển, va chạm, camera và tương tác với một NPC.
3. Làm hội thoại phân nhánh, một chướng ngại và một quyết định NPC tự nguyện; kiểm tra NPC có chùa riêng.
4. Xây hệ thống chùa người chơi, cư dân tự nguyện, kiểm đếm không trùng và điều kiện 1.000.
5. Mở rộng map thử lên nhiều NPC/câu hỏi/sự kiện; hoàn thiện lưu/tải.
6. Làm giao diện, hoạt ảnh, âm thanh và cân bằng thời gian đạt mốc.
7. Chỉ khi vòng chơi offline ổn định mới bắt đầu phòng mạng nội bộ.

### Tiêu chí nghiệm thu bản chơi thử

- Khởi động, chơi và lưu/tải khi thiết bị không kết nối Internet.
- Mỗi NPC tương tác có câu hỏi riêng và một chùa riêng; từ chối là một trạng thái hợp lệ.
- Không nhân vật nào bị kết nạp hoặc chuyển chùa nếu chưa có quyết định tự nguyện.
- Số Phật tử của người chơi được tính đúng, không gộp chùa NPC và không đếm một cư dân hai lần.
- Đạt 999 chưa mở map; đạt 1.000 mở map cho đúng người chơi, không phụ thuộc NPC/người khác.
- Lưu rồi tải lại vẫn giữ nguyên hội thoại, thành viên, chùa và map đã mở.
- Các hoạt ảnh được duyệt giữ cùng một nhân vật, cùng hướng nhìn, không phát sinh tay chân, vật phẩm hoặc màu sai.

## 12. Các quyết định còn cần người dùng chốt

1. Nền tảng bản đầu: Windows, Android hay cả hai? Cách điều khiển ưu tiên?
2. Góc camera và loại bản đồ: nhìn ngang, nhìn từ trên xuống hay góc 3/4? Nhân vật nhìn nghiêng hiện chỉ là asset thử.
3. “Tam quan” chính xác nghĩa gì trong nội dung game? Truyền thống/tài liệu Phật học hoặc người duyệt thoại là ai?
4. Một NPC đã có chùa riêng có thể đồng thời là đệ tử/đồng hành của người chơi theo quy tắc nào? Tư cách này có được tính vào chùa người chơi không?
5. Mỗi map dự kiến có bao nhiêu NPC tương tác và thời lượng mục tiêu để đạt 1.000?
6. Chùa đã mở khóa map có giữ quyền đi tiếp nếu số thành viên sau đó giảm dưới 1.000 không?
7. Mốc 50, 100, 1.000 người chơi là số đồng thời trên toàn game, một máy chủ hay cùng một map?
8. Bluetooth cần truyền toàn bộ dữ liệu game hay chỉ dùng ghép cặp/tìm phòng? Giai đoạn 3 có Internet hay tiếp tục mạng nội bộ?
9. Bộ 64 màu áp dụng toàn game hay mỗi sprite? Kích thước khung và danh sách thiết bị mục tiêu để kiểm tra độ rõ?
10. Có hệ thống chiến đấu không, hay chướng ngại chỉ gồm đường đi, tài nguyên, đối thoại và nhiệm vụ xã hội?

**Bước cụ thể gần nhất:** chốt ba mục 1–3, duyệt nhân vật gốc một hướng và làm vòng chơi thử gồm di chuyển → gặp một NPC → lựa chọn tự nguyện → tiến độ chùa → lưu/tải.

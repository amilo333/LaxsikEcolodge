# Laxsik Ecolodge Java Server

Backend Spring Boot này đang được chuyển dần từ `../server` (Express.js). Trong giai đoạn chuyển đổi, không xóa hoặc chỉnh backend Node.js cũ.

## Đã chuyển

- `GET /api/health`
- `GET /api/rooms`
- `GET /api/rooms/available`
- `GET /api/rooms/{id}`

Không có endpoint tìm kiếm riêng. Các API trả về danh sách nhận luôn tham số
`search` cùng với các tham số lọc và phân trang:

```text
GET /api/rooms?search=mountain&page=1&limit=10
GET /api/rooms/available?checkInDate=2027-01-10&checkOutDate=2027-01-12&search=mountain&page=1&limit=10
```

Các endpoint ghi dữ liệu phòng và xác thực vẫn do backend Node.js xử lý cho đến giai đoạn tiếp theo.

## Chạy local

PowerShell không tự đọc file `.env`. Hãy đặt biến môi trường trước khi chạy:

```powershell
$env:MONGO_URI = "mongodb://localhost:27017/laxsik-ecolodge"
$env:CLIENT_URL = "http://localhost:3000"
mvn spring-boot:run
```

Backend Java mặc định chạy tại `http://localhost:8080`.

## Kiểm tra

```powershell
Invoke-RestMethod http://localhost:8080/api/health
Invoke-RestMethod "http://localhost:8080/api/rooms?page=1&limit=10"
```

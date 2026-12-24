# release/ — JAR chạy sẵn

`BAI08-NHOM05.jar` là bản build sẵn từ mã nguồn trong `src/`. Người khác chỉ cần clone kho Git và có **Java 11 trở lên**, không cần cài NetBeans hay build lại.

## Chạy ngay sau khi clone

- Windows: nhấp đôi `server\run-server.bat` (máy phát) hoặc `client\run-client.bat` (máy nhận).
- Linux/macOS: `bash server/run-server.sh` hoặc `bash client/run-client.sh`.
- Hoặc chạy trực tiếp:

```bat
java -jar release\BAI08-NHOM05.jar
```

Các script tự chọn `dist\BAI08-NHOM05.jar` nếu bạn đã build trong NetBeans; nếu chưa có thì dùng `release\BAI08-NHOM05.jar`.

## Build lại (tuỳ chọn)

- NetBeans: mở thư mục dự án → **Clean and Build** → tạo `dist/BAI08-NHOM05.jar`.
- Không có NetBeans: chạy `scripts\build-javac.bat` (Windows) hoặc `bash scripts/build-javac.sh` (Linux/macOS), cần JDK 11+.

Sau khi sửa mã nguồn, nhớ chép bản build mới vào `release/BAI08-NHOM05.jar` để người khác dùng ngay.

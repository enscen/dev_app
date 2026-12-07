# Buddhist Calendar Bar Context

Read this file before each new command/session.

Project: Windows Buddhist Calendar Bar, separate from `desktop/DateCodeBar`.

Main module: `desktop/BuddhistCalendarBar`
Android module: `buddhistCalendarAndroid`

Build:

```powershell
desktop\BuddhistCalendarBar\build.ps1
$env:JAVA_HOME='D:\codex-android-toolchain\jdk-17'; $env:ANDROID_HOME='D:\codex-android-toolchain\android-sdk'; D:\codex-android-toolchain\gradle-8.0\bin\gradle.bat :buddhistCalendarAndroid:assembleDebug
```

Runtime:
- Java Swing app packaged by `jpackage`.
- Main class: `com.utcbase64.buddhistcalendar.BuddhistCalendarBarApp`.
- Settings folder: `%APPDATA%\BuddhistCalendarBar`.
- Settings file: `settings.properties`.
- Editable events file: `events.csv`.
- Quote cache: `quotes-cache.csv`.

Data formats:
- Quote CSV columns: `STT,NỘI DUNG` or optional `date,quote`.
- Quote display order follows `STT`; one quote is shown for each 15-minute slot, then cycles.
- Quote copyright/source: Enscen Excel quote file, compiled from Dharma talks of Thầy Kim Cương (Tuệ Nhãn Như Lai Minh Vương Phật) and Ngài Ngọc Đỉnh Lôi Ân Bồ Tát.
- Vietnamese quote notice: Bản quyền nguồn Quote là file Excel của Enscen; nguồn nội dung file Excel là tổng hợp bài pháp của Thầy Kim Cương (Tuệ Nhãn Như Lai Minh Vương Phật) và Ngài Ngọc Đỉnh Lôi Ân Bồ Tát.
- Event CSV columns: `type,calendar,month,day,name`.
- `type`: `vietnam` or `buddhist`.
- `calendar`: `solar` or `lunar`.
- Android death anniversaries are stored in app SharedPreferences by lunar `month/day/name`; input uses one `dd/MM` lunar field plus name; matching lunar days show a yellow dot.

Behavior:
- Main bar shows solar/lunar date and today's Vietnam/Buddhist events; if none, it shows the next Buddhist event with lunar day/month and countdown.
- App merges new bundled default events into existing `events.csv` on startup.
- Second line shows quote from public Google Sheet CSV, with local cache fallback, rotating every 15 minutes.
- Drag to any screen position; position persists.
- Left-click opens month calendar; right-click opens menu.
- Android APK has Activity + resizable horizontal home screen widget with clock, solar/lunar date, Buddhist event/countdown, and 15-minute quote rotation.
- Android Activity can choose a local image as background via `ACTION_OPEN_DOCUMENT`.
- Android Activity month calendar changes month by horizontal swipe, shows red dots for Vietnam/Buddhist events, yellow dots for lunar death anniversaries, and tapping a marked day opens a full-size day detail view.
- Android Activity shows an upcoming death-anniversary line with name and countdown when anniversary data exists.

Codex style:
- Reply short, direct, Vietnamese preferred.
- For even shorter replies, install Caveman for Codex:

```powershell
npx skills add JuliusBrussee/caveman -a codex
```

Then use `/caveman` per session.

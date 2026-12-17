# 取圖精靈

導覽列第三格。三步：貼 YouTube 網址 → 在縮圖牆挑畫面 → 填圖資後存進圖庫。有未完成的草稿時，按【取圖】會直接回到草稿那一步

## Sub-features

- `wizard-resume`：有草稿時按【取圖】直接續做（標題是那支影片的名稱）
- `wizard-step1`：第一步貼網址或 videoId，有 `歷史紀錄`
- `wizard-step2`：縮圖牆，每格描述 `第 N 格 mm:ss`，已收藏的格子標 `已收藏`；上方有影片播放器
- `wizard-step3`：填圖資後存進圖庫
- `wizard-back`：返回鍵從第二步回第一步、再按一次離開精靈，草稿保留

## How to get to it (user POV)

- 點底部導覽【取圖】
- 從 YouTube app 分享影片給 videoshot（`ShareReceiverActivity`）

## Driving it with vs

Preconditions:

- 基本前置條件都成立
- 走完整三步需要「沒有草稿」；2026-12-17 scott 有一份草稿（螺螄粉那支影片），這時只能驗續做與返回

- **續做草稿。** 執行 `vs nav 取圖`，等 2 秒後 `vs dump wizard-resume`、`vs shot wizard-resume`。標題是草稿影片的名稱，有描述 `影片`、`播放進度`、`N 張照片`，格子描述 `第 1 格 00:00`…
- **返回保留草稿。** 執行 `vs back` 兩次（每次一下、中間 dump），回到首頁；再 `vs nav 取圖`。又回到同一支影片的第二步（標題相同）
- **完整取圖（會改圖庫，沒有草稿時才走）。** `vs snapshot` → `vs nav 取圖` → 第一步 `vs tap 貼上 YouTube 網址`、`vs type https://youtu.be/<videoId>` → 每一步先 `vs dump` 找下一步的按鈕文字 → 第二步點格子挑畫面 → 第三步填圖資存檔 → 回首頁看到新圖、帳號頁 `收藏片段` 加一 → `vs restore`
- **證據。** `wizard-resume.xml/png` 與返回後再進的 dump（標題一致）；完整取圖要有首頁前後兩份 dump

## Gotchas

- **右上角【✕】（描述 `放棄這次取圖`）絕不按**：會清掉 scott 的草稿與截圖。`vs` 已禁按，`tap-xy` 也會擋
- 有草稿時沒辦法開新的取圖：不能為了驗收放棄 scott 的草稿，回報「完整取圖沒驗：有未完成草稿」
- `vs snapshot` 會連草稿一起備份，`vs restore` 會連草稿一起還原
- 精靈是全螢幕、沒有底部導覽，只能 `vs back` 一次一下離開
- 第三步的描述、標籤多半要中文，adb 打不出來：選既有的標籤與地點，描述留空或請 scott 輸入
- 第一步的網址欄文字是 `https://youtu.be/…`（提示字），點描述 `貼上 YouTube 網址` 那塊

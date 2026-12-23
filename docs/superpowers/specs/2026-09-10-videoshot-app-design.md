# videoshot App 設計規格書

> 從任何 YouTube 影片挑出畫面，成為可依時間瀏覽、依標籤與語意檢索的個人圖庫（Android 原生 app，Kotlin）
> 建立日期：2026-09-10
> 狀態：**現行規格**（本文即現況，見第〇節「本文的維護方式」）

---

## 〇、本文件的定位

本文是 videoshot **唯一的現行規格**，取代 2026-08-27 的 web 版規格（SvelteKit on Cloudflare）。
那份規格、它的實作計畫（2026-09-01）與畫面契約附錄已從 `docs/` 移除，內容留在 git 歷史；
其中仍然有效的結論 —— storyboard 技術事實、取圖精靈的互動規則、資料模型、2026-09-01 的 UI 決定 —— **已全部併入本文**。

改變的是**部署形態**，不是產品：

| | web 版（2026-08-27，已取代） | 本文（2026-09-10） |
|---|---|---|
| 形態 | SvelteKit PWA ＋ Cloudflare Workers | **Android 原生 app**（Kotlin ＋ Jetpack Compose）；iOS 暫不做 |
| 資料 | D1 ＋ R2（伺服器） | **本機 SQLite ＋ 檔案**，沒有自有後端 |
| 認證 | Cloudflare Access ＋ Google | **不需要登入**；Google 帳號只用於 Drive 備份 |
| 跨裝置 | 資料在伺服器，天然同步 | **Google Drive 整包備份／還原**（換機與災難復原） |
| 手動補圖 | 使用者自己截圖、再從相簿選 | **app 內一鍵截圖**（相簿選圖原為退路，2026-12-16 拿掉） |
| 縮圖來源 | storyboard 經 Worker 代理 | storyboard **由 app 直接下載**（原生 app 不受 CORS 限制） |
| 文字查詢 | Gemini（伺服器持有金鑰） | **使用者自帶 Gemini 金鑰**，沒有則退回規則式解析 |

**不變的**：取圖精靈的三步流程與互動規則、`shot` 資料模型、年月縮圖牆、標籤與地點檢索、Lightbox、
分類資料夾、原片播放，以及 [`驗收操作手冊`](../../../mockups/uiux-v2/驗收操作手冊.md) 的 UI 條目。

### 本文的維護方式

**本文永遠描述現況。** 有異動就改本文，不在頂部累積變更紀錄 ——
讀者不該先讀到過期的內容、再回頭套用一張修訂表。

- **歷史** 交給 git（`git log --follow` 這個檔案）
- **排程** 交給 [`plans/`](../plans/)：做什麼、什麼順序、驗收條件
- **本文** 只回答：要什麼、為什麼、技術事實是什麼

尚未定案的地方就地標 ⏳，第十六節另有彙總清單。

---

## 一、需求

### 1. 核心目標

把散落在 YouTube 上的影片畫面，收成**一個可以像相簿一樣瀏覽、像資料庫一樣檢索的個人圖庫**。不限於自己的影片，任何看得到的影片都能收。
自己手機裡的照片與影片，則先在 app 裡剪成一支影片、以非公開上傳到自己的 YouTube 頻道，再用同一套取圖流程收進來（第十九節；入口與選素材已完成，其餘規劃中）。

### 2. 三個目標情境

**情境 A —— 依時間回顧**
打開首頁就是一面依年月分組的縮圖牆，往下滑就是往更早的時間走。想找「去年夏天」就選時間，牆面直接跳過去。

**情境 B —— 依標籤或語意找圖**
「加勒比海夜潛看到的大蝦」—— 用一句話描述，或點幾個標籤，把符合的畫面找出來。點縮圖就能跳回原影片的精確秒數播放。

**情境 C —— 一次收一整支影片**
看到一支值得收藏的影片，一趟流程走完：貼網址 → 從整支影片的縮圖裡批次挑 → 統一給它們標籤與地點 → 完成。

### 3. 功能需求

- **批次取圖**：一支影片的所有可用畫面一次攤開，勾選即收藏。
- **降噪**：連續相似的畫面進場時就先收斂掉。
- **補洞**：YouTube 沒提供的畫面，在播放器上一鍵截圖補上。
- **低成本入庫**：填資料以批次為預設，描述允許留空。
- **年月瀏覽**：首頁即圖庫，依事件日期分組。
- **標籤與語意檢索**：兩種查詢法並存。
- **秒數級回放**：點縮圖跳回原影片的該秒。
- **換機不掉資料**：備份到使用者自己的 Google Drive，新手機一鍵還原。
- **剪輯（第十九節；階段 18 入口與選素材、階段 19 時間軸編輯已完成，階段 20～23 規劃中）**：手機裡的照片與影片依時間排成一支影片，分割、刪除後上傳到自己的 YouTube（非公開），完成後接回取圖精靈。

### 4. 產品定位

**單人、單機的個人工具。** 資料只在使用者自己的手機與自己的 Google Drive 裡，沒有任何中央伺服器持有任何人的資料。

「純本機」**不等於離線** —— 內容本體是 YouTube 影片，播放、取新圖、抓 metadata 都必須連網：

| 需要網路 | 離線可用 |
|---|---|
| 取圖精靈、播放、備份與還原、縮圖回填、剪輯的上傳（Gemini 查詢解析階段 17 起暫停） | 瀏覽、首頁篩選、編輯圖資、資料夾管理、剪輯的編輯與輸出 |

---

## 二、技術事實

> 以下均為實際驗證過的結果（標 ⏳ 者除外）。storyboard 的部分自 web 版規格原樣保留 ——
> 它們描述的是 YouTube 的客觀行為，與部署形態無關。

### 1. YouTube Storyboard（縮圖來源）

YouTube 為進度條預覽功能，替每支影片預先產生 sprite 拼圖。**這是取得影片內真實畫面的唯一非下載途徑。**

spec 字串（watch page 的 `playerStoryboardSpecRenderer`）格式：

```
{baseURL}|{L0 spec}|{L1 spec}|{L2 spec}|{L3 spec}

每個 level spec：width#height#frameCount#cols#rows#intervalMs#nameReplacement#sigh
L3 範例：320#180#25#3#3#1000#M$M#rs$AOn4CL...
```

| 層級 | 單格尺寸 | 每張 sheet | 用途 |
|---|---|---|---|
| L0 | 48×27 | 10×10 = 100 格 | 只在沒有別的層級時使用（很短的片），見下方 |
| L2 | 160×90 | 5×5 = 25 格 | 僅在該影片沒有 L3 時降級使用 |
| **L3** | **320×180** | **3×3 = 9 格** | **本專案主力** |

**關鍵特性：總格數固定、間隔隨片長縮放。** 總格數約 100～160 格，間隔實測落在 1s / 2s / 5s / 10s 幾檔。

- 一支 3 分鐘的影片每 2 秒一張，一支 30 分鐘的影片每 12 秒一張 —— **影片越長，可挑的畫面越粗**，這正是截圖補洞要補的洞。
- **縮圖牆的張數與影片長度無關**，永遠是一兩百張；**一支影片的 L3 sheet 最多約 18 張、約 1 MB**。
- **`frameCount` 一律比片長多一格**：spec 給 ceil(片長 ÷ 間隔) ＋ 1 格，第 k 格代表 k × 間隔，所以**最後一格的時間點總是超過片長**
  （178.8 秒、每 2 秒一格的影片 spec 寫 91 格，最後一格標 180 秒；2026-10-20 抽查 6 支都是這樣）。
  縮圖牆只放時間點 ≤ 片長的格子（`Storyboard.frameCountWithin`），多出來的那一格不上牆、它所在的 sheet 只有那一格時也不下載。
  片長用精確的毫秒數（見第 4 點的欄位表）—— `lengthSeconds` 四捨五入過，281.5 秒的影片記成 282，282 秒那一格就判不掉

**L0 的間隔寫 0、sheet 檔名是 `default`**（`nameReplacement` 欄，L1～L3 是 `M$M`）：100 格平均分布在整支片。
很短的片（2026-10-31 實測 3、6、11 秒）**只有 L0**，69 秒的片才有 L1～L3。只有 L0 時取圖精靈照樣用它，間隔以片長 ÷ 100 換算
（`pickLevel` 的 `durationSec`）；沒有片長可換算時只拿來定位格子（裁切、回填），詳情頁的預覽不用它。

**sheet 的副檔名是 `.jpg`，內容其實是 WebP**（`RIFF` 開頭，2026-09-15 實測）。
Android 的 `BitmapFactory` 兩種都吃得下所以 app 不受影響，但**離開 Android 的工具就會踩到** ——
Java 的 `ImageIO` 解不了 WebP，而且是安靜地回傳 null，不拋例外。

定位取「最近的一格」而非「之前的一格」（對照 YouTube 播放器 hover 預覽驗證），誤差為 **±間隔/2**。
解析與定位的參考實作是 `src/lib/storyboard.ts`（`parseStoryboardSpec`、`pickLevel`、`frameAt`、`sheetUrl`），連同其單元測試移植成 Kotlin。

### 2. sprite 簽章的效期不可知

sprite URL 含 `sigh` 簽章。回應的 `cache-control: max-age=21600`（6 小時）是 **CDN 快取時間，不是簽章效期**。
實測同一條 URL 簽發 **70 小時後仍回 200**；竄改 `sigh` 或拿掉 `sqp` 則立即 403。
簽章實際多久失效**沒有承諾也量不出上限** → **任何需要 sheet 的時刻，都以「當下重抓 watch page 取得新 spec」為準**，不依賴存下來的舊 spec。

### 3. 原生 app 不受 CORS 限制

web 版的整套代理架構源自瀏覽器的同源政策（`i.ytimg.com/sb/`、watch page、InnerTube 都不回 CORS header）。
**原生 app 的 HTTP 請求不受同源政策約束**：watch page、sprite、InnerTube 都能直接取得，下載後的像素也能直接讀取。

代價：這些請求從使用者手機的 IP 發出，大量連續請求可能被限流或要求「確認你不是機器人」→ 批次作業必須自我節流（第十一節）。

### 4. watch page 能提供的欄位

watch page 內嵌的 `ytInitialPlayerResponse` 一次提供取圖所需的全部資料，因此**不使用 YouTube Data API**（見附錄 A-11）：

| 需要的資料 | 來源 |
|---|---|
| 可否播放 | `playabilityStatus.status`（`OK` / `UNPLAYABLE` / `LOGIN_REQUIRED` / `ERROR`…）與 `reason` |
| 標題、頻道、片長 | `videoDetails.title` / `author` / `lengthSeconds`（整數秒，四捨五入） |
| 精確片長 | `streamingData.formats[]` 與 `adaptiveFormats[]` 的 `approxDurationMs` 取最大值（各格式差幾十毫秒）。只用來決定縮圖牆的格數；讀不到時退回 `lengthSeconds`。草稿也存這一欄，續做時算出的格數才跟存草稿時一樣 |
| 上傳日期、是否不公開 | `microformat.playerMicroformatRenderer.publishDate` / `isUnlisted`（2026-09-13 實機確認；`uploadDate` 為同值，取其一即可） |
| **可否嵌入播放** | `playabilityStatus.playableInEmbed` —— **掛在 `playabilityStatus` 底下，不是 `microformat`**。決定播放器的載入方式，見第二節第 5 點 |
| storyboard spec | `storyboards.playerStoryboardSpecRenderer.spec` |
| **拍攝日期** | ❌ **沒有**。原本來自 Data API 的 `recordingDetails.recordingDate`（上傳者選填、多數為空），本版放棄 |

**失敗分類**（參考實作：`mockups/server.mjs` 的 `fetchSpec`）：

| `result` | 判斷條件 | 意義 |
|---|---|---|
| `ok` | 抓得到 spec | 正常 |
| `video_unavailable` | `playabilityStatus` 不是 `OK`，且沒有 `videoDetails` | 影片不存在、私人、已刪除、地區限制 |
| `no_storyboard` | 有 `videoDetails`，但沒有 spec | 影片本身沒有（過短、直播中、剛上傳） |
| `parse_failed` | 連 `videoDetails` 與 `playabilityStatus` 都撈不到 | **頁面結構變了，解析器失效** |
| `rate_limited` | HTTP 429，或 `LOGIN_REQUIRED` 且 `reason` 含「機器人」或「not a bot」 | 被 YouTube 擋住，稍後再試 |
| `fetch_failed` | HTTP 非 2xx 或網路錯誤 | 環境問題 |

判定順序很重要：先確認影片能不能播，再談有沒有 storyboard。

與參考實作的一處差異：`playabilityStatus` 為 `LOGIN_REQUIRED`（年齡限制等）時，**即使有 `videoDetails` 也歸為 `video_unavailable`** ——
app 內的播放器同樣播不了，進第二步沒有意義。
例外是「確認你不是機器人」：狀態一樣是 `LOGIN_REQUIRED`，只能看 `reason` 分，歸為 `rate_limited`（2026-12-17）
⏳ 沒錄到真的被擋的頁面，`reason` 的寫法照社群回報推的，第一次真的被擋時要核對

### 5. 播放器畫面能不能讀

web 版：YouTube iframe 是跨來源內容，`canvas.drawImage()` 後 `toBlob()` 必定拋 `SecurityError`，**完全沒有繞法** —— 所以圖只能由使用者自己提供。

原生 app 有兩條候選路徑，**2026-09-13 已在實機（Xiaomi 2107113SG／Android 12／WebView 151）判定**（第十二節）：

- **JS canvas —— 採用。** WebView 直接載入 YouTube 頁面當**頂層文件**（不是 iframe），注入 JS 對 `<video>` 做 `drawImage`。
  YouTube 以 MSE 播放，`<video>` 的來源是頁面自建的 `blob:` URL，同源，**實測 canvas 不會被 taint**。
  拿到的是影片原始解析度（實測 360×640～1280×720）、沒有任何 UI 疊加的畫面，秒數取自同一個元素且精準（`t=10.000`）。
  耗時 23～111ms。**不受版面、捲動、播放器收合影響。**
- **原生截圖（`PixelCopy`）—— 可行但不採用，留作備案。** 速度快 3～4 倍（8～34ms），
  但它截的是**螢幕上的像素**，依賴 `getBoundingClientRect()` ＋ `getLocationInWindow()` 的座標換算：
  實測在 `m.youtube.com` 上播放器收合後**截到了 YouTube 的頁首黑條而不是影片，而且不會報錯**，
  只會安靜地存下一張錯的圖；直式影片也只拿得到 192×343（低於縮圖目標寬度）。
  日後若 JS canvas 被擋才切換過去，屆時**必須加上截後驗證**。

**截得到不等於解得出**：`toDataURL` 在影片尚未載入（`videoWidth=0`）時會回傳 `"data:,"` 而**不拋例外**，
解出來的 bitmap 是 null。`capture` 必須把這種情形當成一種失敗型態處理。

**載入方式依 `playabilityStatus.playableInEmbed` 決定**（第二節第 4 點）：

| 值 | 載入 | 實測 |
|---|---|---|
| `true` | `https://www.youtube.com/embed/{id}?playsinline=1&controls=0&cc_load_policy=0&rel=0` | 畫面全乾淨、多為 720p。**不會自動播放，且 `v.play()` 無效 —— 必須點掉封面覆蓋層的播放鍵**（見下） |
| `false` | `https://m.youtube.com/watch?v={id}` | 實測播得出被擋的影片，但只有 360p，且頁面帶 YouTube 頂列與靜音鈕（JS canvas 不受影響） |

**怎麼啟動播放**（2026-09-15 實機實測，Android WebView）：embed 載完（`onPageFinished`）時，
`<video>` 已經存在，但播放器停在 `unstarted` 狀態 —— `readyState=0`、`networkState=0`（NETWORK_EMPTY）、
`src` 是空字串，**還沒有任何媒體來源**。對這樣的 `<video>` 呼叫 `play()` 只會把 `paused` 翻成 `false`，
不拋例外、畫面也不動。

必須點掉畫面上那層封面（cued overlay）的播放鍵。**一次普通的 JS `.click()` 就夠了**，
不需要合成 `MotionEvent`：點完之後 `readyState` 立刻變 4、`src` 拿到 blob URL、`currentTime` 開始前進。

選擇器是 **`.ytmCuedOverlayPlayButton`** —— app 的 WebView 拿到的 embed 是**行動版**（`ytm*`）DOM，
桌機版的 `.ytp-large-play-button` 在這裡**從來不存在**。頁面上沒有 iframe，全部在同一份文件裡。
注意這是個混血 DOM：播放器容器仍帶 `ytp-*` 類名（`html5-video-player ytp-hide-controls … unstarted`），
但覆蓋層與控制列是 `ytm*`／`ytPlayerControls*`。**不要把 `.ytp-play-button` 放進選擇器** ——
那是控制列的播放／暫停鍵，正在播時點下去是暫停。

跳播的順序不必特別處理：在 `readyState=0` 時設定 `currentTime`，
依 HTML 規格會被當成「預設起播位置」保留，媒體接上後就從那裡開始（實測跳到 100 秒後從 100.06 秒起播）。

**放進 Compose 時，WebView 的 `layoutParams` 必須自己指定 `MATCH_PARENT`。**
`AndroidView` 預設塞給子 View 的是 `WRAP_CONTENT`；WebView 高度一旦是「包住內容」，
Chromium 就以不確定的高度排版，YouTube 那條 `html` → `body` → `#player` → `<video>`
的 `height:100%` **整條算成 0**。這個症狀很難認：影片真的在播（有聲音、`readyState=4`、
`currentTime` 前進），Android 側的 `webView.height` 也正確，但 `<video>` 的版面高度是 0，
**畫面上播放器整片空白**。補 CSS 無效（實測連 `html{height:100%!important}` 都算出 0px），
重載也無效 —— 問題不在頁面樣式，在 WebView 的排版高度不確定。

### 6. 縮圖的實測尺寸

| | 大小 |
|---|---|
| L3 單格重新編碼為 WebP q75 | 平均 **5.9 KB**（實測 9 支影片，為 sheet 內每格的 0.96 倍） |
| 整張 L3 sheet（9 格） | 平均 54.0 KB |

換算圖庫量級：1,000 張 ≈ 6 MB、10,000 張 ≈ 60 MB、100,000 張 ≈ 600 MB。

### 7. SQLite 版本

FTS5 的 **trigram tokenizer 需要 SQLite 3.34 以上**，多數 Android 版本內建的 SQLite 比這舊 →
**必須使用自帶 SQLite 的驅動**，不可依賴系統 SQLite。
**2026-09-13 實機確認**：`androidx.sqlite:sqlite-bundled:2.7.0` 的 `BundledSQLiteDriver` 自帶 **SQLite 3.50.1**，
含 FTS5 trigram（3 字查詢命中、2 字不命中，與下述限制一致），`VACUUM INTO`（備份快照用）亦可用。
不需要改用 `requery/sqlite-android`。

trigram 的另一個限制：**少於 3 個字元的查詢字串不會比對到任何列**（「大蝦」「露營」都是 2 個字）→ 處理方式見第八節。

### 8. Gemini 對 YouTube 影片的可及性（2026-08-07 實測）

| 隱私設定 | Gemini 可分析 |
|---|---|
| public | ✅ |
| unlisted（不公開） | ✅ 實測通過 |
| private | ❌ |

v1 不直接使用（v1 的 Gemini 只做查詢解析），但決定了 v2 第四步 AI 的可行性（第十七節）。

---

## 三、整體架構

```
Android app（Kotlin ＋ Jetpack Compose）
├─ :app
│   ├─ ui/          首頁・查詢・取圖精靈・相簿・原片播放・帳號・Lightbox・剪輯（`ui/clip/`：剪輯頁、選方向、選素材）（Compose）
│   ├─ youtube/     OkHttp 抓 watch page 與 sheet；**解析與失敗分類在 :core/youtube**（純邏輯，JVM 測試）
│   ├─ thumbs/      下載 sheet → 裁切 → WebP 編碼 → 存檔；thumbFor(shot) 單一讀取入口
│   ├─ capture/     截圖介面：JS canvas 實作
│   ├─ query/       Gemini 解析器（可選，失敗退回 :core 的規則式解析器；階段 17 起沒有畫面入口）
│   ├─ backup/      VACUUM INTO → Drive appDataFolder；保留 3 份；還原
│   ├─ backfill/    還原後的縮圖回填（WorkManager）
│   ├─ media/       手機的照片與影片（MediaStore）：清單、拍攝時間排序、縮圖、權限判定（階段 18）；完成後刪原檔（`MediaDeleter`，階段 22）
│   ├─ publish/     剪輯上傳到 YouTube（可續傳）、等 storyboard、等每日上限、上傳前授權的步驟（階段 21；純規則在 :core/publish）
│   └─ data/        repo 介面 → Room（library.db ＋ cache.db）
└─ :core（純 Kotlin，不依賴 Android SDK）
    ├─ storyboard   spec 解析、pickLevel、frameAt、sheetUrl（自 storyboard.ts 移植）
    ├─ similarity   dHash（輸入灰階像素陣列）＋ 相似畫面收斂
    ├─ youtube      watch page 解析、欄位對應、五種失敗分類（吃錄製的頁面）
    └─ queryparse   規則式查詢解析
```

`:core` 獨立成純 Kotlin 模組的理由：這些是整個系統最需要測試的純邏輯，放在不依賴 Android SDK 的模組裡，
單元測試直接在 JVM 上跑，不需要模擬器或 Robolectric。

### 核心設計原則

1. **沒有自有後端。** app 直接對 YouTube、Google Drive、Gemini 發請求；不部署任何伺服器。
2. **單一入庫路徑。** 只有取圖精靈一個入口。
3. **不下載影片。** 所有畫面來自 storyboard 或使用者在播放器上截的圖。不碰 yt-dlp。
4. **無法重建的在 `library.db`，DB 外面的都能重建。** 這條決定了備份範圍（第十節）與檔案佈局（第四節）。
5. **影像處理在 app 內，重運算放背景執行緒**（coroutines 的 `Dispatchers.Default`）。裁切、縮圖、dHash 不卡 UI 執行緒。
6. **功能降級，絕不當機。** storyboard 與 watch page 是非官方介面，必須假設它們終將改版失效。

### 模組邊界（實作時不得違反）

| # | 邊界 | 理由 |
|---|---|---|
| 1 | **所有 DB 存取只走 repo** | 測試可換 in-memory DB；schema 變動只影響一層 |
| 2 | **縮圖讀寫只走 `thumbs`**。畫面只呼叫 `thumbFor(shot)`，不知道圖是 storyboard 格、手動補圖自己的小圖、還是頂著用的那一格；720p 大圖也只從 `thumbs` 拿（`HdThumbs`：720p 與換下來的小圖） | 多種來源、缺圖／無法取回的預留圖，都收斂在一處 |
| 3 | **所有對 YouTube 非官方端點的存取只走 `youtube`** | YouTube 改版時只修一個模組 |
| 4 | **截圖實作藏在 `capture` 介面後面** | POC 的結果只決定介面後面接哪個實作，不影響精靈的畫面 |
| 5 | **Google Drive 只在 `backup` 裡用**；`backup` 以 `BackupStore` 介面存取 Drive | 測試可用假的 BackupStore |
| 6 | **本機相片與影片的讀取與刪除只走 `media`**；畫面與 ViewModel 只碰 `MediaLibrary`、`MediaDeleter` 介面與 `MediaThumbLoader`，不直接碰 `ContentResolver` | 權限差異（完整、部分、拒絕）與 MediaStore 欄位的退回規則收斂在一處；測試可用假的 MediaLibrary |
| 7 | **YouTube Data API（`www.googleapis.com/upload/youtube/v3`）只在 `publish` 裡用**；`youtube.upload` 的授權仍只在 `backup` 的 `GoogleAuth` 拿，watch page 仍只走 `youtube` | 官方 API 與非官方端點各自收斂；上傳流程可用假的 `YoutubeUploader` 在 JVM 測試 |

### 專案結構

Gradle 專案放在根目錄的 **`android/`**（預留日後 `ios/` 並列的位置）。

```
videoshot/
├── android/                  # Gradle 專案（本規格的實作）
│   ├── app/                  # :app 模組
│   │   └── src/
│   │       ├── main/
│   │       ├── test/         # 本機單元測試
│   │       └── androidTest/  # 儀器測試（假播放器、錄製的 watch page、Compose UI 測試）
│   ├── core/                 # :core 模組（純 Kotlin）＋ 其 JVM 單元測試
│   └── settings.gradle.kts
├── mockups/                  # UI 原型（歷史參考；pnpm compare 與 storyboard.ts 仍用到），pnpm mock
└── docs/superpowers/
```

### UI 元件層

`:app` 的 `ui/theme/` 放三套尺標與色盤：色彩（`Palette`、`OnDarkColors`；地點／標籤的種類色 2026-12-21 起是色系的 `kind`，不再有固定的 `KindColors`）、
間距（只用 4/8/12/16/24/32，唯一的例外是首頁／資料夾內容縮圖格線的 1dp）、字級（13/15/17/20/24/28 與 Regular／Medium／Bold）。
`ui/common/` 放**共用元件**，畫面一律用它們，不直接用 Material 的預設元件拼版面：

| 元件 | 角色 |
|---|---|
| `VsTopBar`、`VsBottomNav` | 頂欄（固定 60dp＋1dp 分隔線；首頁、相簿、相簿內頁、封存相簿不畫分隔線）與底部導覽（上緣分隔線一個實體像素；「取圖」是主色實心方塊；最後一格依帳號連結狀態顯示人像或 Google 頭像（還沒抓到時用頭像字母），文字維持「帳號」） |
| `VsTagChip`、`ChipKind` | 標籤小膠囊，帶種類圖示與種類色（只有兩種：地點＝定位針、標籤＝`#`，標籤不分種類，2026-10-23；兩者同色、靠圖示分辨，顏色是色系的 `kind`，預設色系是珊瑚紅 `#E8590C`，2026-12-21）；**沒選的一律是文字色 4% 半透明的中性底、無框**（一般與迷你尺寸都是，2026-10-12；主色只留給「已選」）；可點的分**動作型**（預設，當按鈕）與**切換型**（`isToggle`，帶選取語意，選取時變主色實心＋白字）。Lightbox 的深色底另用白色 12% 半透明（同一條規則的深色版，見第六節） |
| `VsButton`、`VsIconButton`、`VsToolbarPill` | 按鈕（主要／次要／純文字／破壞性）、只有圖示的方形按鈕（跟文字按鈕同高，例如取圖第二步的【全選】【截圖】）與工具列小按鈕；紅色只給破壞性 |
| `VsListRow`、`VsSettingGroup`、`VsSettingNote`、`VsRadioRow`、`VsStepper`、`VsSelectField` | 清單列與設定頁元件組（帳號頁與其子畫面一律用它們；群組內列與列之間的分隔線是一個實體像素；緊貼在頂列下面的群組不畫上框線，頂列的 1dp 底線就是它的上框線，不疊成粗線） |
| `VsSearchTopBar`、`VsClearQueryButton` | 頂欄的搜尋模式（整條頂欄換成搜尋框（一般的 `VsTextField`）＋【取消】，同高、分隔線跟著頂欄（相簿不畫））與搜尋框裡的【✕】；相簿清單用 |
| `VsTextField`、`VsEmptyState`、`VsActionDock`、`VsStepIndicator`、`VsUnderlineTabs` | 輸入欄（單行一律高 48dp、字級 17，跟 `VsDateField`、`VsSelectField`、`VsPickerSearchBox` 同高，2026-12-21 統一；新增／重新命名相簿的對話框也用它）、空狀態、底部動作列（自動避開系統導覽列與鍵盤；跟底部導覽同高）、步驟條（2026-10-13 起取圖精靈不再使用，元件留在元件總覽頁）、底線分頁 |
| `VsBottomSheet` | **全 app 的底部抽屜一律用它**（不直接用 Material 的 `ModalBottomSheet`）：底色與拖曳把手統一。抽屜頂部的距離（把手上 12、下 4dp，Material 預設上下各 22dp）只在 `VsBottomSheet.kt` 的 `SheetDragHandleTop`／`SheetDragHandleBottom` 調 |
| `VsSheetHeader`、`VsTextAction` | 底部抽屜的標題列（固定 48dp，左右有沒有按鈕都一樣高，左邊可放返回鈕，下面一條一個實體像素的分隔線）、文字樣式的動作鈕（能按時主色＋底線，不能按時灰字） |
| `VsPickerSearchBox`、`VsOptionRow`、`VsCreateOptionRow`、`VsRemovableTag` | 選單（首頁篩選、地點與標籤選擇器，2026-12-18）：搜尋框（已選的項目以可點掉的膠囊放在框裡，後面接著打字）、一列一個選項（高 56dp、整列可點；多選是圓角方形勾勾、單選是圓形，選取時藍底白勾；搜尋字符合的片段加粗）、最上面的「新增「某某」」列 |
| `VsSkeletonArea`、`VsSkeletonBlock` | 任意形狀的骨架屏：區域裡排灰塊，一道亮光由左往右連續掃過整區（shimmer；取圖精靈續做時的縮圖牆與抽屜、篩選選單讀候選時） |

可互動元件一律有 `focusRing()` 與 TalkBack 名稱，觸控區最小 44dp。開發測試版另有**元件總覽頁**（見第十三節「開發測試版專用工具」），
逐一列出每個元件的各種狀態，是視覺的權威參考。

### 工具鏈

這是一個多語言 repo，**各目錄由各自的工具鏈管理**：

| 目錄 | 語言 | 建置與套件管理 |
|---|---|---|
| `android/` | Kotlin | Gradle（附 wrapper，Windows 用 `gradlew.bat`）；Android Studio |
| `mockups/` | JavaScript（Node） | pnpm |
| `extension/`（未來，第十八節） | TypeScript | pnpm workspace 成員 |
| `ios/`（未來） | Swift | Xcode／SwiftPM（需要 macOS 或雲端建置） |

pnpm 只管 JS／TS 的部分，不參與 Kotlin 與 Swift 的建置。**根目錄不設統一的建置協調器**（Turborepo 等）——
各目錄之間沒有建置相依，共用的只有本規格定義的資料格式（第四節「跨平台的資料契約」）。

web 版程式碼（`src/`、`tests/`、`static/` 與 SvelteKit／Vite／Playwright 設定）在實作計畫的清理階段**一次刪除**。
刪除前必須先把 `src/lib/storyboard.ts` 搬進 `mockups/` —— `mockups/server.mjs:42` 在執行期讀取它，刪了 `pnpm mock` 就開不起來。

### 技術選型

| 模組 | 技術 | 說明 |
|---|---|---|
| 語言與 UI | Kotlin ＋ Jetpack Compose（Material 3） | 選型理由見附錄 A-12 |
| applicationId | `com.xenyaa.videoshot`（Kotlin 套件同名；POC 用 `com.xenyaa.videoshot.poc`） | OAuth client 綁定它與簽章憑證，**上線後不可改** |
| 最低版本 | minSdk 28（Android 9） | 當初為取圖精靈從相簿選圖用的 `ImageDecoder` 從 26 升上來（scott，2026-10-28）；相簿選圖 2026-12-16 拿掉後維持 28，不降回 |
| 非同步 | Kotlin coroutines ＋ Flow | 重運算在 `Dispatchers.Default` |
| 資料庫 | Room 2.8 ＋ `BundledSQLiteDriver` | 自帶 SQLite 3.50.1，已確認含 FTS5 trigram（第二節第 7 點）；FTS5 表以原生 SQL 在 `RoomDatabase.Callback` 的 `onCreate` 建立（Room 的 `@Fts4` 不支援 FTS5），查詢該表的 DAO 方法要加 `@SkipQueryVerification`；**交易一律用 driver API 的 `useWriterConnection` ＋ `Transactor.withTransaction`**，`room-ktx` 的 `RoomDatabase.withTransaction` 走舊的 `SupportSQLiteOpenHelper` 路徑，設了 `setDriver` 之後不可用 |
| 依賴注入 | 手動注入（`VideoshotApp` 持有 `AppContainer`，建構子注入） | 單人專案、模組數量不多；不引入額外建置負擔，測試直接 new 假實作。WorkManager 自寫 `WorkerFactory` |
| WebView | Android System WebView | `evaluateJavascript`、自訂 header、注入 CSS；截圖與播放皆已實機驗證（第二節第 5 點） |
| 背景作業 | WorkManager | 自動備份與縮圖回填 |
| HTTP | OkHttp | watch page、sheet、Drive REST、Gemini |
| Google 授權／Drive | Google Identity Services 的 `AuthorizationClient` ＋ Drive REST v3 | scope 只要 `drive.appdata` |
| 金鑰儲存 | Android Keystore ＋ DataStore | Gemini 金鑰加密後存放 |
| 圖片解碼／編碼 | `BitmapFactory`、`Bitmap.compress(WEBP_LOSSY)` | 平台內建 WebP 編碼器，不引入影像處理套件 |
| 縮圖顯示 | Coil | 本機檔案與 BLOB 的延遲載入與記憶體快取 |
| 本機媒體 | MediaStore ＋ 執行期權限（`READ_MEDIA_IMAGES`／`READ_MEDIA_VIDEO`／`READ_MEDIA_VISUAL_USER_SELECTED`；Android 12 以下 `READ_EXTERNAL_STORAGE`） | 剪輯選素材用；不用相片挑選器（附錄 A-13：它給的 URI 不能刪除） |
| 存到手機相簿 | MediaStore（Android 10 起不要權限；9 以下 `WRITE_EXTERNAL_STORAGE`） | 剪輯成品存 `Movies/videoshot/`、Lightbox【截圖】存 `Pictures/videoshot/` |
| 設定值 | DataStore（Preferences） | 裝置本地，不進備份 |
| 測試 | JUnit（`:core`）、androidx.test ＋ Compose UI Test | 見第十三節 |
| 建置 | Gradle（Android Studio，Windows 可直接建置與安裝） | 不需要雲端建置服務 |
| 精靈的步驟導覽 | `WizardStep` 狀態 ＋ `BackHandler`，**不引入 Navigation Compose** | 三個步驟、單一進入點，路由／深連結／回退堆疊都用不到；階段 7 做底部導覽時再評估 |
| 圖表 | Mermaid | 版控友善 |

---

## 四、資料模型

### 兩個 SQLite 檔

| 檔案 | 內容 | 備份 |
|---|---|---|
| **`library.db`** | 無法重建的東西：影片、shot、地點、標籤、資料夾（手動補圖的圖片存在 `thumbs/`、不進備份，2026-12-17 階段 24）；加上由它們算出、跟裝置無關的查詢輔助資料（全文索引、統計表） | ✅ 整個檔案 |
| **`cache.db`** | 這台裝置自己的狀態：縮圖回填進度、精靈草稿、篩選候選的最近使用時間、剪輯草稿、720p 大圖的狀態 | ❌ |

**為什麼要拆**：縮圖在不在是**每台裝置各自不同**的事實。若把「縮圖 OK」存進 `library.db`，它會跟著備份到 B 手機，
但 B 上根本還沒有那張圖。拆開之後，B 還原時 `cache.db` 是空的，回填作業掃一遍缺哪些就好。

**查詢輔助資料放 `library.db` 而不是 `cache.db`**：它們由資料庫觸發器在同一個交易裡維護，跟圖資永遠一致，而且換一台裝置內容也一樣；`cache.db` 只放「每台裝置各自不同」的事實。

> **欄位命名規則沿用：凡是由 AI 產生或輔助的欄位，一律加 `ai_` 前綴。**

### `library.db`

```
video ── 被取過圖的 YouTube 影片（不一定屬於使用者）
  ├─ id              YouTube Video ID，即網址裡的 11 碼（PK）
  ├─ title           影片標題（watch page videoDetails.title），唯讀
  ├─ channel_title   頻道名稱（videoDetails.author），唯讀
  ├─ published_at    上傳日期（microformat.publishDate），必定有值
  ├─ duration_sec    片長（videoDetails.lengthSeconds），截圖時間的上限與 v2 AI 區間裁切
  ├─ privacy         'public' | 'unlisted' | 'unknown'
  ├─ sb_spec         最近一次取得的 storyboard spec JSON；簽章可能已過期，
  │                  需要 sheet 時一律重抓 watch page（第二節第 2 點）；抓不到時為 null
  └─ added_at        第一次對這支影片取圖的時間

shot ── 使用者從影片挑出的單一畫面（本系統的第一級公民）
  ├─ id              自動遞增整數（PK）
  ├─ video_id        → video.id
  ├─ at_sec          ★ 這張圖在影片的第幾秒（唯一的時間軸欄位）
  ├─ source          'storyboard'（storyboard 裁出）| 'manual'（截圖；2026-12-16 前也可能是相簿選圖，資料上分不出來）
  ├─ frame_index     storyboard 的第幾格，用於去重；manual 為 null
  ├─ sb_level        storyboard 圖所用的層級（3 或降級時的 2/1）；manual 為 null
  ├─ event_date      ★ 事件發生日期，首頁年月分組的依據；預設 = video.published_at，可改
  ├─ place_id        → place.id；沒有地點為 null（刪地點時設成 null，圖不動）
  ├─ description     使用者手寫的描述；允許留空，是全文檢索的主要素材
  ├─ ai_transcript   （v2）AI 聽到的語音內容；v1 恆為 null
  ├─ ai_visual_desc  （v2）AI 看到的畫面描述；v1 恆為 null
  ├─ ai_raw          （v2）AI 原始輸出 JSON 快照；v1 恆為 null
  └─ created_at      入庫時間

place ── 地點（一張圖最多一個）
  ├─ id              自動遞增整數（PK）
  ├─ name            顯示名，如 "宜蘭礁溪"；唯一（「礁溪」是另一筆地點，靠合併整理）
  └─ aliases         別名 JSON 陣列；檢索時視同 name；合併時舊名與舊別名自動加進來

tag ── 標籤（不分種類，畫面上一律是 `#`；v4 拿掉 kind 欄位。地點在 place，不在此）
  ├─ id              自動遞增整數（PK）
  ├─ name            顯示名，如 "小橘" / "露營"；唯一
  └─ aliases         別名 JSON 陣列，如 ["我家的貓","橘貓"]；檢索時視同 name

shot_tag ── shot 與 tag 的多對多
  ├─ shot_id / tag_id
  └─ source          'human'（v1 唯一值）；v2 加 'ai'（AI 推測、待人工確認）

folder ── 使用者自訂的相簿（樹狀；畫面上叫「相簿」）
  ├─ id              自動遞增整數（PK）
  ├─ parent_id       上層 → folder.id；根層為 null；深度上限 5 層
  ├─ name            同一層內不可重名，長度上限 50
  ├─ created_at
  └─ archived_at     封存時間（v3 新增）；null＝沒封存。只有根層相簿會設值，子相簿跟著上層一起隱藏

shot_folder ── shot 與 folder 的多對多（一張圖可同時放進多個資料夾）
  ├─ shot_id / folder_id（PK 為兩者組合）
  └─ added_at        資料夾內預設排序＝新加入在前

shot_fts ── FTS5 虛擬表（tokenizer = trigram）
  └─ 索引 description（v2 追加 ai_transcript + ai_visual_desc）；地點不進全文索引

shot_stat ── 統計（觸發器維護，見下方「統計表」）
  ├─ month / kind / ref_id（PK）   month＝YYYY-MM；kind 0＝全部（ref_id 0）、1＝地點、2＝標籤
  └─ cnt
shot_stat_total ── 每個地點／標籤的總數（kind / ref_id 為 PK）
```

### 統計表

用途：首頁月份標籤、月份選單、首頁篩選抽屜的候選清單、標籤管理與帳號頁的張數。目標規模是 100 萬張，這些畫面原本每次都要把整個圖庫
`GROUP BY` 一遍；現在改讀統計表（16A 建表與觸發器，16B 畫面改讀）。讀它的畫面：首頁月份標籤、月份選單、首頁篩選抽屜的候選清單（階段 17 前是查詢頁）、帳號頁統計、標籤管理。

- 9 個觸發器維護（`StatsSchema.kt`）：加一用 UPSERT（沒有就建、有就加），減一用 UPDATE（沒有那一列就什麼都不做，不會產生負數）；
  減到 0 的列不刪，**讀取端一律加 `cnt > 0`**；刪圖用 `BEFORE DELETE`（那時標籤關聯還在才查得到要扣哪些標籤，之後外鍵連動刪關聯時發現圖已不在而跳過，不重複扣）；
  換月份與同月只換地點兩個觸發器用 WHEN 互斥；刪標籤、刪地點時整批刪掉它的統計列。
- **為什麼不在 app 程式碼裡更新**：app 不必在每個寫入點記得更新；統計跟圖資在同一個交易裡成功或失敗；觸發器存在檔案裡，日後其他平台打開同一個檔案也生效。
- 實機量測（2107113SG，100 萬張，2026-10-07）：候選清單（全部時間）v1 要 9.2 秒，讀統計表 0.007～0.01 秒；月份選單 0.004～0.009 秒、某月標籤 0.01 秒。
  寫入成本（觸發器開著）：取圖 100 張入庫 0.17 秒、編輯一張 0.003～0.004 秒、地點改名 0.003～0.004 秒。
  v1→v2 升級（開檔時一次性，含 100 萬張）84.1 秒。
- 合併的寫入成本（16C，2026-10-08 實機 100 萬張，觸發器開著、每列各觸發一次統計更新）：repo 合併地點（10 萬張，含別名更新與檢查）2.83 秒（單次樣本，目標 ≤ 3 秒）、同一次 SQL 直接合併 1.83～1.86 秒、合併 22 萬筆關聯的大標籤 3.4～3.5 秒（目標 3 秒，超過）。16A／16B 時期（尚未做別名更新）量到的是地點 2.2～2.4 秒、大標籤 3.9～4.5 秒，已被上面的數字取代。
- 已決定接受（2026-10-07）：合併大標籤與合併地點的耗時（地點現在 repo 層量到 2.83 秒，在 3 秒內）、大標籤超過 3 秒的目標、不做加速；合併時顯示「合併中…」（16C 已實作，見第九節「標籤與地點管理的規則」）。
- 候選清單帶「某月以前」條件：候選清單依**全部時間**的張數排序（`shot_stat_total`），時間範圍只拿掉範圍內沒有圖的項目（16B 設計決議 3），實測 0.056 秒（2020-01 以前，100 萬張，手機）。
- 16B 實測（2107113SG，100 萬張，暖機後中位數）：月份選單 0.67 → 0.014 秒；首頁某月標籤 0.95 → 0.06～0.08 秒（量測庫每月有 2,010 個不同的地點與標籤，真實圖庫每月只有幾十個；統計表讀取本身 0.012 秒；目標 0.05 秒，接受）；候選清單（全部時間）11.2 → 0.007 秒、顯示更多 500 筆 0.036 秒；標籤管理 4.1～4.3 → 0.059 秒；帳號頁統計 0.2 → 0.009 秒；首頁第一頁 0.005 秒、往下滑 0.016 秒。

**id 用自動遞增整數**：還原是整包覆蓋、不做合併（第十節），不會有兩台裝置各自產生 id 的衝突，不需要 UUID。

**`event_date` 的預設值一律是 `published_at`**（watch page 沒有拍攝日期）。因為永遠是上傳日，
第三步的時間欄位用**中性說明**呈現即可（第五節），不需要警告色。

### `cache.db`

```
thumb_state ── 照片的縮圖在這台裝置上的狀態（每張照片最多一列，手動補圖也有）
  ├─ shot_id         → library.db 的 shot.id（PK）；刪照片只刪一列
  ├─ video_id
  ├─ sb_level / frame_index  用的縮圖格：自己的層級還在就是自己的格；手動補圖、或自己的層級不在了，
  │                  是最接近收藏秒數的那一格（頂著用）；還沒抓到時為 null
  ├─ state           'missing'（待回填）| 'ok' | 'lost'（無法取回）
  │                  | 'capture'（手動補圖、影片沒有逐段縮圖：不標 lost，照片牆顯示沙漏，等截圖補）
  ├─ attempts        回填失敗次數
  ├─ next_try_at     下次重試時間（退避）
  ├─ lost_reason     'video_unavailable' | 'no_storyboard' | 'retries_exhausted'
  下面三欄由截圖工作與 Lightbox 寫入（階段 26）：
  ├─ hd_state        'none'（沒有）| 'ok'（有）| 'skip'（不截：影片不能嵌入）| 'unplayable'（影片不能播）
                     舊版的 'unlike_once'（不像一次）與 'skip' 在 cache.db v9 改回 'none'（2026-12-18）
  ├─ hd_seen_at      最後看過時間：最後一次點開或截到的時間
  └─ hd_bytes        720p 檔案大小；算總量、挑要刪的都只查這裡，不掃資料夾
  頂著用的小圖不另外記：用的縮圖格不是照片自己的層級與格號、手動補圖沒有 S 小圖、或還沒有小圖，就是頂著用的（第七節「720p 大圖」）

draft ── 取圖精靈草稿（只有一列：最近一支）
  ├─ video_id
  ├─ step            1 | 2 | 3
  ├─ payload         JSON：已勾選的 frame_index、手動補圖清單（檔名 ＋ at_sec）、
  │                  第三步填好的圖資（不存 dHash 指紋，理由見第五節）
  └─ updated_at
```

實作上 `draft` 用固定主鍵只留一列，存新的直接覆蓋舊的。

```
facet_recent ── 地點與標籤最近一次被「使用」的時間（首頁篩選抽屜的排序用，第六節「首頁」）
  ├─ kind / ref_id    1＝地點（place.id）、2＝標籤（tag.id）（PK 為兩者組合，同統計表的編號）
  └─ used_at          最後一次使用的時間（epoch 秒）
```

`facet_recent` 不進備份：它是使用習慣而不是圖資，掉了只是抽屜順序退回張數排序，用一陣子就恢復。
還原時跟整個 `cache.db` 一起清空——還原後地點與標籤的編號跟原本的對不上，本來就不能沿用。
`cache.db` 同樣以 Room migrations 管理，v1→v2 只新增這張表（`thumb_state` 與 `draft` 不動）；它不進備份，沒有備份相容性的問題。
v2→v3（階段 19）新增剪輯草稿 `edit_draft`（欄位見第十九節「資料」）。還原備份時**不清** `edit_draft`：草稿引用的是這台手機的相片與影片，跟圖庫無關。
v3→v4（階段 20）新增剪輯任務 `edit_task`；v4→v5（階段 21）替它加 `failed_step`、`upload_url`、`video_id`（欄位見第十九節「資料」）。
v5→v6、v6→v7 對 `edit_task` 加欄位（第十九節「資料」）。
v7→v8（階段 24）清空重建 `thumb_state`：它不進備份，升版後回填重掃即可，不用搬資料
v9→v10（階段 29）對 `edit_task` 加說明、標籤、給取圖精靈的預填（第十九節「資料」）

### 檔案佈局

```
<app 正式資料目錄>/          # Context.filesDir = /data/user/0/<套件名稱>/files
                              # app 私有，相簿與檔案管理員看不到
                              # 不可用系統快取目錄；解除安裝 app 時一併刪除
├── library.db
├── cache.db
├── thumbs/{videoId}/L{level}/{frameIndex}.webp    # storyboard 縮圖；永不淘汰
├── thumbs/{videoId}/S{shotId}.webp                # 手動補圖的小圖；永不淘汰，不進備份
├── edits/{taskId}/out.mp4                         # 剪輯輸出的成品；存進相簿或上傳完就刪（第十九節「資料」）
└── drafts/{videoId}/
    ├── sheets/L{level}/M{n}.jpg                    # 取圖用的 sheet，綁在草稿上
    └── manual/{uuid}.webp                          # 尚未完成入庫的手動補圖

<app 快取目錄>/               # Context.cacheDir，系統可能清掉，只放可重建的東西
├── preview/{videoId}/L{level}/M{n}.jpg             # 原片播放拖曳預覽用的 sheet（第六節「播放器」）
└── hd720/{videoId}/{shotId}.webp                   # 720p 大圖（第七節「720p 大圖」）；上限 2 GB
```

- **層級進路徑是必要的** —— 續做時重抓 spec 可能換到別的層級，沿用舊檔就是拿 L2 的 sheet
  去裁 L3 的座標，裁出來的是別的畫面而且看起來完全正常。
- **不可放在系統快取目錄**：Android 的 `cacheDir` 可能被系統或使用者的「清除快取」清空，一清就要重新回填。放在快取目錄的只有原片播放的預覽 sheet：被清掉只是下次拖曳時重新下載；另有 720p 大圖：被清掉就重截
- **已收藏的縮圖永遠不淘汰** —— 它們就是圖庫本身，不是快取。10,000 張約 60 MB（第二節第 6 點），沒有設容量上限的必要（附錄 A-8）。
- **sheet 綁在草稿上**：精靈完成或捨棄草稿時整個 `drafts/{videoId}/` 一起刪；回填時每支影片裁完即刪。任何時刻最多約 1 MB（附錄 A-7）。
- **系統備份一律排除**：設 `android:allowBackup="false"`。
  備份機制只有一套（Drive），避免系統自動還原出一份與 Drive 不一致的資料。

### 跨平台的資料契約

app 的程式碼（Kotlin）綁定平台，但**資料格式不綁定**。以下兩條是日後移植到其他平台（例如 iOS 以 Swift 開發、或 Chrome 擴充功能）時唯一需要沿用的東西，
實作時不得破壞：

1. **縮圖識別碼是邏輯 key，不是檔案路徑。** 識別碼為 `{videoId}/L{level}/{frameIndex}`，由 `shot` 的 `video_id`、`sb_level`、`frame_index` 推導。
   手動補圖的識別碼是 `{videoId}/S{shotId}`，由 `shot` 的 `video_id`、`id` 推導；不用秒數：暫停時連按兩次【截圖】，兩張秒數一樣，會共用一個檔
   **DB 裡不得存任何絕對或相對檔案路徑**；識別碼對應到哪種儲存（Android 為檔案、日後的 iOS 同樣可用檔案、瀏覽器為 OPFS 或 IndexedDB）只在 `thumbs` 模組內決定。
   上方檔案佈局裡的 `thumbs/…webp` 是行動平台的對應方式，不是資料的一部分。
2. **`library.db` 的 schema 是跨平台的資料格式。** 任何平台只要能開 SQLite（瀏覽器可用官方 SQLite WASM 版，含 FTS5），
   就能直接還原同一份備份檔 —— 手機的備份可以還原到另一個平台，反之亦然。因此：
   - schema 變動一律走 migrations，不做平台特有的欄位或型別；
   - 不放 BLOB（手動補圖的圖 2026-12-17 起存成檔案，`shot_image` 拿掉之後就沒有 BLOB 欄位）；
   - 時間欄位用 ISO 8601 字串或 Unix 秒，不用平台特有的日期格式；
   - 任何平台開啟 `library.db` 都必須啟用 `PRAGMA foreign_keys = ON`：統計觸發器的正確性依賴外鍵連動
     （刪圖時連動刪掉 `shot_tag` 列，`shot_stat_tag_delete` 的 `WHEN EXISTS` 才會跳過、不重複扣；刪地點時 `place_id` 才會被設成 NULL）。

> 移植時真正需要重新評估的不是資料格式，而是**同步模型**：手機與其他平台若要同時使用，
> 就超出「換機與災難復原」的範圍，進入附錄 A-4 的模型 C（雙向合併）。

### 設定值（裝置本地，不進備份）

| 項目 | 存放 |
|---|---|
| 過濾相似強度（高／中／低） | DataStore |
| 上次變更時間、上次備份時間 | DataStore |
| Gemini 金鑰 | 以 Android Keystore 的金鑰加密後存 DataStore |
| 背景補圖的冷卻：停到幾點、連續停下幾次（小圖回填與 720p 共用） | DataStore |
| 背景補圖今天開過幾支影片（日期＋支數） | DataStore |

換一台裝置，設定值回到預設、Gemini 金鑰需重新輸入 —— 對單人工具可接受，且金鑰不應出現在備份檔裡。

### 去重

`shot` 對 `(video_id, frame_index)` 建唯一索引（`frame_index` 為 null 的手動補圖不受限）。
同一支影片只用一個 storyboard 層級（該影片的最高可用層級），不混用。
重複取圖時，已收藏的格子在縮圖牆上標示「已收藏」且不可再勾選。

### 索引

- `shot(event_date, id)` —— 首頁時間軸與 keyset 分頁
- `shot(video_id)` —— 取單片所有 shot（原片播放的【重新取圖】確認框張數）
- `shot(place_id)` —— 地點篩選與 facet
- `place(name)` 唯一 —— 地點名稱查編號
- `shot_stat(kind, ref_id, month)` —— 某個地點／標籤每個月幾張、月份選單
- `shot_tag(tag_id)` / `shot_tag(shot_id)` —— 多對多 join
- `folder(parent_id)` —— 資料夾樹展開
- `shot_folder(folder_id, added_at)` —— 資料夾內容 keyset 分頁
- `shot_folder(shot_id)` —— 「這張圖在哪些資料夾」與刪除連動

### schema 版本

以 Room migrations 管理（`PRAGMA user_version`）。還原舊版備份時自動跑遷移；**備份的 schema 比 app 新則拒絕還原**，提示先更新 app。

實作上：`LIBRARY_SCHEMA_VERSION` 是唯一的版本來源，`LIBRARY_MIGRATIONS` 必須涵蓋從 1 到現行版本的每一階
（`MigrationTest` 盯著兩者對得上）；備份相容性由 `checkBackupSchema()` 判定為 `OK`／`NEEDS_MIGRATION`／`TOO_NEW`。
遷移若重建 `shot` 表，必須一併重建 `shot_fts`、它的三個觸發器與統計表的觸發器。**v1→v2 不重建 `shot` 表**（`DROP TABLE` 會經外鍵連動刪光關聯），改用 `ADD COLUMN`＋`DROP COLUMN`。
**v2→v3 只對 `folder` 做 `ADD COLUMN archived_at INTEGER`**（預設 null），不動其他表；還原 v1、v2 備份時依序升上來，全部相簿當作沒封存。
**v3→v4 只對 `tag` 做 `DROP COLUMN kind`**（標籤不分種類，2026-10-23）；`tag` 上沒有引用它的索引或觸發器，舊備份升上來標籤一個不少，只是種類丟掉。
**v4→v5 刪掉 `shot_image`**（階段 24）：舊備份裡手動補圖的圖片丟掉，之後從 YouTube 重截；app 還沒上架，scott 的圖庫裡 `shot_image` 是空的，沒有資料要搬

### 相對 web 版的變動

| 動作 | 項目 | 理由 |
|---|---|---|
| **移除** | 所有表的 `owner_id` | 單人單機 |
| **移除** | `video.recorded_at` | watch page 沒有；不再呼叫 Data API |
| **移除** | `shot.thumb_key` | 路徑由 `(video_id, sb_level, frame_index)` 推導；手動圖改存 `shot_image` |
| **新增** | `shot.sb_level` | 推導縮圖路徑用 |
| **新增表** | `shot_image` | 手動圖無法從 YouTube 重建，必須進備份（v5 拿掉，見附錄 A-5） |
| **新增表** | `shot_stat`、`shot_stat_total` | 原本以為本機幾萬筆即時算就好而拿掉彙總表；目標改成 100 萬張後實機量到查詢頁候選清單要 9 秒，改由觸發器維護（沒有 web 版擔心的同步問題） |
| **新增表** | `place` | 地點要能改名、合併、加別名（2026-10-07） |
| **移除表** | `sb_probe` | 沒有伺服器，也沒有需要告警的管理員 |
| **新增檔** | `cache.db`（`thumb_state`、`draft`、`facet_recent`、`edit_draft`） | 裝置本地狀態不可進備份 |

---

## 五、取圖精靈（核心）

### 入口

底部導覽列五格等寬（階段 17 拿掉「查詢」、階段 18 加入「剪輯」、2026-11-08 剪輯與取圖對調）：

```
照片 ・ 剪輯 ・ 【取圖】 ・ 相簿 ・ 帳號
```

【取圖】不凸出、不加大，**只用顏色與其他四格區分** —— 導覽列常疊在縮圖牆上方，凸出的按鈕會遮擋內容。

選中的那一格除了變主色、字變粗，**照片、剪輯、相簿三格的圖示換成填滿版**（`VsIcons.ImageFilled`／`ClapperboardFilled`／`FolderFilled`，2026-11-08 scott 要求）；【取圖】本來就是實心方塊、帳號是頭像，不換。

除了【取圖】，還有三個地方直接開某支影片的第二步（跳過第一步）：原片播放的【繼續取圖】（第六節）、剪輯「已完成」的任務（第十九節「完成後」，階段 22）、
從別的 app **分享**進來的 YouTube 網址（下面）。

**從 YouTube 分享進來**（2026-11-17 scott）：app 在系統的分享清單裡（接收 `text/plain`），YouTube 按【分享】→ videoshot 就切到取圖、直接開那支影片的第二步。
- 精靈有**別支**影片的草稿：取圖照常續做它，上面疊確認框「取圖還有未完成的「標題」，要放棄它嗎？」（字同剪輯「已完成」）；
  【放棄並繼續】刪掉那份草稿、開分享的這支，【取消】留在原本的草稿。草稿就是**同一支**時不問，直接續做。
- 開第二步同剪輯「已完成」：沒網路或影片抓不到就停在第一步顯示原因。app 剛啟動時等草稿讀完才判斷，不會把它蓋掉。
- 分享的文字解不出 YouTube 影片：不開 app，跳提示「這不是 YouTube 影片網址」。
- 分享由一個不畫畫面的接收頁轉給 app 本體（app 開著就沿用那一份），所以不會在 YouTube 底下多開一份 app；代價是返回不會回到 YouTube。

### 流程總覽

```mermaid
flowchart TD
    S0["按【取圖】"] --> D{"有中斷的流程？"}
    D -->|有| RESUME["直接回到中斷的那一步<br/>（不詢問）"]
    D -->|沒有| S1

    S1["第一步：輸入網址或 videoId"] --> S2["第二步：從縮圖牆挑圖"]
    S2 --> S3["第三步：定義圖資"]
    S3 --> S4["（v2）第四步：AI 補充"]
    S3 --> DONE["完成 → 回首頁，捲到該事件月份<br/>提示「已新增 18 張」"]
    S4 -.-> DONE
```

- 三個步驟都**沒有底部導覽**，左上角是返回鍵、右上角是【✕】；**沒有步驟條**（2026-10-13 拿掉，頂欄下面直接是內容）。
- 頂欄返回鍵與 Android 返回同一套：第二、三步回上一步（不會丟失該步的選擇），第一步離開取圖。
- 右上角【✕】＝**放棄這次取圖**（2026-10-18）：不詢問，直接離開取圖，草稿與手動圖一起刪，下次按【取圖】從第一步開始。
- 動詞統一：【下一步】→【下一步】→【完成】。
- **沒有離開確認框**：返回上一步時自動存草稿（存離開的那一步與最新的勾選、圖資），所以從第一步離開時草稿一定還在；
  下次按【取圖】**直接回到中斷的那一步**（2026-10-18 拿掉「上次做到…要繼續嗎？」詢問框），要從頭來就按【✕】。

### 第一步：輸入網址

接受 `youtu.be/xxx`、`youtube.com/watch?v=`、帶 `&t=` 的網址、`youtube.com/shorts/`、以及純 videoId。

點輸入框時讀剪貼簿，裡面是 YouTube 網址就在輸入框下方顯示「貼上剛複製的網址」，點了只帶入、不送出（一進畫面就讀的話 Android 12 以上會跳「已讀取剪貼簿」的提示）。

輸入框下方是**「歷史紀錄」清單**，**預設收著**、只顯示標題列，點了才展開，每次進第一步都是收著的（2026-11-14，讓畫面專注在輸入網址）：正方形的 YouTube 影片封面（裁中間、列高不因封面變高；抓不到時顯示影片圖示）＋標題一行，第二行是頻道、日期、已取張數。**點一列直接進第二步**（不是把網址填回輸入框）；只有**點頻道**是開 YouTube 上的頻道 —— 圖庫不存頻道 ID，點了才抓 watch page 查（2026-11-14）。
清單就是圖庫的 `video` 表，依加入時間新到舊、**最多 20 筆**；標題是圖庫存的。精靈每次開一支影片（第一步、續做都算），
YouTube 回傳的標題或頻道名跟圖庫不一樣就**順手更新圖庫**、重讀清單（2026-10-18：開發用的假資料曾把編號與標題配錯，
點「秦嶺」那列開的是別支影片；影片改名也靠這個跟上）。
資料直接查 `video` 表（依 `added_at` 排序，附各片 shot 數），不另存一份歷史。

按【下一步】後由 `youtube` 模組抓 watch page，一次取得可播放狀態、metadata、storyboard spec；
同時查出**該片已收藏的 `frame_index` 清單**（第二步據此標示鎖定格）。

| 情況 | 行為 |
|---|---|
| 正常 | 進第二步 |
| 輸入框空白 | 「請先貼上 YouTube 影片網址」，不換頁 |
| 解析不出 videoId | 「找不到影片，請確認貼的是 YouTube 影片網址」，不換頁 |
| 沒有網路 | 「沒有網路連線，請連上網路後再試」，不換頁 |
| 被 YouTube 限流（`rate_limited`） | 「YouTube 暫時拒絕連線，請稍後再試」，不換頁 |
| `video_unavailable` 或 `LOGIN_REQUIRED`（年齡限制等） | 「無法讀取這支影片，可能已設為私人或已被刪除」 |
| `no_storyboard` | **仍然進第二步**，縮圖牆顯示空狀態，只能靠【截圖】補 |
| `parse_failed` | 同上，並提示「無法取得逐段縮圖，可以截圖補上」 |
| 這支之前取過圖 | 正常進入，頂部提示「這支已收藏 12 張」，已收藏的格子標示且不可勾 |

### 第二步：從縮圖牆挑圖

```
┌───────────────────────────┐
│ ✕  宜蘭兩天一夜           │
│ 1.貼網址 › 2.挑畫面 › 3.填資料 │
├───────────────────────────┤
│                           │
│    YouTube 播放器         │  ← sticky 釘在頂部；只留影片畫面，手勢與控制層見第六節「播放器」
│                           │
├━━━━━━━──────────────────────┤  ← 細進度條（2dp，白色＝已播）
├───────────────────────────┤
│ 96 張照片，隱藏 32 張相似畫面 [顯示全部]          │
├───────────────────────────┤
│ ┌──┐┌──┐┌──┐┌──┐          │  ← 每列 4 張正方形，格線 1dp（同照片頁）
│ │✓ ││  ││✓ ││  │          │     左上 ✓ ＝已選（只打勾、不畫框）
│ │:00││:10││:20││:30│       │     右下小字＝影片時間
│ └──┘└──┘└━━┘└──┘          │     流光框＝播放器目前播到這格（跟著播放進度走）
│           ⋮                │     灰＋鎖＝先前已收藏
├───────────────────────────┤
│ [全選][截圖][ 下一步（18 張） ] │  ← 只有一列，底下不疊導覽列
└───────────────────────────┘
```

#### 畫質與排列

- **L3（320×180/格）、每列 4 張正方形（裁切置中）、格線 1dp，同照片頁的縮圖牆**（2026-10-13 起，原本每列 3 張 16:9）。 該影片沒有 L3 時自動降到最高可用層級（`pickLevel()`），並提示「這支影片只有較低畫質的縮圖」。
- L2 每列 5 張曾評估並否決：單格辨識度不足以支撐「挑圖」這個動作本身。

#### 載入

- **sheet 由 app 直接下載**（同時 4 張），存進 `drafts/{videoId}/sheets/`。縮圖牆**收到一張就畫一張**，
  同一份檔案同時交給背景執行緒算 dHash。web 版「顯示直連 `i.ytimg.com`、計算另走代理」的雙路徑在原生 app 沒有必要。
- 定位公式（`storyboard` 模組）：

```
frameIndex  = round(t / (intervalMs / 1000))     ← 取最近的一格
perSheet    = cols * rows
sheetIndex  = floor(frameIndex / perSheet)
posInSheet  = frameIndex % perSheet
row = floor(posInSheet / cols),  col = posInSheet % cols
```

- **sheet 回 403**（簽章過期，多發生在隔很久才續做草稿）：先重抓一次 watch page 刷新 spec 再試；
  仍然 403 才**退回顯示該影片的封面圖**（`i.ytimg.com/vi/{id}/hqdefault.jpg`，無簽章、不會過期），使用者仍能靠時間標籤與播放器挑格。

#### 互動：點＝勾選，長按＝跳去播放

| 手勢 | 行為 |
|---|---|
| **點一下** | 切換勾選。整格都是點擊區 |
| **長按 0.5 秒** | 上方播放器跳到該時間點播放，震動回饋 15ms。這是跳播的唯一手勢（2026-10-13 拿掉每格右上角的 ▶）；TalkBack 的動作選單有「跳到這一段」 |
| 播放中 | 流光框（`VsNeonFrame`，2026-12-21 取代 3dp 黃框）：淺琥珀→琥珀→珊瑚→紫→藍的漸層沿格子內緣繞圈（3 秒一圈），光暈往格子內側暈開、約 2.2 秒亮暗一次，像手機收到通知時螢幕邊緣的呼吸燈；顏色固定、不跟色系走（疊在照片上，主色深時看不出來），只畫在格子裡、不溢到隔壁格；手機開「移除動畫」時停在最亮。跟著播放位置走：標在「時間不晚於目前秒數的最後一格」，往回拖也跟著移；還沒播過時不標。播放器下緣有一條細進度條（控制層打開時變粗，第六節「播放器」） |
| 已收藏的格子 | 點下去不會勾選，但**明確提示「這一格已經收藏過了」**；長按仍可跳播 |

挑圖是主要動作，必須拿到最順、不需要瞄準的手勢。「點＝播放、小圓圈＝勾選」曾評估並否決：
96px 寬的格子上小圓圈只有約 20px，選 30 張要精準點 30 次。跳播是次要動作，交給長按。

縮圖牆上面不放操作提示（2026-10-23 scott 嫌突兀，拿掉原本的一次性提示「點一下收藏・長按看看那一段」）。

#### 收斂：進場時就已經過濾過

縮圖牆不是攤開所有格子讓使用者自己找，而是**一進第二步就收斂成候選**，把連續相似的畫面藏起來。

- 頂部狀態列：「N 張照片，隱藏 M 張相似畫面」（N 是沒被藏起來的張數，含手動截圖；下方分隔線一個實體像素）＋【顯示全部】。
  按下後全部出現，狀態列變成「全部 T 張」（T＝storyboard 全部的格子＋手動截圖，就是牆上的格數），按鈕變成【重新過濾】，可以來回切。
  「全部」只用在這時候（2026-10-17：原本收斂後寫「全部 N 張照片」，N 其實是沒被藏起來的張數）。
- 底部動作列不另外寫「N 張候選 · 已選 k」（2026-10-17 拿掉：張數在狀態列、已選數在按鈕上）；按鈕見下方「底部動作列」。
- **隱藏張數完全取決於內容，經常是 0**。storyboard 的取樣間隔由 YouTube 決定（2／5／10 秒），
  對剪接快的影片來說，相鄰格本來就是不同場景 —— 沒有冗餘可收斂。**這是正確行為，不是故障**：
  2026-09-15 實測一支 21 分鐘的美食 vlog（127 格、10 秒間隔），相鄰格的漢明距離中位數 31，
  而相隔 40 格的中位數是 32 —— 兩者統計上無法區分，且 32 正是 64 位元雜湊在兩張無關圖片之間的期望值。
  反過來，靜態運鏡的內容藏得掉很多（演講 163 → 106、固定機位講話 129 → 51，皆為中強度）。
  狀態列在 M = 0 時只講「N 張照片」，不顯示【顯示全部】。
- **強度沿用帳號頁的「取圖 › 過濾相似強度」**（高／中／低，預設中）。切換設定後，以新門檻**對原始格數重算**，不是在已過濾的結果上疊加。
- 演算法：每格縮到 9×8 灰階，算 **dHash**（64-bit 指紋），漢明距離 **≤ 門檻**視為相似。
  依時間順序掃描，每組保留最早的一張 —— 比較的對象是「最近一張**被保留的**」，不是「前一張」
  （跟前一張比的話，畫面緩慢變化時會一路藏到底，只剩第一張）。
  門檻：**高 ≤ 10、中 ≤ 6、低 ≤ 3**（`:core` 的 `FilterStrength`）。2026-09-15 以五支真實影片實測確認：
  三檔在所有樣本上都單調遞增，且全部高於雜訊底噪，不需要調整。
- **9×8 的每一格取的是該區域所有像素的平均，不是單一像素。** 這是正確性要求，不是精緻化：
  單點取樣時把取樣座標挪一個像素，指紋就差**中位數 7 個位元**（p90 13）—— 比中強度的門檻還大，
  比對到的是 WebP 的區塊雜訊而不是畫面內容，收斂因此幾乎藏不掉任何東西
  （2026-09-15 實機症狀：108 格只藏 1 張）。改成區域平均後底噪降到中位數 1～2 個位元（p90 3～5）。
  取樣數學放在 `:core`（純 JVM，測得完），`:app` 只負責用 `Bitmap.getPixels` 把該格像素整塊搬出來。
- 在收斂算完之前，縮圖牆已經先畫出來、可以捲動與點選；狀態列顯示「正在過濾相似畫面…」。

> **效能閘門（R-3）**：2026-09-15 實測，三支影片（3:33／10:35／26:53）各 5 次的 p75 是
> **803／1004／1046 ms** —— 遠低於 3 秒門檻，**維持進場即收斂**。
> 其中指紋 300～500 ms（約每格 3 ms，含解圖）、收斂本身 50～80 ms，計算約佔一半。
> **總時間與影片長度幾乎無關** —— 縮圖牆的張數本來就與影片長度無關（第二節第 1 點）。
>
> 量測機是 Xiaomi 11T Pro（旗艦）＋ WiFi，**不是** R-3 要求的中階機 ＋ 4G 節流，
> 所以這是下限而非典型值；粗估中階機 ＋ 4G 約 3.7 秒，落在「維持，但狀態列要明確可見」的區間
> （狀態列的「正在過濾相似畫面…」已經滿足）。細節見
> [階段 4c 效能量測](../plans/2026-09-15-階段4c-效能量測.md)。

#### 底部動作列

只有一列，由左到右：**【全選】【截圖】【下一步（k 張）】**。【全選】【截圖】是次要按鈕（白底細框、不帶圖示），
【下一步】是主色、撐滿剩下的寬度；三顆一樣高（44dp）。主色只留給【下一步】——它是這一步的終點。
（2026-10-17 前【全選】【截圖】是縮圖牆第一列的小膠囊，捲下去就得捲回頂端才按得到；同一天拿掉【只看已選】。）

**【全選】** —— 全選／全不選切換，已收藏的格子不納入。

**【截圖】** —— 補上 YouTube 沒提供的畫面：

```mermaid
flowchart LR
    A["把播放器拖到<br/>想要的畫面"] --> B["按【截圖】"]
    B --> C["播放器暫停"]
    C --> D["截下當下畫面<br/>＋ 讀取 currentTime"]
    D --> E{"成功？"}
    E -->|是| F["照比例縮到長邊 320 的 WebP<br/>存 drafts/…/manual/"]
    F --> G["以已勾選狀態插入縮圖牆<br/>帶「截圖」小標記"]
    G --> H["播放器繼續播放"]
    E -->|否| X["「這一格截不到」<br/>換一格或稍後再截"]
```

- 圖與秒數在同一瞬間取得（先暫停），因此**不提供 ±1 秒微調** —— 一調就對不上了。
- **失敗判定**：
  - **黑畫面**：截圖失敗時常靜悄悄回一張全黑的圖。判定門檻（2026-09-13 實機校準）：
    **取樣像素的亮度平均 < 16 「且」標準差 < 8**，兩個條件同時成立才算黑畫面。
    **標準差這一項不能省略** —— 實測真黑畫面的亮度平均是 3.0（標準差 2.1），
    而電影的深色開場（黑底白字）平均只有 2.2（標準差 13.7），**比黑畫面還暗**。只看平均會把有效畫面誤判掉。
  - **廣告播放中**：偵測得到時停用【截圖】並說明原因。⏳ POC 八支影片都沒觸發過廣告，`.ad-showing` 這個選擇器在 app 的 WebView 裡**尚未驗證有效**（第十二節）；實作時必須有不依賴它的退路，偵測不到也不能擋住流程。
- **不提供相簿選圖**（2026-12-16 scott 拿掉）：原本是截不到時的退路，可 ±1 秒微調。剪輯已經能把相簿的照片合成影片，
  取圖只收影片畫面。拿掉前存進來的相簿圖照舊顯示、照舊備份；草稿的 `fromGallery` 欄位只為了讀得回舊草稿而留著。
- `capture` 介面的實作為 **JS canvas**（第二節第 5 點、第十二節）。`toDataURL` 成功但解不出 bitmap 時，比照黑畫面走失敗路徑。
- **移除手動圖**（2026-10-18）：截圖格的**右上角有 ✕**（storyboard 格沒有），點了就從縮圖牆拿掉，
  底部列正上方出「已移除截圖 MM:SS【復原】」，**不另外確認**。
  檔案在提示消失（逾時、被下一則蓋掉、離開精靈）之後才刪，所以【復原】放得回原位、原勾選。
  ✕ 的實際尺寸（24×22dp）避開格子中央，點中央仍是勾選。
- **剛截完的反悔**：截圖成功時出「已截圖 MM:SS【復原】」，按【復原】就丟掉那張（檔案直接刪）。
- 移除後再截新的一張，格號照樣往上加、不重用被移除的格號 —— 否則【復原】會讓牆上兩格同號。

### 第三步：定義圖資

```
┌───────────────────────────┐
│ ←  定義圖資              ✕ │
├───────────────────────────┤
│ ┌──┐┌──┐┌──┐┌──┐          │  ← 每列 4 張正方形、貼齊螢幕、格線 1dp（同第二步）
│ │✓ ││✓ ││  ││  │          │     左上 ✓＝目前勾選中（只打勾、不畫框）
│ │●●●○││●●○○││●○○○││●○○○│ │     左下四個小圖示＝時間／地點／標籤／描述，●有值（亮）○沒有
│ └──┘└──┘└──┘└──┘          │
├═══════════════════════════┤
│ 全選 時間✔ 地點 標籤 描述 [完成]│  ← 欄位按鈕是圖示＋下方小字；每一張都有值時右上小綠勾
└───────────────────────────┘
```

進場時從本機的 sheet 裁出勾選的格子，寫入 `thumbs/`；因為 sheet 已在本機，「處理縮圖 12/18」的進度幾乎一閃而過。
進場預設**全選**（第二步剛勾完的那些，多數情況第一輪就是要一起填）。

2026-10-18 scott 改版（原因：抽屜＋【套用】太難操作）：原本的快捷列（全選／反選／未填 N）、詳細資訊抽屜與【套用】、
「N 張 · M 已完成」、縮圖右上的綠色已套用勾、縮圖右下的時間都拿掉，改成底部一列欄位按鈕＋各欄位自己的選擇器。

#### 唯一的規則：選擇器永遠寫進「目前勾選的那些」

- 點縮圖＝切換勾選。【全選】＝勾選圖片牆的每一張；已經全選時再按一次＝全部取消勾選（同第二步的【全選】，圖示也相同）。沒有反選、未填。
- 按【時間】【地點】【標籤】【描述】打開該欄位的選擇器，**按【確定】的那一刻就寫進目前勾選的每一張**，沒有另外的【套用】。
- **一張都沒勾**時按這四顆，按鈕外觀不變，只跳提示「先勾選圖片」。
- 寫入後縮圖左下對應的圖示亮起，這就是回饋；不另外顯示「已套用到 N 張」。

#### 寫入語意：蓋掉，但沒動過就不改

| 情況 | 行為 |
|---|---|
| 在選擇器裡**改過**再按【確定】 | **覆蓋**勾選中每一張的該欄位（標籤亦然：整組換成選擇器裡的那組） |
| **沒動過**就按【確定】 | **什麼都不改**，各張維持原值 |
| 勾選多張且該欄位原值不一致 | 選擇器的輸入框顯示 `〈多個值〉` 佔位字樣（灰色斜體），不動它就不會變 |
| 勾選的值一致（含只勾一張） | 選擇器直接帶出那個值 —— 這就是「單張編輯」 |

**為什麼要有「沒動過就不改」**：第 1 輪標了「露營」、第 2 輪標了「玩水」，之後全選 18 張打開標籤選擇器看一眼就按【確定】，
純粹的「全部蓋掉」會把兩組標籤一起洗掉。

#### 欄位按鈕與選擇器

| 按鈕 | 必填 | 選擇器 | 打勾條件 |
|---|---|---|---|
| **時間**（`event_date`） | 必填 | 月曆對話框（共用元件 `VsDateField` 用的同一個 Material 3 `DatePicker`，可切年份、可切鍵盤輸入）。勾選的日期一致時停在那天，不一致時停在今天；【確定】才寫回，不能清除。日期與月曆以 UTC 午夜換算（`:core` 的 `eventDateToUtcMillis`），不會因時區差一天 | 每一張都有時間 —— 預設帶入 `video.published_at`，所以**一進來就是打勾狀態** |
| **地點**（`place`） | 必填 | 底部抽屜，選單（同照片編輯抽屜）：搜尋框（已選的地點放在框裡）＋一列一個用過的地點（讀 `place` 表中至少有一張圖使用的地點；單選、圓形勾勾，打字即時篩選）。打的字不在清單裡時最上面多一列「新增「某某」」，要新地點一律點這一列；鍵盤完成鍵只在打的字跟既有地點只差大小寫時選既有的，其他情況只收鍵盤（很多人按完成鍵只是要收鍵盤，打到一半的字不能變成新地點）。底部【清除】＋【確定】；沒選地點時【確定】不能按，要清掉地點按【清除】 | 每一張都有地點 |
| **標籤** | 選填 | 底部抽屜，選單：搜尋框（已選的標籤放在框裡，點 ✕ 拿掉）＋一列一個標籤（多選，點了加入或拿掉；新加的排最前面，其餘是用過的、用過越多張的排越前面）。打的字不在清單裡時最上面多一列「新增「某某」」，鍵盤完成鍵同新增；跟既有標籤只差大小寫時用既有的。圖示一律是 `#`（標籤不分種類）。底部【清除】＋【確定】；【確定】＝整組取代；抽屜裡沒有任何標籤時【確定】不能按，要清掉標籤按【清除】 | 每一張都至少有一個標籤 |
| **描述**（`description`） | 選填 | 底部抽屜：多行輸入框，底部【清除】＋【確定】；輸入框沒有字時【確定】不能按，要清掉描述按【清除】 | 每一張都有描述 |

- 按鈕是**圖示＋下方小字**（四個欄位的圖示不好一眼分辨），打勾是圖示右上的小綠勾（16dp 白邊綠圓＋白勾，綠色是色系的 `doneMark`，預設鮮綠 `#16A34A`，比文字用的完成色亮；2026-11-08 scott 嫌原本 13dp 深綠不明顯）；【全選】沒有打勾狀態。
  描述的圖示是「幾行文字」。
- 縮圖左下的四個小圖示依序是時間、地點、標籤、描述；這一張有值就亮（白色），沒有就半透明。顏色不是唯一訊號，
  整格的 `contentDescription` 會唸出哪些欄位有值、哪些沒有（手冊 §零）。

描述可以留空：18 張圖每張都打一段字，沒有人會做完。真正拿來檢索的是標籤與地點，它們天生適合批次。

#### 長按縮圖：看單張的圖資

長按縮圖會震一下，旁邊浮出一個**背景半透明的小浮窗**，列出這一張的時間、地點、標籤、描述與影片時間點（沒有值的欄位寫「未設定」），
讓使用者確認單張的資料對不對。**點畫面任何地方才關閉**；長按不會改變勾選。

### 完成

**每一張都有時間與地點才按得下【完成】**（2026-10-18 scott 決定；之前是「每一張都套用過」）。還不能按時【完成】是灰色，
但按下去會跳提示「每一張都要設定【時間】和【地點】才能完成」，不是完全沒反應；沒有「仍要完成嗎？」的確認框。

完成後：

1. **`library.db` 一個 transaction 寫完**：`video`（首次取圖時新增）、`shot`、`shot_tag`；不含圖。
   寫完拿到 `shot.id`，再把 `drafts/{videoId}/manual/{uuid}.webp` 搬成 `thumbs/{videoId}/S{shotId}.webp`，搬完才做第 2 步清草稿
   搬檔前 app 被殺的話，那張照片入庫了但沒有小圖，回填先拿最接近的縮圖格頂著（第十一節）；精靈不另存 720p：新照片在 720p 預取排第一（第七節「720p 大圖」）
2. 在 `cache.db` 替本批每張記一列 `thumb_state`：小圖寫好的記 `ok`、沒寫好的記 `missing`；刪除 `drafts/{videoId}/` 與 `draft` 列。
   兩個檔案無法共用 transaction；這一步若沒做到也無妨 —— `thumb_state` 可由「縮圖檔在不在」重新推導，回填掃描會自行修正。
3. 標記「有變更」，並檢查自動備份條件（第十節）。
4. 導回首頁 → 捲到該 `event_date` 的月份 → toast「已新增 18 張」。

縮圖檔在第三步進場時就已寫好（路徑由影片、層級、格號推導）。若在 transaction 之前當掉，只會留下未被引用的檔案，
下次取到同一格時直接覆蓋，不會壞掉。

### 草稿：中途離開

- 存在 `cache.db` 的 `draft` 列 ＋ `drafts/{videoId}/` 目錄，**只記最近一支**，不進備份。
- 內容：`videoId`、步驟、已勾選的 `frame_index`、手動補圖清單、第三步填好的圖資，
  以及上次抓到的 storyboard spec 原字串與影片資訊（標題、頻道、上傳時間、長度、公開狀態、能否 embed；2026-10-18 加；精確片長 2026-10-20 加）。
- **續做時縮圖牆的格數跟草稿記的不一樣**：換了層級 → storyboard 的勾選與圖資整批丟掉，只留手動圖、往後搬到新分界；
  **同一層級只是格數變了**（例：2026-10-20 起超過片長的最後一格不上牆，舊草稿多記一格）→ storyboard 的勾選與圖資留下
  （超出新格數的那幾格除外），手動圖跟著分界搬。手動圖的勾選與圖資一律跟著搬，不是一律勾上。
- 下次按【取圖】**直接續做**，不詢問（2026-10-18）：app 重開過就讀 `draft` 列還原；app 還活著時勾選與圖資本來就在記憶體裡，
  直接回到離開前的那一步。**只在按【取圖】時才續做** —— app 啟動時不先抓網路。
- app 重開過的續做**一按【取圖】就切到草稿停的那一步**，資料還沒好之前那一步畫骨架屏（播放器框、狀態列、4 欄縮圖牆、
  底部列的按鈕停用；第三步的底部是欄位按鈕列）。返回鍵回第一步（草稿留著）、【✕】照常放棄。
- **縮圖牆不等網路**：草稿裡有上次的 spec 與影片資訊，就直接用本機的 sheet 建縮圖牆（實測約 0.2 秒出圖；
  重抓 watch page 要 0.9～1 秒）。spec 裡的簽章可能過期，但只影響本機沒有的 sheet —— 那幾張下載碰到 403
  會先重抓一次 watch page 刷新 spec 再試。**sheet 留在 `drafts/{videoId}/sheets/L{level}/`，還在就直接用，被清掉才重新下載**。
  舊版存的草稿沒有 spec 與影片資訊，照舊先抓 watch page（期間是骨架屏）。
- 抓不到 watch page（沒網路、影片抓不到）就**停在那一步**，骨架屏的縮圖牆換成原因與【重試】，草稿留著。
- 指紋不存進草稿 —— sheet 在本機時重算是純 CPU，比維護一份會與 sheet 不同步的快取可靠。
- 完成或按【✕】後清除。手動圖在完成前都在草稿目錄，**捨棄草稿就是刪目錄，不會留下孤兒資料**。
- **每支進過第二步的影片都有一個 `drafts/{videoId}/`**（sheet 一進第二步就下載），但草稿只記一支，所以另外兩道清理（2026-10-18）：
  - 在第一步**換開另一支影片**時，刪掉上一支的目錄（重開同一支不刪）。`draft` 列不必動，新影片進第二步就會蓋掉它。
  - **app 啟動時**掃一次 `drafts/`，刪掉目前草稿與正在開的影片以外的目錄；這次啟動之後才動過的目錄不碰（可能正在用）。
    換影片、app 當掉、儀器測試留下的都會在這裡收掉。

> 曾評估「按下一步時就先入庫、標記為未完成」。否決：那等於把已移除的待處理佇列請回來（首頁或某處必須顯示這些未完成的圖）。

### 第四步：AI 補充（v2）

v1 不實作。第三步的【完成】在 v2 會變成【下一步】，資料表欄位已預留。規劃見第十七節。

---

## 六、首頁、Lightbox、相簿、原片播放（查詢已下架）

版面以 app 的共用元件（第三節「UI 元件層」）與驗收操作手冊為準；`mockups/uiux-v2/` 原型是最初的視覺來源，現為歷史參考。
本節只記錄規則與資料來源；與原型刻意不同的地方集中在本節最後的「UI 與原型的差異」。

### 首頁（照片）

畫面上叫「照片」（2026-10-10 由「首頁」改名）：底部導覽第一格是「照片」（圖示改成圖片）、頂欄標題「照片」、空狀態與月份選單的文字也用「照片」；程式碼與規格內文仍叫首頁（`home`）。

- **多選**（2026-10-10）：長按一張進入多選，該張被選；多選中點一下＝切換選取（不開 Lightbox），取消最後一張就離開多選。
  已選＝左上打勾（不畫框，2026-10-27 scott；同相簿多選與取圖第二步、第三步；勾勾是色系的 `selectedMark` 底＋白勾，2026-11-08；預設色系 2026-12-21 起是亮藍 `#0A84FF`，試過跟主色同色的深海藍、暗照片上看不見，更早是 Google 藍），沒選＝左上空心圈；頂欄換成左邊【✕】（「取消選取」）＋「已選 N 張」，篩選與日曆鈕收起來；系統返回鍵也離開多選。
  **底部導覽藏起來**，換成一列動作列（鋪到螢幕底，高度與樣式同底部導覽），兩顆按鈕都是圖示在上、文字在下：**【刪除】**（垃圾桶；確認框「刪除 N 張照片？」，確認後一張一張刪，同 Lightbox 單張刪除）、
  **【加入相簿】**（資料夾加號；開同一張加入相簿抽屜，標題「把 N 張加入相簿」，勾一下＝這幾張全部加入、取消勾選＝全部移出，
  一開始勾起來的是這幾張**全部都在**的相簿；【新增相簿】建在根層並把這幾張放進去；有寫過的話關掉抽屜就離開多選）。
- 依 `event_date` 年月分組的縮圖牆，由新到舊；**所有月份同欄數**，不隨當月張數改變。手機每列 **2／3／4 張**
  （帳號 › 縮圖設定，預設 4，存 DataStore）；平板寬度（≥ 600dp）再加 2 欄、≥ 900dp 加 3 欄。資料夾內容用同一個設定、同樣的縮圖樣式。
- **卡片上只有縮圖**，不顯示描述。
- **月份標題吸頂**：往下捲時當月標題貼在頂欄下方，捲到下個月由下個月的標題推走接手；標題列鋪實色底，
  真的吸在頂端時下緣淡入一道陰影（20% 黑漸層、10dp），在原位時不加。
- 每月的地點與標籤（讀統計表）：**地點**放在月份標題右邊、跟著標題吸頂；**其他標籤**在標題下方另一列、
  不吸頂，該月沒有地點以外的標籤就不出現這一列。⏳ 兩者目前都是單行橫向捲動；手冊原本要求換行排列，尚未確認。
- **預設沒有時間篩選**。右上角日曆鈕開出**月份選擇器**（只列出實際有收藏的月份，**不帶張數**；篩選中只列「選取項目在那個月有圖」的月份，一個月份都沒有時顯示「沒有符合篩選的月份」），選定後
  **日曆鈕變成主色圖示，右上角掛一個紅色小圓點**（不另外佔一列狀態列；清除在選擇器的【清除】），清單只留該月（含）以前並回到頂端，該月即第一個分組。
  篩選**下推到 SQL**（`event_date < 下月一日`）而非撈回來再過濾 —— keyset 分頁下用記憶體過濾會讓被濾掉的
  資料佔掉 limit 的名額，游標因此跳過真正該出現的列；**篩選不持久化**，重開 app 回到完整時間軸（手冊 §二第三條）。
- 縮圖是**正方形**（從儲存圖中間裁切）、格線 **1dp**、**直角**、**左右貼齊螢幕邊緣**（月份標題與標籤列仍留左右 12dp）；可聚焦（鍵盤與輔助技術可操作）。
  同一個月內依拍攝時間新到舊（`event_date DESC, id DESC`）。
- 月份標籤是迷你小膠囊，帶種類圖示與種類色，觸控區撐到 44dp；**點下去直接在首頁套用「只篩這一個」**（時間範圍不變，不換頁；階段 17 前是帶著條件跳到查詢頁）。
- **篩選鈕**（階段 17）：頂欄右上角，日曆鈕的左邊（〔篩選〕〔日曆〕），圖示為由長到短的三條橫線（Lucide `list-filter`）；有篩選時變成主色圖示，右上角掛紅色數字徽章寫套用了幾個條件（超過 9 寫 9+）。
  徽章外圈用頂欄底色描一圈、跟圖示線條分開；不動、不閃。
  TalkBack 名稱「依地點與標籤篩選」，有篩選時另外唸出「已套用 N 個篩選條件」。取代原本的查詢分頁（見本節「查詢」）。
- **篩選抽屜**（底部抽屜，**兩層**，2026-12-18 scott：原本一打開幾十顆小膠囊，長輩用不了）：
  - **第一層**：標題列（`VsSheetHeader`，固定 48dp＋一個實體像素的分隔線，跟月份選擇器同高）是「篩選」與右上角文字樣式的【清除】（有勾選時主色＋底線、可以按；沒勾選時灰字、不能按）；下面只有「地點」「標籤」兩列（高至少 56dp，右邊箭頭）：沒選寫「全部」，有選的用迷你小膠囊列出前 2 個、多的寫「＋N」，最多兩行。TalkBack 名稱「篩選地點」「篩選標籤」。
  - **選單**（點某一列進去）：標題列左邊返回鈕＋「地點」或「標籤」；搜尋框（`VsPickerSearchBox`，已選的放在框裡、點 ✕ 取消勾選）；下面一列一個選項（`VsOptionRow`，多選、核取方塊語意），**不顯示張數**；底部主色【完成】。沒有新增列（只能選已有的）。
  - **從選單返回就生效**：【完成】、標題列的返回鈕、系統返回鍵都是套用後回到第一層；在選單裡直接把抽屜滑掉也照樣生效；第一層的【清除】按了馬上生效（回到全部的照片）。**沒有【套用】**。勾了又取消（跟已套用的一樣）不算換條件，不重新讀取。
  - 搜尋框打字即時過濾，比對名稱與別名（打「礁溪」也找得到「宜蘭礁溪」）；搜尋字符合的片段加粗；沒有符合的寫「找不到「某某」」。回到第一層時搜尋字清空。鍵盤開著時【完成】貼在鍵盤上方。
  - 清單只列**目前時間範圍內有圖**的項目（讀統計表，第四節「統計表」）。已勾選但不在時間範圍內的項目照樣列在最前面，不會被偷偷取消。
  - **排序：用過的在前、依最近使用時間新到舊；沒用過的接在後面、依全部時間的張數多到少；張數一樣依名稱。** 地點區與標籤區各自排。
    理由：只照張數排，張數最多的幾個永遠佔住最前面，最近常用的反而要往後找。最近使用時間存在 `cache.db` 的 `facet_recent`（第四節）。
    - **算「使用」的動作**（把這次用到的地點與標籤記成現在）：篩選生效（從選單返回、關掉抽屜時有換條件）、點首頁月份旁的小膠囊（直接套用「只篩這一個」）、
      取圖精靈按【完成】且寫入成功。**不算的**：抽屜裡只勾選還沒返回、【清除】（空篩選）、條件沒變、在 Lightbox 改單張的圖資。
    - 取圖精靈記的是**這一輪在地點／標籤選擇器按【確定】時填的地點與標籤**（沒動過就按確定的、圖上原本就有的不算），等【完成】寫進圖庫才記——
      選擇器的【確定】只改畫面上的資料，剛打的新名稱在【完成】前圖庫裡還沒有，查不到編號（scott 2026-10-10 決定）。中途放棄不記；
      從草稿接續時，離開前那幾輪不記（草稿不存這份清單）。
    - 寫入失敗不影響篩選或取圖本身，最多這次的順序沒更新。
    - 順序在抽屜每次打開、讀候選時決定；抽屜開著的時候不會因為勾選而跳動。
    - 排序不加新的 SQL：候選查詢只多帶出編號，另外讀 `facet_recent` 在程式裡重排。實測（手機、100 萬張、2,500 個候選、一半用過，暖機後中位數，三輪）：抽屜候選 0.12～0.13 秒（不排序），加最近使用排序後 0.19～0.21 秒（多 0.06～0.08 秒，超過原預估的 0.005 秒）；記錄一次使用 0.012～0.023 秒（預估 0.001 秒）。量測是可除錯版，正式版估計多約 10～20ms（未實測；拆解：讀 `facet_recent` 約 21ms、重排 7～10ms）。**已接受**：真實圖庫的地點與標籤通常只有幾十個，多出的時間不到 1 毫秒；scott 2026-10-10 決定接受、不再優化（若日後要省，最便宜的做法是讀候選與讀 `facet_recent` 平行進行）。
  - 候選**全部列出**（清單用 `LazyColumn`，只畫看得到的列，上千個也不必分頁或分幀）。
  - 重新打開抽屜時不會先閃過上一次的候選清單。候選還在讀時選單裡顯示三列骨架（不說「這段時間沒有地點」；已勾選的照樣列出，骨架接在後面）；
    讀取失敗時選單裡清單上方顯示「讀取失敗」＋【重試】（只重讀候選，勾選與搜尋字不動），不變成首頁的錯誤列。
  - 多選是**任一個符合**（地點與標籤之間、彼此之間都是 OR）。
  - **候選清單的讀取超過目標（已接受）**：100 萬張（量測庫有 2,500 個地點與標籤）時，全部時間 0.160 秒、2019-12 以前 0.126 秒，目標 0.1 秒。抽屜先打開、候選晚一點出現，不卡畫面；真實圖庫的地點與標籤通常只有幾十個，scott 2026-10-10 決定接受、不再優化。
- **篩選中的首頁**：縮圖牆只顯示符合的圖，月份分組與吸頂標題照舊；**月份旁的地點與標籤小膠囊隱藏**；不顯示「N 張」。點圖開 Lightbox，上下滑的範圍是篩選後的清單。
  換了篩選會捲回頂端；篩選與時間篩選可以並用（先篩條件、再限時間範圍）。0 張時顯示空狀態「沒有符合篩選的收藏」＋【清除篩選】（直接清掉已套用的篩選）。
  篩選走既有的 `searchByFacets`（第八節）。
- **篩選中改了圖、刪了圖、取了圖，與在帳號頁改地點或標籤**：在 Lightbox 改一張圖的圖資**就地更新那一張**，
  改完不再符合篩選（地點與標籤都對不上）就從清單拿掉，**不重讀**——重讀會先清空清單，開著的 Lightbox 會自己關掉或跳到別張、捲動位置也丟了；
  刪除整支收藏（【重新取圖】），首頁整個重新讀取；刪除單張只從清單拿掉那一張；**完成取圖時篩選清空**，回到全部的圖並捲到新圖的月份（新圖多半不符合篩選）；
  在帳號頁的地點管理或標籤管理按【儲存】（只改別名也算）、合併、刪除之後，**已套用的篩選清空**（舊名稱可能已經不存在，留著會查不到東西又看不出原因）。細節見 [`docs/問答/篩選中改了圖首頁怎麼更新.md`](../../問答/篩選中改了圖首頁怎麼更新.md)。
- 清單以 keyset 分頁（一次 50 筆，游標為上一頁最後一筆的 `(event_date, id)`）。
- 縮圖一律經 `thumbs.thumbFor(shot)`：還在等回填時畫灰色骨架、中央一個淡灰小沙漏（不加會動的亮光：每格一個動畫，捲動會卡），回填處理完那支影片就自動換成縮圖、不必重開；無法取回時顯示中性的預留圖（標影片秒數）。不拿影片封面頂著：整面牆都是同一張封面，跟那一秒的畫面無關（2026-12-15 scott）。
  **還在載入時畫灰色骨架塊**（不畫圖示與秒數，不加亮光掃過）；記憶體快取裡已經有的圖第一幀就畫出來，不經過骨架。
  取圖精靈第二、三步的縮圖牆也一樣：載入中畫骨架塊，拿不到圖只留格子底色。
- **整個 app 鎖定直立**（手機與平板，唯一例外是橫的影片全螢幕，第六節「播放器」）；**平板寬度（≥ 600px）加欄**；不做桌機版面。

### Lightbox（全屏檢視器）

首頁、資料夾內的縮圖（階段 17 起查詢頁已下架），點一下開啟全屏檢視器（不是直接播原片）：

- **背景不透明**，底層的月份標題與縮圖不會透出來。
- **頂列**（2026-10-12）：左上角返回箭頭、旁邊是這張的**日期**（「2026年8月3日」，不顯示影片秒數）、日期右邊是地點小膠囊（沒有地點就不畫），最右是 ⋯。
  不顯示第幾張（看圖時這個資訊不重要，2026-10-07 決定；首頁與資料夾也因此不再查總張數）。
- **標籤列**（2026-10-12）：頂列下方緊貼一列標籤小膠囊（帶種類圖示、純顯示不可點），**只有一列**、放不下就左右滑，不換行；
  沒有標籤也保留這一列的高度，換張時大圖不會上下跳。就地編輯存檔後重讀。
  Lightbox 的小膠囊（含頂列的地點）是**專用樣式**：白色 12% 半透明底、無框、白字，跟底部圖示鈕同材質；種類圖示保留種類色但調亮。
  共用的小膠囊是給淺色畫面的（文字色半透明），放在近黑底上看不見。大圖區上緣與標籤列之間留 16dp，直的照片撐滿高時才不會緊貼著標籤列。
- **描述**（2026-10-12）：統一放在底部動作列的上方，**固定佔兩行**（沒有描述也留著），超過兩行截斷；橫的直的照片描述都在同一個位置。
- **上下滑動**＝上一張／下一張（往上滑＝下一張；2026-10-15 由左右滑改成上下滑），範圍是**進來時的清單**（首頁＝目前顯示中的時間軸，篩選中是篩選後的清單；資料夾＝該資料夾本層）。
- **縮放**（2026-12-18）：雙指捏合放大縮小；點兩下放大到 2.5 倍（以點的位置為中心），再點兩下還原；放大後單指拖動畫面，拖到圖的上下緣、放手再滑一次才換張
  倍數以「等比撐滿大圖區」為 1 倍，最小 1 倍；上限有 720p 時 3 倍、只有小圖時 1.5 倍（小圖放大只會更糊；點兩下也只到 1.5 倍），720p 在放大途中換上來不還原
  換張時原本那張還原；【截圖】成功時先縮回原大小再播飛行動畫；橫的照片放大 2.5 倍時上下只比大圖區多一點，上下滑一次就碰到邊緣、再滑就換張
- **沒有滑動提示**（2026-10-23 scott 決定拿掉原本第一次開啟出現的「上下滑動看上一張／下一張」）。
- 大圖照**圖本身的寬高比**完整顯示、不裁切（`contain`）：橫的撐滿寬、直的（YouTube Shorts 的 storyboard 每格是直的）撐滿高；拿不到圖時預留框是 16:9。
  有 720p 大圖時疊在小圖上面、一樣 `contain`，見下面「大圖」；還沒有 720p 時是長邊 320 的小圖放大，全屏偏軟（附錄 A-6）
- 底色固定是近黑（不隨色系變），所以頂列與動作列的圖示固定用白色（`OnDarkColors`），不隨主題色變。
- 大圖一律是圖，影片只在背後截圖、不露出來（階段 26 取代 2026-11-15 起的影片定格）：見下面「大圖」
- **動作分層**：

| 層級 | 動作 | 行為 |
|---|---|---|
| 圖示鈕 | 【標籤】 | 標籤抽屜（見下面「改圖資的抽屜」） |
| 圖示鈕 | 【描述】 | 描述抽屜 |
| 長按 | 頂列的日期 | 時間抽屜 |
| 長按 | 頂列的地點那一格 | 地點抽屜（沒有地點時長按那塊空白也行） |
| 圖示鈕 | 【🗂 加入相簿】 | bottom sheet 列出相簿樹（可勾多個），勾選即加入／移出，關閉即生效，可直接【＋新增相簿】 |
| 圖示鈕 | 【截圖】（框加剪刀，仿小米的截圖圖示，2026-11-16 取代【分享】） | 按下就震一下，交給截圖工作（第七節「720p 大圖」）：載這支影片、跳到 `at_sec`、切到**最高畫質**（最多等 3 秒，等不到就用當下畫質），以該畫質的原尺寸 JPEG 存進手機相簿 `Pictures/videoshot/`，檔名 `{videoId}_{秒}s.jpg`。還停在這一張時成功不跳文字：那一格閃白光、縮成圓角小卡沿弧線飛進【截圖】鈕，鈕彈一下、圖示換成 ✓ 一秒；存好之前滑到別張或關掉 Lightbox 也照樣存完，跳「已存到相簿」；截不到（影片不能播、被擋、載入逾時）跳「影片畫面還沒出來，稍等再截」。同一張還在等時再按不重排，別張可以接著排。Lightbox 的提示條一律疊在動作列上方，不蓋住按鈕（2026-11-16）；⏳ 按下去到存好要多等 1～2 秒，這段時間畫面先不加任何東西，給 scott 看過再定 |
| 主要（動作列最右邊，2026-11-15） | **【▶ 原片播放】** | 進原片播放（見下面「原片播放」），從 `at_sec` 開始播（完整影片、有控制層） |
| `⋯` 選單 | 【以 YouTube 開啟】（YouTube 標誌，2026-11-16）、【刪除】 | 【以 YouTube 開啟】交給系統開 `https://youtu.be/{videoId}?t={at_sec 秒}`：有裝 YouTube app 就在 app 裡從這張的時間點播，沒有就開瀏覽器。【刪除】跳確認框「刪除這張照片？」，確認後刪除，檢視器自動滑到下一張；刪到最後一張則關閉 |

刪除不跟瀏覽動作並排。

#### 大圖

大圖一律是圖（小圖或 720p），影片只在背後截圖、不再露出來（720p 從哪來見第七節「720p 大圖」）
已經有 720p 的照片點開時不載影片：每次點開少開一支影片，對限流最有幫助

點開或滑到一張時依序找：

1. 記憶體有：第一幀就畫，不淡入
   - 解開的 720p 一張約 3.7 MB（1280×720×4，算出來的），是小圖的 16 倍；記憶體最多留最近讀的 5 張（`HdLoader`）
   - 跟照片牆的記憶體快取分開：照片牆那份放 60～240 張小圖，混在一起幾十張 720p 就會把記憶體用光
2. 硬碟有：讀出來淡入 0.2 秒，更新最後看過時間與檔案的修改時間；不載影片
   - 停住的那一頁讀硬碟並更新最後看過時間；前後各一張也先從硬碟讀進記憶體、不算看過，上下滑的途中第一幀就是 720p（scott 2026-12-17）
   - 再過去的頁只看記憶體：最後看過時間只記真的停下來看的
   - 實測（2026-12-17，效能量測版＋完整編譯）：點縮圖到 720p 畫上去 0.08～0.10 秒
   - 檔案不在（系統清掉了）或解不開：刪掉壞檔、狀態改回「沒有」，照第 3 步
3. 狀態是「沒有」或「影片不能播」：先顯示小圖，交給截圖工作截，好了就淡入換上去並存起來
   - 狀態是「不截」：一直顯示小圖，不截
   - 拖動時不放下手上的截圖：停下時還是同一支影片，截完這張接著截下一張，不重載（scott 2026-12-17）；停到別支影片時還在載入的直接放下
   - 離開 Lightbox 時告訴截圖工作「不看了」
   - 截好時照片牆記憶體裡那張小圖也清掉，回照片牆時讀換過的小圖
4. 線上也截不到：一直顯示小圖
   - 影片被刪、沒網路：不跳任何提示
   - 正在看的那張被 YouTube 擋住（watch page 是 `rate_limited`）：提示條「YouTube 暫時限制連線，清楚的大圖稍後再補」＋【說明】＋✕（說明的內容見第七節「被擋住時的說明」；scott 2026-12-18 看實機畫面定稿）
     - 疊在動作列上方（Lightbox 現有慣例）；約 10 秒自己消失（Material 的 `Long`），或按 ✕ 關掉
     - 這次打開 app 只跳一次，上下滑換張、關掉 Lightbox 再開都不重複跳；被擋的是已經滑走的那張不跳，也不算跳過
     - 關掉 Lightbox 時提示條跟著收掉，不留在照片頁
     - 沒在冷卻就開始冷卻（照第七節的退避表）；冷卻中再被擋不加次數，不然連點幾張就停到隔天

**改圖資的抽屜**（2026-11-14 scott 決定，取代原本 `⋯` 裡的【詳細資料】整張表單）：一個欄位一個抽屜，
跟取圖第三步的欄位選擇器同一套（`Step3Pickers.kt`，見第五節第三步），差別是標題只寫欄位名（不寫「套用到已勾選的 N 張」）、按【確定】直接存這一張。
- **時間**：抽屜裡是月曆，下方只有【確定】（日期一定有值，沒有【清除】）；選回原本那天＝沒動過，只關抽屜。取圖第三步的時間仍是對話框。
- **地點**、**標籤**、**描述**：同取圖第三步（地點與標籤的候選小膠囊打字即時過濾；標籤【確定】是整組取代；底部【清除】【確定】，沒動過按【確定】只關抽屜）。
- 存檔後跳「已儲存」，Lightbox 的日期、地點、標籤列、描述就地更新。
- 長按沒有畫面上的提示（2026-11-14 scott 指定的操作方式）；TalkBack 唸得出「修改時間」「修改地點」這兩個長按動作。

### 查詢（已下架，階段 17）

**底部導覽的「查詢」分頁已拿掉。** 標籤與地點的找圖搬到首頁的篩選抽屜（見本節「首頁」）；**描述查詢（文字查詢）與 Gemini 解析暫停**，畫面沒有入口。
程式保留（`ui/search/`、`query/`、repo 的 `searchByQuery`／`queryVocabulary`、`AccountSection.GEMINI` 與 `GeminiKeyScreen`，單元測試也保留），
日後重新開放時再設計入口；重新開放前要先處理第十六節那一列（描述查詢關鍵字命中太多會失敗）。
舊版存下來的導覽狀態如果停在查詢分頁，開 app 回到首頁。

階段 17 前查詢頁的版面（候選輪播、底線分頁、條件與結果同頁）不再是規格；首頁篩選沿用同一份資料來源（統計表）與同一個查詢（`searchByFacets`）。
原型的「查詢紀錄」與「沿用上次查詢」本來就沒有做（新功能，不在 UI 對齊範圍）。

### 相簿 `/folders`

畫面上一律叫「相簿」（2026-10-10 由「分類」「資料夾」改名）；程式碼與資料表仍叫 `folder`。

**與標籤的分工**：tag 描述「這張圖是什麼」（檢索用的 metadata），folder 是「我要把它收在哪」（人工策展）。兩者不互相取代。

| 規則 | 內容 |
|---|---|
| 結構 | 樹狀，**深度上限 5 層**；同層不可重名；名稱上限 50 字。**畫面上只能建根層相簿**（2026-10-10 拿掉相簿頁的【新增子資料夾】）；既有的子相簿（例如舊資料、還原的備份）照常顯示、可重新命名與刪除 |
| 一張圖可進幾個資料夾 | 不限（多對多） |
| 清單頁卡片 | 名稱 ＋ **含子孫層**的計數（遞迴 CTE，顯示成圖片區右下角的「N 張」膠囊）＋ **內容預覽拼貼（最多 4 張）**；空相簿顯示「還沒有圖片」；名稱列只有名稱，卡片上沒有 `⋯`。**長按一本進入多選**（同照片頁）：頂欄換成【✕】＋「已選 N 本」（搜尋框與按鈕收起來，搜尋字保留），已選的卡片左上打勾（不畫框，2026-10-27 scott）、其他卡片左上有空心圈；多選中點一下是切換選取、不開相簿；底部導覽換成【重新命名】（只有選一本時能按）【封存】【刪除】；取消最後一本、按【✕】或系統返回鍵都離開多選；多選中下拉不進封存相簿。刪除一本沿用「刪除相簿「名稱」」確認框，多本是「刪除 N 本相簿？」＋「裡面的子相簿會一起刪除，圖片不會被刪除。」 |
| 清單頁操作 | 名稱搜尋（點頂欄〔搜尋〕，整條頂欄換成搜尋框（`VsSearchTopBar`）＋【取消】；【取消】或系統返回鍵清掉搜尋字並收回）＋ 四種排序（名稱升／降、張數多→少、最近加入）；排序偏好存 DataStore（裝置本地，不進備份） |
| 空狀態 | 沒有任何相簿時，空狀態帶一顆【新增相簿】 |
| 相簿頁 | 頂欄 `⋯` 只有【重新命名】【刪除相簿】；頂欄下方不顯示麵包屑（2026-10-12 拿掉）；上半子相簿（有的話，直向清單列，右側 `⋯` 重新命名／刪除相簿）、下半本層的圖（縮圖樣式與欄數同首頁，`added_at` 新到舊，keyset 分頁）；點圖開 Lightbox |
| 加入圖片 | **只從 Lightbox 的【加入相簿】**；相簿頁不提供挑圖介面 |
| 「最近加入」排序 | 含子孫層 `MAX(shot_folder.added_at)`；一張圖都沒有的資料夾退回 `folder.created_at` |
| 預覽拼貼取哪幾張 | 含子孫層、**最近加入的 4 張**（同一張圖在父與子只算一次）；靜態 2×2 拼貼，不輪播 |
| 【加入相簿】的寫入時機 | **勾一下寫一次**（立刻 insert／delete `shot_folder`），關閉 sheet 不需要另外送出 |
| 刪除相簿 | 連同子相簿與所有關聯一併刪，**圖本身不動**，確認框明示範圍 |
| 封存相簿 | 相簿太多時把不常看的收起來。在相簿畫面長按多選，底部按【封存】（可一次封存多本）；只有根層相簿能封存，子相簿跟著上層一起隱藏、自己的 `⋯` 不加封存。封存寫 `folder.archived_at`，跟著備份走。封存或取消封存後卡片立刻從原畫面消失，底部短暫提示「已封存「名稱」」／「已取消封存「名稱」」（多本時是「已封存 N 本相簿」／「已取消封存 N 本相簿」）。相簿頁（點進去之後）頂欄的 `⋯` 不變。同層不重名的規則包含封存的相簿；建立或改名撞到封存中的同名相簿時，提示「封存相簿裡已經有「名稱」了」 |
| 相簿畫面不列封存的 | 卡片、「N 個相簿」、頂欄搜尋都只算沒封存的；四種排序照舊 |
| 進入封存相簿 | 在相簿畫面**下拉**（Material3 `PullToRefreshBox`，換掉轉圈指示）：頂端出現封存圖示＋「下拉進入封存相簿」，拉過門檻換成「放開進入封存相簿」且圖示變主色；同時頂端有透明黑的半橢圓光暈（越拉越大、最深 20%），頂欄以下的內容以頂端為基準被拉長（門檻時 9%、最多 12%，放手彈回）；**過門檻後放手才進入**，沒放手又往上滑回門檻內就不進入。放手後不顯示轉圈，直接換頁。沒有任何封存相簿時照樣可以進入 |
| 封存相簿畫面 | 頂欄返回鍵＋標題「封存相簿」，系統返回鍵同樣回相簿畫面；卡片樣式同相簿畫面，依 `archived_at` 新到舊，不提供搜尋與排序；長按多選同相簿畫面，底部是【重新命名】【取消封存】【刪除】；點卡片照常進相簿頁。空狀態「還沒有封存的相簿」＋說明「長按相簿，再按底部的【封存】」 |
| 【加入相簿】的挑選清單 | 不列封存的相簿（連同它的子相簿）；要加進去得先取消封存。照片頁不受影響，封存相簿裡的圖照常顯示 |
| 搬移（換父層）與手動排序 | v2 |

本機 SQLite 下，預覽拼貼與含子孫計數都是單次查詢的事，web 版擔心的 N+1 與彙總表問題不存在。

### 原片播放

2026-10-21 scott 決定，取代原本的詳情頁（播放器＋圖資卡＋這支影片的收藏網格）與批次編輯。

- Lightbox 按【原片播放】進原片播放，從這一張的 `at_sec` 開始播，**不設結束時間**。疊在 Lightbox 上面：
  按左上【←】或系統返回鍵回到 Lightbox 原本那一張，重新預載、停在那一格。沒有底部導覽，底色純黑。
- **直的影片**（規則同下面「全螢幕與畫面方向」的寬高比 1.3）**一進來就全螢幕、鎖直立**。
- **橫的影片維持直拿**（2026-11-14 scott 要求，像 TikTok）：影片寬滿、16:9、上下置中，手機的狀態列與導覽列照常顯示（圖示換白的）。
  影片正下方一顆膠囊鈕【全螢幕】（翻轉圖示 `VsIcons.ScreenRotate`：直立手機＋右下半透明的橫倒手機＋右上實心箭頭，像 TikTok；＋字），按下才**轉橫向全螢幕**；控制層右下的【離開全螢幕】或系統返回鍵回到直拿（返回鍵這時不離開原片播放）。
  轉向是同一個播放器原地放大，影片不重載、接著播。
- 方向先照**這一張縮圖的比例**猜（縮圖照影片本身的比例裁，直式影片的圖是直的），猜到才決定版面，免得先轉橫又轉回直；
  播放器讀到 `<video>` 的實際寬高後以它為準。離開時轉回直立。
- 上緣一列：【←】、影片標題（一行、太長截斷）、`⋯`。全螢幕時**跟控制層一起出現、一起收起**；橫的影片直拿時一直顯示在畫面頂端；
  播放器還沒載好或播不了時一直顯示。`⋯` 選單開著時控制層不自動收起。
- 播放器同下一小節（手勢、控制層、拖曳跳播與預覽）。控制層的全螢幕鈕**只在橫的影片全螢幕時出現**（當【離開全螢幕】用），其他時候沒有，F 鍵也不作用。
- **【截圖】**（2026-11-16 scott）：控制層右下【聲音】鈕左邊（直拿、全螢幕都有；取圖第二步的播放器沒有），圖示同 Lightbox【截圖】。
  按下時手機震一下、影片停在那一格，切到最高畫質截圖（同 Lightbox：最多等 3 秒），存進手機相簿 `Pictures/videoshot/{videoId}_{秒}s.jpg`，
  動畫同 Lightbox（閃白光、小卡飛進按鈕、鈕上 ✓ 一秒）；原本在播的截完接著播。截不到跳「截不到畫面，請再試一次」，寫入失敗跳「存到相簿失敗，請再試一次」。
  要切畫質時影片會黑約半秒，所以切之前先截一張當下畫質的蓋在影片上，換好才拿掉（Lightbox 同）；已經是最高畫質時不用切。
- `⋯` 有兩項，由上而下：
  - **【繼續取圖】**（2026-10-23 加）：**不刪任何東西、不跳確認框**，收掉原片播放與底下的 Lightbox，直接開取圖精靈第二步（行為同第一步點最近影片：頂部提示「這支已收藏 N 張」、已收藏的格子鎖定），挑的新畫面照常加進這支影片的收藏。
    精靈裡若有另一支影片的草稿，規則同下面【重新取圖】。
  - **【重新取圖】**：確認框「將刪除這支影片已收藏的 N 張，再從第二步重新挑畫面。」，
    按【重新取圖】後**馬上刪除整支收藏**（範圍同下面「刪除的一致規則」：`shot`、`shot_tag`、`shot_folder`、`thumbs/{videoId}/`、
    `thumb_state` 相關列、`video` 列），收掉原片播放與底下的 Lightbox，再開取圖精靈第二步、從零開始挑（行為同第一步點最近影片）。
    中途關掉精靈，舊的收藏也不會回來。精靈裡若有另一支影片的草稿，照第一步點最近影片的規則被這支取代，不另外詢問。
- 影片被刪或轉私人時中央顯示原因（沒網路的給【重試】），左上照樣有返回。
- 改單張的圖資在 Lightbox 裡改（長按日期／地點、【標籤】【描述】）；**沒有批次編輯**——不喜歡一支影片的圖資就【重新取圖】。

### 播放器（取圖第二步與原片播放共用）

（Lightbox 的 720p 由全 app 共用、藏起來的播放器截，見第七節「720p 大圖」的截圖工作。）

2026-10-14 scott 決定。兩個畫面用同一個播放器元件：YouTube 自己的介面（標題、頭像、分享、控制列、音量、畫質選單、暫停推薦）全部藏掉，
WebView 不收觸控，由蓋在上面的 app 控制層處理所有手勢。嵌入（embed）與不能嵌入（`m.youtube.com`）兩種頁面都適用。

#### 手勢（在影片畫面上）

| 手勢 | 行為 |
|---|---|
| **點一下** | 叫出控制層；控制層開著時再點一下就收起。要等確定不是點兩下才觸發（約 0.3 秒延遲） |
| **點兩下** | 播放／暫停（控制層開著或收著都一樣），中央閃一下播放或暫停圖示——就是控制層的中央按鈕，控制層開著時不會疊出第二個。還沒開播時點掉封面開始播（第二節第 5 點） |
| **按住左右滑** | 拖曳跳播，見下面。手指先往水平方向移動超過一小段才算拖曳，否則當成點擊 |

#### 控制層

半透明黑底蓋在影片上，**3 秒沒有操作就淡出；暫停中不自動收起**。

- **正中央**：大的播放／暫停按鈕（圓形半透明深底），圖示表示按下去會做什麼：暫停中是播放、播放中是暫停。點兩下的閃現也是這個按鈕，所以所有播放器（取圖第二步、原片播放）中央只會有一個圖示。
- **下緣進度條**：已播的部分與把手用色系的 `playerProgress`（畫在影片上，不跟主色走；目前各色系都是白色，2026-11-08）。平常（控制層收著）是 2dp 細線；控制層打開時變成 4dp 粗、帶圓形拖曳把手，左下角顯示「目前時間 / 總長」。進度條本身也可以拖。
  **全螢幕時（含原片播放）像 YouTube**：控制層收著時**沒有進度條**，跟控制層一起出現、一起收起；進度條離下緣 24dp、左右各 16dp，時間與右下按鈕跟著往上移、在進度條上方（2026-10-25 scott 決定）。
- **右下角**：【聲音】與全螢幕按鈕；全螢幕時換成「離開全螢幕」。原片播放只有橫的影片全螢幕時有這顆（當離開全螢幕用），見上面「原片播放」。【聲音】切換靜音、馬上生效，**設定值**（DataStore `player_muted`，預設有聲音），
  取圖第二步與原片播放共用、重開 app 都記得。
  YouTube 開播後自己把 `muted` 改回 false 時當場蓋回去（同 Lightbox 預載的做法，旗標 `__vsPlayerMute`）。
- 播放器還沒載好時手勢都不作用、控制層不出現。

#### 拖曳跳播

- 換算：`跳的秒數 ＝ 水平移動距離 ÷ 播放器寬 × 影片總長 × 敏感度`，從拖曳開始時的秒數起算，結果夾在 0 到總長之間。
  **敏感度是一個常數（預設 1.0）**，之後要調手感只改它。
- 拖曳時控制層自動打開，進度條跟著動，進度條上方浮出**預覽縮圖＋時間文字**。
- **手放開才真的跳播**（拖曳中不連續下指令給 YouTube，避免卡頓），跳完維持原本的播放或暫停狀態。還沒開播時跳播的秒數成為起播位置。
- 影片總長是 0 或讀不到時停用拖曳，進度條不顯示把手。

#### 預覽縮圖的來源

播放器向呼叫端要「第 N 秒的預覽圖」，兩個畫面各自提供：

- **取圖第二步**：用已經載好的縮圖牆格子，取最接近那個秒數的那一格（定位公式同第五節），不多下載。
- **原片播放**：用原片播放載播放器時本來就抓的 watch page 裡的 storyboard spec，**拖到哪才下載哪一張 sheet**，
  層級優先 L2（`pickLevel(spec, preferred = 2)`，沒有 L2 時退回最高可用層級；預覽圖不用大）。sheet 存在系統快取目錄（`cacheDir/preview/{videoId}/L{level}/`，見第四節「檔案佈局」），
  隨時可重建。sheet 還沒到先只顯示時間文字，到了再補圖；回 403 時跟第二步一樣重抓一次 watch page，仍失敗就只顯示時間文字，不跳錯誤訊息。
- 沒有 storyboard 的影片：預覽只顯示時間文字，拖曳照常可用。

#### 全螢幕與畫面方向

- **整個 app 鎖定直立**（手機與平板都是），手機轉過來畫面不跟著轉。唯一的例外是**橫的影片進入全螢幕**。
- **Android 16 以上的大螢幕鎖不住**：app 的 targetSdk ≥ 36，短邊 ≥ 600dp 的裝置（平板、展開的折疊機）在 Android 16 以上會**忽略 app 要求的方向**，一律跟著裝置轉（官方的退出屬性對 targetSdk ≥ 36 不鎖方向）。手機與 Android 15 以下的平板照常鎖住。
  這些裝置橫向時，**播放器高度最多占畫面高度的 40%**（影片置中、兩側黑邊），取圖第二步的縮圖牆才留得下來；全螢幕在這些裝置上不強制轉向，就照裝置當下的方向撐滿。完整的橫向左右分欄以後另外排（2026-10-14 scott 決定）。
- 按全螢幕按鈕（原片播放的直的影片是一進來），依影片寬高（讀 `<video>` 的 `videoWidth`／`videoHeight`）決定：
  - **寬高比 ≥ 1.3**（16:9、4:3 都算）→ 強制轉成橫向，兩個橫向都接受，不會轉回直向。
  - **其他**（直的、正方形）→ 維持直向，影片撐滿螢幕。
  - 讀不到寬高（還沒開播）→ 當成橫的。
- 全螢幕時隱藏頂欄、底部導覽、手機的狀態列與導覽列（沉浸模式，從邊緣滑一下暫時叫出來），第二步的縮圖牆也藏起來。
  **直的影片例外：留著手機下方的導覽列**（返回鍵直接可按），圖示換成白的，進度條往上讓開它（2026-11-08 scott 要求）。
  手勢、控制層、拖曳預覽照常可用。
- 離開：「離開全螢幕」按鈕或系統返回鍵（全螢幕時返回鍵只負責離開全螢幕；原片播放只有橫的影片全螢幕時是這樣，直的影片返回鍵直接回 Lightbox）。離開後轉回直立、恢復系統列。
  全螢幕時離開這個畫面（例如被系統關掉）也一樣轉回直立，不會讓別的畫面卡在橫向。切到背景再回來維持全螢幕與方向。
- **播放器必須撐過轉向**：進出全螢幕的轉向**不重建 Activity**（`MainActivity` 宣告自行處理方向與尺寸變更，由 Compose 依新尺寸重排），
  而且全螢幕是**同一個播放器原地放大、其他東西藏起來**，不是另開畫面——WebView 只要被重建或搬到組合裡的別的位置就會銷毀重載，影片從頭來。

#### 無障礙

影片畫面上的手勢對 TalkBack 不好用，所以控制層的按鈕（播放／暫停、全螢幕）都有名稱；進度條宣告成可調整的滑桿，TalkBack 上下滑每次前後跳 10 秒。也可以用實體鍵盤：Tab 到影片上（有焦點框），Enter／空白鍵播放暫停、←／→ 前後 10 秒、F 全螢幕；有焦點時控制層不會自己收起。

### 刪除的一致規則

單張刪除（Lightbox）做同樣的連動但只針對那一張；該影片最後一張被刪掉時，順帶刪 `video` 列。

**所有刪除都是硬刪除，不做回收桶。** 刪掉的照片要從 YouTube 重新取圖：storyboard 格在縮圖牆上再挑，截圖用精靈的【截圖】在同一秒重截（影片還在的話）；
確認框不另外點明含幾張截圖（2026-12-17 scott 決定拿掉，相簿選圖拿掉後截圖不再是找不回來的）。誤刪的最後防線是 Drive 上保留的 3 份備份（第十節）

刪照片時一起刪手動補圖的 `S{shotId}` 小圖與 `cache.db` 那一列；storyboard 格不刪（可能正被別張照片頂著用，代價是每張約 6 KB 留到整支刪光），整支影片刪光時連目錄一起刪。單張刪、多選刪、原片播放【重新取圖】、帳號頁【刪除這些收藏】都走同一個刪除入口（`ShotDeleter`），也刪那張的 720p 檔（整支刪光時連 `hd720/{videoId}/` 一起刪）；Lightbox 刪的話記憶體裡那張 720p 也清掉（照片編號可能被之後的新照片用到）

### UI 與原型的差異

原則：**外觀照原型的設計語言，功能與流程照驗收手冊與規格**；原型與手冊不一致時以手冊為準，原型 HTML 不回頭改。
下表是刻意不照原型做的地方（原型的假資料與登入流程不算差異）。新發現的差異補進這張表，不靜默決定。

| 範圍 | 原型 | app | 理由 |
|---|---|---|---|
| 登入頁、【登出】 | 有 | 沒有 | app 不需要登入（第九節） |
| 導覽列格數 | 5 格（首頁、查詢、取圖、分類、設定） | 5 格（照片、剪輯、取圖、相簿、帳號） | 階段 17：標籤與地點的找圖搬進首頁篩選，描述查詢暫停；階段 18：加入「剪輯」（原型沒有，圖示是 `VsIcons.Clapperboard`） |
| 導覽列最後一格 | 文字「設定」、永遠頭像 | 文字「帳號」；未連結人像、連結後 Google 頭像（還沒抓到用頭像字母） | 正式詞彙；沒連結時沒有頭像可顯示 |
| 首頁篩選抽屜、頂欄篩選鈕 | 沒有（地點與標籤的找圖在查詢頁） | 頂欄日曆鈕左邊多一顆篩選鈕；底部抽屜兩層（地點、標籤兩列 → 一列一個的選單），從選單返回就生效 | 階段 17、2026-12-18；見本節「首頁」 |
| 月份選單 | 每個月帶張數 | 只列有圖的月份，不帶張數 | 階段 17：不再為了月份選單算整個圖庫的張數 |
| 帳號頁選單 | 4 列 | 6 列（備份、縮圖、取圖、地點管理、標籤管理、隱私權政策；「查詢 · Gemini 金鑰」隱藏，程式保留；「AI 分析」2026-11-17 移除） | 第九節 |
| 相簿卡片圖片區 | 72px 高、輪播 | 16:9 的 2×2 靜態拼貼 | 手冊 §六明定拼貼；拼貼需要高度才認得出 |
| 相簿卡片的操作 | 無 | 長按多選，底部動作列【重新命名】【封存】／【取消封存】【刪除】 | 2026-10-11 拿掉卡片 `⋯`，跟照片頁多選一致，且可一次處理多本 |
| 相簿清單的狀態列 | 不吃 44dp | 視覺不變，觸控區撐到 44dp | 觸控下限 |
| 首頁／資料夾內容縮圖格線 | 2px | 1dp | 全 app 唯一的間距例外（密排是刻意的）；排序依拍攝時間，與原型手排的假資料順序不同 |
| 首頁／資料夾內容縮圖牆左右外距 | 12px | 0（貼齊螢幕邊緣） | 縮圖盡量大；月份標題、標籤列、子資料夾清單仍留左右留白 |
| 首頁／資料夾內容縮圖 | 每列 3 張、圓角 | 預設每列 4 張（帳號 › 縮圖可選 2／3／4）、直角 | 縮圖牆像一整面牆；張數依個人喜好 |
| 首頁月份標籤小膠囊 | 迷你、可點 | 迷你外觀，觸控區撐到 44dp | 觸控下限 |
| 標籤種類 | 人物／動物／主題／其他各有圖示與顏色，標籤管理可改種類 | 不分種類，一律 `#`、同一個顏色；沒有種類選擇 | 2026-10-23 scott 決定：分類沒用了，統一成社群常見的 `#` |
| 首頁月份標題與標籤列 | 標題、標籤列各一列，隨內容捲走 | 標題吸頂、地點併在標題右邊；其他標籤在下一列、不吸頂 | 瀏覽大量圖片時仍看得到所在年月 |
| Lightbox | 有圖資區與頂欄日期 | 頂列日期＋地點小膠囊、一列標籤、底部兩行描述；不顯示影片秒數（2026-10-12） | 看圖時就看得到圖資 |
| Lightbox 滑動提示 | 第一次開啟出現「左右滑動」提示膠囊 | 沒有 | 2026-10-23 scott 決定拿掉 |
| Lightbox【分享】 | iOS 式方框加向上箭頭 | 沒有；同位置是【截圖】（框加剪刀，仿小米的截圖圖示），存到手機相簿 | 2026-11-16 scott 決定：要的是把清楚的畫面存回手機，不是分享網址 |
| 原片播放／取圖第二步的播放器 | 自繪、有時間疊字與進度條 | YouTube 內嵌播放器，藏掉 YouTube 介面、蓋 app 自己的控制層（點一下叫出、點兩下播放暫停、拖曳跳播帶預覽、全螢幕） | 第五節：播放與截圖必須走內嵌播放器；控制層 2026-10-14 scott 決定 |
| 畫面方向 | 未規定 | 整個 app 鎖定直立，只有橫的影片全螢幕時轉橫向（Android 16 以上的大螢幕鎖不住，播放器改限高 40%） | 2026-10-14 scott 決定，參考大陸影音 app 的做法；平板橫向時取圖第二步的播放器會吃掉大半畫面 |
| 資料夾內容的子資料夾 | 清單列，無 `⋯` | 清單列＋右側 `⋯`（重新命名／刪除相簿） | 沿用既有行為，不改流程 |
| 分頁名稱 | 「分類」 | 「相簿」；資料夾也叫相簿 | 2026-10-10 改名 |
| 相簿清單的搜尋 | 頂欄下方另開一列搜尋框 | 整條頂欄換成搜尋框＋【取消】 | 2026-10-10，搜尋框樣式跟首頁篩選抽屜統一 |
| 資料夾內容 `⋯` 的【新增子資料夾】 | 有 | 沒有 | 2026-10-10 拿掉；只能建根層相簿 |
| 取圖頂欄 | 左上【✕】＋三段步驟條；第二／三步按【✕】問「保留草稿並離開／捨棄草稿」 | 左上返回鍵、右上【✕】（放棄並清草稿，不詢問）、沒有步驟條、沒有離開確認框（返回上一步時自動存草稿） | 2026-10-13 scott 決定，頂欄更簡潔、返回行為跟系統返回一致；2026-10-18 加右上【✕】 |
| 取圖紀錄日期 | `08/20 · 取圖 4 張` | `2026-08-20 · 取圖 4 張` | 不省略年份，跨年才分得出來 |
| 取圖第三步每列張數 | 3 | 4 | 第五節線框明定 |
| 取圖第三步填圖資的方式 | 快捷列（全選／反選／未填）＋詳細資訊抽屜＋【套用到 N 張】；「N 張 · M 已完成」；縮圖右上綠勾、右下時間 | 底部一列欄位按鈕（全選／時間／地點／標籤／描述＋【完成】），各欄位開自己的選擇器、按【確定】即寫入勾選的那幾張；縮圖左下四個欄位圖示，有值就亮；長按看單張圖資 | 2026-10-18 scott：抽屜＋套用太難操作（第五節第三步） |
| 手動格前綴 | 「手動」 | 「截圖」 | 正式詞彙是【截圖】 |
| 「已收藏」格子的提示 | toast | 對話框（「知道了」） | 沿用既有行為 |
| 工具列小按鈕的選取語意 | 無 | 只有切換型（`isToggle`）宣告「已選／未選」 | 動作型讀成「未選取」會誤導 TalkBack（`VsToolbarPill.isToggle`） |
| 錯誤／失敗提示的顏色 | 取圖第一步用 danger | `warn` 系列 | 不是破壞性動作，不用紅色 |
| 備份、Gemini 金鑰、還原、首次開啟 | 原型沒有這些畫面 | 用同一組設定頁元件排版 | 沒有視覺來源，比照其他子畫面 |

---

## 七、縮圖策略

> **命名注意**：`L0`~`L3` 是 **YouTube 定義的 storyboard 畫質層級**，是外部規格。

### 存單格，不存 sheet

| | 整張 L3 sheet | 單格 WebP q75 |
|---|---|---|
| 實測平均 | 54.0 KB / 9 格 | 5.9 KB / 格 |
| 換算門檻 | 一張 sheet 要收藏到 9.2 格才划算 —— 但一張只有 9 格 | — |

存 sheet 在儲存上永遠不會比較省；單格另外換到與手動圖統一的形態（一張圖＝一個 WebP 檔）。

### 流程（第三步進場時）

```
1. 已有第二步下載好的 sheet（drafts/{videoId}/sheets/）
2. 以 pickLevel() 取最高可用層級，frameAt() 算出每張勾選格的 sheetIndex 與位置
3. 若 thumbs/{videoId}/L{level}/{frameIndex}.webp 已存在 → 跳過
4. 裁出該格 → `Bitmap.compress(WEBP_LOSSY, 75)`（API 29 以下用已棄用但仍可用的 `WEBP`）
5. 寫檔；sheet 本身不留存（隨草稿刪除）
```

### ⚠️ 這是非官方端點

storyboard 與 watch page **沒有任何官方文件或相容性承諾**。設計上必須假設它們終將失效：

| 失敗 | 行為 |
|---|---|
| **解不出 spec**（`no_storyboard` 或 `parse_failed`） | 第一步仍可進第二步，縮圖牆空白，只開放【截圖】，提示「無法取得逐段縮圖，可以截圖補上」 |
| **spec 解得出來，但 sprite 回 403** | 重抓 watch page 一次；仍失敗則退回顯示封面圖 |

- **功能降級，絕不當機。**
- **已存進 `thumbs/` 的縮圖完全不受影響**，首頁與查詢照常運作。失效只影響新取圖與回填。
- **不做健康探測與告警。** web 版的金絲雀 probe 是為了讓管理員早於使用者知道解析器壞了；
  本機 app 沒有管理員，使用者在取圖時自然會看到上面那句功能性訊息，那就是唯一需要的表達。
  解析器修好的方式是發新版 app（`youtube` 模組是唯一需要改的地方）。

### 資產尺寸

| 資產 | 尺寸 | 位置 |
|---|---|---|
| storyboard 單格 | L3 320×180（降級時 L2 160×90），約 5.9 KB | `thumbs/{videoId}/L{level}/{frameIndex}.webp` |
| 手動補圖 | 照原比例、長邊 320（橫式 320×180、直式 180×320），約 6 KB | `thumbs/{videoId}/S{shotId}.webp` |
| 720p 大圖 | 橫 1280×720、直 720×1280，WebP q75 平均 64 KB（27～130 KB） | `cacheDir/hd720/{videoId}/{shotId}.webp` |

### 720p 大圖

階段 26 做好 Lightbox 這一段（點開才截、截圖工作的第 1 級），階段 27 做好背景補圖（前後幾張、預取、容量上限），階段 28 做好被擋提示與說明

照片牆用小圖（長邊 320），Lightbox 用 720p 大圖：點開不用再等約 2 秒才看到清楚畫面；想看高畫質影片就按【原片播放】

**實測依據**（2026-12-15，實機）：

- app 開著、播放器藏在畫面後面：16 張全部截到真 1280×720；同一支影片的下一張每張 0.4～0.6 秒；換一支影片 1～2 秒（要先開影片頁）
- 播放器沒掛在畫面上，或 app 切到背景：截不到；所以只能在 app 開著時補圖
- 收藏秒數正好落在縮圖格的時間點上時，截出來的就是當初挑的那一格（3 支影片逐秒比對確認）
- 720p 存成 WebP q75 平均 64 KB，約為小圖的 11 倍

**兩種圖**

| | 小圖（320） | 720p 大圖 |
|---|---|---|
| 用在哪裡 | 照片牆 | Lightbox（第六節「大圖」） |
| 存多少 | 全部保留，不刪（100 萬張約 6～10 GB） | 上限 2 GB，最新約 1,000 張不刪 |
| 放哪裡 | `files/thumbs/`：它是照片牆本身，被清掉整面變沙漏 | 系統快取資料夾：全部能重建 |
| 照片牆會不會為它上網 | 不會 | — |

- **截到 720p 時順便換掉小圖**：縮一張 320 的 WebP q75 取代原本的小圖，照片牆格子一樣大但更銳利；只有截過 720p 的照片會換，照片牆會慢慢變清楚
  - 截到的跟原本的小圖（使用者當初挑的那張）不像，就在附近找最像的一格，找完**一定存**（scott 2026-12-18：至少要看到 720p）
    - 相似度：兩張轉灰階，720p 用區塊平均縮成小圖的尺寸，算平均絕對差，12 以內算像（`HD_SIMILAR_MAX_DIFF`）
    - 先截 `at_sec` 那一格，像就存；不像就只往前找，依序試 −0.5、−1、−1.5、−2 秒（最多再截 4 格，scott 2026-12-18），途中有一格像就停，都不像就存差最小的那格；片頭之前的秒數跳過
    - 只往前（scott 2026-12-18）：原本前後各試 8 格，試滿約 7 秒太久；實測最像的都在 `at_sec` 之前，只往前最多約 3.5 秒
    - 存哪一格，照片牆的小圖就換成哪一格；不管多不像都存（scott 2026-12-18 選的：極少數會存到廣告或黑畫面，換到的是「一定看得到 720p」）
    - 為什麼會不像（2026-12-18 實機）：手持鏡頭、動作快的影片，逐段縮圖相鄰兩格（隔 2 秒）平均差 46～70，截圖時間跟逐段縮圖那一格差一點點就超過 12；最像的那格都在 `at_sec` 之前：逐段縮圖 5 秒一格的偏 −1 秒、10 秒一格的偏 −2 秒（4 張樣本）；2 秒一格的松鼠 ±2 秒內都不像（差 15.3，存了原秒數那格）
    - 開發測試版在 logcat（`VsHd`）記每張的差值、選的偏移、截了幾格、花多久；實測每格 0.6～0.8 秒（2026-12-18）；看出偏差固定的話，改成直接跳到那裡
    - 實測（2026-12-15，3 支橫式）同一格約 8、差 1 秒 15～70
    - 不能用 Android 的雙線性直接縮（2026-12-17 實機）：一次縮 7 倍只取附近四個點，直式影片同一格被算成 13.1；改成區塊平均後直式 9.9、橫式 5.2～6.2
  - 小圖是頂著用的就不比，直接存第一格：用的縮圖格不是照片自己的層級與格號（還原時換了一層，第十一節 2b）、手動補圖沒有 `S` 小圖、或還沒有小圖；頂著的圖本來就不是當初挑的那張，拿來比只會判成不像
  - 小圖平均從 5.9 KB 變 10.3 KB（實測 16 張），100 萬張約 10 GB；壓到 q50 也還有 7.9 KB，不為了省空間壓糊
  - 先寫暫存檔再改名，照片牆同時讀檔才不會讀到寫一半的圖；寫完清掉記憶體快取裡那張
  - 畫面上的格子不當場換，滑走再回來才換成新的（照片牆的格子拿到圖之後就不再更新，`ThumbImage.kt`）
- 手動補圖也截 720p（scott 2026-12-16），規則跟一般照片一樣
- 取圖精靈不另存 720p（scott 2026-12-17）：入庫後新照片在預取排第一，同一支影片每張約 0.5 秒就補完；剛存完馬上點開，可能要等 1～2 秒才變清楚

**每張照片的 720p 狀態**（`cache.db` 的 `thumb_state.hd_state`，第四節）

| 狀態 | 意思 | 背景預取 | 使用者點開 |
|---|---|---|---|
| 沒有 | 還沒截過，或檔案被系統清掉 | 會補 | 先顯示小圖，馬上截 |
| 有 | 720p 檔案在 | 跳過 | 直接顯示，不載影片 |
| 不截 | 影片不能嵌入 | 跳過 | 一直顯示小圖，不截 |
| 影片不能播 | 被刪、私人、年齡限制 | 跳過 | 再試一次，能播了就照常截 |

- 沒有「不像」的狀態了（scott 2026-12-18）：不像就在附近找最像的存下來（上面「截到 720p 時順便換掉小圖」），拿掉原本的「不像一次」與「不像兩次就不截」
- 不能嵌入的影片不截（scott 2026-12-17）：只能用 `m.youtube.com` 播，最高 360p，比小圖清楚不了多少
- 「影片不能播」的影片截成功一張時，同一支影片其他張也改回「沒有」
- 照片還沒有 `thumb_state` 列時，截圖工作照回填的寫法補一列：自己的小圖在記 `ok`，不在記 `missing`
- 截到 720p 時小圖也換成這次截的：原本是 `lost`（無法取回）或 `capture`（等截圖）的改成 `ok`，不再算進「無法取回」，【刪除這些收藏】也不會刪到它

**容量與存放**

- 最新的約 1,000 張（照片牆順序，`event_date`）不刪；其他總量超過 2 GB 時，從最久沒看過的開始刪
  - 不另外保護「最近點開過的 N 張」：最近點開的本來就最後才刪，2 GB 約 3.2 萬張
  - 上限固定 2 GB，不開放設定：快取資料夾在手機空間緊時系統會先清，選單在最需要的時候反而沒作用（同附錄 A-8 的理由）；2 GB 照顧容量小的手機（64～128 GB）
  - 圖庫在 3 萬張以內時全部裝得下，不會刪到任何一張
- 系統清快取資料夾時先刪修改時間最舊的檔（Android `Context.getCacheDir()`、`StorageManager.getCacheQuotaBytes()` 文件，2026-12-17 查），額度隨使用頻率與手機空間變動，很可能小於 2 GB；同一個資料夾裡還有 WebView 自己的快取，它的檔比較新，會先清到 720p
  - 點開大圖時把檔案修改時間改成現在：系統清的順序就跟「先刪最久沒看過的」一致
  - 預取掃描時把最新約 1,000 張的檔案修改時間也改成現在：沒被點開過的修改時間很舊，系統會先刪它們
- 系統清檔不會通知 app，`cache.db` 要自己跟檔案對齊：每次開 app 第一次預取前（`HdCacheKeeper`）確認檔案在不在，不在就改回「沒有」、扣掉大小；順便清掉寫到一半留下的暫存檔（720p 也先寫暫存檔再改名）
- 【帳號】的縮圖用量頁只顯示用量，小圖與 720p 分兩行

**截圖工作**

- 整個 app 只有一個藏起來的播放器，掛在 app 最底層、所有畫面下面（播放器要掛在畫面上才截得到）
  - 截圖讀的是影片元素的畫面（`WebViewCapture.kt` 的 `toDataURL`），被別的畫面蓋住也截得到
  - 擋掉觸控、焦點與無障礙朗讀，換頁時也不能露出來
  - 排隊清單空了 20 秒就釋放播放器，有工作再建（`HD_PLAYER_IDLE_MS`）：實測重建後第一張約 2 秒，跟換一支影片差不多，20 秒內接著點開不用重建
  - 小米手機藏起來的播放器靜音播放時，狀態列的動態島會出現媒體圖示（2026-12-17 實機）：WebView 替靜音影片也開了系統音訊輸出，每截一張約 10 秒（2026-12-18 查到）；媒體音量 0 時沒看到；背景補圖期間也一樣，留在已知缺口
- 一個排隊清單，照這個順序截：
  1. Lightbox 正在看的那張，以及【截圖】：【截圖】排前面、照順序、滑走也不丟；正在看的那張只記最新一張
  2. 前後幾張：前後各 2 張（`HD_NEIGHBORS`），近的先；只補那幾張，不補整支影片
  3. 背景預取，以及照片牆上沒有逐段縮圖的手動補圖（第十一節）
  - 第 1 級沒事時截圖工作才跟背景要第 2、3 級的下一批；第 1 級一進來（點開別張、【截圖】、暫停）就放下背景那批，不記狀態，重新挑時會再拿到
  - 換看別張（以停下為準，拖動途中不算）時：新的跟手上的是同一支影片、或手上那張已經截到，就做完再換；否則（別支影片還在載入）直接放下，不等它載完或逾時
- 點開時不把整支影片截完（scott 2026-12-17），只補正在看的和前後幾張；照片牆照日期排，同一支影片的照片多半相鄰（推論，沒驗證）
- 只有第 1 級算使用者自己點開；第 2、3 級算背景補圖：計入每天 100 支、換影片之間照樣停、遵守冷卻；快速上下滑過 10 支影片時，前後幾張才不會一口氣開幾十支影片
- 網路（scott 2026-12-17）：三級都是有網路就截，Wi-Fi 與行動網路都算；第 2、3 級另外要不是省電模式；每張推估 0.5～1 MB（沒量過），背景補圖一天最多 100 支，行動網路上也可能用掉幾百 MB
- 每支影片先抓一次 watch page，再開播放器：被擋、影片不能播、不能嵌入在開播放器之前就知道；成功的結果記在記憶體，同一支影片不重抓，失敗的不記
  - 開了播放器卻截不到（載入或跳秒數超過 15 秒、截不到圖，或用播放器整段超過 45 秒，例如離開 app 時播放器被拆掉）：這次什麼都不記，下次點開再試；【截圖】當成截不到；背景補圖時算「分不出原因」
- 原片播放、取圖精靈、剪輯有自己的播放器：開著時截圖工作先停（取消手上那張，【截圖】放回最前面），離開後接著做；判斷的是目前的頁面：原片播放、剪輯的時間軸與素材預覽、停在取圖分頁
- 畫質指定「短邊不超過 720 的最高畫質」，不靠 YouTube 照播放器大小自己挑；影片最高只有 480p 就截 480p；同一個播放器也做【截圖】（要最高畫質），做完切回來
- 截圖秒數直接用收藏秒數 `at_sec`（scott 2026-12-16），不用「格號 × 間隔」重算：一般照片兩種算法同一個數；還原時換了一層縮圖，重算反而差幾秒；手動補圖沒有格號；對不上的只有匯入的假資料

**事先預取最新的照片**

- 同時符合才做：app 開著、有網路（行動網路也算）、不是省電模式、小圖回填的自動部分（最新約 1,000 張）已補完；開 app 後等 10 秒再開始
- 只補最新約 1,000 張：24 小時內入庫的排第一（剛用取圖精靈存進來的），再來是照片牆畫面上等截圖的手動補圖，其他由新到舊；挑到一張就把同一支影片收藏的其他張接著截完，再挑下一支
- 截圖工作暫停過（原片播放、剪輯、取圖分頁、app 不在前景）恢復時重新挑；網路或省電模式變了、照片牆出現等截圖的照片、小圖回填補完一支影片時也重新挑
- 跳過狀態是「有」「不截」「影片不能播」的
- 「最後看過時間」存在手機本地、不進備份，還原後是空的，所以只預取最新的
- 捲動照片牆時不暫停（scott 2026-12-16）：補圖期間捲動有點卡可以接受；實作後用效能量測版量一次記下來

**背景補圖的節奏與停下**（以下數字都是程式常數，沒實測過限流門檻，用一陣子再調）

- 每天最多開 100 支影片：算影片數、不算張數，容易被當成機器人的是一直開新影片；只有使用者正在看的那張不算
- 只在 app 畫面在前景時補：回填把程序單獨叫起來（沒有畫面、沒有播放器）時截圖工作是暫停的；背景截到一半斷網或開省電，手上這張做完就停，斷網造成的失敗不算那支影片的
  - 計數存在 DataStore，以手機時區的 0 點換日；到了 100 支停到隔天 0 點，縮圖用量頁顯示灰色沙漏加「今天已補滿 100 支影片，明天繼續」（跟暫停那行同樣式，scott 2026-12-18 定案）
  - 100 支約需 app 開著 15 分鐘（每支約 1.5 秒＋平均等 7.5 秒）
- 同一支影片裡連續截，不停；換影片之間停 5 秒＋隨機 0～5 秒；載入超過 15 秒算「載入特別慢」
- 遇到異常就停，不等連續失敗：被擋的代價會落在使用者正在看的 Lightbox、原片播放、取圖精靈上

| 原因 | 怎麼判斷 | 怎麼做 |
|---|---|---|
| 被 YouTube 擋住 | watch page 是 `rate_limited`（429 或要求確認不是機器人，第二節第 4 點） | 小圖回填和 720p 的背景補圖都停，照下面的退避 |
| 只跟那支影片有關 | 被刪、私人、年齡限制、不能嵌入 | 不算異常；照上面的狀態記下來，接著補下一支 |
| 沒網路 | 手機沒有連線 | 不算異常，等網路回來接著補，不進冷卻 |
| 抓不到網頁 | 有網路，但 watch page 抓不到（`fetch_failed`） | 不進冷卻（scott 2026-12-18）；那支影片排到最後，下一支照樣補；排到最後的影片前後幾張不挑，預取重挑到它時照樣先停 5～10 秒、算今天一支（只剩它時一天最多重抓 100 次） |
| 分不出原因 | 其他失敗（watch page 看不懂、播放器沒回應）、載入超過 15 秒、手機空間不足寫不進去 | 兩邊都停，照下面的退避；那支影片排到最後，不然它每次都排第一、每次都失敗 |

- 退避：第 1 次 1 小時、第 2 次 4 小時、第 3 次起到隔天 0 點；成功補完一支影片，次數歸零
  - ⏳ 要求確認不是機器人要不要直接停到隔天 0 點：現在跟 429 照同一張表（watch page 分不出兩者，都是 `rate_limited`）
- 小圖回填與 720p 共用一個冷卻（scott 2026-12-17）：停到幾點與次數存在 DataStore，兩邊開始補之前都先看；代價是網路慢時小圖回填也跟著停
- 使用者自己點開的大圖、取圖精靈照樣試
- 停下的原因顯示在縮圖用量頁：灰字前面加灰色沙漏「YouTube 暫時限制連線，18:30 後繼續」（隔天寫「明天 00:00」；scott 2026-12-18 定案，暫時的、會自己恢復，所以不用警告色）

**被擋住時的說明**（scott 2026-12-18 看實機畫面定稿）

- 一份說明，兩個入口：Lightbox 提示條的【說明】，和縮圖用量頁暫停的那一行（那一行尾端有箭頭；到上限那一行不能點）
- 從下面拉起的抽屜：標題「YouTube 暫時限制連線」、三段說明、【知道了】
- 只講三件事，寫出確切的下次重試時間：
  - 「清楚的大圖要從 YouTube 影片截取；短時間內開了比較多影片，被 YouTube 暫時限制」
  - 「app 會自己再試（下次重試：今天 19:30），你不用做任何事」；冷卻已經過了寫「app 馬上會再試，你不用做任何事」
  - 「已經存好的大圖和照片牆不受影響；急著看可以用【⋯】→【以 YouTube 開啟】」
- 不教使用者去 YouTube 通過驗證：沒測過那樣能不能解除 app 這邊的限制；急著看的人用【⋯】→【以 YouTube 開啟】
- 恢復時不跳提示：大圖默默變清楚，暫停那一行跟著消失
- 開發測試版可以假裝被擋：`adb shell am broadcast -a com.xenyaa.videoshot.debug.FAKE_BLOCK --ez on true -n com.xenyaa.videoshot/.debug.FakeBlockReceiver`，截圖工作抓 watch page 時一律回「被限制」（只在記憶體，app 重開就恢復；已經抓過的影片不受影響，所以開 app 後立刻送）

**風險**

- 跟【截圖】一樣讀 YouTube 網頁播放器的畫面，YouTube 改版就可能截不到；已存好的 720p 不受影響，修好只能發新版
- 限流：實測約 11 支影片、75 張沒遇到問題，樣本太小看不出上限；也可能連帶擋住取圖精靈抓縮圖
- 剪輯在背景導出時，跟藏起來的播放器搶硬體解碼器，中低階手機可能導出失敗或掉幀（沒實測）

---

## 八、檢索

**階段 17 起畫面上沒有描述查詢入口**（查詢分頁已下架，見第六節）；以下「文字查詢」「相關度排序」「顯示解析結果」「Gemini 的呼叫」是保留的程式行為，重新開放入口前不會被使用者看到。

### 標籤與地點查詢（首頁篩選）

純 SQL，不經 AI。這是**首頁篩選抽屜**（第六節「首頁」）背後的查詢，階段 17 前由查詢頁使用。候選清單讀統計表（第四節「統計表」）。
地點條件走 `shot.place_id IN (…)`（名稱先轉成編號），標籤條件走 `shot_tag`。

**結果的兩種查法**（16B）：先取選取項目的總張數（`shot_stat_total` 加總）。小於 `FACET_UNION_THRESHOLD`（5,000）用分段合併（每個項目各自走索引撈出符合的圖，再合併排序，適合小項目），否則沿時間軸掃描 `shot`（適合大項目）。第一頁與結果「N 張」各有門檻：「N 張」要數到 1,001 筆才能停，掃描得走過更多列，所以用較高的 `FACET_COUNT_UNION_THRESHOLD`（15,000）。實機 100 萬張量測（`searchByFacetsCount`，分段 vs 掃描）：標籤 1,266 張 29／722 ms、1,997 張 43／487 ms、5,014 張 59／238 ms、10,082 張 100／125 ms、19,924 張 129／55 ms、45,341 張 187／63 ms，交叉點約 1.2～1.5 萬張。⏳ 約 5 千～2 萬張的選取，「N 張」兩種查法都要 0.06～0.13 秒，高於 0.05 秒的目標；目前取較快者並接受。N 張最多數到 `RESULT_COUNT_CAP`（1000）加一，超過顯示「1000+ 張」。
門檻實測（手機，100 萬張，第一頁，分段／掃描，秒）：1,266 張 0.039／0.145；1,997 張 0.064／0.132；5,014 張 0.080／0.053；10,082 張 0.113／0.040；19,924 張 0.165／0.029；45,341 張 0.255／0.028。交叉點約 4～5 千張，門檻定 5,000（交叉點兩側都略高於 0.05 秒，找不到兩側都 ≤ 0.05 秒的點）。實測結果第一頁：常見地點 0.030 秒、大標籤 0.023 秒、冷門標籤 0.059 秒；N 張：常見地點 0.3 → 0.022 秒、冷門標籤 0.73 → 0.033 秒。

### 文字查詢

以「加勒比海夜潛看到的大蝦」為例：

```
1. 查詢解析（query 模組，兩個實作）
   - 有 Gemini 金鑰且在線：Gemini Flash 一次輕量文字請求（逾時 5 秒）
   - 沒有金鑰、離線、逾時或錯誤：規則式解析
   → { date_from, date_to, places: ["加勒比海"], tags: ["夜潛"], keywords: ["大蝦"] }

2. facet 對應：tag 以 name 與 aliases 比對出 tag_id；place 以 name 或 aliases 比對出 place_id

3. SQL 檢索：
   SELECT … FROM shot s
   LEFT JOIN shot_tag st ON st.shot_id = s.id
   WHERE (s.event_date <= ? OR ? IS NULL)
     AND (s.place_id IN (?) OR st.tag_id IN (?) OR <關鍵字條件>)
   ORDER BY <相關度>
```

**規則式解析**：以既有的地點與標籤（名稱與 aliases 都算）對輸入句做最長比對，命中者成為 place／tag 條件，
其餘字串切成關鍵字。它聽不懂「去年夏天」這類自然語言日期 —— 那是 Gemini 的增值，不是底線。

**關鍵字條件與 trigram 的限制**：

| 關鍵字長度 | 條件 |
|---|---|
| ≥ 3 個字元 | `s.id IN (SELECT rowid FROM shot_fts WHERE shot_fts MATCH ?)` |
| < 3 個字元（如「大蝦」） | `s.description LIKE '%大蝦%'`（全表掃描；100 萬張實機約 0.5～0.6 秒） |

**地點不在全文索引裡**：每個關鍵字另外比對地點名稱或別名（`place.name LIKE '%關鍵字%'`，別名用 `json_each(place.aliases)` 展開比對），命中的地點併進地點條件、算地點層的相關度。⏳ 關鍵字命中的圖超過約 16,000 張時查詢會失敗（SQLite 參數上限，實機 2026-10-07 重現），描述查詢的改寫暫緩。

### 相關度排序

`place` 命中 > `tag` 命中 > 關鍵字命中。避免「描述裡剛好講到宜蘭」壓過「這張圖的地點就是宜蘭」。

（首頁篩選（原「標籤與地點」多選瀏覽模式）是 OR 語意、依時間排序，不套用這個相關度規則——
那個模式的命中都是使用者自己勾出來的條件，見 Task 4 的實作理由。）

### 顯示解析結果

文字查詢的結果列上方常駐一行「**聽懂了：加勒比海・夜潛・大蝦　[修改]**」，
讓使用者搜不到東西時能分辨是「解析錯誤」還是「圖庫裡確實沒有」。
使用規則式解析時，行尾加註「（本機解析）」。

### Gemini 的呼叫

- 金鑰由使用者在帳號頁輸入，以 Android Keystore 的金鑰加密後存放；app 直接呼叫 `generativelanguage.googleapis.com`，模型 `gemini-flash-latest`。
- 帳號頁說明：金鑰只用於查詢解析、只存在這台裝置、建議在 Google Cloud 把該金鑰限縮為只能呼叫 Generative Language API。
- 解析 prompt：`query/GeminiClient.kt` 的 `geminiQueryPrompt()`（要求模型只回 JSON、欄位對齊
  `ParsedQuery`）。尚未用真的金鑰跑過調品質，見第十六節「已解決」段落。

---

## 九、帳號頁

導覽列第五格「帳號」。這裡的「帳號」是**用來備份的 Google 帳號**，不是登入 —— app 不需要登入就能用。

### 版面

hero（底是色系的 hero 漸層色塊，預設深海藍 → 深紫；名稱與 Email 用白字，頭像圓圈是半透明白；2026-12-21 換掉模糊照片背景；色塊延伸到狀態列下面、狀態列圖示換白，往下捲到色塊離開狀態列時圖示變回深色、狀態列墊回頁面底色）＋ 跨在下緣的**一張**三格統計卡（帶圖示、格間分隔線）＋ 分組選單（`VsSettingGroup` 內六列 `VsListRow`）。各子畫面一律用設定頁元件組（第三節「UI 元件層」）；【登出】不做（app 沒有登入）。

| 區塊 | 內容 |
|---|---|
| hero | 已連結 Google：名稱、Email、Google 頭像（還沒抓到、或帳號沒設頭像時用名稱首字）；未連結：「尚未設定備份」＋【連結 Google 帳號以啟用備份】 |
| 三格統計 | 收藏張數、本月新增（`event_date` 落在本月，與首頁分組同一口徑）、來源影片數；三格都是入口 |
| **備份**（圖示：雲） | 上次備份時間與大小、【立即備份】、【從 Drive 還原】；最底為【中斷連結】（破壞性樣式） |
| **縮圖**（圖示：圖片） | 縮圖每列張數（2／3／4，預設 4；首頁、資料夾內容共用）、回填進度「縮圖回填中 320 / 1,200」、「無法取回 12 張」＋【稍後重試】【刪除這些收藏】、儲存用量（小圖與 720p 大圖兩行）、背景補圖停下的原因（冷卻到幾點、今天已補滿 100 支） |
| **取圖**（圖示：滑桿） | 過濾相似強度（高／中／低） |
| **地點管理**（圖示：定位針） | 全部地點 ＋ 使用張數（含 0 張的；每列圖示是定位針、「N 張」在同一行右側）；改名／編輯 aliases／合併／刪除 |
| **標籤管理**（圖示：標籤） | 全部標籤 ＋ 使用張數（每列圖示是 `#`、「N 張」在同一行右側）；改名／編輯 aliases／合併／刪除 |
| **隱私權政策**（圖示：文件，同一組的最後一列；沒有副標，列高與其他列相同） | 用瀏覽器開 `https://videoshot.scottchayaa.com/privacy`（YouTube API 開發者政策要求 app 裡隨時看得到隱私權政策，2026-10-31） |

- **「AI 分析」那一列（往前／往後秒數）2026-11-17 移除**：新版 AI 功能還沒有想法，連設定一起刪，之後要做時再加（程式在 git 歷史）。
- **「查詢 · Gemini 金鑰」那一列階段 17 起隱藏**（描述查詢暫停，金鑰沒有用途）；`GeminiKeyScreen` 與 Keystore 加密邏輯保留，重新開放時接回去即可。
- 取圖的過濾強度是三列單選；縮圖回填進度有細進度條。
- 圖示對得上語意，同一個圖示不會出現在兩個不同語意的地方。
- 各細項頁的說明文字寫**這個設定會影響什麼**，不是操作教學。
- 設定值改完重開 app 仍在；換裝置回預設（第四節）。

### 標籤與地點管理的規則

- **改名成既有名稱＝合併**（確認框說明）；編輯抽屜另有【合併到…】，從清單挑目標（不列出自己）、確認後合併。兩條路走同一套規則。
- **合併規則**：來源的圖（標籤是 `shot_tag`、地點是 `shot.place_id`）改指向目標；**來源的名字與來源原有的別名併進目標的別名**（跟目標本名相同或重複的去掉），所以查詢打舊名字照樣找得到；來源刪除。全部在**單一寫入交易**裡，失敗整個復原；統計表由觸發器在同一個交易裡跟上，app 程式碼不直接寫。不能合併到自己。
- **合併中顯示「合併中…」**（不可關閉的對話框）。實機 100 萬張量測：repo 合併地點（10 萬張，含別名更新與檢查）2.83 秒（單次，目標 ≤ 3 秒，貼近上限）；同一次 SQL 直接合併 1.83～1.86 秒；合併 22 萬筆關聯的大標籤 3.4～3.5 秒。
- **刪除標籤只解除關聯**，圖不會被刪；**刪除地點讓那些圖沒有地點**。兩者的確認框都提醒「要統一請改用【合併到…】」。
- **最近使用時間（`cache.db` 的 `facet_recent`，第四節）**：合併時目標取兩者中較新的時間、來源那一列刪掉；刪除時連同那一列刪掉；改名編號不變，不用動。不在合併的寫入交易裡（不同檔案），失敗只影響抽屜順序。
- **沒有圖的地點留在表裡**（取圖第三步的建議已藏起它們），地點管理頁顯示「0 張」，可刪。
- **寫入路徑不認別名（已知差異，接受）**：合併「礁溪」進「宜蘭礁溪」後，取圖第三步或編輯抽屜再打「礁溪」，仍會新建一個叫「礁溪」的地點（標籤同理）；只有查詢端把別名視同本名。2026-10-08 scott 決定不在寫入時解析別名，改在之後優化取圖精靈第三步的 UI／UX 時，從輸入方式下手避免使用者打出重複或相近的名稱（屆時再討論）。
- 按【儲存】（改名、改別名都算）、合併與刪除後，首頁（月份標籤、篩選抽屜的候選清單）重新讀取，**首頁已套用的篩選清空**（第六節）（統計表由觸發器在同一個交易裡維護，同樣即時一致）。

---

## 十、備份與還原

同步模型是**換機與災難復原**：同一時間只有一台在用；備份是整包上傳，還原是整包覆蓋，**不做合併、不處理衝突**（其他模型見附錄 A-4）。

### 範圍

依第三節原則 4：**備份 `library.db` 一個檔案**，它已包含所有無法重建的東西。
手動補圖的圖存在 `thumbs/`、不進備份：都是播放器截圖，能從 YouTube 重截（附錄 A-5）
storyboard 縮圖、`cache.db`、草稿、設定值、Gemini 金鑰都不備份。

### Google 帳號與 Drive 權限

- 以 Google Identity Services 的 `AuthorizationClient` 取得授權，連結時只要求 **`drive.appdata`**：只能存取 app 自己在 Drive 上的**隱藏資料夾**（appDataFolder），看不到使用者其他任何檔案。
  它是**非敏感範圍**（Cloud Console「資料存取」頁列在「非機密範圍」，2026-10-26 確認），不需要 OAuth 審核。
  剪輯的上傳另外用增量授權要 `youtube.upload`（敏感範圍），見第十九節。
- 取捨：隱藏資料夾讓使用者不會誤刪誤改備份檔，代價是在 Drive 網頁上看不到它。
- **帳號頭像**也走 Drive：`GET /drive/v3/about?fields=user(photoLink)`（`drive.appdata` 就讀得到），把網址結尾的 `=s64` 換成 `=s192` 下載。
  每次開 app（已連結時）重抓一次，存在 `cacheDir/account_avatar`（可重建、不備份）；離線或授權失效就沿用存著的圖，不報錯；中斷連結時刪掉。
  不用連結當下 Credential Manager 給的頭像網址——那樣已連結的帳號要重新連結才看得到，換頭像也不會跟著更新。
- OAuth 同意畫面**必須發佈到 Production** —— 停在 Testing 狀態的 refresh token 7 天就失效，自動備份會悄悄停掉。
- **Google Cloud 專案是 `videoshot`（專案編號 589245494881，2026-10-26 建立）**，只放 videoshot 自己的東西：
  - OAuth client：`videoshot-android`（Android，套件 `com.xenyaa.videoshot`＋開發金鑰 SHA-1）、`videoshot-signin-audience`（網頁應用程式，只當 Credential Manager 的 ID token 受眾，值在 `strings.xml` 的 `google_signin_web_client_id`）、`videoshot-pc`（電腦版，只供開發機測試）。
  - 已啟用 Google Drive API、YouTube Data API v3；資料存取列了 `drive.appdata` 與 `youtube.upload`。
  - **品牌**：名稱 videoshot、首頁 `https://videoshot.scottchayaa.com`、隱私權政策 `https://videoshot.scottchayaa.com/privacy`、授權網域 `scottchayaa.com`（Search Console 已驗證）、聯絡信箱 mmx112945@gmail.com；品牌驗證已通過（2026-10-26）。網站原始碼在 repo 的 `site/`，以 Cloudflare Workers 靜態資源部署（在 `site/` 執行 `wrangler deploy`）。
  - **標誌**：品牌頁 2026-12-15 由 scott 手動換成「錄影鍵 V」（120×120 滿版方形 PNG，由 `brand/05-app-and-web-icons/app-icon.svg` 去掉圓角輸出）；之前是「回到那一刻」圓環。第一版的六瓣雞蛋花被品牌審核以「標誌無法識別品牌」退件（推測太像 Google 相簿的多色風車，且網站上沒有出現），2026-10-26 換掉。
    app 桌面圖示、網站與標誌套件 2026-12-15 整套換成「錄影鍵 V」（深海藍 `#1E2A4A` 漸到深紫 `#3B1F4F` 的底上一個白色 V，右上角被淺琥珀 `#FFD27A`→琥珀 `#F59E0B` 漸層的錄影鍵（圈＋點）咬掉一口；32 px 以下改用實心點的小尺寸版；淺色底的錄影鍵改用珊瑚紅 `#E8590C`（琥珀對白底只有 2.1:1）；字標裡 Video 的 o 也是錄影鍵，符號和字標不並排、以免出現兩個 V；2026-12-21 起 app 的預設色系「霧白深海」也取自這套配色，見第十四節「主題」），取代 2026-11-18 的「書籤那一秒」。標誌套件 v2.0（符號、帶錄影鍵的字標、純文字字標、app 與網頁圖示、應用示意簡報、使用規範）放在 repo 的 `brand/`，是 logo 的唯一來源；`drawable/ic_launcher_*.xml` 由它換算，網站的圖示與標誌（`site/public/` 的 favicon、apple-touch-icon、`logo-on-dark.svg`，取自字標 `02-horizontal/logo-horizontal-on-dark.svg`）直接複製它的檔案。網站照套件配色：主視覺與窄版標頭是深海藍漸深紫、頁首只放字標、內容區霧白 `#F5F4F9`、珊瑚紅只當連結底線與小標前的小錄影鍵（淺色區）、字型 Nunito＋Noto Sans TC；網站上的名稱寫成字標的 VideoShot（品牌頁登記的名稱是小寫 videoshot）。
  - 原本與 mypassword 共用專案（`mypass-470608`）；為了品牌設定不互相影響而搬出來。**舊專案 appDataFolder 裡的備份在新專案看不到**（當時只有開發測試資料，scott 確認可以捨棄）。
- **OAuth client 所屬的 Google Cloud 專案要長期沿用。** appDataFolder 以「Google 帳號＋Cloud 專案」為界，
  跟 OAuth client 的類型或個別 client 無關——**已實測確認**（2026-09-28）：同一個 Cloud 專案下，
  Android app 用 `videoshot-dev` 這個 Android 類型 OAuth client 上傳的備份，換一個完全不同的
  OAuth client（`videoshot-signin-audience`，網頁應用程式類型）透過 OAuth 2.0 Playground 走
  `drive.appdata` scope 授權，一樣能在 `GET .../files?spaces=appDataFolder` 查到同一份檔案
  （`library-20260928-1150.db.gz`，appProperties 完全對得上）。所以日後的 iOS 版或 Chrome
  擴充功能只要掛在**同一個 Cloud 專案**底下（不論建立哪一種類型、哪一個 OAuth client），就能看到
  這台手機的備份，不需要額外協調 client 層級的一致性。
- **【中斷連結】先盡量撤銷 Google 授權（`drive.appdata` 與 `youtube.upload` 一起），失敗也照樣在本機中斷**（2026-10-27）：換 Cloud 專案後舊授權撤不掉（GMS 回 `ApiException: 10`），要求撤銷成功會讓使用者永遠斷不掉、也連不回新專案。殘留的授權可在 Google 帳戶的「第三方應用程式和服務」移除。
- **Google 連結是選用的**：不連結 app 也完整可用，只是沒有備份。

### 備份

1. `VACUUM INTO` 產生一致的快照（WAL 模式下不可直接複製 DB 檔）→ gzip → 算 SHA-256。
2. Drive **可續傳上傳**，檔名 `library-{yyyyMMdd-HHmm}.db.gz`；檔案的 `appProperties` 記錄 schema 版本、收藏張數、裝置名稱、SHA-256。
3. 上傳成功後，才刪除超過 **3 份**的舊備份。
4. 更新「上次備份時間」。失敗則保留「有變更」標記，下次再試。

### 觸發

repo 每次寫入 `library.db` 都更新「上次變更時間」。

| 觸發 | 條件 |
|---|---|
| **自動** | WorkManager 每日排程；約束：不計費網路、電量不低。有變更且距上次備份 > 24 小時才執行 |
| **手動** | 帳號頁【立即備份】；不受 Wi-Fi 與 24 小時限制 |

### 還原

入口：第一次開啟 app 的【從 Google Drive 還原】／【全新開始】，以及帳號頁的【從 Drive 還原】。

```mermaid
flowchart TD
    A["列出最近 3 份備份<br/>日期・張數・來源裝置"] --> B{"本機已有資料？"}
    B -->|有| C["確認框：「本機的 1,240 張收藏會被取代，<br/>未完成的取圖草稿也會捨棄」"]
    B -->|沒有| D
    C --> D["下載"]
    D --> E["驗證：SHA-256 → 解壓 →<br/>PRAGMA integrity_check → schema 版本"]
    E -->|失敗| F["保留原 library.db 不動<br/>說明原因"]
    E -->|比 app 新| G["拒絕：請先更新 app"]
    E -->|通過| H["關閉 DB 連線 → 以改名方式換上新檔<br/>→ 跑 migrations → 清空 cache.db 與草稿"]
    H --> I["圖庫立即可用<br/>啟動縮圖回填（第十一節）"]
```

- 換檔以「寫到暫存檔、驗證完再改名」完成，中途斷線或失敗只會維持原狀，**不會留下半套資料**。
- 還原完成的當下：所有圖資、標籤、資料夾、手動補圖都已就位，首頁可以直接用；縮圖由回填補上。
  手動補圖先拿最接近收藏秒數的縮圖格頂著（最多差半格）；點開截到 720p 時換成準確畫面
- 還原時也清掉 `thumbs/` 裡的 `S*` 小圖與整個 720p 資料夾：它們以 `shot.id` 命名，還原較舊的備份時，同一個 `shot.id` 可能是同一支影片的另一張照片，會顯示錯圖；不清的話，`cache.db` 清空後留下的 720p 檔也沒有紀錄，不算進用量、也不會被刪；storyboard 縮圖以影片與格號命名，不用清

---

## 十一、縮圖回填

還原後（或任何時候發現缺圖時），把 storyboard 縮圖從 YouTube 重新抓回來。

### 流程

```
1. 挑候選：最新的 1,000 張（照片牆順序，手動補圖也算），加上照片牆畫面上正在等回填的照片；
   自己的小圖不在又沒有列的以 state='missing' 寫入 cache.db 的 thumb_state（標成 ok 但用的那一格檔案不見的也改回 missing）；
   候選以外的舊列不理
2. 依影片分組，一次一支：
   a. youtube 模組抓 watch page → 取得新的 spec
   b. 自己的層級還在就抓自己的格；手動補圖、或自己的層級已不存在（YouTube 換過 spec），
      以 at_sec 在最高可用層級找最接近的那一格頂著，記進 thumb_state 的 sb_level／frame_index（library.db 不改）
      影片沒有逐段縮圖時，storyboard 照片標 lost，手動補圖標 capture、顯示沙漏
   c. 只下載「有收藏格子」的那幾張 sheet
   d. 裁切 → 寫入 thumbs/ → 檔案在就 state='ok' → 刪除 sheet
   e. 通知畫面：還在等回填的格子重讀一次，寫好的換成縮圖、確定 lost 的換成預留圖
3. 每補完一支重挑候選、再挑下一支，使用者捲到別的月份就跟著換：
   a. 畫面上有格子在等的，最新的先
   b. 不比畫面日期新的，由新到舊（畫面日期＝畫面上等回填格子裡最新的那天，格子都補好後仍記著）
   c. 比畫面日期新的，由舊到新（離畫面近的先）
   d. 沒看過縮圖牆（app 關著）時從最新的往舊的補，補完最新的 1,000 張就停
   一次只補一支、影片間隔 3 秒：同時補多支容易被 YouTube 限流，取圖也走同一條路會一起被擋（2026-12-15 scott 同意）
   一次工作最多補 50 支，之後排下一次工作接著補
```

### 只補需要的

- **只自動補最新的 1,000 張**，其他的等使用者捲到那個月份才補
  - 原因：100 萬張（約 5 萬支影片）全補要約 55 小時、15 GB 流量，中途很可能被限流（推估）
  - 代價：跳到很久沒看的月份，那一屏約 5～10 支影片要等 20～40 秒，期間顯示沙漏
- **不掃整個圖庫**：每次只看候選那幾張的檔案與 `thumb_state`；100 萬張時挑候選約 0.07～0.14 秒，舊做法掃全部要 9 秒以上（2026-12-17 實機量測）
- **捲到還沒補的月份會叫醒回填**：照片牆上出現一支畫面上原本沒有、還在等回填的影片時排一次回填工作（已經排著或冷卻中就不動）
- 小圖不做冷熱區：補過的一直留著；刪掉的話下次捲到又要找 YouTube 抓，請求只會越來越多
- 帳號頁的進度只算最新的 1,000 張（圖庫不到 1,000 張就是全部）：有圖（自己的檔、或頂著的那一格在）的算補好，抓不回來與等截圖的不算進分母；「無法取回 N 張」照舊算全部。不然還原 5 萬張的圖庫會一直顯示「縮圖回填中 1000 / 50000」
- **手動補圖等截圖補**：影片沒有逐段縮圖（`capture`）的手動補圖，照片牆顯示到時排進截圖工作（第七節「720p 大圖」）；截圖工作判成影片不能播才標 `lost`

### 節流

- 影片與影片之間間隔數秒（⏳ 參數待回填階段以 50 支以上真實回填量測訂定）。
- 遇到 429 或「確認你不是機器人」頁面、頁面結構看不懂、或分不出原因的錯誤：**整批暫停**，停到第七節「720p 大圖」的冷卻時間（跟 720p 共用，存 DataStore）；停下時依「停到幾點」排下一次回填工作，app 關著也會醒來
- 頁面結構看不懂的那支排到後面：可能只有那支的頁面怪，冷卻完先補別支
- 抓不到 watch page（沒網路、逾時）不進冷卻，只照每張照片自己的退避（下面「狀態」）

### 流量與網路

- watch page 經 gzip **實測 250～315 KB／支**（2026-09-13，六支影片），加上所需的少數 sheet；500 支影片約 150 MB。
- **有網路就補**，Wi-Fi 與行動網路都算（scott 2026-12-17，取代原本只在 Wi-Fi 下補、【用行動網路繼續】單次授權）：自動補的只有最新 1,000 張，舊月份捲到才補畫面上的，一屏約 5～10 支、1.5～3 MB
- **P-3 已否決**：`youtubei/v1/player`（`WEB` client ＋ watch page 取得的 `clientVersion`／`INNERTUBE_API_KEY`）
  只要約 4 KB（watch page 的 1/75）且 metadata 完整，但回應 `playabilityStatus=UNPLAYABLE` 且**不含 `storyboards`**（五支影片一致）。
  回填只能走 watch page，流量無法靠這條路省下來 —— 必須靠節流與退避。
  （只測了 `WEB` client，`ANDROID`／`TVHTML5` 等變體未測；若回填被限流嚴重可再評估。）

### 執行方式

WorkManager 一次性作業鏈，約束「有網路」（Wi-Fi 與行動網路都算）；app 關閉後仍會繼續。

### 狀態與失敗

| 狀態 | 顯示 | 處理 |
|---|---|---|
| `missing` | 灰色骨架＋淡灰小沙漏 | 等待回填 |
| `ok` | 縮圖 | — |
| 網路錯誤 | 同 `missing` | 以退避分數天重試，超過次數轉 `lost`（`retries_exhausted`） |
| `lost` | 中性預留圖，標影片秒數 | 影片 `video_unavailable`、現在 `no_storyboard`、或重試用盡 |

帳號頁顯示回填進度與「無法取回 N 張」，提供【稍後重試】（把 `lost` 重設為 `missing`）與【刪除這些收藏】。
`lost` 的 shot 保留全部圖資，仍可被查到、被播放（若影片還能播）。

> 這一節取代了 web 版的「縮圖修復」（14A）：同一套機制同時處理「還原後補圖」與「解析器降級期間漏掉的圖」。

---

## 十二、截圖 POC（已完成，2026-09-13）

實作計畫的階段 0，只為了回答「做不做得到」。POC 程式碼已驗證完並刪除，內容留在 git 歷史
（`poc/android-capture/`，含逐項數據的 `RESULTS.md`）。

**實測環境**：Xiaomi 2107113SG（11T Pro）／Android 12（API 31）／Android System WebView 151.0.7922.202。
八支影片、十七次截圖。模擬器不算數，全部在實機上完成。

### 結果

| # | 問題 | 結果 |
|---|---|---|
| **P-1** | JS canvas 截圖能否拿到非黑、無 UI 疊加的畫面？ | ✅ **通過，採用**。canvas 未被 taint；影片原始解析度；暫停點 `t=10.000`；同一暫停點重截逐位元相同 |
| **P-2** | `PixelCopy` 是否可行？ | ⚠️ **可行但不採用**。快 3～4 倍，但會**安靜地截錯區域**（實測截到 YouTube 頁首），直式影片僅 192×343 |
| **P-3** | `youtubei/v1/player` 是否帶 storyboard spec？ | ❌ **不帶**。流量只要 1/75 但沒有 `storyboards`，回填只能走 watch page |

附帶確認的項目：

| 項目 | 結果 |
|---|---|
| watch page 的 `publishDate` / `isUnlisted` 欄位位置 | 確認為 `microformat.playerMicroformatRenderer` 底下（第二節第 4 點） |
| watch page 實際 gzip 傳輸量 | 250～315 KB／支（第十一節） |
| 黑畫面判定門檻 | 亮度平均 < 16 **且** 標準差 < 8（第五節） |
| `BundledSQLiteDriver` 是否含 FTS5 trigram | ✅ 含，SQLite 3.50.1，`VACUUM INTO` 亦可用（第二節第 7 點） |
| embed 限制 | 由 `playabilityStatus.playableInEmbed` 事先判定；`false` 時 `m.youtube.com` 播得出來（第二節第 5 點） |

細節（含每一次截圖的解析度、亮度、耗時、WebP 大小）見上述各節；原始逐筆紀錄在 git 歷史的 `RESULTS.md`。

### 未能驗證的一項

**廣告偵測**（`document.querySelector('.ad-showing')`）**從未正向觸發** —— 八支影片、十七次截圖全部 `ad=false`，
包含一支 3 小時的完整電影。無法斷定這個選擇器在 app 的 WebView 裡是否有效。

→ 第五節「廣告播放中停用【截圖】」是一個**未驗證的假設**。實作時必須有不依賴它的退路：
以黑畫面判定 ＋ 使用者自行判斷「這格截不對」為主，`.ad-showing` 只當加分項，偵測不到也不能擋住流程。

POC 的結論**不承諾所有影片、所有播放情境 100% 可截**；截不到的那一格只能換一格或稍後再截（相簿選圖的退路 2026-12-16 拿掉）。

---

## 十三、測試策略

- **`:core` 的 JVM 單元測試**（JUnit）：storyboard（移植 `src/lib/storyboard.test.ts` 的案例）、dHash、規則式查詢解析。
- **`:app` 的單元測試**：repo（in-memory 資料庫）、備份快照與還原驗證、回填的失敗分類、watch page 解析（錄製的頁面）。
- **Compose UI 測試跑在 JVM（Robolectric）**，不是實機也不是模擬器。
  2026-09-14 實測：這台開發用實機上**連只有 `Text("嗨")` 的最小 Compose 儀器測試都會無限卡住**
  （測試 Activity 從沒被帶到前景），而同樣走實機的非 UI 儀器測試 21 秒就跑完。
  可用的配方三個條件缺一不可：`testOptions { unitTests { isIncludeAndroidResources = true } }`、
  **單元測試跑 JDK 21**（Robolectric 在 JDK 25 上會丟 `Failed to interact with raw FileDescriptor internals`，
  而它模擬 Android SDK 37 又要求至少 Java 21）、每個測試加
  `@RunWith(RobolectricTestRunner::class)` ＋ `@GraphicsMode(NATIVE)` ＋ **`@Config(sdk = [35])`**
  （Android 16 起的 `ApplicationSharedMemory` 會讓 Robolectric 去戳 FileDescriptor 內部欄位）。
- **儀器測試**（androidx.test，實機）——**資料庫與網路**用，不含 UI：
  - **假播放器**：可控的 `currentTime` 與截圖結果（含黑畫面），對應 web 版的 `PUBLIC_PLAYER_MODE=fake`，讓測試離線且穩定。
  - **`youtube` 模組吃錄製的 watch page 與 sheet**，不打真的 YouTube。
  - **假的 `BackupStore`** 取代 Drive。

### 開發測試版專用工具

只在 debug 變體（`app/src/debug/`）提供，正式版不含（已用 release APK 的 dex 驗證不含任何 debug 類別）：

- **元件總覽頁**（`ComponentCatalogActivity`）：逐一列出 `ui/common/` 每個元件的各種狀態。
  右上角的**調色盤**可以即時調主色（推薦色、色相／飽和度／亮度、三種底色）並顯示 AA 對比，用來試新色系；只活在這一頁、不存檔。
- **假資料匯入**：`pnpm seed` 從原型的 `mock-data.js` 轉出 JSON（13 張收藏、11 支影片、5 個資料夾、20 個標籤），
  `SeedReceiver` 一個 adb broadcast 就**取代**整個圖庫，匯入後自動排縮圖回填（同時是一次回填的實機演練）。
- **對照截圖**：`pnpm compare` 產出「原型｜實機」並排圖（原型用無頭 Chrome 392×850，實機用 `adb exec-out screencap`），
  兩邊各自的操作步驟寫在 `mockups/tools/ui-compare.screens.mjs`。

每個 UI 階段收尾都要附對照圖當驗收證據，並用乾淨 `git worktree` 全新重跑 JVM 測試。

### v1 的整合測試案例

1. 貼各種形式的網址（`youtu.be`、`watch?v=`、帶 `&t=`、`shorts/`、純 videoId）→ 都能進第二步
2. 進第二步 → 縮圖數量比 `frameCount` 少一格（時間點超過片長的最後一格不上牆）、每格時間標籤正確、最後一格不超過片長
3. 點縮圖 → 勾選切換；長按 → 播放器跳到正確秒數，外框跟著播放位置走
4. 【全選】→ 已選數 = 總數（不含已收藏的）
5. 進場即收斂：狀態列文案正確；【顯示全部】／【重新過濾】可來回切
6. 過濾強度高／中／低 → 隱藏張數依序遞減；切換強度是對原始格數重算。**隱藏 0 張是合法結果**（剪接快的影片沒有冗餘），此時不顯示【顯示全部】
7. 【截圖】→ 產生 `source='manual'` 的 shot，`at_sec` = 播放器當下秒數；假播放器回黑畫面 → 提示「這一格截不到」，不提供從相簿選
8. 第三步勾 8 張設地點 → 只有那 8 張變；再勾另外 10 張設另一個地點 → 前 8 張不受影響
9. 沒動過的欄位不被覆蓋 —— 全選後只設標籤，各張的地點與描述維持原值；打開選擇器沒動就按【確定】，什麼都不變
10. 只勾 1 張 → 選擇器帶出該張現有的值；長按縮圖 → 浮窗列出該張的時間、地點、標籤、描述
11. 還有圖沒有地點時【完成】是灰的、按了只跳提示；每一張都有時間與地點後才能完成
12. 完成 → 首頁出現 N 張，且在正確的年月分組下
13. 中途離開 → 再按【取圖】直接回到原步驟與原選擇（不詢問）；按【✕】離開 → 再按【取圖】從第一步開始
14. 影片沒有 storyboard → 空縮圖牆 ＋ 只開放【截圖】，不當機
15. 已收藏的格子 → 鎖定，點擊出現「這一格已經收藏過了」
16. 影片只有 L2 → 縮圖牆正常並提示畫質較低，檔案路徑為 `L2`
17. Lightbox：上下滑動換張、【原片播放】秒數正確、【刪除】後自動跳下一張
18. 【原片播放】→ 直的影片鎖直立全螢幕、橫的維持直拿，按影片下方【全螢幕】才轉橫；返回回到 Lightbox 同一張
19. 原片播放 `⋯`【重新取圖】→ 首頁不再出現該影片，`thumbs/{videoId}/`（含手動補圖的 `S*` 小圖）一併刪除，精靈停在第二步、沒有已收藏的格子
20. 建立相簿 → Lightbox【加入相簿】→ 相簿頁計數含子孫層
21. 刪除相簿 → 子相簿與關聯一併消失，圖仍在首頁
22. 已在第 5 層 → 不能再建子層
23. 刪除 shot → 它在所有資料夾中的關聯一併消失
24. （階段 17 起暫停，程式保留）文字查詢：無金鑰 → 走規則式並標「本機解析」；2 字關鍵字（`LIKE` 路徑）仍查得到
25. **備份 → 還原到全新安裝** → 所有圖資、標籤、資料夾與截圖一致
26. 還原檔 SHA-256 不符或 `integrity_check` 失敗 → 原 `library.db` 不動
27. 還原 schema 比 app 新的備份 → 拒絕並提示更新
28. 回填：缺圖 → 以錄製資料補回；`video_unavailable` → `lost`；網路錯誤 → 排入退避重試
29. 解析器失效（watch page 結構被改）時，已存的縮圖仍正常顯示
30. 封存相簿 → 相簿畫面不再出現、【加入相簿】清單沒有它；下拉過門檻放手進封存相簿畫面看得到它，拉一半滑回去不進入；取消封存後回到相簿畫面；備份→還原後封存狀態不變
31. Lightbox 720p：點開沒截過的先小圖、1～2 秒後淡入清楚的 720p；滑走再滑回立刻清楚、不再抓 watch page；回照片牆那格變銳利；影片抓不到時一直是小圖、不跳錯誤；藏起來的播放器在任何畫面都看不到（階段 26 取代影片定格）

**視覺回歸（screenshot diff）v1 不做** —— UI 仍在變動期，導入只會把時間耗在核可 baseline。

---

## 十四、成本與發佈

| 項目 | 用途 | 費用 |
|---|---|---|
| Android Studio ＋ Gradle | 在 Windows 上直接建置、以 USB 或 APK 安裝到手機 | $0 |
| Google Play 開發者帳號 | 選用；個人使用直接安裝 APK 即可 | US$25 一次（選用） |
| Google Cloud 專案 | OAuth client（需登記簽章憑證的 SHA-1）、Drive API | $0 |
| Google Drive | 備份空間，使用者自己的 15 GB | $0 |
| Gemini | 使用者自帶金鑰 | 使用者自己的免費額度 |

**v1 總計：$0**（上架 Google Play 才需要一次性的 US$25）。

解析器因 YouTube 改版失效時，修復走「改 `youtube` 模組 → 建置 → 安裝新版」這條路。
OAuth client 綁定 APK 的簽章憑證，**debug 與 release 用不同的憑證時兩者都要登記**，否則 Drive 授權會失敗。

---

## 十五、範圍界定

### v1（本規格範圍）

- Android 原生 app（Kotlin ＋ Jetpack Compose）；鎖定直立（橫的影片全螢幕除外），平板加欄
- 取圖精靈三步：網址、縮圖牆挑圖（含進場收斂、截圖、相簿退路）、批次定義圖資；草稿續做
- 首頁年月縮圖牆、Lightbox、首頁篩選（標籤與地點）；文字查詢與 Gemini 解析階段 17 起暫停，程式保留
- 分類資料夾（樹狀、深度 5、預覽拼貼、篩選與排序）
- 全螢幕原片播放、單張就地編輯、【重新取圖】（刪掉整支收藏重挑）
- 帳號頁：統計、設定、地點管理、標籤管理（Gemini 金鑰階段 17 起隱藏，程式保留）
- Google Drive 備份與還原、縮圖回填
- **剪輯**（階段 18 入口與選素材、階段 19 時間軸編輯已完成，階段 20～23 規劃中，第十九節）：自己的照片與影片排成一支影片、分割與刪除、輸出、上傳到自己的 YouTube（非公開）、背景任務、完成後刪除原檔並接回取圖精靈
- 鍵盤與輔助技術可操作
- **主題（配色）可切換**（**選擇器畫面尚未做**，另外排一個階段；DataStore 存取層已就緒）：app 內選色系（帳號頁），偏好存 DataStore。
  一個色系＝`palettes/` 一個檔案 ＋ 註冊表一行；**只換 `Palette` 的語意色 token，不動間距／圓角／字級**，
  所以換主題不會影響排版。一個色系只有**一套**配色（`ThemeSpec.palette`）。每個配色都要過 AA 4.5:1（`PaletteTest` 自動涵蓋）。
  預設色系是**霧白深海**（2026-12-21，依 12/15 定案的 logo 與隱私權頁；`id` 沿用 `indigo`）：霧白底 `#F5F4F9`、卡片白、線 `#E3E1EC`，文字與主色深海藍 `#1E2A4A`（次要字 `#4A4F68`／`#646880`），地點／標籤圖示珊瑚紅 `#E8590C`（只當圖示、不寫字），已選的勾亮藍 `#0A84FF`（不跟主色走），帳號頁 hero 是深海藍 → 深紫 `#3B1F4F` 的漸層色塊（名稱與 Email 白字，見第九節）。刪除紅、完成綠、Lightbox 黑底不變。範例頁 `mockups/palette/brand-2026-12.html`。
  底色 2026-10-26 從暖白沙 `#FBF4EC` 換成灰白：膠囊未選取的淡灰底（文字色 4%）疊在暖底上會變髒。
  2026-10-25 從靛藍換掉（中間短暫用過藍 `#196AD6`）；`id` 仍是 `indigo`。
- **沒有深色模式**：app 打開就是使用者選的色系，不受手機淺色／深色設定影響——不讀 `isSystemInDarkTheme()`、
  Material3 底層一律用淺色 `ColorScheme`、`themes.xml` 關掉 `forceDarkAllowed`（擋系統與 MIUI 的強制反色）、
  系統列圖示固定深色（`SystemBarStyle.light`）。舊版存在 DataStore 的 `night_mode` 鍵已不讀取，留著無害。
- **剪輯分頁固定用暗色配色**（2026-11-08，`ClipTheme.kt`）：剪輯首頁連同底部導覽、方向與導出抽屜、選素材、編輯、導出中、播放成品
  都用同一套暗色，不隨使用者選的色系變，也不在色系清單裡；切到其他分頁就回到使用者的色系。在這些畫面上系統列圖示換成白的、離開時還原。
  色值來自調色盤頁（`mockups/palette/` 的剪輯模式）；預覽區底、時間軸底、播放頭（黃 `#FFD23F`）是剪輯專用的三個顏色（`ClipColors`）。
  `borderStrong`（欄位與次要按鈕的框）調亮到 `#6C6C72`（在卡片 `#222225` 上 3.04:1，過非文字元素 3:1；2026-12-23，原本 `#3A3A3F` 只有 1.40:1，欄位框幾乎看不見）
- **欄位上方的標籤用主文字色**（`text`，2026-12-23，全部色系）：欄位下面的說明小字維持 `textDim`，兩者分得出層次
- 單元測試與整合測試

### 明確排除

| 項目 | 排入 | 理由 |
|---|---|---|
| **第四步 AI 補充圖資** | **v2（確定要做）** | 資料表欄位已預留，見第十七節 |
| **iOS** | 未排入 | 需要時另行評估，預定以 Swift 開發；沿用第四節「跨平台的資料契約」，同一份備份可跨平台還原 |
| 兩台裝置雙向合併同步 | ❌ | 同步模型選了換機與災難復原（附錄 A-4） |
| 桌機版面 | ❌ | 手機優先 |
| Chrome 擴充功能 | 未排入 | 已預留彈性，見第十八節；動工前須先決定定位與同步模型 |
| 從 YouTube app 分享接收 | v2 | v1 收斂為單一入口。原生 app 以 Android intent 實作成本很低，v2 優先考慮；行為應為直接跳進精靈第二步 |
| 直接匯入手機照片成為收藏（不經過 YouTube） | ❌ | 圖庫的每一張都對應一支 YouTube 影片的某一秒；自己的照片走剪輯 → 上傳 → 取圖（第十九節）。相簿選圖原本是例外，2026-12-16 已拿掉 |
| 剪輯的配樂、轉場、文字、濾鏡、調色 | 未排入 | 剪輯只為了產生一支可以取圖的影片（第十九節「定位」） |
| 剪輯的拖曳調整片段順序 | v2（scott 確定要） | 第一版只依拍攝時間自動排列 |
| 剪輯的照片長度調整、時間軸縮放 | 未排入 | 第一版用分割＋刪除代替 |
| 資料夾搬移（換父層）與手動排序 | v2 | 低頻操作 |
| 整片掃描 | v2 | 與「手動挑畫面」的產品核心不同調 |
| 向量搜尋 | v2 | FTS5 ＋ trigram 先驗證品質 |
| 查詢紀錄與「沿用上次查詢」 | 未排入 | 原型有，但是新功能而非 UI 對齊；第六節 |
| 本機 `.mp4` pipeline（在 app 裡從本機影片抽幀入庫） | ❌ | 見附錄 A-10；自己的影片改走剪輯 → 上傳 → 取圖 |
| 健康探測與告警 | ❌ | 沒有伺服器與管理員（第七節） |

---

## 十六、開放項目（⏳ 彙總）

各項已在正文就地標註，此處為索引：

| 項目 | 位置 | 何時確認 |
|---|---|---|
| 手動上傳相簿裡現有影片的入口放哪裡 | 第十九節「背景任務」 | 排到那個階段時 |
| 回填節流參數 | 第十一節 | 回填階段 |
| 要求確認不是機器人時要不要直接停到隔天 0 點（現在跟 429 同一張表） | 第七節「720p 大圖」 | 實機遇到被擋時 |
| **廣告偵測 `.ad-showing` 是否有效** | 第五節、第十二節 | POC 未能觸發廣告。**階段 4c 已實作**（偵測得到就擋、偵測不到不擋流程），但驗收整輪仍未遇到廣告，**依舊未驗證**。embed 的 DOM 是行動版，但播放器容器**確實帶 `ytp-*` 類名**，所以選擇器仍有機會成立 —— 要實際觸發廣告才算數 |
| 首頁月份標籤：換行 vs 橫向捲動 | 第六節 | 暫定橫向捲動（沿用原型） |
| 描述查詢關鍵字命中超過約 16,000 張時失敗（SQLite 參數上限） | 第八節 | 描述查詢已下架（階段 17），重新開放前要先處理 |
| 約 5 千～2 萬張的選取，結果「N 張」（`searchByFacetsCount`；查詢頁已下架，首頁篩選不顯示）要 0.06～0.13 秒（目標 0.05 秒） | 第八節 | 目前取兩種查法中較快者並接受，待 scott 確認 |
| AI 補充的分析區間（往前 N／往後 M 秒）設定放哪裡（帳號頁那一列 2026-11-17 已移除） | 第十七節「區間從何而來」 | 動工 AI 補充時 |
| 「確認你不是機器人」的 `reason` 實際寫法（目前認「機器人」與「not a bot」） | 第二節第 4 點 | 第一次真的被擋時核對 |
| 〔720p〕Lightbox【截圖】按下去到存好的 1～2 秒，畫面怎麼表示 | 第六節「Lightbox」動作表 | 階段 26 先不加任何東西，驗收時給 scott 看 |

2026-12-23 由階段 29 實機走查解決並移出本表：台灣地址 Geocoder 給哪幾層、地名取哪一層（取「區」）、沒有照片位置權限時影片的位置讀不讀得到（讀不到），見第十九節「導出」的「拍攝地點」
2026-12-18 由階段 28 解決並移出本表：被擋住時的提示條與說明的文案、停多久、用抽屜（見第六節「大圖」第 4 點、第七節「被擋住時的說明」）。
2026-12-18 由階段 27 驗收解決並移出本表：縮圖用量頁背景補圖暫停與到上限的文案（見第七節「720p 大圖」）。
2026-10-30 由階段 21 解決並移出本表：影片最短幾秒才有 storyboard（1 秒的片也有，不設最短長度，見第十九節「導出」）；720p 或調低位元率（scott 2026-10-29 決定維持 1080p、不調位元率）。
2026-10-28 由階段 20 解決並移出本表：導出套用跟預覽同樣的辨識器設定與模糊效果（見第十九節「架構」）。
2026-10-27 由階段 19 解決並移出本表：Media3 的模糊背景（內建效果不合用，改自己寫的 GL 效果）、`CompositionPlayer` 預覽即時套用效果、照片段落用 `setImageDurationMs`（見第十九節「架構」）。
2026-10-26 確認並移出本表：`drive.appdata` 是非敏感範圍（Cloud Console 資料存取頁，見第十節）。
2026-10-15 實機解決並移出本表：Lightbox 自動播放片段的靜音預載方式（YouTube 會把 `muted` 改回來，改用事件當場蓋回，見第六節）。
2026-10-10 scott 決定接受並移出本表：篩選抽屜依最近使用時間排序的效能（100 萬張可除錯版多 0.06～0.08 秒，見第六節「首頁」）。
2026-09-13 由階段 0 的實機 POC 解決並移出本表：POC P-1～P-3、watch page 欄位位置與實際流量、
`BundledSQLiteDriver` 的 FTS5 trigram、截圖黑畫面判定門檻。
同日由階段 2 解決：依賴注入方式（手動注入）。
2026-09-15 由階段 4b 的收尾解決：**dHash 三檔門檻值** —— 以五支真實影片實測，
3／6／10 在所有樣本上單調遞增且全部高於雜訊底噪，維持原值不動（詳見第五節第二步）。
2026-09-25 由階段 10 解決（第一版）：Gemini 查詢解析的 prompt——`query/GeminiClient.kt` 的
`geminiQueryPrompt()`，要求模型只回 JSON、欄位對齊 `ParsedQuery`。**尚未用真的 Gemini 金鑰
實際跑過調品質**——帳號頁的金鑰輸入 UI 是階段 11 的範圍，屆時有金鑰可以測時再視實際回應
品質調整 prompt 用詞。
2026-09-28 由階段 12 實測解決：同一 Cloud 專案的不同 OAuth client 是否共用 appDataFolder——
**共用**。用 OAuth 2.0 Playground 換一個完全不同的 OAuth client（網頁應用程式類型）授權
`drive.appdata`，查得到 Android app（Android 類型 OAuth client）上傳的同一份備份檔案，
appProperties 完全對得上。結論已寫回第十節。

---

## 十七、v2 藍圖：第四步 AI 補充圖資

記錄於此，避免 v1 做出擋住 v2 的設計。**不在 v1 實作範圍內。**

### 定位

第三步之後多一步：從剛入庫的 shot 中**選擇性地**挑幾張送 Gemini 分析，自動補上 `ai_visual_desc`、`ai_transcript` 與建議標籤。
選擇性是重點 —— 收了 18 張圖，可能只有 5 張值得花 AI 額度。

使用 v1 已存在的**使用者自帶 Gemini 金鑰**，app 直接呼叫；沒有金鑰時第四步不出現。

### 區間從何而來

`shot` 只有 `at_sec`。送 Gemini 時由往前 N 秒／往後 M 秒推導（⏳ 帳號頁的這兩個設定 2026-11-17 已移除，動工時再決定放哪裡）：

```
[max(0, at_sec - 往前N秒), min(duration_sec, at_sec + 往後M秒)]
```

### 請求規格（已實測）

```jsonc
{
  "contents": [{
    "parts": [
      { "fileData": { "fileUri": "https://youtu.be/{videoId}" },
        "videoMetadata": { "startOffset": "{start}s", "endOffset": "{end}s", "fps": 0.5 } },
      { "text": "<prompt> + 影片標題/頻道 + 使用者已填的 description 與標籤" }
    ]
  }],
  "generationConfig": {
    "mediaResolution": "MEDIA_RESOLUTION_LOW",
    "responseMimeType": "application/json",
    "responseSchema": { /* transcript, visual_desc, tags[], date_hints[] */ }
  }
}
```

實測成本：`fps: 0.5` ＋ `MEDIA_RESOLUTION_LOW` 約 **60 tokens/秒**。只適用 public 與 unlisted 影片（第二節第 8 點）。

### 必須遵守的原則

- **AI 產出永遠可覆寫**：原始輸出存 `ai_raw`，每個欄位旁提供「還原成 AI 原版」。
- **AI 產生的標籤為虛線 chip**（`shot_tag.source = 'ai'`），使用者點擊確認後轉為 `human` 並變實心。
- **不覆蓋使用者的 `description`**：AI 的描述寫進 `ai_visual_desc`，兩者並存。
- **UI 絕不假設分析會成功**：失敗時顯示具體原因，該 shot 一樣留在圖庫，只是沒有 AI 欄位。
- **重疊區間複用**：同一支影片重疊度高的區間提示「與 01:10 那張重疊 90%，直接複用？」
- **app 驅動的循序分析**，顯示進度；分析結果寫入 `library.db`，隨備份保存。

---

## 十八、未來藍圖：Chrome 擴充功能

記錄於此，只為**預留彈性** —— 避免 v1 做出擋住它的設計。**不在任何版本的確定範圍內**，動工前另開規格詳述。

### 定位（動工前決定）

定位決定了它需要什麼程度的同步，而同步模型是它唯一的硬問題：

| 定位 | 內容 | 與現行同步模型（附錄 A-4 的 A） |
|---|---|---|
| 唯讀檢視 | 還原手機的備份，在 PC 上瀏覽與查詢 | ✅ 相容（單向還原） |
| 桌機取圖端 | 在 PC 看 YouTube 時取圖，收進同一個圖庫 | ❌ 需要把 PC 新增的 shot 送回手機 |
| 完整的第二個圖庫 | 兩端都能取圖、編輯 | ❌ 需要模型 C（雙向合併） |

### 它比 web 版容易的地方

- 有 `host_permissions` 的擴充功能不受 CORS 限制，watch page 與 sprite 可直接取得 —— 與 Android 版相同，不需要代理。
- content script 跑在 youtube.com 頁面內，可直接對 `<video>` 做 `drawImage` 截圖（與 POC P-1 同一個手法，且沒有 WebView 的變數）。
- 官方 SQLite WASM 版含 FTS5，可直接開啟同一份 `library.db`；縮圖以同一套識別碼存於 OPFS 或 IndexedDB。
- Drive 授權可用 `chrome.identity`。
- `src/lib/storyboard.ts` 本來就是 TypeScript，屆時抽成 pnpm workspace 套件，由 `mockups/` 與擴充功能共用。

### v1 現在就要守住的

1. **跨平台的資料契約**（第四節）：DB 不存檔案路徑、schema 不含平台特有的欄位與型別。
2. **備份檔格式也是契約**（第十節）：`library-*.db.gz`、`appProperties` 的欄位（schema 版本、張數、裝置名稱、SHA-256）。改動視同 schema 變動。
3. **OAuth client 的 Google Cloud 專案長期沿用**（第十節）：擴充功能要看得到手機的備份，必須在同一個專案底下。
4. **watch page 的解析規則與失敗分類以本規格為準**（第二節第 4 點），不以 Kotlin 程式碼為準 —— 擴充功能是照規格另外實作，不是移植程式碼。

---

## 十九、剪輯：自己的照片與影片 → YouTube → 取圖（階段 18～22、29 已完成，階段 23 進行中）

> 2026-10-26 與 scott 定案；**階段 18 完成入口與選素材、階段 19 完成編輯畫面與草稿、階段 20 完成導出、階段 21 完成上傳到 YouTube 與等 storyboard、階段 22 完成「完成後」（刪原檔、接回取圖精靈）、階段 29 完成導出的說明與標籤（含接回取圖精靈時預填圖資）**；手動上傳相簿裡現有的影片還在規劃中，其餘是現況；各階段完成時把這一節改成現況，並同步改第三～六節、第九節裡受影響的段落（導覽列、模組、資料表、檔案佈局）

### 定位

圖庫只收 YouTube 影片畫面（第一節）。自己拍的照片與影片要進圖庫，走的路是：**在 app 裡剪成一支影片 → 上傳到使用者自己的 YouTube 頻道（預設非公開） → 接回取圖精靈第二步**。
所以剪輯不是另一條入庫路徑（第三節原則 2 不變），而是**替取圖精靈產生一支影片**；也不下載任何影片（原則 3 不變）。

它是 app 完整體驗的一環，**不是專業剪輯軟體**：第一版只有排列、分割、刪除，以及復原／重做。

**目標**：從選素材到進取圖精靈，中間只需要等，不需要切到別的 app。
**不做**：配樂、轉場、文字、濾鏡、調色；拖曳調整片段順序（v2，scott 確定之後要）；同時編輯多個剪輯。
**失敗的樣子**（即使技術上能動也算失敗）：成品裡的照片是躺著的、取圖時看到的畫面是歪的；上傳到一半被系統殺掉就得整個重來；按了刪除原檔卻沒刪掉。

### 流程

```mermaid
flowchart TD
    N["導覽列【剪輯】"] --> L["剪輯頁：任務清單 ＋【新增剪輯】"]
    L -->|新增| O["選直式或橫式"]
    O --> P["選素材（全部／直影片／橫影片／照片）"]
    P --> E["編輯：預覽 ＋ 時間軸；分割、刪除"]
    E -->|右上角【導出】| X["導出確認：長度、Shorts 或一般、標題"]
    X --> T["背景任務：輸出影片 → 上傳中 → YouTube 處理中"]
    T --> C["已完成（導覽列紅點數字）"]
    C -->|點任務| D["上傳完成提醒：要不要刪除這次用到的照片與影片"]
    D --> W["取圖精靈第二步（這支影片）"]
```

### 入口與剪輯頁

- **底部導覽列是五格**（階段 18 完成）：`照片 ・ 剪輯 ・ 【取圖】 ・ 相簿 ・ 帳號`，五格等寬，剪輯放在照片與取圖之間（2026-11-08 scott 要求對調，取圖移到正中間），圖示是 `VsIcons.Clapperboard`（場記板；`VsIcons.Film` 已經代表「來源影片」，同一個圖示不放在兩個語意不同的地方）。【取圖】仍是唯一的主色實心格。
  舊版存下來的導覽狀態沒有剪輯格時，補上剪輯的根頁，不重置成首頁。
- **紅點數字**（階段 21）：「已完成」（等著開始取圖）的任務數，紅色圓底白字（2026-11-08 起；通知徽章一律紅色，同首頁頂欄的篩選與日曆徽章）、掛在【剪輯】那一格圖示的右上角（1～9 照寫，超過 9 顯示 9+）；失敗、處理中、等待明天上傳都不算。app 在前景時跟著資料庫即時變。
  TalkBack 把這一格唸成「剪輯，N 個已完成」（唸實際個數），紅點上的數字不另外唸。處理完（見「完成後」，階段 22）就減一。
- **剪輯頁**：頂欄標題「剪輯」。沒有草稿時是空狀態——「把手機裡的照片和影片剪成一支片」、副標「按右上角「新增」開始，完成後上傳到你的 YouTube」；空狀態不另外放按鈕，用頂欄的【新增剪輯】。
  **有草稿時**（階段 19）：上方是「編輯中」那一列（第二行「直式・3 個素材・0:32」），點了回編輯畫面；長按或右邊的【⋯】選單有【放棄】。【新增剪輯】在頂欄右上方（主色按鈕，按鈕上寫「＋ 新增」，2026-11-09；2026-11-08 從清單最下面搬上來，2026-11-09 起空狀態也在頂欄），按了先問「放棄目前編輯中的剪輯？」（「時間軸和復原紀錄都會清掉，手機裡的照片和影片不受影響。」【放棄】【取消】），從選單放棄也是同一個確認框。
  任務清單從階段 20 起，「編輯中」那一列到時放在清單最上面。
- 任務列顯示（階段 20 起）：第一格畫面的縮圖、標題、長度、直式／橫式、狀態（見「背景任務」）。
- **選素材與編輯畫面都沒有底部導覽**（跟取圖精靈一樣是全螢幕流程，返回鍵一層一層退回；流程是 剪輯頁 → 影片方向抽屜 → 選素材 → 編輯）。

### 選方向

- 按【新增剪輯】開底部抽屜「影片方向」，二選一：**直式（9:16，1080×1920）**、**橫式（16:9，1920×1080）**。
- 兩列各帶一句說明：直式「影片時長 3 分鐘 Shorts」、橫式「影片時長 10 分鐘」（scott，2026-11-09）。選了就進選素材。
- 方向在新增時選定，編輯中不能改（要改就放棄草稿重來）。

### 選素材

- 標題「選素材」。四個分頁：**全部／直影片／橫影片／照片**（2026-11-09 影片依方向拆成兩頁；方向的算法同下面的手機圖示，正方形或量不到尺寸的影片只在「全部」），4 欄格線，依拍攝時間排列（新的在上面，跟手機相簿一樣），可多選；影片格右下角有長度，前面加直式或橫式的手機圖示（套用旋轉角度後比寬高，正方形或量不到尺寸的不畫；幫忙挑跟剪輯方向一樣的素材，2026-11-09）。
  點一格就選、再點取消；已選的格子左上有藍底白字的序號圓（剪輯暗色配色的 `selectedMark` `#1A73E8`；2026-11-08 scott 嫌暗色配色的淺色主色圓不好看），不畫框（TalkBack 唸「已選第 N 個」；2026-10-27 試過陶土色加框，scott 決定不要框），序號就是選取順序，取消中間那個後面的往前補；**選取跨分頁一起算**，也就是在「直影片」選的、切到「照片」再選，序號接著算；在直影片分頁重讀時，已選的橫影片不會被當成已刪除。
  素材被刪掉（例如在系統相簿刪了）時，已選的那一格自動從選取裡拿掉。
- 底部左側是方向（手機圖示＋「直式」／「橫式」）與已選總長「0:45 / 3:00」：照片各算 3 秒、影片算它的長度，就是建好草稿後時間軸的長度（2026-11-09）。
  總長超過方向的上限（直式 3 分鐘、橫式 10 分鐘）時這一行變警告色（黃）、寫「3:12 / 3:00・超過 12 秒」，【下一步】照樣能按（進編輯再刪短；擋下的是導出抽屜的【開始】，scott 2026-11-10 更正）。
- 底部右側【下一步（N）】；沒選時寫「下一步」且停用。按下去用選取的素材建立草稿並進編輯畫面（選素材那一頁換成編輯，返回回剪輯頁）；讀取失敗就留在選素材、選取還在，可以再按。
- 讀清單時格線先畫 4 欄骨架屏（階段 19）。
- 拍攝時間取 `MediaStore` 的 `DATE_TAKEN`，沒有就退回 `DATE_MODIFIED`。旋轉角度照片與影片都讀 `ORIENTATION`（影片表 API 29 起才有）：手機直拍的影片存成 1920×1080＋旋轉 90／270，不讀會被當成橫的（2026-10-27 實機）。
  清單來自 `media`（邊界 6）：照片與影片的 MediaStore 表分開查再合併排序，任一張表讀取失敗就整份回空清單（不只回一半，免得把另一種素材當成被刪）；縮圖由 `MediaThumbLoader` 載入（同一格同時只載一次、記憶體 LRU（依裝置記憶體等級 60～200 格），載入被取消不會讓那一格卡住）。
- **用 app 自己做的選擇畫面，不用 Android 內建的相片挑選器**：內建挑選器給的 URI 不能拿去刪除，會做不到「完成後刪除原檔」。
  代價是要權限（Manifest 宣告 `READ_EXTERNAL_STORAGE`（maxSdk 32）、`READ_MEDIA_IMAGES`、`READ_MEDIA_VIDEO`、`READ_MEDIA_VISUAL_USER_SELECTED`）：Android 13 起 `READ_MEDIA_IMAGES` ＋ `READ_MEDIA_VIDEO`，12 以下 `READ_EXTERNAL_STORAGE`。
  權限判定（`mediaAccessOf`）分三種：**完整**（照片與影片都允許；12 以下是儲存空間允許）、**部分**、**拒絕**。只給照片或只給影片視為拒絕（剪輯兩種都要）。
  Android 14 起使用者可以只允許「部分相片」（`READ_MEDIA_VISUAL_USER_SELECTED`）——這時只列出允許的那些，分頁下方有橫幅「你只允許存取部分相片和影片」與文字按鈕【選取更多】（再跳一次系統的選取畫面）；要改成全部允許得到系統設定。
  部分允許時，完成後的刪除照樣交給系統刪除視窗；app 看不到的素材（沒被允許的）當作不在手機裡、不列入也不刪（scott，2026-10-31；實機是 Android 12，沒驗過）。
- **進入時才要權限**：選了方向、進到選素材才詢問，不在 app 開啟時問。拒絕權限：整頁顯示「需要相片和影片的存取權」、副標「videoshot 只會讀取你選的素材；上傳完成後，也可以選擇刪除它們」，按鈕是【允許存取】（還能再問時，開系統詢問）或【前往設定】（被永久拒絕、系統不再跳詢問時，開 app 的系統設定頁）；不當機、不卡住。
  從設定改完權限回到 app，自動重新判定並載入清單（回到畫面時重新檢查）。
- 空清單：全部「手機裡還沒有照片或影片」、影片「手機裡還沒有影片」、照片「手機裡還沒有照片」。
- 素材的數量不設上限；長度上限在導出時檢查。

### 編輯畫面

版面參考剪映（階段 19 現況）：

```
┌───────────────────────────────┐
│ ←   編輯           【導出】  │  頂欄（不放總長，播放列已經有）
├───────────────────────────────┤
│                               │
│        預覽（9:16 或 16:9）    │  上半部，黑底
│                               │
│   ▶︎  0:12 / 1:48        ↶  ↷  │  播放列（右邊是復原、重做；三顆按鈕 36dp，比一般圖示按鈕小一號，2026-11-10）
├───────────────────────────────┤
│  0:00      0:02      0:04     │  深色底：時間刻度
│ ▇▇▇▇│▇▇▇┃▇▇▇▇▇│▇▇▇│▇▇▇▇▇     │  時間軸（播放頭是中間的白線，拖時間軸）
├───────────────────────────────┤
│ 【放大】【縮小】【分割】【刪除】 │  工具列：圖示在上、文字在下（同多選動作列 VsSelectionBar，2026-11-10）
└───────────────────────────────┘
```

- **自動排列**：選好的素材依拍攝時間**由舊到新**排上時間軸。
- **照片固定 3 秒**；影片用原本的長度。第一版不能調照片長度——要縮短就分割後刪掉一段。
- **方向不同的素材**（例如橫拍照片放進直式影片；正方形算方向不同）：完整放在畫面中間、不轉 90 度，空白處是**同一個素材等比放大蓋滿再模糊**（剪映那種，scott 2026-10-27；不是把原圖拉伸後模糊）。直式放進橫式同理，左右是模糊背景。
  **太扁或太窄的素材放大到至少佔畫面 1/3**（橫式素材在直式裡至少 1/3 高、直式在橫式裡至少 1/3 寬），超出畫面的兩邊裁掉（scott 2026-10-27：手機橫向截圖只佔約 1/4 高，太扁）。
  **方向相同的素材不加模糊背景**，比例不同也一樣（例如 3:4 直照放進 9:16）：等比放大蓋滿、裁掉超出的邊（scott 2026-11-14）。不轉 90 度的理由見附錄 A-14。
- **影片保留原本的聲音**，照片段落沒有聲音；沒有配樂。
- **時間軸**：1 秒 40dp，段與段之間 2dp，每段用素材縮圖一格一格（正方形）鋪滿；深色底（`lightboxBg`），上方是時間刻度——每秒一條短刻度、每 2 秒標一次時間（「0:02」）。
  播放頭是正中間一條固定的白線，左右拖時間軸＝移動播放位置，預覽同步顯示那一格。長片只畫看得到的段落。
- **播放**：按 ▶︎ 從播放頭開始播；停在尾端再按從頭播。播放中時間軸每一幀跟著走；按暫停、播完都停在原位，時間軸不跳。
  播放中按分割、刪除、復原、重做或拖時間軸，會先停下並以畫面上的位置為準。
- **分割**：在播放頭的位置把播放頭所在的那一段切成兩段；離段落邊界不到 0.1 秒時停用（包括播放頭剛好在兩段交界）。
- **刪除**：點一下時間軸上的某段＝選取（主色外框；再點一次取消），刪掉選取的那一段；沒有選取時刪播放頭所在的那段。
  編輯後播放頭超過新的總長時，移到最後一段的開頭。
- **刪光**：時間軸的位置改成「時間軸是空的」，還能復原時加一行「按〔復原圖示〕復原可以找回剛刪掉的段落」（同高，版面不跳）；預覽變黑，播放與【導出】停用。
- **復原與重做**（scott，2026-10-26：要能回上一步）：播放列右邊【↶ 復原】【↷ 重做】，涵蓋所有改動時間軸的操作（分割、刪除；之後的拖曳排序也算）。
  做了新的操作後重做紀錄清空；沒有可復原／重做時按鈕停用。紀錄最多 50 步，**跟草稿一起保存**（app 被殺掉回來仍可復原）；導出或放棄草稿時清掉。
  播放位置、選取哪一段不算操作，不進紀錄。
- **圖示**：【導出】文字左邊是上傳圖示；工具列的【放大】【縮小】【分割】【刪除】是放大鏡＋、放大鏡－、「][」、垃圾桶（2026-11-10）。
- **【放大】【縮小】**（2026-11-10）：切時間軸比例，每按一次兩倍，從 1 秒 2.5dp 到 80dp 共 5 個級距（六格，scott 2026-11-10 從 7 個級距減少），預設 40dp（最多放大一次、縮小四次，到頭那顆停用；時間軸是空的時兩顆都停用）。
  最小時 3 分鐘的直式片約一個畫面多一點；最大時拖 1dp 約 12 毫秒。刻度間隔跟著變：刻度之間至少 8dp（1、5、10 秒一條），時間標籤之間至少 60dp（1、2、5、10、15、30、60 秒標一次）。
  比例只是看的方式：不算編輯、不進復原紀錄、不停播放，也不存進草稿（離開編輯畫面再回來是預設比例）。
- **總長**只在播放列（「0:12 / 1:48」）；超過方向的上限（直式 3 分鐘、橫式 10 分鐘）時這串字變紅，導出時才擋。
- **【導出】**：階段 19 先顯示提示「導出在下一個階段加入」；時間軸是空的時停用。
- **預覽出錯**（讀不到素材等）：預覽中間顯示「預覽出錯，按播放重試」，按播放會重新準備並從原位置接著播；不當機、不卡住。
- **草稿**：同一時間只有一個編輯中的剪輯。每次編輯完立刻存；離開編輯畫面、切到其他分頁、app 被殺掉都保留，回剪輯頁點「編輯中」那一列續做；頂欄的 ← 回剪輯頁、草稿留著。
  草稿記方向、素材清單（MediaStore 的 ID 與 URI、類型、拍攝時間、長寬與旋轉）、目前的時間軸與復原／重做紀錄。
  **素材被刪了或沒權限了**：續做時那幾段自動拿掉並存檔，提示「有 N 個素材已不存在，已從時間軸移除」；修剪到一段都不剩就是空的時間軸（復原紀錄也一起清掉）。
  例外：讀到的素材清單整份是空的、但草稿裡有素材時，多半是讀取失敗，**不修剪、不存檔**（scott 2026-10-27）。
  沒有相片與影片權限時，編輯畫面顯示跟選素材一樣的「需要相片和影片的存取權」。
  導出後草稿清掉（轉成背景任務，階段 20）；要放棄草稿在剪輯頁那一列長按或用選單【放棄】。

### 導出

- 右上角【導出】→ 確認抽屜（階段 20；2026-10-27 scott 看過草圖）：
  - 抽屜標題「導出」，下面一行寫**長度・方向・會上傳成什麼**：「0:48・直式・會成為 Shorts」、橫式「1:20・橫式影片」（不寫「一般影片」，scott 2026-11-10 覺得沒意義）。
  - **長度上限**：直式 3 分鐘、橫式 10 分鐘（scott，2026-10-26）。**超過就不能導出**：同一行變紅「3:48・直式・超過上限 48 秒，請先刪掉一些段落」，【開始】停用。
    直式超過 3 分鐘維持擋下，不允許成為一般影片（scott，2026-10-29）；照 scott 的原則「Shorts 維持 3 分鐘內」。
  - **標題**（欄位標籤「標題」）：自動帶入「起日～訖日」（素材拍攝日期的範圍，2026-11-10 拿掉前面的 videoshot）——寫法「2026/10/20～10/27」，同一天「2026/10/18」，跨年「2025/12/30～2026/01/02」。存進相簿的檔名也跟著變成「2026-10-20～10-27.mp4」。可以改，不可留空（空白時【開始】停用）。
  - **必填記號**（階段 29，scott 2026-12-22：欄位變多，要看得出哪些是必要的）：只有標題是使用者要負責填的，欄位標籤後面加主色的「*」（語意「必填」）；錄影日期、公開狀態永遠有值、說明與標籤可以空，都不加記號。
    欄位順序：標題、說明、標籤、錄影日期、公開狀態；欄位變多，抽屜內容改成可以上下捲動（【開始】跟著內容捲）；標籤不收進「更多」（scott 2026-12-23 看過實機畫面）
  - **說明**（標籤「說明」，階段 29）：多行文字框（4 行高，超過在框裡捲動），預設空白，可以不填。打的 `#xxx` 照原樣送出，由 YouTube 自己變成可點的標籤。
    上傳前轉成 YouTube 收得下的樣子（`youtubeDescription`）：角括號換全形、去頭尾空白，選了的標籤附在最後（見下一條），整段超過 5,000 位元組（UTF-8）從本文尾端截掉、標籤那一行保留。
  - **標籤**（標籤「標籤」，階段 29；2026-12-23 scott 實機走查後改成跟 app 其他地方一致）：一個可點的欄位，外觀跟錄影日期、公開狀態同一種框，右側箭頭
    - 框裡列已選的迷你標籤（`VsTagChip` 的 `Mini`），最多兩行：**放得下就全列**（scott 2026-12-23），放不下的在第二行尾端寫「＋N」（N＝沒列出的數量）；沒選時淡色提示字「選擇或新增標籤」；TalkBack 整格唸「標籤：礁溪、重訓」
    - 點欄位，在導出抽屜上面疊開**跟取圖第三步、照片編輯同一個標籤選擇器**（`TagPickerSheet`）：搜尋框（已選的放框裡、帶 ✕）、一列一個選項（核取方塊）、打字時多一列「新增「某某」」；【確定】寫回已選、【清除】清空、關掉不變
      選項是素材推出的建議在前（見下面「建議從哪裡來」，照原順序）、圖庫既有標籤在後（用過越多排越前），不分大小寫去重、保留先出現的寫法；建議還在讀時先只有圖庫標籤
    - **建議的預設沒選**；已選的經選擇器整理過（去空白、去重、排序）；鍵盤由選擇器自己處理，不會蓋住輸入框
    - **選了的標籤**送到 YouTube 的標籤欄（`snippet.tags`，`youtubeTags`：去掉角括號與空白標籤、不分大小寫去重，標籤裡的逗號（半形、全形）換成空白，否則 YouTube 會整支拒收；加總超過 500 字元時後面的不送；有空格的標籤算時多加 2，YouTube 會替它加引號）；
      **同時附在說明最後面**（scott 2026-12-22）：空一行，每個寫成 `#` 加名稱（拿掉空白與標點，只留文字、數字、底線），用空格隔開；說明裡已經有同一個 `#xxx` 的不重複附，標籤之間也不分大小寫去重；欄位下面一行小字「選的標籤也會以 #標籤 附在『說明』欄位底部」（scott 2026-12-23 定稿）
    - **建議從哪裡來**（`:core` 的 `suggestTags`，依這個順序、去重、最多 20 個；跟圖庫既有標籤或地點同名、或對到別名時改用圖庫的寫法）：
      1. **地點**：素材的拍攝位置換成地名（見下一條），依時間軸上第一次出現的順序；在選擇器裡跟其他建議一樣是一般標籤的樣式
      2. **相簿**：素材所在資料夾的最後一層，例如小米相簿的自訂相簿 `Pictures/Gallery/owner/重訓/` →「重訓」、`Pictures/LINE/` →「LINE」；以 `DJI` 開頭的（`DJI Album`、`DJI Export`）→「DJI」。
         跳過通用資料夾（`DCIM`、`Camera`、`Pictures`、`Movies`、`Screenshots`、`ScreenRecorder`、`Download`、`Gallery`、`owner`）、全是數字與符號的（`2026_2_21`）、`Android/media/` 底下的（其他 app 自己的檔案）。
      3. **截圖**：檔名以 `Screenshot` 開頭或在 `Screenshots` 資料夾 →「截圖」；檔名最後一段是 app 的套件名時，常見的換成 app 名稱（固定對照表：Instagram、Chrome、微信、Google 地圖、嗶哩嗶哩、LINE、YouTube、高德地圖、Facebook、富途牛牛、Firefox、淘寶、Threads、攜程；對不到的不建議）。
         不查手機上裝了哪些 app（Android 11 起要另外宣告才看得到別的 app）。
      4. **節日**：素材拍攝日（手機時區）落在 12/24～25「聖誕節」、12/31～1/1「跨年」、2/14「情人節」、10/31「萬聖節」；農曆節日不做。
      5. **季節**：3～5 月「春天」、6～8 月「夏天」、9～11 月「秋天」、12～2 月「冬天」，素材橫跨幾季就有幾個。
      6. **年份**：素材拍攝的年份，例如「2026」。
      7. **旅行**：素材橫跨 2 個以上日曆日、而且有 2 個以上不同地點。
      8. **Shorts**：直式（輸出就是 Shorts）。
      輸出一律是 1080p SDR，所以**不建議**「4K」「杜比視界」這類素材規格（成品不是）。
    - **拍攝地點**：照片讀 EXIF 的 GPS、影片讀 `MediaMetadataRetriever` 的位置（ISO 6709 字串），再用系統的 `Geocoder`（`Locale.TAIWAN`，要網路）換成地址的各層；座標四捨五入到小數 3 位（約 100 公尺）共用一次查詢，結果只留在記憶體。
      地名取法（`pickPlaceName`）：由細到粗（`subLocality`、`locality`、`subAdminArea`、`adminArea`）找第一個跟圖庫既有地點同名或對到別名的，用圖庫的名稱；都對不到就用 `subAdminArea`（台灣是「區」），沒有再用 `locality`、`adminArea`
      實機（台中，2026-12-23）Geocoder 回 `subLocality` 空、`locality`＝里（上雅里、社南里）、`subAdminArea`＝區（大雅區、神岡區）、`adminArea`＝臺中市；里太細，scott 定用區
      影片：官方文件說讀影片位置不用另外的權限，但 Android 17 實機（2026-12-23）沒有照片位置權限時影片也讀不到位置；有權限時影片也用 `setRequireOriginal` 的網址讀
      沒網路、手機沒有 `Geocoder`、查一個位置超過 5 秒、素材沒有位置：那個位置就沒有地點建議，其他照樣
    - **照片位置權限**（`ACCESS_MEDIA_LOCATION`，Android 10 起才要；scott 2026-12-22 要處理）：沒有權限時 Android 會把照片（實機上影片也是）的位置拿掉；抽屜不自動跳權限視窗；「標籤」欄位下面的小字之後一行「請允許讀取照片權限，將會自動補上建議地點」（同一種小字）＋有框的【允許】小按鈕（34dp 高，比原本 44dp 的文字按鈕矮；scott 2026-12-23 定稿，實機走查後從欄位上面搬下來），按了要權限，允許後重新產生建議、這一行原地換成同一種小字說讀取的狀況：重讀時「正在讀取照片位置…」，讀完「找到 N 個地點建議，點上方欄位勾選」（N＝建議裡的地點數）或「沒有找到地點建議」（素材沒有位置、或沒網路與逾時查不到地名都是這句），讀屏會唸；不自動勾選任何標籤；只在這次開著抽屜時按過【允許】才有，關掉重開、一開始就有權限都不顯示（scott 2026-12-23 要看得到的回饋，看實機後定稿）
      Android 17 實機（2026-12-23）按【允許】沒有跳系統視窗，直接拿到權限；被系統擋下不再跳視窗（使用者拒絕過兩次）時，按【允許】改開這個 app 的系統設定頁；回到抽屜時重新檢查；Android 9 不需要，永遠不顯示這一行
    - **載入中**：抽屜一打開就在背景讀素材資訊與查地名，欄位照樣能點，沒有骨架（實機約 0.4 秒就讀好）；選擇器開著時建議讀好會接著補進選項；讀不到任何建議時選擇器只有圖庫標籤與新增
  - **錄影日期**（標籤「錄影日期」，2026-11-10）：預設是素材裡最早的拍攝日（手機時區的日曆日），點了開月曆可以改，同取圖的日期欄（`VsDateField`）。上傳時送給 YouTube（見「上傳」）。
  - **公開狀態**（標籤「公開狀態」，2026-11-10 從單選列改成下拉）：欄位是 `VsSelectField`，點了在正下方展開跟欄位等寬的清單（Material 3 `ExposedDropdownMenuBox`，配色換成 app 的：`surface2` 底、`borderStrong` 框），目前的那項有 `accentWeak` 底色和勾；非公開（預設）／公開／私人。選私人時下面多一行小字「私人影片無法在 app 裡取圖」（私人影片不登入抓不到 watch page 與 storyboard）。YouTube API 開發者政策要求讓使用者選公開狀態（2026-10-31 scott 決定加，原本固定非公開）。
  - 小字「上傳即表示同意 YouTube 服務條款」（「YouTube 服務條款」用主色），整行可點、用瀏覽器開 `https://www.youtube.com/t/terms`（同一份政策要求）；手機上沒有能開網頁的 app 時什麼都不做。
  - 【開始】→ 草稿清掉、轉成背景任務，進「導出中」畫面（見下）；之後可以馬上新增下一支剪輯。Android 13 以上第一次按【開始】時先要通知權限，拒絕也照常執行；接著走 YouTube 授權（見「Google 授權與 YouTube 權限」）。
- **不設最短長度**：原本擔心太短的影片 YouTube 不產生 storyboard（第二節「`no_storyboard`」）、取圖精靈接不上。2026-10-30 實測（專案 `videoshot`）1.1、1.9、3、9 秒四支，都在進「YouTube 處理中」後第一次查詢（約 30 秒）就有 storyboard。
  這麼短的片 storyboard 只有最低一層 L0（48×27，2026-10-31 發現），取圖精靈改用它，見「完成後」最後一段。

### 背景任務

一個任務＝一次導出。狀態依序：

| 狀態（`state`） | 任務列上 | 說明 |
|---|---|---|
| 等待中 `queued` | 「等待中」 | 前面還有一支在輸出或上傳 |
| 輸出影片 `rendering` | 「輸出影片中 42%」＋細進度條 | 在背景把時間軸算成 mp4 |
| 已存到相簿 `rendered` | 「已存到相簿」＋ ▶︎ | 沒勾自動上傳的終點。階段 20 留下的「輸出完成」舊任務（`rendered`、沒存相簿）也是這個狀態，顯示「輸出完成」＋ ▶︎，不會自動上傳 |
| 上傳中 `uploading` | 「上傳中 63%」＋細進度條 | YouTube 可續傳上傳 |
| 等待明天上傳 `waiting_quota` | 「等待明天上傳」（一般字色） | 撞到每日上傳上限，**不算失敗**，隔天自動接著傳（見下方「每日上限」） |
| YouTube 處理中 `processing` | 「YouTube 處理中」 | 上傳完，等 storyboard 出現 |
| **已完成** `done` | 綠勾＋綠字「已完成，點一下開始取圖」（剪輯配色的主色近白，跟標題分不開；scott，2026-11-08） | **拿到 storyboard 才算完成**（scott，2026-10-26）；計入導覽列紅點 |
| 失敗 `failed` | 紅字「失敗：〈原因〉」＋【重試】 | 記下失敗在哪一步（輸出、上傳、等縮圖），【重試】從那一步開始，不從頭來 |

**使用情境**（scott，2026-10-27）：按【開始】後把 app 縮小去用 Line、滑短影音；下拉通知欄看得到進度；完成時手機上方跳通知，點了回到 app 看到任務完成，接著進取圖精靈第二步。
「縮小」是按 Home 回桌面，不是從最近使用畫面滑掉。
**背景輸出實驗**（2026-10-27，2107113SG，分支 `spike/stage20-bg-export` 不合併；WorkManager 前景工作＋通知，用 scott 的橫式草稿，直拍影片每一幀都有模糊背景）：
- app 縮小（Home）、鎖屏都照常輸出完成；系統把它當前景服務（importance 125）。**比留在畫面上慢約 1.5 倍**：2 分 35 秒的片子 28～30 秒 → 43～47 秒；**10 分 22 秒的片子 2 分 04 秒 → 3 分 16 秒**（scott 可接受 30 分鐘內）。檔案約每分鐘 66MB。
- 5 分 11 秒的片子（留在畫面上）：模糊背景 57～65 秒、黑邊 55～56 秒、720p 52 秒（檔案 155MB，1080p 是 342MB）；電池溫度每輪最多升 1°C。**模糊背景成本很小，保留**；瓶頸是 1080p 影片的硬體解碼與壓縮。上傳也維持 1080p、不調位元率，不另外量上傳時間（scott，2026-10-29）。
- 剪映請使用者留在畫面上的好處：快約 1.5 倍、國產手機比較不會砍、不跟其他 app 搶解碼器。scott 決定（2026-10-27）：**比照剪映給提示、鼓勵留在畫面上，但允許離開、背景照常跑**；不另外測「邊導出邊滑短影音」。

**導出中畫面**（scott 2026-10-27 看過草圖）：按【開始】後進這個畫面（頂欄「← 導出」）。
- 等待中（前面還有一支在輸出）：縮圖、「等待中…」、勾選框、【取消導出】。
- 輸出中：成品第一格的縮圖疊上大的百分比（亮的部分隨進度往右）、「輸出影片中…」、提示「留在這個畫面會比較快；離開也會在背景繼續」、「完成後自動上傳到 YouTube」勾選框，最下面【取消導出】（確認框「取消導出？」「已經輸出的部分會刪掉。」【繼續導出】【取消導出】，等待中的也是同一個框）。勾選框只在等待中、輸出中出現。
- 沒打勾的輸出完：「已存到相簿」＋標題・長度＋【播放】。（階段 20 留下的舊任務是「影片輸出完成」，點縮圖或【播放檢查】全螢幕播放 app 裡的成品。）
- 上傳中（階段 21）：「上傳中…」＋縮圖上大字百分比（同輸出中的畫法，縮圖不能點），底部【取消上傳】。
- 等待明天上傳：標題「等待明天上傳」＋小字原因（見「每日上限」的兩句），沒有百分比、沒有【重試】，底部【取消上傳】。
- YouTube 處理中：「YouTube 處理中…」＋小字「等 YouTube 產生縮圖，通常幾分鐘內完成」，底部【取消任務】。
- 已完成：「已上傳到 YouTube（〈公開狀態〉）」＋「〈標題〉・0:48」，下面是刪除原檔的提醒與【刪除並開始取圖】【保留並開始取圖】（或只有【開始取圖】），見「完成後」。私人影片多一行小字「私人影片無法在 app 裡取圖」，按鈕是【刪除原檔】【保留】（或只有【完成】）。
- 失敗：標題依失敗的步驟「影片輸出失敗」「影片上傳失敗」「YouTube 處理失敗」（舊資料沒記步驟當輸出）＋紅字原因＋【重試】。
- 按返回或 Home 都可以離開，背景繼續；之後從剪輯頁點那一列，回到同一個畫面，進度照跑。

**要不要上傳、上傳哪一支**（scott，2026-10-27，取代原本「導出一定上傳」）：
- 輸出進行中，導出中畫面有「完成後自動上傳到 YouTube」，**預設打勾**；等待中、輸出中都可以改（之後的狀態改不動）。取消打勾直接生效，打勾要先通過 YouTube 授權（見「Google 授權與 YouTube 權限」）。
- **有上傳**：照下面的流程上傳、等 storyboard，完成時問要不要刪除這次用到的照片與影片（見「完成後」）。
- **沒上傳**：成品存進手機相簿（我的猜測是 `Movies/videoshot/`，scott 認可「存相簿」），**不問刪除**；任務清單點開可以播放。
- **手動上傳手機相簿裡現有的任何一支影片**（不經過剪輯、不重新輸出）：一樣進任務清單、上傳、等 storyboard，完成後問要不要刪除那支影片，再接取圖精靈第二步。⏳ 入口放哪裡，排到那個階段時再定。
- 實作者檢查後我做的決定（2026-10-27，可推翻）：
  - 「這次用到的素材」＝時間軸上還留著段落的素材；預設標題的日期範圍與要刪除的原檔清單都用它。選進來但段落全刪光的不算、不會被刪。
  - 排隊或重試時素材已被刪掉：跟草稿一樣拿掉那幾段照樣輸出，完成通知加「有 N 個素材已不存在，已略過」；全部都不在了才失敗。
  - 背景輸出時又在預覽下一支剪輯：允許同時進行，硬體不夠時預覽顯示「預覽出錯，按播放重試」、輸出失敗可重試；實機驗收加「邊輸出邊編輯」。
  - 系統不讓 app 在背景重新開始輸出時（Android 12 起的限制），任務留在「等待中」，下次打開 app 自動接著輸出；上傳中的原樣留在上傳中，下次打開 app 從斷掉的地方接著傳。

- **剪輯頁的任務清單**（階段 20 起）：有草稿時「編輯中」那一列在最上面，下面是任務，新的在上面；【新增剪輯】在頂欄右上方。
  每列：第一段素材的縮圖、標題、狀態那一行（見上面的狀態表）。狀態只佔一行，太長就截斷（完整原因在導出中畫面）。縮圖讀不到時（例如沒相片權限），每次回到前景再讀一次。
  點一列進導出中畫面。右邊 ⋮（或長按）：等待中、輸出中、上傳中、等待明天上傳、處理中的有【取消】；已存到相簿、已完成、失敗的有【刪除任務】（確認框見「刪除與取消」）。
- **通知**（scott，2026-10-27）：
  - 進行中：一條不出聲、不能滑掉的進度通知（Android 規定），「輸出影片中 42%」，輸出完換成「上傳中 63%」，內文是標題。頻道「影片輸出進度」（`clip_export_progress`，低重要性），固定編號 4300（同時只有一支在輸出或上傳）。
  - **結果各跳一則會出聲的橫幅通知**，跟進度通知分開，點了回到 app 的剪輯頁：
    - 沒打勾、存進相簿：「影片已存到相簿」「〈標題〉」。有勾自動上傳的輸出完**不跳**，等上傳完、有 storyboard 才通知。
    - 已完成：「已完成，點一下開始取圖」「〈標題〉」。
    - 失敗：標題依步驟「影片輸出失敗」「影片上傳失敗」「YouTube 處理失敗」，內文是原因。
    - 撞到每日上限、可以繼續上傳的兩則見「每日上限」。
    頻道「影片輸出結果」（`clip_export_result`，高重要性），每個任務一個編號（4400＋任務編號），同一個任務後來的結果蓋掉前一則。**人正停在那個任務的導出中畫面時不跳**（結果已經在畫面上，橫幅會蓋住頂欄；scott，2026-10-28），進那個畫面時也收掉它留著的那則；刪除或取消任務時一併收掉。有略過的素材時內文接「・有 N 個素材已不存在，已略過」。
- **成品播放**（階段 20）：已存到相簿的按【播放】（從相簿播）、階段 20 留下的「輸出完成」舊任務點縮圖或【播放檢查】，全螢幕播放成品（播放／暫停、進度條，返回鍵回上一頁）。上傳的任務不能播：`out.mp4` 傳完就刪。
  成品要跟預覽一模一樣：輸出沿用預覽的合成（同一套模糊背景效果、同一套依檔案類型排序的格式辨識器，見「架構」）。
- **輸出耗時**（正式程式，2026-10-28 實機，9 分 38 秒的橫式片、三支 1080p 相機影片）：留在畫面上 1 分 41 秒、按 Home（螢幕亮著）2 分 20 秒、鎖屏 2 分 52 秒。素材跟實驗不同，絕對時間不能直接比；背景比前景慢約 1.4 倍。檔案約每分鐘 66MB。
  進度是 Transformer 自己估的：開始幾秒就跳到約三成，之後才照實際速度走。
- **必須撐得過 app 被關掉、手機鎖屏、網路中斷**：用 WorkManager 的前景工作（系統通知列會有一條進度通知，Android 規定、不能隱藏）。前景服務類型 Android 15 起 `mediaProcessing`（有勾自動上傳、或已經在上傳中的任務再加 `dataSync`）、10～14 `dataSync`。Android 13 起第一次導出時要求通知權限；拒絕也照常執行，只是看不到通知。
  排兩支時第一支做完、app 在背景，第二支照樣接著開始（Android 12 實機，2026-10-28）——同一串工作接力，不受「背景不能開前景服務」的限制。
- **輸出**：成品存在 `filesDir/edits/{taskId}/out.mp4`（不用 `cacheDir`，避免輸出到一半被系統清掉）；開始前檢查剩餘空間，不夠就失敗並說明還需要多少——門檻是預估檔案大小的 2 倍（影像 20 Mbps 時約每分鐘 152MB，取 160MB；實機量完可調）。
  導出的影片不帶素材的拍攝位置：Media3 預設會把時間軸第一段影片的 GPS 寫進成品，輸出時拿掉（2026-12-23；方向等其他資訊照舊），隱私權政策寫的「座標本身不存、不上傳到 YouTube」靠這條
  輸出到一半 app 被殺掉（含強制停止）或手機重開：任務留在「輸出影片中」，**下次打開 app 時**改回等待中、**從頭重新輸出**（Transformer 不能從中間接著輸出，接受）。重開機後不開 app 不會自己接著跑（2026-10-28 實機）。任務一開始就先刪掉上次中斷留下的半成品。
  開始前先問系統有沒有相片權限，沒有就失敗「讀不到相片和影片，請確認存取權」——沒權限時 MediaStore 仍列得出 app 自己存進相簿的影片，不能拿「素材清單是不是空的」來判斷。
  失敗原因（階段 20）：「空間不足，還需要 1.2 GB」（不到 1 GB 寫「350 MB」）、「素材都已不存在」、「讀不到相片和影片，請確認存取權」、「輸出失敗」。
  沒打勾的存進相簿 `Movies/videoshot/〈標題〉.mp4`（`/ \ : * ? " < > |` 換成 `-`，過長依位元組截斷），存好就刪掉 app 裡那份。
  上傳的任務拿到影片編號就刪掉 `out.mp4`（見「上傳」）；階段 20 留下的「輸出完成」舊任務一直留到任務被刪除。
- **上傳**（階段 21，`publish/ClipUploadRunner.kt`）：跟輸出同一個背景工作——有勾的輸出完改成「上傳中」，接著上傳。
  - YouTube Data API 的 `videos.insert` 可續傳上傳（`uploadType=resumable`、`part=snippet,status`；有錄影日期時加 `recordingDetails`）：標題是任務標題清洗過的（`<`、`>` 換成全形 `＜`、`＞`，YouTube 不收角括號；去頭尾空白；超過 100 個字截斷，表情符號不切半；空的用「videoshot」），說明是導出時填的說明附上選的標籤（`youtubeDescription`，見「導出」；都沒填就是空的）、標籤欄是選的標籤（`youtubeTags`，沒選就不送）、類別 22、公開狀態照導出時選的（`unlisted`／`public`／`private`，舊任務是 `unlisted`）、不是為兒童打造、錄影日期是導出時填的那天的 UTC 零點（`2026-10-18T00:00:00.000Z`，YouTube 工作室顯示的日期就是那天；舊任務沒有就不送）；直式 3 分鐘內的由 YouTube 自己歸成 Shorts（2026-10-30 實測在工作室的 Shorts 分頁）
  - **工作階段網址一拿到就先存進任務**（`upload_url`）再開始傳。之後斷網、app 被殺、系統停掉工作、授權失效，下次都先用 `Content-Range: bytes */總長` 問 YouTube 收到幾個位元組再接著傳，**不重新輸出、不從 0 重傳**；問到已經收完就直接拿影片編號，YouTube 上不會多一支。
  - 一段 8 MiB（YouTube 要求 256 KiB 的倍數）；百分比有變才寫進任務與通知，接著傳時進度不先退回 0。
  - **拿到 `videoId` 先寫進任務、改成「YouTube 處理中」，再刪 `out.mp4`**、排第一次查 storyboard（30 秒後）。寫進去之前被殺，重開後的查詢會拿到同一個編號。
  - **私人影片不等 storyboard**：拿到 `videoId`、刪掉 `out.mp4` 後直接改成「已完成」並通知（私人影片不登入抓不到 watch page，等了也只會失敗）。
  - **斷網**：在工作裡等「驗證過」的網路（真的連得上網際網路，不是要登入的 Wi-Fi）回來，最多 10 分鐘，回來後依退避 1、2、4、8、16 秒重試；等不到、或網路說回來了卻連續 5 次連不上，失敗「沒有網路連線」（【重試】接著傳）。行動網路也傳，不限 Wi-Fi。
  - 伺服器暫時錯誤（5xx、408、429，或一段傳完 YouTube 收到的位元組卻沒前進）：退避 1、2、4、8、16 秒，5 次還不行就「上傳失敗」。
  - 存取權杖被拒（401）：清掉快取裡的舊權杖、重拿一次再試，還是被拒就「Google 授權已失效，請按重試重新授權」；拿權杖時發現被撤銷也是這句。拿權杖時其他錯（離線、Play 服務出錯）當成斷網：等網路回來再拿一次，還是不行才「上傳失敗」。
  - 上傳網址失效（404、410）：清掉網址、從 0 開新的工作階段一次，再失效就「上傳失敗」。
  - 成品不見了（被刪或變短）：失敗「輸出的影片不見了，請按重試重新輸出」，記成輸出那一步、清掉上傳網址（【重試】從頭輸出，舊的工作階段不能再用）。
  - 一段的寫入與等回應各給 60 秒（app 共用的 HTTP 預設 10 秒，慢的上行網路寫不完 8 MiB）。
- **等 storyboard**（`publish/StoryboardPoller.kt`）：用 `youtube` 模組抓 watch page（第三節邊界 3），有 storyboard spec 就改成「已完成」並通知；剛上傳的影片抓不到頁面、說沒有 storyboard 或說不可用都當「還沒有」。
  **計時從進「YouTube 處理中」那一刻起算**（處理中期間不寫 `updated_at`）：前 5 分鐘每 30 秒查一次，之後每 2 分鐘，滿 60 分鐘失敗「YouTube 還沒產生縮圖」；【重試】只重新等（重新計時）、不重傳。查詢要有網路才跑。
  2026-10-30 實測：上傳完約 30 秒（第一次查詢）就有 storyboard，1～9 秒的片也一樣。
- **失敗原因要說人話**（畫面與通知上的那句）：
  - 輸出（階段 20）：見上面「輸出」。
  - 上傳（`publish/UploadTexts.kt`）：「沒有網路連線」「Google 授權已失效，請按重試重新授權」「這個 Google 帳號還沒有 YouTube 頻道」（`youtubeSignupRequired`）「輸出的影片不見了，請按重試重新輸出」「上傳失敗」（其他錯誤）。
  - 等縮圖：「YouTube 還沒產生縮圖」。
  - 撞到每日上限不是失敗，見下一條。
- **每日上限**（scott，2026-10-30）：
  - 專案額度用完（`quotaExceeded`／`dailyLimitExceeded`，專案每天 100 次、所有使用者共用）或頻道今天的上傳次數到上限（`uploadLimitExceeded`）時，任務改成「**等待明天上傳**」（`waiting_quota`），不算失敗、沒有【重試】、不算紅點。`out.mp4` 與上傳網址都留著；這個工作照常結束，串輪到下一支（下一支多半也會撞上限、一樣等）。
  - 原因（導出中畫面的小字，存在 `fail_reason`）：專案額度「系統目前上傳已超過每日配額，請隔天再繼續上傳」、頻道上限「這個頻道今天的上傳次數已達上限，請隔天再繼續上傳」。
  - 撞到時跳一則結果通知：標題「上傳已超過每日配額」（頻道上限是「頻道今天的上傳次數已達上限」），內文「〈標題〉・隔天會自動接著上傳」。
  - **什麼時候接著傳**：撞到上限之後的下一個美國太平洋時間午夜再加 5 分鐘（台灣時間下午 3:05，美國冬令時間是 4:05；夏令時間切換那天照當地日曆）。計時從撞到上限的那一刻算（等待期間不寫 `updated_at`）。
    到時由一個普通背景工作（`clip-quota-{taskId}`，要有網路）把任務改回「上傳中」、排回 `clip-export` 串，從存著的網址接著傳，並收掉「隔天會自動接著上傳」那則通知。
  - 接回去的工作在 app 背景時（Android 12 起）開不了前景服務：任務留在上傳中，跳「影片可以繼續上傳了」「打開 videoshot 就會接著上傳」（同一個結果通知編號）；回到前景時補排接著傳。
  - 重開機或強制停止清掉了等待工作：回到前景時補排；已過重置時間的直接改回上傳中接著傳。
- **一次只跑一個任務**：多個任務依導出順序排隊，**前一個上傳完（進入「YouTube 處理中」）或停在等待明天上傳，才開始下一個的輸出**；等 storyboard 可以同時好幾個。
  - 每個任務一個 WorkManager 前景工作（`ClipExportWorker`），接在同名的工作串 `clip-export` 後面（`APPEND_OR_REPLACE`）。**同一個工作裡依序跑輸出 → 上傳**（`AppContainer.runClipTask`），上傳完工作才結束、串才輪到下一支；重開後從上傳中開始的任務直接跳過輸出。
    不把上傳拆成另一串：另一串的第一個工作在 app 背景時開不了前景服務（同一串接力才不受限）；輸出完要插隊到上傳串，`APPEND_OR_REPLACE` 只能接在串尾；也會同時兩條前景通知。代價是 A 上傳時 B 不能先輸出。
  - 等 storyboard 不佔串：每個任務一串 `clip-storyboard-{taskId}`（普通工作、要有網路），每次查完把下一次接在自己後面（`APPEND_OR_REPLACE` 接在執行中的自己後面＝等這次成功結束才跑）。等每日上限也是每個任務一個 `clip-quota-{taskId}`（`REPLACE`）。
  - **排隊中的任務取消時不取消它的工作**，只刪資料列，工作輪到時讀不到任務就結束——取消排隊中的工作會讓串的末端變成「已取消」，下一次排工作時 `APPEND_OR_REPLACE` 會把整串（含正在跑的那支）換掉，變成兩支同時輸出。取消正在跑的那支時整串跟著結束，取消完再把其餘任務補排回去。
  - **補排**：app **每次回到前景**都檢查一次（只在前景做，這時開得了前景服務；已經排著的不動）：輸出中、沒有工作的改回等待中重排（從頭輸出）；上傳中、沒有工作的原樣排回去（從存著的網址接著傳，**不會被改回等待中**）；等待明天上傳的已過重置時間就改回上傳中排回去、還沒到就確認有等待工作；處理中、沒有查詢工作的立刻查一次。第一次回到前景時另外刪掉對不到任務的 `edits/` 目錄。
- **刪除與取消**：
  - 進行中的可以【取消】，確認框依階段（導出中畫面底部的按鈕與任務列 ⋮ 的【取消】共用；框開著時任務換了階段，框就消失，不拿舊的說法取消新階段）：
    - 等待中、輸出中：「取消導出？」「已經輸出的部分會刪掉。」【繼續導出】【取消導出】。
    - 上傳中、等待明天上傳：「取消上傳？」「YouTube 工作室裡可能會留下一支沒傳完的影片，可以到那裡刪除。」【繼續上傳】【取消上傳】。
    - 處理中：「取消這個任務？」「影片仍在你的 YouTube 頻道，可以到 YouTube 工作室刪除。」【繼續等待】【取消任務】。
  - **上傳中取消會在 YouTube 工作室留下一支空殼**（2026-10-30 實機）：影片在開工作階段時就建立了，取消後那支停在「即將開始處理」。`youtube.upload` 權限刪不了影片，只能提醒使用者到工作室刪。
  - 已結束的（已存到相簿、已完成、失敗）可以【刪除任務】：「刪除這個任務？」；有影片編號的加一句「影片仍在你的 YouTube 頻道，可以到 YouTube 工作室刪除。」，停在輸出完成、沒存相簿的舊任務加「app 裡輸出的影片會一起刪掉。」。
  - 取消的順序：收掉等 storyboard 與等每日上限的工作 → 取消正在跑的工作（等取消套用完）→ 刪任務 → 刪 `edits/{taskId}/` → 收掉結果通知 → 補排其餘任務。補排一定在刪任務之後，不然會把剛收掉的查詢、等待工作排回去。刪除也是先收查詢工作、刪任務、刪目錄。YouTube 上的影片都不刪。
- 任務清單存在 `cache.db`（不備份，見「資料」）；換手機不帶過去。

### 完成後

點一個「已完成」的任務進導出中畫面（scott，2026-10-31：提醒就放在這裡，不另外跳框）：

1. **提醒**：「已上傳到 YouTube（〈公開狀態〉）」＋「〈標題〉・0:48」下面問「要刪除這次用到的 3 張照片、2 支影片嗎？」（只有一種素材就只寫那一種），還在的影片 ≥ 1 時加小字「整支影片會刪除，包括剪掉的部分」。
   按鈕【刪除並開始取圖】【保留並開始取圖】；**左上角返回＝不處理**，任務留在已完成。
   - 只算**還在手機裡**的素材（這次用到的＝時間軸上還留著段落的）；**全都已不在**時不問刪除，只有一個【開始取圖】（scott，2026-10-31）。
   - **Android 9、10 不提供刪除**（系統的批次刪除視窗 Android 11 才有），只有【開始取圖】（scott，2026-10-31）。
   - Android 12 起、還沒給 videoshot「**媒體管理**」權限（`MANAGE_MEDIA`）時，按鈕下面一直有一行「不想每次確認？【開啟媒體管理權限】」，點了跳到系統設定頁；開了就不再顯示（scott，2026-10-31）。回到畫面時重新數素材、重新查權限。
2. **別支影片的草稿**（scott，2026-10-31：先問草稿、再刪除）：按了上面任一個按鈕，取圖精靈有別支影片的草稿時先問「取圖還有未完成的「〈標題〉」，要放棄它嗎？」（舊草稿沒存標題就寫「取圖還有未完成的影片，要放棄它嗎？」）【放棄並繼續】【取消】——取消就什麼都不動（沒刪、沒換頁、任務仍是已完成）。
3. **刪除**：用 `MediaStore.createDeleteRequest` 一次刪全部（只交查得到的，已經不存在的直接略過），Android 會跳一次系統確認視窗，按允許就**真的刪除**（不是丟進垃圾桶）。
   有媒體管理權限就不跳系統視窗（scott，2026-10-26）。系統視窗按拒絕＝不刪，照樣繼續下一步。
4. 進**取圖精靈第二步**，影片是這支 `videoId`（跳過第一步；跟原片播放的【繼續取圖】一樣，第一步先轉圈約 1 秒）。沒網路或影片抓不到就停在第一步顯示原因，**任務仍是已完成**。
   **帶入圖資**（階段 29，scott 2026-12-22）：任務的 `capture_hints`（導出時算好，見「資料」）跟著交給精靈、存進精靈草稿（`DraftPayload.clipHints`），續做草稿時還在；開別支影片就丟掉。
   到第三步時，每一格依它在影片裡的秒數找到時間軸上的那一段素材，預先填好**地點**（那段素材的拍攝地點，沒有就空著）、**時間**（那段素材的拍攝日，取代預設的 YouTube 上傳日）、**標籤**（導出時選的標籤，去掉跟地點同名的那些——圖庫裡地點跟標籤是分開的）。
   預填的不算「這一輪改過」（`applied` 維持 false），也不記成最近使用；草稿裡已經存了圖資的格子以草稿為準。輸出的影片跟時間軸一秒對一秒，所以秒數可以直接對。
5. 進第二步之後，這個任務從清單移除，紅點減一，結果通知與 `edits/{taskId}/` 一併清掉（用刪除任務的同一套步驟）。

實機（2107113SG，Android 12，2026-10-31）：系統視窗只列出這次用到、還在的檔案（「允許「videoshot」刪除這 3 個項目嗎？」），按允許後檔案真的不在了（目錄裡也沒有垃圾桶的隱藏檔）；開了媒體管理權限後不跳視窗直接刪。
**很短的片用 L0 縮圖**：3、6、11 秒的片 YouTube 只給最低一層（48×27，`L0`），69 秒的片才有 L1～L3；6 秒那支過了一天仍只有 L0。取圖精靈這時改用 L0（100 格、畫面很糊，第二步照樣提示「這支影片只有較低畫質的縮圖」），不設最短長度（scott 2026-10-31 決定；原本第二步是空的縮圖牆）。

### Google 授權與 YouTube 權限

- 上傳用**帳號頁連結的同一個 Google 帳號**。還沒連結就在第一次導出時走連結流程（同第十節）。
- **增量授權**：連結時只拿 `drive.appdata`；第一次導出時才另外要 `youtube.upload`（`AuthorizationClient` 再請求一次，綁連結的那個帳號，畫面上只多出 YouTube 這一項）。不用剪輯的人永遠不會被要 YouTube 權限。
- **什麼時候要授權**（`ui/clip/YoutubeAuthorizer.kt`、`publish/UploadAuthFlow.kt`）：按【開始】時（勾選框預設打勾）、在導出中畫面把勾選框打勾時、上傳那一步失敗後按【重試】時。已經同意過的靜默通過，不跳畫面。
  沒過有兩種，處理不同：
  - **使用者沒給**（同意畫面按返回或取消、取消帳號選擇、跳不出系統畫面）：【開始】照樣建任務但不打勾，snackbar「沒有取得 YouTube 授權，這支不會上傳」；勾選框維持沒勾、同一句；【重試】不動任務，snackbar「沒有取得 YouTube 授權，無法上傳」。
  - **授權服務叫不動**（離線、Play 服務出錯、手機上沒有 Google 帳號）：分不出使用者的意思，當成可以——照樣打勾、照樣重試、不提示。背景上傳會等網路；真的沒授權時到上傳那步才失敗「Google 授權已失效，請按重試重新授權」。
- 背景上傳時用 `AuthorizationClient.authorize` 靜默拿存取權杖；需要使用者重新同意（例如權限被移除）就失敗在上傳那步，【重試】時在前景重新授權後接著傳。
- 【中斷連結】同時撤銷 `drive.appdata` 與 `youtube.upload`。
- `youtube.upload` 是**敏感範圍**：專案的 OAuth 審核通過前，第一次授權會出現「Google 尚未驗證這個應用程式」，最多 100 個使用者。審核是階段 23，要錄示範影片（第十節）。
- **送審（階段 23）**：驗證中心要「範圍說明」與「示範影片」。示範影片要把手機語言切成英文，從開 app 錄到導出、Google 授權畫面（完整看得到申請的權限）、上傳完成，最好再打開 YouTube 工作室看到非公開影片；影片以非公開上傳到 YouTube 後貼連結（腳本見[階段 23 計畫](../plans/2026-10-31-階段23-送Google審核.md) Task 4）。範圍說明（2026-10-31 定稿）：
  > videoshot is an Android app that lets users combine photos and videos stored on their own phone into a short video. When the user taps Start in the Export panel, after entering a title and choosing a visibility (Unlisted by default, Public or Private), the app uses youtube.upload to upload that one video to the user's own YouTube channel. Once YouTube has processed an Unlisted or Public video, the user can browse its frames in the app and save still frames to a personal photo library on the phone. The app only uploads the video the user just created and explicitly chose to export. It never reads, modifies or deletes the user's other videos or channel data, and no Google user data is sent to any server we operate. youtube.upload is the narrowest scope that allows videos.insert; youtube and youtube.force-ssl would grant read and write access we do not need.
- 上傳到的是這個 Google 帳號的預設頻道；帳號沒有頻道時 API 回 `youtubeSignupRequired`，任務失敗並說明「這個 Google 帳號還沒有 YouTube 頻道」。
- 2026-10-26 實測（舊專案 `mypass-470608`，電腦版 OAuth client）：未審核專案上傳的影片**沒有被強制改成私人**，維持非公開；處理完約 1 分鐘出現 storyboard，不登入也抓得到——與 `videos.insert` 官方文件現在的寫法一致（修訂紀錄沒有記載這條限制何時解除）。
- 2026-10-30 實機（專案 `videoshot`，未審核，Android 版 app）：第一次授權出現「Google 尚未驗證這個應用程式」，scott 按允許後可以上傳；上傳的 9 支都維持非公開（直式的在 Shorts 分頁）。上傳中關掉網路、在 Google 帳戶移除 videoshot 的權限，網路恢復後 7 秒內任務失敗「Google 授權已失效，請按重試重新授權」，【重試】跳授權畫面、同意後接著傳。

### 資料

都在 `cache.db`（裝置本地、不備份），以 Room migration 新增：

```
edit_draft ── 編輯中的剪輯（只有一列，id 固定 1；cache.db v3，階段 19）
  ├─ orientation     'PORTRAIT' | 'LANDSCAPE'（列舉名稱；目前沒有地方讀這欄，方向以 payload 為準）
  ├─ payload         JSON {"v":1,"draft":{orientation, sources[], history}}：
  │                  sources＝素材清單（MediaStore ID、URI、類型、拍攝時間、影片長度、長寬、旋轉）、
  │                  history＝目前的時間軸與復原、重做紀錄（各最多 50 個時間軸快照）；
  │                  時間軸的每一段是 {sourceId, startMs, endMs}（照片段 0～3000）
  └─ updated_at      epoch 毫秒

edit_task ── 背景任務（cache.db v4，階段 20；v5，階段 21 加最後三欄）
  ├─ id              自動遞增
  ├─ state           'queued' | 'rendering' | 'rendered' | 'uploading' | 'waiting_quota' | 'processing' | 'done' | 'failed'
  ├─ progress        0～100（輸出與上傳共用；百分比有變才寫，輸出時最多每秒一次、上傳時每傳完一段）
  ├─ title / orientation / duration_ms
  ├─ payload         同 edit_draft（重新輸出時要用；草稿裡的素材清單就是原始素材的 MediaStore URI）
  ├─ auto_upload     「完成後自動上傳到 YouTube」勾選框：【開始】時授權通過是 1、使用者沒給是 0；只有等待中、輸出中改得動
  ├─ fail_reason     失敗時的原因（畫面上的那句話）；等待明天上傳時存等待的原因
  ├─ skipped_sources 輸出時略過的不存在素材數
  ├─ gallery_uri     沒打勾、存進相簿後的 content URI（state 是 'rendered' 且這欄有值＝已存到相簿）
  ├─ created_at / updated_at   處理中、等待明天上傳期間不寫 updated_at（它分別是等 storyboard 的起算點、撞到上限的時間）
  ├─ failed_step     'render' | 'upload' | 'storyboard'：失敗在哪一步（沒記的舊資料當 'render'）
  ├─ upload_url      可續傳上傳的工作階段網址：開好就存；上傳完、失敗在輸出、網址失效時清掉
  ├─ video_id        上傳完成後 YouTube 給的影片編號
  ├─ privacy         'unlisted' | 'public' | 'private'：導出時選的公開狀態（預設 'unlisted'）
  ├─ recording_date  'YYYY-MM-DD'：導出時填的錄影日期；舊任務為 null（上傳時不送）
  ├─ description     導出時填的說明（使用者打的原文，上傳時才附標籤、轉換）；預設 ''
  ├─ tags            JSON 字串陣列：導出時選的標籤（依畫面順序）；預設 '[]'
  └─ capture_hints   JSON {"tags":[…],"spans":[{startMs, endMs, place, eventDate}]}：給取圖精靈第三步預填的圖資（見「完成後」第 4 點）；
                     spans 是時間軸上相鄰、地點與拍攝日都一樣的段落合併後的區間（輸出影片的毫秒）；舊任務為 null（不預填）
```

v9→v10（階段 29，2026-12-22）對 `edit_task` 加 `description`（`TEXT NOT NULL DEFAULT ''`）、`tags`（`TEXT NOT NULL DEFAULT '[]'`）、`capture_hints`（`TEXT`，可為 null）。

v6→v7 只對 `edit_task` 加 `recording_date`（`ADD COLUMN … TEXT`，可為 null，2026-11-10）。

v5→v6 只對 `edit_task` 加 `privacy`（`ADD COLUMN … NOT NULL DEFAULT 'unlisted'`，舊任務當成非公開）。

v4→v5 只對 `edit_task` 加後三欄（`ADD COLUMN`，都可為 null）；`waiting_quota` 是後來加的狀態值，`state` 是文字欄，不必升版本。
【重試】只對失敗的任務，依 `failed_step` 回到那一步的開頭並清掉原因與步驟：`render` → `queued`（進度 0，從頭輸出）、`upload` → `uploading`（進度與上傳網址不動，接著傳）、`storyboard` → `processing`（`updated_at` 設成現在，重新計時）。
【開始】時寫任務與清掉草稿在同一個交易裡：寫任務失敗時草稿還在，編輯畫面跳「導出失敗，請再試一次」。

- 檔案：`filesDir/edits/{taskId}/out.mp4`（存進相簿、或上傳拿到影片編號就刪；等待明天上傳時留著；任務刪除時連目錄一起刪）。app 第一次回到前景時掃一次 `edits/`，刪掉對不到任務的目錄。
- 任務一進第二步就刪除那一列；不留歷史。

### 架構

- **新模組**：
  - `media`：讀 MediaStore（列素材、取縮圖）與刪除原檔（`MediaDeleter`：查哪些素材還在、`createDeleteRequest`、媒體管理權限與設定頁；階段 22）——**本機相片與影片的讀取、刪除只走這裡**（新增邊界 6）。
  - `edit`：時間軸的畫面狀態、預覽、輸出（Media3）。
  - `publish`（階段 21）：YouTube 上傳、等 storyboard、等每日上限、上傳前授權的步驟——**YouTube Data API 只在這裡用**（邊界 7）。檔案：
    - `YoutubeUploader.kt`／`OkHttpYoutubeUploader.kt`：可續傳上傳的 HTTP（開工作階段、查收到幾個位元組、傳一段）；協程取消時中斷進行中的請求。
    - `ClipUploadRunner.kt`：一個任務的上傳流程（續傳、斷網、退避、401、網址失效、每日上限），依賴全部可換、純 JVM 可測；`UploadTexts.kt` 是原因文字；`NetworkWait.kt` 等驗證過的網路。
    - `StoryboardPoller.kt`＋`StoryboardPollWorker.kt`：等 storyboard，呼叫 `youtube` 模組、不自己抓 watch page。
    - `QuotaResumeWorker.kt`：每日上限重置後接著傳、回到前景時補排。
    - `UploadAuthFlow.kt`：還沒連結先走連結、再要 `youtube.upload` 的步驟。
    - 背景工作仍由 `edit/ClipExportWorker.kt` 跑（同一個工作輸出完接著上傳）；純規則（標題清洗、錯誤分類、輪詢間隔、重置時間、分段與等網路的常數）在 `:core/publish`。
  - `:core/timeline`：純邏輯——時間軸的段落、分割、刪除、復原與重做、總長、長度上限與 Shorts 判定、預設標題的日期範圍、素材排序。JVM 單元測試。
  - `:core/clipinfo`（階段 29）：純邏輯——標籤建議（`suggestTags`）、地名取法（`pickPlaceName`）、影片位置字串解析（`parseIso6709`）、給取圖精靈的預填（`CaptureHints`、`captureHints`）。說明與標籤送 YouTube 前的轉換（`youtubeDescription`、`youtubeTags`）在 `:core/publish`。
  - `media` 的素材資訊（階段 29）：`MediaFactsReader` 讀素材的資料夾、檔名與 GPS（照片有權限時用 `setRequireOriginal` 的網址讀 EXIF），`GeocoderPlaceNamer` 把座標換成地址各層，`MediaLocationAccess` 判斷要不要照片位置權限。
    `ui/clip/ExportSuggestionsLoader` 把它們跟圖庫的地點、標籤組成抽屜的建議。
- **預覽與輸出用 Media3 1.10.1**（`CompositionPlayer` 預覽、Transformer 輸出 H.264／AAC mp4，1080p、最高 60fps、影像 20 Mbps 固定位元率）。
  階段 19 的現況（程式在 `ui/clip/`，純邏輯在 `:core` 的 `timeline`）：
  - 時間軸轉成一條 `EditedMediaItemSequence`（`withAudioAndVideoFrom`，照片段自動補靜音）；影片段用 clipping 取起訖，照片段用 `setImageDurationMs`＋30fps。
  - **模糊背景是自己寫的 GL 效果 `BlurBackgroundEffect`**：先用 `Presentation` 把素材等比縮放裁成清晰原圖的大小，效果裡把它等比蓋滿、縮到 1/8 解析度做兩輪 9 點高斯模糊，放大鋪滿當背景，再把清晰原圖疊在正中央。
    不用內建的 `GaussianBlurWithFrameOverlaid`：它的背景是把輸入「拉伸」到輸出框再模糊（直紋）；改成先放大 3 倍畫布再模糊雖然對了，但大半徑卷積讓手機 GPU 吃不消，播放時主執行緒被卡 1～2 秒（2026-10-27 實機）。
  - **格式辨識器依 MediaStore 的檔案類型排順序**（`MimeFirstExtractorsFactory`，掛在 `CompositionPlayer` 的 `DefaultMediaSourceFactory` 上）：相簿網址沒有副檔名，預設順序 MP3 排在圖片前面，JPEG 壓縮資料裡剛好有「ID3」字樣時 MP3 辨識器會要幾百 MB 記憶體而失敗（2026-10-27 實機）。
    包了一層後 `DefaultMediaSourceFactory` 不會再幫忙打開 JPEG 的「讀成圖片」旗標，要自己開。
  - 預覽畫面是 `SurfaceView`；播放位置每一幀（`Choreographer`）讀一次。
  階段 20 的輸出（`edit/Media3ClipExporter.kt`）用同一份合成（`ui/clip/ClipComposition.kt`）：同一套模糊背景效果、同一個格式辨識器（`DefaultAssetLoaderFactory` 帶入同一個 `DefaultMediaSourceFactory`）；影片高於 60fps 才降（`FrameDropEffect`），輸出 1080p（直式 1080×1920、橫式 1920×1080）。
  輸出流程（檢查權限、素材、空間 → 輸出 → 存相簿或改成上傳中 → 失敗處理）在 `edit/ClipExportRunner.kt`，純 JVM 可測；WorkManager 的 `ClipExportWorker` 只是呼叫它。寫入相簿也走 `media` 模組（`MediaSaver`）。
- **Google 授權**仍只在 `backup` 的 `GoogleAuth` 取得（`beginYoutubeAuth`／`finishYoutubeAuth`／`youtubeAccessToken`，實作在 `GisGoogleAuth`）；`publish` 只透過這個介面要 `youtube.upload` 的存取權杖（邊界 5 的 Drive 限制不變）。

### 實作時的預設（scott 沒特別說，可以推翻）

- 時間軸第一版不能縮放，固定比例（例如 1 秒＝某個 dp 寬），長片就是捲比較遠。
- 選素材畫面「新的在上面」；時間軸「舊的在前面」。
- 標題預設「起日～訖日」；說明預設空白、建議的標籤預設沒選（階段 29）。
- 處理完的任務直接從清單移除，不保留歷史。
- 紅點只算「已完成」；失敗的任務不算進紅點，只在清單裡用紅字顯示。
- 多個任務依序執行；可以邊上傳上一支、邊編輯下一支。
- 上傳不限 Wi-Fi，行動網路也傳（階段 21）。
- 撞到每日上傳上限後，重置時自動接著傳；頻道上限也一樣處理（scott 2026-10-30 要「等隔天」，這兩點是我照建議定的）。
- 輸出規格：H.264／AAC、1080p、最高 60fps（60fps 的素材保留 60fps），影像位元率指定 20 Mbps、固定位元率（Media3 預設 1080p30 只有約 8 Mbps，2026-11-12 拉高以接近原片；變動位元率下實機只給 13～15 Mbps，所以用固定位元率，手機的編碼器不支援時退回變動位元率）；4K、高於 60fps、HDR 的素材一律轉成這個規格（HDR 轉 SDR）。

---

## 附錄 A：已評估並排除的方案

> 收錄的目的只有一個：**不要再花時間重新評估一次。** 完整推導見 git 歷史。

### A-1 web 版（SvelteKit on Cloudflare）—— 被本文取代

2026-08-27 的規格：SvelteKit PWA ＋ Workers ＋ D1 ＋ R2 ＋ Cloudflare Access，另有金絲雀 probe 與自架版（v3）藍圖。
2026-09-10 改為純 app，理由是**不經營任何伺服器**。它仍然有效的結論已併入本文；
失去的是「資料在伺服器、多裝置天然同步」，換成 Drive 整包備份（附錄 A-4）。

### A-2 Capacitor 包 Svelte —— 不採用

保留 SvelteKit（改純 SPA）包進原生殼，原型的 HTML／CSS 可直接沿用。否決：
**截圖**與**背景回填**這兩個新核心功能都是它的弱點 —— app 本身就是一個 WebView，YouTube 播放器只能以跨來源 iframe 放入，
JS 碰不到；背景 JS 能力有限，app 關閉後基本停止。而 `src/` 是 08-07 clip 版、本來就要大改，可沿用的只有樣式。

### A-3 PWA ＋ 瀏覽器內 SQLite（OPFS）—— 不採用

瀏覽器仍受 CORS 約束，watch page 與 sprite 必須經代理 → 與「沒有後端」矛盾。

### A-4 同步模型 —— 選「換機與災難復原」

| 模型 | 內容 | 結論 |
|---|---|---|
| **A. 換機與災難復原** | 同時只有一台在用；整包備份、整包覆蓋 | ✅ 採用 |
| B. 兩台都用、不同時編輯 | 整包覆蓋，還原前比對、B 較新時警告 | 不採用；使用者選 A |
| C. 兩台並用、雙向合併 | 變更日誌 ＋ 衝突規則 ＋ 壓縮；Drive v3 已移除 `etag`，沒有可靠的樂觀鎖，需 append-only journal | ❌ 工作量大一個量級 |

### A-5 備份範圍 —— 選「DB ＋ 手動補圖」

| 方案 | 結論 |
|---|---|
| **只備份 DB**（縮圖都回填） | ✅ 採用（2026-12-16 起）。代價同 storyboard 圖：影片被刪或轉私人後，手動補圖也無法取回 |
| DB ＋ 手動補圖（storyboard 圖回填） | 2026-12-16 前採用。代價：影片被刪或轉私人後，其 storyboard 縮圖在新手機永久無法取回（`lost`）；需要回填機制 |
| DB ＋ 全部圖片 | 不採用。1 萬張僅約 60 MB，可省掉回填且不怕影片消失；使用者選擇以回填換取較小的備份 |

當時手動圖以 BLOB 存在 `library.db`，所以「DB ＋ 手動補圖」實際上就是備份一個檔案。
改成「只備份 DB」（scott 2026-12-16，階段 24 實作）：相簿選圖 2026-12-16 拿掉後，手動補圖都是播放器截圖，能從 YouTube 重截

### A-6 截圖的儲存尺寸 —— 照原比例、長邊 320

曾評估 1280×720（Lightbox 較清楚，另存 320×180 小圖給縮圖牆）與原始解析度。
選長邊 320：與 storyboard 圖一樣大，單張約 6 KB，備份量最小，縮圖牆的記憶體快取也不用改。代價是 Lightbox 全屏偏軟，與 storyboard 圖相同。
原本一律縮成 320×180，直式畫面會被壓扁；2026-11-19 改成照原比例（直式 180×320），直式截圖的寬度因此是 storyboard 圖（約 102×180）的將近兩倍 —— 直式影片想要清楚一點的畫面，可以用【截圖】補（scott 2026-11-19 在 1280 長邊與此之間選了此項）。

Lightbox 另外用 720p 大圖（第七節「720p 大圖」）；長邊 320 仍是照片牆的尺寸；720p 是能重建的快取，不進備份，所以不影響上面選 320 的理由

### A-7 sheet 暫存的 LRU 上限 —— 不需要

曾暫定 100 MB 的 LRU，但這個數字沒有根據。sheet 只在精靈進行中、草稿存在期間、回填當下需要，
而一支影片最多約 18 張、約 1 MB，草稿只記最近一支 → 綁在草稿上、用完即刪即可，不需要上限與淘汰。

### A-8 縮圖容量上限（N GB、超過輪循覆蓋）—— 不需要

已收藏的縮圖**就是圖庫本身**，淘汰一張首頁就少一格、只能回 YouTube 重抓（還可能抓不回來）。
而 10,000 張才約 60 MB，上限永遠不會被觸發。帳號頁只顯示用量，不提供上限設定。

720p 大圖是快取（2 GB 上限，第七節「720p 大圖」），跟這條不衝突：這條講的是小圖

### A-9 Google Drive 當即時資料庫（含 DuckDB）—— ❌ 不做

2026-08-26 評估：DuckDB-wasm 送不出 auth header、且本系統是 OLTP 小查詢，引擎應是 SQLite；
Drive 無並發控制；縮圖放 Drive 無法用原生圖片載入。
本文使用 Drive 的方式不同：**只當備份檔的存放處**，資料庫永遠在本機，上述問題都不存在。

### A-10 本機 `.mp4` pipeline（2026-07-30 的原始構想）—— 不做（改走剪輯）

處理自己拍的 `.mp4`（轉檔、抽幀、建索引）。與產品核心（**收別人的 YouTube 影片畫面**）不同調，未排入任何版本。
2026-10-26 起自己的影片有了正式的路：剪輯 → 上傳到自己的 YouTube → 用同一套取圖精靈挑（第十九節）。這樣圖庫的每一張仍然對應一支 YouTube 影片的某一秒，回放、回填、備份都不用另外處理，所以本機抽幀不做。

### A-11 YouTube Data API —— 讀資料不用；只用來上傳

**讀影片資訊不用它**：金鑰放在 app 內會被拆出來；而 app 本來就要抓 watch page，其中已有標題、頻道、片長、上傳日期。
失去的是 `recordingDetails.recordingDate`（拍攝日期）—— 上傳者選填、多數為空，`event_date` 因此一律預設上傳日。

**上傳用它**（2026-10-26，第十九節）：`videos.insert` 走使用者自己的 OAuth 授權（`youtube.upload`），不需要放在 app 裡的 API 金鑰，上面的顧慮不成立。
上傳是唯一的用途；影片處理完沒有、storyboard 在不在，照樣用 watch page 判斷（`youtube` 模組）。

### A-12 Flutter（Android ＋ iOS 共用一份程式碼）—— 改用 Kotlin 原生

2026-09-10 最初選 Flutter，2026-09-11 改為 **Kotlin 原生、只做 Android**，iOS 需要時再以 Swift 另外開發。

- **只做一個平台時，跨平台框架的主要好處不存在**，只剩代價：WebView、`PixelCopy`、WorkManager、WebP 編碼都要經過外掛層；
  Flutter 的 platform view 合成模式（Hybrid Composition／Texture Layer）還會直接影響截圖能不能截到影片，是 POC 的額外變數。
- Kotlin 原生直接使用平台 API：`Bitmap.compress` 內建 WebP 編碼（原本的 POC P-3 因此取消）、WorkManager 與 `PixelCopy` 無中介層。
- **開發環境是 Windows、沒有 Mac**：只做 Android 即可在本機完成建置與安裝，不需要雲端建置服務與 Apple Developer 年費。
- 日後的 iOS 版不共用程式碼，而是共用**資料格式**（第四節「跨平台的資料契約」）：同一份 Drive 備份可在兩個平台間還原。

### A-13 剪輯的上傳交給 YouTube app 或用內建相片挑選器 —— 不採用

2026-10-26 評估：
- **把影片分享給 YouTube app 上傳**：不需要 OAuth 審核，但 videoshot 拿不到上傳結果（`videoId`、處理進度），背景任務、紅點、自動接回取圖精靈都做不到。
- **用 Android 內建的相片挑選器選素材**：不需要讀取權限，但它給的 URI 不能拿去 `createDeleteRequest`，做不到「完成後刪除原檔」。

### A-14 橫拍素材放進直式影片時轉 90 度撐滿 —— 不採用

2026-10-26 scott 一度想要「自動轉成直立」。不採用：轉過的照片在影片裡是躺著的，**從這支影片取出來的畫面也是躺著的**，圖庫會出現一堆側躺的照片；看影片的人也要把手機轉橫。
改為完整放中間＋同一張的模糊放大當背景（第十九節「編輯畫面」）；「放大裁切中間」會切掉兩側的人，第一版不做。

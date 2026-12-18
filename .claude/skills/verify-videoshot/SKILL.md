---
name: verify-videoshot
description: 在 USB 接著的實機上驅動 videoshot（Android app）證明改動有效：開 app、照使用者的路徑點底部導覽與各頁按鈕、截圖與存畫面元素當證據。改完畫面、流程、或任何「只有實機才看得出來」的行為（播放器、縮圖牆、抽屜、系統列 inset）要給證據時用；JVM／Robolectric 測試涵蓋不到的都走這裡
---

# verify-videoshot

用 `vs`（本目錄的腳本）透過 adb 驅動實機上的 videoshot。`vs` 每次點擊、打字、返回前都會先確認前景是 videoshot，不是就停下

```bash
V=.claude/skills/verify-videoshot/vs   # 從 repo 根目錄
export VS_RUN=<這輪的名稱>              # 證據放 tmp/verify/<名稱>/，不設就是 default
```

## 先知道的三件事

- **這台是 scott 的個人手機，圖庫是他的真資料**。只看不改；要改（新增圖、相簿、標籤、刪除）先 `vs snapshot`，驗完 `vs restore`。快照是整個 app 的 `files/`（圖庫、快取、取圖草稿、設定、縮圖，約 4 MB）
- 2026-12-17 接的是 Xiaomi 2611FPNFAG（1208×2624，有背螢幕，所以有兩個 display）；`vs shot` 已固定拍主螢幕，自己下 `screencap` 要加 `-d <主螢幕 id>`
- **只有一個 app 實例**：開發測試版、效能量測版、正式版共用 `com.xenyaa.videoshot`，裝哪個就覆蓋哪個；不能並排跑兩份，也不要同時有兩個代理驅動同一支手機
- **不能用的**：`connectedDebugAndroidTest`（會解除安裝、清圖庫）、假資料匯入 `debug.seed.SEED`（會取代整個圖庫，除非 scott 同意且先 `vs snapshot`）、取圖精靈右上角【✕】（描述 `放棄這次取圖`，`vs` 直接禁按）

## 啟動（Launch）

1. 要驗的程式碼先裝上手機（只改了 Kotlin／資源時）：

   ```bash
   export JAVA_HOME=/snap/android-studio/current/jbr ANDROID_HOME=$HOME/Android/Sdk
   (cd android && ./gradlew assembleDebug) && adb install -r android/app/build/outputs/apk/debug/app-debug.apk
   ```

   `adb install -r` 保留圖庫；簽章不符時**不要解除安裝**，見記憶「兩台電腦共用開發金鑰」
2. 流程超過 3 分鐘就先 `$V wake start`（手機 10 分鐘無操作會上鎖，上鎖時畫面看起來跟「卡住」一樣）
3. `$V launch`：開 `MainActivity`，等到 videoshot 在前景且底部導覽（照片／剪輯／取圖／相簿／帳號）出現才印「就緒」。10 秒內沒出現就失敗，先 `$V dump` 看是不是卡在精靈或白畫面

沒有空圖庫的啟動方式：手機上的圖庫就是起點。功能地圖寫的前置條件是用 scott 目前的圖庫（2026-12-17：152 張、13 支影片、5 個相簿、12 個地點、26 個標籤）

## 健康檢查（Doctor）

`$V doctor`，唯讀。看到任何怪事先跑它：

- 裝置型號與解析度、app 版本、`lastUpdateTime`、是不是 `DEBUGGABLE`（開發測試版才能 `snapshot`）
- 本機 `app-debug.apk` 的時間：比手機的 `lastUpdateTime` 新代表手機上不是最新版
- `isKeyguardShowing=false`、`mWakefulness=Awake`，不是就請 scott 解鎖，這時拍的證據作廢
- 保持喚醒有沒有在跑、有沒有未還原的快照、前景是不是 videoshot

## 驅動（Drive）

Compose 沒開 `testTagsAsResourceId`，畫面元素只能用**畫面文字**或**無障礙描述**（content-desc）找。`vs` 都用這兩個，不靠座標：

| 指令 | 做什麼 |
|---|---|
| `$V dump [名稱]` | 列出畫面上所有有文字或描述的元素與 bounds，存 `tmp/verify/<run>/<名稱>.xml` |
| `$V find <文字> [--contains]` | 找元素，印中心座標；找不到回失敗（exit 1），可以拿來判斷畫面上有沒有出現 |
| `$V tap <文字> [--contains] [--nth N] [--mutate]` | 點元素；同名多個要 `--nth`；文字含 刪除／上傳／發布／還原／登出／封存／移除／清除／匯入／備份 要加 `--mutate`（先 `snapshot`） |
| `$V nav <照片\|剪輯\|取圖\|相簿\|帳號>` | 點底部導覽（同名元素取最下面那個） |
| `$V back` | 返回鍵一次，之後確認還在 videoshot；**一次只按一下**，連按兩次會退出 app |
| `$V type <ASCII>` | 打字；adb 打不出中文，要中文就選既有選項或請 scott 輸入 |
| `$V swipe x1 y1 x2 y2 [ms]`、`$V tap-xy x y` | 沒有文字可用時才用；`tap-xy` 會擋落在禁按元素上的座標 |
| `$V shot <名稱>` | 截圖主螢幕（拍得到影片畫面，看到空白就是真的空白） |
| `$V snapshot`、`$V restore`、`$V snapshot-drop` | 改資料前備份整個 `files/`；改完還原；沒改就丟到證據資料夾 |
| `$V logcat <TAG> [秒]` | 收 logcat |
| `$V tablet on\|off`、`$V net off\|on` | 平板寬度（5 欄）、斷 Wi-Fi＋行動數據；`cleanup` 會自動還原 |

畫面切換後等 1～2 秒再 `dump`；`uiautomator dump` 在動畫中會失敗，再跑一次即可

各功能的完整路徑看 [`features/README.md`](features/README.md)

## 證據（Evidence）

放在 `tmp/verify/<VS_RUN>/`（`.gitignore` 已排除），cleanup 不會刪：

- 每個步驟留「操作前 → 操作後」的 `dump`（文字證據）＋關鍵畫面的 `shot`（PNG）
- 會寫資料的功能要從**第二個入口**再看一次結果（例：在大圖加了標籤，回首頁篩選那個標籤看得到），不能只看「已儲存」提示
- 走的是使用者路徑：點畫面上的按鈕，不直接改 DB、不呼叫 debug 工具代替操作
- 帳號頁與截圖會拍到 scott 的 Google 帳號名稱與信箱：證據留在本機，不貼到外部服務
- 回報時寫明：用的功能編號（見功能地圖）、入口、證據檔路徑；沒走到的入口寫「沒驗」，不能拿別的入口代替

## 收尾（Cleanup）

```bash
$V restore        # 這輪 snapshot 過、而且改了資料：改回 snapshot 當下的 files/
$V snapshot-drop  # snapshot 過但最後沒改資料：不還原，快照移到證據資料夾留底
$V cleanup    # 停保持喚醒、還原平板寬度與網路、提醒未還原的快照
```

- 不解除安裝、不清資料、不按名稱殺程序
- 改過的設定只還原這輪自己改的（`cleanup` 靠 `tmp/verify/.state/` 的標記判斷）
- 證據與還原後的快照留在 `tmp/verify/<VS_RUN>/`

## 輔助檔案

- `vs`：可執行，`$V help` 列出子指令。狀態（保持喚醒 pid、快照、標記）放 `tmp/verify/.state/`
- `features/`：功能地圖，每個功能一份路徑、驅動方式、陷阱
- 更多 adb 做法與踩過的坑：`docs/問答/用adb驅動手機驗收.md`

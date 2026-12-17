# 大圖檢視

在首頁或相簿點一張縮圖，全螢幕看大圖：上方是日期、地點、標籤，下方是動作列，可以跳到原片的那個時間點播放

## Sub-features

- `lightbox-open`：從縮圖開大圖，顯示日期、地點、標籤
- `lightbox-actions`：底部動作列 `標籤`、`描述`、`加入相簿`、`截圖`、`原片播放`
- `lightbox-play`：【原片播放】從收藏的時間點播影片
- `lightbox-more`：右上角【更多】選單
- `lightbox-close`：左上角【返回】回到原本的頁面

## How to get to it (user POV)

- 首頁點任一縮圖
- 相簿內容頁點任一縮圖

## Driving it with vs

Preconditions:

- 基本前置條件都成立，首頁至少有一張縮圖

- **開大圖。** 點第一張縮圖。執行 `vs nav 照片`、`vs tap 片段縮圖 --contains --nth 1`、`vs dump lightbox-open`、`vs shot lightbox-open`。看得到描述 `返回`、`更多`、`收藏的大圖`，日期文字（例 `2026年8月16日`），以及動作列五個項目
- **原片播放。** 點【原片播放】。執行 `vs tap 原片播放`，等 3 秒後 `vs shot lightbox-play` 與 `adb shell dumpsys audio | grep -A3 com.xenyaa.videoshot`。畫面上有影片畫面（不是空白），audio 裡 app 的播放器是 started
- **返回。** 執行 `vs back`，一次一下，直到 `vs dump` 看得到底部導覽。回到開大圖前的頁面
- **證據。** `lightbox-open.xml/png`、`lightbox-play.png`、dumpsys audio 輸出

## Gotchas

- 縮圖的描述可能是圖片描述文字，不一定是 `片段縮圖 mm:ss`；首頁第一張是哪張依圖庫而定，先 `vs dump` 看
- 【標籤】【描述】【加入相簿】【截圖】都會改圖庫，先 `vs snapshot`；它們打開後的畫面還沒建檔，第一次走要先 `vs dump` 補進這份檔案
- 從詳情頁返回時大圖已關、回到照片頁，原本的座標會點到底部導覽：一律重新 `vs dump` 再點
- 原片播放要網路；被 YouTube 要求確認不是機器人時會出現對應提示，不算影片不能播

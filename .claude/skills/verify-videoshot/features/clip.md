# 剪輯

導覽列第二格，固定暗色配色。把手機裡的照片和影片剪成一支片：選方向 → 選素材 → 時間軸編輯 → 導出成影片 → 以非公開上傳到 scott 的 YouTube

## Sub-features

- `clip-empty`：沒有作品時顯示 `把手機裡的照片和影片剪成一支片` 與說明
- `clip-orientation`：【新增】開抽屜選 `直式`（3 分鐘 Shorts）或 `橫式`（10 分鐘）
- `clip-pick`：選素材（手機相簿的照片與影片）
- `clip-timeline`：時間軸編輯與草稿
- `clip-export`：導出成影片、任務清單
- `clip-upload`：以非公開上傳到 YouTube、等縮圖產生

## How to get to it (user POV)

- 點底部導覽【剪輯】，右上角【新增】

## Driving it with vs

Preconditions:

- 基本前置條件都成立
- 選素材需要手機相簿裡有照片或影片，且 app 有讀取媒體的權限

- **空狀態。** 執行 `vs nav 剪輯` 與 `vs dump clip-empty`。看得到標題 `剪輯`、`新增`、`把手機裡的照片和影片剪成一支片`
- **選方向。** 執行 `vs tap 新增` 與 `vs dump clip-orientation`、`vs shot clip-orientation`。抽屜標題 `影片方向`，有 `直式`／`影片時長 3 分鐘 Shorts`、`橫式`／`影片時長 10 分鐘`
- **關抽屜。** 執行 `vs back`。抽屜關掉、還在剪輯分頁
- **選素材之後。** 點 `直式` 或 `橫式` 進選素材；之後每一步先 `vs dump` 找按鈕文字。導出會在手機上寫影片檔
- **證據。** `clip-empty.xml`、`clip-orientation.xml/png`

## Gotchas

- **上傳到 YouTube 是對外發布**：每次都要 scott 在對話裡明確同意才按，`vs tap` 也會要求 `--mutate`
- 導出會在手機留下影片檔、草稿留在 app 裡，驗完要清掉或跟 scott 說留下了什麼
- 剪輯分頁是暗色，截圖跟其他分頁色調不同是正常的
- 抽屜外是描述 `關閉功能表` 的遮罩

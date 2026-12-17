# 照片首頁

導覽列第一格。圖庫依月份分段（例：`2026年9月`、`2026年8月`），每段標出地點與標籤，下面是縮圖牆；右上角兩個按鈕開篩選

## Sub-features

- `photos-browse`：依月份分段顯示縮圖，每段列出該月的地點與標籤
- `photos-filter-tag`：篩選抽屜選標籤、按【套用】，縮圖牆只剩有那個標籤的圖
- `photos-filter-place`：篩選抽屜選地點
- `photos-filter-clear`：抽屜的【清除】＋【套用】回到全部
- `photos-filter-time`：依時間篩選

## How to get to it (user POV)

- 開 app 預設就在這頁；或點底部導覽【照片】
- 右上角描述 `依地點與標籤篩選` 的按鈕開篩選抽屜
- 右上角描述 `依時間篩選` 的按鈕開時間篩選

## Driving it with vs

Preconditions:

- 基本前置條件都成立
- 圖庫裡有標籤 `夜潛` 的圖，且有不含這個標籤的圖

- **瀏覽。** 進首頁。執行 `vs nav 照片` 與 `vs dump photos-browse`。看得到標題 `照片`、至少一個 `2026年…月` 分段、描述是 `片段縮圖 mm:ss` 或圖片描述的縮圖
- **開篩選抽屜。** 點右上角篩選。執行 `vs tap 依地點與標籤篩選` 與 `vs dump photos-filter-open`。抽屜出現 `篩選`、`清除`、`地點`、`標籤` 四個區塊標題，以及 `搜尋地點`、`搜尋標籤` 兩個按鈕
- **選標籤。** 點 `夜潛` 再點【套用】。執行 `vs tap 夜潛`、`vs shot photos-filter-chip`（標籤變成深色底才算選到）、`vs tap 套用`，等 2 秒後 `vs dump photos-filter-tag` 與 `vs shot photos-filter-tag`。抽屜關掉，縮圖牆只剩有夜潛標籤的圖（2026-12-17：只剩 1 張，描述 `夜潛第一次見到巨型犀牛蝦…`），9 月的 `松鼠` 分段消失
- **清除。** 再開抽屜、點【清除】、【套用】。執行 `vs tap 依地點與標籤篩選`、`vs tap 清除 --mutate`、`vs tap 套用`、`vs dump photos-filter-clear`。縮圖牆回到篩選前（`松鼠` 分段回來；拿 `photos-browse.xml` 比對節點數）
- **時間篩選。** 執行 `vs tap 依時間篩選` 與 `vs dump photos-filter-time`。看得到時間選項；驗完 `vs back` 一次關掉
- **證據。** `photos-browse.xml`、`photos-filter-chip.png`、`photos-filter-tag.xml/png`、`photos-filter-clear.xml` 一起才算證明篩選有效又能還原

## Gotchas

- **選了標籤不會馬上篩**，要按抽屜底部的【套用】；用 `vs back` 關抽屜等於放棄這次選擇（2026-12-17 實跑踩過）
- 選取狀態沒有暴露給無障礙服務（dump 裡 `selected="false"`），只能看截圖判斷標籤有沒有選到
- 標籤很多時分頁顯示，底部描述 `第 1 頁，共 2 頁`；第二頁的標籤要在標籤區左右滑
- 抽屜打開時，抽屜外面是描述 `關閉功能表` 的整塊遮罩；`vs back` 關抽屜不會離開首頁
- 篩選抽屜的【清除】只清篩選條件，但文字含「清除」所以 `vs tap` 要加 `--mutate`；它不動圖庫
- 篩選條件會留著：驗完一定要清除，不然 scott 下次開 app 看到的是被篩過的首頁
- 抽屜是分幀畫出來的（第一幀骨架），剛打開就 dump 可能只拿到一半，等 1～2 秒

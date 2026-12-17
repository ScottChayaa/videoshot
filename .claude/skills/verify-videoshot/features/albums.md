# 相簿

導覽列第四格（程式碼叫 `folder`）。列出所有相簿與張數，點進去看相簿裡的圖

## Sub-features

- `albums-list`：相簿清單，標出數量（`N 個相簿`）、排序（`名稱 A → Z`）、每本的張數
- `albums-open`：點相簿進內容頁，看到相簿名稱與裡面的圖
- `albums-empty`：沒有圖的相簿顯示 `還沒有圖片`
- `albums-create`：右上角 `新增相簿`
- `albums-search`：右上角 `搜尋相簿`

## How to get to it (user POV)

- 點底部導覽【相簿】
- 大圖的【加入相簿】（另一個入口，會改資料）

## Driving it with vs

Preconditions:

- 基本前置條件都成立
- 至少有一本有圖的相簿（2026-12-17：`加勒比海之旅` 4 張）

- **清單。** 執行 `vs nav 相簿` 與 `vs dump albums-list`。看得到標題 `相簿`、`N 個相簿`、排序文字、每本相簿的名稱與 `N 張`
- **開相簿。** 點一本有圖的相簿。執行 `vs tap 加勒比海之旅` 與 `vs dump albums-open`、`vs shot albums-open`。標題是相簿名稱，有 `返回` 與 `這個相簿的更多操作`，縮圖數量等於清單上的張數
- **返回。** 執行 `vs back`。回到相簿清單，底部導覽出現
- **新增相簿（會改圖庫）。** 先 `vs snapshot`，再 `vs launch`、`vs nav 相簿`、`vs tap 新增相簿`、`vs dump albums-create`。相簿名稱只能打 ASCII（`vs type`）；建好後回清單看到新相簿、數量加一，驗完 `vs restore`
- **證據。** `albums-list.xml`、`albums-open.xml/png`；新增相簿要有建立前後兩份清單 dump

## Gotchas

- 相簿頁上 `相簿` 有兩個（標題與導覽），用 `vs nav 相簿` 不要用 `vs tap 相簿`
- 相簿名稱不能打中文：要驗中文名稱請 scott 輸入
- 封存相簿也會改資料（`vs tap` 會要求 `--mutate`）

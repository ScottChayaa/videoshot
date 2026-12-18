package com.xenyaa.videoshot.ui.home

import com.xenyaa.videoshot.data.repo.model.FilterOption
import com.xenyaa.videoshot.data.repo.model.MonthFacet

/** 已套用到首頁的篩選（階段 17）：地點與標籤名稱，**任一個符合**即顯示。空＝沒有篩選。 */
data class HomeFilter(val places: Set<String> = emptySet(), val tags: Set<String> = emptySet()) {
    val isEmpty: Boolean get() = places.isEmpty() && tags.isEmpty()
    val size: Int get() = places.size + tags.size
}

/**
 * 篩選抽屜開著時的草稿：按【套用】才變成 [HomeFilter]，關掉抽屜就丟掉（設計決議 3）。
 * `query` 的 key：true＝地點區、false＝標籤區。
 */
data class FilterDraft(
    val places: Set<String>,
    val tags: Set<String>,
    val query: Map<Boolean, String> = mapOf(true to "", false to ""),
) {
    fun isSelected(option: FilterOption) = if (option.isPlace) option.name in places else option.name in tags
}

/** 抽屜選單每一區要列哪些選項（純函式，畫面與測試共用）。清單只畫看得到的列，候選再多也全部列出 */
object FilterLists {
    /** 已勾選但不在候選裡的（例如不在目前時間範圍內）排最前面，不會被偷偷取消；搜尋字比對名稱與別名 */
    fun visible(options: List<FilterOption>, isPlace: Boolean, draft: FilterDraft): List<FilterOption> {
        val pool = options.filter { it.isPlace == isPlace }
        val selected = if (isPlace) draft.places else draft.tags
        val missing = (selected - pool.map { it.name }.toSet()).sorted()
            .map { FilterOption(it, isPlace, emptyList()) }
        val query = draft.query[isPlace].orEmpty().trim()
        if (query.isEmpty()) return missing + pool
        return (missing + pool).filter { o ->
            o.name.contains(query, ignoreCase = true) || o.aliases.any { it.contains(query, ignoreCase = true) }
        }
    }
}

/** 首頁月份小膠囊點下去＝只篩這一個（[HomeViewModel.applySingle]）。別名在這裡用不到，留空。 */
fun MonthFacet.toFilterOption(): FilterOption = FilterOption(name, isPlace, emptyList())

/**
 * 篩選抽屜候選的讀取狀態。讀取中不能說「這段時間沒有地點」（其實是還沒讀到）；
 * 失敗只標在抽屜上、抽屜自己有【重試】，不變成首頁的錯誤列。
 */
enum class FilterOptionsStatus { LOADING, READY, FAILED }

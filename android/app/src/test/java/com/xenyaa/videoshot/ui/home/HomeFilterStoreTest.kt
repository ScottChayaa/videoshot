package com.xenyaa.videoshot.ui.home

import com.xenyaa.videoshot.ui.common.paginateChips
import com.xenyaa.videoshot.data.repo.model.FilterOption
import com.xenyaa.videoshot.data.repo.model.MonthFacet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFilterStoreTest {

    private fun place(name: String, vararg aliases: String) = FilterOption(name, true, aliases.toList())
    private fun tag(name: String, vararg aliases: String) = FilterOption(name, false, aliases.toList())
    private fun draft(
        places: Set<String> = emptySet(),
        tags: Set<String> = emptySet(),
        query: Map<Boolean, String> = mapOf(true to "", false to ""),
    ) = FilterDraft(places, tags, query)

    @Test
    fun HomeFilter的isEmpty與size() {
        assertTrue(HomeFilter().isEmpty)
        assertEquals(0, HomeFilter().size)
        val f = HomeFilter(setOf("a", "b"), setOf("c"))
        assertFalse(f.isEmpty)
        assertEquals(3, f.size)
    }

    @Test
    fun 超過100個候選全部列出() {
        val options = (1..150).map { place("地點$it") } + (1..5).map { tag("標籤$it") }
        val shown = FilterLists.visible(options, isPlace = true, draft = draft())
        assertEquals(150, shown.size)
        assertEquals("地點1", shown.first().name)
        assertTrue(shown.all { it.isPlace })
    }

    @Test
    fun 已勾選但不在候選裡的補在最前面() {
        val options = listOf(place("礁溪"), place("宜蘭"))
        val shown = FilterLists.visible(options, isPlace = true, draft = draft(places = setOf("墾丁")))
        assertEquals(listOf("墾丁", "礁溪", "宜蘭"), shown.map { it.name })
        assertEquals(FilterOption("墾丁", true, emptyList()), shown.first())
    }

    @Test
    fun 已勾選且在候選裡的維持原本位置() {
        val options = listOf(place("礁溪"), place("宜蘭"), place("墾丁"))
        val shown = FilterLists.visible(options, isPlace = true, draft = draft(places = setOf("墾丁")))
        assertEquals(listOf("礁溪", "宜蘭", "墾丁"), shown.map { it.name })
    }

    @Test
    fun 搜尋字比對名稱或別名_不分大小寫() {
        val options = (1..60).map { place("礁溪$it") } +
            place("溫泉鄉", "礁溪") + place("Taipei", "台北") + place("其他")
        val byName = FilterLists.visible(options, true, draft(query = mapOf(true to "礁溪", false to "")))
        assertEquals(61, byName.size)
        assertTrue(byName.any { it.name == "溫泉鄉" })

        val byCase = FilterLists.visible(options, true, draft(query = mapOf(true to "TAIP", false to "")))
        assertEquals(listOf("Taipei"), byCase.map { it.name })
    }

    @Test
    fun 搜尋字前後空白去掉_只有空白等於沒搜尋() {
        val options = listOf(place("礁溪"), place("宜蘭"))
        assertEquals(listOf("礁溪"), FilterLists.visible(options, true, draft(query = mapOf(true to " 礁 ", false to ""))).map { it.name })
        assertEquals(2, FilterLists.visible(options, true, draft(query = mapOf(true to "   ", false to ""))).size)
    }

    // ---- 分頁 ----

    @Test
    fun 依寬度排列_排不下就換列() {
        // 寬 100、間距 10：30+10+30+10+30=110 放不下第三顆
        val pages = paginateChips(listOf(30, 30, 30, 30), maxWidth = 100, gap = 10, rowsPerPage = 4)
        assertEquals(listOf(listOf(listOf(0, 1), listOf(2, 3))), pages)
    }

    @Test
    fun 剛好塞滿一列不換列() {
        val pages = paginateChips(listOf(30, 30, 20), maxWidth = 100, gap = 10, rowsPerPage = 4)
        assertEquals(listOf(listOf(listOf(0, 1, 2))), pages)
    }

    @Test
    fun 每頁最多幾列_多的換頁() {
        val pages = paginateChips(List(9) { 80 }, maxWidth = 100, gap = 10, rowsPerPage = 4)
        assertEquals(3, pages.size)
        assertEquals(listOf(4, 4, 1), pages.map { it.size })
        assertEquals(listOf(8), pages.last().single())
    }

    @Test
    fun 比整列還寬的自己佔一列() {
        val pages = paginateChips(listOf(30, 150, 30), maxWidth = 100, gap = 10, rowsPerPage = 4)
        assertEquals(listOf(listOf(listOf(0), listOf(1), listOf(2))), pages)
    }

    @Test
    fun 沒有東西時沒有頁() {
        assertEquals(emptyList<List<List<Int>>>(), paginateChips(emptyList(), 100, 10, 4))
    }

    @Test
    fun 地點區與標籤區各看各的() {
        val options = listOf(place("礁溪"), tag("溫泉"), place("宜蘭"), tag("夜市"))
        assertEquals(listOf("礁溪", "宜蘭"), FilterLists.visible(options, true, draft()).map { it.name })
        assertEquals(listOf("溫泉", "夜市"), FilterLists.visible(options, false, draft()).map { it.name })
    }

    @Test
    fun 月份標籤轉成篩選候選() {
        val p = MonthFacet("礁溪", "place", 3).toFilterOption()
        assertEquals(FilterOption("礁溪", true, emptyList()), p)
        val t = MonthFacet("小黑", "tag", 2).toFilterOption()
        assertEquals(FilterOption("小黑", false, emptyList()), t)
    }
}

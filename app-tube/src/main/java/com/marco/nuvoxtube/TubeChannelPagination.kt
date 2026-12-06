package com.marco.nuvoxtube

import org.schabi.newpipe.extractor.Page

internal data class TubeChannelPagination(
    val items: List<TubeChannelItem> = emptyList(),
    val nextPage: Page? = null,
    private val consumed: Set<List<Any?>> = emptySet()
) {
    fun append(page: TubeChannelPage): TubeChannelPagination {
        val requested = nextPage
        val visited = if (requested != null) consumed + setOf(requested.key()) else consumed
        return TubeChannelPagination(
            items = (items + page.items).distinctBy { it.id },
            nextPage = page.nextPage?.takeUnless { it.key() in visited },
            consumed = visited
        )
    }

    private fun Page.key(): List<Any?> = listOf(url, id, ids, body?.toList())
}

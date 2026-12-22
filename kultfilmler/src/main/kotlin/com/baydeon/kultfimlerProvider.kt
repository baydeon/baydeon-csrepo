package com.baydeon

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import java.net.URLEncoder

class KultfilmlerProvider : MainAPI() {
    override var mainUrl = "https://kultfilmler.net"
    override var name = "kultfilmler"
    override var lang = "tr"
    override val supportedTypes = setOf(TvType.Movie)
    override val hasMainPage = true
    override val mainPage = mainPageOf(
        "$mainUrl/filmler/" to "Filmler",
        "$mainUrl/category/aksiyon-filmleri-izle/" to "Aksiyon",
        "$mainUrl/category/animasyon-filmleri-izle/" to "Animasyon",
        "$mainUrl/category/belgesel-filmleri-izle/" to "Belgesel",
        "$mainUrl/category/dram-filmleri-izle/" to "Dram",
        "$mainUrl/category/komedi-filmleri-izle/" to "Komedi",
        "$mainUrl/category/korku-filmleri-izle/" to "Korku",
        "$mainUrl/category/romantik-filmleri-izle/" to "Romantik",
        "$mainUrl/category/savas-filmleri-izle/" to "Savaş",
        "$mainUrl/category/tarih-filmleri-izle/" to "Tarih",
        "$mainUrl/category/western-filmleri-izle/" to "Western",
    )

    data class Wiki(val label: String? = null)
    data class WikiResult(val search: List<Wiki> = emptyList())

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private suspend fun parseCards(url: String): List<SearchResponse> {
        val doc = app.get(url).document
        return doc.select("a[href]").mapNotNull { el ->
            val href = el.attr("abs:href")
            val img = el.selectFirst("img") ?: return@mapNotNull null
            if (!href.startsWith(mainUrl) || href == "$mainUrl/") return@mapNotNull null
            val title = img.attr("alt").ifBlank { el.text() }.trim()
            if (title.isBlank()) return@mapNotNull null
            val poster = img.attr("abs:src").ifBlank { img.attr("abs:data-src") }
            newMovieSearchResponse(title, href, TvType.Movie) {
                posterUrl = poster
            }
        }.distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val target = if (page <= 1) request.data else "${request.data.trimEnd('/')}/page/$page/"
        return newHomePageResponse(request.name, parseCards(target))
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val wikiUrl = "https://www.wikidata.org/w/api.php?action=wbsearchentities" +
            "&search=${encode(query)}&language=tr&uselang=en&type=item&limit=5&format=json"
        val altTerms = app.get(wikiUrl).parsedSafe<WikiResult>()?.search?.mapNotNull { it.label }.orEmpty()
        val queries = (listOf(query) + altTerms).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(4)
        return queries.flatMap { q ->
            parseCards("$mainUrl/?s=${encode(q)}")
        }.distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse? {
        val doc = app.get(url).document
        val title = doc.selectFirst("h1")?.text()?.trim() ?: return null
        val poster = doc.selectFirst(".poster img")?.attr("abs:src")
        val plot = doc.selectFirst(".lower, .desc, p")?.text()?.trim()
        return newMovieLoadResponse(title, url, TvType.Movie, url) {
            posterUrl = poster
            this.plot = plot
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val headers = mapOf(
            "Referer" to "$mainUrl/",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        )
        val res = app.get(data, headers = headers)
        val doc = res.document
        val html = res.text

        val iframeUrls = doc.select("iframe[src], iframe[data-src]")
            .map { it.attr("abs:src").ifBlank { it.attr("abs:data-src") } }
            .filter { it.isNotBlank() }
            .distinct()

        for (src in iframeUrls) {
            loadExtractor(src, data, subtitleCallback, callback)
        }

        val m3u8Matches = Regex("""https?://[^\s"'<>\\]+(?:\.m3u8|master\.txt)[^\s"'<>\\]*""")
            .findAll(html)
            .map { it.value.replace("\\/", "/") }
            .distinct()

        for (streamUrl in m3u8Matches) {
            M3u8Helper.generateM3u8(
                name = this.name,
                url = streamUrl,
                referer = "$mainUrl/",
                headers = headers
            ).forEach(callback)
        }

        val playerMatches = Regex("""https?://vidpapi\.xyz/[^\s"'<>\\]+""")
            .findAll(html)
            .map { it.value.replace("\\/", "/") }
            .distinct()

        for (playerUrl in playerMatches) {
            loadExtractor(playerUrl, data, subtitleCallback, callback)
        }

        return iframeUrls.isNotEmpty() || m3u8Matches.any() || playerMatches.any()
    }

        }
        return false
    }
}

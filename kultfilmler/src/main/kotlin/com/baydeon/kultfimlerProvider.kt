package com.baydeon

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import java.net.URLEncoder

class kultfimlerProvider : MainAPI() {
    override var mainUrl = "https://kultfilmler.net"
    override var name = "kultfilmler"
    override var lang = "tr"
    override val supportedTypes = setOf(TvType.Movie)
    override val hasMainPage = true
    override val mainPage = mainPageOf(
        "aksiyon-filmleri-izle" to "Aksiyon",
        "animasyon-filmleri-izle" to "Animasyon",
        "belgesel-izle" to "Belgesel",
        "bilim-kurgu-filmleri-izle" to "Bilim Kurgu",
        "dram-filmleri-izle" to "Dram",
        "komedi-filmleri-izle" to "Komedi",
        "korku-filmleri-izle" to "Korku",
        "romantik-filmleri-izle" to "Romantik",
        "savas-filmleri-izle" to "Savaş",
        "tarih-filmleri-izle" to "Tarih",
        "western-filmleri-izle" to "Western",
       
    )

    data class Doc(val identifier: String, val title: String? = null)
    data class Docs(val docs: List<Doc>)
    data class SearchResult(val response: Docs)
    data class ArchiveFile(val name: String)
    data class Meta(val title: String? = null)
    data class Item(val metadata: Meta, val files: List<ArchiveFile>)
    data class Wiki(val label: String? = null)
    data class WikiResult(val search: List<Wiki> = emptyList())

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private suspend fun find(query: String, page: Int): List<SearchResponse> {
        val url = "$mainUrl/advancedsearch.php?q=${encode(query)}" +
            "&fl[]=identifier&fl[]=title&sort[]=downloads+desc&rows=30&page=$page&output=json"
        val docs = app.get(url).parsedSafe<SearchResult>()?.response?.docs ?: emptyList()
        return docs.map { doc ->
            newMovieSearchResponse(doc.title ?: doc.identifier, "$mainUrl/details/${doc.identifier}", TvType.Movie) {
                posterUrl = "$mainUrl/services/img/${doc.identifier}"
            }
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        return newHomePageResponse(request.name, find("collection:${request.data} AND mediatype:movies", page))
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities" +
            "&search=${encode(query)}&language=tr&uselang=en&type=item&limit=5&format=json"
        val english = app.get(url).parsedSafe<WikiResult>()?.search?.mapNotNull { it.label }.orEmpty()
        val names = (listOf(query) + english).map { it.replace("\"", "") }.distinct().take(4)
        return names.flatMap {
            find("title:(\"$it\") AND collection:feature_films AND mediatype:movies", 1)
        }.distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse? {
        val id = url.substringAfterLast("/")
        val item = app.get("$mainUrl/metadata/$id").parsedSafe<Item>() ?: return null
        return newMovieLoadResponse(item.metadata.title ?: id, url, TvType.Movie, id) {
            posterUrl = "$mainUrl/services/img/$id"
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val item = app.get("$mainUrl/metadata/$data").parsedSafe<Item>() ?: return false
        val videos = item.files.filter { it.name.endsWith(".mp4", ignoreCase = true) }
        videos.forEach { file ->
            val path = file.name.split("/").joinToString("/") { encode(it) }
            callback(newExtractorLink(name, file.name, "$mainUrl/download/$data/$path", ExtractorLinkType.VIDEO))
        }
      item.files.filter { it.name.endsWith(".srt", true) || it.name.endsWith(".vtt", true) }
            .forEach { file ->
                val path = file.name.split("/").joinToString("/") { encode(it) }
                subtitleCallback(newSubtitleFile(file.name, "$mainUrl/download/$data/$path"))
            }
        return videos.isNotEmpty()
    }
}

package ru.fourlov.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import ru.fourlov.app.model.Listing
import java.util.concurrent.TimeUnit

data class ListingsPage(val items: List<Listing>, val totalCount: Int)

class ListingsRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun loadListings(): Result<ListingsPage> = withContext(Dispatchers.IO) {
        runCatching {
            val result = mutableListOf<Listing>()
            var offset = 0
            var total = Int.MAX_VALUE
            do {
                val url = ApiConfig.BASE_URL + "api/listings.php?limit=50&offset=$offset"
                val batch = requestJson(url)
                if (batch.has("success") && !batch.optBoolean("success")) {
                    error(batch.optString("error").ifBlank { "Не удалось получить объявления" })
                }
                val rows = batch.optJSONArray("data")
                    ?: batch.optJSONArray("items")
                    ?: error(batch.optString("error").ifBlank { "Сервер вернул неизвестный формат списка" })
                for (i in 0 until rows.length()) {
                    rows.optJSONObject(i)?.let { result += parseListing(it, false) }
                }
                total = batch.optInt("total_count", result.size)
                val hasMore = batch.optBoolean("has_more", false)
                offset += rows.length()
                if (!hasMore || rows.length() == 0) break
            } while (offset < total && offset < 5000)
            ListingsPage(result, total)
        }
    }

    suspend fun loadListing(id: String): Result<Listing> = withContext(Dispatchers.IO) {
        runCatching {
            require(id.toLongOrNull() != null) { "Некорректный номер объявления" }
            val root = requestJson(ApiConfig.BASE_URL + "api/listings.php?id=$id")
            if (root.has("success") && !root.optBoolean("success")) {
                error(
                    when (root.optInt("code", 0)) {
                        404 -> "Объявление не найдено"
                        else -> root.optString("error").ifBlank { "Не удалось открыть объявление" }
                    }
                )
            }
            val item = root.optJSONObject("data")
                ?: root.optJSONObject("listing")
                ?: if (root.has("id")) root else error("Сервер не вернул карточку объявления")
            parseListing(item, true)
        }
    }

    private fun requestJson(url: String): JSONObject {
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { "Сервер ответил: HTTP ${response.code}" }
            require(body.isNotBlank()) { "Сервер вернул пустой ответ" }
            JSONObject(body)
        }
    }

    private fun parseListing(item: JSONObject, detailed: Boolean): Listing {
        val photos = mutableListOf<String>()
        val photoArray = item.optJSONArray("photos") ?: item.optJSONArray("images")
        if (photoArray != null) {
            for (p in 0 until photoArray.length()) {
                val value = photoArray.opt(p)
                val path = when (value) {
                    is JSONObject -> value.optString("file_path").ifBlank { value.optString("url") }
                    is String -> value
                    else -> ""
                }
                if (path.isNotBlank()) photos += absoluteUrl(path)
            }
        }
        val countryCode = item.optString("country_code").ifBlank { item.optString("country") }
        val country = when (countryCode.uppercase()) {
            "RU" -> "Россия"
            "BY" -> "Беларусь"
            else -> countryCode
        }
        return Listing(
            id = item.optString("id"),
            title = item.optString("title").ifBlank { "Объявление" },
            description = item.optString("description"),
            city = item.optString("city"),
            country = country,
            categoryName = item.optString("category_name"),
            subcategoryName = item.optString("subcategory_name"),
            categorySlug = item.optString("category_slug"),
            publishedAt = item.optString("published_at").ifBlank { item.optString("created_at") },
            photos = photos,
            contactName = if (detailed) item.optString("contact_name") else "",
            contactMethod = if (detailed) item.optString("contact_method") else "",
            contactValue = if (detailed) item.optString("contact_value") else ""
        )
    }

    private fun absoluteUrl(path: String): String =
        if (path.startsWith("http://") || path.startsWith("https://")) path
        else ApiConfig.BASE_URL.trimEnd('/') + "/" + path.trimStart('/')
}

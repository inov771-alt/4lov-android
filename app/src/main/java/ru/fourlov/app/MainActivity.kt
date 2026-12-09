package ru.fourlov.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.content.ActivityNotFoundException
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import ru.fourlov.app.data.ListingsRepository
import ru.fourlov.app.model.Category
import ru.fourlov.app.model.Listing
import ru.fourlov.app.model.categories
import ru.fourlov.app.ui.theme.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FourLovTheme { FourLovApp() } }
    }
}

private enum class Tab { HOME, SEARCH, PUBLISH }

@Composable
private fun FourLovApp() {
    val context = LocalContext.current
    val repository = remember { ListingsRepository() }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(Tab.HOME) }
    var listings by remember { mutableStateOf<List<Listing>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("Все") }
    var selectedCategory by remember { mutableStateOf<Category?>(null) }
    var selectedSubcategory by remember { mutableStateOf<String?>(null) }
    var selectedListing by remember { mutableStateOf<Listing?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            repository.loadListings().onSuccess {
                listings = it.items
                total = it.totalCount
            }.onFailure { error = it.message ?: "Не удалось загрузить объявления" }
            loading = false
        }
    }
    fun openListing(item: Listing) {
        selectedListing = item
        detailLoading = true
        detailError = null
        scope.launch {
            repository.loadListing(item.id).onSuccess { selectedListing = it }
                .onFailure { detailError = it.message ?: "Не удалось открыть объявление" }
            detailLoading = false
        }
    }
    fun openWeb(path: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://4lov.ru/$path")))
        }
    }

    LaunchedEffect(Unit) { refresh() }
    BackHandler(enabled = selectedListing != null) { selectedListing = null }

    Scaffold(
        containerColor = Background,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().background(SurfaceWhite).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedListing != null) {
                    IconButton(onClick = { selectedListing = null }) { Icon(Icons.Default.ArrowBack, "Назад") }
                } else {
                    Column {
                        Text("4♡", color = GreenDark, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 30.sp)
                        Text("ForLove", color = TextSecondary, fontSize = 10.sp, letterSpacing = 2.sp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        selectedListing?.title ?: when (tab) {
                            Tab.HOME -> "Добро начинается здесь"
                            Tab.SEARCH -> "Найти нужное"
                            Tab.PUBLISH -> "Поделиться добром"
                        },
                        color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (selectedListing == null && tab == Tab.HOME) {
                        Text("Вещи, помощь и добрые встречи", color = TextSecondary, fontSize = 11.sp)
                    }
                }
                if (selectedListing == null) {
                    IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, "Обновить", tint = GreenDark) }
                }
            }
        },
        bottomBar = {
            if (selectedListing == null) NavigationBar(containerColor = SurfaceWhite) {
                NavigationBarItem(tab == Tab.HOME, { tab = Tab.HOME }, icon = { Text("⌂", fontSize = 22.sp) }, label = { Text("Главная") })
                NavigationBarItem(tab == Tab.SEARCH, { tab = Tab.SEARCH }, icon = { Icon(Icons.Default.Search, null) }, label = { Text("Поиск") })
                NavigationBarItem(tab == Tab.PUBLISH, { tab = Tab.PUBLISH }, icon = { Icon(Icons.Default.Add, null) }, label = { Text("Разместить") })
            }
        }
    ) { padding ->
        if (selectedListing != null) {
            ListingDetail(
                Modifier.padding(padding), selectedListing!!, detailLoading, detailError,
                onRetry = { openListing(selectedListing!!) },
                onContact = { method, value -> launchContact(context, method, value) },
                onOpenSite = { openWeb("listing.php?id=${selectedListing!!.id}") }
            )
        } else when (tab) {
            Tab.HOME -> HomeFeed(
                Modifier.padding(padding), listings, total, loading, error,
                onOpen = { openListing(it) }, onCategory = { selectedCategory = it; selectedSubcategory = null; tab = Tab.SEARCH; search = "" },
                onRefresh = { refresh() }
            )
            Tab.SEARCH -> SearchFeed(
                Modifier.padding(padding), listings, search, { search = it }, country, { country = it },
                selectedCategory, { selectedCategory = it; selectedSubcategory = null }, selectedSubcategory, { selectedSubcategory = it }, loading, error, onOpen = { openListing(it) },
                onRefresh = { refresh() }
            )
            Tab.PUBLISH -> PublishScreen(Modifier.padding(padding))
        }
    }
}

@Composable
private fun HomeFeed(
    modifier: Modifier, listings: List<Listing>, total: Int, loading: Boolean, error: String?,
    onOpen: (Listing) -> Unit, onCategory: (Category) -> Unit, onRefresh: () -> Unit
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(GreenDark).padding(20.dp)) {
                Text("4♡", color = SurfaceWhite, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold)
                Text("Вместе делиться проще.", color = SurfaceWhite, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("Отдавайте то, что может пригодиться. Находите помощь и людей рядом.", color = SurfaceWhite.copy(alpha = .88f), fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        item { Text("Что ищем сегодня?", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold) }
        items(categories) { category -> CategoryTile(category) { onCategory(category) } }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Свежие объявления", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("Опубликовано: $total", color = TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = onRefresh) { Text("Обновить", color = GreenDark) }
            }
        }
        when {
            loading && listings.isEmpty() -> item { LoadingPanel() }
            error != null && listings.isEmpty() -> item { ErrorPanel(error, onRefresh) }
            listings.isEmpty() -> item { EmptyPanel() }
            else -> items(listings.take(40), key = { it.id }) { ListingCard(it, onOpen) }
        }
    }
}

@Composable
private fun SearchFeed(
    modifier: Modifier, listings: List<Listing>, query: String, onQuery: (String) -> Unit,
    country: String, onCountry: (String) -> Unit, category: Category?, onCategory: (Category?) -> Unit,
    subcategory: String?, onSubcategory: (String?) -> Unit,
    loading: Boolean, error: String?, onOpen: (Listing) -> Unit, onRefresh: () -> Unit
) {
    val subcategories = remember(listings, category) {
        listings.filter { item -> category == null || item.categorySlug.equals(category.slug, true) || item.categoryName.contains(category.title, true) }
            .map { it.subcategoryName }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(listings, query, country, category, subcategory) {
        listings.filter { item ->
            val q = query.trim()
            val textMatch = q.isBlank() || listOf(item.title, item.description, item.city, item.categoryName, item.subcategoryName).any { it.contains(q, true) }
            val countryMatch = country == "Все" || item.country == country
            val categoryMatch = category == null || item.categorySlug.equals(category.slug, true) ||
                item.categoryName.contains(category.title, true)
            val subcategoryMatch = subcategory == null || item.subcategoryName.equals(subcategory, true)
            textMatch && countryMatch && categoryMatch && subcategoryMatch
        }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Поиск объявлений", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = TextPrimary) }
        item {
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), placeholder = { Text("Например, детская коляска") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
        }
        item { Text("Страна", color = TextPrimary, fontWeight = FontWeight.SemiBold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("Все", "Россия", "Беларусь").forEach { value ->
                    FilterChip(country == value, { onCountry(value) }, label = { Text(value) })
                }
            }
        }
        item { Text("Раздел", color = TextPrimary, fontWeight = FontWeight.SemiBold) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FilterChip(category == null, { onCategory(null) }, label = { Text("Все разделы") })
                categories.forEach { c ->
                    FilterChip(category == c, { onCategory(if (category == c) null else c) }, label = { Text("${c.symbol}  ${c.title}") })
                }
            }
        }
        if (category != null && subcategories.isNotEmpty()) {
            item { Text("Подраздел", color = TextPrimary, fontWeight = FontWeight.SemiBold) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    FilterChip(subcategory == null, { onSubcategory(null) }, label = { Text("Все подразделы") })
                    subcategories.forEach { value ->
                        FilterChip(subcategory == value, { onSubcategory(if (subcategory == value) null else value) }, label = { Text(value) })
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Найдено: ${filtered.size}", Modifier.weight(1f), color = TextSecondary)
                TextButton(onClick = onRefresh) { Text("Обновить") }
            }
        }
        if (loading && listings.isEmpty()) item { LoadingPanel() }
        else if (error != null && listings.isEmpty()) item { ErrorPanel(error, onRefresh) }
        else if (filtered.isEmpty()) item { EmptyPanel("Ничего не найдено", "Попробуйте изменить запрос или фильтры.") }
        else items(filtered, key = { "search-${it.id}" }) { ListingCard(it, onOpen) }
    }
}

@Composable
private fun CategoryTile(category: Category, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(SurfaceWhite).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Background), contentAlignment = Alignment.Center) {
            Text(category.symbol, fontSize = 22.sp)
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(category.title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(category.subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Text("›", color = Green, fontSize = 26.sp)
    }
}

@Composable
private fun ListingCard(item: Listing, onOpen: (Listing) -> Unit) {
    var selectedPhoto by remember(item.id) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SurfaceWhite)
        .clickable { onOpen(item) }.padding(12.dp)) {
        if (item.photos.isNotEmpty()) {
            val photoIndex = selectedPhoto.coerceIn(0, item.photos.lastIndex)
            AsyncImage(item.photos[photoIndex], item.title, Modifier.fillMaxWidth().height(185.dp).clip(RoundedCornerShape(13.dp)), contentScale = ContentScale.Crop)
            if (item.photos.size > 1) {
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    item.photos.take(10).forEachIndexed { index, photo ->
                        AsyncImage(photo, "Фото ${index + 1}", Modifier.size(width = 54.dp, height = 42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedPhoto = index }
                            .then(if (index == photoIndex) Modifier.background(GreenPale) else Modifier),
                            contentScale = ContentScale.Crop)
                    }
                }
                Text("Фото ${photoIndex + 1} из ${item.photos.size}", color = TextSecondary, fontSize = 10.sp)
            }
            Spacer(Modifier.height(9.dp))
        } else {
            Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(13.dp)).background(Background), contentAlignment = Alignment.Center) {
                Text("4♡", color = Green.copy(alpha = .45f), fontSize = 32.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (item.categoryPath.isNotBlank()) Text(item.categoryPath, color = GreenDark, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(item.title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.description.isNotBlank()) Text(item.description, color = TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.location.isNotBlank()) Text("⌖  ${item.location}", color = TextSecondary, fontSize = 12.sp)
        Text("Подробнее  ›", color = GreenDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun ListingDetail(
    modifier: Modifier, item: Listing, loading: Boolean, error: String?,
    onRetry: () -> Unit, onContact: (String, String) -> Unit, onOpenSite: () -> Unit
) {
    var selectedPhoto by remember(item.id) { mutableIntStateOf(0) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (item.photos.isNotEmpty()) {
            item {
                val photoIndex = selectedPhoto.coerceIn(0, item.photos.lastIndex)
                AsyncImage(item.photos[photoIndex], item.title, Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop)
                if (item.photos.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item.photos.take(10).forEachIndexed { index, photo ->
                            AsyncImage(photo, "Фото ${index + 1}", Modifier.size(68.dp, 56.dp)
                                .clip(RoundedCornerShape(9.dp)).clickable { selectedPhoto = index },
                                contentScale = ContentScale.Crop)
                        }
                    }
                    Text("Выбрано фото ${photoIndex + 1} из ${item.photos.size}", color = TextSecondary, fontSize = 11.sp)
                }
            }
        }
        item {
            if (item.categoryPath.isNotBlank()) Text(item.categoryPath, color = GreenDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(item.title, color = TextPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            if (item.location.isNotBlank()) Text("⌖  ${item.location}", color = TextSecondary, fontSize = 13.sp)
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SurfaceWhite).padding(16.dp)) {
                Text("Описание", fontSize = 16.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(7.dp))
                Text(item.description.ifBlank { "Автор не добавил описание." }, color = TextPrimary, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
        if (loading) item { LoadingPanel() }
        if (error != null) item { ErrorPanel(error, onRetry) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SurfaceWhite).padding(16.dp)) {
                Text("Связаться с автором", fontSize = 16.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                if (item.contactName.isNotBlank()) Text(item.contactName, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                if (item.contactValue.isNotBlank()) {
                    Button(onClick = { onContact(item.contactMethod, item.contactValue) },
                        colors = ButtonDefaults.buttonColors(containerColor = GreenDark), modifier = Modifier.fillMaxWidth()) {
                        Text(contactLabel(item.contactMethod))
                    }
                } else Text("Контакт загружается…", color = TextSecondary, fontSize = 13.sp)
            }
        }
        item {
            OutlinedButton(onClick = onOpenSite, modifier = Modifier.fillMaxWidth()) {
                Text("Открыть объявление на 4lov.ru")
            }
        }
    }
}

@Composable
private fun PublishScreen(modifier: Modifier) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageLoading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var fileCallback by remember { mutableStateOf<android.webkit.ValueCallback<Array<Uri>>?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = fileCallback
        fileCallback = null
        if (callback != null) {
            val selected = if (result.resultCode == android.app.Activity.RESULT_OK) {
                val data = result.data
                val fromClip = data?.clipData?.let { clip ->
                    (0 until clip.itemCount).mapNotNull { index -> clip.getItemAt(index).uri }
                }.orEmpty()
                val fromData = data?.data?.let { listOf(it) }.orEmpty()
                (fromClip + fromData).distinct().take(10).toTypedArray()
            } else null
            callback.onReceiveValue(selected?.takeIf { it.isNotEmpty() })
        }
    }

    BackHandler(enabled = webView?.canGoBack() == true) {
        webView?.goBack()
    }

    Column(modifier.fillMaxSize()) {
        if (pageLoading) LinearProgressIndicator(
            Modifier.fillMaxWidth(),
            color = Green,
            trackColor = Background
        )
        pageError?.let { message ->
            Column(Modifier.fillMaxWidth().background(SurfaceWhite).padding(12.dp)) {
                Text("Не удалось открыть форму", color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(message, color = TextSecondary, fontSize = 12.sp)
                TextButton(onClick = {
                    pageError = null
                    webView?.reload()
                }) { Text("Повторить") }
            }
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    webView = this
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            pageLoading = newProgress < 100
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            callback: android.webkit.ValueCallback<Array<Uri>>?,
                            params: FileChooserParams?
                        ): Boolean {
                            fileCallback?.onReceiveValue(null)
                            fileCallback = callback
                            return try {
                                // Use the Android document picker explicitly: some vendor gallery
                                // apps return several images only through ClipData, not parseResult().
                                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                    type = "image/*"
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                filePicker.launch(intent)
                                true
                            } catch (_: ActivityNotFoundException) {
                                fileCallback = null
                                callback?.onReceiveValue(null)
                                false
                            }
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            pageLoading = true
                            pageError = null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            pageLoading = false
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: android.webkit.WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                pageLoading = false
                                pageError = error?.description?.toString() ?: "Проверьте подключение к интернету."
                            }
                        }

                        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                            handler?.cancel()
                            pageLoading = false
                            pageError = "Не удалось безопасно установить соединение с 4lov.ru."
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val uri = request?.url ?: return false
                            if (uri.scheme == "https" && uri.host == "4lov.ru") return false
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }
                            return true
                        }
                    }
                    loadUrl("https://4lov.ru/create.php")
                }
            },
            update = { webView = it }
        )
    }
}

@Composable
private fun LoadingPanel() {
    Box(Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Green)
    }
}

@Composable
private fun ErrorPanel(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceWhite).padding(16.dp)) {
        Text("Не удалось загрузить данные", color = TextPrimary, fontWeight = FontWeight.Bold)
        Text(message, color = TextSecondary, fontSize = 13.sp)
        TextButton(onClick = onRetry) { Text("Повторить") }
    }
}

@Composable
private fun EmptyPanel(title: String = "Пока нет объявлений", message: String = "Здесь появятся новые добрые истории.") {
    Column(Modifier.fillMaxWidth().padding(25.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("4♡", color = Green, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Text(title, color = TextPrimary, fontWeight = FontWeight.Bold)
        Text(message, color = TextSecondary, fontSize = 13.sp)
    }
}

private fun contactLabel(method: String): String = when (method.lowercase()) {
    "phone" -> "Позвонить автору"
    "email" -> "Написать на почту"
    "telegram" -> "Открыть Telegram"
    "vk" -> "Открыть ВКонтакте"
    "max" -> "Открыть MAX"
    else -> "Открыть контакт"
}

private fun launchContact(context: android.content.Context, method: String, value: String) {
    val raw = value.trim()
    val webUrl = when (method.lowercase()) {
        "telegram" -> when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.startsWith("@") -> "https://t.me/${raw.removePrefix("@")}"
            else -> "https://t.me/${raw.removePrefix("t.me/")}"
        }
        "vk" -> if (raw.startsWith("http")) raw else "https://${raw.removePrefix("@").let { if (it.startsWith("vk.com/") || it.startsWith("vk.ru/")) it else "vk.ru/$it" }}"
        "max" -> if (raw.startsWith("http")) raw else "https://max.ru/$raw"
        else -> if (raw.startsWith("http")) raw else "https://$raw"
    }
    val intent = when (method.lowercase()) {
        "phone" -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(raw)))
        "email" -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$raw"))
        else -> Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
    }
    runCatching { context.startActivity(intent) }
}

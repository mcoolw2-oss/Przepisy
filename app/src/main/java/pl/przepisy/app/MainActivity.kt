package pl.przepisy.app

import android.content.Context
import android.content.ClipData
import androidx.core.content.FileProvider
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import android.content.Intent
import android.view.WindowManager
import android.util.AtomicFile
import android.widget.Toast
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.PI

private val LocalAmoled = compositionLocalOf { false }
private val Bg: Color
    @Composable get() = if (LocalAmoled.current) Color.Black else Color(0xFF151517)
private val Panel: Color
    @Composable get() = if (LocalAmoled.current) Color(0xFF151515) else Color(0xFF242426)
private val Accent = Color(0xFFFFAA57)
private val White = Color(0xFFF6F4F2)
private val Muted = Color(0xFFA6A4A5)
private val Border = Color(0xFF3A3A3D)
private val categories = listOf("Ciasta i desery", "Torty", "Dania główne", "Przekąski", "Śniadania", "Zupy", "Sałatki")
private val categoryArt = mapOf(
    "Ulubione" to "❤️", "Ciasta i desery" to "🍰", "Torty" to "🎂",
    "Dania główne" to "🍝", "Zupy" to "🍲", "Sałatki" to "🥗", "Przekąski" to "🥨", "Śniadania" to "🍳"
)

data class Recipe(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val photo: String? = null,
    val photos: List<String> = emptyList(),
    val source: String = "",
    val favorite: Boolean = false,
    val adjustedIngredients: List<String> = emptyList(),
    val calculationApplied: Boolean = false
)

data class ImportRequest(val uri: Uri, val token: String = UUID.randomUUID().toString())

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<ImportRequest?>(null)

    @Suppress("DEPRECATION")
    private fun receiveImport(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent?.data
            Intent.ACTION_SEND -> runCatching { intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) }.getOrNull()
                ?: intent?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            else -> null
        }
        val sharedText = if (intent?.action == Intent.ACTION_SEND && uri == null)
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        if (sharedText != null) {
            val link = sharedText.split(Regex("\\s+")).firstOrNull { shareId(it) != null }
            if (link == null) Toast.makeText(this, "Brak linku do udostępnionego przepisu.", Toast.LENGTH_LONG).show()
            incoming = link?.let { ImportRequest(Uri.parse(it)) }
            return
        }
        incoming = uri?.let { ImportRequest(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) receiveImport(intent)
        setContent { RecipeApp(this, incoming) { incoming = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveImport(intent)
    }
}

private fun recipeFile(context: Context) = File(context.filesDir, "recipes.json")

private fun loadRecipes(context: Context): List<Recipe> {
    val file = AtomicFile(recipeFile(context))
    val raw = try {
        file.readFully().toString(Charsets.UTF_8)
    } catch (e: java.io.FileNotFoundException) {
        if (!recipeFile(context).exists()) return emptyList()
        throw e
    }
    val array = JSONArray(raw)
    return (0 until array.length()).map { recipeFromJson(array.getJSONObject(it), context) }
}

private fun saveRecipes(context: Context, recipes: List<Recipe>) {
    val array = JSONArray()
    recipes.forEach { array.put(recipeToJson(it, context, false)) }
    val file = AtomicFile(recipeFile(context))
    val output = file.startWrite()
    try {
        output.write(array.toString().toByteArray(Charsets.UTF_8))
        file.finishWrite(output)
    } catch (e: Exception) {
        file.failWrite(output)
        throw e
    }
}

private fun Recipe.allPhotos() = photos.ifEmpty { listOfNotNull(photo) }.distinct()

private fun removeUnusedPhotos(context: Context, paths: Collection<String>, kept: List<Recipe>, protectedPaths: Collection<String> = emptyList()) {
    val referenced = (kept.flatMap { it.allPhotos() } + protectedPaths).toSet()
    val folder = File(context.filesDir, "recipe_photos").canonicalFile
    paths.distinct().filterNot { it in referenced }.forEach { path ->
        runCatching {
            val file = File(path).canonicalFile
            if (file.parentFile == folder) file.delete()
        }
    }
}

private fun recipeToJson(r: Recipe, context: Context, includePhoto: Boolean): JSONObject = JSONObject().apply {
    put("id", r.id); put("title", r.title); put("category", r.category)
    put("ingredients", JSONArray(r.ingredients)); put("steps", JSONArray(r.steps))
    put("favorite", r.favorite)
    put("calculationApplied", r.calculationApplied)
    put("adjustedIngredients", JSONArray(if (r.calculationApplied) r.adjustedIngredients else emptyList<String>()))
    val allPhotos = r.allPhotos()
    put("photo", if (includePhoto) JSONObject.NULL else allPhotos.firstOrNull() ?: JSONObject.NULL)
    put("photos", JSONArray(if (includePhoto) emptyList<String>() else allPhotos))
    put("source", r.source)
    if (includePhoto) put("photoDataArray", JSONArray().apply {
        allPhotos.forEach { path -> File(path).takeIf { it.exists() }?.let { put(Base64.encodeToString(PhotoNormalizer.normalize(it), Base64.NO_WRAP)) } }
    })
}

private fun jsonLines(value: Any?): List<String> = when (value) {
    is JSONArray -> (0 until value.length()).mapNotNull { value.opt(it) as? String }
    is String -> value.lines()
    else -> emptyList()
}.map { it.trim() }.filter { it.isNotBlank() }

private fun recipeFromJson(
    o: JSONObject,
    context: Context,
    importing: Boolean = false,
    createdPhotos: MutableList<String> = mutableListOf()
): Recipe {
    val photoPaths = mutableListOf<String>()
    if (importing) {
        val encoded = jsonLines(o.opt("photoDataArray")).ifEmpty {
            (o.opt("photoData") as? String)?.takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty()
        }
        encoded.forEach { data ->
            val bytes = Base64.decode(data.substringAfter("base64,", data), Base64.DEFAULT)
            require(bytes.isNotEmpty()) { "Plik zawiera uszkodzone zdjęcie." }
            val dir = File(context.filesDir, "recipe_photos").apply { mkdirs() }
            val file = File(dir, "${UUID.randomUUID()}.jpg")
            createdPhotos.add(file.absolutePath)
            val temp = File.createTempFile("import_photo_", ".tmp", context.cacheDir)
            try {
                temp.writeBytes(bytes)
                file.writeBytes(PhotoNormalizer.normalize(temp))
            } finally { temp.delete() }
            photoPaths.add(file.absolutePath)
        }
    } else {
        photoPaths.addAll(jsonLines(o.opt("photos")).filter { it != "null" && File(it).isFile })
        if (photoPaths.isEmpty()) {
            (o.opt("photo") as? String)?.takeIf { it != "null" && File(it).isFile }?.let(photoPaths::add)
        }
    }
    val title = (o.opt("title") as? String)?.trim().orEmpty()
    val ingredients = jsonLines(o.opt("ingredients"))
    val steps = when (val value = o.opt("steps")) {
        is String -> splitSteps(value)
        else -> jsonLines(value).flatMap(::splitSteps)
    }
    if (importing) {
        require(title.isNotBlank()) { "Brak nazwy przepisu." }
        require((o.opt("ingredients") is JSONArray || o.opt("ingredients") is String)
            && (o.opt("steps") is JSONArray || o.opt("steps") is String)) {
            "Plik nie zawiera prawidłowych danych przepisu."
        }
    }
    return Recipe(
        id = o.optString("id", UUID.randomUUID().toString()),
        title = title.ifBlank { "Bez nazwy" },
        category = o.optString("category", categories.first()).let { if (it in categories) it else categories.first() },
        ingredients = ingredients,
        steps = steps,
        photo = photoPaths.firstOrNull(),
        photos = photoPaths,
        source = (o.opt("source") as? String).orEmpty(),
        favorite = o.optBoolean("favorite", false),
        adjustedIngredients = if (!importing && o.optBoolean("calculationApplied", false)) jsonLines(o.opt("adjustedIngredients")) else emptyList(),
        calculationApplied = !importing && o.optBoolean("calculationApplied", false)
    )
}

private fun importRecipes(raw: String, context: Context): List<Recipe> {
    val root = JSONTokener(raw.trimStart('\uFEFF', ' ', '\n', '\r', '\t')).nextValue()
    val objects = when (root) {
        is JSONArray -> (0 until root.length()).map { root.getJSONObject(it) }
        is JSONObject -> {
            val array = root.optJSONArray("recipes")
            when {
                array != null -> (0 until array.length()).map { array.getJSONObject(it) }
                root.optJSONObject("recipe") != null -> listOf(root.getJSONObject("recipe"))
                root.has("title") -> listOf(root)
                else -> error("Nie rozpoznano formatu pliku .prze.")
            }
        }
        else -> error("Nie rozpoznano formatu pliku .prze.")
    }
    require(objects.isNotEmpty()) { "Plik nie zawiera żadnych przepisów. Wyeksportuj je ponownie z poprawionej wersji aplikacji." }
    val created = mutableListOf<String>()
    return try {
        objects.map { recipeFromJson(it, context, importing = true, createdPhotos = created) }
    } catch (e: Exception) {
        removeUnusedPhotos(context, created, emptyList())
        throw e
    }
}

private fun mergeImported(existing: List<Recipe>, imported: List<Recipe>): List<Recipe> {
    val result = existing.toMutableList()
    imported.forEach { recipe ->
        var name = recipe.title
        if (result.any { it.title.equals(name, ignoreCase = true) }) name = "$name nowy"
        var suffix = 2
        while (result.any { it.title.equals(name, ignoreCase = true) }) { name = "${recipe.title} nowy $suffix"; suffix++ }
        result.add(recipe.copy(id = UUID.randomUUID().toString(), title = name))
    }
    return result
}

private fun copyPhoto(context: Context, uri: Uri): String? {
    val dir = File(context.filesDir, "recipe_photos").apply { mkdirs() }
    val file = File(dir, "${UUID.randomUUID()}.jpg")
    return try {
        val input = context.contentResolver.openInputStream(uri) ?: error("Nie można otworzyć zdjęcia.")
        val temp = File.createTempFile("gallery_photo_", ".tmp", context.cacheDir)
        try {
            input.use { stream -> temp.outputStream().use { stream.copyTo(it) } }
            file.writeBytes(PhotoNormalizer.normalize(temp))
        } finally { temp.delete() }
        file.absolutePath
    } catch (e: Exception) {
        file.delete()
        null
    }
}

private fun splitSteps(text: String): List<String> = RecipeStepSplitter.split(text)

private data class FileMessage(val title: String, val body: String, val imported: List<Pair<String, String>> = emptyList())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeApp(context: Context, incoming: ImportRequest?, onIncomingConsumed: () -> Unit) {
    val initialLoad = remember { runCatching { loadRecipes(context) } }
    var recipes by remember { mutableStateOf(initialLoad.getOrDefault(emptyList())) }
    val storageReady = initialLoad.isSuccess
    var fileMessage by remember { mutableStateOf<FileMessage?>(initialLoad.exceptionOrNull()?.let {
        FileMessage("Nie udało się odczytać przepisów", "Dane pozostawiono bez zmian. ${it.localizedMessage.orEmpty()}")
    }) }
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("recipe_settings", Context.MODE_PRIVATE) }
    val draftStore = remember { RecipeDraftStore(context) }
    val initialDraft = remember { runCatching { draftStore.load() } }
    var draft by remember { mutableStateOf(initialDraft.getOrNull()) }
    var pendingDraft by remember { mutableStateOf<RecipeDraft?>(null) }
    val showEditor = draft?.open == true
    val needsMigration = remember { storageReady && !prefs.getBoolean("photos_normalized_v8", false) }
    val needsStarterSetup = remember { storageReady && (!recipeFile(context).exists() || !prefs.getBoolean("starter_pack_v9_initialized", false)) }
    var preparingStarter by remember { mutableStateOf(needsStarterSetup) }
    var migratingPhotos by remember { mutableStateOf(needsMigration) }
    var linkInput by rememberSaveable { mutableStateOf<String?>(null) }
    var fileBusy by remember { mutableStateOf(needsMigration || needsStarterSetup) }
    var checkedIngredients by rememberSaveable { mutableStateOf(arrayListOf<Int>()) }
    val timer = rememberKitchenTimer()
    var exportIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var page by rememberSaveable { mutableStateOf("home") }
    var previousPage by rememberSaveable { mutableStateOf("detail") }
    var category by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = recipes.firstOrNull { it.id == selectedId }
    var stepMode by rememberSaveable { mutableStateOf(context.getSharedPreferences("recipe_settings", Context.MODE_PRIVATE).getBoolean("step_mode", true)) }
    var stepIndex by rememberSaveable { mutableIntStateOf(-1) }
    var settingsReturn by rememberSaveable { mutableStateOf("home") }
    var amoled by rememberSaveable { mutableStateOf(prefs.getBoolean("amoled", false)) }
    var showTheme by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var shareIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var exportSelection by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var deleteTarget by remember { mutableStateOf<Recipe?>(null) }

    fun persistDraft(next: RecipeDraft?, durable: Boolean = false): Boolean {
        return try {
            check(draftStore.write(next, durable)) { "Nie udało się zapisać szkicu." }
            draft = next
            true
        } catch (e: Exception) {
            fileMessage = FileMessage("Błąd zapisu szkicu", "Spróbuj ponownie. Wprowadzone dane pozostają w edytorze. ${e.localizedMessage.orEmpty()}")
            false
        }
    }

    fun updateDraft(transform: (RecipeDraft) -> RecipeDraft) {
        draft?.let { persistDraft(transform(it)) }
    }

    fun discardDraft(): Boolean {
        val oldPhotos = draft?.photos.orEmpty()
        if (!persistDraft(null, durable = true)) return false
        removeUnusedPhotos(context, oldPhotos, recipes)
        return true
    }

    fun openEditor(recipe: Recipe? = null) {
        val current = draft
        if (current == null) {
            persistDraft(RecipeDraft.create(recipe, categories.first()), durable = true)
        } else if (current.originalId == recipe?.id) {
            persistDraft(current.copy(open = true), durable = true)
        } else {
            pendingDraft = RecipeDraft.create(recipe, categories.first())
        }
    }

    fun commitRecipes(updated: List<Recipe>): Boolean {
        if (!storageReady) {
            fileMessage = FileMessage("Nie można zapisać", "Najpierw przywróć dostęp do zapisanych przepisów.")
            return false
        }
        return try {
            saveRecipes(context, updated)
            recipes = updated
            true
        } catch (e: Exception) {
            fileMessage = FileMessage("Błąd zapisu", e.localizedMessage ?: "Nie udało się zapisać przepisów.")
            false
        }
    }

    // First-run pack and one-time cleanup of untouched, older built-in examples.
    LaunchedEffect(Unit) {
        if (needsStarterSetup) {
            var added: List<Recipe> = emptyList()
            var committed = false
            try {
                val remaining = retainedRecipesForStarterPack(recipes, protectedId = draft?.originalId)
                if (remaining.isEmpty()) {
                    added = withContext(Dispatchers.IO) {
                        val raw = context.assets.open("starter_recipes.prze").bufferedReader(Charsets.UTF_8).use { it.readText() }
                        importRecipes(raw, context).mapIndexed { index, recipe ->
                            recipe.copy(id = "starter-v9-${index + 1}")
                        }
                    }
                }
                val next = remaining + added
                committed = if (next != recipes || !recipeFile(context).exists()) commitRecipes(next) else true
                if (committed) {
                    // Stable starter IDs make a retry safe even if writing the preference fails.
                    prefs.edit().putBoolean("starter_pack_v9_initialized", true).commit()
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                fileMessage = FileMessage("Nie udało się przygotować przepisów startowych",
                    "Dotychczasowe dane pozostawiono bez zmian. ${e.localizedMessage.orEmpty()}")
            } finally {
                if (!committed) removeUnusedPhotos(context, added.flatMap { it.allPhotos() }, recipes, draft?.photos.orEmpty())
                preparingStarter = false
                if (!needsMigration) fileBusy = false
            }
        } else if (storageReady && !recipeFile(context).exists()) {
            commitRecipes(recipes)
        }
        if ((page == "detail" || page == "calculator") && recipes.none { it.id == selectedId }) {
            page = "home"
            stepIndex = -1
        }
        initialDraft.exceptionOrNull()?.let {
            fileMessage = FileMessage("Nie udało się odczytać szkicu", "Zapisany szkic jest nieczytelny. ${it.localizedMessage.orEmpty()}")
        }
        if (needsMigration) {
            try {
                val paths = recipes.flatMap { it.allPhotos() } + draft?.photos.orEmpty()
                val failed = withContext(Dispatchers.IO) { PhotoMigration.normalizeExisting(context, paths) }
                if (failed.isEmpty()) prefs.edit().putBoolean("photos_normalized_v8", true).apply()
                else fileMessage = FileMessage("Nie wszystkie zdjęcia zostały zmniejszone",
                    "Oryginały zachowano. Ponowimy próbę przy następnym uruchomieniu. Liczba problemów: ${failed.size}.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                fileMessage = FileMessage("Błąd optymalizacji zdjęć", "Oryginały zachowano. ${e.localizedMessage.orEmpty()}")
            } finally { migratingPhotos = false; fileBusy = false }
        }
    }

    // Serialize imports from both the file picker and external ACTION_VIEW/ACTION_SEND.
    suspend fun performImport(uri: Uri) {
        if (!storageReady) {
            fileMessage = FileMessage("Import niemożliwy", "Nie udało się odczytać zapisanych danych.")
            return
        }
        fileBusy = true
        try {
            val imported = withContext(Dispatchers.IO) {
                val raw = if (uri.scheme == "https") {
                    val key = requireNotNull(shareId(uri.toString())) { "Nieprawidłowy link." }
                    val payload = serverRequest("share/$key")
                    require(payload.optJSONArray("recipes")?.length() == 1) { "Brak przepisu w linku." }
                    payload.toString()
                } else {
                    require(uri.scheme == "content" || uri.scheme == "file") { "Nieobsługiwany adres." }
                    val input = context.contentResolver.openInputStream(uri) ?: error("Nie można otworzyć pliku.")
                    input.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
                importRecipes(raw, context)
            }
            val merged = mergeImported(recipes, imported)
            if (commitRecipes(merged)) {
                if (page == "list" && imported.none { it.category == category }) page = "home"
                fileMessage = FileMessage("Plik został zaimportowany", "Liczba dodanych przepisów: ${imported.size}.",
                    merged.takeLast(imported.size).map { it.title to it.category })
            } else {
                removeUnusedPhotos(context, imported.flatMap { it.allPhotos() }, recipes, draft?.photos.orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fileMessage = FileMessage("Nie udało się zaimportować pliku", e.localizedMessage ?: "Sprawdź, czy to poprawny plik .prze.")
        } finally {
            fileBusy = false
        }
    }

    LaunchedEffect(incoming, fileBusy) {
        if (incoming != null && !fileBusy) {
            // Consume only once; use the app scope so changing fileBusy does not cancel the import.
            onIncomingConsumed()
            if (incoming.uri.scheme == "https") linkInput = incoming.uri.toString()
            else scope.launch { performImport(incoming.uri) }
        }
    }

    linkInput?.let { address ->
        val valid = shareId(address.trim()) != null
        AlertDialog(onDismissRequest = { linkInput = null },
            title = { Text("Importuj przepis z linku") },
            text = { Column {
                Text("Wklej link udostępniony w Moich przepisach. Link działa przez 7 dni.")
                OutlinedTextField(value = address, onValueChange = { linkInput = it },
                    label = { Text("Link do przepisu") }, isError = address.isNotBlank() && !valid)
                if (address.isNotBlank() && !valid) Text("Nieprawidłowy link do przepisu.")
            } },
            confirmButton = { TextButton(enabled = valid && !fileBusy, onClick = {
                linkInput = null
                scope.launch { performImport(Uri.parse(address.trim())) }
            }) { Text("Importuj") } },
            dismissButton = { TextButton(onClick = { linkInput = null }) { Text("Anuluj") } })
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !fileBusy) scope.launch { performImport(uri) }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-prze")) { uri ->
        if (uri != null && !fileBusy) {
            val chosen = recipes.filter { it.id in exportIds }
            scope.launch {
                fileBusy = true
                try {
                    require(chosen.isNotEmpty()) { "Nie wybrano przepisów do eksportu." }
                    withContext(Dispatchers.IO) {
                        val obj = JSONObject().put("format", "prze").put("version", 2)
                            .put("recipes", JSONArray().apply { chosen.forEach { put(recipeToJson(it, context, true)) } })
                        val output = context.contentResolver.openOutputStream(uri, "w") ?: error("Nie można zapisać pliku.")
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(obj.toString(2)) }
                    }
                    fileMessage = FileMessage("Eksport zakończony", "Liczba wyeksportowanych przepisów: ${chosen.size}.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fileMessage = FileMessage("Błąd eksportu", e.localizedMessage ?: "Nie można zapisać pliku.")
                } finally {
                    fileBusy = false
                }
            }
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val owner = draft?.id
        if (uris.isNotEmpty() && owner != null && !fileBusy) {
            scope.launch {
                fileBusy = true
                try {
                    val added = withContext(Dispatchers.IO) { uris.mapNotNull { copyPhoto(context, it) } }
                    val current = draft
                    if (current != null && current.id == owner) {
                        if (!persistDraft(current.copy(photos = (current.photos + added).distinct()), durable = true))
                            removeUnusedPhotos(context, added, recipes, current.photos)
                    } else removeUnusedPhotos(context, added, recipes, draft?.photos.orEmpty())
                    if (added.size != uris.size) Toast.makeText(context, "Nie udało się wczytać wszystkich zdjęć.", Toast.LENGTH_LONG).show()
                } finally { fileBusy = false }
            }
        }
    }

    fun pauseEditor() {
        draft?.let { if (persistDraft(it.copy(open = false), durable = true))
            Toast.makeText(context, "Szkic zachowany", Toast.LENGTH_SHORT).show() }
    }

    fun openNew() = openEditor()
    fun openRecipe(recipe: Recipe) {
        selectedId = recipe.id; page = "detail"; stepIndex = -1; checkedIngredients = arrayListOf()
        timer.expanded = false
    }
    fun goBack() {
        when (page) {
            "manual" -> page = "settings"
            "serverImport", "serverExport" -> page = "settings"
            "serverAdmin" -> page = "manual"
            "settings" -> page = settingsReturn
            "calculator" -> page = previousPage
            "detail" -> if (stepIndex >= 0) { stepIndex = -1; timer.expanded = false }
                else { page = if (category.isBlank()) "home" else "list"; checkedIngredients = arrayListOf() }
            "list" -> page = "home"
            else -> page = "home"
        }
    }
    BackHandler(enabled = !showEditor && page != "home" && !showExport && shareIds.isEmpty() && !fileBusy && fileMessage == null && pendingDraft == null) { goBack() }

    CompositionLocalProvider(LocalAmoled provides amoled) {
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent,
        onPrimary = Color(0xFF291507), onBackground = White, onSurface = White, onSurfaceVariant = Muted, outline = Border)) {
        if (!showEditor) Scaffold(
            containerColor = Bg,
            topBar = {
                if (page == "home") TopAppBar(
                    title = { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Home, null, tint = Accent, modifier = Modifier.size(22.dp))
                        Text("MOJE PRZEPISY", color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
                )
            },
            bottomBar = {
                if (page == "home" || page == "list") NavigationBar(containerColor = Panel) {
                    NavigationBarItem(selected = true, onClick = { page = "home"; stepIndex = -1 },
                        icon = { Icon(Icons.Default.MenuBook, null) }, label = { Text("Przepisy") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Panel))
                    NavigationBarItem(selected = false, onClick = { openNew() },
                        icon = { Icon(Icons.Default.AddCircleOutline, null) }, label = { Text("Dodaj przepis", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    NavigationBarItem(selected = false, onClick = { settingsReturn = page; page = "settings" },
                        icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Ustawienia") })
                }
            }
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad)) {
                when (page) {
                    "home" -> HomeScreen(recipes, search, { search = it },
                        onCategory = { category = it; page = "list" }, onOpen = { category = ""; openRecipe(it) })
                    "list" -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        RecipeList(category = category,
                            recipes = if (category == "Ulubione") recipes.filter { it.favorite } else recipes.filter { it.category == category },
                            onBack = { page = "home" }, onOpen = { openRecipe(it) },
                            onFavorite = { r -> commitRecipes(recipes.map { if (it.id == r.id) it.copy(favorite = !it.favorite) else it }) },
                            onDelete = { deleteTarget = it })
                    }
                    "detail" -> selected?.let { r ->
                        RecipeDetail(r, stepMode, stepIndex,
                            checkedIngredients = checkedIngredients.toSet(),
                            onCheckIngredient = { i -> checkedIngredients = ArrayList(if (i in checkedIngredients) checkedIngredients - i else checkedIngredients + i) },
                            onClearIngredients = { checkedIngredients = arrayListOf() }, timer = timer,
                            onStart = { timer.expanded = false; stepIndex = 0 },
                            onNext = { timer.expanded = false; stepIndex++ },
                            onPrev = { timer.expanded = false; stepIndex-- },
                            onExit = { goBack() },
                            onExport = { shareIds = arrayListOf(r.id) },
                            onEdit = { openEditor(r) },
                            onCalculator = { previousPage = "detail"; page = "calculator" },
                            onFavorite = { commitRecipes(recipes.map { if (it.id == r.id) it.copy(favorite = !it.favorite) else it }) })
                    }
                    "calculator" -> selected?.let { r ->
                        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                            CalculatorScreen(recipe = r, onBack = { goBack() },
                                onApply = { values ->
                                    val updated = r.copy(adjustedIngredients = values, calculationApplied = values.isNotEmpty())
                                    if (commitRecipes(recipes.map { if (it.id == r.id) updated else it })) {
                                        selectedId = updated.id; page = "detail"
                                    }
                                },
                                onClear = {
                                    val updated = r.copy(adjustedIngredients = emptyList(), calculationApplied = false)
                                    if (commitRecipes(recipes.map { if (it.id == r.id) updated else it })) {
                                        selectedId = updated.id; page = "detail"
                                    }
                                })
                        }
                    }
                    "settings" -> SettingsScreen(stepMode, onMode = {
                        stepMode = it; prefs.edit().putBoolean("step_mode", it).apply()
                    },
                        onLink = { linkInput = "" },
                        onImport = { importPicker.launch(arrayOf("*/*")) },
                        onExport = { exportSelection = ArrayList(recipes.map { it.id }); showExport = true },
                        onBackup = { exportIds = ArrayList(recipes.map { it.id }); exportPicker.launch("Kopia_przepisow.prze") },
                        onTheme = { showTheme = true },
                        onManual = { page = "manual" },
                        onServerImport = { page = "serverImport" }, onServerExport = { page = "serverExport" },
                        onClose = { goBack() }, busy = fileBusy, hasRecipes = recipes.isNotEmpty())
                    "manual" -> ManualScreen(onBack = { goBack() }, onAdmin = { page = "serverAdmin" })
                    "serverImport", "serverExport", "serverAdmin" -> ServerRecipesScreen(page, recipes, onBack = { page = if (page == "serverAdmin") "manual" else "settings" }, onImported = { incoming ->
                        if (commitRecipes(mergeImported(recipes, incoming))) fileMessage = FileMessage("Zaimportowano przepisy", "Dodano do kolekcji.", incoming.map { it.title to it.category })
                        else removeUnusedPhotos(context, incoming.flatMap { it.allPhotos() }, recipes)
                    })
                }
            }
        }

        if (showTheme) {
            AlertDialog(onDismissRequest = { showTheme = false }, title = { Text("Motyw aplikacji") },
                text = { Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !amoled, onClick = { amoled = false; prefs.edit().putBoolean("amoled", false).apply() })
                        Text("Ciemny")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = amoled, onClick = { amoled = true; prefs.edit().putBoolean("amoled", true).apply() })
                        Text("AMOLED – czarny")
                    }
                } }, confirmButton = { TextButton(onClick = { showTheme = false }) { Text("OK") } })
        }
        pendingDraft?.let { requested ->
            AlertDialog(onDismissRequest = { pendingDraft = null },
                title = { Text("Masz zapisany szkic") },
                text = { Text("Niedokończony przepis: ${draft?.title?.ifBlank { "Bez nazwy" }.orEmpty()}. Możesz wrócić do niego lub świadomie go odrzucić.") },
                confirmButton = { TextButton(onClick = {
                    draft?.let { persistDraft(it.copy(open = true), durable = true) }
                    pendingDraft = null
                }) { Text("Wznów szkic") } },
                dismissButton = { TextButton(onClick = {
                    if (discardDraft()) {
                        persistDraft(requested, durable = true)
                        pendingDraft = null
                    }
                }) { Text("Odrzuć i rozpocznij") } })
        }

        var confirmServerId by rememberSaveable { mutableStateOf<String?>(null) }
        var sendingRecipe by remember { mutableStateOf(false) }
        recipes.firstOrNull { it.id == confirmServerId }?.let { recipe ->
            AlertDialog(onDismissRequest = { confirmServerId = null },
                title = { Text("Wyślij na serwer") },
                text = { Text("Przesłać „${recipe.title}” wraz ze zdjęciami do wspólnej bazy? Przepis będzie publiczny po zatwierdzeniu przez administratora.") },
                dismissButton = { TextButton({ confirmServerId = null }) { Text("Anuluj") } },
                confirmButton = { Button(enabled = !fileBusy, onClick = {
                    confirmServerId = null
                    sendingRecipe = true
                    fileBusy = true
                    scope.launch {
                        try {
                            val response = withContext(Dispatchers.IO) {
                                serverRequest("recipes", recipeToJson(recipe, context, true))
                            }
                            check(response.optString("status") == "pending") { "Brak potwierdzenia z serwera." }
                            fileMessage = FileMessage("Wysłano do zatwierdzenia", recipe.title)
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { fileMessage = FileMessage("Błąd wysyłki", e.localizedMessage ?: "Sprawdź połączenie z internetem.") }
                        finally { sendingRecipe = false; fileBusy = false }
                    }
                }) { Text("Wyślij") } })
        }
        val shareTargets = recipes.filter { it.id in shareIds }
        if (shareTargets.isNotEmpty()) {
            val label = if (shareTargets.size == 1) shareTargets.first().title else "Wybrane przepisy (${shareTargets.size})"
            AlertDialog(onDismissRequest = { shareIds = arrayListOf() },
                title = { Text(if (shareTargets.size == 1) "Udostępnij przepis" else "Eksportuj przepisy") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(label, color = Muted)
                        if (shareTargets.size == 1) {
                            Text("Link zapisuje kopię ze zdjęciami na serwerze. Każdy z linkiem może ją pobrać przez 7 dni.", fontSize = 13.sp)
                            Button(modifier = Modifier.fillMaxWidth(), enabled = !fileBusy, onClick = {
                                shareIds = arrayListOf()
                                fileBusy = true
                                scope.launch {
                                    try {
                                        val url = withContext(Dispatchers.IO) {
                                            val item = recipeToJson(shareTargets.single(), context, true)
                                            val payload = JSONObject().put("format", "prze").put("version", 2)
                                                .put("recipes", JSONArray().put(item))
                                            serverRequest("share", payload).getString("url")
                                        }
                                        check(shareId(url) != null) { "Serwer zwrócił niepoprawny link." }
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, url)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Udostępnij link"))
                                    } catch (e: CancellationException) { throw e }
                                    catch (e: Exception) {
                                        fileMessage = FileMessage("Nie udało się udostępnić linku", e.localizedMessage.orEmpty())
                                    } finally { fileBusy = false }
                                }
                            }) { Text("Udostępnij link do przepisu") }
                        }
                        Button(modifier = Modifier.fillMaxWidth(), enabled = !fileBusy, onClick = {
                            shareIds = arrayListOf()
                            scope.launch {
                                fileBusy = true
                                try {
                                    val uri = withContext(Dispatchers.IO) { createSharedRecipeFile(context, shareTargets) }
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/octet-stream"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, label)
                                        clipData = ClipData.newUri(context.contentResolver, label, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(send, "Udostępnij przepisy").apply {
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    })
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { fileMessage = FileMessage("Udostępnianie nie powiodło się", e.localizedMessage.orEmpty()) }
                                finally { fileBusy = false }
                            }
                        }) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text("Wyślij plik .prze") }
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                            try {
                                val content = shareTargets.joinToString("\n\n──────────\n\n") { recipeShareText(it) }
                                // Avoid exceeding Android's Binder limit for a very large selection.
                                require(content.length <= 250_000) { "Wybrany tekst jest zbyt długi do wysłania. Wybierz mniej przepisów lub wyślij plik .prze." }
                                shareIds = arrayListOf()
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, label)
                                    putExtra(Intent.EXTRA_TEXT, content)
                                }
                                context.startActivity(Intent.createChooser(send, "Udostępnij tekst"))
                            } catch (e: Exception) { fileMessage = FileMessage("Udostępnianie nie powiodło się", e.localizedMessage.orEmpty()) }
                        }) { Icon(Icons.Default.TextFields, null); Spacer(Modifier.width(8.dp)); Text("Wyślij tekst") }
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                            exportIds = ArrayList(shareTargets.map { it.id })
                            shareIds = arrayListOf()
                            exportPicker.launch(exportFileName(shareTargets))
                        }) { Icon(Icons.Default.FileDownload, null); Spacer(Modifier.width(8.dp)); Text("Zapisz plik .prze") }
                        if (shareTargets.size == 1) OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !fileBusy, onClick = {
                            confirmServerId = shareTargets.single().id
                            shareIds = arrayListOf()
                        }) { Icon(Icons.Default.CloudUpload, null); Spacer(Modifier.width(8.dp)); Text("Wyślij na serwer") }
                    }
                }, confirmButton = { TextButton(onClick = { shareIds = arrayListOf() }) { Text("Anuluj") } })
        }

        if (showExport) {
            val chosenIds = exportSelection.toSet()
            AlertDialog(
                onDismissRequest = { showExport = false }, containerColor = Panel,
                title = { Text("Wybierz przepisy do eksportu", color = White) },
                text = {
                    var categoryMenu by remember { mutableStateOf(false) }
                    Column(Modifier.heightIn(max = 420.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp),
                                onClick = { exportSelection = ArrayList(recipes.map { it.id }) }) { Text("Wszystkie", maxLines = 1) }
                            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp),
                                onClick = { exportSelection = arrayListOf() }) { Text("Wyczyść", maxLines = 1) }
                        }
                        Box(Modifier.fillMaxWidth()) {
                            TextButton(modifier = Modifier.fillMaxWidth(), onClick = { categoryMenu = true }) {
                                Text("Wybierz kategorię"); Icon(Icons.Default.ArrowDropDown, null)
                            }
                            DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                                categories.forEach { cat ->
                                    DropdownMenuItem(text = { Text(cat) }, onClick = {
                                        exportSelection = ArrayList(recipes.filter { it.category == cat }.map { it.id })
                                        categoryMenu = false
                                    })
                                }
                            }
                        }
                        HorizontalDivider(color = Border)
                        LazyColumn(Modifier.weight(1f, fill = false)) {
                            items(recipes, key = { it.id }) { r ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = r.id in chosenIds, onCheckedChange = { yes ->
                                        exportSelection = ArrayList(if (yes) chosenIds + r.id else chosenIds - r.id)
                                    })
                                    Column {
                                        Text(r.title, color = White)
                                        Text(r.category, color = Muted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    val count = recipes.count { it.id in chosenIds }
                    TextButton(enabled = count > 0, onClick = {
                        shareIds = ArrayList(recipes.filter { it.id in chosenIds }.map { it.id })
                        showExport = false
                    }) { Text("Dalej ($count)") }
                },
                dismissButton = { TextButton(onClick = { showExport = false }) { Text("Anuluj") } }
            )
        }

        if (showEditor) draft?.let { activeDraft ->
            val original = recipes.firstOrNull { it.id == activeDraft.id }
            key(activeDraft.id) {
                RecipeEditor(
                    draft = activeDraft,
                    initial = original,
                    onUpdate = { transform -> if (draft?.id == activeDraft.id) updateDraft(transform) },
                    onPause = { pauseEditor() },
                    onDiscard = { discardDraft() },
                    onRemovePhoto = { path ->
                        val current = draft
                        if (current != null && current.id == activeDraft.id &&
                            persistDraft(current.copy(photos = current.photos.filterNot { it == path }), durable = true))
                            removeUnusedPhotos(context, listOf(path), recipes, draft?.photos.orEmpty())
                    },
                    onPickPhoto = { photoPicker.launch("image/*") },
                    onAddWebPhotos = { paths ->
                        val current = draft
                        if (current != null && current.id == activeDraft.id) {
                            if (!persistDraft(current.copy(photos = (current.photos + paths).distinct()), durable = true))
                                removeUnusedPhotos(context, paths, recipes, current.photos)
                        } else removeUnusedPhotos(context, paths, recipes, draft?.photos.orEmpty())
                    },
                    onSave = { updated ->
                        val old = recipes.firstOrNull { it.id == updated.id }
                        val next = if (old == null) recipes + updated else recipes.map { if (it.id == updated.id) updated else it }
                        if (commitRecipes(next)) {
                            // Stable ID also prevents duplicates if Android stops between save and draft cleanup.
                            if (discardDraft()) {
                                removeUnusedPhotos(context, old?.allPhotos().orEmpty(), recipes)
                                selectedId = updated.id
                                category = updated.category
                                page = "detail"
                                checkedIngredients = arrayListOf()
                                stepIndex = -1
                            }
                        }
                    }
                )
            }
        }

        if (fileBusy) {
            AlertDialog(onDismissRequest = {}, title = { Text(when {
                sendingRecipe -> "Wysyłanie przepisu…"
                preparingStarter -> "Przygotowywanie przepisów startowych…"
                migratingPhotos -> "Optymalizacja zdjęć…"
                else -> "Przetwarzanie pliku…"
            }) },
                text = { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp)); Text("Poczekaj chwilę.")
                } }, confirmButton = {})
        }
        fileMessage?.let { message ->
            AlertDialog(onDismissRequest = { fileMessage = null }, title = { Text(message.title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(message.body)
                        if (message.imported.isNotEmpty()) LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(message.imported) { (title, category) ->
                                Text(title, fontWeight = FontWeight.SemiBold)
                                Text(category, color = Muted, fontSize = 13.sp)
                                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Border)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { fileMessage = null }) { Text("OK") } })
        }
        KitchenTimerAlarmDialog(timer)

        deleteTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null }, containerColor = Panel,
                title = { Text("Usunąć przepis?", color = White) },
                text = { Text("Czy na pewno usunąć „${target.title}”? Tej operacji nie można cofnąć.", color = White) },
                confirmButton = {
                    TextButton(onClick = {
                        if (commitRecipes(recipes.filterNot { it.id == target.id })) {
                            removeUnusedPhotos(context, target.allPhotos(), recipes, draft?.photos.orEmpty())
                            if (selectedId == target.id) selectedId = null
                            deleteTarget = null
                        }
                    }) { Text("Usuń", color = Color(0xFFFF7777)) }
                },
                dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Anuluj") } }
            )
        }
    }
    }
}

private fun safeFileName(s: String) = s.replace(Regex("[^A-Za-z0-9ąćęłńóśźżĄĆĘŁŃÓŚŹŻ_-]"), "_")

private fun exportFileName(recipes: List<Recipe>): String =
    if (recipes.size == 1) safeFileName(recipes.first().title).take(100).ifBlank { "Przepis" } + ".prze"
    else "Przepisy.prze"

private fun createSharedRecipeFile(context: Context, recipes: List<Recipe>): Uri {
    require(recipes.isNotEmpty())
    val directory = File(context.cacheDir, "shared_recipes").apply { mkdirs() }
    // Leave recent files available for applications that read the grant asynchronously.
    val cutoff = System.currentTimeMillis() - 3L * 24L * 60L * 60L * 1000L
    directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { runCatching { it.deleteRecursively() } }
    val session = File(directory, UUID.randomUUID().toString()).apply { mkdirs() }
    val filename = exportFileName(recipes)
    val out = File(session, filename)
    val json = JSONObject().put("format", "prze").put("version", 2)
        .put("recipes", JSONArray().apply { recipes.forEach { put(recipeToJson(it, context, true)) } })
    out.writeText(json.toString(2), Charsets.UTF_8)
    return FileProvider.getUriForFile(context, context.packageName + ".fileprovider", out)
}

private fun recipeShareText(recipe: Recipe): String = buildString {
    appendLine(recipe.title)
    appendLine(recipe.category)
    appendLine()
    appendLine(if (recipe.calculationApplied) "Składniki (przeliczone):" else "Składniki:")
    recipe.ingredients.forEachIndexed { index, ingredient ->
        appendLine("• " + (if (recipe.calculationApplied) recipe.adjustedIngredients.getOrNull(index).orEmpty().ifBlank { ingredient } else ingredient))
    }
    appendLine()
    appendLine("Przygotowanie:")
    recipe.steps.forEachIndexed { index, step -> appendLine("${index + 1}. $step") }
    if (recipe.source.isNotBlank()) { appendLine(); appendLine("Źródło: ${recipe.source}") }
}.trim()

private fun categoryImage(category: String): Int? = when (category) {
    "Ciasta i desery" -> R.drawable.category_dessert
    "Torty" -> R.drawable.category_cake
    "Dania główne" -> R.drawable.category_main
    "Zupy" -> R.drawable.category_soup
    "Sałatki" -> R.drawable.category_salad
    "Przekąski" -> R.drawable.category_snack
    "Śniadania" -> R.drawable.category_breakfast
    else -> null
}

private fun recipeCount(count: Int): String {
    val end = count % 10
    return "$count " + when {
        count == 1 -> "przepis"
        end in 2..4 && count % 100 !in 12..14 -> "przepisy"
        else -> "przepisów"
    }
}

@Composable
fun HomeScreen(recipes: List<Recipe>, search: String, onSearch: (String) -> Unit,
    onCategory: (String) -> Unit, onOpen: (Recipe) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Szukaj przepisów…", color = Muted, fontSize = 14.sp) },
            trailingIcon = { if (search.isEmpty()) Icon(Icons.Default.Search, null, tint = Muted)
                else IconButton(onClick = { onSearch("") }) { Icon(Icons.Default.Close, "Wyczyść") } },
            singleLine = true, shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Panel, focusedContainerColor = Panel))
        Spacer(Modifier.height(17.dp))
        if (search.isNotBlank()) {
            val result = recipes.filter { it.title.contains(search, ignoreCase = true) || it.ingredients.any { item -> item.contains(search, true) } }
            Text("Wyniki wyszukiwania", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)) {
                if (result.isEmpty()) item { Text("Nie znaleziono przepisów.", color = Muted) }
                items(result, key = { it.id }) { recipe ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).clickable { onOpen(recipe) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RecipeThumbnail(recipe.allPhotos().firstOrNull())
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(recipe.title, color = White, fontWeight = FontWeight.SemiBold)
                            Text(recipe.category, color = Muted, fontSize = 13.sp)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Accent)
                    }
                }
            }
        } else {
            Text("Wybierz kategorię", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(columns = GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(listOf("Ulubione") + categories) { cat ->
                    val count = if (cat == "Ulubione") recipes.count { it.favorite } else recipes.count { it.category == cat }
                    Card(onClick = { onCategory(cat) }, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Border),
                        colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column {
                            val art = categoryImage(cat)
                            Box(Modifier.fillMaxWidth().height(89.dp), contentAlignment = Alignment.Center) {
                                if (art != null) Image(painterResource(art), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else if (cat == "Ulubione") Box(
                                    Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF513037), Panel))),
                                    contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF6578), modifier = Modifier.size(49.dp))
                                } else Text(categoryArt[cat].orEmpty(), fontSize = 43.sp)
                            }
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(cat, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(recipeCount(count), color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, label: String, enabled: Boolean = true, arrow: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(10.dp)).background(Panel)
        .border(1.dp, Border, RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = if (enabled) Accent else Muted, modifier = Modifier.size(21.dp))
        Text(label, color = if (enabled) White else Muted, modifier = Modifier.weight(1f), fontSize = 15.sp)
        if (arrow) Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingsScreen(stepMode: Boolean, onMode: (Boolean) -> Unit,
    onLink: () -> Unit, onImport: () -> Unit, onExport: () -> Unit, onBackup: () -> Unit, onTheme: () -> Unit,
    onManual: () -> Unit, onServerImport: () -> Unit, onServerExport: () -> Unit, onClose: () -> Unit, busy: Boolean, hasRecipes: Boolean) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Settings, null, tint = Accent); Text("Ustawienia", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = Border)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("Tryb wyświetlania", fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(4.dp)) {
                listOf(false to "Cały przepis", true to "Krok po kroku").forEach { (value, label) ->
                    val selected = stepMode == value
                    Box(Modifier.weight(1f).height(43.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Accent else Panel).clickable { onMode(value) }, contentAlignment = Alignment.Center) {
                        Text(label, color = if (selected) Color(0xFF291507) else White,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Text("Zarządzanie przepisami", fontWeight = FontWeight.SemiBold)
            var window by rememberSaveable { mutableStateOf("") }
            SettingsRow(Icons.Default.ImportExport, "Import / Eksport", arrow = true) { window = "files" }
            if (window == "files") AlertDialog(
                onDismissRequest = { window = "" }, title = { Text("Import / Eksport") },
                text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsRow(Icons.Default.Share, "Importuj z linku", !busy) { window = ""; onLink() }
                    SettingsRow(Icons.Default.FileUpload, "Importuj plik .prze", !busy) { window = ""; onImport() }
                    SettingsRow(Icons.Default.FileDownload, "Eksportuj przepisy", !busy && hasRecipes) { window = ""; onExport() }
                    SettingsRow(Icons.Default.FileDownload, "Importuj z serwera", !busy) { window = ""; onServerImport() }
                    SettingsRow(Icons.Default.CloudUpload, "Eksportuj na serwer", !busy && hasRecipes) { window = ""; onServerExport() }
                    Spacer(Modifier.height(5.dp))
                    SettingsRow(Icons.Default.CloudUpload, "Kopia zapasowa", !busy && hasRecipes, true) { window = ""; onBackup() }
                } }, confirmButton = { TextButton({ window = "" }) { Text("Zamknij") } })
            if (window == "contact") ContactForm { window = "" }
            if (window == "notes") AlertDialog(onDismissRequest = { window = "" },
                title = { Text("Historia zmian") },
                text = { Text("ver.9 · 02.01.2027\nSprawdzanie aktualizacji APK w ustawieniach.\n\nver.8 · 31.12.2026\nWysyłanie i import przepisów przez link ważny 7 dni.\n\nver.7 · 30.12.2026\nW menu udostępniania możesz wysłać pojedynczy przepis na serwer.\n\nver.6 · 30.12.2026\nLogowanie przez sesję administratora i uproszczone ustawienia bez pobierania APK.\n\nver.5 · 30.12.2026\nWszystkie opcje importu, eksportu i kopii zapasowej znajdziesz w jednym oknie. Dodaliśmy kontakt z administratorem i skrzynkę zgłoszeń.\n\nver.4\nWspólna baza przepisów i panel administratora.") },
                confirmButton = { TextButton({ window = "" }) { Text("Zamknij") } })
            SettingsRow(Icons.Default.Palette, "Motyw aplikacji", arrow = true, onClick = onTheme)
            SettingsRow(Icons.Default.Info, "Instrukcja obsługi", arrow = true, onClick = onManual)
            SettingsRow(Icons.Default.Email, "Kontakt z administratorem", arrow = true) { window = "contact" }
            SettingsRow(Icons.Default.History, "Historia zmian (Release Notes)", arrow = true) { window = "notes" }
            RecipeUpdatePanel()

        }
        Box(Modifier.fillMaxWidth().background(Panel).padding(16.dp)) {
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(10.dp)) { Text("Zamknij", color = White) }
        }
    }
}

@Composable
private fun ManualScreen(onBack: () -> Unit, onAdmin: () -> Unit) {
    val sections = listOf(
        "1. Przepisy i ulubione" to "Na ekranie głównym wybierz kategorię albo wyszukaj nazwę lub składnik. Dotknij przepisu, aby go otworzyć. Serduszko dodaje go do Ulubionych, a kosz na liście usuwa po potwierdzeniu. Przepisy startowe dodają się tylko raz, gdy zbiór jest pusty.",
        "2. Dodawanie i edycja" to "Na dole wybierz Dodaj przepis. Wpisz nazwę, kategorię, składniki (każdy w osobnym wierszu) i sposób przygotowania. Każde zdanie lub nowy wiersz tworzy krok; licznik pod polem pokazuje ich liczbę. Ołówek u góry przepisu otwiera edycję.",
        "3. Pobieranie z internetu" to "Wklej adres w polu Źródło i wybierz Pobierz przepis z linku. Aplikacja spróbuje rozpoznać nazwę, składniki i przygotowanie lokalnie, bez tokenów AI. Możesz pobrać także zdjęcia. Jeżeli strona blokuje dostęp lub wynik jest niepełny, uzupełnij dane ręcznie i sprawdź je przed zapisem.",
        "4. Zdjęcia i szkic" to "Dodaj zdjęcia z galerii; pierwsze stanie się miniaturą. Kosz pod miniaturą usuwa zdjęcie. Zdjęcia są automatycznie zmniejszane do 480 × 360 px / 28 KiB. Wróć zachowuje jeden roboczy szkic również przy przełączeniu aplikacji. Zapisz dodaje lub aktualizuje przepis, a Odrzuć szkic usuwa niezapisane zmiany po potwierdzeniu.",
        "5. Składniki i kalkulator foremek" to "Zaznaczaj zebrane składniki — zostaną wyszarzone i przekreślone. Ikona kalkulatora pozwala przeliczyć ilości dla innego rozmiaru tortownicy lub blachy. Wybierz Przenieś do przepisu, aby pokazać wyniki; Wyczyść usuwa przeliczenia bez zmiany oryginalnego przepisu.",
        "6. Gotowanie krok po kroku" to "W Ustawieniach wybierz Krok po kroku, a w przepisie Rozpocznij gotowanie. Wstecz i Dalej zmieniają krok; ekran pozostaje włączony. Podpowiedź wskazuje rozpoznane składniki dla bieżącego kroku. Rozsuń lub zsuń dwa palce na tekście, aby zmienić jego rozmiar. Tryb Cały przepis pokazuje wszystkie kroki naraz.",
        "7. Czytanie i minutnik" to "Ikona głośnika włącza lub wyłącza czytanie kroków przy dostępnym polskim głosie Androida. Dotknij ikony minutnika, ustaw czas i uruchom. Zmiana kroku chowa panel, lecz odliczanie trwa i po zakończeniu rozlega się dzwonek. Ponownie dotknij ikony, aby zatrzymać lub sprawdzić czas.",
        "8. Import i udostępnianie" to "W przepisie wybierz Udostępnij link do przepisu. Odbiorca może otworzyć link przez 7 dni lub wkleić go w Import / Eksport → Importuj z linku. W Ustawieniach wybierz Import / Eksport, następnie Importuj plik .prze lub otwórz plik w menedżerze plików. Po imporcie pojawi się lista dodanych tytułów i kategorii. Ikona udostępniania u góry przepisu umożliwia wysłanie pliku .prze, wysłanie tekstu przez wybraną aplikację, zapis pliku lub wysłanie przepisu na serwer do zatwierdzenia.",
        "9. Eksport i kopia zapasowa" to "Eksportuj przepisy: zaznacz pojedyncze przepisy, wszystkie albo kategorię, wybierz Dalej, a następnie Wyślij plik, Wyślij tekst lub Zapisz plik. Kopia zapasowa zapisuje cały zbiór do pliku .prze. Zachowuj kopie poza aplikacją, zwłaszcza przed zmianą telefonu lub reinstalacją.",
        "10. Motyw aplikacji" to "W Ustawieniach wybierz Motyw aplikacji, aby przełączyć ciemny lub czarny motyw AMOLED. W tej samej sekcji zmienisz tryb wyświetlania. Przepisy są zapisane lokalnie; po usunięciu danych aplikacji potrzebujesz pliku kopii zapasowej.",
        "11. Wspólna baza" to "Importuj z serwera pozwala pobrać zatwierdzone przepisy. Eksportuj na serwer wysyła wybrane przepisy do moderacji. Internet jest wymagany."
    )
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wróć do ustawień", tint = Accent) }
            Text("Instrukcja obsługi", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
        }
        HorizontalDivider(color = Border)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(sections) { (heading, description) ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(heading, color = Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(description, color = White, fontSize = 14.sp, lineHeight = 21.sp)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.CenterEnd) {
            Text("ver.9", color = Accent, fontSize = 14.sp)
        }
        TextButton(onClick = onAdmin, modifier = Modifier.fillMaxWidth()) { Text("Panel administratora") }
        Box(Modifier.fillMaxWidth().background(Panel).padding(16.dp)) {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(10.dp)) {
                Text("Wróć do ustawień", color = White)
            }
        }
    }
}

@Composable
fun RecipeList(
    category: String, recipes: List<Recipe>, onBack: () -> Unit,
    onOpen: (Recipe) -> Unit, onFavorite: (Recipe) -> Unit, onDelete: (Recipe) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = White) }
        Text(category, color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
    if (recipes.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (category == "Ulubione") "Nie masz jeszcze ulubionych przepisów." else "Brak przepisów w tej kategorii.", color = Color.LightGray)
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(recipes, key = { it.id }) { r ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clickable { onOpen(r) }) { RecipeThumbnail(r.allPhotos().firstOrNull()) }
                        Spacer(Modifier.width(12.dp))
                        Text(r.title, color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).clickable { onOpen(r) })
                        IconButton(onClick = { onFavorite(r) }) {
                            Icon(if (r.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = if (r.favorite) Accent else White)
                        }
                        IconButton(onClick = { onDelete(r) }) { Icon(Icons.Default.DeleteOutline, null, tint = Color(0xFFFF7777)) }
                    }
                }
            }
        }
    }
}

@Composable
fun RecipeDetail(r: Recipe, stepMode: Boolean, index: Int,
    checkedIngredients: Set<Int>, onCheckIngredient: (Int) -> Unit, onClearIngredients: () -> Unit,
    timer: KitchenTimerState, onStart: () -> Unit, onNext: () -> Unit,
    onPrev: () -> Unit, onExit: () -> Unit, onExport: () -> Unit,
    onEdit: () -> Unit, onCalculator: () -> Unit, onFavorite: () -> Unit) {
    if (stepMode && index >= 0) {
        CookingScreen(r, index, timer, onNext, onPrev, onExit)
    } else {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    RecipeHero(r, onExit, onExport, onEdit)
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Składniki", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (checkedIngredients.isNotEmpty()) TextButton(onClick = onClearIngredients) { Text("Wyczyść", fontSize = 12.sp) }
                            IconButton(onClick = onCalculator) { Icon(Icons.Default.Calculate, "Kalkulator foremek", tint = Accent) }
                            IconButton(onClick = onFavorite) { Icon(if (r.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Ulubione", tint = Accent) }
                        }
                        r.ingredients.forEachIndexed { i, ingredient ->
                            val checked = i in checkedIngredients
                            Row(Modifier.fillMaxWidth().heightIn(min = 43.dp).toggleable(value = checked, role = Role.Checkbox,
                                onValueChange = { onCheckIngredient(i) }).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(ingredient, color = if (checked) Muted else White, fontSize = 15.sp,
                                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None)
                                    if (r.calculationApplied) r.adjustedIngredients.getOrNull(i)?.takeIf { it.isNotBlank() && it != ingredient }?.let {
                                        Text(it, color = if (checked) Muted else Accent, fontSize = 14.sp,
                                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None)
                                    }
                                }
                            }
                        }
                        if (!stepMode) {
                            Text("Przygotowanie", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 16.dp))
                            r.steps.forEachIndexed { i, step ->
                                Text("${i+1}. $step", fontSize = 16.sp, lineHeight = 24.sp, modifier = Modifier.padding(bottom = 13.dp))
                            }
                        }
                    }
                }
            }
            if (stepMode) {
                Box(Modifier.fillMaxWidth().background(Panel).padding(16.dp)) {
                    Button(onClick = onStart, enabled = r.steps.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(10.dp)) {
                        Text("ROZPOCZNIJ GOTOWANIE", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp)); Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                    }
                }
            }
        }
    }
}

@Composable
private fun CookingScreen(r: Recipe, index: Int, timer: KitchenTimerState,
    onNext: () -> Unit, onPrev: () -> Unit, onExit: () -> Unit) {
    val step = r.steps.getOrNull(index).orEmpty()
    val progress = ((index + 1).toFloat() / r.steps.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val context = LocalContext.current
    val settings = remember(context) { context.getSharedPreferences("recipe_settings", Context.MODE_PRIVATE) }
    var voiceEnabled by rememberSaveable { mutableStateOf(settings.getBoolean("cooking_voice", true)) }
    var textSize by rememberSaveable { mutableFloatStateOf(settings.getFloat("cooking_text_size", 29f).coerceIn(18f, 56f)) }
    val stepScroll = rememberScrollState()
    LaunchedEffect(index) { stepScroll.scrollTo(0) }
    var voiceReady by remember { mutableStateOf(false) }
    var tts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    val voiceHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    DisposableEffect(context) {
        var active = true
        val engine = android.speech.tts.TextToSpeech(context) { status ->
            voiceHandler.post { if (active) voiceReady = status == android.speech.tts.TextToSpeech.SUCCESS }
        }
        tts = engine
        onDispose { active = false; engine.stop(); engine.shutdown(); tts = null; voiceReady = false }
    }
    val offlineVoice = remember(voiceReady, tts) {
        if (voiceReady) runCatching { tts?.voices?.firstOrNull {
            it.locale.language == "pl" && !it.isNetworkConnectionRequired
        } }.getOrNull() else null
    }
    LaunchedEffect(index, voiceEnabled, offlineVoice) {
        tts?.stop()
        if (voiceEnabled && offlineVoice != null) {
            tts?.setVoice(offlineVoice)
            tts?.speak(step, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "step-$index")
        }
    }
    val needed = remember(r.ingredients, r.adjustedIngredients, r.calculationApplied, step) {
        IngredientMatcher.indices(r.ingredients, step).map { i ->
            if (r.calculationApplied) r.adjustedIngredients.getOrNull(i).orEmpty().ifBlank { r.ingredients[i] }
            else r.ingredients[i]
        }.distinct()
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Krok ${index + 1} z ${r.steps.size}", color = Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f).height(7.dp).clip(CircleShape).background(Border)) {
                            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().clip(CircleShape).background(Accent))
                        }
                        Text("${(progress*100).toInt()}%", color = Accent, fontSize = 12.sp)
                    }
                    Text(r.title, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onExit) { Icon(Icons.Default.Close, "Zamknij krok") }
            }
        }
        HorizontalDivider(color = Border)
        // Compact persistent controls just above the scrollable recipe text.
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val voiceAvailable = offlineVoice != null
                Row(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = voiceAvailable) {
                        voiceEnabled = !voiceEnabled
                        settings.edit().putBoolean("cooking_voice", voiceEnabled).apply()
                    }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (voiceEnabled && voiceAvailable) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                        "Czytanie kroków", tint = if (voiceEnabled && voiceAvailable) Accent else Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (voiceAvailable) (if (voiceEnabled) "Czytanie wł." else "Czytanie wył.") else "Brak głosu PL",
                        color = Muted, fontSize = 12.sp)
                }
                Row(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(6.dp))
                    .clickable { timer.expanded = !timer.expanded }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Timer, "Minutnik", tint = if (timer.active || timer.ringing) Accent else Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (timer.active || timer.ringing) timer.formatted() else "Minutnik", fontSize = 12.sp,
                        color = if (timer.active || timer.ringing) Accent else Muted)
                }
            }
            KitchenTimerControls(timer, showToggle = false, framed = false)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(stepScroll).padding(horizontal = 16.dp, vertical = 10.dp)) {
            // Track only two-finger gestures; leave normal one-finger scrolling intact.
            Text(step, color = White, fontSize = textSize.sp, lineHeight = (textSize * 1.31f).sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var changed = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                val zoom = event.calculateZoom()
                                if (zoom.isFinite() && zoom > 0f) {
                                    textSize = (textSize * zoom).coerceIn(18f, 56f)
                                    changed = true
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (changed) settings.edit().putFloat("cooking_text_size", textSize).apply()
                    }
                })
            if (needed.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text("Składniki wymienione w kroku", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Muted)
                Text("Ilości z listy przepisu", fontSize = 11.sp, color = Muted)
                needed.chunked(2).forEach { group ->
                    Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        group.forEach { item ->
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Border).padding(8.dp)) {
                                Text(item, fontSize = 12.sp, color = White)
                            }
                        }
                        if (group.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onPrev, enabled = index > 0, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("Wstecz", color = White)
                }
                Button(onClick = { timer.expanded = false; if (index < r.steps.lastIndex) onNext() else onExit() },
                    modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp)) {
                    Text(if (index < r.steps.lastIndex) "Dalej" else "Zakończ", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp)); Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun HeroIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xAA151517))) {
        Icon(icon, label, tint = White)
    }
}

@Composable
private fun RecipeHero(r: Recipe, onBack: () -> Unit, onExport: () -> Unit, onEdit: () -> Unit) {
    val paths = r.allPhotos()
    var photoIndex by remember(paths) { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    val photo = rememberPhotoBitmap(paths.getOrNull(photoIndex), 1000)
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().height(285.dp).background(Panel).pointerInput(paths, photoIndex) {
        detectHorizontalDragGestures(onHorizontalDrag = { _, amount -> drag += amount }, onDragEnd = {
            if (paths.isNotEmpty()) {
                if (drag < -40f) photoIndex = (photoIndex + 1).coerceAtMost(paths.lastIndex)
                if (drag > 40f) photoIndex = (photoIndex - 1).coerceAtLeast(0)
            }
            drag = 0f
        }, onDragCancel = { drag = 0f })
    }) {
        if (photo != null) Image(photo, "Zdjęcie przepisu", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else categoryImage(r.category)?.let { image -> Image(painterResource(image), "Ilustracja kategorii", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x20151517), Bg), startY = 70f)))
        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HeroIcon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", onBack)
            Spacer(Modifier.weight(1f))
            HeroIcon(Icons.Default.Share, "Udostępnij", onExport)
            HeroIcon(Icons.Default.Edit, "Edytuj", onEdit)
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp)) {
            if (paths.size > 1) Text("${photoIndex+1} / ${paths.size}", color = White, fontSize = 12.sp)
            Text(r.title, color = White, fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (r.source.isNotBlank()) Text("Źródło: " + (Uri.parse(r.source).host ?: r.source), color = Muted, fontSize = 13.sp,
                modifier = Modifier.clickable {
                    val uri = Uri.parse(r.source)
                    if (uri.scheme in listOf("https", "http")) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                })
        }
    }
    if (paths.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(paths.size) { i -> RecipeThumbnail(paths[i], Modifier.size(58.dp).clip(RoundedCornerShape(8.dp))
            .border(if (photoIndex == i) 2.dp else 1.dp, if (photoIndex == i) Accent else Border, RoundedCornerShape(8.dp))
            .clickable { photoIndex = i }) }
    }
}

@Composable
private fun rememberPhotoBitmap(path: String?, maxPixels: Int): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, path, maxPixels) {
        value = null
        value = withContext(Dispatchers.IO) {
            path?.let {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(it, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxPixels * 2) sample *= 2
                    BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return bitmap
}

@Composable
private fun RecipeThumbnail(path: String?, modifier: Modifier = Modifier.size(58.dp)) {
    val bitmap = rememberPhotoBitmap(path, 256)
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF35313A)), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap, "Miniatura zdjęcia", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Text("🍽️", fontSize = 29.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeEditor(draft: RecipeDraft, initial: Recipe?,
    onUpdate: ((RecipeDraft) -> RecipeDraft) -> Unit, onPause: () -> Unit,
    onDiscard: () -> Unit, onSave: (Recipe) -> Unit, onPickPhoto: () -> Unit,
    onRemovePhoto: (String) -> Unit, onAddWebPhotos: (List<String>) -> Unit) {
    val title = draft.title
    val cat = draft.category
    val ingredients = draft.ingredients
    val method = draft.method
    val preparedSteps = remember(method) { splitSteps(method) }
    val source = draft.source
    val photos = draft.photos
    val autoPhotos = draft.autoPhotos
    var confirmDiscard by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val webContext = androidx.compose.ui.platform.LocalContext.current
    var webBusy by remember { mutableStateOf(false) }
    var webMessage by remember { mutableStateOf<String?>(null) }
    var confirmWebImport by remember { mutableStateOf(false) }
    var variants by remember { mutableStateOf<List<WebRecipe>>(emptyList()) }
    suspend fun applyWeb(result: WebRecipe) {
        // Persist all recognized fields together, before optional image downloads.
        val recognizedSteps = result.steps.flatMap(::splitSteps)
        onUpdate { current ->
            current.copy(
                title = result.title.ifBlank { current.title },
                ingredients = if (result.ingredients.isNotEmpty()) result.ingredients.joinToString("\n") else current.ingredients,
                method = if (recognizedSteps.isNotEmpty()) recognizedSteps.joinToString("\n") else current.method,
                fetchedSteps = null,
                source = result.source
            )
        }
        val base = if (result.ingredients.isNotEmpty() && result.steps.isNotEmpty())
            "Pobrano przepis. ${result.detection}. Sprawdź treść i zapisz."
        else "Rozpoznano tylko część przepisu. Uzupełnij brakujące pola ręcznie."
        webMessage = base
        if (autoPhotos) {
            if (result.imageUrls.isEmpty()) {
                webMessage = "$base Nie znaleziono zdjęć."
                return
            }
            val created = mutableListOf<String>()
            var handedOff = false
            try {
                webMessage = "$base Pobieranie zdjęć…"
                val failed = importWebPhotos(webContext, result, photos, created)
                onAddWebPhotos(created.toList())
                handedOff = true
                webMessage = "$base Dodano zdjęcia: ${created.size}." +
                    (if (failed > 0) " Niektórych zdjęć nie udało się pobrać." else "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                webMessage = "$base Nie udało się pobrać zdjęć."
            } finally {
                if (!handedOff) created.forEach { path -> runCatching { File(path).delete() } }
            }
        }
    }
    fun fetchRecipe() {
        val link = source.trim()
        webBusy = true; webMessage = null
        scope.launch {
            try {
                val result = fetchWebRecipe(webContext, link, includeImages = autoPhotos)
                if (result.variants.size > 1) variants = result.variants
                else applyWeb(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                webMessage = e.localizedMessage ?: "Nie udało się pobrać przepisu."
            } finally { webBusy = false }
        }
    }
    // A real screen, not an outside-click dismissible Dialog window.
    BackHandler(enabled = !confirmDiscard && !confirmWebImport && variants.isEmpty()) { onPause() }
    Scaffold(containerColor = Bg, modifier = Modifier.fillMaxSize().imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(if (draft.originalId == null) "Nowy przepis" else "Edytuj przepis") },
                navigationIcon = { IconButton(onClick = onPause) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wróć – zachowaj szkic") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Panel)
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(Panel).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Szkic zapisywany automatycznie", color = Muted, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { confirmDiscard = true }, enabled = !webBusy) { Text("Odrzuć szkic", color = Color(0xFFFF9999)) }
                    Button(modifier = Modifier.weight(1f),
                        enabled = !webBusy && title.isNotBlank() && ingredients.isNotBlank() && method.isNotBlank(),
                        onClick = {
                            val steps = preparedSteps
                            val newIngredients = ingredients.lines().map { it.trim() }.filter { it.isNotBlank() }
                            onSave(Recipe(
                                id = draft.id, title = title.trim(), category = cat,
                                ingredients = newIngredients, steps = steps,
                                photo = photos.firstOrNull(), photos = photos, source = source.trim(),
                                favorite = initial?.favorite ?: false,
                                adjustedIngredients = if (initial != null && initial.calculationApplied && newIngredients == initial.ingredients) initial.adjustedIngredients else emptyList(),
                                calculationApplied = initial != null && initial.calculationApplied && newIngredients == initial.ingredients
                            ))
                        }) { Text("Zapisz") }
                }
            }
        }
    ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = source, onValueChange = { value -> onUpdate { it.copy(source = value) }; webMessage = null },
                    enabled = !webBusy, label = { Text("Źródło (link internetowy)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().toggleable(value = autoPhotos, enabled = !webBusy,
                    role = Role.Checkbox, onValueChange = { checked -> onUpdate { it.copy(autoPhotos = checked) } }), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = autoPhotos, onCheckedChange = null, enabled = !webBusy)
                    Spacer(Modifier.width(10.dp)); Text("Pobierz także zdjęcia (do 4)", fontSize = 14.sp)
                }
                OutlinedButton(onClick = {
                    if (title.isNotBlank() || ingredients.isNotBlank() || method.isNotBlank()) confirmWebImport = true else fetchRecipe()
                }, enabled = source.isNotBlank() && !webBusy, modifier = Modifier.fillMaxWidth()) {
                    if (webBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.Download, null)
                    Spacer(Modifier.width(6.dp)); Text(if (webBusy) "Pobieranie…" else "Pobierz przepis z linku")
                }
                webMessage?.let { Text(it, color = Color.LightGray, fontSize = 13.sp) }
                HorizontalDivider(color = Border)
                OutlinedTextField(value = title, onValueChange = { value -> onUpdate { it.copy(title = value) } }, enabled = !webBusy, label = { Text("Nazwa przepisu") }, minLines = 2, maxLines = 2, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                    OutlinedTextField(value = cat, onValueChange = {}, readOnly = true, label = { Text("Kategoria") }, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        categories.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { onUpdate { current -> current.copy(category = it) }; expanded = false }) }
                    }
                }
                OutlinedTextField(value = ingredients, onValueChange = { value -> onUpdate { it.copy(ingredients = value) } }, enabled = !webBusy, label = { Text("Składniki — każdy w osobnej linii") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = method, onValueChange = { value -> onUpdate { it.copy(method = value) } }, enabled = !webBusy, label = { Text("Sposób przygotowania") }, supportingText = { Text("Nowe zdanie lub wiersz = nowy krok · Liczba kroków: ${preparedSteps.size}") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = onPickPhoto, enabled = !webBusy, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.AddPhotoAlternate, null); Spacer(Modifier.width(6.dp)); Text("Dodaj zdjęcia") }
                Text(if (photos.isNotEmpty()) "Dodane zdjęcia: ${photos.size} · pierwsze będzie miniaturką" else "Nie wybrano zdjęć", color = Color.LightGray, fontSize = 12.sp)
                if (photos.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(photos, key = { it }) { path ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                RecipeThumbnail(path, Modifier.size(82.dp))
                                IconButton(onClick = { onRemovePhoto(path) }, enabled = !webBusy) {
                                    Icon(Icons.Default.DeleteOutline, "Usuń zdjęcie", tint = Color(0xFFFF7777))
                                }
                            }
                        }
                    }
                }
            }
    }
    if (confirmDiscard) {
        AlertDialog(onDismissRequest = { confirmDiscard = false },
            title = { Text("Odrzucić szkic?") },
            text = { Text("Niezapisane zmiany zostaną usunięte. Zapisany wcześniej przepis pozostanie bez zmian.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDiscard() }) { Text("Odrzuć") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Zachowaj") } })
    }
    if (variants.isNotEmpty()) {
        AlertDialog(onDismissRequest = { variants = emptyList() },
            title = { Text("Wybierz wariant przepisu") },
            text = { LazyColumn(Modifier.heightIn(max = 350.dp)) {
                items(variants) { result ->
                    Column(Modifier.fillMaxWidth().clickable {
                        variants = emptyList()
                        webBusy = true
                        scope.launch { try { applyWeb(result) } finally { webBusy = false } }
                    }.padding(vertical = 12.dp)) {
                        Text(result.variantLabel, fontWeight = FontWeight.SemiBold)
                        Text("${result.ingredients.size} składników · ${result.steps.flatMap(::splitSteps).size} kroków", color = Muted, fontSize = 13.sp)
                    }
                    HorizontalDivider(color = Border)
                }
            } },
            confirmButton = { TextButton(onClick = { variants = emptyList() }) { Text("Anuluj") } })
    }
    if (confirmWebImport) {
        AlertDialog(onDismissRequest = { confirmWebImport = false },
            title = { Text("Zastąpić treść przepisu?") },
            text = { Text("Pobranie z internetu zastąpi rozpoznaną nazwę, składniki i przygotowanie. Kategoria i dotychczasowe zdjęcia pozostaną; nowe zdjęcia zostaną dodane, jeśli opcja jest zaznaczona.") },
            confirmButton = { TextButton(onClick = { confirmWebImport = false; fetchRecipe() }) { Text("Pobierz") } },
            dismissButton = { TextButton(onClick = { confirmWebImport = false }) { Text("Anuluj") } })
    }
}

private data class IngredientAmount(val original: String, val quantity: Double, val unit: String, val name: String, val parsed: Boolean)

private fun parseIngredient(line: String): IngredientAmount {
    val regex = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*([^\d\s]+)?\s*(.*)$""")
    val match = regex.find(line)
    if (match == null) return IngredientAmount(line, 1.0, "szt.", line.trim(), false)
    val qty = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 1.0
    var unit = match.groupValues[2].lowercase()
    var name = match.groupValues[3].trim()
    val known = setOf("kg", "g", "dag", "mg", "l", "ml", "szt", "szt.", "łyżka", "łyżki", "łyżeczk", "łyżeczka", "łyżeczki", "szkl", "szklanka", "szklanki", "opak", "opak.")
    if (unit.isBlank() || unit !in known) {
        if (unit.isNotBlank()) name = (unit + " " + name).trim()
        unit = "szt."
    }
    return IngredientAmount(line, qty, unit, name, true)
}

private fun formatQty(value: Double): String = if (kotlin.math.abs(value - value.toLong()) < 0.0001) value.toLong().toString() else String.format(java.util.Locale("pl", "PL"), "%.2f", value).trimEnd('0').trimEnd(',')

@Composable
fun CalculatorScreen(recipe: Recipe, onBack: () -> Unit, onApply: (List<String>) -> Unit, onClear: () -> Unit) {
    var fromType by remember { mutableStateOf("Tortownica") }
    var toType by remember { mutableStateOf("Tortownica") }
    var fromA by remember { mutableStateOf("20") }; var fromB by remember { mutableStateOf("20") }
    var toA by remember { mutableStateOf("24") }; var toB by remember { mutableStateOf("24") }
    val ratio = runCatching {
        fun area(type: String, a: Double, b: Double): Double {
            require(a > 0 && a.isFinite() && (type == "Tortownica" || (b > 0 && b.isFinite())))
            return if (type == "Tortownica") PI * a * a / 4 else a * b
        }
        area(toType, toA.replace(",", ".").toDouble(), toB.replace(",", ".").toDouble()) /
            area(fromType, fromA.replace(",", ".").toDouble(), fromB.replace(",", ".").toDouble())
    }.getOrNull()?.takeIf { it > 0 && it.isFinite() }
    val calculated = remember(recipe.ingredients, ratio) {
        recipe.ingredients.map { line ->
            val p = parseIngredient(line)
            if (ratio == null || !p.parsed) line else "${formatQty(p.quantity * ratio)} ${p.unit} ${p.name}".trim()
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = White) }
                Text("Kalkulator foremek", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Text("Przepis: ${recipe.title}", color = Color.LightGray)
        }
        item { Text("Forma z przepisu", color = Accent, fontWeight = FontWeight.Bold) }
        item { FormFields(fromType, { fromType = it }, fromA, { fromA = it }, fromB, { fromB = it }) }
        item { Text("Moja forma", color = Accent, fontWeight = FontWeight.Bold) }
        item { FormFields(toType, { toType = it }, toA, { toA = it }, toB, { toB = it }) }
        item {
            Text("Przeliczone składniki", color = Accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            calculated.forEachIndexed { i, value ->
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(recipe.ingredients[i], color = White)
                    Text(value, color = Accent, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = Color.DarkGray)
            }
        }
        item {
            Button(onClick = { onApply(calculated) }, enabled = ratio != null, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text("Przenieś do przepisu")
            }
            OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Clear, null); Spacer(Modifier.width(8.dp)); Text("Wyczyść")
            }
            Text("Wyczyść usuwa zapisane przeliczenia z widoku przepisu.", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun FormFields(type: String, onType: (String) -> Unit, a: String, onA: (String) -> Unit, b: String, onB: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = type == "Tortownica", onClick = { onType("Tortownica") }, label = { Text("Tortownica") })
        Spacer(Modifier.width(8.dp))
        FilterChip(selected = type == "Blacha", onClick = { onType("Blacha") }, label = { Text("Blacha") })
    }
    OutlinedTextField(value = a, onValueChange = onA, label = { Text(if (type == "Tortownica") "Średnica (cm)" else "Długość (cm)") }, modifier = Modifier.fillMaxWidth())
    if (type == "Blacha") OutlinedTextField(value = b, onValueChange = onB, label = { Text("Szerokość (cm)") }, modifier = Modifier.fillMaxWidth())
}

private const val ADMIN_COOKIE = "__Host-recipe_admin="
private const val SERVER_ORIGIN = "https://app.moje-przepisy.workers.dev"
private fun shareId(url: String): String? {
    val prefix = "$SERVER_ORIGIN/?share="
    if (!url.startsWith(prefix)) return null
    return url.removePrefix(prefix).takeIf {
        it.matches(Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))
    }
}

private class AdminLoginRequired(reason: String) : Exception(reason)

private fun serverRequest(path: String, body: JSONObject? = null, token: String = "", method: String = if (body == null) "GET" else "POST"): JSONObject {
    val connection = java.net.URL(SERVER_ORIGIN + "/api/" + path).openConnection() as java.net.HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        if (path.startsWith("admin/")) {
            connection.setRequestProperty("Origin", SERVER_ORIGIN)
            if (path == "admin/login") {
                require(token.isNotBlank() && token.all { it.code in 32..126 }) { "Sprawdź klucz administratora. Wklej sam klucz bez dodatkowych znaków." }
                connection.setRequestProperty("Authorization", "Bearer " + token)
            } else {
                if (!token.startsWith(ADMIN_COOKIE)) throw AdminLoginRequired("Zaloguj się ponownie.")
                connection.setRequestProperty("Cookie", token)
            }
        }
        connection.requestMethod = method
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = connection.responseCode
        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        val result = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        if (path.startsWith("share/") && code == 404) error("Link wygasł lub nie istnieje.")
        if (path == "share" && code == 413) error("Przepis przekracza 700 kB. Wyślij plik .prze.")
        if (path == "share" && code == 429) error("Osiągnięto limit linków. Wyślij plik .prze.")
        if (code == 401) throw AdminLoginRequired(if (path == "admin/login") "Nieprawidłowy klucz administratora." else "Sesja wygasła. Zaloguj się ponownie.")
        check(code in 200..299) { result.optString("error", "Błąd HTTP " + code) }
        if (path == "admin/login") {
            val session = connection.getHeaderField("Set-Cookie").orEmpty().substringBefore(';').trim()
            check(result.optBoolean("ok") && session.startsWith(ADMIN_COOKIE) && session.length > ADMIN_COOKIE.length) {
                "Serwer nie zwrócił sesji administratora."
            }
            result.put("session", session)
        }
        return result
    } finally { connection.disconnect() }
}

private data class ServerEntry(val id: String, val title: String, val category: String)

private object AdminCredential {
    private const val alias = "recipe_admin_aes"
    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? javax.crypto.SecretKey)?.let { return it }
        return javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(android.security.keystore.KeyGenParameterSpec.Builder(alias,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        }.generateKey()
    }
    fun read(context: Context): String = runCatching {
        val p = context.getSharedPreferences("admin_secure", Context.MODE_PRIVATE)
        if (p.contains("token")) p.edit().remove("token").apply()
        val raw = Base64.decode(p.getString("session", "") ?: "", Base64.DEFAULT)
        require(raw.size > 28)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, raw.copyOfRange(0,12)))
        String(cipher.doFinal(raw.copyOfRange(12,raw.size)), Charsets.UTF_8)
    }.getOrDefault("")
    fun save(context: Context, token: String) {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
        val raw = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences("admin_secure", Context.MODE_PRIVATE).edit().putString("session", Base64.encodeToString(raw, Base64.NO_WRAP)).apply()
    }
    fun clear(context: Context) { context.getSharedPreferences("admin_secure", Context.MODE_PRIVATE).edit().clear().apply() }
}

@Composable
private fun ServerRecipesScreen(mode: String, local: List<Recipe>, onBack: () -> Unit, onImported: (List<Recipe>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val admin = mode == "serverAdmin"
    val exporting = mode == "serverExport"
    var unread by remember { mutableStateOf<Int?>(null) }
    var inbox by remember { mutableStateOf(false) }
    var adminTab by remember { mutableStateOf("pending") }
    var token by remember { mutableStateOf(if (admin) AdminCredential.read(context) else "") }
    var password by remember { mutableStateOf("") }
    var rememberLogin by remember { mutableStateOf(true) }
    var entries by remember { mutableStateOf<List<ServerEntry>>(if (exporting) local.map { ServerEntry(it.id,it.title,it.category) } else emptyList()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var search by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    var previewId by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    fun logout() {
        AdminCredential.clear(context)
        token = ""; password = ""; unread = null; inbox = false
        entries = emptyList(); preview = null; editing = false; deleting = false
        search = ""; message = ""; adminTab = "pending"
    }
    fun run(task: suspend () -> Unit) {
        if (busy) return
        busy = true; message = ""
        scope.launch {
            try { task() }
            catch (e: CancellationException) { throw e }
            catch (e: AdminLoginRequired) { logout(); message = e.message.orEmpty() }
            catch (e: Exception) { message = e.localizedMessage ?: "Błąd połączenia" }
            finally { busy = false }
        }
    }
    suspend fun load() {
        val result = withContext(Dispatchers.IO) { serverRequest(if (admin) "admin/" + adminTab else "recipes", token = token.trim()) }
        val a = result.getJSONArray("recipes")
        entries = (0 until a.length()).map { a.getJSONObject(it).let { o -> ServerEntry(o.getString("id"),o.getString("title"),o.getString("category")) } }
        if (admin) unread = result.optInt("unread", 0)
    }
    fun login() {
        if (busy || password.isBlank()) return
        val input = password.trim()
        val persist = rememberLogin
        run {
            val session = withContext(Dispatchers.IO) {
                serverRequest("admin/login", JSONObject().put("remember", persist), input).getString("session")
            }
            password = ""
            token = session
            AdminCredential.clear(context)
            val saved = !persist || runCatching { AdminCredential.save(context, session) }.isSuccess
            load()
            if (!saved) message = "Zalogowano bez zapamiętywania sesji na tym urządzeniu."
        }
    }
    LaunchedEffect(mode) { if (!exporting && (!admin || token.isNotBlank())) run { load() } }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, enabled = !busy) { Text("Wróć") }
            Text(if (admin) "Administrator" else if (exporting) "Eksport na serwer" else "Import z serwera", fontSize = 19.sp)
        }
        if (admin && token.isBlank()) {
            val keyboard = androidx.compose.ui.platform.LocalFocusManager.current
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding()) {
                OutlinedTextField(password, { password = it; message = "" }, enabled = !busy,
                    label = { Text("Klucz administratora") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { keyboard.clearFocus(); login() }),
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(rememberLogin, { rememberLogin = it }, enabled = !busy)
                    Text("Zapamiętaj logowanie")
                }
                Button(onClick = { keyboard.clearFocus(); login() }, enabled = !busy && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "Logowanie…" else "Zaloguj")
                }
                if (message.isNotBlank()) Text(message, color = Accent)
            }
            return@Column
        }
        if (admin) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Zalogowano", color = Accent, modifier = Modifier.weight(1f))
            TextButton(onClick = { run { load() } }, enabled = !busy) { Text("Odśwież") }
            TextButton(onClick = { logout() }, enabled = !busy) { Text("Wyloguj") }
        }
        if (admin && unread != null) {
            TextButton({ inbox = true }, enabled = !busy) { Text("Wiadomości · $unread nieprzeczytanych") }
            if (inbox) MessageBox(token.trim(), { unread = it }) { inbox = false }
        }
        if (admin) Row(Modifier.fillMaxWidth()) {
            listOf("published" to "Wszystkie przepisy", "pending" to "Do zatwierdzenia").forEach { (tab, label) ->
                TextButton(modifier = Modifier.weight(1f), enabled = !busy && token.isNotBlank(), onClick = { adminTab = tab; entries = emptyList(); run { load() } }) { Text(label, color = if (adminTab == tab) Accent else Muted) }
            }
        }
        OutlinedTextField(search, { search = it }, label = { Text("Szukaj przepisu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = Accent)
        if (admin && !busy && entries.isEmpty() && message.isBlank()) Text(if (adminTab == "pending") "Brak przepisów do zatwierdzenia." else "Brak opublikowanych przepisów.", color = Muted)
        if (!admin) Row {
            TextButton(onClick = { selected = entries.map { it.id }.toSet() }, enabled = !busy) { Text("Wszystkie") }
            TextButton(onClick = { selected = emptySet() }, enabled = !busy) { Text("Wyczyść") }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(entries.filter { (it.title + " " + it.category).contains(search, true) }, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!admin) Checkbox(item.id in selected, { selected = if (it) selected + item.id else selected - item.id }, enabled = !busy)
                    Column(Modifier.weight(1f)) { Text(item.title); Text(item.category, color = Muted, fontSize = 12.sp) }
                    if (!exporting) TextButton(onClick = { run {
                        previewId = item.id
                        preview = withContext(Dispatchers.IO) { serverRequest((if (admin) "admin/" else "") + "recipes/" + item.id, token = token.trim()) }
                    } }, enabled = !busy) { Text("Podgląd") }
                }
                HorizontalDivider()
            }
        }
        if (!admin) Button(enabled = selected.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth(), onClick = { run {
            if (exporting) {
                var sent = 0
                for (recipe in local.filter { it.id in selected }) {
                    try { withContext(Dispatchers.IO) { serverRequest("recipes", recipeToJson(recipe, context, true)) }; sent++; selected = selected - recipe.id }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error("Wysłano: " + sent + ". " + recipe.title + ": " + e.localizedMessage) }
                }
                message = "Wysłano do zatwierdzenia: " + sent
            } else {
                val imported = withContext(Dispatchers.IO) {
                    val array = JSONArray()
                    selected.forEach { array.put(serverRequest("recipes/" + it)) }
                    importRecipes(array.toString(), context)
                }
                onImported(imported); selected = emptySet()
            }
        } }) { Text(if (exporting) "Wyślij na serwer" else "Importuj zaznaczone") }
    }
    preview?.let { item ->
        if (editing) {
            var title by remember(item) { mutableStateOf(item.optString("title")) }
            var category by remember(item) { mutableStateOf(item.optString("category")) }
            var ingredients by remember(item) { mutableStateOf(jsonLines(item.opt("ingredients")).joinToString("\n")) }
            var steps by remember(item) { mutableStateOf(jsonLines(item.opt("steps")).joinToString("\n")) }
            var source by remember(item) { mutableStateOf(item.optString("source")) }
            AlertDialog(onDismissRequest = { if (!busy) editing = false }, title = { Text("Edytuj przepis") }, text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    OutlinedTextField(title, { title = it }, label = { Text("Nazwa") })
                    Text("Kategoria")
                    listOf("Ciasta i desery","Torty","Dania główne","Przekąski","Śniadania","Zupy","Sałatki").forEach { cat -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(category == cat, { category = cat }); Text(cat) } }
                    OutlinedTextField(ingredients, { ingredients = it }, label = { Text("Składniki") })
                    OutlinedTextField(steps, { steps = it }, label = { Text("Przygotowanie") })
                    OutlinedTextField(source, { source = it }, label = { Text("Źródło") })
                    if (message.isNotBlank()) Text(message, color = Accent)
                }
            }, confirmButton = { TextButton(enabled = !busy && title.isNotBlank() && ingredients.isNotBlank() && steps.isNotBlank(), onClick = { run {
                val payload = JSONObject(item.toString()).put("title", title.trim()).put("category", category).put("ingredients", JSONArray(ingredients.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("steps", JSONArray(steps.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("source", source)
                withContext(Dispatchers.IO) { serverRequest("admin/recipes/" + previewId, payload, token.trim(), "PUT") }; editing = false; preview = null; load()
            } }) { Text("Zapisz") } }, dismissButton = { TextButton(enabled = !busy, onClick = { editing = false }) { Text("Anuluj") } })
        } else if (deleting) {
            AlertDialog(onDismissRequest = { if (!busy) deleting = false }, title = { Text("Usunąć przepis z serwera?") }, text = { Text(item.optString("title") + "\n" + message) }, confirmButton = { TextButton(enabled = !busy, onClick = { run { withContext(Dispatchers.IO) { serverRequest("admin/recipes/" + previewId, token = token.trim(), method = "DELETE") }; deleting = false; preview = null; load() } }) { Text("Usuń") } }, dismissButton = { TextButton(enabled = !busy, onClick = { deleting = false }) { Text("Anuluj") } })
        } else AlertDialog(onDismissRequest = { if (!busy) preview = null }, title = { Text(item.optString("title")) },
            text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                Text(jsonLines(item.opt("ingredients")).joinToString("\n")); Spacer(Modifier.height(12.dp)); Text(jsonLines(item.opt("steps")).joinToString("\n\n"))
            } }, confirmButton = { if (admin && adminTab == "pending") TextButton(enabled = !busy, onClick = { run {
                withContext(Dispatchers.IO) { serverRequest("admin/recipes/" + previewId + "/approve", JSONObject(), token.trim()) }; preview = null; load()
            } }) { Text("Zatwierdź") } else TextButton(onClick = { preview = null }) { Text("Zamknij") } },
            dismissButton = { if (admin && adminTab == "pending") Row { TextButton(enabled = !busy, onClick = { preview = null }) { Text("Zamknij") }
                TextButton(enabled = !busy, onClick = { run {
                    withContext(Dispatchers.IO) { serverRequest("admin/recipes/" + previewId + "/reject", JSONObject(), token.trim()) }; preview = null; load()
                } }) { Text("Odrzuć") } } else if (admin && adminTab == "published") Row { TextButton(enabled = !busy, onClick = { message = ""; editing = true }) { Text("Edytuj") }; TextButton(enabled = !busy, onClick = { message = ""; deleting = true }) { Text("Usuń") } } })
    }
}

@Composable
private fun ContactForm(close: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    AlertDialog(onDismissRequest = { if (!sending) close() },
        title = { Text("Kontakt z administratorem") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Zgłoś błąd lub zaproponuj zmianę. Nie podawaj haseł ani danych prywatnych.")
            OutlinedTextField(title, { title = it.take(100).trimEnd { c -> c.isHighSurrogate() } }, enabled = !sending,
                singleLine = true, label = { Text("Tytuł") }, supportingText = { Text("${title.length}/100") })
            OutlinedTextField(description, { description = it.take(2000).trimEnd { c -> c.isHighSurrogate() } }, enabled = !sending,
                minLines = 4, maxLines = 7, label = { Text("Opis") }, supportingText = { Text("${description.length}/2000") })
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        dismissButton = { TextButton(close, enabled = !sending) { Text("Anuluj") } },
        confirmButton = { Button(enabled = !sending && title.isNotBlank() && description.isNotBlank(), onClick = {
            sending = true
            error = ""
            val body = JSONObject().put("title", title.trim()).put("description", description.trim()).put("platform","Android").put("version","8")
            scope.launch {
                try {
                    check(withContext(Dispatchers.IO) { serverRequest("messages", body).optBoolean("ok") }) { "Brak potwierdzenia wysyłki" }
                    Toast.makeText(context, "Wiadomość wysłana", Toast.LENGTH_LONG).show()
                    close()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.localizedMessage ?: "Nie udało się wysłać wiadomości" }
                finally { sending = false }
            }
        }) { Text(if (sending) "Wysyłanie…" else "Wyślij") } })
}

@Composable
private fun MessageBox(key: String, onCount: (Int) -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(0) }
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    fun refresh(target: Int, item: JSONObject? = null, remove: Boolean = false) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (item != null) serverRequest("admin/messages/" + item.getLong("id"), token = key, method = if (remove) "DELETE" else "POST")
                    serverRequest("admin/messages?page=$target", token = key)
                }
                val list = result.getJSONArray("messages")
                rows = List(list.length()) { list.getJSONObject(it) }
                onCount(result.getInt("unread"))
                selected = if (remove) null else item
                page = target
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.localizedMessage ?: "Błąd połączenia" }
            finally { busy = false }
        }
    }
    LaunchedEffect(key) { refresh(0) }
    AlertDialog(onDismissRequest = { if (!busy) { if (selected == null) close() else selected = null } },
        title = { Text("Wiadomości") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            if (busy) LinearProgressIndicator()
            if (error.isNotEmpty()) Text(error)
            val item = selected
            if (item != null) {
                Text(item.getString("title"), fontWeight = FontWeight.Bold)
                Text(item.getString("description"), modifier = Modifier.padding(vertical = 12.dp))
                TextButton({ confirm = true }, enabled = !busy) { Text("Usuń wiadomość") }
                if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Usunąć wiadomość?") },
                    confirmButton = { TextButton({ confirm = false; refresh(if (page > 0 && rows.size == 1) page - 1 else page, item, true) }) { Text("Usuń") } },
                    dismissButton = { TextButton({ confirm = false }) { Text("Anuluj") } })
            } else {
                if (!busy && rows.isEmpty() && error.isEmpty()) Text("Brak wiadomości")
                rows.take(20).forEach { row ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = !busy) { refresh(page, row) }.padding(vertical = 10.dp)) {
                        Text((if (row.getInt("seen") == 0) "● " else "") + row.getString("title"), fontWeight = FontWeight.Bold)
                        Text(row.getString("platform") + " ver." + row.getString("version") + " · " +
                            java.text.DateFormat.getDateTimeInstance(3,3).format(java.util.Date(row.getLong("created"))), fontSize = 12.sp)
                    }
                    HorizontalDivider()
                }
                Row {
                    if (page > 0) TextButton({ refresh(page - 1) }, enabled = !busy) { Text("Nowsze") }
                    if (rows.size > 20) TextButton({ refresh(page + 1) }, enabled = !busy) { Text("Starsze") }
                }
            }
        } },
        confirmButton = { TextButton({ if (selected == null) close() else selected = null }, enabled = !busy) { Text(if (selected == null) "Zamknij" else "Wróć") } })
}

@Composable
private fun RecipeUpdatePanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0) }
    val version = info.versionName ?: "?"
    val code = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var download by remember { mutableStateOf<String?>(null) }
    Text("Zainstalowana wersja: $version", color = Muted, fontSize = 14.sp)
    SettingsRow(Icons.Default.Refresh, if (checking) "Sprawdzanie..." else "Sprawdź aktualizacje", !checking) {
        checking = true
        download = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val connection = java.net.URL("https://api.github.com/repos/mcoolw2-oss/Przepisy/releases/latest").openConnection() as java.net.HttpURLConnection
                    connection.connectTimeout = 10000
                    connection.readTimeout = 10000
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    try {
                        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        val body = json.optString("body")
                        val latestCode = Regex("versionCode: ([0-9]+)").find(body)?.groupValues?.get(1)?.toLongOrNull()
                            ?: error("Brak informacji o wersji")
                        val latestVersion = Regex("versionName: ([0-9.]+)").find(body)?.groupValues?.get(1) ?: error("Brak numeru wersji")
                        val assets = json.getJSONArray("assets")
                        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.first { it.optString("name") == "Moje_przepisy.apk" }
                        Triple(latestCode, latestVersion, apk.getString("browser_download_url"))
                    } finally { connection.disconnect() }
                }
                if (result.first > code) {
                    download = result.third
                    message = "Dostępna jest nowa wersja: ${result.second}. Zainstalowana: $version."
                } else message = "Masz aktualną wersję aplikacji ($version)."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = "Nie udało się sprawdzić aktualizacji. Spróbuj ponownie później." }
            finally { checking = false }
        }
    }
    if (message != null) AlertDialog(
        onDismissRequest = { message = null },
        title = { Text("Aktualizacje") },
        text = { Text(message.orEmpty()) },
        confirmButton = {
            TextButton(onClick = {
                val url = download
                message = null
                if (url != null) {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    catch (e: Exception) { Toast.makeText(context, "Nie można otworzyć pobierania", Toast.LENGTH_SHORT).show() }
                }
            }) { Text(if (download != null) "Pobierz APK" else "OK") }
        },
        dismissButton = { if (download != null) TextButton(onClick = { message = null }) { Text("Anuluj") } }
    )
}

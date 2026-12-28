package pl.przepisy.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Separate local autosave: a draft is never visible as a saved recipe until Zapisz. */
internal data class RecipeDraft(
    val id: String,
    val originalId: String?,
    val title: String,
    val category: String,
    val ingredients: String,
    val method: String,
    val source: String,
    val photos: List<String>,
    val fetchedSteps: List<String>? = null,
    val autoPhotos: Boolean = true,
    val open: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("originalId", originalId ?: JSONObject.NULL)
        put("title", title); put("category", category)
        put("ingredients", ingredients); put("method", method); put("source", source)
        put("photos", JSONArray(photos))
        if (fetchedSteps != null) put("fetchedSteps", JSONArray(fetchedSteps))
        put("autoPhotos", autoPhotos); put("open", open)
    }

    companion object {
        fun create(recipe: Recipe?, defaultCategory: String): RecipeDraft = RecipeDraft(
            id = recipe?.id ?: UUID.randomUUID().toString(),
            originalId = recipe?.id,
            title = recipe?.title.orEmpty(),
            category = recipe?.category ?: defaultCategory,
            ingredients = recipe?.ingredients?.joinToString("\n").orEmpty(),
            method = recipe?.steps?.joinToString("\n").orEmpty(),
            source = recipe?.source.orEmpty(),
            photos = recipe?.let { saved -> saved.photos.ifEmpty { listOfNotNull(saved.photo) }.distinct() }.orEmpty()
        )

        fun fromJson(json: JSONObject): RecipeDraft {
            fun strings(key: String): List<String> = json.optJSONArray(key)?.let { a ->
                (0 until a.length()).map { a.getString(it) }
            }.orEmpty()
            return RecipeDraft(
                id = json.getString("id"),
                originalId = if (json.isNull("originalId")) null else json.getString("originalId"),
                title = json.getString("title"), category = json.getString("category"),
                ingredients = json.getString("ingredients"), method = json.getString("method"),
                source = json.optString("source"), photos = strings("photos"),
                fetchedSteps = if (json.has("fetchedSteps")) strings("fetchedSteps") else null,
                autoPhotos = json.optBoolean("autoPhotos", true),
                open = json.optBoolean("open", true)
            )
        }
    }
}

internal class RecipeDraftStore(context: Context) {
    private val prefs = context.getSharedPreferences("recipe_draft", Context.MODE_PRIVATE)

    fun load(): RecipeDraft? = prefs.getString("current", null)?.let { RecipeDraft.fromJson(JSONObject(it)) }

    // apply() keeps typing responsive and Android flushes pending writes at lifecycle boundaries.
    // Use synchronous commit for explicit save/discard and before deleting referenced photos.
    fun write(draft: RecipeDraft?, durable: Boolean = false): Boolean {
        val editor = prefs.edit()
        if (draft == null) editor.remove("current") else editor.putString("current", draft.toJson().toString())
        return if (durable) editor.commit() else { editor.apply(); true }
    }
}

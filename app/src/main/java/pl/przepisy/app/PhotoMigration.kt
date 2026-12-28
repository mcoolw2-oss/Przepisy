package pl.przepisy.app

import android.content.Context
import android.util.AtomicFile
import java.io.File

/** Existing pictures are normalized at their current path; a failed write preserves the old bytes. */
internal object PhotoMigration {
    fun normalizeExisting(context: Context, paths: Collection<String>): List<String> {
        val root = File(context.filesDir, "recipe_photos").canonicalFile
        return paths.distinct().filter { path ->
            runCatching {
                val source = File(path).canonicalFile
                // Never write outside the app-owned recipe photo directory.
                if (source.parentFile == root && source.isFile && !PhotoNormalizer.alreadyNormalized(source)) {
                    val bytes = PhotoNormalizer.normalize(source)
                    val file = AtomicFile(source)
                    val stream = file.startWrite()
                    try {
                        stream.write(bytes)
                        file.finishWrite(stream)
                    } catch (e: Exception) {
                        file.failWrite(stream)
                        throw e
                    }
                }
                Unit
            }.isFailure
        }
    }
}

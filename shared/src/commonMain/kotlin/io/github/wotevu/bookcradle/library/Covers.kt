package io.github.wotevu.bookcradle.library

import coil3.Image
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.size.Scale
import coil3.size.Size
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.formats.Converted
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Dispatchers
import okio.Path
import okio.Path.Companion.toPath

/** Book covers, loaded with Coil. Thumbnails are cached on disk, which the system may clear. */
object Covers {
    /** Tests provide covers here. */
    var source: ((Book) -> ByteArray?)? = null
    /** Tests can run where the system cannot do all that the loader expects. */
    var tune: ImageLoader.Builder.() -> Unit = {}
    private lateinit var context: PlatformContext
    /** Pictures are asked for from several threads; there must be one loader for the files. */
    private val lock = SynchronizedObject()
    private var made: ImageLoader? = null

    fun open(platform: PlatformContext) {
        context = platform
        synchronized(lock) {
            made?.shutdown()
            made = null
        }
    }

    /**
     * One loader for the app. It uses the app's HTTP client, so cover requests are authenticated
     * and renew the token.
     */
    val loader: ImageLoader
        get() = synchronized(lock) { made ?: make().also { made = it } }

    private fun make() =
        ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory(httpClient = { Web.client }))
                add(Picture.Factory())
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, .2).build() }
            .diskCache {
                DiskCache.Builder()
                    .fileSystem(disk)
                    .directory(Folders.cache / "cover-pictures")
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .simple()
            .apply { tune() }
            .build()

    /** A changed cover has a new stamp and so a new key. */
    private fun key(b: Book) =
        if (b.id < 0) "file-" + own(b).substringAfterLast('/')
        else "${b.id}-${b.coverStamp.filter { it.isDigit() }}"

    /** The cover extracted from a local book. The server is never asked for it. */
    private fun own(b: Book) = Files.row(b.id)?.cover ?: ""

    /** Request for [loader]. */
    fun ask(c: PlatformContext, b: Book): ImageRequest {
        val k = key(b)
        val given = if (b.id < 0) null else source?.invoke(b)
        return ImageRequest.Builder(c)
            .data(
                given
                    ?: if (b.id < 0)
                        own(b).let { p ->
                            Picture {
                                if (p.isEmpty()) null else disk.read(p.toPath()) { readByteArray() }
                            }
                        }
                    else if (!Keep.known) Picture { Copies.of(b.id)?.use { it.cover() } }
                    else Api(Keep.server).coverUrl(b.id)
            )
            .memoryCacheKey(k)
            .diskCacheKey(k)
            .size(Size.ORIGINAL)
            // Remove a failed image from the disk cache, or it would never be fetched again.
            .listener(onError = { _, _ -> loader.diskCache?.remove(k) })
            // Load test covers synchronously.
            .apply {
                if (given != null || b.id < 0 && source != null)
                    coroutineContext(Dispatchers.Unconfined)
            }
            .crossfade(!S.eink())
            .build()
    }

    /** The picture itself; null if there is none. */
    suspend fun load(c: PlatformContext, b: Book): Image? =
        (loader.execute(ask(c, b)) as? SuccessResult)?.image

    /** Request for a file's cover; null for a file known to have none. */
    fun askFile(c: PlatformContext, file: Path, size: Long, modified: Long): ImageRequest? {
        val k = "$file-$size-$modified"
        if (k in none) return null
        return ImageRequest.Builder(c)
            .data(Picture { Converted.cover(file) })
            .memoryCacheKey(k)
            .size(300, 300)
            .scale(Scale.FIT)
            .listener(onError = { _, _ -> none += k })
            .apply { if (source != null) coroutineContext(Dispatchers.Unconfined) }
            .crossfade(!S.eink())
            .build()
    }

    /** Files known to have no decodable cover. */
    @Volatile private var none = emptySet<String>()

    fun forget(b: Book) {
        val k = key(b)
        loader.memoryCache?.remove(MemoryCache.Key(k))
        loader.diskCache?.remove(k)
    }
}

/** Without the special bitmaps of a system that not everything can draw. */
internal expect fun ImageLoader.Builder.simple(): ImageLoader.Builder

package io.github.wotevu.bookcradle.library

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import okio.Buffer
import okio.FileNotFoundException

/**
 * A local image for Coil. [read] runs off the main thread, only for images being displayed; null if
 * there is none.
 */
class Picture(val read: () -> ByteArray?) {
    class Factory : Fetcher.Factory<Picture> {
        override fun create(data: Picture, options: Options, imageLoader: ImageLoader) =
            object : Fetcher {
                override suspend fun fetch(): FetchResult =
                    SourceFetchResult(
                        ImageSource(
                            Buffer()
                                .write(data.read() ?: throw FileNotFoundException("No picture")),
                            options.fileSystem,
                        ),
                        null,
                        DataSource.DISK,
                    )
            }
    }
}

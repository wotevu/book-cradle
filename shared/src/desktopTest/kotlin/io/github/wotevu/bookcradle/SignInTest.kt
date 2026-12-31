package io.github.wotevu.bookcradle

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.sun.net.httpserver.HttpServer
import io.github.wotevu.bookcradle.core.Db
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.desktop.DesktopFolders
import io.github.wotevu.bookcradle.desktop.DesktopStage
import io.github.wotevu.bookcradle.desktop.openDesktop
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Signing in to a made-up server in the only window there is on computers. */
@OptIn(ExperimentalTestApi::class)
class SignInTest {
    private val home = Files.createTempDirectory("cradle").toFile()
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val address
        get() = "http://127.0.0.1:${server.address.port}"

    @BeforeTest
    fun before() {
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { x ->
            val path = x.requestURI.path
            asked += path
            val sent = x.requestBody.readBytes().decodeToString()
            val (code, body) =
                when {
                    path.endsWith("/auth/login") ->
                        if ("open sesame" in sent)
                            200 to """{"accessToken":"a","refreshToken":"r"}"""
                        else 401 to "{}"
                    path.endsWith("/healthcheck") -> 200 to """{"data":{"version":"v3.6.0"}}"""
                    path.endsWith("/books") -> 200 to BOOKS
                    else -> 404 to "{}"
                }
            val b = body.encodeToByteArray()
            x.responseHeaders["Content-Type"] = "application/json"
            x.sendResponseHeaders(code, b.size.toLong())
            x.responseBody.use { it.write(b) }
        }
        server.start()
        DesktopFolders.open(File(home, "files"), File(home, "cache"))
        openDesktop()
    }

    @AfterTest
    fun after() {
        server.stop(0)
        Keep.forget()
        runBlocking { Db.close() }
        home.deleteRecursively()
    }

    private fun window(what: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val owner =
            object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
        setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                CradleWindow(DesktopStage({}) { null })
            }
        }
        try {
            what()
        } catch (e: Throwable) {
            // Closing the window in the middle of something would hide what went wrong.
            e.printStackTrace()
            throw e
        }
        owner.viewModelStore.clear()
    }

    private fun ComposeUiTest.press(words: String) {
        waitUntilAtLeastOneExists(hasText(words) and hasClickAction(), 10_000)
        onNode(hasText(words) and hasClickAction()).click()
    }

    private fun ComposeUiTest.fill(password: String) {
        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 3
        }
        listOf(address, "mira", password).forEachIndexed { i, t ->
            onAllNodes(hasSetTextAction())[i].performTextReplacement(t)
        }
        onAllNodes(hasText("Sign in") and hasClickAction()).onLast().click()
    }

    /** On the screen's thread, where the screens may be changed. */
    private fun SemanticsNodeInteraction.click() = performSemanticsAction(SemanticsActions.OnClick)

    @Test
    fun theIntroductionGoesOnAfterSigningIn() = window {
        press("Get started")
        onNode(hasText("Next") and hasClickAction()).assertIsNotEnabled()
        press("Sign in to Grimmory")
        // A wrong password says so and stays.
        fill("wrong")
        waitUntilAtLeastOneExists(hasText("Wrong name or password"), 10_000)
        fill("open sesame")
        waitUntilAtLeastOneExists(hasText("mira", substring = true), 10_000)
        waitUntilDoesNotExist(hasSetTextAction(), 10_000)
        onNode(hasText("Next") and hasClickAction()).assertIsEnabled()
        assertTrue(Keep.signedIn)
        // The list of books was asked for at once.
        waitUntil(timeoutMillis = 10_000) { asked.any { it.endsWith("/books") } }
        press("Skip")
        waitUntilAtLeastOneExists(hasText("The Lantern Keeper"), 10_000)
        assertEquals(address, Keep.server)
    }

    @Test
    fun homeShowsTheBooksAfterSigningIn() {
        S.welcomed.set(true)
        S.noServer.set(true)
        window {
            press("Sign in to a server")
            fill("open sesame")
            waitUntilAtLeastOneExists(hasText("The Lantern Keeper"), 10_000)
        }
    }

    private companion object {
        const val BOOKS =
            """[{"id":100,"title":"The Lantern Keeper","libraryName":"Novels","addedOn":"2026-12-01T10:00:00Z",
            "readStatus":"READING","lastReadTime":"2026-12-28T20:00:00Z","shelves":[],
            "epubProgress":{"percentage":12.0,"cfi":"","href":""},
            "primaryFile":{"id":500,"bookType":"EPUB","fileSizeKb":10,"fileName":"a.epub"},
            "metadata":{"title":"The Lantern Keeper","authors":["Mira Holt"]}}]"""
    }
}

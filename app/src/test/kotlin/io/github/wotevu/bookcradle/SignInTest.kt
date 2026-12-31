package io.github.wotevu.bookcradle

import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.shell.ShellActivity
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * The sign-in page: what it stores and what it does not, what can go wrong, and the way past it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class SignInTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null
    private lateinit var a: ShellActivity
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    @Volatile private var code = 200
    @Volatile private var version = "v3.6.0"
    @Volatile private var settings = "{}"
    @Volatile private var hello: MockResponse? = null
    private val secret = "made-up-77"

    @Before
    fun before() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.url.encodedPath
                    asked += p + " " + (request.body?.utf8() ?: "")
                    return if (p.endsWith("/login"))
                        MockResponse(
                            code = code,
                            body =
                                if (code == 200) """{"accessToken":"a2","refreshToken":"b2"}"""
                                else "{}",
                        )
                    else if (p.endsWith("/healthcheck"))
                        hello ?: MockResponse(body = """{"data":{"version":"$version"}}""")
                    else if (p.endsWith("/public-settings")) MockResponse(body = settings)
                    else MockResponse(body = "[]")
                }
            }
        server.start()
        Shown.library()
        Keep.forget()
        Keep.server = ""
        Keep.user = ""
    }

    @After
    fun after() {
        scenario?.close()
        server.close()
        Keep.forget()
        Keep.server = ""
        Keep.user = ""
        Keep.plain = false
        Covers.source = null
    }

    private fun open() {
        scenario?.close()
        scenario = ActivityScenario.launch(ShellActivity.signIn(app))
        scenario!!.onActivity {
            a = it
            shadowOf(it).setIsTaskRoot(false)
        }
        screen.waitForIdle()
    }

    private fun shown(s: String) =
        screen.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun part(s: String) =
        screen
            .onAllNodesWithText(s, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun type(name: String, s: String) =
        screen.onNode(hasContentDescription(name) and hasSetTextAction()).performTextReplacement(s)

    private fun press(s: String) {
        screen.onNode(hasText(s) and hasClickAction()).performScrollTo().performClick()
        screen.waitForIdle()
    }

    private fun fill() {
        type("Server address", server.url("/").toString())
        type("Username", " reader ")
        type("Password", secret)
    }

    @Test
    fun signingIn() {
        S.noServer.set(true)
        open()
        fill()
        press("Sign in")
        assertTrue(a.isFinishing)
        assertEquals("/api/v1/healthcheck ", asked[0])
        assertEquals(
            "/api/v1/auth/login" to true,
            asked[1].substringBefore(' ') to
                ("\"username\":\"reader\"" in asked[1] && secret in asked[1]),
        )
        assertEquals("b2", Keep.refresh)
        assertEquals("reader", Keep.user)
        assertEquals(server.url("/").toString().trimEnd('/'), Keep.server)
        assertFalse(S.noServer())
        assertTrue("the list of the server before is gone", Library.books.isEmpty())
    }

    @Test
    fun thePasswordStaysNowhere() {
        open()
        fill()
        screen.waitForIdle()
        // It is shown as dots and marked as a password.
        val field = screen.onNodeWithContentDescription("Password").fetchSemanticsNode().config
        assertEquals("•".repeat(secret.length), field[SemanticsProperties.EditableText].text)
        assertTrue(field.contains(SemanticsProperties.Password))
        press("Sign in")
        for (name in listOf("settings", "sign-in", "stops")) assertFalse(
            name,
            app.getSharedPreferences(name, 0).all.values.any { secret in "$it" },
        )
        assertFalse(secret in S.export())
        assertFalse(ShadowLog.getLogs().any { secret in "${it.msg}" })
        // Nor does Android keep it with the page when it puts the app away.
        open()
        fill()
        screen.waitForIdle()
        val kept = Bundle()
        scenario!!.onActivity {
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .callActivityOnSaveInstanceState(it, kept)
        }
        val p = android.os.Parcel.obtain()
        kept.writeToParcel(p, 0)
        val raw = p.marshall()
        p.recycle()
        assertFalse(String(raw, Charsets.UTF_16LE).contains(secret) || String(raw).contains(secret))
    }

    @Test
    fun whatCanGoWrong() {
        open()
        press("Sign in")
        assertTrue(shown("Please fill in all fields."))
        assertTrue(asked.isEmpty())
        fill()
        assertFalse(shown("Please fill in all fields."))
        code = 401
        press("Sign in")
        assertTrue(shown("Wrong name or password"))
        assertFalse(a.isFinishing)
        assertFalse(Keep.signedIn)
        type("Server address", "127.0.0.1:9")
        press("Sign in")
        assertTrue(shown("Can’t reach the server. Is this phone on your home network?"))
        assertFalse(a.isFinishing)
    }

    @Test
    fun singleSignOn() {
        open()
        fill()
        code = 401
        settings = """{"oidcEnabled":true,"oidcForceOnlyMode":false}"""
        press("Sign in")
        assertTrue(part("if you use that, your account needs a password too"))
        code = 403
        settings = """{"oidcEnabled":true,"oidcForceOnlyMode":true}"""
        press("Sign in")
        assertTrue(part("This server only allows single sign-on"))
    }

    @Test
    fun somethingElseNeverGetsThePassword() {
        open()
        fill()
        for (answer in
            listOf(
                MockResponse(body = "<html>Sign in with Authelia</html>"),
                MockResponse(code = 404, body = "{}"),
                MockResponse(body = "[]"),
            )) {
            hello = answer
            type("Password", secret)
            press("Sign in")
            assertTrue(part("There is no Grimmory server at this address"))
        }
        hello = MockResponse(code = 502)
        type("Password", secret)
        press("Sign in")
        assertTrue(shown("The server answered 502"))
        assertFalse(asked.any { secret in it })
        assertFalse(Keep.signedIn)
    }

    @Test
    fun anAddressAtHomeNeedsNoHttp() {
        val note = "This connection may not be encrypted"
        open()
        type("Server address", "books.example.org")
        assertFalse(part(note))
        type("Server address", "http://books.example.org")
        assertTrue(part(note))
        fill()
        type("Server address", "localhost:${server.port}")
        assertTrue(part(note))
        press("Sign in")
        assertTrue(a.isFinishing)
        assertEquals("http://localhost:${server.port}", Keep.server)
    }

    @Test
    fun theVersionOfTheServer() {
        version = "v3.4.1"
        Keep.server = server.url("/").toString().trimEnd('/')
        Keep.user = "reader"
        Keep.access = "a"
        Keep.refresh = "b"
        scenario =
            ActivityScenario.launch(
                ShellActivity.settings(app, io.github.wotevu.bookcradle.config.Page.SERVER)
            )
        screen.waitUntil(5_000) { part("Grimmory 3.4.1") }
        assertTrue(part("The filters need 3.6 or newer."))
    }

    @Test
    fun withoutAServerAndLater() {
        open()
        press("Use without a server")
        assertTrue(a.isFinishing)
        assertTrue(S.noServer())
        assertTrue(asked.isEmpty())
        assertTrue(Library.books.isEmpty())
        // The settings still lead to it.
        scenario!!.close()
        scenario =
            ActivityScenario.launch(
                ShellActivity.settings(app, io.github.wotevu.bookcradle.config.Page.SERVER)
            )
        scenario!!.onActivity {
            a = it
            shadowOf(it).setIsTaskRoot(false)
        }
        screen.waitForIdle()
        assertFalse(shown("Sign out"))
        while (shadowOf(app).nextStartedActivity != null) Unit
        press("Sign in to a server")
        assertEquals("sign-in", shadowOf(a).nextStartedActivity.getStringExtra("route"))
    }

    @Test
    fun signingOutOverABookBeginsAnew() {
        Keep.server = server.url("/").toString().trimEnd('/')
        Keep.user = "reader"
        Keep.access = "a"
        Keep.refresh = "b"
        scenario =
            ActivityScenario.launch(
                ShellActivity.settings(app, io.github.wotevu.bookcradle.config.Page.SERVER)
            )
        scenario!!.onActivity {
            a = it
            shadowOf(it).setIsTaskRoot(false)
        }
        screen.waitForIdle()
        while (shadowOf(app).nextStartedActivity != null) Unit
        press("Sign out")
        screen
            .onNode(hasText("Sign out") and hasClickAction() and hasAnyAncestor(isDialog()))
            .performScrollTo()
            .performClick()
        screen.waitForIdle()
        assertFalse(Keep.signedIn)
        assertTrue(asked.any { "/auth/logout" in it })
        val i = shadowOf(a).nextStartedActivity
        assertFalse(i.hasExtra("route"))
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }
}

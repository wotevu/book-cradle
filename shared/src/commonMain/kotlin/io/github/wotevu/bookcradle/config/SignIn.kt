package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.findServer
import io.github.wotevu.bookcradle.core.maybeOpen
import io.github.wotevu.bookcradle.core.why
import io.github.wotevu.bookcradle.library.NeedServer
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.Field
import io.github.wotevu.bookcradle.look.Hairline
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.TopBar
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.WIDEST
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * State of the sign-in screen. [note] is why sign-in failed. Not a data class, so that the password
 * cannot end up in a toString().
 */
class SignInState(
    val server: String,
    val user: String,
    val password: String,
    val busy: Boolean = false,
    val note: Note? = null,
    val done: Boolean = false,
) {
    /** An app message, or the server's. */
    class Note(val text: StringResource?, val said: String?)

    fun but(
        server: String = this.server,
        user: String = this.user,
        password: String = this.password,
        busy: Boolean = this.busy,
        note: Note? = this.note,
        done: Boolean = this.done,
    ) = SignInState(server, user, password, busy, note, done)
}

/**
 * Signs in to a server, or continues without one. The password is held only in memory until sent,
 * and never stored.
 */
class SignInViewModel : ViewModel() {
    private val now = MutableStateFlow(SignInState(Keep.server, Keep.user, ""))
    val state: StateFlow<SignInState> = now.asStateFlow()

    fun server(s: String) = now.update { it.but(server = s, note = null) }

    fun user(s: String) = now.update { it.but(user = s, note = null) }

    fun password(s: String) = now.update { it.but(password = s, note = null) }

    fun signIn() {
        val s = now.value
        if (s.busy || s.done) return
        val user = s.user.trim()
        if (s.server.isBlank() || user.isEmpty() || s.password.isEmpty()) {
            now.value = s.but(note = SignInState.Note(Res.string.set_fill_all, null))
            return
        }
        now.value = s.but(busy = true, note = null)
        Work.run(
            { Api(findServer(s.server).server).signIn(user, s.password) },
            { e ->
                now.update {
                    it.but(
                        busy = false,
                        note =
                            why(e).let { w ->
                                SignInState.Note(w, if (w == null) NeedServer.own(e) else null)
                            },
                    )
                }
            },
        ) {
            S.noServer.set(false)
            Library.clear()
            now.update { it.but(password = "", busy = false, done = true) }
        }
    }

    fun alone() {
        S.noServer.set(true)
        if (Library.books.isNotEmpty()) Library.clear()
        now.update { it.but(password = "", done = true) }
    }
}

/**
 * Sign-in screen. [onDone]: signed in, or chosen to go on without a server; Back changes nothing.
 */
@Composable
fun SignInPage(
    onDone: () -> Unit,
    onBack: () -> Unit,
    vm: SignInViewModel = viewModel { SignInViewModel() },
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onDone() }
    SignIn(state, vm, onBack)
}

@Composable
fun SignIn(state: SignInState, vm: SignInViewModel, onBack: () -> Unit) =
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val keys = LocalSoftwareKeyboardController.current
        val go = {
            keys?.hide()
            vm.signIn()
        }
        Column(Modifier.widthIn(max = WIDEST)) {
            TopBar(stringResource(Res.string.sign_in), onBack = onBack)
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(start = EDGE, end = EDGE, bottom = 24.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                AppMark(
                    96.dp,
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
                    rocking = state.busy,
                )
                Text(stringResource(Res.string.set_sign_in_text), color = Look.colors.soft)
                Named(Res.string.set_address) {
                    Field(
                        state.server,
                        vm::server,
                        stringResource(Res.string.set_address_hint),
                        action = ImeAction.Next,
                        name = it,
                        keyboard = KeyboardType.Uri,
                    )
                    if (maybeOpen(state.server))
                        Text(
                            stringResource(Res.string.set_address_open),
                            color = Look.colors.soft,
                            style = Look.type.small,
                        )
                }
                Named(Res.string.set_user) {
                    Field(
                        state.user,
                        vm::user,
                        it,
                        Modifier.semantics { contentType = ContentType.Username },
                        action = ImeAction.Next,
                        keyboard = KeyboardType.Email,
                    )
                }
                Named(Res.string.set_password) {
                    Field(
                        state.password,
                        vm::password,
                        it,
                        Modifier.semantics { contentType = ContentType.Password },
                        action = ImeAction.Go,
                        onAction = go,
                        keyboard = KeyboardType.Password,
                        hidden = true,
                    )
                }
                state.note?.let { n ->
                    Text(n.said ?: stringResource(n.text!!), color = Look.colors.red)
                }
                CradleButton(
                    stringResource(
                        if (state.busy) Res.string.set_signing_in else Res.string.sign_in
                    ),
                    go,
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    enabled = !state.busy,
                )
                Text(
                    stringResource(Res.string.set_password_about),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
                Hairline()
                CradleButton(
                    stringResource(Res.string.set_alone),
                    vm::alone,
                    Modifier.fillMaxWidth(),
                    ButtonKind.OUTLINED,
                    enabled = !state.busy,
                )
                Text(
                    stringResource(Res.string.set_alone_about),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
            }
        }
    }

@Composable
private fun Named(name: StringResource, field: @Composable (String) -> Unit) =
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        val n = stringResource(name)
        Text(n, color = Look.colors.soft, style = Look.type.smallStrong)
        field(n)
    }

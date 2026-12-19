package io.github.mcfreeman92.tvremote

import android.content.Context
import io.github.mcfreeman92.tvremote.data.IdentityVault
import io.github.mcfreeman92.tvremote.data.SavedTv
import io.github.mcfreeman92.tvremote.data.TvStore
import io.github.mcfreeman92.tvremote.net.FoundTv
import io.github.mcfreeman92.tvremote.net.NetworkWatcher
import io.github.mcfreeman92.tvremote.net.TvDiscovery
import io.github.mcfreeman92.tvremote.protocol.ClientIdentity
import io.github.mcfreeman92.tvremote.protocol.PairingSession
import io.github.mcfreeman92.tvremote.protocol.RemoteSession
import io.github.mcfreeman92.tvremote.protocol.TvRemoteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference

/**
 * Owns the connection to the TV and tells the UI the truth about it. It never reports [UiState.Connected] before the
 * TV said it is ready, and drops back as soon as the link breaks. It only runs while the app is on screen.
 */
class RemoteController(context: Context) : RemoteLink {
    private val appContext = context.applicationContext
    private val vault = IdentityVault(appContext)
    private val store = TvStore(appContext)
    private val discovery = TvDiscovery(appContext)
    private val network = NetworkWatcher(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<UiState>(UiState.Setup(emptyList(), searching = false))
    override val state: StateFlow<UiState> = _state.asStateFlow()

    private var mode: Job? = null
    private var identity: ClientIdentity? = null
    private val codes = Channel<String>(Channel.CONFLATED)
    private sealed interface Out {
        data class Key(val code: Int) : Out
        data class Text(val text: String) : Out
    }

    private val keys = Channel<Out>(KEY_BUFFER, BufferOverflow.DROP_OLDEST)

    private val _canType = MutableStateFlow(false)
    override val canType: StateFlow<Boolean> = _canType.asStateFlow()
    private val networkBack = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var session: RemoteSession? = null

    // ---- Lifecycle -------------------------------------------------------------------------------

    /** The app came to the foreground. */
    override fun start() {
        network.start(onAvailable = { networkBack.trySend(Unit) }, onLost = { session?.close() })
        if (mode?.isActive == true) return
        launchMode { enter() }
    }

    /** The app left the foreground: stop talking to the TV (a pairing in progress is kept, its code would expire). */
    override fun stop() {
        if (_state.value is UiState.Pairing) return network.stop()
        release()
    }

    /** Stops everything now, a pairing in progress included. */
    override fun release() {
        network.stop()
        mode?.cancel()
        mode = null
        session?.close()
    }

    /** Replaces whatever the controller was doing. The old job only gets cancelled: it writes no state after that. */
    private fun launchMode(block: suspend () -> Unit) {
        mode?.cancel()
        mode = scope.launch { block() }
    }

    private suspend fun enter() {
        val (id, created) = withContext(Dispatchers.IO) { vault.loadOrCreate() }
        identity = id
        if (created) store.clear() // a new identity: no TV knows it
        val saved = store.load()
        if (saved != null) connectLoop(saved) else setup()
    }

    // ---- Commands from the UI ------------------------------------------------------------------------

    /** Presses a key on the TV. Ignored unless the link is really up. */
    override fun press(keyCode: Int) {
        if (_state.value is UiState.Connected) keys.trySend(Out.Key(keyCode))
    }

    /** Text goes in only once the TV has announced a focused text field: before that it would be ignored. */
    override fun typeText(text: String) {
        if (_state.value is UiState.Connected && _canType.value) keys.trySend(Out.Text(text))
    }

    fun pair(host: String, name: String?) = launchMode { pairing(host.trim(), name) }

    fun submitCode(code: String) {
        codes.trySend(code.trim())
    }

    fun searchAgain() = launchMode { setup() }

    /** Forgets the paired TV (and goes back to searching). */
    override fun forget() {
        store.clear()
        launchMode { setup() }
    }

    // ---- Setup: look for TVs -----------------------------------------------------------------------------

    private suspend fun setup(problem: Problem? = null) {
        _state.value = UiState.Setup(emptyList(), searching = true, problem = problem)
        val found = LinkedHashMap<String, FoundTv>()
        try {
            withTimeoutOrNull(SEARCH_MS) {
                discovery.discover().collect { tv ->
                    found[tv.name] = tv
                    _state.update { (it as? UiState.Setup)?.copy(found = found.values.toList()) ?: it }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { (it as? UiState.Setup)?.copy(problem = it.problem ?: Problem.NoMdns) ?: it }
        }
        _state.update { (it as? UiState.Setup)?.copy(searching = false) ?: it }
    }

    // ---- Pairing ---------------------------------------------------------------------------------------------

    private suspend fun pairing(host: String, name: String?) {
        val id = identity ?: return
        val label = name ?: host
        _state.value = UiState.Pairing(label, UiState.Pairing.Phase.Starting)
        while (codes.tryReceive().isSuccess) Unit // forget a code typed for a previous attempt

        val pairingSession = try {
            withContext(Dispatchers.IO) { PairingSession.open(host, id).also { s -> runCatching { s.begin(CLIENT_NAME) }.onFailure { s.close(); throw it } } }
        } catch (e: TvRemoteException) {
            return setup(problemOf(e))
        }
        try {
            _state.value = UiState.Pairing(label, UiState.Pairing.Phase.AwaitingCode)
            while (true) {
                val code = codes.receive()
                _state.value = UiState.Pairing(label, UiState.Pairing.Phase.Verifying)
                try {
                    val certificate = withContext(Dispatchers.IO) { pairingSession.finish(code) }
                    val advertised = name ?: withTimeoutOrNull(NAME_LOOKUP_MS) { runCatching { discovery.discover().first { it.host == host }.name }.getOrNull() }
                    val tv = SavedTv(host, advertised, certificate)
                    store.save(tv)
                    pairingSession.close()
                    return connectLoop(tv)
                } catch (e: TvRemoteException.InvalidCode) {
                    if (e.refusedByTv) return setup(Problem.WrongCode) // the TV closed the session: start again
                    _state.value = UiState.Pairing(label, UiState.Pairing.Phase.AwaitingCode, Problem.WrongCode)
                } catch (e: TvRemoteException) {
                    return setup(problemOf(e))
                }
            }
        } finally {
            pairingSession.close()
        }
    }

    // ---- Control link ------------------------------------------------------------------------------------------

    private suspend fun connectLoop(saved: SavedTv) {
        val id = identity ?: return
        var tv = saved
        var backoff = FIRST_RETRY_MS
        var notAuthorized = 0
        while (true) {
            val progress = AtomicReference(LinkProgress())
            _state.value = UiState.Connecting(tv.label, progress.get())
            while (keys.tryReceive().isSuccess) Unit // nothing pressed before this link may leak into it
            val failure: Throwable = try {
                val link = withContext(Dispatchers.IO) { RemoteSession.open(tv.host, id, tv.certificate) }
                progress.set(LinkProgress(secure = true))
                _state.value = UiState.Connecting(tv.label, progress.get())
                serve(
                    link,
                    onHeard = { step ->
                        val now = progress.updateAndGet { it.copy(heard = it.heard + step) }
                        _state.update { if (it is UiState.Connecting) it.copy(link = now) else it }
                    },
                    onReady = {
                        backoff = FIRST_RETRY_MS
                        notAuthorized = 0
                        _state.value = UiState.Connected(tv.label)
                    },
                )
            } catch (e: TvRemoteException) {
                e
            }

            when (failure) {
                is TvRemoteException.PinMismatch -> {
                    store.clear()
                    return setup(Problem.CertificateChanged)
                }
                is TvRemoteException.NotAuthorized -> if (++notAuthorized >= UNPAIRED_AFTER) {
                    store.clear()
                    return setup(Problem.NotPaired)
                }
                else -> notAuthorized = 0
            }
            _state.value = UiState.Disconnected(tv.label, problemOf(failure), progress.get())

            // The address may have changed (DHCP): ask the network where the TV with this name is now.
            if (tv.name != null && failure !is TvRemoteException.NotAuthorized) {
                val found = withTimeoutOrNull(REDISCOVER_MS) { runCatching { discovery.discover().first { it.name == tv.name } }.getOrNull() }
                if (found != null && found.host != tv.host) {
                    tv = tv.withHost(found.host)
                    store.save(tv)
                }
            }
            withTimeoutOrNull(backoff) { networkBack.receive() }
            backoff = (backoff * 2).coerceAtMost(MAX_RETRY_MS)
        }
    }

    /** Runs the link until it ends and returns why. Cancelling the caller closes the link. */
    private suspend fun serve(link: RemoteSession, onHeard: (String) -> Unit, onReady: () -> Unit): Throwable = coroutineScope {
        session = link
        link.onTextField = { _canType.value = true }
        val reader = async(Dispatchers.IO) {
            try {
                link.run(onHeard, onReady)
            } catch (t: Throwable) {
                t
            }
        }
        val sender = launch(Dispatchers.IO) {
            for (out in keys) {
                if (_state.value !is UiState.Connected) continue
                try {
                    when (out) {
                        is Out.Key -> link.sendKey(out.code)
                        is Out.Text -> link.sendText(out.text)
                    }
                } catch (e: TvRemoteException) {
                    break
                }
            }
        }
        try {
            reader.await()
        } finally {
            session = null
            _canType.value = false
            link.close()
            sender.cancel()
        }
    }

    private fun problemOf(e: Throwable) = when (e) {
        is TvRemoteException.ConnectionFailed -> Problem.CannotReach
        is TvRemoteException.TimedOut -> Problem.NoAnswer
        is TvRemoteException.ConnectionClosed -> Problem.LinkClosed
        is TvRemoteException.NotAuthorized -> Problem.NotPaired
        is TvRemoteException.PinMismatch -> Problem.CertificateChanged
        is TvRemoteException.InvalidCode -> Problem.WrongCode
        else -> Problem.Unexpected
    }

    private companion object {
        const val CLIENT_NAME = "Mi móvil"
        const val KEY_BUFFER = 64
        const val SEARCH_MS = 30_000L
        const val NAME_LOOKUP_MS = 2_000L
        const val REDISCOVER_MS = 4_000L
        const val FIRST_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 10_000L
        const val UNPAIRED_AFTER = 2
    }
}

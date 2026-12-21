package com.clicksip.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.linphone.core.Account
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.MediaDirection
import org.linphone.core.MediaEncryption
import org.linphone.core.RegistrationState
import org.linphone.core.TransportType

/**
 * Owns the single Linphone Core of the app. Everything runs on the main
 * thread (the Core auto-iterates there).
 */
object LinphoneManager {
    private const val TAG = "ClickSIP"

    lateinit var core: Core
        private set
    private lateinit var appContext: Context
    private val main = Handler(Looper.getMainLooper())

    val isStarted get() = ::core.isInitialized

    /** Last registration state, for the status line on the main screen. */
    var registrationState: RegistrationState = RegistrationState.None
        private set
    private val regListeners = mutableSetOf<(RegistrationState) -> Unit>()
    private val callListeners = mutableSetOf<(Call, Call.State) -> Unit>()

    /**
     * Calls accepted silently in the background so the intercom starts sending
     * its picture while we are still "ringing". Mic and sound stay off until
     * the user presses Answer.
     */
    private val previewCalls = mutableSetOf<String>()
    private const val PREVIEW_TIMEOUT_MS = 60_000L
    // Off: the intercom shows the call as answered during a silent preview.
    private const val SILENT_PREVIEW = false

    /**
     * Early media: while ringing we answer "183 Session Progress" with our
     * media address (not "200 OK"), so the intercom can already send its
     * picture through the PBX but still shows the call as not answered.
     * Mic and sound stay off until the user presses Answer.
     */
    // Off: Hikvision door stations send sound but no picture before the answer
    // (tested 2026-12-21), so the picture comes from the PBX camera relay.
    const val EARLY_MEDIA = false
    private val earlyCalls = mutableSetOf<String>()

    private fun idOf(call: Call): String = call.callLog.callId ?: ""

    fun isPreview(call: Call) = idOf(call) in previewCalls

    /** True while the user hasn't answered yet (ringing or silent preview). */
    fun isRinging(call: Call) = isPreview(call) ||
        call.state == Call.State.IncomingReceived || call.state == Call.State.IncomingEarlyMedia

    fun addRegistrationListener(l: (RegistrationState) -> Unit) { regListeners += l; l(registrationState) }
    fun removeRegistrationListener(l: (RegistrationState) -> Unit) { regListeners -= l }
    fun addCallListener(l: (Call, Call.State) -> Unit) { callListeners += l }
    fun removeCallListener(l: (Call, Call.State) -> Unit) { callListeners -= l }

    private val listener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState?, message: String) {
            Log.i(TAG, "registration $state $message")
            registrationState = state ?: RegistrationState.None
            regListeners.toList().forEach { it(registrationState) }
        }

        override fun onCallStateChanged(core: Core, call: Call, state: Call.State?, message: String) {
            Log.i(TAG, "call ${call.remoteAddress.asStringUriOnly()} -> $state")
            // Stop ringing as soon as the call is answered, declined or gone
            // (a silent preview or early media keeps ringing until Answer).
            if (state != Call.State.IncomingReceived && state != Call.State.IncomingEarlyMedia &&
                !isPreview(call) && idOf(call) !in earlyCalls && core.calls.none { it.state == Call.State.IncomingReceived }
            ) Ringer.stop()
            when (state) {
                Call.State.IncomingReceived -> {
                    Ringer.start(appContext)
                    CallNotifications.showIncoming(appContext, call)
                    // Bring the call screen up even when the app is in the background.
                    try {
                        appContext.startActivity(
                            android.content.Intent(appContext, CallActivity::class.java)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (_: Exception) {}
                    // Take the call silently right away so the picture shows while ringing.
                    if (SILENT_PREVIEW) main.postDelayed({ if (call.state == Call.State.IncomingReceived) startPreview(call) }, 300)
                    else if (EARLY_MEDIA) main.postDelayed({ if (call.state == Call.State.IncomingReceived) startEarlyMedia(call) }, 200)
                }
                Call.State.Connected, Call.State.StreamsRunning ->
                    if (!isPreview(call)) CallNotifications.showOngoing(appContext, call)
                Call.State.End, Call.State.Error, Call.State.Released -> {
                    val a = previewCalls.remove(idOf(call))
                    val b = earlyCalls.remove(idOf(call))
                    if (a || b) Ringer.stop()
                    CallNotifications.cancel(appContext)
                }
                else -> {}
            }
            state?.let { s -> callListeners.toList().forEach { it(call, s) } }
        }
    }

    /** Creates and starts the Core once; safe to call many times. */
    fun start(context: Context) {
        if (isStarted) return
        appContext = context.applicationContext
        val factory = Factory.instance()
        factory.setDebugMode(BuildConfig.DEBUG, TAG)
        core = factory.createCore(null, null, appContext)
        core.isAutoIterateEnabled = true
        core.isVideoCaptureEnabled = true
        core.isVideoDisplayEnabled = true
        // Accept the intercom's video automatically; don't send our camera by default.
        core.videoActivationPolicy = factory.createVideoActivationPolicy().apply {
            automaticallyAccept = true
            automaticallyInitiate = false
        }
        // Hikvision door stations send H.264 + G.711.
        core.videoPayloadTypes.forEach { it.enable(it.mimeType.equals("H264", true) || it.mimeType.equals("VP8", true)) }
        core.audioPayloadTypes.forEach {
            val m = it.mimeType.uppercase()
            it.enable(m == "PCMU" || m == "PCMA" || m == "OPUS" || m == "TELEPHONE-EVENT")
        }
        // Ringing is ours (Ringer): the phone's own ringtone on the ring volume,
        // looping, with vibration. Linphone's ringing was too quiet.
        core.isNativeRingingEnabled = false
        core.ring = null
        core.isVibrationOnIncomingCallEnabled = false
        core.addListener(listener)
        // Listen on random local ports instead of the well-known 5060, so other
        // devices on the same Wi-Fi can't easily send us calls directly.
        core.transports = core.transports.apply {
            if (udpPort > 0) udpPort = -1
            if (tcpPort > 0) tcpPort = -1
        }
        core.start()
        // Door opens with "#" sent as RFC 2833, like PortSIP UC.
        core.useInfoForDtmf = false
        core.useRfc2833ForDtmf = true
        Settings(appContext).account?.let { configureAccount(it) }
    }

    /** Replaces any existing account with the given one and registers it. */
    fun configureAccount(p: Provisioning) {
        core.clearAccounts()
        core.clearAllAuthInfo()
        val factory = Factory.instance()
        val transport = when (p.sipTransport.lowercase()) {
            "tls" -> TransportType.Tls
            "tcp" -> TransportType.Tcp
            else -> TransportType.Udp
        }
        val identity = factory.createAddress("sip:${p.sipUser}@${p.sipDomain}") ?: return
        identity.displayName = p.displayName
        val server = factory.createAddress("sip:${p.sipDomain}:${p.sipPort}") ?: return
        server.transport = transport

        core.addAuthInfo(factory.createAuthInfo(p.sipUser, null, p.sipPassword, null, null, p.sipDomain))
        // STUN so the SDP carries our public address instead of the private
        // one (phones on 4G / behind a router).
        val nat = core.createNatPolicy().apply {
            stunServer = "stun.l.google.com:19302"
            isStunEnabled = true
        }
        val params = core.createAccountParams().apply {
            identityAddress = identity
            serverAddress = server
            isRegisterEnabled = true
            expires = 300
            natPolicy = nat
        }
        if (transport == TransportType.Tls) core.mediaEncryption = MediaEncryption.SRTP
        val account = core.createAccount(params)
        core.addAccount(account)
        core.defaultAccount = account
    }

    fun removeAccount() {
        core.defaultAccount?.let { acc ->
            val p = acc.params.clone()
            p.isRegisterEnabled = false
            acc.params = p
        }
        main.postDelayed({ core.clearAccounts(); core.clearAllAuthInfo(); core.clearCallLogs() }, 1500)
    }

    /** Called when a push arrives: make sure we are registered right now. */
    fun wakeUp(context: Context) {
        start(context)
        core.ensureRegistered()
    }

    fun currentCall(): Call? = core.currentCall ?: core.calls.firstOrNull()

    private fun startPreview(call: Call) {
        val id = idOf(call)
        previewCalls += id
        core.isMicEnabled = false
        accept(call)
        call.microphoneMuted = true
        call.speakerMuted = true
        Ringer.start(appContext)
        // Nobody answered: hang up like an unanswered call.
        main.postDelayed({
            if (id in previewCalls) core.calls.firstOrNull { idOf(it) == id }?.terminate()
        }, PREVIEW_TIMEOUT_MS)
    }

    private fun startEarlyMedia(call: Call) {
        val params = mediaParams(call) ?: return
        earlyCalls += idOf(call)
        core.isMicEnabled = false
        try {
            call.acceptEarlyMediaWithParams(params)
        } catch (e: Exception) {
            Log.w(TAG, "early media failed: ${e.message}")
            earlyCalls -= idOf(call)
            core.isMicEnabled = true
            return
        }
        call.speakerMuted = true
        // Linphone's own ringtone stops once early media starts: use ours.
        core.stopRinging()
        Ringer.start(appContext)
        Log.i(TAG, "early media sent (183) for ${idOf(call)}")
    }

    fun answer(call: Call) {
        if (earlyCalls.remove(idOf(call))) {
            Ringer.stop()
            call.speakerMuted = false
        }
        if (isPreview(call)) {
            previewCalls -= idOf(call)
            Ringer.stop()
            core.isMicEnabled = true
            call.microphoneMuted = false
            call.speakerMuted = false
            CallNotifications.showOngoing(appContext, call)
            callListeners.toList().forEach { it(call, call.state) }
            return
        }
        core.isMicEnabled = true
        accept(call)
    }

    /** Declines a ringing call; a call in silent preview is hung up instead. */
    fun decline(call: Call) {
        if (isPreview(call)) call.terminate() else call.decline(org.linphone.core.Reason.Declined)
    }

    private fun accept(call: Call) {
        val params = mediaParams(call)
        if (params == null) call.accept() else call.acceptWithParams(params)
    }

    /** Same media for early media and for the answer, so nothing is renegotiated. */
    private fun mediaParams(call: Call): org.linphone.core.CallParams? {
        val params = core.createCallParams(call) ?: return null
        params.isVideoEnabled = true
        // Send a static picture (never the real camera) so that video RTP
        // flows both ways: FreePBX learns our real address from the packets
        // we send (symmetric RTP); with recvonly it never sends us video.
        core.videoDevicesList.firstOrNull { it.startsWith("StaticImage") }?.let { core.videoDevice = it }
        params.videoDirection = MediaDirection.SendRecv
        return params
    }

    const val DOOR_CODE = "#"

    fun openDoor(call: Call) {
        call.sendDtmfs(DOOR_CODE)
    }
}

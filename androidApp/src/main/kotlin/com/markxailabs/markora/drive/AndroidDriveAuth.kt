package com.markxailabs.markora.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest.ResourceParameter
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.markxailabs.markora.core.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** The Activity that can show Google's consent and Picker screens (MainActivity): launches a resolution intent. */
interface DriveResolutionHost {
    fun launchDriveResolution(request: IntentSenderRequest)
}

/**
 * The background (`bearer()`) mapping of an authorization result (D-19, C-14): drive.file granted and nothing to
 * resolve → Connected; a pending resolution (consent needed again) or a grant without drive.file (the user unticked
 * it) → NeedsReconnect. Nothing is ever launched from this path.
 */
fun driveStateFor(grantedScopes: List<String>, hasResolution: Boolean): DriveAuthState =
    if (!hasResolution && DRIVE_FILE_SCOPE in grantedScopes) DriveAuthState.Connected else DriveAuthState.NeedsReconnect

/** The Picker's `picked_file_ids` (comma list) from the token response params; ids outside `[A-Za-z0-9_-]+` are dropped. */
fun pickedIds(tokenResponseParam: (String) -> String?): List<String> =
    tokenResponseParam(PICKED_FILE_IDS).orEmpty().split(',').map { it.trim() }.filter { DRIVE_ID.matches(it) }

private const val PICKED_FILE_IDS = "picked_file_ids"
private val DRIVE_ID = Regex("[A-Za-z0-9_-]+")

/**
 * The shown state plus the one thing that must outlive the process (P1-WR-07): that the user disconnected. A revoke
 * can fail (offline), and Play services then still answers every silent authorization with the old grant, so while the
 * flag stands no silent answer counts. It is not a secret and holds nothing about the account.
 */
internal class DriveConnection(private val readDisconnected: () -> Boolean, private val writeDisconnected: (Boolean) -> Unit) {
    private val _state = MutableStateFlow<DriveAuthState>(DriveAuthState.Disconnected)
    val state: StateFlow<DriveAuthState> = _state.asStateFlow()

    val disconnectedByUser: Boolean get() = readDisconnected()

    /** The user connected or picked on Google's screens and drive.file was granted: the only way back from a disconnect. */
    fun granted() {
        writeDisconnected(false)
        _state.value = DriveAuthState.Connected
    }

    /** The user came back from Google's screens without granting drive.file. */
    fun refused() {
        _state.value = DriveAuthState.NeedsReconnect
    }

    /**
     * What a silent authorization found; false (and nothing changes) while the user's disconnect stands. NeedsReconnect
     * counts only for a grant that was there: a never-connected app gets the same answer and must not read "Reconnect".
     */
    fun silent(found: DriveAuthState): Boolean {
        if (disconnectedByUser) return false
        if (found == DriveAuthState.Connected || _state.value == DriveAuthState.Connected) _state.value = found
        return true
    }

    /** The flag is stored before [revoke] runs; the state is Disconnected whatever happens to it. */
    suspend fun disconnect(revoke: suspend () -> Unit) {
        writeDisconnected(true)
        try {
            revoke()
        } finally {
            _state.value = DriveAuthState.Disconnected
        }
    }
}

/** Revokes at Google when the account is known; the word to log says whether that really happened. */
internal suspend fun <A : Any> revokeGrant(account: A?, revoke: suspend (A) -> Unit): String {
    if (account == null) return "LOCAL_ONLY"
    revoke(account)
    return "REVOKED"
}

/** [auth] whose Picker has already answered [ids]: `DriveInbox.importPicked` then records and fetches them as any pick. */
internal fun alreadyPicked(auth: DriveAuth, ids: List<String>): DriveAuth = object : DriveAuth by auth {
    override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>): List<String> = ids
}

/**
 * Android [DriveAuth] over Play services `AuthorizationClient` (D-19, C-14): drive.file only, and no Google token
 * is ever stored by us: every [bearer] asks Play services, which caches and refreshes it. The granted scope is
 * re-checked on every result. [connect] and [pick] show Google's screens through the [DriveResolutionHost]
 * activity [activityRef] returns; [bearer] and [restore] never launch anything. The Picker runs natively inside
 * the authorization (`PICKER_OAUTH_TRIGGER`), and its ids come back in the token response params.
 */
class AndroidDriveAuth(private val context: Context, private val activityRef: () -> Activity?) : DriveAuth {
    private val prefs = context.getSharedPreferences("drive", Context.MODE_PRIVATE)
    private val connection = DriveConnection(
        { prefs.getBoolean(DISCONNECTED_BY_USER, false) },
        { prefs.edit().putBoolean(DISCONNECTED_BY_USER, it).commit() }, // on disk before the revoke starts
    )
    override val state: StateFlow<DriveAuthState> = connection.state

    private val client get() = Identity.getAuthorizationClient(context)

    /**
     * A silent authorization at start: an existing drive.file grant reads Connected. Anything else stays
     * Disconnected, because a never-connected app also gets a pending resolution and must not read "Reconnect".
     * After the user's own disconnect nothing is asked.
     */
    override suspend fun restore() {
        if (connection.disconnectedByUser) return
        try {
            val r = client.authorize(request()).await()
            if (driveStateFor(r.grantedScopes, r.hasResolution()) == DriveAuthState.Connected) connection.silent(DriveAuthState.Connected)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.event("drive.auth", "restore" to "FAILED", "error" to e.javaClass.simpleName, "status" to (e as? ApiException)?.statusCode)
        }
    }

    override suspend fun connect() {
        val r = authorizeInteractive(request())
        requireDriveFile(r)
        AppLog.event("drive.auth", "connect" to "OK")
    }

    override suspend fun bearer(): String {
        if (connection.disconnectedByUser) throw DriveAuthError("disconnected")
        val r = try {
            client.authorize(request()).await()
        } catch (e: ApiException) {
            AppLog.event("drive.auth", "bearer" to "FAILED", "status" to e.statusCode)
            throw DriveAuthError("authorize-failed")
        }
        val found = driveStateFor(r.grantedScopes, r.hasResolution())
        if (!connection.silent(found)) throw DriveAuthError("disconnected") // the user disconnected meanwhile
        if (found != DriveAuthState.Connected) {
            AppLog.event("drive.auth", "bearer" to "NEEDS_RECONNECT")
            throw DriveAuthError("needs-reconnect")
        }
        return r.accessToken ?: throw DriveAuthError("no-token")
    }

    /**
     * Best effort: a silent authorization finds the account and token, the drive.file grant is revoked through
     * `revokeAccess` and the cached token cleared. The app stays disconnected whatever happens, also after a restart
     * ([DriveConnection]); nothing in the user's Drive is touched.
     */
    override suspend fun disconnect() = connection.disconnect {
        try {
            val r = client.authorize(request()).await()
            // revokeAccess needs the Account; in play-services-auth 22.0.0 only this (deprecated) accessor yields it.
            @Suppress("DEPRECATION")
            val outcome = revokeGrant(r.toGoogleSignInAccount()?.account) {
                client.revokeAccess(RevokeAccessRequest.builder().setAccount(it).setScopes(listOf(Scope(DRIVE_FILE_SCOPE))).build()).await()
            }
            r.accessToken?.let { client.clearToken(ClearTokenRequest.builder().setToken(it).build()).await() }
            AppLog.event("drive.auth", "disconnect" to outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.event("drive.auth", "disconnect" to "LOCAL_ONLY", "error" to e.javaClass.simpleName)
        }
    }

    override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>): List<String> {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .setOptOutIncludingGrantedScopes(true) // the token covers drive.file only (Picker guide)
            .setPrompt(AuthorizationRequest.Prompt.CONSENT)
            .addResourceParameter(ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
            .addResourceParameter(ResourceParameter.PICKER_ALLOW_MULTIPLE, allowMultiple.toString())
            .addResourceParameter(ResourceParameter.PICKER_ALLOW_FOLDER_SELECTION, allowFolders.toString())
        if (mimeTypes.isNotEmpty()) builder.addResourceParameter(ResourceParameter.PICKER_MIMETYPES, mimeTypes.joinToString(","))
        val r = authorizeInteractive(builder.build())
        requireDriveFile(r)
        val ids = idsIn(r)
        AppLog.event("drive.auth", "pick" to ids.size)
        return ids
    }

    /**
     * An answer nobody waits for any more: the process died behind Google's screen, or the wait timed out. The consent
     * counts, and picked files go into [inbox] exactly as an awaited pick's do (P1-WR-08). Never throws.
     */
    suspend fun importLate(data: Intent, inbox: DriveInbox) {
        val outcome = try {
            val r = client.getAuthorizationResultFromIntent(data)
            requireDriveFile(r)
            val ids = idsIn(r)
            if (ids.isNotEmpty()) inbox.importPicked(alreadyPicked(this, ids))
            "OK ${ids.size}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveAuthError) {
            e.reason
        } catch (e: Exception) { // also the user's Back or Cancel, which Play services reports as an ApiException
            "FAILED " + e.javaClass.simpleName
        }
        AppLog.event("drive.auth", "late" to outcome)
    }

    private fun idsIn(r: AuthorizationResult): List<String> = pickedIds { r.tokenResponseParams?.getString(it) }

    private fun request(): AuthorizationRequest = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE))).build()

    /** The result of an Activity-driven authorization is mapped as returned (no pending resolution is left). */
    private fun requireDriveFile(r: AuthorizationResult) {
        if (driveStateFor(r.grantedScopes, hasResolution = false) != DriveAuthState.Connected) {
            connection.refused()
            throw DriveAuthError("scope-missing")
        }
        connection.granted()
    }

    /** Authorizes; when Google needs the user, launches its screen through the host activity and reads the reply. */
    private suspend fun authorizeInteractive(request: AuthorizationRequest): AuthorizationResult {
        val first = try {
            client.authorize(request).await()
        } catch (e: ApiException) {
            AppLog.event("drive.auth", "authorize" to "FAILED", "status" to e.statusCode)
            throw DriveAuthError("authorize-failed")
        }
        if (!first.hasResolution()) return first
        val pending = first.pendingIntent ?: throw DriveAuthError("no-resolution")
        val host = activityRef() as? DriveResolutionHost ?: throw DriveAuthError("no-activity")
        val result = awaitReply(RESOLUTION_TIMEOUT) {
            withContext(Dispatchers.Main) { host.launchDriveResolution(IntentSenderRequest.Builder(pending.intentSender).build()) }
        }
        val data = result.data ?: throw DriveAuthError("cancelled")
        return try {
            client.getAuthorizationResultFromIntent(data)
        } catch (e: ApiException) {
            AppLog.event("drive.auth", "resolution" to "CANCELLED", "status" to e.statusCode)
            throw DriveAuthError("cancelled")
        }
    }

    companion object {
        /** As long as the Plaud sign-in may take; the Picker can be browsed that long. */
        private val RESOLUTION_TIMEOUT = 10.minutes
        private const val DISCONNECTED_BY_USER = "disconnectedByUser"

        private val waiting = AtomicReference<CompletableDeferred<ActivityResult>?>(null)

        /** MainActivity's result callback: completes the waiting resolution; false when nothing is waiting. */
        fun deliver(result: ActivityResult): Boolean = waiting.getAndSet(null)?.complete(result) == true

        /** The activity that had Google's screen open is gone for good: the wait ends, so Drive can be asked again. */
        fun abandon(): Boolean = waiting.getAndSet(null)?.completeExceptionally(DriveAuthError("cancelled")) == true

        /**
         * Runs [launch] and waits for [deliver] or [abandon], at most [timeout] (P1-WR-08): an answer that never comes
         * must not block "Import from Drive" until the process dies. One that comes later still counts ([importLate]).
         */
        internal suspend fun awaitReply(timeout: Duration, launch: suspend () -> Unit): ActivityResult {
            val reply = CompletableDeferred<ActivityResult>()
            waiting.getAndSet(reply)?.cancel()
            try {
                launch()
                withTimeoutOrNull(timeout) { reply.await() }?.let { return it }
                if (waiting.compareAndSet(reply, null)) throw DriveAuthError("timed-out")
                return reply.await() // it was taken for an answer in the same instant
            } finally {
                waiting.compareAndSet(reply, null)
            }
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

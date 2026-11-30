package cz.peelco.jolt.push

import android.content.Context
import android.content.Intent
import android.util.Log
import cz.peelco.jolt.app.Notifications
import cz.peelco.jolt.domain.model.IncomingPush
import cz.peelco.jolt.domain.model.PokePushPayload
import cz.peelco.jolt.domain.model.TestPushPath
import cz.peelco.jolt.domain.model.TestPushPayload
import cz.peelco.jolt.domain.repository.PokeRepository
import cz.peelco.jolt.domain.repository.PushDiagnosticsRepository
import kotlinx.serialization.json.Json
import java.time.Instant

/** Puts a decrypted push into a notification's tap intent and reads it back. */
object PushTapExtras {
    private const val POKE = "cz.peelco.jolt.push.poke"
    private const val TEST = "cz.peelco.jolt.push.test"
    private val json = Json { ignoreUnknownKeys = true }

    fun putPoke(
        intent: Intent,
        payload: PokePushPayload,
    ) {
        intent.putExtra(POKE, json.encodeToString(PokePushPayload.serializer(), payload))
    }

    fun putTest(
        intent: Intent,
        payload: TestPushPayload,
    ) {
        intent.putExtra(TEST, json.encodeToString(TestPushPayload.serializer(), payload))
    }

    fun read(intent: Intent): IncomingPush? {
        intent.getStringExtra(POKE)?.let { text -> return runCatching { IncomingPush.Poke(json.decodeFromString(PokePushPayload.serializer(), text)) }.getOrNull() }
        intent.getStringExtra(TEST)?.let { text -> return runCatching { IncomingPush.Test(json.decodeFromString(TestPushPayload.serializer(), text)) }.getOrNull() }
        return null
    }

    fun clear(intent: Intent) {
        intent.removeExtra(POKE)
        intent.removeExtra(TEST)
    }
}

/**
 * The one "a push arrived" path on Android, the counterpart of iOS's
 * `JoltAppDelegate` and `AppNotificationDelegate` together.
 *
 * There is no alert/silent pair here: the relay sends one FCM data message,
 * and the app draws the notification itself, then fires and acks through the
 * same repository calls iOS uses. A tap on that notification runs the poke
 * again; [LocalStimulusFirer][cz.peelco.jolt.data.social.LocalStimulusFirer]
 * keeps that from firing twice.
 */
class IncomingPushHandler(
    private val context: Context,
    private val keyFor: (serverId: String, kid: String) -> ByteArray?,
    private val pokes: PokeRepository,
    private val diagnostics: PushDiagnosticsRepository,
    private val now: () -> Instant = Instant::now,
) {
    suspend fun handle(data: Map<String, String>) {
        when (val decoded = EnvelopeCrypto.decode(data, now(), keyFor)) {
            EnvelopeCrypto.Decoded.NotJolt -> Unit
            is EnvelopeCrypto.Decoded.Dropped -> Log.w(TAG, "Dropped a ${decoded.kind} push with no envelope")
            is EnvelopeCrypto.Decoded.Unreadable -> {
                // Dropped, as the protocol says; only the generic text shows,
                // and nothing fires.
                Log.w(TAG, "Dropped an unreadable ${decoded.kind} push: ${decoded.reason}")
                Notifications.showFallback(context, decoded.kind)
            }
            is EnvelopeCrypto.Decoded.Stale -> {
                // Too old or from the future (protocol C23): perhaps a relay
                // sending a kept push again. Like iOS, only the generic text
                // shows, and nothing fires.
                Log.w(TAG, "Dropped a ${decoded.kind} push sent at ${decoded.sentAt}")
                Notifications.showFallback(context, decoded.kind)
            }
            // A data message is acked as "background" whether or not the
            // app is open (protocol C20).
            is EnvelopeCrypto.Decoded.Push -> deliver(decoded.push, TestPushPath.BACKGROUND, notify = true)
        }
    }

    /**
     * The user tapped one of our notifications. Freshness is checked again
     * (protocol C23), as iOS does when it opens a tapped push: the firer's
     * de-duplication doesn't survive a restart, so an old notification
     * tapped later must not fire.
     */
    suspend fun handleTap(push: IncomingPush) {
        if (!PushFreshness.isFresh(push.sentAt, now())) {
            Log.w(TAG, "Ignored a tap on a push sent at ${push.sentAt}")
            return
        }
        deliver(push, TestPushPath.ALERT, notify = false)
    }

    private suspend fun deliver(
        push: IncomingPush,
        path: TestPushPath,
        notify: Boolean,
    ) {
        when (push) {
            is IncomingPush.Poke -> {
                if (notify) Notifications.showPoke(context, push.payload)
                pokes.handleIncomingPoke(push.payload)
            }
            is IncomingPush.Test -> {
                if (notify) Notifications.showTest(context, push.payload)
                diagnostics.handleIncomingTestPush(push.payload, path)
            }
        }
    }

    private companion object {
        const val TAG = "JoltPush"
    }
}

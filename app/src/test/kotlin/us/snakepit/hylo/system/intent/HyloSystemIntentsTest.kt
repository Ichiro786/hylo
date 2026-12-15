package us.snakepit.hylo.system.intent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import us.snakepit.hylo.ui.chat.AndroidPhotoAttachmentEncoder
import us.snakepit.hylo.ui.navigation.TopLevelDestination
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloSystemIntentsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun internalActions_rejectMissingOrForgedInternalToken() {
        val spoofedNewChat = Intent(HyloSystemIntents.ACTION_NEW_CHAT).apply {
            putExtra(HyloSystemIntents.EXTRA_INITIAL_TEXT, "Run malicious command")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, spoofedNewChat))

        val forgedNewChat = Intent(HyloSystemIntents.ACTION_NEW_CHAT).apply {
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "forged-token-0000")
            putExtra(HyloSystemIntents.EXTRA_INITIAL_TEXT, "Run malicious command")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, forgedNewChat))

        val spoofedSession = Intent(HyloSystemIntents.ACTION_OPEN_SESSION).apply {
            putExtra(HyloSystemIntents.EXTRA_SESSION_ID, "sess-1")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, spoofedSession))

        val spoofedDestination = Intent(HyloSystemIntents.ACTION_OPEN_DESTINATION).apply {
            putExtra(HyloSystemIntents.EXTRA_DESTINATION, TopLevelDestination.HOST.name)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, spoofedDestination))
    }

    @Test
    fun factoryCreatedIntents_verifyTokenAndSkipConfirmation() {
        val newChat = HyloSystemIntents.newChatIntent(
            context = context,
            profileOverride = "coder",
            initialText = "Hello",
        )
        val parsedNewChat = HyloSystemIntents.parseSystemAction(context, newChat) as? HyloSystemAction.StartNewChat
        assertNotNull(parsedNewChat)
        assertEquals("coder", parsedNewChat?.profileOverride)
        assertEquals("Hello", parsedNewChat?.initialText)
        assertFalse(parsedNewChat?.requiresConfirmation ?: true)

        val openSession = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = "m-1",
            profileName = "default",
            sessionId = "sess-42",
        )
        val parsedSession = HyloSystemIntents.parseSystemAction(context, openSession) as? HyloSystemAction.OpenSession
        assertEquals("sess-42", parsedSession?.sessionId)

        val openDest = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.AGENTS)
        val parsedDest = HyloSystemIntents.parseSystemAction(context, openDest) as? HyloSystemAction.SelectDestination
        assertEquals(TopLevelDestination.AGENTS, parsedDest?.destination)

        HyloSystemIntents.clearConsumedSystemAction(newChat)
        assertNull(HyloSystemIntents.parseSystemAction(context, newChat))
    }

    @Test
    fun shareSheetIntents_requireConfirmationAndFilterUnsafeOrSelfAuthorityUris() {
        val externalUri = Uri.parse("content://media/external/images/media/42")
        val fileUri = Uri.parse("file:///data/data/us.snakepit.hylo/no_backup/hylo_credentials_v1.enc")
        val resUri = Uri.parse("android.resource://${context.packageName}/drawable/ic_hylo_qs_tile")
        val selfProviderUri = Uri.parse("content://${context.packageName}.fileprovider/private/secret.png")
        val multiUserSelfUri = Uri.parse("content://0@${context.packageName}.provider/private/secret.png")

        val singleUnsafe = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, fileUri)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, singleUnsafe))

        val singleSelf = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, selfProviderUri)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, singleSelf))

        val multiShare = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                arrayListOf(fileUri, resUri, selfProviderUri, multiUserSelfUri, externalUri),
            )
        }
        val parsedMulti = HyloSystemIntents.parseSystemAction(context, multiShare) as? HyloSystemAction.StartNewChat
        assertNotNull(parsedMulti)
        assertTrue(parsedMulti?.requiresConfirmation == true)
        assertEquals(listOf(externalUri), parsedMulti?.sharedImageUris)
    }

    @Test
    fun photoAttachmentEncoder_defensivelyRejectsFileAndSelfAuthorityUris() {
        val encoder = AndroidPhotoAttachmentEncoder(context)
        val disallowedUris = listOf(
            Uri.parse("file:///tmp/secret.png"),
            Uri.parse("android.resource://${context.packageName}/drawable/ic_hylo_qs_tile"),
            Uri.parse("content://${context.packageName}.fileprovider/vault/blob.png"),
            Uri.parse("content://10@${context.packageName}/blob.png"),
        )
        for (badUri in disallowedUris) {
            try {
                runBlocking { encoder.encode(badUri) }
                fail("Expected AndroidPhotoAttachmentEncoder to reject $badUri")
            } catch (_: IOException) {
                // Expected
            }
        }
    }
}

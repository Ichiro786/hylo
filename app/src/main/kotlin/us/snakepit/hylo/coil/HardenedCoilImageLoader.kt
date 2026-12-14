package us.snakepit.hylo.coil

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.serviceLoaderEnabled
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import us.snakepit.hylo.core.network.CleartextRequestPolicy
import us.snakepit.hylo.core.network.withCleartextPolicy

/**
 * Builds Hylo's shared Coil 3 [ImageLoader] backed directly by Hylo's hardened,
 * cleartext-enforcing [OkHttpClient] (`D11`, `W2-D1`, `W2-D7`).
 *
 * - Never instantiates a bare [OkHttpClient]: every image fetch traverses
 *   `CleartextEnforcingInterceptor`, `CleartextEnforcingDns`, and
 *   `CleartextPeerVerificationInterceptor`.
 * - Cleartext `http://` image requests inherit the active primary machine's explicit
 *   `allowPrivateCleartext` opt-in (`false` by default), so unopted HTTP always fails closed
 *   and public-IP cleartext HTTP is always blocked even when private-LAN HTTP is enabled.
 */
object HardenedCoilImageLoader {

    fun createCallFactory(
        sharedOkHttpClient: OkHttpClient,
        allowPrivateCleartextProvider: () -> Boolean,
    ): Call.Factory = Call.Factory { request: Request ->
        val effectiveRequest = if (
            !request.isHttps &&
            request.tag(CleartextRequestPolicy::class.java) == null
        ) {
            request.newBuilder()
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextProvider())
                .build()
        } else {
            request
        }
        sharedOkHttpClient.newCall(effectiveRequest)
    }

    fun build(
        context: PlatformContext,
        sharedOkHttpClientProvider: () -> OkHttpClient,
        allowPrivateCleartextProvider: () -> Boolean = { false },
    ): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(
                OkHttpNetworkFetcherFactory(
                    callFactory = {
                        createCallFactory(
                            sharedOkHttpClient = sharedOkHttpClientProvider(),
                            allowPrivateCleartextProvider = allowPrivateCleartextProvider,
                        )
                    },
                ),
            )
        }
        // Only the fetcher above may load images: no service-loaded default fetcher (which would
        // build its own bare OkHttp client outside the cleartext enforcement) can take over.
        .serviceLoaderEnabled(enable = false)
        .build()
}

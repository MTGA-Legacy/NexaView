package com.mtga.legacy.nexaview.feature.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.mtga.legacy.nexaview.core.net.BiliClient
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
internal fun createHttpDataSourceFactory(
    client: OkHttpClient = BiliClient.cdnOkHttp,
    transferListener: TransferListener? = null,
): HttpDataSource.Factory =
    OkHttp3DataSource.Factory(client)
        .setUserAgent(BiliClient.prefs.userAgent)
        .apply { if (transferListener != null) setTransferListener(transferListener) }
        .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/"))

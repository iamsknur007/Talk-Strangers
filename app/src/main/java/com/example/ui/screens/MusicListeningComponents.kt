package com.example.ui.screens

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.MusicSourceType
import com.example.data.SharedMusicState
import com.example.data.SharedTrack
import com.example.data.StrangersContent
import com.example.data.YouTubeUrlParser
import com.example.ui.theme.EditorialSerifFamily
import com.example.viewmodel.formatDuration
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
fun SharedNowPlayingBar(
    musicState: SharedMusicState,
    onJoinListening: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleLocalMute: () -> Unit,
    onToggleExpand: () -> Unit,
    onOpenMusicDeck: () -> Unit,
    onStopMusic: () -> Unit,
    onYouTubeUserStateChange: (Boolean, Double) -> Unit,
    onYouTubeEmbedError: (Int) -> Unit,
    onYouTubeMetaResolved: (String, String, String) -> Unit,
    onRetryPlayableYouTube: () -> Unit = {},
    isDuckedByVoice: Boolean = false,
) {
    val track = musicState.activeTrack
    val uriHandler = LocalUriHandler.current

    var displaySec by remember(track?.trackId, musicState.commandNonce) {
        mutableDoubleStateOf(musicState.currentEstimatedPositionSec())
    }

    LaunchedEffect(track?.trackId, musicState.isPlaying, musicState.anchorPositionSec, musicState.anchorEpochMs) {
        while (track != null) {
            displaySec = musicState.currentEstimatedPositionSec()
            delay(1000L)
        }
    }

    AnimatedVisibility(
        visible = track != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        if (track == null) return@AnimatedVisibility

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .animateContentSize()
                .testTag("shared_now_playing_bar")
        ) {
            if (!musicState.hasJoinedListening) {
                // --- One-Tap Consent Invite Strip ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtworkThumb(track = track)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val invitePrefix = if (musicState.listenerCount > 0) "CIRCLE PUT ON" else "STRANGER PUT ON"
                        Text(
                            text = "$invitePrefix ${track.sourceType.badge}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onJoinListening,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("music_join_button")
                    ) {
                        Text("Join", style = MaterialTheme.typography.labelLarge)
                    }
                    IconButton(
                        onClick = onStopMusic,
                        modifier = Modifier.testTag("music_dismiss_invite_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss music invite",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                // --- Co-DJ Synced Now Playing Strip ---
                val isYouTube = track.sourceType == MusicSourceType.YOUTUBE

                // If expanded YouTube theater mode is active, keep the SAME WebView node mounted at 16:9 full width
                if (isYouTube && musicState.isExpanded && musicState.embedErrorCode == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                    ) {
                        YouTubeOfficialPlayerView(
                            videoId = track.mediaRef,
                            shouldPlay = musicState.isPlaying,
                            targetPositionSec = musicState.currentEstimatedPositionSec(),
                            isMuted = musicState.isLocallyMuted,
                            isDuckedByVoice = isDuckedByVoice,
                            commandNonce = musicState.commandNonce,
                            onUserStateChange = onYouTubeUserStateChange,
                            onEmbedError = onYouTubeEmbedError,
                            onMetaResolved = onYouTubeMetaResolved,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isYouTube && !musicState.isExpanded && musicState.embedErrorCode == null) {
                        // Visible compact 16:9 official YouTube viewport (88x50dp) per YouTube & Play policy
                        Box(
                            modifier = Modifier
                                .width(88.dp)
                                .height(50.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color.Black)
                        ) {
                            YouTubeOfficialPlayerView(
                                videoId = track.mediaRef,
                                shouldPlay = musicState.isPlaying,
                                targetPositionSec = musicState.currentEstimatedPositionSec(),
                                isMuted = musicState.isLocallyMuted,
                                isDuckedByVoice = isDuckedByVoice,
                                commandNonce = musicState.commandNonce,
                                onUserStateChange = onYouTubeUserStateChange,
                                onEmbedError = onYouTubeEmbedError,
                                onMetaResolved = onYouTubeMetaResolved,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        TrackArtworkThumb(track = track)
                    }

                    Spacer(Modifier.width(10.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenMusicDeck() }
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (musicState.peerListening)
                                            MaterialTheme.colorScheme.secondary
                                        else
                                            MaterialTheme.colorScheme.outline
                                    )
                            )
                            Spacer(Modifier.width(5.dp))
                            val listenerText = when {
                                musicState.listenerCount > 0 -> "${musicState.listenerCount} listening"
                                musicState.peerListening -> "2 listening"
                                else -> "1 listening"
                            }
                            val timeLabel = if (track.sourceType == MusicSourceType.RADIO) {
                                "LIVE"
                            } else {
                                formatDuration(displaySec.toLong())
                            }
                            Text(
                                text = "$listenerText · $timeLabel · ${track.sourceType.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.testTag("music_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (musicState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (musicState.isPlaying) "Pause shared track" else "Play shared track",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleLocalMute,
                        modifier = Modifier.testTag("music_mute_button")
                    ) {
                        Icon(
                            imageVector = if (musicState.isLocallyMuted)
                                Icons.AutoMirrored.Rounded.VolumeOff
                            else
                                Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (musicState.isLocallyMuted) "Unmute music locally" else "Mute music locally",
                            tint = if (musicState.isLocallyMuted)
                                MaterialTheme.colorScheme.error
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (isYouTube && musicState.embedErrorCode == null) {
                        IconButton(
                            onClick = onToggleExpand,
                            modifier = Modifier.testTag("music_expand_video_button")
                        ) {
                            Icon(
                                imageVector = if (musicState.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (musicState.isExpanded) "Collapse video" else "Expand video",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onOpenMusicDeck,
                            modifier = Modifier.testTag("music_open_deck_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LibraryMusic,
                                contentDescription = "Open shared music deck",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onStopMusic,
                        modifier = Modifier.testTag("music_stop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "End shared listening",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (isYouTube && musicState.embedErrorCode != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Label blocked this upload from embeds.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRetryPlayableYouTube) {
                            Text("Play audio version", color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(
                            onClick = {
                                runCatching { uriHandler.openUri(track.externalUrl) }
                            }
                        ) {
                            Text("YouTube", color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun TrackArtworkThumb(track: SharedTrack) {
    val thumb = track.resolvedThumbnailUrl
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(42.dp)
    ) {
        if (thumb.isNotBlank()) {
            AsyncImage(
                model = thumb,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = when (track.sourceType) {
                        MusicSourceType.RADIO -> Icons.Outlined.Radio
                        MusicSourceType.YOUTUBE -> Icons.Outlined.Headphones
                        MusicSourceType.PREVIEW -> Icons.Outlined.MusicNote
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeOfficialPlayerView(
    videoId: String,
    shouldPlay: Boolean,
    targetPositionSec: Double,
    isMuted: Boolean,
    isDuckedByVoice: Boolean,
    commandNonce: Long,
    onUserStateChange: (Boolean, Double) -> Unit,
    onEmbedError: (Int) -> Unit,
    onMetaResolved: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val syncCommandJs = remember(videoId, shouldPlay, isMuted, commandNonce) {
        val safeId = JSONObject.quote(videoId)
        val safeSec = String.format(java.util.Locale.US, "%.2f", targetPositionSec.coerceAtLeast(0.0))
        "window.tsApplySync && window.tsApplySync($safeId, $shouldPlay, $safeSec, $isMuted);"
    }

    LaunchedEffect(syncCommandJs, webViewRef) {
        webViewRef?.evaluateJavascript(syncCommandJs, null)
    }

    LaunchedEffect(isDuckedByVoice, webViewRef) {
        webViewRef?.evaluateJavascript(
            "window.tsSetDucked && window.tsSetDucked($isDuckedByVoice);",
            null
        )
    }

    // Google Play & YouTube policy compliance: pause YouTube playback whenever app moves to background
    DisposableEffect(lifecycleOwner, webViewRef) {
        val wv = webViewRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wv?.evaluateJavascript("window.tsBackgroundPause && window.tsBackgroundPause();", null)
                    wv?.onPause()
                }
                Lifecycle.Event.ON_START -> {
                    wv?.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.loadUrl("about:blank")
                    wv.stopLoading()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val baseOrigin = "https://${ctx.packageName}"
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onReady() {
                            mainHandler.post {
                                evaluateJavascript(syncCommandJs, null)
                            }
                        }

                        @JavascriptInterface
                        fun onUserPlayback(playing: Boolean, posSec: Double) {
                            mainHandler.post {
                                onUserStateChange(playing, if (posSec.isNaN() || posSec < 0.0) 0.0 else posSec)
                            }
                        }

                        @JavascriptInterface
                        fun onPlayerError(code: Int) {
                            mainHandler.post {
                                onEmbedError(code)
                            }
                        }

                        @JavascriptInterface
                        fun onMeta(vId: String, title: String, author: String) {
                            mainHandler.post {
                                if (vId.isNotBlank() && title.isNotBlank()) {
                                    onMetaResolved(vId, title, author)
                                }
                            }
                        }
                    },
                    "YTBridge"
                )

                val html = buildYouTubeIframeHtml(
                    origin = baseOrigin,
                    initialVideoId = videoId,
                    initialPlay = shouldPlay,
                    initialSec = targetPositionSec,
                    initialMuted = isMuted
                )
                loadDataWithBaseURL(baseOrigin, html, "text/html", "UTF-8", null)
                webViewRef = this
            }
        },
        update = { wv ->
            webViewRef = wv
        }
    )
}

private fun buildYouTubeIframeHtml(
    origin: String,
    initialVideoId: String,
    initialPlay: Boolean,
    initialSec: Double,
    initialMuted: Boolean,
): String {
    val quotedOrigin = JSONObject.quote(origin)
    val quotedVid = JSONObject.quote(initialVideoId)
    val startInt = initialSec.toInt().coerceAtLeast(0)
    return """
<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0" />
  <meta name="referrer" content="strict-origin-when-cross-origin" />
  <style>
    html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
    #ytplayer { width: 100%; height: 100%; border: 0; }
  </style>
</head>
<body>
  <div id="ytplayer"></div>
  <script>
    var player = null;
    var isReady = false;
    var activeVid = $quotedVid;
    var pendingState = { vid: $quotedVid, play: $initialPlay, sec: $initialSec, muted: $initialMuted, ducked: false };
    var suppressUntil = 0;

    function markSuppress(ms) {
      suppressUntil = Date.now() + (ms || 950);
    }

    window.tsSetDucked = function(ducked) {
      pendingState.ducked = !!ducked;
      if (isReady && player && player.setVolume) {
        try { player.setVolume(pendingState.ducked ? 22 : 100); } catch (e) {}
      }
    };

    window.tsApplySync = function(vid, shouldPlay, targetSec, muted) {
      pendingState = { vid: vid, play: shouldPlay, sec: targetSec || 0, muted: !!muted, ducked: !!pendingState.ducked };
      if (!isReady || !player) return;
      markSuppress(1100);
      try {
        if (muted) player.mute(); else player.unMute();
        if (player.setVolume) player.setVolume(pendingState.ducked ? 22 : 100);
        if (activeVid !== vid) {
          activeVid = vid;
          if (shouldPlay) {
            player.loadVideoById({ videoId: vid, startSeconds: Math.max(0, Math.floor(targetSec || 0)) });
          } else {
            player.cueVideoById({ videoId: vid, startSeconds: Math.max(0, Math.floor(targetSec || 0)) });
          }
          return;
        }
        var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : 0;
        if (targetSec > 0 && Math.abs(cur - targetSec) > 2.6) {
          player.seekTo(targetSec, true);
        }
        var st = player.getPlayerState ? player.getPlayerState() : -1;
        if (shouldPlay && st !== 1 && st !== 3) {
          player.playVideo();
        } else if (!shouldPlay && st === 1) {
          player.pauseVideo();
        }
      } catch (e) {}
    };

    window.tsBackgroundPause = function() {
      if (isReady && player && player.pauseVideo) {
        markSuppress(1000);
        try { player.pauseVideo(); } catch (e) {}
      }
    };

    function onYouTubeIframeAPIReady() {
      markSuppress(1400);
      player = new YT.Player('ytplayer', {
        width: '100%',
        height: '100%',
        videoId: pendingState.vid,
        playerVars: {
          autoplay: pendingState.play ? 1 : 0,
          playsinline: 1,
          controls: 1,
          rel: 0,
          modestbranding: 1,
          start: $startInt,
          origin: $quotedOrigin
        },
        events: {
          onReady: function() {
            isReady = true;
            window.tsApplySync(pendingState.vid, pendingState.play, pendingState.sec, pendingState.muted);
            if (window.YTBridge && YTBridge.onReady) YTBridge.onReady();
          },
          onStateChange: function(ev) {
            try {
              var data = player.getVideoData ? player.getVideoData() : null;
              if (data && data.title && window.YTBridge && YTBridge.onMeta) {
                YTBridge.onMeta(data.video_id || activeVid, data.title, data.author || 'YouTube');
              }
            } catch (e) {}
            if (Date.now() < suppressUntil) return;
            var cur = (player && player.getCurrentTime) ? (player.getCurrentTime() || 0) : 0;
            if (ev.data === YT.PlayerState.PLAYING) {
              if (window.YTBridge) YTBridge.onUserPlayback(true, cur);
            } else if (ev.data === YT.PlayerState.PAUSED) {
              if (window.YTBridge) YTBridge.onUserPlayback(false, cur);
            }
          },
          onError: function(ev) {
            if (window.YTBridge && YTBridge.onPlayerError) {
              YTBridge.onPlayerError(ev.data || 150);
            }
          }
        }
      });
    }
  </script>
  <script src="https://www.youtube.com/iframe_api"></script>
</body>
</html>
    """.trimIndent()
}

@Composable
fun SharedTrackCardView(
    track: SharedTrack,
    onPlayTogether: ((SharedTrack) -> Unit)? = null,
    onCopyLink: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shared_track_card_${track.trackId}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SHARED TRACK · ${track.sourceType.badge}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtworkThumb(track = track)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = EditorialSerifFamily,
                            fontSize = 20.sp,
                            lineHeight = 24.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.artist.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onPlayTogether != null) {
                    OutlinedButton(
                        onClick = { onPlayTogether(track) },
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("replay_shared_track_${track.trackId}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Play together",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(track.externalUrl) } },
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (track.sourceType == MusicSourceType.YOUTUBE) "Open on YouTube" else "Open stream",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                IconButton(
                    onClick = { runCatching { uriHandler.openUri(track.externalUrl) } },
                    modifier = Modifier.testTag("open_external_track_${track.trackId}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Open external music link",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = { onCopyLink(track.externalUrl) },
                    modifier = Modifier.testTag("copy_track_link_${track.trackId}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy music link",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMusicDeckSheet(
    musicState: SharedMusicState,
    youtubeSearchResults: List<SharedTrack>,
    radioResults: List<SharedTrack>,
    songPreviewResults: List<SharedTrack>,
    isLoadingMusicSearch: Boolean,
    musicSearchError: String?,
    onDismiss: () -> Unit,
    onSearchOrCueYouTube: (String) -> Unit,
    onCueTrack: (SharedTrack) -> Unit,
    onSearchRadio: (String) -> Unit,
    onSearchSongPreviews: (String) -> Unit,
    onStopMusic: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var youtubeUrlDraft by remember { mutableStateOf("") }
    var radioQuery by remember { mutableStateOf("") }
    var songQuery by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Shared Listening Room",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = EditorialSerifFamily,
                            fontSize = 26.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Stream free together. Nothing is downloaded; only track links save to history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (musicState.activeTrack != null) {
                    TextButton(onClick = onStopMusic) {
                        Text("Stop", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("YouTube") },
                    modifier = Modifier.testTag("music_tab_youtube")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Live Radio") },
                    modifier = Modifier.testTag("music_tab_radio")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Full Songs") },
                    modifier = Modifier.testTag("music_tab_previews")
                )
            }

            Spacer(Modifier.height(14.dp))

            if (!musicSearchError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = musicSearchError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    val isDirectYtLink = remember(youtubeUrlDraft) {
                        YouTubeUrlParser.extractVideoId(youtubeUrlDraft) != null
                    }
                    Text(
                        text = "SEARCH FULL YOUTUBE SONGS OR PASTE A LINK",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = youtubeUrlDraft,
                            onValueChange = { youtubeUrlDraft = it },
                            placeholder = { Text("Search any song/artist or paste YouTube link…") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (youtubeUrlDraft.isNotBlank()) onSearchOrCueYouTube(youtubeUrlDraft)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("youtube_url_input")
                        )
                        Button(
                            onClick = { onSearchOrCueYouTube(youtubeUrlDraft) },
                            enabled = youtubeUrlDraft.isNotBlank() && !isLoadingMusicSearch,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("cue_youtube_url_button")
                        ) {
                            if (isLoadingMusicSearch) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(if (isDirectYtLink) "Play" else "Search")
                            }
                        }
                    }

                    if (youtubeSearchResults.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "FULL-LENGTH YOUTUBE RESULTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(8.dp))
                        TrackDeckList(
                            tracks = youtubeSearchResults,
                            activeTrackId = musicState.activeTrack?.trackId,
                            activeMediaRef = musicState.activeTrack?.mediaRef,
                            onSelect = onCueTrack
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = "CURATED EMBED-READY YOUTUBE SESSIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    TrackDeckList(
                        tracks = StrangersContent.curatedYouTubeMixes,
                        activeTrackId = musicState.activeTrack?.trackId,
                        activeMediaRef = musicState.activeTrack?.mediaRef,
                        onSelect = onCueTrack
                    )
                }

                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = radioQuery,
                            onValueChange = { radioQuery = it },
                            placeholder = { Text("Search Bangla, Lofi, Jazz, City…") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearchRadio(radioQuery) }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("radio_search_input")
                        )
                        Button(
                            onClick = { onSearchRadio(radioQuery) },
                            enabled = !isLoadingMusicSearch,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("radio_search_button")
                        ) {
                            if (isLoadingMusicSearch) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(Icons.Outlined.Search, contentDescription = "Search radio")
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StrangersContent.radioQuickTags.forEach { tag ->
                            FilterChip(
                                selected = radioQuery.equals(tag, ignoreCase = true),
                                onClick = {
                                    radioQuery = tag
                                    onSearchRadio(tag)
                                },
                                label = { Text(tag) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    val stations = radioResults.ifEmpty { StrangersContent.curatedRadioStations }
                    TrackDeckList(
                        tracks = stations,
                        activeTrackId = musicState.activeTrack?.trackId,
                        activeMediaRef = musicState.activeTrack?.mediaRef,
                        onSelect = onCueTrack
                    )
                }

                2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = songQuery,
                            onValueChange = { songQuery = it },
                            placeholder = { Text("Search full-length songs, remixes, artists…") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearchSongPreviews(songQuery) }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("song_preview_search_input")
                        )
                        Button(
                            onClick = { onSearchSongPreviews(songQuery) },
                            enabled = songQuery.isNotBlank() && !isLoadingMusicSearch,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("song_preview_search_button")
                        ) {
                            if (isLoadingMusicSearch) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(Icons.Outlined.Search, contentDescription = "Search full songs")
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    if (songPreviewResults.isEmpty() && !isLoadingMusicSearch) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Stream complete full-length audio tracks",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Plays full multi-minute indie, electronic & global tracks in sync across both devices — zero 30s clips, zero login.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        TrackDeckList(
                            tracks = songPreviewResults,
                            activeTrackId = musicState.activeTrack?.trackId,
                            activeMediaRef = musicState.activeTrack?.mediaRef,
                            onSelect = onCueTrack
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackDeckList(
    tracks: List<SharedTrack>,
    activeTrackId: String?,
    activeMediaRef: String?,
    onSelect: (SharedTrack) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            tracks.forEachIndexed { idx, item ->
                val isCurrent = item.trackId == activeTrackId || item.mediaRef == activeMediaRef
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable { onSelect(item) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("deck_track_row_$idx"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtworkThumb(track = item)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isCurrent) "Playing" else "Cue",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCurrent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    )
                }
                if (idx < tracks.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

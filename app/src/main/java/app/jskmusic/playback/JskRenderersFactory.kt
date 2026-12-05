package app.jskmusic.playback

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Builds ExoPlayer's audio sink with our 8D processor inside it.
 *
 * This is the supported extension point: [DefaultRenderersFactory.buildAudioSink]
 * is protected precisely so an app can insert its own DSP. The processor sits
 * alongside ExoPlayer's own silence-skipping and speed processors.
 */
@UnstableApi
class JskRenderersFactory(
    context: Context,
    private val spatial: SpatialAudioProcessor
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): DefaultAudioSink =
        DefaultAudioSink.Builder(context)
            // Float output would hand the processor 32-bit samples; it is written
            // for 16-bit PCM, so keep the pipeline integral and predictable.
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            // The library appends its own silence-skipping and speed processors
            // after ours, so playback speed and gapless behaviour still work.
            .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                    arrayOf<AudioProcessor>(spatial)
                )
            )
            .build()
}

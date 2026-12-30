package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ChatMessage
import com.example.data.GroupVoiceState
import com.example.data.MAX_GROUP_VOICE_SPEAKERS
import com.example.data.MemberAliasPalette
import com.example.data.ReplyQuote
import com.example.data.RitualPayloadCodec
import com.example.data.VoiceMicMode
import com.example.data.VoiceParticipant
import com.example.data.VoicePitchPreset
import com.example.data.VoiceRole
import com.example.data.audio.GranularPitchShifter
import com.example.data.audio.HumanVoiceIsolator
import com.example.data.audio.ImaAdpcmCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
    val groupsNav = context.getString(R.string.groups_nav_label)
    assertEquals("Groups", groupsNav)
    val voiceJoin = context.getString(R.string.voice_join_action)
    assertEquals("Join Voice", voiceJoin)
  }

  @Test
  fun `member alias palette deterministic fnv1a and seen label formatting`() {
    val anonId = "anon_4f8a9c2d1e7b3056"
    val autoAlias1 = MemberAliasPalette.autoAliasForAnonId(anonId)
    val autoAlias2 = MemberAliasPalette.autoAliasForAnonId(anonId)
    assertEquals(autoAlias1, autoAlias2)
    assertTrue(MemberAliasPalette.colorIndexForAnonId(anonId) in 0..7)
    assertEquals("Nabil", MemberAliasPalette.resolveAlias(anonId, "  Nabil \n "))
    assertEquals(autoAlias1, MemberAliasPalette.resolveAlias(anonId, "   "))

    assertEquals("Sent", MemberAliasPalette.formatGroupSeenLabel(emptyList()))
    assertEquals("Seen by Coral Owl", MemberAliasPalette.formatGroupSeenLabel(listOf("Coral Owl")))
    assertEquals(
      "Seen by Coral Owl, Sage Fox",
      MemberAliasPalette.formatGroupSeenLabel(listOf("Coral Owl", "Sage Fox"))
    )
    assertEquals(
      "Seen by Coral Owl, Sage Fox +2",
      MemberAliasPalette.formatGroupSeenLabel(listOf("Coral Owl", "Sage Fox", "Amber Finch", "Teal Otter"))
    )
  }

  @Test
  fun `vault codec preserves group speaker alias mentions replies and session metadata`() {
    val original = ChatMessage(
      id = "msg_1",
      roomId = "grp_1",
      senderId = "anon_sender",
      isMine = false,
      text = "Hey @Sage Fox welcome to the circle!",
      senderAlias = "Coral Owl",
      senderColorIndex = 0,
      mentions = listOf("anon_sage"),
      replyTo = ReplyQuote(
        id = "msg_0",
        text = "Anyone awake in Dhaka?",
        senderId = "anon_sage",
        senderAlias = "Sage Fox"
      )
    )
    val encoded = RitualPayloadCodec.encodeVaultMessage(original)
    val decoded = RitualPayloadCodec.decodeVaultMessage(encoded)
    assertEquals(original.text, decoded.text)
    assertEquals("Coral Owl", decoded.senderAlias)
    assertEquals(0, decoded.senderColorIndex)
    assertEquals(listOf("anon_sage"), decoded.mentions)
    assertEquals("Sage Fox", decoded.replyTo?.senderAlias)
    assertEquals("Anyone awake in Dhaka?", decoded.replyTo?.text)

    val previewEncoded = RitualPayloadCodec.encodeVaultSessionPreview(
      preview = "Coral Owl: Hey @Sage Fox welcome to the circle!",
      isGroup = true,
      groupTitle = "Late Night Tong",
      peakMembers = 7
    )
    val previewDecoded = RitualPayloadCodec.decodeVaultSessionPreview(previewEncoded)
    assertTrue(previewDecoded.isGroup)
    assertEquals("Late Night Tong", previewDecoded.groupTitle)
    assertEquals(7, previewDecoded.peakMembers)
    assertEquals("Coral Owl: Hey @Sage Fox welcome to the circle!", previewDecoded.preview)
  }

  @Test
  fun `ima adpcm 364 byte speech frame round trip preserves waveform and rms`() {
    val pcm = ShortArray(ImaAdpcmCodec.FRAME_SAMPLES) { idx ->
      val t = idx.toDouble() / ImaAdpcmCodec.SAMPLE_RATE_HZ.toDouble()
      val speechWave = 0.45 * sin(2.0 * PI * 240.0 * t) + 0.20 * sin(2.0 * PI * 520.0 * t)
      (speechWave * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
    }
    val encoderState = ImaAdpcmCodec.EncoderState()
    val encoded = ImaAdpcmCodec.encodeFrame(pcm, encoderState)
    assertEquals(364, encoded.size)

    val decoded = ImaAdpcmCodec.decodeFrame(encoded)
    assertNotNull(decoded)
    assertEquals(ImaAdpcmCodec.FRAME_SAMPLES, decoded!!.samples.size)
    assertTrue("Expected positive speech RMS", decoded.rms > 0.20f)

    // Verify low mean absolute error after predictor convergence (skipping first 40 warmup samples)
    var errSum = 0.0
    for (i in 40 until ImaAdpcmCodec.FRAME_SAMPLES) {
      errSum += abs(pcm[i].toInt() - decoded.samples[i].toInt())
    }
    val mae = errSum / (ImaAdpcmCodec.FRAME_SAMPLES - 40).toDouble()
    assertTrue("Expected low ADPCM reconstruction error, got MAE=$mae", mae < 1800.0)
  }

  @Test
  fun `granular pitch shifter produces bounded non silent output for velvet low and mist high`() {
    for (preset in listOf(VoicePitchPreset.VELVET_LOW, VoicePitchPreset.MIST_HIGH)) {
      val shifter = GranularPitchShifter(ImaAdpcmCodec.SAMPLE_RATE_HZ)
      var energy = 0.0
      repeat(4) { frameIdx ->
        val frame = ShortArray(ImaAdpcmCodec.FRAME_SAMPLES) { s ->
          val globalSample = frameIdx * ImaAdpcmCodec.FRAME_SAMPLES + s
          val t = globalSample.toDouble() / ImaAdpcmCodec.SAMPLE_RATE_HZ.toDouble()
          (0.5 * sin(2.0 * PI * 210.0 * t) * 32767.0).toInt().toShort()
        }
        shifter.processInPlace(frame, frame.size, preset.ratio)
        if (frameIdx >= 2) {
          for (sample in frame) {
            val norm = sample.toDouble() / 32768.0
            energy += norm * norm
          }
        }
      }
      val rms = sqrt(energy / (2.0 * ImaAdpcmCodec.FRAME_SAMPLES))
      assertTrue("Expected audible pitch-shifted output for ${preset.name}, got rms=$rms", rms in 0.15..0.85)
    }
  }

  @Test
  fun `group voice state counts active speakers and listeners within 6 speaker cap`() {
    assertEquals(6, MAX_GROUP_VOICE_SPEAKERS)
    val participants = buildMap {
      for (i in 1..4) {
        put(
          "sp_$i",
          VoiceParticipant(
            anonId = "sp_$i",
            alias = "Speaker $i",
            colorIndex = i % 8,
            role = VoiceRole.SPEAKER,
            micMode = VoiceMicMode.OPEN_MIC,
            isSpeaking = i == 1
          )
        )
      }
      for (i in 1..5) {
        put(
          "ls_$i",
          VoiceParticipant(
            anonId = "ls_$i",
            alias = "Listener $i",
            colorIndex = i % 8,
            role = VoiceRole.LISTENER,
            micMode = VoiceMicMode.MUTED
          )
        )
      }
    }
    val voiceState = GroupVoiceState(inVoice = true, participants = participants)
    assertEquals(4, voiceState.activeSpeakerCount)
    assertEquals(5, voiceState.listenerCount)
  }

  @Test
  fun `human voice isolator suppresses fan hum and transient clicks while isolating human voice`() {
    val isolator = HumanVoiceIsolator(ImaAdpcmCodec.SAMPLE_RATE_HZ)
    val rng = Random(42L)
    val frameLen = ImaAdpcmCodec.FRAME_SAMPLES

    // 1) 6 frames (360 ms) of loud stationary room fan hiss + 60 Hz AC hum (no human voice)
    var lastNoiseResult: HumanVoiceIsolator.IsolationResult? = null
    repeat(6) { fIdx ->
      val noisyFrame = ShortArray(frameLen) { s ->
        val globalIdx = fIdx * frameLen + s
        val t = globalIdx.toDouble() / ImaAdpcmCodec.SAMPLE_RATE_HZ.toDouble()
        val hum60Hz = 0.14 * sin(2.0 * PI * 60.0 * t)
        val fanHiss = (rng.nextDouble() * 2.0 - 1.0) * 0.055
        ((hum60Hz + fanHiss) * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
      }
      lastNoiseResult = isolator.processFrameInPlace(noisyFrame, frameLen, isPushToTalk = false)
    }
    assertNotNull(lastNoiseResult)
    assertFalse("Stationary fan & 60 Hz hum must not trigger human voice detection", lastNoiseResult!!.isHumanSpeech)
    assertTrue(
      "Expected heavy suppression of fan & hum noise, got cleanRms=${lastNoiseResult!!.cleanRms}",
      lastNoiseResult!!.cleanRms < 0.004f
    )

    // 2) Single sharp 4 ms keyboard click spike embedded in fan noise must be rejected
    val clickFrame = ShortArray(frameLen) { s ->
      val fanHiss = (rng.nextDouble() * 2.0 - 1.0) * 0.05
      val click = if (s in 100..145) (if (s % 2 == 0) 0.45 else -0.45) else 0.0
      ((fanHiss + click) * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
    }
    val clickResult = isolator.processFrameInPlace(clickFrame, frameLen, isPushToTalk = false)
    assertFalse("Single transient keyboard click must not trigger human speech gate", clickResult.isHumanSpeech)

    // 3) Human voiced vowel harmonics (F0 = 180 Hz + F1/F2 formants) mixed on top of the SAME fan + 60 Hz hum
    var voiceDetectedResult: HumanVoiceIsolator.IsolationResult? = null
    repeat(4) { fIdx ->
      val speechPlusNoise = ShortArray(frameLen) { s ->
        val globalIdx = (7 + fIdx) * frameLen + s
        val t = globalIdx.toDouble() / ImaAdpcmCodec.SAMPLE_RATE_HZ.toDouble()
        val hum60Hz = 0.14 * sin(2.0 * PI * 60.0 * t)
        val fanHiss = (rng.nextDouble() * 2.0 - 1.0) * 0.055
        val humanVoice =
          0.22 * sin(2.0 * PI * 180.0 * t) +
            0.18 * sin(2.0 * PI * 360.0 * t) +
            0.15 * sin(2.0 * PI * 540.0 * t) +
            0.11 * sin(2.0 * PI * 720.0 * t) +
            0.08 * sin(2.0 * PI * 1260.0 * t) +
            0.05 * sin(2.0 * PI * 2160.0 * t)
        ((hum60Hz + fanHiss + humanVoice) * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
      }
      voiceDetectedResult = isolator.processFrameInPlace(speechPlusNoise, frameLen, isPushToTalk = false)
    }
    assertNotNull(voiceDetectedResult)
    assertTrue("Human vocal harmonics must be identified over background fan noise", voiceDetectedResult!!.isHumanSpeech)
    assertTrue(
      "Isolated human voice must retain clear speech RMS, got ${voiceDetectedResult!!.cleanRms}",
      voiceDetectedResult!!.cleanRms > 0.08f
    )
  }
}

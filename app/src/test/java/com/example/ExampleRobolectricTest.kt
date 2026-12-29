package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ChatMessage
import com.example.data.MemberAliasPalette
import com.example.data.ReplyQuote
import com.example.data.RitualPayloadCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
